package com.aokabi.android.droidwing.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aokabi.android.droidwing.eb.SearchMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { System, Light, Dark }

data class Settings(
    val searchMode: SearchMode = SearchMode.StartsWith,
    /** Max hits per dictionary; 0 means "use each dictionary's own limit". */
    val maxHits: Int = 0,
    val voiceSearchLanguage: String = "ja-JP",
    val focusSearchOnStart: Boolean = false,
    val swipeBetweenEntries: Boolean = true,
    val inlineImages: Boolean = false,
    /** Article text size in percent. */
    val textZoom: Int = 100,
    val themeMode: ThemeMode = ThemeMode.System,
    /** Extra folders scanned for dictionaries, in addition to app storage. */
    val dictionaryFolders: Set<String> = emptySet(),
    /** Whether the how-to dialog has been shown on first launch. */
    val helpShown: Boolean = false,
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val searchMode = stringPreferencesKey("search_mode")
        val maxHits = intPreferencesKey("max_hits")
        val voiceSearchLanguage = stringPreferencesKey("voice_search_language")
        val focusSearchOnStart = booleanPreferencesKey("focus_search_on_start")
        val swipeBetweenEntries = booleanPreferencesKey("swipe_between_entries")
        val inlineImages = booleanPreferencesKey("inline_images")
        val textZoom = intPreferencesKey("text_zoom")
        val themeMode = stringPreferencesKey("theme_mode")
        val dictionaryFolders = stringSetPreferencesKey("dictionary_folders")
        val helpShown = booleanPreferencesKey("help_shown")
    }

    val settings: Flow<Settings> = context.dataStore.data.map(::fromPreferences)

    suspend fun current(): Settings = settings.first()

    suspend fun update(transform: (Settings) -> Settings) {
        context.dataStore.edit { p ->
            val s = transform(fromPreferences(p))
            p[Keys.searchMode] = s.searchMode.name
            p[Keys.maxHits] = s.maxHits
            p[Keys.voiceSearchLanguage] = s.voiceSearchLanguage
            p[Keys.focusSearchOnStart] = s.focusSearchOnStart
            p[Keys.swipeBetweenEntries] = s.swipeBetweenEntries
            p[Keys.inlineImages] = s.inlineImages
            p[Keys.textZoom] = s.textZoom
            p[Keys.themeMode] = s.themeMode.name
            p[Keys.dictionaryFolders] = s.dictionaryFolders
            p[Keys.helpShown] = s.helpShown
        }
    }

    private fun fromPreferences(p: Preferences): Settings {
        val defaults = Settings()
        return Settings(
            searchMode = p[Keys.searchMode].toEnum(defaults.searchMode),
            maxHits = p[Keys.maxHits] ?: defaults.maxHits,
            voiceSearchLanguage = p[Keys.voiceSearchLanguage] ?: defaults.voiceSearchLanguage,
            focusSearchOnStart = p[Keys.focusSearchOnStart] ?: defaults.focusSearchOnStart,
            swipeBetweenEntries = p[Keys.swipeBetweenEntries] ?: defaults.swipeBetweenEntries,
            inlineImages = p[Keys.inlineImages] ?: defaults.inlineImages,
            textZoom = p[Keys.textZoom] ?: defaults.textZoom,
            themeMode = p[Keys.themeMode].toEnum(defaults.themeMode),
            dictionaryFolders = p[Keys.dictionaryFolders] ?: defaults.dictionaryFolders,
            helpShown = p[Keys.helpShown] ?: defaults.helpShown,
        )
    }

    private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
        this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default
}
