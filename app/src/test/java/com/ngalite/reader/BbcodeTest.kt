package com.ngalite.reader

import com.ngalite.reader.bbcode.Align
import com.ngalite.reader.bbcode.Bbcode
import com.ngalite.reader.bbcode.Block
import com.ngalite.reader.bbcode.Inline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BbcodeTest {

    private fun paragraph(blocks: List<Block>): Block.Paragraph {
        val paragraph = blocks.filterIsInstance<Block.Paragraph>().firstOrNull()
        assertNotNull("expected a paragraph, got $blocks", paragraph)
        return paragraph!!
    }

    private fun textOf(blocks: List<Block>): String = Bbcode.plainText(blocks).trim()

    @Test
    fun `inline styles are parsed`() {
        val blocks = Bbcode.parse("普通 [b]加粗[/b] [i]斜体[/i] [u]下划线[/u] [del]删除[/del]")
        val inlines = paragraph(blocks).inlines.filterIsInstance<Inline.Text>()
        assertTrue(inlines.any { it.text.contains("加粗") && it.style.bold })
        assertTrue(inlines.any { it.text.contains("斜体") && it.style.italic })
        assertTrue(inlines.any { it.text.contains("下划线") && it.style.underline })
        assertTrue(inlines.any { it.text.contains("删除") && it.style.strike })
    }

    @Test
    fun `color size and url are parsed`() {
        val blocks = Bbcode.parse("[color=red][size=150%][url=https://example.com]链接[/url][/size][/color]")
        val inline = paragraph(blocks).inlines.filterIsInstance<Inline.Text>().first { it.text == "链接" }
        assertEquals("red", inline.style.color)
        assertEquals(150, inline.style.sizePercent)
        assertEquals("https://example.com", inline.style.link)
    }

    @Test
    fun `quote is a block and keeps inner text`() {
        val blocks = Bbcode.parse("前文[quote]引用内容[/quote]后文")
        assertEquals(3, blocks.size)
        assertTrue(blocks[1] is Block.Quote)
        assertTrue(textOf(blocks).contains("引用内容"))
    }

    @Test
    fun `image url resolves relative attachment`() {
        val blocks = Bbcode.parse("[img]./mon_202401/01/abc.jpg[/img]")
        val image = blocks.filterIsInstance<Block.Image>().first()
        assertEquals("https://img.nga.cn/attachments/mon_202401/01/abc.jpg", image.url)
    }

    @Test
    fun `absolute image url is kept and http upgraded`() {
        val blocks = Bbcode.parse("[img]http://img4.nga.cn/ngabbs/post/smile/ac15.png[/img]")
        val image = blocks.filterIsInstance<Block.Image>().first()
        assertEquals("https://img4.nga.cn/ngabbs/post/smile/ac15.png", image.url)
    }

    @Test
    fun `html entities and br are decoded`() {
        val text = textOf(Bbcode.parse("A&amp;B<br/>C&#39;D"))
        assertTrue(text.contains("A&B"))
        assertTrue(text.contains("C'D"))
        assertTrue(text.contains("C'D\n") || text.contains("A&B\nC"))
    }

    @Test
    fun `smiley is parsed`() {
        val blocks = Bbcode.parse("你好[s:ac:哭笑]")
        val smiley = paragraph(blocks).inlines.filterIsInstance<Inline.Smiley>().first()
        assertEquals("ac", smiley.group)
        assertEquals("哭笑", smiley.name)
    }

    @Test
    fun `list items become separate blocks`() {
        val blocks = Bbcode.parse("[list][*]第一项[*]第二项[/list]")
        val list = blocks.filterIsInstance<Block.BulletList>().first()
        assertEquals(2, list.items.size)
        assertTrue(textOf(list.items[0]).contains("第一项"))
        assertTrue(textOf(list.items[1]).contains("第二项"))
    }

    @Test
    fun `table is parsed into rows and cells`() {
        val blocks = Bbcode.parse("[table][tr][td]A[/td][td]B[/td][/tr][tr][td]C[/td][td]D[/td][/tr][/table]")
        val table = blocks.filterIsInstance<Block.Table>().first()
        assertEquals(2, table.rows.size)
        assertEquals(2, table.rows[0].size)
        assertTrue(textOf(table.rows[0][0]).contains("A"))
        assertTrue(textOf(table.rows[1][1]).contains("D"))
    }

    @Test
    fun `collapse keeps title and content`() {
        val blocks = Bbcode.parse("[collapse=点我]隐藏内容[/collapse]")
        val collapse = blocks.filterIsInstance<Block.Collapse>().first()
        assertEquals("点我", collapse.title)
        assertTrue(textOf(collapse.blocks).contains("隐藏内容"))
    }

    @Test
    fun `align center is applied`() {
        val blocks = Bbcode.parse("[align=center]居中[/align]")
        assertEquals(Align.Center, paragraph(blocks).align)
    }

    @Test
    fun `malformed bbcode does not crash`() {
        val blocks = Bbcode.parse("[b]没有闭合[quote]引用[img]./x.png")
        assertTrue(blocks.isNotEmpty())
        val weird = Bbcode.parse("[b][/i][/quote][color=]文本[")
        assertTrue(weird.isNotEmpty())
    }

    @Test
    fun `unknown tags keep their inner text`() {
        val text = textOf(Bbcode.parse("[random]保留我[/random]"))
        assertTrue(text.contains("保留我"))
    }

    @Test
    fun `thread id link is captured`() {
        val blocks = Bbcode.parse("[tid=123456]另一个帖子[/tid]")
        val inline = paragraph(blocks).inlines.filterIsInstance<Inline.Text>().first()
        assertEquals(123456L, inline.style.threadId)
    }
}
