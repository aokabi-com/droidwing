package com.aokabi.android.droidwing.ui.article

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.widget.Toast
import androidx.core.content.FileProvider
import com.aokabi.android.droidwing.R
import com.aokabi.android.droidwing.appContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Plays sound and movie resources embedded in dictionaries. */
object MediaActions {
    private var player: MediaPlayer? = null

    suspend fun playSound(context: Context, target: ArticleHtml.Target.Sound) {
        val container = context.appContainer
        val data = container.library.wave(target.dictionaryId, target.start, target.end)
        if (data == null) {
            Toast.makeText(context, R.string.media_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        val file = withContext(Dispatchers.IO) {
            container.mediaCacheDir.mkdirs()
            File(container.mediaCacheDir, "sound.wav").apply { writeBytes(data) }
        }
        player?.release()
        player = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build(),
            )
            setDataSource(file.path)
            setOnCompletionListener { it.release(); if (player === it) player = null }
            setOnErrorListener { mp, _, _ -> mp.release(); if (player === mp) player = null; true }
            prepareAsync()
            setOnPreparedListener { it.start() }
        }
    }

    suspend fun openMovie(context: Context, target: ArticleHtml.Target.Movie) {
        val container = context.appContainer
        val path = container.library.moviePath(target.dictionaryId, target.codes)
        val source = path?.let(::File)?.takeIf { it.canRead() }
        if (source == null) {
            Toast.makeText(context, R.string.media_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        // Copy into our cache so it can be shared through FileProvider.
        val copy = withContext(Dispatchers.IO) {
            container.mediaCacheDir.mkdirs()
            File(container.mediaCacheDir, "movie.mpg").also { source.copyTo(it, overwrite = true) }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", copy)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "video/mpeg")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.no_app_for_media, Toast.LENGTH_SHORT).show()
        }
    }
}
