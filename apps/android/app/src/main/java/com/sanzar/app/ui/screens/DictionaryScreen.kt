package com.sanzar.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sanzar.app.core.LocalStrings
import com.sanzar.app.core.SanzarLanguages
import com.sanzar.app.data.model.DictionaryEntry
import com.sanzar.app.data.model.LanguageInsights
import com.sanzar.app.ui.SanzarUiState
import com.sanzar.app.ui.components.EmptyStateView
import com.sanzar.app.ui.components.SanzarCard
import com.sanzar.app.ui.components.SanzarPill
import com.sanzar.app.ui.theme.LocalSanzarPalette
import com.sanzar.app.ui.theme.SanzarColors
import com.sanzar.app.ui.theme.SanzarRadius
import com.sanzar.app.ui.theme.SanzarSpace
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DictionaryScreen(
    state: SanzarUiState,
    onSearch: (query: String, lang: String, hskLevel: String, partOfSpeech: String, loadMore: Boolean) -> Unit,
    onTranslate: (text: String, sourceLang: String, targetLang: String) -> Unit,
    onFetchInsights: (text: String, sourceLang: String, targetLang: String) -> Unit,
    onSelectTargetLang: (String) -> Unit,
    onLoadPersonal: () -> Unit,
    onToggleSave: (DictionaryEntry) -> Unit,
    onSaveTranslation: (word: String, meaning: String, sourceLang: String, targetLang: String) -> Unit,
    onDeleteSaved: (String) -> Unit,
    onDeleteHistory: (String) -> Unit
) {
    val s = LocalStrings.current
    val palette = LocalSanzarPalette.current
    val context = LocalContext.current

    var activeTab by remember { mutableStateOf("dictionary") }

    // Unified search + inline translation state
    var query by remember { mutableStateOf("") }
    var targetLang by remember(state.selectedTargetLang, state.language) {
        mutableStateOf(state.selectedTargetLang ?: SanzarLanguages.getDefaultTargetLang(state.language))
    }
    var langFilter by remember { mutableStateOf("all") }
    var levelFilter by remember { mutableStateOf("") }
    var posFilter by remember { mutableStateOf("") }

    // Saved search & Flashcard review mode
    var savedSearch by remember { mutableStateOf("") }
    var flashcardMode by remember { mutableStateOf(false) }
    var cardIndex by remember { mutableIntStateOf(0) }
    var cardFlipped by remember { mutableStateOf(false) }

    // Writing practice modal & Timed Recall modal
    var practiceEntry by remember { mutableStateOf<DictionaryEntry?>(null) }
    var recallOpen by remember { mutableStateOf(false) }

    val detectedLang = remember(query) { SanzarLanguages.detectClientScript(query) }
    LaunchedEffect(detectedLang) {
        if (detectedLang != null && detectedLang == targetLang) {
            val next = if (detectedLang == "en") SanzarLanguages.getDefaultTargetLang(state.language).takeIf { it != "en" } ?: "zh-Hans" else "en"
            targetLang = next
        }
    }

    val availableLevels = remember(langFilter) { SanzarLanguages.levelsForFilter(langFilter) }
    LaunchedEffect(langFilter) {
        if (levelFilter.isNotEmpty() && !availableLevels.contains(levelFilter)) {
            levelFilter = ""
        }
    }

    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(context) {
        val engine = TextToSpeech(context) { }
        tts = engine
        onDispose {
            engine.stop()
            engine.shutdown()
        }
    }

    fun speak(text: String, langCode: String, rate: Float = 1.0f) {
        if (text.isBlank()) return
        tts?.language = SanzarLanguages.ttsLocale(langCode)
        tts?.setSpeechRate(rate)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "sanzar_tts")
    }

    fun copyToClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("sanzar", text))
    }

    LaunchedEffect(state.authUser?.uid) {
        if (state.authUser != null) {
            onLoadPersonal()
        }
    }

    LaunchedEffect(activeTab, query, langFilter, levelFilter, posFilter) {
        if (activeTab == "dictionary") {
            delay(250)
            onSearch(query, langFilter, levelFilter, posFilter, false)
        }
    }

    val savedEntryIds = remember(state.savedVocabulary) {
        state.savedVocabulary.flatMap { listOfNotNull(it["dictionary_entry_id"], it["id"]) }.toSet()
    }

    val filteredSaved = remember(state.savedVocabulary, savedSearch) {
        val q = savedSearch.trim().lowercase()
        if (q.isEmpty()) state.savedVocabulary
        else state.savedVocabulary.filter { item ->
            listOfNotNull(item["word"], item["phonetic"], item["meaning"], item["hsk_level"])
                .any { it.lowercase().contains(q) }
        }
    }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text(s("dictionary"), fontWeight = FontWeight.ExtraBold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = androidx.compose.ui.graphics.Color.Transparent)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = SanzarSpace.S4.dp, end = SanzarSpace.S4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(SanzarSpace.S3.dp)
        ) {
            // Compact 3-Tab Switcher
            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(SanzarSpace.S2.dp)
                ) {
                    listOf(
                        "dictionary" to "Search",
                        "saved" to "${s("savedWords")} (${state.savedVocabulary.size})",
                        "history" to "${s("history")} (${state.translationHistory.size})"
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = activeTab == key,
                            onClick = {
                                activeTab = key
                                flashcardMode = false
                            },
                            label = { Text(label, fontWeight = FontWeight.SemiBold) }
                        )
                    }
                }
            }

            // Standalone Spotlight Search Card
            if (activeTab == "dictionary") {
                item {
                    SanzarCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(SanzarSpace.S4.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = { Text(s("searchDictionary")) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.primary)
                                },
                                trailingIcon = {
                                    if (query.isNotEmpty()) {
                                        IconButton(onClick = { query = "" }) {
                                            Icon(Icons.Rounded.Clear, contentDescription = s("clearSearch"))
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    SanzarLanguages.DICTIONARY_LANGUAGES.forEach { langMeta ->
                                        FilterChip(
                                            selected = targetLang == langMeta.code,
                                            onClick = {
                                                targetLang = langMeta.code
                                                onSelectTargetLang(langMeta.code)
                                                if (query.isNotBlank()) {
                                                    val src = if (langFilter == "all") "auto" else langFilter
                                                    onTranslate(query, src, langMeta.code)
                                                }
                                            },
                                            label = { Text("→ ${langMeta.short}") }
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Button(
                                    onClick = {
                                        val src = if (langFilter == "all") "auto" else langFilter
                                        onTranslate(query, src, targetLang)
                                        onFetchInsights(query, src, targetLang)
                                    },
                                    enabled = !state.translating && query.isNotBlank(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    if (state.translating) {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    Text("Translate", fontWeight = FontWeight.Bold)
                                }
                            }

                            if (detectedLang != null) {
                                Text(
                                    text = "Detected: ${SanzarLanguages.fullLabel(detectedLang)} → ${SanzarLanguages.fullLabel(targetLang)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.primary
                                )
                            } else {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Try:", style = MaterialTheme.typography.labelSmall, color = palette.muted)
                                    listOf(
                                        "你好" to "bn",
                                        "ধন্যবাদ" to "en",
                                        "Terima kasih" to "en",
                                        "Knowledge" to "zh-Hans",
                                        "学习" to "en"
                                    ).forEach { (w, tgt) ->
                                        AssistChip(
                                            onClick = {
                                                query = w
                                                targetLang = tgt
                                                onSelectTargetLang(tgt)
                                                onTranslate(w, "auto", tgt)
                                                onFetchInsights(w, "auto", tgt)
                                            },
                                            label = { Text(w) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ==================== UNIFIED DICTIONARY + INLINE TRANSLATION ====================
            if (activeTab == "dictionary") {
                if (!state.translationError.isNullOrBlank()) {
                    item {
                        SanzarCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = state.translationError,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(SanzarSpace.S3.dp)
                            )
                        }
                    }
                }

                // Inline Translation Spotlight Card
                if (query.isNotBlank() && state.translationOutput.isNotBlank()) {
                    item {
                        SanzarCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(SanzarSpace.S4.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        SanzarPill(
                                            text = "${SanzarLanguages.shortLabel(state.translationDetectedLang.ifBlank { "en" })} → ${SanzarLanguages.shortLabel(targetLang)}"
                                        )
                                        if (state.translationProvider.isNotBlank()) {
                                            SanzarPill(text = state.translationProvider)
                                        }
                                    }
                                    Row {
                                        IconButton(onClick = { speak(state.translationOutput, targetLang, 1.0f) }) {
                                            Icon(Icons.Rounded.VolumeUp, contentDescription = "Listen", tint = palette.primary)
                                        }
                                        IconButton(onClick = { speak(state.translationOutput, targetLang, 0.5f) }) {
                                            Icon(Icons.Rounded.SlowMotionVideo, contentDescription = "Listen slowly 0.5x", tint = palette.text2)
                                        }
                                        IconButton(onClick = { copyToClipboard(state.translationOutput) }) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = palette.text2)
                                        }
                                        IconButton(
                                            onClick = {
                                                onSaveTranslation(
                                                    query.trim(),
                                                    state.translationOutput,
                                                    state.translationDetectedLang.ifBlank { "en" },
                                                    targetLang
                                                )
                                            }
                                        ) {
                                            Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Save", tint = palette.primary)
                                        }
                                    }
                                }
                                Text(
                                    text = state.translationOutput,
                                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold)
                                )
                                Text(
                                    text = query.trim(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.muted
                                )
                            }
                        }
                    }
                }

                // Language Insights Panel (matching web LanguageInsightsPanel)
                if (query.isNotBlank() && (state.insightsLoading || state.languageInsights != null)) {
                    item {
                        LanguageInsightsCard(
                            insights = state.languageInsights,
                            loading = state.insightsLoading,
                            onPickWord = { picked ->
                                query = picked
                                onTranslate(picked, "auto", targetLang)
                            },
                            onSpeak = { txt, code -> speak(txt, code, 1.0f) }
                        )
                    }
                }

                // Language filters (4 languages: All, EN, 中文, বাংলা, Bahasa Indonesia)
                item {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(SanzarSpace.S2.dp)
                    ) {
                        FilterChip(
                            selected = langFilter == "all",
                            onClick = { langFilter = "all" },
                            label = { Text(s("allWords")) }
                        )
                        SanzarLanguages.DICTIONARY_LANGUAGES.forEach { langMeta ->
                            FilterChip(
                                selected = langFilter == langMeta.code,
                                onClick = { langFilter = langMeta.code },
                                label = { Text(langMeta.nativeLabel) }
                            )
                        }
                    }
                }

                // Dynamic Level filters (HSK / CEFR / BIPA-CEFR matching web)
                item {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(SanzarSpace.S2.dp)
                    ) {
                        availableLevels.forEach { lvl ->
                            FilterChip(
                                selected = levelFilter == lvl,
                                onClick = { levelFilter = lvl },
                                label = { Text(if (lvl.isEmpty()) "All Levels" else lvl) }
                            )
                        }
                    }
                }

                if (state.dictionaryLoading && state.dictionaryEntries.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                } else if (state.dictionaryEntries.isEmpty() && state.translationOutput.isBlank()) {
                    item { EmptyStateView(message = s("noWordsFound"), icon = Icons.Rounded.MenuBook) }
                } else {
                    items(state.dictionaryEntries, key = { it.id }) { entry ->
                        val saved = savedEntryIds.contains(entry.id) || savedEntryIds.contains("sv_${entry.id}")
                        val visibleLangs = remember(entry, state.language, state.profile?.locale, targetLang, langFilter, query) {
                            SanzarLanguages.getVisibleMeaningLanguages(
                                entry = entry,
                                uiLang = state.language,
                                profileLocale = state.profile?.locale,
                                selectedTargetLang = targetLang,
                                langFilter = langFilter,
                                searchQuery = query
                            )
                        }
                        val langTint = SanzarColors.forDictLang(entry.language)

                        SanzarCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(SanzarSpace.S4.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.Top) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.word,
                                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black)
                                        )
                                        if (entry.phonetic.isNotEmpty()) {
                                            Text(
                                                entry.phonetic,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.primary
                                            )
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            SanzarPill(
                                                text = SanzarLanguages.shortLabel(entry.language),
                                                containerColor = langTint.copy(alpha = 0.14f),
                                                contentColor = langTint
                                            )
                                            if (entry.partOfSpeech.isNotEmpty()) SanzarPill(text = entry.partOfSpeech)
                                            if (entry.hskLevel.isNotEmpty()) SanzarPill(text = entry.hskLevel)
                                        }
                                    }
                                    IconButton(onClick = { speak(entry.word, entry.language, 1.0f) }) {
                                        Icon(Icons.Rounded.VolumeUp, contentDescription = "Pronounce", tint = palette.primary)
                                    }
                                    IconButton(onClick = { practiceEntry = entry }) {
                                        Icon(Icons.Rounded.Draw, contentDescription = s("writingPractice"), tint = palette.text2)
                                    }
                                    IconButton(onClick = { copyToClipboard(entry.word) }) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = palette.muted)
                                    }
                                    IconButton(onClick = { onToggleSave(entry) }) {
                                        Icon(
                                            imageVector = if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                            contentDescription = s("savedWords"),
                                            tint = if (saved) palette.primary else palette.muted
                                        )
                                    }
                                }

                                // Regional-on-demand + EN/ZH always-visible meanings (matching web!)
                                visibleLangs.forEach { mLang ->
                                    val text = SanzarLanguages.getEntryMeaning(entry, mLang.code)
                                    if (text.isNotBlank()) {
                                        val mColor = SanzarColors.forDictLang(mLang.code)
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Text(
                                                text = mLang.short,
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                                                color = mColor,
                                                modifier = Modifier.width(34.dp)
                                            )
                                            Text(
                                                text = text,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = palette.text,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }

                                if (entry.example.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(palette.primary.copy(alpha = 0.08f))
                                            .padding(10.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(entry.example, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                            if (entry.exampleTranslation.isNotEmpty()) {
                                                Text(entry.exampleTranslation, style = MaterialTheme.typography.labelSmall, color = palette.muted)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (state.dictionaryHasMore) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                OutlinedButton(onClick = { onSearch(query, langFilter, levelFilter, posFilter, true) }) {
                                    Text("Load more vocabulary")
                                }
                            }
                        }
                    }
                }
            }

            // ==================== SAVED TAB + FLASHCARD PRACTICE ====================
            if (activeTab == "saved") {
                if (state.savedVocabulary.isEmpty()) {
                    item { EmptyStateView(message = "No saved vocabulary yet.", icon = Icons.Rounded.BookmarkBorder) }
                } else {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = savedSearch,
                                onValueChange = {
                                    savedSearch = it
                                    cardIndex = 0
                                    cardFlipped = false
                                },
                                placeholder = { Text("Filter saved…") },
                                singleLine = true,
                                shape = RoundedCornerShape(SanzarRadius.SM.dp),
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalButton(
                                onClick = { recallOpen = true }
                            ) {
                                Text("Recall")
                            }
                            FilledTonalButton(
                                onClick = {
                                    flashcardMode = !flashcardMode
                                    cardIndex = 0
                                    cardFlipped = false
                                }
                            ) {
                                Text(if (flashcardMode) "List" else s("flashcards"))
                            }
                        }
                    }

                    if (flashcardMode && filteredSaved.isNotEmpty()) {
                        val safeIdx = cardIndex.coerceIn(0, filteredSaved.lastIndex)
                        val card = filteredSaved[safeIdx]
                        item {
                            SanzarCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 210.dp)
                                    .clickable { cardFlipped = !cardFlipped }
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    SanzarPill(text = if (cardFlipped) "Meaning" else SanzarLanguages.fullLabel(card["source_language"] ?: "en"))
                                    Text(
                                        text = if (cardFlipped) card["meaning"].orEmpty() else card["word"].orEmpty(),
                                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black),
                                        textAlign = TextAlign.Center
                                    )
                                    if (!cardFlipped && !card["phonetic"].isNullOrBlank()) {
                                        Text(card["phonetic"].orEmpty(), color = palette.primary, fontWeight = FontWeight.SemiBold)
                                    }
                                    Text("Tap card to flip", style = MaterialTheme.typography.labelSmall, color = palette.muted)
                                }
                            }
                        }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    enabled = safeIdx > 0,
                                    onClick = { cardIndex = (safeIdx - 1).coerceAtLeast(0); cardFlipped = false }
                                ) { Text("Previous") }
                                Text("${safeIdx + 1} / ${filteredSaved.size}", fontWeight = FontWeight.Bold)
                                Button(
                                    enabled = safeIdx < filteredSaved.lastIndex,
                                    onClick = { cardIndex = (safeIdx + 1).coerceAtMost(filteredSaved.lastIndex); cardFlipped = false }
                                ) { Text(s("next")) }
                            }
                        }
                    } else {
                        items(filteredSaved, key = { it["id"] ?: it.hashCode().toString() }) { item ->
                            SanzarCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.padding(SanzarSpace.S4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item["word"].orEmpty(),
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                        )
                                        if (!item["phonetic"].isNullOrBlank()) {
                                            Text(item["phonetic"].orEmpty(), style = MaterialTheme.typography.bodySmall, color = palette.primary)
                                        }
                                        if (!item["meaning"].isNullOrBlank()) {
                                            Text(item["meaning"].orEmpty(), style = MaterialTheme.typography.bodySmall, color = palette.text2)
                                        }
                                    }
                                    IconButton(onClick = { speak(item["word"].orEmpty(), item["source_language"] ?: "en") }) {
                                        Icon(Icons.Rounded.VolumeUp, contentDescription = "Pronounce", tint = palette.primary)
                                    }
                                    IconButton(onClick = { item["id"]?.let(onDeleteSaved) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ==================== HISTORY TAB ====================
            if (activeTab == "history") {
                if (state.translationHistory.isEmpty()) {
                    item { EmptyStateView(message = "No translation history yet.", icon = Icons.Rounded.History) }
                } else {
                    items(state.translationHistory, key = { it["id"] ?: it.hashCode().toString() }) { item ->
                        SanzarCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .clickable {
                                        query = item["source_text"].orEmpty()
                                        targetLang = item["target_language"] ?: "bn"
                                        activeTab = "dictionary"
                                    }
                                    .padding(SanzarSpace.S4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    SanzarPill(
                                        text = "${SanzarLanguages.shortLabel(item["source_language"] ?: "en")} → ${SanzarLanguages.shortLabel(item["target_language"] ?: "bn")}"
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(item["source_text"].orEmpty(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    Text(item["translated_text"].orEmpty(), style = MaterialTheme.typography.bodySmall, color = palette.text2)
                                }
                                IconButton(onClick = { item["id"]?.let(onDeleteHistory) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Animated Writing / Stroke Studio Dialog (on-demand cached Hanzi data + Bangla/Latin trace pad)
    practiceEntry?.let { entry ->
        com.sanzar.app.ui.components.AnimatedStrokeStudioDialog(
            entry = entry,
            onSpeak = { speak(entry.word, entry.language, 0.85f) },
            onDismiss = { practiceEntry = null }
        )
    }

    // Timed Recall & Spaced Review Dialog (10s/5s/3s + Daily/3d/7d + >40% correction pass)
    if (recallOpen) {
        val recallCards = remember(filteredSaved) {
            filteredSaved.mapIndexed { i, item ->
                com.sanzar.app.core.RecallCard(
                    id = item["id"] ?: "sv_$i",
                    word = item["word"].orEmpty(),
                    phonetic = item["phonetic"].orEmpty(),
                    meaning = item["meaning"].orEmpty(),
                    lang = item["source_language"] ?: "en"
                )
            }.filter { it.word.isNotBlank() && it.meaning.isNotBlank() }
        }
        com.sanzar.app.ui.components.TimedRecallDialog(
            cards = recallCards,
            onSpeak = { word, lang -> speak(word, lang, 1.0f) },
            onDismiss = { recallOpen = false }
        )
    }
}

@Composable
private fun LanguageInsightsCard(
    insights: LanguageInsights?,
    loading: Boolean,
    onPickWord: (String) -> Unit,
    onSpeak: (String, String) -> Unit
) {
    val s = LocalStrings.current
    val palette = LocalSanzarPalette.current
    var selectedSegIdx by remember(insights?.text) { mutableStateOf<Int?>(null) }

    SanzarCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(SanzarSpace.S4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.primary, modifier = Modifier.size(18.dp))
                Text(s("languageInsights"), fontWeight = FontWeight.Bold)
                if (loading) {
                    Spacer(Modifier.width(4.dp))
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                }
            }

            if (insights != null) {
                if (insights.segments.size >= 2) {
                    Text("Word-by-Word Breakdown (tap a word)", style = MaterialTheme.typography.labelMedium, color = palette.muted)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        insights.segments.forEachIndexed { idx, seg ->
                            FilterChip(
                                selected = selectedSegIdx == idx,
                                onClick = { selectedSegIdx = if (selectedSegIdx == idx) null else idx },
                                label = { Text("${seg.word}${if (seg.pinyin.isNotBlank()) " · ${seg.pinyin}" else ""}") }
                            )
                        }
                    }
                    selectedSegIdx?.let { idx ->
                        insights.segments.getOrNull(idx)?.let { seg ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.surface2)
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${seg.word} (${seg.pinyin})", fontWeight = FontWeight.Bold)
                                    if (seg.meaningEn.isNotBlank()) Text("EN: ${seg.meaningEn}", style = MaterialTheme.typography.bodySmall)
                                    if (seg.meaningBn.isNotBlank()) Text("BN: ${seg.meaningBn}", style = MaterialTheme.typography.bodySmall, color = palette.text2)
                                }
                                IconButton(onClick = { onSpeak(seg.word, "zh-Hans") }) {
                                    Icon(Icons.Rounded.VolumeUp, contentDescription = null, tint = palette.primary)
                                }
                                TextButton(onClick = { onPickWord(seg.word) }) { Text("Look up") }
                            }
                        }
                    }
                }

                if (insights.grammarSummary.isNotBlank()) {
                    Text(insights.grammarSummary, style = MaterialTheme.typography.bodySmall, color = palette.text2)
                }
                if (insights.grammarPoints.isNotEmpty()) {
                    insights.grammarPoints.take(3).forEach { gp ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.surface2)
                                .padding(10.dp)
                        ) {
                            Text(gp.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                            Text(gp.explanation, style = MaterialTheme.typography.bodySmall, color = palette.text2)
                        }
                    }
                }
                if (insights.synonyms.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Synonyms:", style = MaterialTheme.typography.labelSmall, color = palette.muted)
                        insights.synonyms.take(5).forEach { item ->
                            AssistChip(onClick = { onPickWord(item.word) }, label = { Text(item.word) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WritingTraceDialog(
    entry: DictionaryEntry,
    onSpeak: () -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    val palette = LocalSanzarPalette.current
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(s("writingPractice"), fontWeight = FontWeight.Bold)
                    if (entry.phonetic.isNotBlank()) {
                        Text(entry.phonetic, style = MaterialTheme.typography.bodySmall, color = palette.primary)
                    }
                }
                IconButton(onClick = onSpeak) {
                    Icon(Icons.Rounded.VolumeUp, contentDescription = "Listen", tint = palette.primary)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surface2)
                        .border(1.dp, palette.border, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = entry.word,
                        fontSize = if (entry.word.length <= 2) 110.sp else if (entry.word.length <= 5) 64.sp else 42.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.muted.copy(alpha = 0.22f),
                        textAlign = TextAlign.Center
                    )
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        currentStroke = listOf(offset)
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        currentStroke = currentStroke + change.position
                                    },
                                    onDragEnd = {
                                        if (currentStroke.isNotEmpty()) {
                                            strokes.add(currentStroke)
                                            currentStroke = emptyList()
                                        }
                                    },
                                    onDragCancel = {
                                        currentStroke = emptyList()
                                    }
                                )
                            }
                    ) {
                        fun drawPoints(pts: List<Offset>) {
                            if (pts.size < 2) return
                            val path = Path().apply {
                                moveTo(pts.first().x, pts.first().y)
                                for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                            }
                            drawPath(
                                path = path,
                                color = palette.primary,
                                style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                        strokes.forEach(::drawPoints)
                        drawPoints(currentStroke)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        enabled = strokes.isNotEmpty(),
                        onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Undo") }
                    OutlinedButton(
                        enabled = strokes.isNotEmpty(),
                        onClick = { strokes.clear() },
                        modifier = Modifier.weight(1f)
                    ) { Text("Clear") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
