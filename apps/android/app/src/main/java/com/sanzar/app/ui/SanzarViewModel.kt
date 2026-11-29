package com.sanzar.app.ui

import android.app.Activity
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sanzar.app.SanzarApplication
import com.sanzar.app.data.auth.AuthUser
import com.sanzar.app.data.local.*
import com.sanzar.app.data.model.*
import com.sanzar.app.data.remote.ApiException
import com.sanzar.app.data.remote.DownloadResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class TutorChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val fromMe: Boolean,
    val text: String,
    val answer: TutorAnswer? = null
)

data class SanzarUiState(
    val onboarded: Boolean = false,
    val themeMode: String = "light",
    val language: String = "bn",
    val guestMode: Boolean = false,
    val selectedLevelId: String? = null,
    val authUser: AuthUser? = null,
    val isEmailVerified: Boolean = true,
    val profile: Profile? = null,
    val catalog: Catalog? = null,
    val catalogLoading: Boolean = false,
    val catalogOffline: Boolean = false,
    val catalogError: String? = null,
    val progress: ProgressData = ProgressData(),
    val localCompletedIds: Set<String> = emptySet(),
    val notifications: List<AppNotification> = emptyList(),
    val unreadNotifications: Int = 0,
    val installedResources: Map<String, InstalledResourceEntity> = emptyMap(),
    val downloadProgress: Map<String, Float> = emptyMap(),
    val pendingSyncCount: Int = 0,
    val lastSyncAt: Long = 0L,
    val isSyncing: Boolean = false,
    val snackbarMessage: String? = null,
    val tutorMessages: List<TutorChatMessage> = emptyList(),
    val tutorBusy: Boolean = false,
    val feedPosts: List<Post> = emptyList(),
    val feedNextCursor: Long? = null,
    val feedLoading: Boolean = false,
    val feedError: String? = null,
    val feedCategory: String? = null,
    val feedQuery: String = "",
    val dictionaryEntries: List<DictionaryEntry> = emptyList(),
    val dictionaryLoading: Boolean = false,
    val dictionaryNextCursor: String? = null,
    val dictionaryHasMore: Boolean = false,
    val savedVocabulary: List<Map<String, String>> = emptyList(),
    val translationHistory: List<Map<String, String>> = emptyList(),
    val translationOutput: String = "",
    val translationDetectedLang: String = "",
    val translationProvider: String = "",
    val translating: Boolean = false,
    val translationError: String? = null,
    val attemptHistory: List<AttemptSummary> = emptyList(),
    val historyLoading: Boolean = false,
    val activeStudySeconds: Int = 0,
    val dailyGoalMinutes: Int? = null,
    val selectedTargetLang: String? = null,
    val guestDisplayName: String = "Guest Learner",
    val guestInstitution: String = "",
    val guestGroup: String = "",
    val languageInsights: LanguageInsights? = null,
    val insightsLoading: Boolean = false,
    val insightsError: String? = null,
    val focusDurationMins: Int = 25,
    val focusRemainingSec: Int = 25 * 60,
    val focusRunning: Boolean = false
)

class SanzarViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SanzarApplication
    private val prefs = app.preferences
    private val db = app.database
    private val api = app.apiClient
    private val downloader = app.resourceDownloader
    private val auth = app.authManager

    private val _uiState = MutableStateFlow(
        SanzarUiState(
            authUser = auth.currentUser(),
            isEmailVerified = auth.currentUser()?.isEmailVerified == true
        )
    )
    val uiState: StateFlow<SanzarUiState> = _uiState.asStateFlow()

    private var studyJob: Job? = null
    private var focusTimerJob: Job? = null
    private var studyType: String? = null
    private var studyChapterId: String? = null
    private var studyResourceId: String? = null
    private var studySeconds: Int = 0
    private var studyLastActivityAt: Long = 0L

    private fun parseMapList(rawJson: String): List<Map<String, String>> {
        return try {
            val arr = JSONArray(rawJson)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                val map = mutableMapOf<String, String>()
                val keys = o.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    map[k] = o.optString(k, "")
                }
                map
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun serializeMapList(items: List<Map<String, String>>): String {
        val arr = JSONArray()
        items.forEach { m ->
            val o = JSONObject()
            m.forEach { (k, v) -> o.put(k, v) }
            arr.put(o)
        }
        return arr.toString()
    }

    private suspend fun migrateGuestDataOnSignIn() {
        val p = prefs.state.first()
        val guestSaved = parseMapList(p.guestSavedVocabJson)
        val guestHist = parseMapList(p.guestHistoryJson)
        val nowMs = System.currentTimeMillis()
        for (item in guestSaved) {
            val obj = JSONObject().apply {
                put("id", item["id"] ?: "sv_${nowMs}_${(1000..9999).random()}")
                item["dictionary_entry_id"]?.takeIf { it.isNotBlank() }?.let { put("dictionary_entry_id", it) }
                put("source_language", item["source_language"] ?: "en")
                put("target_language", item["target_language"] ?: "bn")
                put("word", item["word"] ?: "")
                put("phonetic", item["phonetic"] ?: "")
                put("meaning", item["meaning"] ?: "")
                put("hsk_level", item["hsk_level"] ?: "")
                put("created_at", nowMs)
                put("updated_at", nowMs)
            }
            runCatching { api.upsertSavedVocabulary(obj) }
        }
        for (item in guestHist) {
            val obj = JSONObject().apply {
                put("id", item["id"] ?: "th_${nowMs}_${(1000..9999).random()}")
                put("source_language", item["source_language"] ?: "en")
                put("target_language", item["target_language"] ?: "bn")
                put("source_text", item["source_text"] ?: "")
                put("translated_text", item["translated_text"] ?: "")
                put("provider", item["provider"] ?: "online")
                put("created_at", nowMs)
                put("updated_at", nowMs)
            }
            runCatching { api.syncTranslationHistoryItem(obj) }
        }
        if (guestSaved.isNotEmpty() || guestHist.isNotEmpty()) {
            prefs.clearGuestDictionaryData()
        }
    }

    private fun refreshAuthState() {
        val user = auth.currentUser()
        _uiState.update {
            it.copy(
                authUser = user,
                isEmailVerified = user?.isEmailVerified == true
            )
        }
        if (user != null) {
            viewModelScope.launch {
                prefs.setGuestMode(false)
                migrateGuestDataOnSignIn()
                refreshProfileAndProgress()
                loadDictionaryPersonalData()
                triggerManualSync()
            }
        }
    }

    init {
        if (auth.isAuthenticated) {
            refreshAuthState()
        }

        viewModelScope.launch {
            prefs.state.collect { p ->
                val cachedCatalog = p.catalogJson?.let { raw ->
                    try {
                        Catalog.fromJson(JSONObject(raw))
                    } catch (_: Exception) {
                        null
                    }
                }
                _uiState.update { cur ->
                    val isGuest = cur.authUser == null
                    cur.copy(
                        onboarded = p.onboarded,
                        themeMode = p.themeMode,
                        language = p.language,
                        guestMode = p.guestMode,
                        selectedLevelId = p.selectedLevelId,
                        lastSyncAt = p.lastSyncAt,
                        dailyGoalMinutes = p.dailyGoalMinutes,
                        selectedTargetLang = p.selectedTargetLang,
                        guestDisplayName = p.guestDisplayName,
                        guestInstitution = p.guestInstitution,
                        guestGroup = p.guestGroup,
                        savedVocabulary = if (isGuest) parseMapList(p.guestSavedVocabJson) else cur.savedVocabulary,
                        translationHistory = if (isGuest) parseMapList(p.guestHistoryJson) else cur.translationHistory,
                        catalog = cur.catalog ?: cachedCatalog ?: Catalog.offlineSeed
                    )
                }
            }
        }

        viewModelScope.launch {
            db.progressDao().observeProgress().collect { list ->
                val completedSet = list.filter { it.isCompleted }.map { it.itemId }.toSet()
                _uiState.update { state ->
                    state.copy(
                        localCompletedIds = completedSet,
                        progress = state.progress.copy(
                            completed = state.progress.completed + completedSet
                        )
                    )
                }
            }
        }

        viewModelScope.launch {
            db.installedResourceDao().observeInstalled().collect { list ->
                _uiState.update { state ->
                    state.copy(installedResources = list.associateBy { it.resourceId })
                }
            }
        }

        viewModelScope.launch {
            db.pendingSyncDao().observePendingCount().collect { count ->
                _uiState.update { it.copy(pendingSyncCount = count) }
            }
        }

        refreshCatalog()
        if (auth.isAuthenticated) {
            viewModelScope.launch { refreshProfileAndProgress() }
        }
    }

    override fun onCleared() {
        stopStudySession()
        focusTimerJob?.cancel()
        super.onCleared()
    }

    fun setDailyGoalMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(DAILY_GOAL_MIN, DAILY_GOAL_MAX)
        viewModelScope.launch {
            prefs.setDailyGoalMinutes(clamped)
            showSnack("Saved")
        }
    }

    fun setSelectedTargetLang(code: String) {
        viewModelScope.launch { prefs.setSelectedTargetLang(code) }
    }

    fun setFocusDurationMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(1, 180)
        focusTimerJob?.cancel()
        _uiState.update {
            it.copy(
                focusDurationMins = clamped,
                focusRemainingSec = clamped * 60,
                focusRunning = false
            )
        }
    }

    fun startFocusTimer() {
        if (_uiState.value.focusRunning) return
        val startSec = if (_uiState.value.focusRemainingSec <= 0) {
            _uiState.value.focusDurationMins * 60
        } else {
            _uiState.value.focusRemainingSec
        }
        _uiState.update { it.copy(focusRemainingSec = startSec, focusRunning = true) }
        startStudySession("focus")
        focusTimerJob?.cancel()
        focusTimerJob = viewModelScope.launch {
            while (_uiState.value.focusRunning && _uiState.value.focusRemainingSec > 0) {
                delay(1000L)
                val next = (_uiState.value.focusRemainingSec - 1).coerceAtLeast(0)
                _uiState.update { it.copy(focusRemainingSec = next) }
                if (next == 0) {
                    _uiState.update { it.copy(focusRunning = false) }
                    stopStudySession()
                    showSnack("Focus session complete!")
                }
            }
        }
    }

    fun stopFocusTimer() {
        focusTimerJob?.cancel()
        _uiState.update {
            it.copy(
                focusRunning = false,
                focusRemainingSec = it.focusDurationMins * 60
            )
        }
        stopStudySession()
    }

    fun clearLocalDictionaryCache() {
        viewModelScope.launch {
            prefs.clearGuestDictionaryData()
            if (_uiState.value.authUser == null) {
                prefs.resetGuestProfile()
                _uiState.update {
                    it.copy(
                        savedVocabulary = emptyList(),
                        translationHistory = emptyList(),
                        guestDisplayName = "Guest Learner",
                        guestInstitution = "",
                        guestGroup = ""
                    )
                }
            }
            showSnack("Local cache cleared")
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun showSnack(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    // --- Onboarding & Settings ---

    fun completeOnboarding() {
        viewModelScope.launch { prefs.setOnboarded(true) }
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun setLanguage(lang: String) {
        viewModelScope.launch {
            prefs.setLanguage(lang)
            if (auth.isAuthenticated) {
                try {
                    val updated = api.updateMe(mapOf("locale" to lang))
                    _uiState.update { it.copy(profile = updated) }
                } catch (_: Exception) {
                }
            }
        }
    }

    fun continueAsGuest() {
        viewModelScope.launch {
            prefs.setGuestMode(true)
            if (_uiState.value.catalog == null) {
                _uiState.update { it.copy(catalog = Catalog.offlineSeed) }
            }
        }
    }

    fun exitGuestToSignIn() {
        viewModelScope.launch {
            prefs.setGuestMode(false)
        }
    }

    // --- Logto Authentication ---

    fun signInWithLogto(activity: Activity) {
        auth.signIn(activity) { err ->
            if (err != null) {
                showSnack(err.localizedMessage ?: "Sign-in cancelled or failed")
            } else {
                refreshAuthState()
            }
        }
    }

    fun chooseClass(levelId: String) {
        completePostLoginOnboarding(
            displayName = _uiState.value.profile?.displayName.orEmpty(),
            language = _uiState.value.language,
            levelId = levelId
        )
    }

    fun completePostLoginOnboarding(displayName: String, language: String, levelId: String) {
        viewModelScope.launch {
            prefs.setLanguage(language)
            prefs.setSelectedLevelId(levelId)
            val cleanName = displayName.trim()
            if (auth.isAuthenticated) {
                try {
                    val payload = mutableMapOf<String, Any?>(
                        "level_id" to levelId,
                        "locale" to language,
                        "onboarding_completed" to true
                    )
                    if (cleanName.length >= 2) payload["display_name"] = cleanName
                    val updated = api.updateMe(payload)
                    _uiState.update { it.copy(profile = updated, selectedLevelId = levelId, language = language) }
                } catch (_: Exception) {
                    enqueueSync(
                        "update_profile",
                        JSONObject().put("level_id", levelId).put("locale", language).put("onboarding_completed", true)
                    )
                    _uiState.update {
                        it.copy(
                            selectedLevelId = levelId,
                            language = language,
                            profile = it.profile?.copy(
                                levelId = levelId,
                                locale = language,
                                onboardingCompleted = true,
                                displayName = if (cleanName.length >= 2) cleanName else it.profile.displayName
                            )
                        )
                    }
                }
            } else {
                _uiState.update { it.copy(selectedLevelId = levelId, language = language) }
            }
        }
    }

    suspend fun updateProfile(
        displayName: String,
        levelId: String?,
        institution: String,
        group: String
    ): Boolean {
        val changes = mutableMapOf<String, Any?>()
        val cur = _uiState.value.profile
        if (displayName.isNotBlank() && displayName != cur?.displayName) {
            changes["display_name"] = displayName.trim()
        }
        if (institution != (cur?.institution ?: "")) {
            changes["institution"] = institution.trim()
        }
        if (group.isNotBlank() && group != (cur?.group ?: "")) {
            changes["grp"] = group.trim()
        }
        if (!levelId.isNullOrBlank() && levelId != cur?.levelId) {
            changes["level_id"] = levelId
            prefs.setSelectedLevelId(levelId)
        }
        if (auth.isAuthenticated) {
            if (changes.isEmpty()) return true
            return try {
                val updated = api.updateMe(changes)
                _uiState.update { it.copy(profile = updated, selectedLevelId = updated.levelId ?: it.selectedLevelId) }
                true
            } catch (_: Exception) {
                false
            }
        } else {
            prefs.updateGuestProfile(
                displayName = displayName,
                institution = institution,
                group = group,
                levelId = levelId
            )
            _uiState.update {
                it.copy(
                    guestDisplayName = displayName.trim().ifBlank { "Guest Learner" },
                    guestInstitution = institution.trim(),
                    guestGroup = group.trim(),
                    selectedLevelId = levelId ?: it.selectedLevelId
                )
            }
            showSnack("Saved")
            return true
        }
    }

    suspend fun updateVisibility(visibility: String): Boolean {
        return try {
            val updated = api.updateMe(mapOf("profile_visibility" to visibility))
            _uiState.update { it.copy(profile = updated) }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun signOut() {
        auth.signOut {
            viewModelScope.launch {
                prefs.clearAuthBoundData()
                _uiState.update {
                    it.copy(
                        authUser = null,
                        isEmailVerified = false,
                        profile = null,
                        guestMode = false,
                        notifications = emptyList(),
                        unreadNotifications = 0
                    )
                }
            }
        }
    }

    suspend fun deleteAccount(): String? {
        return try {
            if (auth.isAuthenticated) {
                try {
                    api.deleteMe()
                } catch (_: Exception) {
                }
                auth.signOut {}
            }
            prefs.clearAuthBoundData()
            db.progressDao().clearAll()
            _uiState.update {
                it.copy(
                    authUser = null,
                    isEmailVerified = false,
                    profile = null,
                    guestMode = false
                )
            }
            null
        } catch (e: Exception) {
            e.localizedMessage ?: "err.generic"
        }
    }

    // --- Catalog & Room Persistence ---

    fun refreshCatalog() {
        viewModelScope.launch {
            if (_uiState.value.catalogLoading) return@launch
            _uiState.update { it.copy(catalogLoading = true, catalogError = null) }
            try {
                val etag = prefs.state.first().catalogEtag
                val (fresh, cachedPair) = api.fetchCatalog(etag)
                if (fresh != null && cachedPair != null) {
                    prefs.saveCatalogCache(cachedPair.first, cachedPair.second)
                    persistCatalogToRoom(fresh)
                    _uiState.update {
                        it.copy(
                            catalog = fresh,
                            catalogOffline = false,
                            catalogError = null
                        )
                    }
                } else {
                    _uiState.update { it.copy(catalogOffline = false, catalogError = null) }
                }
            } catch (e: ApiException) {
                _uiState.update {
                    it.copy(
                        catalogOffline = e.isNetwork,
                        catalogError = e.message,
                        catalog = it.catalog ?: Catalog.offlineSeed
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        catalogError = e.message,
                        catalog = it.catalog ?: Catalog.offlineSeed
                    )
                }
            } finally {
                _uiState.update { it.copy(catalogLoading = false) }
            }
        }
    }

    private suspend fun persistCatalogToRoom(catalog: Catalog) {
        val books = mutableListOf<BookEntity>()
        val chapters = mutableListOf<ChapterEntity>()
        val resources = mutableListOf<ResourceEntity>()
        val notes = mutableListOf<NoteEntity>()
        val exams = mutableListOf<ExamEntity>()

        catalog.books.forEachIndexed { idx, b ->
            books += BookEntity(
                id = b.id,
                title = b.title,
                subjectId = b.subjectId,
                edition = b.edition,
                author = b.author,
                coverJson = JSONArray(b.cover).toString(),
                levelsJson = JSONArray(b.levels).toString(),
                featuredRank = b.featuredRank,
                sortOrder = idx,
                coverImage = b.coverImage,
                coverRatio = b.coverRatio
            )
            b.chapters.forEach { ch ->
                chapters += ChapterEntity(
                    id = ch.id,
                    bookId = b.id,
                    number = ch.number,
                    title = ch.title,
                    hasNotes = ch.hasNotes,
                    questionCount = ch.questionCount
                )
                ch.resources.forEach { r ->
                    resources += ResourceEntity(
                        id = r.id,
                        chapterId = ch.id,
                        type = r.type,
                        title = r.title,
                        url = r.url,
                        pages = r.pages,
                        version = r.version,
                        sha256 = r.sha256,
                        sizeBytes = r.sizeBytes
                    )
                }
            }
        }

        catalog.notes.forEach { (chapterId, sections) ->
            sections.forEachIndexed { i, sec ->
                notes += NoteEntity(
                    id = "${chapterId}_$i",
                    chapterId = chapterId,
                    sectionIndex = i,
                    heading = sec.heading,
                    text = sec.text,
                    page = sec.page
                )
            }
        }

        catalog.exams.forEach { ex ->
            exams += ExamEntity(
                id = ex.id,
                title = ex.title,
                type = ex.type,
                bookId = ex.bookId,
                chapterId = ex.chapterId,
                durationSec = ex.durationSec,
                questionCount = ex.questionCount,
                passPct = ex.passPct
            )
        }

        db.catalogDao().replaceCatalog(books, chapters, resources, notes, exams)
    }

    // --- Profile, Progress & Notifications ---

    suspend fun refreshProfileAndProgress() {
        if (!auth.isAuthenticated) return
        try {
            val profile = api.getMe()
            if (profile.levelId != null) {
                prefs.setSelectedLevelId(profile.levelId)
            }
            _uiState.update {
                it.copy(
                    profile = profile,
                    selectedLevelId = profile.levelId ?: it.selectedLevelId
                )
            }
        } catch (_: Exception) {
        }
        refreshProgressOnly()
    }

    fun refreshProgress() {
        viewModelScope.launch { refreshProgressOnly() }
    }

    private suspend fun refreshProgressOnly() {
        if (!auth.isAuthenticated) return
        try {
            val p = api.fetchProgress()
            val mergedCompleted = p.completed + _uiState.value.localCompletedIds
            val entities = p.completed.map { ProgressEntity(itemId = it, isCompleted = true) }
            if (entities.isNotEmpty()) db.progressDao().upsertAll(entities)

            val (notifs, unread) = try {
                api.fetchNotifications()
            } catch (_: Exception) {
                _uiState.value.notifications to _uiState.value.unreadNotifications
            }

            _uiState.update {
                it.copy(
                    progress = p.copy(completed = mergedCompleted),
                    notifications = notifs,
                    unreadNotifications = unread
                )
            }
        } catch (_: Exception) {
        }
    }

    fun markNotificationsRead(id: String? = null) {
        val snapshot = _uiState.value.notifications
        val snapshotUnread = _uiState.value.unreadNotifications
        _uiState.update { state ->
            val updated = state.notifications.map { n ->
                if (id == null || n.id == id) n.copy(read = true) else n
            }
            state.copy(
                notifications = updated,
                unreadNotifications = updated.count { !it.read }
            )
        }
        viewModelScope.launch {
            try {
                api.markNotificationsRead(id)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(notifications = snapshot, unreadNotifications = snapshotUnread)
                }
                showSnack(e.message ?: "Error")
            }
        }
    }

    fun markItemCompleted(itemId: String) {
        viewModelScope.launch {
            db.progressDao().upsertProgress(
                ProgressEntity(itemId = itemId, isCompleted = true, updatedAt = System.currentTimeMillis())
            )
            if (auth.isAuthenticated) {
                try {
                    val res = api.completeItem(itemId)
                    val xp = res.optInt("xpAwarded", 0)
                    refreshProgressOnly()
                    showSnack(if (xp > 0) "+$xp XP" else "Done")
                    return@launch
                } catch (_: Exception) {
                }
            }
            enqueueSync("completion", JSONObject().put("itemId", itemId))
            showSnack("Saved offline")
        }
    }

    // --- Study Tracking & Focus ---

    fun startStudySession(type: String, chapterId: String? = null, resourceId: String? = null) {
        stopStudySession()
        studyType = type
        studyChapterId = chapterId
        studyResourceId = resourceId
        studySeconds = 0
        studyLastActivityAt = System.currentTimeMillis()
        _uiState.update { it.copy(activeStudySeconds = 0) }
        studyJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                val idle = System.currentTimeMillis() - studyLastActivityAt > 120_000L
                if (!idle || type == "focus") {
                    studySeconds++
                    _uiState.update { it.copy(activeStudySeconds = studySeconds) }
                    if (studySeconds >= 600) {
                        flushCurrentStudyCut()
                    }
                }
            }
        }
    }

    fun recordStudyActivity() {
        studyLastActivityAt = System.currentTimeMillis()
    }

    fun stopStudySession() {
        studyJob?.cancel()
        studyJob = null
        if (studyType != null && studySeconds > 0) {
            viewModelScope.launch { flushCurrentStudyCut() }
        }
        studyType = null
        studyChapterId = null
        studyResourceId = null
        studySeconds = 0
        _uiState.update { it.copy(activeStudySeconds = 0) }
    }

    private suspend fun flushCurrentStudyCut() {
        val sec = studySeconds
        val type = studyType ?: return
        if (sec <= 0) return
        val chap = studyChapterId
        val resId = studyResourceId
        studySeconds = 0
        _uiState.update { it.copy(activeStudySeconds = 0) }

        val event = JSONObject().apply {
            put("id", UUID.randomUUID().toString())
            put("type", type)
            if (chap != null) put("chapterId", chap)
            if (resId != null) put("resourceId", resId)
            put("sec", sec)
            put("startedAt", System.currentTimeMillis() - sec * 1000L)
        }

        if (auth.isAuthenticated) {
            try {
                api.sendStudyEvents(listOf(event))
                refreshProgressOnly()
                return
            } catch (_: Exception) {
            }
        }
        enqueueSync("study_event", event)
    }

    // --- Offline SHA-256 Downloads ---

    fun downloadResource(resource: ResourceItem) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(downloadProgress = it.downloadProgress + (resource.id to 0.05f))
            }
            val manifestSha = try {
                if (resource.sha256.isNullOrBlank()) {
                    api.fetchResourceManifest().firstOrNull { it.resourceId == resource.id }?.sha256
                } else {
                    resource.sha256
                }
            } catch (_: Exception) {
                resource.sha256
            }

            val result = downloader.downloadResource(resource, expectedSha256 = manifestSha) { p ->
                _uiState.update {
                    it.copy(downloadProgress = it.downloadProgress + (resource.id to p))
                }
            }
            _uiState.update {
                it.copy(downloadProgress = it.downloadProgress - resource.id)
            }
            when (result) {
                is DownloadResult.Success -> showSnack(
                    if (result.alreadyCached) "Already saved offline" else "Saved for offline"
                )
                is DownloadResult.Failure -> showSnack(result.reason)
            }
        }
    }

    fun removeDownloadedResource(resourceId: String) {
        viewModelScope.launch {
            downloader.removeResource(resourceId)
            showSnack("Removed download")
        }
    }

    // --- Pending Sync Queue ---

    private suspend fun enqueueSync(type: String, payload: JSONObject) {
        db.pendingSyncDao().enqueue(
            PendingSyncEntity(
                operationId = UUID.randomUUID().toString(),
                type = type,
                payloadJson = payload.toString(),
                createdAt = System.currentTimeMillis(),
                synced = false
            )
        )
        app.triggerImmediateSync()
    }

    fun triggerManualSync() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            try {
                val pending = db.pendingSyncDao().getPending()
                if (pending.isNotEmpty() && auth.isAuthenticated) {
                    val ops = JSONArray()
                    pending.forEach { op ->
                        val payload = try {
                            JSONObject(op.payloadJson)
                        } catch (_: Exception) {
                            JSONObject()
                        }
                        ops.put(
                            JSONObject().apply {
                                put("operationId", op.operationId)
                                put("type", op.type)
                                put("payload", payload)
                                put("createdAt", op.createdAt)
                            }
                        )
                    }
                    api.syncBatch(ops)
                    db.pendingSyncDao().markSynced(pending.map { it.operationId })
                    db.pendingSyncDao().pruneSynced()
                }
                refreshCatalog()
                refreshProgressOnly()
                prefs.setLastSyncAt(System.currentTimeMillis())
                showSnack("Sync complete")
            } catch (e: Exception) {
                app.triggerImmediateSync()
                showSnack(e.message ?: "Queued for sync")
            } finally {
                _uiState.update { it.copy(isSyncing = false) }
            }
        }
    }

    // --- Exams ---

    fun loadAttemptHistory() {
        if (!auth.isAuthenticated) return
        viewModelScope.launch {
            _uiState.update { it.copy(historyLoading = true) }
            try {
                val list = api.fetchAttempts()
                _uiState.update { it.copy(attemptHistory = list) }
            } catch (_: Exception) {
            } finally {
                _uiState.update { it.copy(historyLoading = false) }
            }
        }
    }

    suspend fun startExam(examId: String): Result<ExamSession> = try {
        Result.success(api.startExam(examId))
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun submitExam(attemptId: String, answers: Map<String, Int>): Result<AttemptResult> = try {
        val res = api.submitExam(attemptId, answers)
        refreshProgressOnly()
        Result.success(res)
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun fetchAttemptResult(attemptId: String): Result<AttemptResult> = try {
        Result.success(api.fetchAttempt(attemptId))
    } catch (e: Exception) {
        Result.failure(e)
    }

    // --- Leaderboard ---

    suspend fun fetchLeaderboard(period: String, myClassOnly: Boolean): Result<Pair<List<LeaderEntry>, LeaderEntry?>> = try {
        val level = if (myClassOnly) _uiState.value.profile?.levelId ?: _uiState.value.selectedLevelId else null
        Result.success(api.fetchLeaderboard(period, level))
    } catch (e: Exception) {
        Result.failure(e)
    }

    // --- AI Tutor ---

    fun askTutor(question: String) {
        val q = question.trim()
        if (q.isEmpty() || _uiState.value.tutorBusy) return
        val lastRef = _uiState.value.tutorMessages
            .asReversed()
            .firstOrNull { it.answer?.reference != null }
            ?.answer?.reference

        _uiState.update {
            it.copy(
                tutorMessages = it.tutorMessages + TutorChatMessage(fromMe = true, text = q),
                tutorBusy = true
            )
        }
        viewModelScope.launch {
            try {
                val answer = api.askTutor(q, prev = lastRef)
                _uiState.update {
                    it.copy(
                        tutorMessages = it.tutorMessages + TutorChatMessage(
                            fromMe = false,
                            text = answer.text,
                            answer = answer
                        ),
                        tutorBusy = false
                    )
                }
            } catch (e: Exception) {
                val fallback = findLocalNoteTutorAnswer(q)
                _uiState.update {
                    it.copy(
                        tutorMessages = it.tutorMessages + TutorChatMessage(
                            fromMe = false,
                            text = fallback?.text ?: (e.message ?: "Unable to reach AI Tutor."),
                            answer = fallback
                        ),
                        tutorBusy = false
                    )
                }
            }
        }
    }

    private fun findLocalNoteTutorAnswer(query: String): TutorAnswer? {
        val cat = _uiState.value.catalog ?: return null
        val terms = query.lowercase().split(Regex("\\s+")).filter { it.length > 2 }
        for (book in cat.books) {
            for (ch in book.chapters) {
                val notes = cat.notes[ch.id].orEmpty()
                notes.forEachIndexed { idx, sec ->
                    val hay = "${sec.heading} ${sec.text} ${ch.title}".lowercase()
                    if (terms.any { hay.contains(it) }) {
                        return TutorAnswer(
                            found = true,
                            heading = sec.heading,
                            text = sec.text,
                            reference = TutorReference(
                                bookId = book.id,
                                bookTitle = book.title,
                                subjectId = book.subjectId,
                                chapterId = ch.id,
                                chapterTitle = ch.title,
                                chapterNumber = ch.number,
                                section = idx,
                                page = sec.page
                            )
                        )
                    }
                }
            }
        }
        return null
    }

    // --- Dictionary & Translator ---

    fun searchDictionary(
        query: String = "",
        lang: String = "all",
        hskLevel: String = "",
        partOfSpeech: String = "",
        loadMore: Boolean = false
    ) {
        viewModelScope.launch {
            val cursor = if (loadMore) _uiState.value.dictionaryNextCursor else null
            _uiState.update { it.copy(dictionaryLoading = !loadMore) }
            try {
                val (entries, nextCursor, hasMore) = api.fetchDictionary(
                    query = query,
                    lang = lang,
                    hskLevel = hskLevel,
                    partOfSpeech = partOfSpeech,
                    cursor = cursor
                )
                _uiState.update {
                    it.copy(
                        dictionaryEntries = if (loadMore) it.dictionaryEntries + entries else entries,
                        dictionaryNextCursor = nextCursor,
                        dictionaryHasMore = hasMore,
                        dictionaryLoading = false
                    )
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(dictionaryLoading = false) }
            }
        }
    }

    fun loadDictionaryPersonalData() {
        if (_uiState.value.authUser == null) return
        viewModelScope.launch {
            try {
                val savedArr = api.fetchSavedVocabulary()
                val saved = List(savedArr.length()) { i ->
                    val o = savedArr.getJSONObject(i)
                    mapOf(
                        "id" to o.optString("id"),
                        "dictionary_entry_id" to o.optString("dictionary_entry_id"),
                        "source_language" to o.optString("source_language", "en"),
                        "target_language" to o.optString("target_language", "bn"),
                        "word" to o.optString("word"),
                        "phonetic" to o.optString("phonetic"),
                        "meaning" to o.optString("meaning"),
                        "hsk_level" to o.optString("hsk_level")
                    )
                }
                val histArr = api.fetchTranslationHistory()
                val hist = List(histArr.length()) { i ->
                    val o = histArr.getJSONObject(i)
                    mapOf(
                        "id" to o.optString("id"),
                        "source_language" to o.optString("source_language", "en"),
                        "target_language" to o.optString("target_language", "bn"),
                        "source_text" to o.optString("source_text"),
                        "translated_text" to o.optString("translated_text"),
                        "provider" to o.optString("provider")
                    )
                }
                _uiState.update { it.copy(savedVocabulary = saved, translationHistory = hist) }
            } catch (_: Exception) { }
        }
    }

    fun fetchLanguageInsights(text: String, sourceLang: String, targetLang: String) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            _uiState.update { it.copy(languageInsights = null, insightsLoading = false, insightsError = null) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(insightsLoading = true, insightsError = null) }
            try {
                val res = api.fetchLanguageInsights(clean, sourceLang, targetLang)
                val parsed = LanguageInsights.fromJson(res)
                _uiState.update { it.copy(languageInsights = parsed, insightsLoading = false, insightsError = null) }
            } catch (e: Exception) {
                _uiState.update { it.copy(insightsLoading = false, insightsError = e.message ?: "Could not load insights") }
            }
        }
    }

    fun translateText(text: String, sourceLang: String, targetLang: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(translating = true, translationError = null) }
            try {
                val res = api.translateText(clean, sourceLang, targetLang)
                val out = res.optString("translatedText", "")
                val resolvedSrc = res.optString("sourceLanguage", sourceLang)
                val resolvedTgt = res.optString("targetLanguage", targetLang)
                val detected = res.optString("detectedSourceLanguage", resolvedSrc)
                val provider = res.optString("provider", "online")
                _uiState.update {
                    it.copy(
                        translationOutput = out,
                        translationDetectedLang = detected,
                        translationProvider = provider,
                        translating = false
                    )
                }
                if (out.isNotBlank()) {
                    val nowMs = System.currentTimeMillis()
                    val histId = "th_${nowMs}_${(1000..9999).random()}"
                    if (_uiState.value.authUser != null) {
                        val histObj = org.json.JSONObject().apply {
                            put("id", histId)
                            put("source_language", resolvedSrc)
                            put("target_language", resolvedTgt)
                            put("source_text", clean)
                            put("translated_text", out)
                            put("provider", provider)
                            put("created_at", nowMs)
                            put("updated_at", nowMs)
                        }
                        runCatching { api.syncTranslationHistoryItem(histObj) }
                        loadDictionaryPersonalData()
                    } else {
                        val entryMap = mapOf(
                            "id" to histId,
                            "source_language" to resolvedSrc,
                            "target_language" to resolvedTgt,
                            "source_text" to clean,
                            "translated_text" to out,
                            "provider" to provider
                        )
                        val updated = (listOf(entryMap) + _uiState.value.translationHistory).take(100)
                        prefs.setGuestHistoryJson(serializeMapList(updated))
                        _uiState.update { it.copy(translationHistory = updated) }
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        translating = false,
                        translationError = e.message ?: "Translation failed"
                    )
                }
            }
        }
    }

    fun toggleSaveDictionaryEntry(entry: DictionaryEntry) {
        viewModelScope.launch {
            val existing = _uiState.value.savedVocabulary.find {
                it["dictionary_entry_id"] == entry.id || it["id"] == entry.id || it["id"] == "sv_${entry.id}"
            }
            val nowMs = System.currentTimeMillis()
            val meaning = listOf(entry.meaningEn, entry.meaningZh, entry.meaningBn, entry.meaningId)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            if (_uiState.value.authUser != null) {
                if (existing != null) {
                    val id = existing["id"] ?: return@launch
                    runCatching { api.deleteSavedVocabulary(id) }
                } else {
                    val obj = org.json.JSONObject().apply {
                        put("id", "sv_${entry.id}")
                        put("dictionary_entry_id", entry.id)
                        put("source_language", if (entry.language == "zh") "zh-Hans" else entry.language)
                        put("target_language", if (entry.language == "en") "bn" else "en")
                        put("word", entry.word)
                        put("phonetic", entry.phonetic)
                        put("meaning", meaning)
                        put("example", entry.example)
                        put("hsk_level", entry.hskLevel)
                        put("part_of_speech", entry.partOfSpeech)
                        put("created_at", nowMs)
                        put("updated_at", nowMs)
                    }
                    runCatching { api.upsertSavedVocabulary(obj) }
                }
                loadDictionaryPersonalData()
            } else {
                val next = if (existing != null) {
                    _uiState.value.savedVocabulary.filterNot { it["id"] == existing["id"] }
                } else {
                    val item = mapOf(
                        "id" to "sv_${entry.id}",
                        "dictionary_entry_id" to entry.id,
                        "source_language" to (if (entry.language == "zh") "zh-Hans" else entry.language),
                        "target_language" to (if (entry.language == "en") "bn" else "en"),
                        "word" to entry.word,
                        "phonetic" to entry.phonetic,
                        "meaning" to meaning,
                        "hsk_level" to entry.hskLevel
                    )
                    listOf(item) + _uiState.value.savedVocabulary
                }
                prefs.setGuestSavedVocabJson(serializeMapList(next))
                _uiState.update { it.copy(savedVocabulary = next) }
            }
        }
    }

    fun saveTranslationAsVocabulary(word: String, meaning: String, sourceLang: String, targetLang: String) {
        if (word.isBlank() || meaning.isBlank()) return
        viewModelScope.launch {
            val nowMs = System.currentTimeMillis()
            val id = "sv_tr_${nowMs}_${(1000..9999).random()}"
            if (_uiState.value.authUser != null) {
                val obj = org.json.JSONObject().apply {
                    put("id", id)
                    put("source_language", sourceLang)
                    put("target_language", targetLang)
                    put("word", word.take(200))
                    put("meaning", meaning.take(1000))
                    put("created_at", nowMs)
                    put("updated_at", nowMs)
                }
                runCatching { api.upsertSavedVocabulary(obj) }
                loadDictionaryPersonalData()
            } else {
                val item = mapOf(
                    "id" to id,
                    "dictionary_entry_id" to "",
                    "source_language" to sourceLang,
                    "target_language" to targetLang,
                    "word" to word.take(200),
                    "phonetic" to "",
                    "meaning" to meaning.take(1000),
                    "hsk_level" to ""
                )
                val next = listOf(item) + _uiState.value.savedVocabulary
                prefs.setGuestSavedVocabJson(serializeMapList(next))
                _uiState.update { it.copy(savedVocabulary = next) }
            }
            showSnack("Saved")
        }
    }

    fun deleteSavedVocabularyItem(id: String) {
        viewModelScope.launch {
            if (_uiState.value.authUser != null) {
                runCatching { api.deleteSavedVocabulary(id) }
                loadDictionaryPersonalData()
            } else {
                val next = _uiState.value.savedVocabulary.filterNot { it["id"] == id }
                prefs.setGuestSavedVocabJson(serializeMapList(next))
                _uiState.update { it.copy(savedVocabulary = next) }
            }
        }
    }

    fun deleteTranslationHistoryItem(id: String) {
        viewModelScope.launch {
            if (_uiState.value.authUser != null) {
                runCatching { api.deleteTranslationHistory(id) }
                loadDictionaryPersonalData()
            } else {
                val next = _uiState.value.translationHistory.filterNot { it["id"] == id }
                prefs.setGuestHistoryJson(serializeMapList(next))
                _uiState.update { it.copy(translationHistory = next) }
            }
        }
    }

    // --- Community ---

    fun loadFeed(
        reset: Boolean = false,
        category: String? = _uiState.value.feedCategory,
        query: String = _uiState.value.feedQuery
    ) {
        viewModelScope.launch {
            if (_uiState.value.feedLoading) return@launch
            _uiState.update { it.copy(feedLoading = true, feedError = null, feedCategory = category, feedQuery = query) }
            try {
                val before = if (reset) null else _uiState.value.feedNextCursor
                val (posts, next) = api.fetchFeed(before = before, category = category, query = query)
                _uiState.update { state ->
                    state.copy(
                        feedPosts = if (reset) posts else state.feedPosts + posts,
                        feedNextCursor = next,
                        feedLoading = false,
                        feedError = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(feedLoading = false, feedError = e.message ?: "Error") }
            }
        }
    }

    suspend fun createPost(
        text: String,
        category: String,
        pollQuestion: String?,
        pollOptions: List<String>?,
        attachments: List<PostAttachment>
    ): Boolean {
        return try {
            val res = api.createPost(text, category, pollQuestion, pollOptions, attachments)
            val xp = res.optInt("xpAwarded", 0)
            if (xp > 0) showSnack("+$xp XP")
            loadFeed(reset = true)
            true
        } catch (e: Exception) {
            showSnack(e.message ?: "Error")
            false
        }
    }

    fun toggleLike(post: Post) {
        viewModelScope.launch {
            try {
                val (liked, count) = api.toggleLike(post.id)
                _uiState.update { state ->
                    state.copy(
                        feedPosts = state.feedPosts.map {
                            if (it.id == post.id) it.copy(likedByMe = liked, likeCount = count) else it
                        }
                    )
                }
            } catch (e: Exception) {
                showSnack(e.message ?: "Error")
            }
        }
    }

    fun votePoll(post: Post, optionIndex: Int) {
        viewModelScope.launch {
            try {
                val poll = api.votePoll(post.id, optionIndex)
                _uiState.update { state ->
                    state.copy(
                        feedPosts = state.feedPosts.map {
                            if (it.id == post.id) it.copy(poll = poll) else it
                        }
                    )
                }
            } catch (e: Exception) {
                showSnack(e.message ?: "Error")
            }
        }
    }

    fun deletePost(postId: String) {
        viewModelScope.launch {
            try {
                api.deletePost(postId)
                _uiState.update { state ->
                    state.copy(feedPosts = state.feedPosts.filterNot { it.id == postId })
                }
            } catch (e: Exception) {
                showSnack(e.message ?: "Error")
            }
        }
    }

    fun blockUser(uid: String) {
        viewModelScope.launch {
            try {
                api.setBlock(uid, true)
                _uiState.update { state ->
                    state.copy(feedPosts = state.feedPosts.filterNot { it.authorUid == uid })
                }
                showSnack("User blocked")
            } catch (e: Exception) {
                showSnack(e.message ?: "Error")
            }
        }
    }

    fun reportTarget(targetType: String, targetId: String, reason: String) {
        viewModelScope.launch {
            try {
                api.reportTarget(targetType, targetId, reason)
                showSnack("Reported")
            } catch (e: Exception) {
                showSnack(e.message ?: "Error")
            }
        }
    }

    suspend fun fetchComments(postId: String): Result<List<Comment>> = try {
        Result.success(api.fetchComments(postId))
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun addComment(postId: String, text: String): Result<Comment> = try {
        val c = api.addComment(postId, text)
        _uiState.update { state ->
            state.copy(
                feedPosts = state.feedPosts.map {
                    if (it.id == postId) it.copy(commentCount = it.commentCount + 1) else it
                }
            )
        }
        Result.success(c)
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun deleteComment(commentId: String): Boolean = try {
        api.deleteComment(commentId)
        true
    } catch (_: Exception) {
        false
    }

    suspend fun fetchPublicProfile(uid: String): Result<PublicProfile> = try {
        Result.success(api.fetchPublicProfile(uid))
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun toggleFollow(uid: String, follow: Boolean): Boolean = try {
        api.setFollow(uid, follow)
        true
    } catch (_: Exception) {
        false
    }
}
