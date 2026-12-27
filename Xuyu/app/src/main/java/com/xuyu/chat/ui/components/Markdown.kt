package com.xuyu.chat.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xuyu.chat.core.MdBlock
import com.xuyu.chat.core.MarkdownParser

// ------------------------------------------------------------------ inline markdown

private val inlineRegex = Regex(
    """(`[^`\n]+`)""" +
        """|(\[([^\]\n]+)\]\(([^)\s]+)(?:\s+"[^"]*")?\))""" +
        """|(\*\*\*[^*\n]+?\*\*\*)""" +
        """|(\*\*[^*\n]+?\*\*)""" +
        """|(__[^_\n]+?__)""" +
        """|(~~[^~\n]+?~~)""" +
        """|(\*[^*\n]+?\*)"""
)

private fun AnnotatedString.Builder.appendInline(
    text: String,
    color: Color,
    codeBg: Color,
    primary: Color,
    bold: Boolean = false,
    italic: Boolean = false,
    strike: Boolean = false,
    mono: Boolean = false
) {
    val baseStyle = SpanStyle(
        color = color,
        fontWeight = if (bold) FontWeight.Bold else null,
        fontStyle = if (italic) FontStyle.Italic else null,
        textDecoration = if (strike) TextDecoration.LineThrough else null,
        fontFamily = if (mono) FontFamily.Monospace else null
    )
    fun plain(s: String) {
        if (s.isNotEmpty()) withStyle(baseStyle) { append(s) }
    }
    var cursor = 0
    for (m in inlineRegex.findAll(text)) {
        if (m.range.first > cursor) plain(text.substring(cursor, m.range.first))
        val token = m.value
        val g = m.groups
        when {
            g[1] != null -> {
                withStyle(SpanStyle(color = primary, background = codeBg, fontFamily = FontFamily.Monospace)) {
                    append(token.drop(1).dropLast(1))
                }
            }
            g[2] != null -> {
                val label = g[3]?.value ?: token
                withStyle(SpanStyle(color = primary, textDecoration = TextDecoration.Underline)) {
                    appendInline(label, primary, codeBg, primary, bold = bold)
                }
            }
            g[5] != null -> appendInline(token.drop(3).dropLast(3), color, codeBg, primary, bold = true, italic = true, strike = strike)
            g[6] != null -> appendInline(token.drop(2).dropLast(2), color, codeBg, primary, bold = true, italic = italic, strike = strike)
            g[7] != null -> appendInline(token.drop(2).dropLast(2), color, codeBg, primary, bold = true, italic = italic, strike = strike)
            g[8] != null -> appendInline(token.drop(2).dropLast(2), color, codeBg, primary, bold = bold, italic = italic, strike = true)
            g[9] != null -> appendInline(token.drop(1).dropLast(1), color, codeBg, primary, bold = bold, italic = true, strike = strike)
            else -> plain(token)
        }
        cursor = m.range.last + 1
    }
    if (cursor < text.length) plain(text.substring(cursor))
}

@Composable
private fun InlineMarkdown(text: String, style: TextStyle, color: Color): AnnotatedString {
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val primary = MaterialTheme.colorScheme.primary
    return remember(text, style, color, codeBg, primary) {
        buildAnnotatedString { appendInline(text, color, codeBg, primary) }
    }
}

// ------------------------------------------------------------------ block rendering

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    baseStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    fontSize: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified
) {
    val blocks = remember(markdown) { MarkdownParser.parse(markdown) }
    val effectiveBase = baseStyle.copy(
        color = color,
        fontSize = if (fontSize != TextUnit.Unspecified) fontSize else baseStyle.fontSize,
        lineHeight = if (lineHeight != TextUnit.Unspecified) lineHeight else baseStyle.lineHeight
    )
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(11.dp)) {
        for (block in blocks) {
            when (block) {
                is MdBlock.Paragraph -> {
                    Text(text = InlineMarkdown(block.text, effectiveBase, color), style = effectiveBase)
                }
                is MdBlock.Heading -> MarkdownHeading(block, color)
                is MdBlock.Quote -> MarkdownQuote(block.text, effectiveBase, color)
                is MdBlock.ListBlock -> MarkdownList(block, effectiveBase, color)
                is MdBlock.Code -> MarkdownCode(block, color)
                is MdBlock.Table -> MarkdownTable(block, color)
                MdBlock.Divider -> {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 2.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkdownHeading(block: MdBlock.Heading, color: Color) {
    val primary = MaterialTheme.colorScheme.primary
    val level = block.level
    val headingStyle = when (level) {
        1 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, color = color)
        2 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = color)
        3 -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = color, fontSize = 16.sp, lineHeight = 22.sp)
        else -> MaterialTheme.typography.titleSmall.copy(
            fontWeight = FontWeight.SemiBold,
            color = primary.copy(alpha = 0.92f),
            fontSize = 14.5.sp,
            lineHeight = 20.sp
        )
    }
    val barHeight = when (level) {
        1 -> 22.dp
        2 -> 19.dp
        3 -> 17.dp
        else -> 14.dp
    }
    val barColor = if (level <= 2) primary else primary.copy(alpha = 0.55f)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = if (level <= 2) 4.dp else 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .width(if (level <= 2) 4.dp else 3.dp)
                .height(barHeight)
                .clip(RoundedCornerShape(2.dp))
                .background(barColor)
        )
        Spacer(Modifier.width(9.dp))
        Text(
            text = InlineMarkdown(block.text, headingStyle, headingStyle.color),
            style = headingStyle
        )
    }
}

