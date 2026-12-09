package com.aokabi.android.droidwing.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.aokabi.android.droidwing.R
import com.aokabi.android.droidwing.data.WebDictionaryPresets

@Database(
    entities = [BookEntity::class, DictionaryEntity::class, ArticleEntity::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun books(): BookDao
    abstract fun dictionaries(): DictionaryDao
    abstract fun articles(): ArticleDao

    companion object {
        // The pre-1.0 app used "droidwing.db"; keep the new schema separate so
        // that an old database (if any) can still be imported as a backup.
        const val NAME = "droidwing2.db"

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .addCallback(seedCallback(context))
                .build()

        /**
         * Adds Wikipedia in the device language when the database is first
         * created, so a new install can search without EPWING dictionaries.
         * Runs only once: a deleted Wikipedia is not added back.
         */
        fun seedCallback(context: Context) = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                val japanese = context.resources.configuration.locales[0].language == "ja"
                val name = if (japanese) R.string.preset_wikipedia_ja else R.string.preset_wikipedia_en
                val preset = WebDictionaryPresets.first { it.name == name }
                db.insert(
                    "dictionaries",
                    SQLiteDatabase.CONFLICT_ABORT,
                    ContentValues().apply {
                        put("type", DictionaryType.Web.name)
                        put("name", context.getString(name))
                        put("enabled", true)
                        put("sortOrder", 0)
                        put("maxHits", DictionaryEntity.DEFAULT_MAX_HITS)
                        put("urlTemplate", preset.urlTemplate)
                        put("openExternally", preset.openExternally)
                        put("httpMethod", HttpMethod.Get.name)
                    },
                )
            }
        }
    }
}
