package com.aokabi.android.droidwing.ui.article

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.aokabi.android.droidwing.AppContainer
import com.aokabi.android.droidwing.appContainer
import com.aokabi.android.droidwing.data.WebRequest
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream

/** What a WebView shows: a rendered EPWING entry or a web page. */
sealed interface WebContent {
    data class Html(val dictionaryId: Long, val html: String) : WebContent
    data class Url(val request: WebRequest) : WebContent
}

/**
 * Hosts a WebView. Resources referenced by EPWING entries are served from
 * the dictionary via [WebViewClient.shouldInterceptRequest]; clicks on
 * entry links are reported through [onTarget].
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ArticleWebView(
    content: WebContent,
    textZoom: Int,
    darkTheme: Boolean,
    onTarget: (ArticleHtml.Target) -> Unit,
    modifier: Modifier = Modifier,
    onWebViewCreated: (WebView) -> Unit = {},
    onPageChanged: (WebView) -> Unit = {},
) {
    val currentOnTarget by rememberUpdatedState(onTarget)
    val currentOnPageChanged by rememberUpdatedState(onPageChanged)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(Color.TRANSPARENT)
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webViewClient = DictionaryWebViewClient(
                    context.appContainer,
                    onTarget = { currentOnTarget(it) },
                    onPageFinished = { currentOnPageChanged(it) },
                )
                onWebViewCreated(this)
            }
        },
        update = { view ->
            view.settings.textZoom = textZoom
            val isWeb = content is WebContent.Url
            view.settings.javaScriptEnabled = isWeb
            view.settings.domStorageEnabled = isWeb
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                // EPWING pages are styled for the theme; only darken web pages.
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(view.settings, isWeb && darkTheme)
            }
            if (view.tag != content) {
                view.tag = content
                when (content) {
                    is WebContent.Html -> view.loadDataWithBaseURL(
                        ArticleHtml.baseUrl(content.dictionaryId), content.html, "text/html", "utf-8", null,
                    )
                    is WebContent.Url -> content.request.let { r ->
                        if (r.postBody != null) view.postUrl(r.url, r.postBody.toByteArray())
                        else view.loadUrl(r.url, r.headers)
                    }
                }
            }
        },
    )
}

private class DictionaryWebViewClient(
    private val container: AppContainer,
    private val onTarget: (ArticleHtml.Target) -> Unit,
    private val onPageFinished: (WebView) -> Unit,
) : WebViewClient() {

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val target = ArticleHtml.parse(request.url.toString()) ?: return null
        // Called on a WebView background thread.
        val (mime, data) = runBlocking {
            when (target) {
                is ArticleHtml.Target.Font ->
                    "image/png" to container.gaiji.png(target.dictionaryId, target.wide, target.code)
                is ArticleHtml.Target.ColorGraphic ->
                    (if (target.jpeg) "image/jpeg" else "image/bmp") to
                        container.library.colorGraphic(target.dictionaryId, target.position)
                is ArticleHtml.Target.MonoGraphic ->
                    "image/bmp" to container.library.monoGraphic(
                        target.dictionaryId, target.position, target.width, target.height,
                    )
                else -> "text/plain" to null
            }
        }
        if (data == null) {
            return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }
        return WebResourceResponse(mime, null, ByteArrayInputStream(data))
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val url = request.url
        ArticleHtml.parse(url.toString())?.let {
            onTarget(it)
            return true
        }
        val content = view.tag
        if (content is WebContent.Url && isSameSite(Uri.parse(content.request.url), url)) {
            return false
        }
        openExternally(view.context, url)
        return true
    }

    override fun onPageFinished(view: WebView, url: String?) {
        onPageFinished(view)
    }
}

/** Compares registrable-ish domains (last two labels, three for `*.co.jp` style). */
internal fun isSameSite(a: Uri, b: Uri): Boolean {
    fun site(host: String?): String? {
        val labels = host?.lowercase()?.split('.') ?: return null
        val keep = if (labels.size >= 3 && labels[labels.size - 2].length <= 3 && labels.last().length == 2) 3 else 2
        return labels.takeLast(keep).joinToString(".")
    }
    return site(a.host) != null && site(a.host) == site(b.host)
}

fun openExternally(context: Context, uri: Uri) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // No browser; ignore.
    }
}
