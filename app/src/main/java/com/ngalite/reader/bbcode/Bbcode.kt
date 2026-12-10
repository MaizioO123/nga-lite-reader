package com.ngalite.reader.bbcode

import com.ngalite.reader.data.MediaType

/**
 * NGA 正文是 BBCode（带少量 HTML 标签）。这里把它解析成与 UI 无关的块/行内结构，
 * 便于单测，也方便 Compose 渲染。
 */

data class InlineStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val color: String? = null,
    val sizePercent: Int? = null,
    val link: String? = null,
    val threadId: Long? = null,
    val uid: Long? = null,
)

sealed class Inline {
    data class Text(val text: String, val style: InlineStyle) : Inline()
    data class Smiley(val group: String, val name: String) : Inline()
}

enum class Align { Start, Center, End }

sealed class Block {
    data class Paragraph(val inlines: List<Inline>, val align: Align = Align.Start) : Block()
    data class Quote(val blocks: List<Block>) : Block()
    data class Image(val url: String) : Block()
    data class Video(val url: String) : Block()
    data class BulletList(val items: List<List<Block>>, val ordered: Boolean = false) : Block()
    data class Collapse(val title: String?, val blocks: List<Block>) : Block()
    data class Table(val rows: List<List<List<Block>>>) : Block()
    data class Code(val text: String) : Block()
    data object Divider : Block()
}

object Bbcode {

    private sealed class Node
    private class TextNode(val text: String) : Node()
    private class SmileyNode(val group: String, val name: String) : Node()
    private class Element(
        val name: String,
        val arg: String?,
        val children: MutableList<Node> = mutableListOf(),
    ) : Node()

