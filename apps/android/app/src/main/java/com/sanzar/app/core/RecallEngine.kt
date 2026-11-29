package com.sanzar.app.core

import android.content.Context
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.random.Random

/**
 * SANZAR Timed Recall & Spaced Review Engine (Android native parity with web recall-engine.ts).
 * - 10s initial reveal -> 5s after 1st mistake -> 3s after later mistakes
 * - Daily new-word cap of 25 (+5 extension batches)
 * - Daily + 3-day + 7-day cumulative review queues
 * - Bidirectional review testing (Word -> Meaning / Meaning -> Word)
 * - >40% missed-card correction pass until mastered
 */
object RecallConfig {
    const val REVEAL_INITIAL_SEC = 10
    const val REVEAL_FIRST_MISS_SEC = 5
    const val REVEAL_REPEAT_MISS_SEC = 3
    const val DAILY_NEW_CAP = 25
    const val DAILY_EXTENSION_BATCH = 5
    const val CORRECTION_MISS_THRESHOLD = 0.40
}

enum class RecallDirection { WORD_TO_MEANING, MEANING_TO_WORD, BOTH }
enum class RecallMode { LESSON, REVIEW }

data class RecallCard(
    val id: String,
    val word: String,
    val phonetic: String = "",
    val partOfSpeech: String = "",
    val meaning: String,
    val lang: String = "en"
)

data class RecallReviewBatch(
    val queue: List<String>,
    val originalTotal: Int,
    val wrongIds: List<String> = emptyList(),
    val correctionPass: Boolean = false,
    val reason: String = ""
)

data class RecallPersistedState(
    val firstStudyDay: String = "",
    val learnedDays: Map<String, String> = emptyMap(),
    val learnedTimestamps: Map<String, Long> = emptyMap(),
    val lastDailyReviewMs: Long = 0L,
    val lastThreeDayReviewDay: String = "",
    val lastSevenDayReviewDay: String = "",
    val dailyAllowanceDay: String = todayIso(),
    val dailyAllowanceCount: Int = RecallConfig.DAILY_NEW_CAP
) {
    companion object {
        fun todayIso(): String = LocalDate.now().toString()
    }
}

data class DueReviewResult(
    val queue: List<String>,
    val reason: String,
    val threeDayDue: Boolean,
    val sevenDayDue: Boolean
)

enum class BatchStepAction { CONTINUE, CORRECTION, COMPLETE }

data class BatchStepResult(
    val action: BatchStepAction,
    val batch: RecallReviewBatch,
    val nextCardId: String?
)

object RecallEngine {
    private const val PREF_NAME = "sanzar_recall_state"
    private const val KEY_JSON = "state_v1"

    fun todayIso(): String = LocalDate.now().toString()

