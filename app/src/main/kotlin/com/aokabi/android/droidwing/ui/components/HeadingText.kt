package com.aokabi.android.droidwing.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import com.aokabi.android.droidwing.appContainer
import com.aokabi.android.droidwing.eb.Heading

/** Renders a dictionary heading, drawing gaiji with the dictionary's font. */
@Composable
fun HeadingText(
    heading: Heading,
    dictionaryId: Long,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    maxLines: Int = Int.MAX_VALUE,
) {
    val gaiji = heading.segments.filterIsInstance<Heading.Gaiji>().distinct()
    if (gaiji.isEmpty()) {
        Text(heading.plainText, modifier, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        return
    }

    val text = buildAnnotatedString {
        for (segment in heading.segments) {
            when (segment) {
                is Heading.Text -> append(segment.text)
                is Heading.Gaiji -> appendInlineContent(key(segment), "\u3013")
            }
        }
    }
    val inline = gaiji.associate { g ->
        key(g) to InlineTextContent(
            Placeholder(if (g.wide) 1.em else 0.5.em, 1.em, PlaceholderVerticalAlign.TextCenter),
        ) { GaijiImage(dictionaryId, g) }
    }
    Text(
        text,
        modifier.semantics { contentDescription = heading.plainText },
        style = style,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        inlineContent = inline,
    )
}

private fun key(g: Heading.Gaiji) = "${if (g.wide) 'w' else 'n'}${g.code}"

@Composable
private fun GaijiImage(dictionaryId: Long, gaiji: Heading.Gaiji) {
    val cache = LocalContext.current.appContainer.gaiji
    var image by remember(dictionaryId, gaiji) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(dictionaryId, gaiji) {
        image = cache.bitmap(dictionaryId, gaiji.wide, gaiji.code)?.asImageBitmap()
    }
    image?.let {
        Image(
            it,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            colorFilter = ColorFilter.tint(LocalContentColor.current),
        )
    }
}
