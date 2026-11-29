package com.sanzar.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.sanzarDataStore: DataStore<Preferences> by preferencesDataStore(name = "sanzar_prefs")

const val DAILY_GOAL_MIN = 5
const val DAILY_GOAL_MAX = 240

data class UserPrefState(
    val onboarded: Boolean = false,
    val themeMode: String = "light",
    val language: String = "bn",
    val selectedLevelId: String? = null,
    val guestMode: Boolean = false,
    val catalogEtag: String? = null,
    val catalogJson: String? = null,
    val lastSyncAt: Long = 0L,
    val dailyGoalMinutes: Int? = null,
    val selectedTargetLang: String? = null,
    val guestDisplayName: String = "Guest Learner",
    val guestInstitution: String = "",
    val guestGroup: String = "",
    val guestSavedVocabJson: String = "[]",
    val guestHistoryJson: String = "[]"
)

class UserPreferences(private val context: Context) {
    private object Keys {
        val ONBOARDED = booleanPreferencesKey("onboarded")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LANGUAGE = stringPreferencesKey("language")
        val SELECTED_LEVEL_ID = stringPreferencesKey("selected_level_id")
        val GUEST_MODE = booleanPreferencesKey("guest_mode")
        val CATALOG_ETAG = stringPreferencesKey("catalog_etag")
        val CATALOG_JSON = stringPreferencesKey("catalog_json")
        val LAST_SYNC_AT = longPreferencesKey("last_sync_at")
        val DAILY_GOAL_MINUTES = intPreferencesKey("daily_goal_minutes")
        val SELECTED_TARGET_LANG = stringPreferencesKey("selected_target_lang")
        val GUEST_DISPLAY_NAME = stringPreferencesKey("guest_display_name")
        val GUEST_INSTITUTION = stringPreferencesKey("guest_institution")
        val GUEST_GROUP = stringPreferencesKey("guest_group")
        val GUEST_SAVED_VOCAB_JSON = stringPreferencesKey("guest_saved_vocab_json")
        val GUEST_HISTORY_JSON = stringPreferencesKey("guest_history_json")
    }

    val state: Flow<UserPrefState> = context.sanzarDataStore.data.map { prefs ->
        val rawTheme = prefs[Keys.THEME_MODE]
        UserPrefState(
            onboarded = prefs[Keys.ONBOARDED] ?: false,
            themeMode = if (rawTheme == "dark") "dark" else "light",
            language = prefs[Keys.LANGUAGE] ?: "bn",
            selectedLevelId = prefs[Keys.SELECTED_LEVEL_ID],
            guestMode = prefs[Keys.GUEST_MODE] ?: false,
            catalogEtag = prefs[Keys.CATALOG_ETAG],
            catalogJson = prefs[Keys.CATALOG_JSON],
            lastSyncAt = prefs[Keys.LAST_SYNC_AT] ?: 0L,
            dailyGoalMinutes = prefs[Keys.DAILY_GOAL_MINUTES],
            selectedTargetLang = prefs[Keys.SELECTED_TARGET_LANG],
            guestDisplayName = prefs[Keys.GUEST_DISPLAY_NAME] ?: "Guest Learner",
            guestInstitution = prefs[Keys.GUEST_INSTITUTION] ?: "",
            guestGroup = prefs[Keys.GUEST_GROUP] ?: "",
            guestSavedVocabJson = prefs[Keys.GUEST_SAVED_VOCAB_JSON] ?: "[]",
            guestHistoryJson = prefs[Keys.GUEST_HISTORY_JSON] ?: "[]"
        )
    }

    suspend fun setOnboarded(value: Boolean) {
        context.sanzarDataStore.edit { it[Keys.ONBOARDED] = value }
    }

    suspend fun setThemeMode(mode: String) {
        context.sanzarDataStore.edit { it[Keys.THEME_MODE] = mode }
    }

    suspend fun setLanguage(lang: String) {
        context.sanzarDataStore.edit { it[Keys.LANGUAGE] = lang }
    }

    suspend fun setSelectedLevelId(levelId: String?) {
        context.sanzarDataStore.edit {
            if (levelId.isNullOrBlank()) it.remove(Keys.SELECTED_LEVEL_ID)
            else it[Keys.SELECTED_LEVEL_ID] = levelId
        }
    }

    suspend fun setGuestMode(enabled: Boolean) {
        context.sanzarDataStore.edit { it[Keys.GUEST_MODE] = enabled }
    }

    suspend fun setDailyGoalMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(DAILY_GOAL_MIN, DAILY_GOAL_MAX)
        context.sanzarDataStore.edit { it[Keys.DAILY_GOAL_MINUTES] = clamped }
    }

    suspend fun setSelectedTargetLang(code: String) {
        context.sanzarDataStore.edit { it[Keys.SELECTED_TARGET_LANG] = code }
    }

    suspend fun updateGuestProfile(
        displayName: String? = null,
        institution: String? = null,
        group: String? = null,
        levelId: String? = null
    ) {
        context.sanzarDataStore.edit {
            if (displayName != null) it[Keys.GUEST_DISPLAY_NAME] = displayName.trim().ifBlank { "Guest Learner" }
            if (institution != null) it[Keys.GUEST_INSTITUTION] = institution.trim()
            if (group != null) it[Keys.GUEST_GROUP] = group.trim()
            if (levelId != null) {
                if (levelId.isBlank()) it.remove(Keys.SELECTED_LEVEL_ID)
                else it[Keys.SELECTED_LEVEL_ID] = levelId
            }
        }
    }

    suspend fun resetGuestProfile() {
        context.sanzarDataStore.edit {
            it[Keys.GUEST_DISPLAY_NAME] = "Guest Learner"
            it[Keys.GUEST_INSTITUTION] = ""
            it[Keys.GUEST_GROUP] = ""
        }
    }

    suspend fun setGuestSavedVocabJson(json: String) {
        context.sanzarDataStore.edit { it[Keys.GUEST_SAVED_VOCAB_JSON] = json }
    }

    suspend fun setGuestHistoryJson(json: String) {
        context.sanzarDataStore.edit { it[Keys.GUEST_HISTORY_JSON] = json }
    }

    suspend fun clearGuestDictionaryData() {
        context.sanzarDataStore.edit {
            it[Keys.GUEST_SAVED_VOCAB_JSON] = "[]"
            it[Keys.GUEST_HISTORY_JSON] = "[]"
        }
    }

    suspend fun saveCatalogCache(json: String, etag: String?) {
        context.sanzarDataStore.edit {
            it[Keys.CATALOG_JSON] = json
            if (etag != null) it[Keys.CATALOG_ETAG] = etag
        }
    }

    suspend fun setLastSyncAt(epochMillis: Long) {
        context.sanzarDataStore.edit { it[Keys.LAST_SYNC_AT] = epochMillis }
    }

    suspend fun clearAuthBoundData() {
        context.sanzarDataStore.edit {
            it[Keys.GUEST_MODE] = false
        }
    }
}
