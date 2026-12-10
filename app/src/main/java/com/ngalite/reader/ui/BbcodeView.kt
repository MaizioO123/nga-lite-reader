package com.ngalite.reader.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.ngalite.reader.bbcode.Align
import com.ngalite.reader.bbcode.Bbcode
import com.ngalite.reader.bbcode.Block
import com.ngalite.reader.bbcode.Inline
import com.ngalite.reader.bbcode.InlineStyle
import com.ngalite.reader.bbcode.SmileyRepository
import com.ngalite.reader.data.ImageLoader
import com.ngalite.reader.data.LoadedImage
import com.ngalite.reader.data.MediaType
import com.ngalite.reader.ui.components.NgaAsyncImage
import com.ngalite.reader.ui.components.NgaGifImage

private val LocalVideoOpener = compositionLocalOf<(String) -> Unit> { {} }

@Composable
fun BbcodeView(
    blocks: List<Block>,
    smileys: SmileyRepository,
    modifier: Modifier = Modifier,
    onOpenImage: (String) -> Unit = {},
    onOpenVideo: (String) -> Unit = LocalVideoOpener.current,
) {
    CompositionLocalProvider(LocalVideoOpener provides onOpenVideo) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            blocks.forEach { block ->
                BbBlockView(block, smileys, onOpenImage)
            }
        }
    }
}

@Composable
private fun BbBlockView(
    block: Block,
    smileys: SmileyRepository,
    onOpenImage: (String) -> Unit,
) {
    when (block) {
        is Block.Paragraph -> ParagraphView(block, smileys)
        is Block.Quote -> QuoteView(block, smileys, onOpenImage)
        is Block.Image -> if (MediaType.isGifUrl(block.url)) {
            NgaGifImage(
                url = block.url,
                modifier = Modifier.fillMaxWidth(),
                onClick = { onOpenImage(block.url) },
            )
        } else {
            NgaAsyncImage(
                url = block.url,
                modifier = Modifier.fillMaxWidth(),
                contentScale = ContentScale.Fit,
                onClick = { onOpenImage(block.url) },
            )
        }
        is Block.Video -> VideoCard(block.url)
        is Block.BulletList -> BulletListView(block, smileys, onOpenImage)
        is Block.Collapse -> CollapseView(block, smileys, onOpenImage)
        is Block.Table -> TableView(block, smileys, onOpenImage)
        is Block.Code -> CodeView(block.text)
        Block.Divider -> HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

@Composable
private fun VideoCard(url: String) {
    val opener = LocalVideoOpener.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF151515))
            .clickable { opener(url) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Default.PlayArrow,
            contentDescription = "播放视频",
            tint = Color.White,
            modifier = Modifier.size(54.dp),
        )
        Text(
            text = "视频 · " + url.substringAfter("://").substringBefore('/'),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.68f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp),
        )
    }
}

@Composable
private fun ParagraphView(paragraph: Block.Paragraph, smileys: SmileyRepository) {
    val linkColor = MaterialTheme.colorScheme.primary
    val base = MaterialTheme.typography.bodyLarge
    val baseSize = base.fontSize
    val content = remember(paragraph, smileys, linkColor, baseSize) {
        buildParagraph(paragraph, smileys, linkColor, baseSize)
    }
    Text(
        text = content.first,
        style = base.copy(
            textAlign = when (paragraph.align) {
                Align.Center -> TextAlign.Center
                Align.End -> TextAlign.End
                Align.Start -> TextAlign.Start
            },
        ),
        inlineContent = content.second,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun buildParagraph(
    paragraph: Block.Paragraph,
    smileys: SmileyRepository,
    linkColor: Color,
    baseSize: androidx.compose.ui.unit.TextUnit,
): Pair<androidx.compose.ui.text.AnnotatedString, Map<String, InlineTextContent>> {
    val inlineContent = HashMap<String, InlineTextContent>()
    var smileyIndex = 0
    val text = buildAnnotatedString {
        paragraph.inlines.forEach { inline ->
            when (inline) {
                is Inline.Text -> {
                    val style = inline.style.toSpanStyle(baseSize)
                    val url = inline.style.link
                        ?: inline.style.threadId?.let { "https://bbs.nga.cn/read.php?tid=$it" }
                    if (url != null) {
                        withLink(
                            LinkAnnotation.Url(
                                url = url,
                                styles = TextLinkStyles(
                                    SpanStyle(
                                        color = linkColor,
                                        textDecoration = TextDecoration.Underline,
                                    )
                                ),
                            )
                        ) {
                            withStyle(style) { append(inline.text) }
                        }
                    } else {
                        withStyle(style) { append(inline.text) }
                    }
                }
                is Inline.Smiley -> {
                    val url = smileys.url(inline.group, inline.name)
                    if (url != null) {
                        val id = "smiley:${smileyIndex++}"
                        appendInlineContent(id, "[${inline.name}]")
                        inlineContent[id] = InlineTextContent(
                            Placeholder(1.45.em, 1.45.em, PlaceholderVerticalAlign.TextCenter)
                        ) {
                            SmileyImage(url)
                        }
                    } else {
                        append("[${inline.name}]")
                    }
                }
            }
        }
    }
    return text to inlineContent
}

@Composable
private fun SmileyImage(url: String) {
    val context = LocalContext.current
    val image by produceState<LoadedImage?>(initialValue = null, url) {
        value = ImageLoader.load(context, url, 128)
    }
    val loaded = image
    if (loaded != null) {
        Image(
            bitmap = loaded.bitmap.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
        )
    } else {
        Box(Modifier.fillMaxSize())
    }
}

@Composable
private fun QuoteView(
    quote: Block.Quote,
    smileys: SmileyRepository,
    onOpenImage: (String) -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(
                    color = accent.copy(alpha = 0.55f),
                    size = Size(3.dp.toPx(), size.height),
                )
            }
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(start = 14.dp, top = 10.dp, end = 10.dp, bottom = 12.dp),
    ) {
        BbcodeView(quote.blocks, smileys, onOpenImage = onOpenImage)
    }
}