    fun loadState(context: Context): RecallPersistedState {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_JSON, null) ?: return RecallPersistedState()
        return runCatching {
            val j = JSONObject(raw)
            val daysObj = j.optJSONObject("learnedDays")
            val days = mutableMapOf<String, String>()
            if (daysObj != null) {
                val keys = daysObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    days[k] = daysObj.optString(k, "")
                }
            }
            val tsObj = j.optJSONObject("learnedTimestamps")
            val ts = mutableMapOf<String, Long>()
            if (tsObj != null) {
                val keys = tsObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    ts[k] = tsObj.optLong(k, 0L)
                }
            }
            RecallPersistedState(
                firstStudyDay = j.optString("firstStudyDay", ""),
                learnedDays = days,
                learnedTimestamps = ts,
                lastDailyReviewMs = j.optLong("lastDailyReviewMs", 0L),
                lastThreeDayReviewDay = j.optString("lastThreeDayReviewDay", ""),
                lastSevenDayReviewDay = j.optString("lastSevenDayReviewDay", ""),
                dailyAllowanceDay = j.optString("dailyAllowanceDay", todayIso()),
                dailyAllowanceCount = j.optInt("dailyAllowanceCount", RecallConfig.DAILY_NEW_CAP)
            )
        }.getOrDefault(RecallPersistedState())
    }

    fun saveState(context: Context, state: RecallPersistedState) {
        val j = JSONObject().apply {
            put("firstStudyDay", state.firstStudyDay)
            put("learnedDays", JSONObject(state.learnedDays))
            put("learnedTimestamps", JSONObject().apply {
                state.learnedTimestamps.forEach { (k, v) -> put(k, v) }
            })
            put("lastDailyReviewMs", state.lastDailyReviewMs)
            put("lastThreeDayReviewDay", state.lastThreeDayReviewDay)
            put("lastSevenDayReviewDay", state.lastSevenDayReviewDay)
            put("dailyAllowanceDay", state.dailyAllowanceDay)
            put("dailyAllowanceCount", state.dailyAllowanceCount)
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_JSON, j.toString())
            .apply()
    }

    fun revealSecondsForMistakes(mistakes: Int): Int = when {
        mistakes <= 0 -> RecallConfig.REVEAL_INITIAL_SEC
        mistakes == 1 -> RecallConfig.REVEAL_FIRST_MISS_SEC
        else -> RecallConfig.REVEAL_REPEAT_MISS_SEC
    }

    private fun normalizeLatin(text: String): String =
        text.trim().lowercase().replace(Regex("\\s+"), " ")

    fun isWordAnswerCorrect(expectedWord: String, typed: String): Boolean {
        val exp = expectedWord.trim()
        val got = typed.trim()
        if (exp.isEmpty() || got.isEmpty()) return false
        return if (Regex("^[a-zA-Z0-9\\s'-]+$").matches(exp)) {
            normalizeLatin(exp) == normalizeLatin(got)
        } else {
            exp == got
        }
    }

    fun isMeaningAnswerCorrect(expectedMeaning: String, typed: String): Boolean {
        val got = normalizeLatin(typed)
        if (got.isEmpty()) return false
        if (got == normalizeLatin(expectedMeaning)) return true
        val parts = expectedMeaning
            .split(Regex("[·,;/|]"))
            .map { normalizeLatin(it.replace(Regex("\\([^)]*\\)"), "")) }
            .filter { it.length >= 2 }
        return parts.any { it == got }
    }

    fun countNewLearnedToday(state: RecallPersistedState, today: String = todayIso()): Int =
        state.learnedDays.values.count { it == today }

    fun getDailyAllowance(state: RecallPersistedState, today: String = todayIso()): Int =
        if (state.dailyAllowanceDay == today) state.dailyAllowanceCount else RecallConfig.DAILY_NEW_CAP

    fun extendDailyAllowance(state: RecallPersistedState, today: String = todayIso()): RecallPersistedState =
        state.copy(
            dailyAllowanceDay = today,
            dailyAllowanceCount = getDailyAllowance(state, today) + RecallConfig.DAILY_EXTENSION_BATCH
        )

    fun markCardLearned(
        state: RecallPersistedState,
        cardId: String,
        nowMs: Long = System.currentTimeMillis(),
        today: String = todayIso()
    ): RecallPersistedState {
        if (state.learnedTimestamps.containsKey(cardId)) return state
        return state.copy(
            firstStudyDay = state.firstStudyDay.ifBlank { today },
            learnedDays = state.learnedDays + (cardId to today),
            learnedTimestamps = state.learnedTimestamps + (cardId to nowMs)
        )
    }

    private fun daysBetween(earlierIso: String, laterIso: String): Long = runCatching {
        ChronoUnit.DAYS.between(LocalDate.parse(earlierIso), LocalDate.parse(laterIso))
    }.getOrDefault(0L)

    fun computeDueReview(
        state: RecallPersistedState,
        validCardIds: Set<String>,
        nowMs: Long = System.currentTimeMillis(),
        today: String = todayIso()
    ): DueReviewResult {
        val learnedIds = state.learnedTimestamps.keys.filter { validCardIds.contains(it) }
        if (learnedIds.isEmpty() || state.firstStudyDay.isBlank()) {
            return DueReviewResult(emptyList(), "", false, false)
        }

        val dailyIds = learnedIds.filter { id ->
            val ts = state.learnedTimestamps[id] ?: 0L
            ts > state.lastDailyReviewMs && ts <= nowMs
        }

        val last3 = state.lastThreeDayReviewDay.ifBlank { state.firstStudyDay }
        val last7 = state.lastSevenDayReviewDay.ifBlank { state.firstStudyDay }
        val threeDayDue = daysBetween(last3, today) >= 3L
        val sevenDayDue = daysBetween(last7, today) >= 7L

        val threeDayIds = if (threeDayDue) {
            learnedIds.filter { id ->
                val d = state.learnedDays[id] ?: return@filter false
                val age = daysBetween(d, today)
                age in 1L..3L
            }
        } else emptyList()

        val sevenDayIds = if (sevenDayDue) {
            learnedIds.filter { id ->
                val d = state.learnedDays[id] ?: return@filter false
                daysBetween(d, today) >= 1L
            }
        } else emptyList()

        val labels = buildList {
            if (dailyIds.isNotEmpty()) add("Daily")
            if (threeDayDue && threeDayIds.isNotEmpty()) add("3-Day")
            if (sevenDayDue && sevenDayIds.isNotEmpty()) add("7-Day")
        }

        val unique = LinkedHashSet<String>().apply {
            addAll(dailyIds)
            addAll(threeDayIds)
            addAll(sevenDayIds)
        }.toList()

        return DueReviewResult(
            queue = unique,
            reason = labels.joinToString(" + "),
            threeDayDue = threeDayDue,
            sevenDayDue = sevenDayDue
        )
    }

    fun advanceReviewBatch(batch: RecallReviewBatch, missedCurrent: Boolean): BatchStepResult {
        val currentId = batch.queue.firstOrNull()
        val nextWrong = if (missedCurrent && currentId != null) {
            (batch.wrongIds + currentId).distinct()
        } else {
            batch.wrongIds
        }
        val remaining = batch.queue.drop(1)
        if (remaining.isNotEmpty()) {
            val updated = batch.copy(queue = remaining, wrongIds = nextWrong)
            return BatchStepResult(BatchStepAction.CONTINUE, updated, remaining.first())
        }

        // Batch finished: check >40% miss threshold (or remaining misses during correction pass)
        if (!batch.correctionPass) {
            val total = batch.originalTotal.coerceAtLeast(1)
            val missRatio = nextWrong.size.toDouble() / total.toDouble()
            if (missRatio > RecallConfig.CORRECTION_MISS_THRESHOLD) {
                val correction = batch.copy(
                    queue = nextWrong,
                    originalTotal = nextWrong.size,
                    wrongIds = emptyList(),
                    correctionPass = true
                )
                return BatchStepResult(BatchStepAction.CORRECTION, correction, nextWrong.first())
            }
        } else if (nextWrong.isNotEmpty()) {
            val correction = batch.copy(
                queue = nextWrong,
                originalTotal = nextWrong.size,
                wrongIds = emptyList(),
                correctionPass = true
            )
            return BatchStepResult(BatchStepAction.CORRECTION, correction, nextWrong.first())
        }

        return BatchStepResult(
            BatchStepAction.COMPLETE,
            batch.copy(queue = emptyList(), wrongIds = nextWrong),
            null
        )
    }

    fun markReviewComplete(
        state: RecallPersistedState,
        threeDayDue: Boolean,
        sevenDayDue: Boolean,
        nowMs: Long = System.currentTimeMillis(),
        today: String = todayIso()
    ): RecallPersistedState = state.copy(
        lastDailyReviewMs = nowMs,
        lastThreeDayReviewDay = if (threeDayDue) today else state.lastThreeDayReviewDay,
        lastSevenDayReviewDay = if (sevenDayDue) today else state.lastSevenDayReviewDay
    )

    fun pickRandomReviewDirection(): RecallDirection =
        if (Random.nextBoolean()) RecallDirection.WORD_TO_MEANING else RecallDirection.MEANING_TO_WORD
}
