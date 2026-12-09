package com.aokabi.android.droidwing.data

import androidx.annotation.StringRes
import com.aokabi.android.droidwing.R

data class WebDictionaryPreset(
    @param:StringRes val name: Int,
    val urlTemplate: String,
    /** Services that should not be shown inside the app's WebView default to the browser. */
    val openExternally: Boolean = false,
)

/**
 * Web dictionaries offered when adding one. Revised in 2026 from the 0.9
 * list: discontinued services (Yahoo! 辞書, goo 辞書, Google+, ...) were removed.
 * 英辞郎 on the WEB is deliberately absent: ALC's terms forbid meta-search
 * from search boxes outside its own site without permission.
 */
val WebDictionaryPresets = listOf(
    WebDictionaryPreset(R.string.preset_wikipedia_ja, "https://ja.wikipedia.org/w/index.php?search=%s"),
    WebDictionaryPreset(R.string.preset_wikipedia_en, "https://en.wikipedia.org/w/index.php?search=%s"),
    WebDictionaryPreset(R.string.preset_wiktionary_ja, "https://ja.wiktionary.org/w/index.php?search=%s"),
    WebDictionaryPreset(R.string.preset_wiktionary_en, "https://en.wiktionary.org/w/index.php?search=%s"),
    WebDictionaryPreset(R.string.preset_kotobank, "https://kotobank.jp/search?q=%s"),
    WebDictionaryPreset(R.string.preset_weblio, "https://www.weblio.jp/content/%s"),
    WebDictionaryPreset(R.string.preset_weblio_english, "https://ejje.weblio.jp/content/%s"),
    WebDictionaryPreset(R.string.preset_weblio_thesaurus, "https://thesaurus.weblio.jp/content/%s"),
    WebDictionaryPreset(R.string.preset_cambridge, "https://dictionary.cambridge.org/search/direct/?datasetsearch=english&q=%s"),
    WebDictionaryPreset(R.string.preset_merriam_webster, "https://www.merriam-webster.com/dictionary/%s"),
    WebDictionaryPreset(R.string.preset_jisho, "https://jisho.org/search/%s"),
    WebDictionaryPreset(R.string.preset_etymonline, "https://www.etymonline.com/search?q=%s"),
    WebDictionaryPreset(R.string.preset_oxford_learners, "https://www.oxfordlearnersdictionaries.com/search/english/direct/?q=%s", openExternally = true),
    WebDictionaryPreset(R.string.preset_longman, "https://www.ldoceonline.com/search/english/direct/?q=%s", openExternally = true),
    WebDictionaryPreset(R.string.preset_google, "https://www.google.com/search?q=%s", openExternally = true),
    WebDictionaryPreset(R.string.preset_google_images, "https://www.google.com/search?tbm=isch&q=%s", openExternally = true),
    WebDictionaryPreset(R.string.preset_google_maps, "https://www.google.com/maps/search/%s", openExternally = true),
    WebDictionaryPreset(R.string.preset_google_translate, "https://translate.google.com/?sl=auto&tl=ja&text=%s", openExternally = true),
    WebDictionaryPreset(R.string.preset_deepl, "https://www.deepl.com/translator#en/ja/%s", openExternally = true),
    WebDictionaryPreset(R.string.preset_reverso_context, "https://context.reverso.net/translation/english-japanese/%s", openExternally = true),
    WebDictionaryPreset(R.string.preset_youglish, "https://youglish.com/pronounce/%s/english", openExternally = true),
    WebDictionaryPreset(R.string.preset_google_scholar, "https://scholar.google.com/scholar?q=%s", openExternally = true),
    WebDictionaryPreset(R.string.preset_amazon_jp, "https://www.amazon.co.jp/s?k=%s", openExternally = true),
)