@Composable
private fun BulletListView(
    list: Block.BulletList,
    smileys: SmileyRepository,
    onOpenImage: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        list.items.forEachIndexed { index, item ->
            Row(Modifier.fillMaxWidth()) {
                Text(
                    text = if (list.ordered) "${index + 1}." else "•",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.width(22.dp),
                )
                Column(Modifier.weight(1f)) {
                    BbcodeView(item, smileys, onOpenImage = onOpenImage)
                }
            }
        }
    }
}

@Composable
private fun CollapseView(
    collapse: Block.Collapse,
    smileys: SmileyRepository,
    onOpenImage: (String) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(true) }
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = collapse.title?.takeIf { it.isNotBlank() } ?: "折叠内容",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (expanded) {
            Box(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                BbcodeView(collapse.blocks, smileys, onOpenImage = onOpenImage)
            }
        }
    }
}

@Composable
private fun TableView(
    table: Block.Table,
    smileys: SmileyRepository,
    onOpenImage: (String) -> Unit,
) {
    val columns = table.rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(4.dp),
    ) {
        table.rows.forEachIndexed { rowIndex, row ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                for (column in 0 until columns) {
                    Box(Modifier.weight(1f).padding(5.dp)) {
                        if (column < row.size) {
                            BbcodeView(row[column], smileys, onOpenImage = onOpenImage)
                        }
                    }
                }
            }
            if (rowIndex != table.rows.lastIndex) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            }
        }
    }
}

@Composable
private fun CodeView(code: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(12.dp),
    ) {
        Text(
            text = code,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun InlineStyle.toSpanStyle(baseSize: androidx.compose.ui.unit.TextUnit): SpanStyle {
    val decorations = ArrayList<TextDecoration>(2)
    if (underline) decorations.add(TextDecoration.Underline)
    if (strike) decorations.add(TextDecoration.LineThrough)
    return SpanStyle(
        fontWeight = if (bold) FontWeight.Bold else null,
        fontStyle = if (italic) FontStyle.Italic else null,
        textDecoration = if (decorations.isEmpty()) null else TextDecoration.combine(decorations),
        color = color?.let { parseNgaColor(it) } ?: Color.Unspecified,
        fontSize = sizePercent?.let { baseSize * (it / 100f) }
            ?: androidx.compose.ui.unit.TextUnit.Unspecified,
    )
}

private val namedColors = mapOf(
    "red" to Color(0xFFFF0000),
    "blue" to Color(0xFF0000FF),
    "green" to Color(0xFF008000),
    "orange" to Color(0xFFFFA500),
    "silver" to Color(0xFFC0C0C0),
    "gray" to Color(0xFF808080),
    "grey" to Color(0xFF808080),
    "darkred" to Color(0xFF8B0000),
    "crimson" to Color(0xFFDC143C),
    "tomato" to Color(0xFFFF6347),
    "chocolate" to Color(0xFFD2691E),
    "goldenrod" to Color(0xFFDAA520),
    "purple" to Color(0xFF800080),
    "navy" to Color(0xFF000080),
    "teal" to Color(0xFF008080),
    "olive" to Color(0xFF808000),
    "lime" to Color(0xFF00FF00),
    "aqua" to Color(0xFF00FFFF),
    "fuchsia" to Color(0xFFFF00FF),
    "pink" to Color(0xFFFFC0CB),
    "skyblue" to Color(0xFF87CEEB),
    "royalblue" to Color(0xFF4169E1),
    "sandybrown" to Color(0xFFF4A460),
    "yellowgreen" to Color(0xFF9ACD32),
    "white" to Color(0xFFFFFFFF),
    "black" to Color(0xFF000000),
    "yellow" to Color(0xFFFFFF00),
)

fun parseNgaColor(raw: String): Color? {
    val value = raw.trim().lowercase()
    namedColors[value]?.let { return it }
    if (value.startsWith("#")) {
        val hex = value.substring(1)
        return try {
            when (hex.length) {
                3 -> {
                    val r = hex[0].digitToInt(16) * 17
                    val g = hex[1].digitToInt(16) * 17
                    val b = hex[2].digitToInt(16) * 17
                    Color(r, g, b)
                }
                6 -> Color(hex.toLong(16) or 0xFF000000)
                8 -> Color(hex.toLong(16))
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }
    val rgb = Regex("""rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)""").find(value)
    if (rgb != null) {
        val r = rgb.groupValues[1].toIntOrNull()?.coerceIn(0, 255) ?: return null
        val g = rgb.groupValues[2].toIntOrNull()?.coerceIn(0, 255) ?: return null
        val b = rgb.groupValues[3].toIntOrNull()?.coerceIn(0, 255) ?: return null
        return Color(r, g, b)
    }
    return null
}
