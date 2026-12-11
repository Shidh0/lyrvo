package com.lyrvo.app.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import com.lyrvo.app.lyrics.Lyrics

/** "Lyrics from X · submitted by Y", with both parts linked when a URL is known. */
fun creditText(lyrics: Lyrics): AnnotatedString = buildAnnotatedString {
    val a = lyrics.attribution
    appendLink("Lyrics from ${a.sourceName}", a.sourceUrl)
    a.submitterName?.let { name ->
        append(" · submitted by ")
        appendLink(name, a.submitterUrl)
    }
}

internal fun AnnotatedString.Builder.appendLink(text: String, url: String?) {
    if (url == null) {
        append(text)
        return
    }
    withLink(LinkAnnotation.Url(url)) {
        withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) {
            append(text)
        }
    }
}