@Composable
private fun MarkdownQuote(text: String, base: TextStyle, color: Color) {
    val quoteColor = color.copy(alpha = 0.9f)
    val style = base.copy(color = quoteColor)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Box(
            Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
        )
        Spacer(Modifier.width(11.dp))
        Text(
            text = InlineMarkdown(text, style, quoteColor),
            style = style,
            modifier = Modifier
                .weight(1f)
                .padding(top = 10.dp, bottom = 10.dp, end = 12.dp)
        )
    }
}

@Composable
private fun MarkdownList(block: MdBlock.ListBlock, base: TextStyle, color: Color) {
    val primary = MaterialTheme.colorScheme.primary
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        block.items.forEach { item ->
            Row(Modifier.fillMaxWidth().padding(start = (item.level * 16).dp)) {
                Text(
                    text = item.marker,
                    style = base.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = if (item.level == 0) primary else primary.copy(alpha = 0.8f)
                    ),
                    modifier = Modifier.widthIn(min = if (item.ordered) 26.dp else 20.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = InlineMarkdown(item.text, base, color),
                    style = base,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun MarkdownCode(block: MdBlock.Code, color: Color) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                RoundedCornerShape(14.dp)
            )
    ) {
        if (block.lang.isNotBlank()) {
            Text(
                text = block.lang.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 14.dp, top = 10.dp, end = 14.dp)
            )
        }
        Text(
            text = block.code.ifEmpty { " " },
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            color = color,
            softWrap = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        )
    }
}

private fun displayUnits(s: String): Int {
    var u = 0
    for (ch in s) u += if (ch.code < 128) 1 else 2
    return u
}

@Composable
private fun MarkdownTable(block: MdBlock.Table, color: Color) {
    val headerStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, fontSize = 13.5.sp, lineHeight = 20.sp, color = color)
    val cellStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, lineHeight = 20.sp, color = color.copy(alpha = 0.92f))
    val columns = block.header.size.coerceAtLeast(1)
    // 表格按内容比例分配屏幕宽度并自动换行，不再需要左右拖动查看。
    val weights = remember(block) {
        List(columns) { col ->
            var units = 0
            val cells = listOf(block.header.getOrElse(col) { "" }) + block.rows.map { it.getOrElse(col) { "" } }
            cells.forEach { cell ->
                cell.split('\n').forEach { line -> units = maxOf(units, displayUnits(line)) }
            }
            units.coerceIn(8, 40).toFloat()
        }
    }
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            block.header.forEachIndexed { i, cell ->
                Box(Modifier.weight(weights.getOrElse(i) { 1f }).padding(horizontal = 9.dp, vertical = 9.dp)) {
                    Text(InlineMarkdown(cell, headerStyle, color), style = headerStyle, softWrap = true)
                }
            }
        }
        block.rows.forEachIndexed { r, row ->
            HorizontalDivider(color = borderColor, thickness = 0.6.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(
                        if (r % 2 == 1) MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f) else Color.Transparent
                    )
            ) {
                for (i in 0 until columns) {
                    val cell = row.getOrElse(i) { "" }
                    Box(Modifier.weight(weights.getOrElse(i) { 1f }).padding(horizontal = 9.dp, vertical = 8.dp)) {
                        Text(InlineMarkdown(cell, cellStyle, cellStyle.color), style = cellStyle, softWrap = true)
                    }
                }
            }
        }
    }
}
