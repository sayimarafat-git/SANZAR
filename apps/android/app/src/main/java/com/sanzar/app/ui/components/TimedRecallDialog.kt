package com.sanzar.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sanzar.app.core.*
import com.sanzar.app.ui.theme.LocalSanzarPalette
import com.sanzar.app.ui.theme.SanzarColors
import com.sanzar.app.ui.theme.SanzarRadius
import kotlinx.coroutines.delay

private enum class RecallPhase { IDLE, REVEAL, ANSWER, CAP_PROMPT, DONE }

@Composable
fun TimedRecallDialog(
    cards: List<RecallCard>,
    onSpeak: ((String, String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val palette = LocalSanzarPalette.current
    val context = LocalContext.current

    var persisted by remember { mutableStateOf(RecallEngine.loadState(context)) }
    val cardsById = remember(cards) { cards.associateBy { it.id } }
    val validIds = remember(cards) { cards.map { it.id }.toSet() }

    val due = remember(persisted, validIds) { RecallEngine.computeDueReview(persisted, validIds) }
    val unlearnedCards = remember(cards, persisted.learnedTimestamps) {
        cards.filter { !persisted.learnedTimestamps.containsKey(it.id) }
    }
    val learnedToday = RecallEngine.countNewLearnedToday(persisted)
    val dailyAllowance = RecallEngine.getDailyAllowance(persisted)

    var mode by remember { mutableStateOf(RecallMode.LESSON) }
    var phase by remember { mutableStateOf(RecallPhase.IDLE) }
    var currentCard by remember { mutableStateOf<RecallCard?>(null) }
    var direction by remember { mutableStateOf(RecallDirection.BOTH) }
    var revealSecLeft by remember { mutableIntStateOf(RecallConfig.REVEAL_INITIAL_SEC) }
    var mistakesOnCard by remember { mutableIntStateOf(0) }
    var wordInput by remember { mutableStateOf("") }
    var meaningInput by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }
    var batch by remember { mutableStateOf<RecallReviewBatch?>(null) }
    var bannerNote by remember { mutableStateOf<String?>(null) }

    fun persist(next: RecallPersistedState) {
        persisted = next
        RecallEngine.saveState(context, next)
    }

    LaunchedEffect(phase, revealSecLeft) {
        if (phase != RecallPhase.REVEAL) return@LaunchedEffect
        if (revealSecLeft <= 0) {
            phase = RecallPhase.ANSWER
            return@LaunchedEffect
        }
        delay(1000L)
        revealSecLeft = (revealSecLeft - 1).coerceAtLeast(0)
    }

    fun beginCard(card: RecallCard, nextMode: RecallMode, nextDir: RecallDirection, mistakes: Int = 0) {
        mode = nextMode
        currentCard = card
        direction = nextDir
        mistakesOnCard = mistakes
        wordInput = ""
        meaningInput = ""
        feedback = null
        revealSecLeft = RecallEngine.revealSecondsForMistakes(mistakes)
        phase = RecallPhase.REVEAL
    }

    fun startNextLesson(stateOverride: RecallPersistedState = persisted, skipId: String? = null) {
        val learnedCount = RecallEngine.countNewLearnedToday(stateOverride)
        val allowance = RecallEngine.getDailyAllowance(stateOverride)
        val pool = cards.filter { !stateOverride.learnedTimestamps.containsKey(it.id) }
        if (pool.isEmpty()) {
            bannerNote = "All saved vocabulary cards have been mastered!"
            phase = RecallPhase.DONE
            return
        }
        if (learnedCount >= allowance) {
            phase = RecallPhase.CAP_PROMPT
            return
        }
        val next = if (skipId != null && pool.size > 1) {
            val idx = pool.indexOfFirst { it.id == skipId }.coerceAtLeast(0)
            pool[(idx + 1) % pool.size]
        } else {
            pool.first()
        }
        bannerNote = null
        beginCard(next, RecallMode.LESSON, RecallDirection.BOTH, 0)
    }

    fun handleBatchStep(step: BatchStepResult) {
        batch = step.batch
        when (step.action) {
            BatchStepAction.COMPLETE -> {
                val updated = RecallEngine.markReviewComplete(persisted, due.threeDayDue, due.sevenDayDue)
                persist(updated)
                bannerNote = "Review batch completed!"
                phase = RecallPhase.DONE
            }
            BatchStepAction.CORRECTION -> {
                bannerNote = "Missed >40% — Correction Pass started! Repeat missed words until mastered."
                val nextCard = step.nextCardId?.let { cardsById[it] }
                if (nextCard != null) beginCard(nextCard, RecallMode.REVIEW, RecallEngine.pickRandomReviewDirection(), 0)
                else phase = RecallPhase.DONE
            }
            BatchStepAction.CONTINUE -> {
                val nextCard = step.nextCardId?.let { cardsById[it] }
                if (nextCard != null) beginCard(nextCard, RecallMode.REVIEW, RecallEngine.pickRandomReviewDirection(), 0)
                else phase = RecallPhase.DONE
            }
        }
    }

    fun startReviewSession() {
        val queue = if (due.queue.isNotEmpty()) due.queue else cards.map { it.id }
        val first = queue.firstOrNull()?.let { cardsById[it] } ?: return
        batch = RecallReviewBatch(
            queue = queue,
            originalTotal = queue.size,
            wrongIds = emptyList(),
            correctionPass = false,
            reason = due.reason.ifBlank { "Practice Review" }
        )
        bannerNote = null
        beginCard(first, RecallMode.REVIEW, RecallEngine.pickRandomReviewDirection(), 0)
    }

    fun checkAnswer() {
        val card = currentCard ?: return
        val needWord = direction == RecallDirection.BOTH || direction == RecallDirection.MEANING_TO_WORD
        val needMeaning = direction == RecallDirection.BOTH || direction == RecallDirection.WORD_TO_MEANING
        val wordOk = !needWord || RecallEngine.isWordAnswerCorrect(card.word, wordInput)
        val meaningOk = !needMeaning || RecallEngine.isMeaningAnswerCorrect(card.meaning, meaningInput)

        if (!wordOk || !meaningOk) {
            val nextMistakes = mistakesOnCard + 1
            val reReveal = RecallEngine.revealSecondsForMistakes(nextMistakes)
            mistakesOnCard = nextMistakes
            feedback = "Not quite — study again for ${reReveal}s (mistake #$nextMistakes)."
            revealSecLeft = reReveal
            phase = RecallPhase.REVEAL
            return
        }

        if (mode == RecallMode.LESSON) {
            val nextState = RecallEngine.markCardLearned(persisted, card.id)
            persist(nextState)
            startNextLesson(nextState)
        } else {
            val activeBatch = batch ?: return
            handleBatchStep(RecallEngine.advanceReviewBatch(activeBatch, mistakesOnCard > 0))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Timed Recall & Spaced Review", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SanzarPill(text = "Today: $learnedToday / $dailyAllowance")
                    Text("10s → 5s → 3s · >40% retry", style = MaterialTheme.typography.labelSmall, color = palette.muted)
                }

                if (bannerNote != null) {
                    Text(
                        text = bannerNote!!,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = SanzarColors.Warning
                    )
                }

                when (phase) {
                    RecallPhase.IDLE -> {
                        Text(
                            text = "Study each word for 10s, then type from memory. Mistakes re-reveal for 5s then 3s. Reviews trigger a correction loop if >40% are missed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.text2
                        )
                        Button(
                            onClick = { startNextLesson() },
                            enabled = unlearnedCards.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(SanzarRadius.SM.dp)
                        ) {
                            Text("Learn New Words (${unlearnedCards.size})", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { startReviewSession() },
                            enabled = cards.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(SanzarRadius.SM.dp)
                        ) {
                            Text(
                                if (due.queue.isNotEmpty()) "Start Due Review (${due.queue.size} · ${due.reason})"
                                else "Practice Review (${cards.size})"
                            )
                        }
                    }

                    RecallPhase.REVEAL -> {
                        val card = currentCard
                        if (card != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Memorize for ${revealSecLeft}s",
                                    color = palette.primary,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelLarge
                                )
                                if (mode == RecallMode.REVIEW && batch != null) {
                                    Text(
                                        text = "${if (batch!!.correctionPass) "Correction · " else ""}${batch!!.queue.size} left",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.muted
                                    )
                                }
                            }
                            if (feedback != null) {
                                Text(feedback!!, color = SanzarColors.Danger, style = MaterialTheme.typography.bodySmall)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(SanzarRadius.MD.dp))
                                    .background(palette.surface2)
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = card.word,
                                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black),
                                        textAlign = TextAlign.Center
                                    )
                                    if (onSpeak != null) {
                                        IconButton(onClick = { onSpeak(card.word, card.lang) }) {
                                            Icon(Icons.Rounded.VolumeUp, contentDescription = "Listen", tint = palette.primary)
                                        }
                                    }
                                }
                                if (card.phonetic.isNotBlank()) {
                                    Text(card.phonetic, color = palette.primary, fontWeight = FontWeight.SemiBold)
                                }
                                Text(card.meaning, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        if (mode == RecallMode.LESSON) startNextLesson(persisted, card.id)
                                        else batch?.let { handleBatchStep(RecallEngine.advanceReviewBatch(it, true)) }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Skip") }
                                Button(
                                    onClick = { phase = RecallPhase.ANSWER },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Ready") }
                            }
                        }
                    }

                    RecallPhase.ANSWER -> {
                        val card = currentCard
                        if (card != null) {
                            when (direction) {
                                RecallDirection.WORD_TO_MEANING -> {
                                    Text("Type the meaning for:", style = MaterialTheme.typography.labelSmall, color = palette.muted)
                                    Text(card.word, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black))
                                }
                                RecallDirection.MEANING_TO_WORD -> {
                                    Text("Type the word for:", style = MaterialTheme.typography.labelSmall, color = palette.muted)
                                    Text(card.meaning, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                }
                                RecallDirection.BOTH -> {
                                    Text("Source hidden — type both Word and Meaning.", style = MaterialTheme.typography.bodySmall, color = palette.text2)
                                }
                            }
                            if (direction == RecallDirection.BOTH || direction == RecallDirection.MEANING_TO_WORD) {
                                OutlinedTextField(
                                    value = wordInput,
                                    onValueChange = { wordInput = it },
                                    label = { Text("Word") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (direction == RecallDirection.BOTH || direction == RecallDirection.WORD_TO_MEANING) {
                                OutlinedTextField(
                                    value = meaningInput,
                                    onValueChange = { meaningInput = it },
                                    label = { Text("Meaning") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Button(
                                onClick = { checkAnswer() },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(SanzarRadius.SM.dp)
                            ) { Text("Check Answer", fontWeight = FontWeight.Bold) }
                        }
                    }

                    RecallPhase.CAP_PROMPT -> {
                        Text(
                            text = "Daily goal reached ($learnedToday / $dailyAllowance words)! Unlock +${RecallConfig.DAILY_EXTENSION_BATCH} more new words today?",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Done") }
                            Button(
                                onClick = {
                                    val next = RecallEngine.extendDailyAllowance(persisted)
                                    persist(next)
                                    startNextLesson(next)
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("+${RecallConfig.DAILY_EXTENSION_BATCH} Words") }
                        }
                    }

                    RecallPhase.DONE -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = palette.primary, modifier = Modifier.size(40.dp))
                            Text("Session Complete!", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
