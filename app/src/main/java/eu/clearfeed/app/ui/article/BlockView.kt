package eu.clearfeed.app.ui.article

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import eu.clearfeed.app.R
import eu.clearfeed.app.core.article.Block
import eu.clearfeed.app.core.article.RichText
import eu.clearfeed.app.core.article.Span
import eu.clearfeed.app.ui.SectionTitle
import eu.clearfeed.app.ui.theme.Plain

val ArticleEdge = 26.dp
private val Body = TextStyle(fontFamily = Plain, fontSize = 16.sp, lineHeight = 1.65.em)

/** Smaller pictures are icons and keep their size. */
private const val ICON_PX = 300

@Composable
fun BlockView(block: Block, open: (String) -> Unit) {
    val ink = if (isSystemInDarkTheme()) Color.White else Color(0xFF24445C)
    val edge = Modifier.padding(horizontal = ArticleEdge)
    when (block) {
        is Block.Heading -> Text(block.text.annotated(open), edge.padding(top = 26.dp).semantics { heading() }, style = SectionTitle)
        is Block.Paragraph -> Text(block.text.annotated(open), edge.padding(top = 16.dp), ink, style = Body)
        is Block.ListItem -> Row(edge.padding(start = 20.dp * minOf(block.depth, 4), top = 8.dp)) {
            Text(block.number?.let { "$it." } ?: "•", Modifier.widthIn(min = 22.dp).padding(end = 6.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = Body)
            Text(block.text.annotated(open), color = ink, style = Body)
        }
        is Block.Quote -> Row(edge.padding(top = 16.dp).height(IntrinsicSize.Min)) {
            Spacer(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.outlineVariant))
            Text(block.text.annotated(open), Modifier.padding(start = 16.dp), ink, style = Body)
        }
        is Block.Code -> Box(edge.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).horizontalScroll(rememberScrollState())) {
            Text(block.text, Modifier.padding(14.dp), ink, fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp)
        }
        is Block.Image -> Picture(block)
        is Block.LinkOut -> Box(
            edge.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable { open(block.url) }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            Alignment.CenterStart,
        ) { Text(stringResource(R.string.view_in_browser, block.label), fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
    }
}

/**
 * Takes no room until there is a picture, and none at all if there never is one.
 * Once its size is known, the room stays reserved, so that the text does not jump when the picture comes back.
 */
@Composable
private fun Picture(image: Block.Image) {
    var width by rememberSaveable(image.url) { mutableStateOf<Float?>(null) }
    var height by rememberSaveable(image.url) { mutableStateOf<Float?>(null) }
    var failed by remember(image.url) { mutableStateOf(false) }
    if (failed) return
    val loaded = width
    val tall = height
    Column(if (loaded == null) Modifier else Modifier.padding(start = ArticleEdge, end = ArticleEdge, top = 20.dp, bottom = 4.dp)) {
        val wide = loaded == null || loaded >= ICON_PX
        val room = when {
            loaded == null || tall == null -> Modifier.fillMaxWidth()
            wide -> Modifier.fillMaxWidth().aspectRatio(loaded / tall)
            else -> with(LocalDensity.current) { Modifier.size(loaded.toDp(), tall.toDp()) }
        }
        AsyncImage(
            image.url, contentDescription = image.alt.ifEmpty { null }, modifier = room.clip(RoundedCornerShape(12.dp)),
            onSuccess = {
                val size = it.result.image
                if (width == null && size.width > 0 && size.height > 0) { width = size.width.toFloat(); height = size.height.toFloat() }
            },
            onError = { failed = true },
            contentScale = if (wide) ContentScale.FillWidth else ContentScale.Fit,
        )
        if (loaded != null && image.caption != null) {
            Text(image.caption, Modifier.padding(top = 8.dp), MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

@Composable
private fun RichText.annotated(open: (String) -> Unit): AnnotatedString {
    val link = SpanStyle(color = MaterialTheme.colorScheme.secondary, textDecoration = TextDecoration.Underline)
    val code = MaterialTheme.colorScheme.surfaceContainerHigh
    return remember(this, link, code) {
        buildAnnotatedString {
            append(text)
            for (span in spans) when (span.kind) {
                Span.Kind.BOLD -> addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), span.start, span.end)
                Span.Kind.ITALIC -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), span.start, span.end)
                Span.Kind.CODE -> addStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 0.9.em, background = code), span.start, span.end)
                Span.Kind.LINK -> span.href?.let { url -> addLink(LinkAnnotation.Url(url, TextLinkStyles(link)) { open(url) }, span.start, span.end) }
            }
        }
    }
}
