package com.aokabi.android.droidwing

import android.app.Application
import android.content.Context
import com.aokabi.android.droidwing.data.ArticleRepository
import com.aokabi.android.droidwing.data.BackupManager
import com.aokabi.android.droidwing.data.DictionaryLibrary
import com.aokabi.android.droidwing.data.GaijiCache
import com.aokabi.android.droidwing.data.SettingsRepository
import com.aokabi.android.droidwing.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/** Manually wired application-wide objects. */
class AppContainer(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val database = AppDatabase.create(context)
    val settings = SettingsRepository(context)

    /** Dictionaries placed here need no storage permission (e.g. `adb push`). */
    val defaultDictionaryFolder: File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "dictionaries")

    val library = DictionaryLibrary(database, settings, defaultDictionaryFolder, scope)
    val articles = ArticleRepository(database.articles(), library)
    val gaiji = GaijiCache(library)
    val backup = BackupManager(database, settings, library, File(context.cacheDir, "backup"))
    val mediaCacheDir = File(context.cacheDir, "media")
}

class DroidWingApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.scope.launch { container.library.refresh() }
    }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as DroidWingApp).container