    private val TAG = Regex("""\[(/?)([A-Za-z0-9_*]+)(?:=([^\]]*)|\:([^\]]*))?\]""")
    private val BR = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)

    private val INLINE_TAGS = setOf(
        "b", "i", "u", "del", "color", "size", "url", "tid", "pid", "uid",
        "font", "sup", "sub", "h", "img", "flash", "video", "audio", "attach",
    )

    private val BLOCK_TAGS = setOf(
        "quote", "table", "list", "collapse", "code", "align", "hr",
    )

    fun parse(raw: String, attachBase: String = "img.nga.cn/attachments"): List<Block> {
        if (raw.isBlank()) return emptyList()
        var prepared = raw.replace("\r\n", "\n").replace('\r', '\n')
        prepared = prepared.replace(BR, "\n")
        prepared = prepared.replace("[*]", "[li]")
        prepared = prepared.replace(
            Regex("""<video[^>]*\bsrc=['"]([^'"]+)['"][^>]*>""", RegexOption.IGNORE_CASE),
            "[video]$1[/video]",
        )

        val root = Element("root", null)
        val stack = ArrayList<Element>().apply { add(root) }
        var last = 0
        for (match in TAG.findAll(prepared)) {
            if (match.range.first > last) {
                appendText(stack.last(), prepared.substring(last, match.range.first))
            }
            val closing = match.groupValues[1] == "/"
            val rawName = match.groupValues[2].lowercase()
            val name = normalizeTag(rawName)
            val arg = match.groupValues[3].ifBlank { match.groupValues[4] }.ifBlank { null }
            if (closing) {
                closeTag(stack, name)
            } else {
                when (name) {
                    "br" -> appendText(stack.last(), "\n")
                    "s" -> {
                        val parts = (arg ?: "").split(":", limit = 2)
                        if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                            stack.last().children.add(SmileyNode(parts[0], parts[1]))
                        } else {
                            appendText(stack.last(), "[表情]")
                        }
                    }
                    else -> {
                        autoClose(stack, name)
                        val element = Element(name, arg)
                        stack.last().children.add(element)
                        stack.add(element)
                    }
                }
            }
            last = match.range.last + 1
        }
        if (last < prepared.length) appendText(stack.last(), prepared.substring(last))
        while (stack.size > 1) closeTag(stack, stack.last().name)

        return toBlocks(root.children, attachBase, Align.Start)
    }

    private fun normalizeTag(name: String): String {
        if (name.length > 2 && name.startsWith("td") && name.drop(2).all { it.isDigit() }) return "td"
        return name
    }

    private fun autoClose(stack: ArrayList<Element>, name: String) {
        when (name) {
            "li" -> closeTag(stack, "li")
            "td" -> closeTag(stack, "td")
            "tr" -> {
                closeTag(stack, "td")
                closeTag(stack, "tr")
            }
        }
    }

    private fun appendText(element: Element, text: String) {
        if (text.isEmpty()) return
        element.children.add(TextNode(text))
    }

    private fun closeTag(stack: ArrayList<Element>, name: String) {
        var index = -1
        for (i in stack.indices.reversed()) {
            if (stack[i].name == name) {
                index = i
                break
            }
        }
        if (index <= 0) return
        while (stack.size > index) stack.removeAt(stack.lastIndex)
    }

    private fun toBlocks(
        nodes: List<Node>,
        attachBase: String,
        align: Align,
    ): List<Block> {
        val blocks = ArrayList<Block>()
        val inlines = ArrayList<Inline>()

        fun flush() {
            val trimmed = trimInlines(inlines)
            if (trimmed.isNotEmpty()) blocks.add(Block.Paragraph(trimmed, align))
            inlines.clear()
        }

        fun addText(text: String) {
            val unescaped = unescapeHtml(text).replace('\u00a0', ' ')
            if (unescaped.isNotEmpty()) inlines.add(Inline.Text(unescaped, InlineStyle()))
        }

        for (node in nodes) {
            when (node) {
                is TextNode -> addText(node.text)
                is SmileyNode -> inlines.add(Inline.Smiley(node.group, node.name))
                is Element -> when {
                    node.name == "quote" -> {
                        flush()
                        val quoted = toBlocks(node.children, attachBase, Align.Start)
                        if (quoted.isNotEmpty()) blocks.add(Block.Quote(quoted))
                    }
                    node.name == "video" || node.name == "flash" -> {
                        flush()
                        val rawUrl = node.arg?.takeIf { it.isNotBlank() } ?: textOf(node)
                        val resolved = resolveMediaUrl(rawUrl, attachBase)
                        if (resolved != null && MediaType.isVideoUrl(resolved)) {
                            blocks.add(Block.Video(resolved))
                        } else if (resolved != null) {
                            blocks.add(
                                Block.Paragraph(
                                    listOf(Inline.Text("[视频] ", InlineStyle(link = resolved))),
                                    align,
                                )
                            )
                        }
                    }
                    node.name == "img" -> {
                        flush()
                        val url = resolveImageUrl(textOf(node), attachBase)
                        if (url != null) blocks.add(Block.Image(url))
                    }
                    node.name == "table" -> {
                        flush()
                        val rows = parseTable(node, attachBase)
                        if (rows.isNotEmpty()) blocks.add(Block.Table(rows))
                    }
                    node.name == "list" -> {
                        flush()
                        blocks.add(Block.BulletList(parseList(node, attachBase), node.arg?.toIntOrNull() == 1))
                    }
                    node.name == "collapse" -> {
                        flush()
                        blocks.add(Block.Collapse(node.arg, toBlocks(node.children, attachBase, Align.Start)))
                    }
                    node.name == "code" -> {
                        flush()
                        blocks.add(Block.Code(textOf(node)))
                    }
                    node.name == "align" -> {
                        flush()
                        blocks.addAll(toBlocks(node.children, attachBase, parseAlign(node.arg)))
                    }
                    node.name == "hr" -> {
                        flush()
                        blocks.add(Block.Divider)
                    }
                    node.name == "h" -> {
                        flush()
                        val heading = trimInlines(
                            buildInline(node, InlineStyle(bold = true, sizePercent = 130), attachBase)
                        )
                        if (heading.isNotEmpty()) blocks.add(Block.Paragraph(heading, align))
                    }
                    node.name == "br" -> inlines.add(Inline.Text("\n", InlineStyle()))
                    node.name in BLOCK_TAGS -> {
                        flush()
                        blocks.addAll(toBlocks(node.children, attachBase, align))
                    }
                    node.name in INLINE_TAGS -> appendInline(node, InlineStyle(), inlines, attachBase)
                    else -> {
                        // 未知标签：保留里面的内容，不显示标签本身
                        if (node.children.any { it is Element }) {
                            flush()
                            blocks.addAll(toBlocks(node.children, attachBase, align))
                        } else {
                            val text = unescapeHtml(textOf(node))
                            if (text.isNotEmpty()) inlines.add(Inline.Text(text, InlineStyle()))
                        }
                    }
                }
            }
        }
        flush()
        return blocks
    }

    private fun buildInline(element: Element, style: InlineStyle, attachBase: String): List<Inline> {
        val out = ArrayList<Inline>()
        for (child in element.children) {
            when (child) {
                is TextNode -> {
                    val text = unescapeHtml(child.text).replace('\u00a0', ' ')
                    if (text.isNotEmpty()) out.add(Inline.Text(text, style))
                }
                is SmileyNode -> out.add(Inline.Smiley(child.group, child.name))
                is Element -> appendInline(child, style, out, attachBase)
            }
        }
        return out
    }

    private fun appendInline(
        element: Element,
        style: InlineStyle,
        out: MutableList<Inline>,
        attachBase: String,
    ) {
        if (element.name == "img") {
            val url = resolveImageUrl(textOf(element), attachBase)
            out.add(Inline.Text("[图片]", style.copy(link = url)))
            return
        }
        val newStyle = when (element.name) {
            "b" -> style.copy(bold = true)
            "i" -> style.copy(italic = true)
            "u" -> style.copy(underline = true)
            "del" -> style.copy(strike = true)
            "color" -> style.copy(color = element.arg)
            "size" -> style.copy(sizePercent = parseSize(element.arg))
            "url" -> style.copy(link = element.arg ?: textOf(element).trim())
            "tid" -> style.copy(threadId = element.arg?.substringBefore(',')?.toLongOrNull())
            "pid" -> style.copy(
                link = element.arg?.substringBefore(',')?.let { "https://bbs.nga.cn/read.php?pid=$it" }
            )
            "uid" -> style.copy(uid = element.arg?.toLongOrNull())
            "flash", "video", "audio" -> style.copy(link = textOf(element).trim())
            "attach" -> style.copy(link = null)
            else -> style
        }
        for (child in element.children) {
            when (child) {
                is TextNode -> {
                    val text = unescapeHtml(child.text).replace('\u00a0', ' ')
                    if (text.isNotEmpty()) out.add(Inline.Text(text, newStyle))
                }
                is SmileyNode -> out.add(Inline.Smiley(child.group, child.name))
                is Element -> appendInline(child, newStyle, out, attachBase)
            }
        }
    }

    private fun resolveMediaUrl(raw: String, attachBase: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val absolute = if (trimmed.startsWith("http", ignoreCase = true) || trimmed.startsWith("//")) {
            MediaType.normalize(trimmed)
        } else {
            resolveImageUrl(trimmed, attachBase)
        }
        return absolute?.takeIf { it.isNotBlank() }
    }

    private fun parseList(element: Element, attachBase: String): List<List<Block>> {
        val items = ArrayList<List<Block>>()
        var loose = ArrayList<Node>()
        fun flushLoose() {
            if (loose.isNotEmpty()) {
                val blocks = toBlocks(loose, attachBase, Align.Start)
                if (blocks.isNotEmpty()) items.add(blocks)
                loose = ArrayList()
            }
        }
        for (child in element.children) {
            if (child is Element && child.name == "li") {
                flushLoose()
                items.add(toBlocks(child.children, attachBase, Align.Start))
            } else if (child is TextNode && child.text.isBlank()) {
                // 忽略列表项的换行
            } else {
                loose.add(child)
            }
        }
        flushLoose()
        return items
    }

    private fun parseTable(element: Element, attachBase: String): List<List<List<Block>>> {
        val rows = ArrayList<List<List<Block>>>()
        for (child in element.children) {
            if (child !is Element || child.name != "tr") continue
            val cells = ArrayList<List<Block>>()
            for (cell in child.children) {
                if (cell is Element && cell.name == "td") {
                    cells.add(toBlocks(cell.children, attachBase, Align.Start))
                }
            }
            if (cells.isNotEmpty()) rows.add(cells)
        }
        return rows
    }

    private fun trimInlines(source: List<Inline>): List<Inline> {
        val result = ArrayList<Inline>(source.size)
        for (inline in source) {
            if (inline is Inline.Text) {
                if (inline.text.isEmpty()) continue
                result.add(inline)
            } else {
                result.add(inline)
            }
        }
        if (result.isEmpty()) return result
        val first = result.first()
        if (first is Inline.Text) {
            val text = first.text.trimStart('\n', ' ', '\t')
            if (text.isEmpty()) result.removeAt(0) else result[0] = first.copy(text = text)
        }
        if (result.isEmpty()) return result
        val last = result.last()
        if (last is Inline.Text) {
            val text = last.text.trimEnd('\n', ' ', '\t')
            if (text.isEmpty()) result.removeAt(result.lastIndex) else result[result.lastIndex] = last.copy(text = text)
        }
        // 压缩多余空行
        for (i in result.indices) {
            val item = result[i]
            if (item is Inline.Text && item.text.contains("\n\n\n")) {
                result[i] = item.copy(text = item.text.replace(Regex("\n{3,}"), "\n\n"))
            }
        }
        return result
    }

    private fun parseAlign(arg: String?): Align = when (arg?.lowercase()) {
        "center", "centre" -> Align.Center
        "right" -> Align.End
        else -> Align.Start
    }

    private fun parseSize(arg: String?): Int? {
        val value = arg?.trim() ?: return null
        if (value.endsWith("%")) {
            return value.dropLast(1).toIntOrNull()?.coerceIn(50, 300)
        }
        val number = value.toIntOrNull() ?: return null
        return when (number) {
            1 -> 80
            2 -> 90
            3 -> 100
            4 -> 115
            5 -> 130
            6 -> 150
            7 -> 180
            else -> if (number in 30..300) number else null
        }
    }

    private fun textOf(element: Element): String {
        val sb = StringBuilder()
        fun walk(node: Node) {
            when (node) {
                is TextNode -> sb.append(node.text)
                is SmileyNode -> Unit
                is Element -> node.children.forEach(::walk)
            }
        }
        element.children.forEach(::walk)
        return unescapeHtml(sb.toString()).trim()
    }

    fun plainText(blocks: List<Block>): String {
        val sb = StringBuilder()
        fun walk(block: Block) {
            when (block) {
                is Block.Paragraph -> {
                    block.inlines.forEach {
                        when (it) {
                            is Inline.Text -> sb.append(it.text)
                            is Inline.Smiley -> sb.append("[表情]")
                        }
                    }
                    sb.append('\n')
                }
                is Block.Quote -> {
                    sb.append("> ")
                    block.blocks.forEach(::walk)
                }
                is Block.Image -> sb.append("[图片]")
                is Block.Video -> sb.append("[视频]")
                is Block.BulletList -> block.items.forEach { item -> walk(Block.Paragraph(emptyList())); item.forEach(::walk) }
                is Block.Collapse -> block.blocks.forEach(::walk)
                is Block.Table -> block.rows.forEach { row -> row.forEach { cell -> cell.forEach(::walk) } }
                is Block.Code -> sb.append(block.text)
                Block.Divider -> sb.append("----")
            }
        }
        blocks.forEach(::walk)
        return sb.toString()
    }

    fun resolveImageUrl(raw: String, attachBase: String = "img.nga.cn/attachments"): String? {
        var value = raw.trim().trim('"', '\'', ' ')
        if (value.isEmpty()) return null
        if (value.startsWith("data:", ignoreCase = true)) return null
        if (value.startsWith("//")) value = "https:$value"
        if (value.startsWith("http://", ignoreCase = true)) {
            value = "https://" + value.substring(7)
        }
        if (value.startsWith("https://", ignoreCase = true)) return MediaType.normalize(value)
        val base = if (attachBase.startsWith("http")) {
            attachBase.trimEnd('/')
        } else {
            "https://" + attachBase.trim('/')
        }
        val host = base.substringAfter("://").substringBefore('/')
        return when {
            value.startsWith("./") -> "$base/${value.substring(2)}"
            value.startsWith("/") -> "https://$host$value"
            value.startsWith("attachments/", ignoreCase = true) -> "https://$host/$value"
            else -> "$base/${value.trimStart('/')}"
        }
    }

    fun unescapeHtml(input: String): String {
        if (!input.contains('&')) return input
        val regex = Regex("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);")
        return regex.replace(input) { match ->
            val body = match.groupValues[1]
            when {
                body.equals("amp", true) -> "&"
                body.equals("lt", true) -> "<"
                body.equals("gt", true) -> ">"
                body.equals("quot", true) -> "\""
                body.equals("apos", true) -> "'"
                body.equals("nbsp", true) -> "\u00a0"
                body.startsWith("#x", true) -> {
                    val code = body.substring(2).toIntOrNull(16)
                    code?.let { safeChar(it) } ?: match.value
                }
                body.startsWith("#") -> {
                    val code = body.substring(1).toIntOrNull()
                    code?.let { safeChar(it) } ?: match.value
                }
                else -> match.value
            }
        }
    }

    private fun safeChar(code: Int): String {
        if (code <= 0 || code > 0x10FFFF) return ""
        return try {
            String(Character.toChars(code))
        } catch (_: Exception) {
            ""
        }
    }
}
