package com.melox.player.ui.screen.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.fromHtml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.html.HtmlGenerator
import org.intellij.markdown.parser.MarkdownParser
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ReleaseNotes(
    notes: String,
    modifier: Modifier = Modifier,
) {
    if (notes.isBlank()) return
    val uriHandler = LocalUriHandler.current
    val text by produceState(AnnotatedString(""), notes, uriHandler) {
        value = AnnotatedString("")
        val html = withContext(Dispatchers.Default) {
            runCatching { markdownHtml(notes) }.getOrNull()
        }
        value = try {
            if (html == null) AnnotatedString(notes) else AnnotatedString.fromHtml(
                html,
                linkInteractionListener = { link ->
                    val url = (link as? LinkAnnotation.Url)?.url
                    if (url != null && url.startsWith("https://")) {
                        runCatching { uriHandler.openUri(url) }.getOrNull()
                    }
                },
            )
        } catch (_: IllegalArgumentException) {
            AnnotatedString(notes)
        }
    }
    Text(
        text = text,
        modifier = modifier,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

internal fun markdownHtml(markdown: String): String {
    if (markdown.isBlank()) return ""
    val normalized = markdown.replace("\r\n", "\n").replace('\r', '\n')
    val flavour = GFMFlavourDescriptor()
    val tree = MarkdownParser(flavour).buildMarkdownTreeFromString(normalized)
    return HtmlGenerator(normalized, tree, flavour).generateHtml()
}
