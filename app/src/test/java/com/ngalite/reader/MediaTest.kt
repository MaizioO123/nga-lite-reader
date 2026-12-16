package com.ngalite.reader

import com.ngalite.reader.bbcode.Bbcode
import com.ngalite.reader.bbcode.Block
import com.ngalite.reader.bbcode.Inline
import com.ngalite.reader.data.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaTest {

    @Test
    fun `gif and video urls are recognized`() {
        assertTrue(MediaType.isGifUrl("https://img.nga.cn/a.gif"))
        assertTrue(MediaType.isGifUrl("https://img.nga.cn/a.GIF?x=1"))
        assertFalse(MediaType.isGifUrl("https://img.nga.cn/a.png"))
        assertTrue(MediaType.isVideoUrl("https://v.nga.cn/a.mp4"))
        assertTrue(MediaType.isVideoUrl("https://v.nga.cn/a.webm?x=1"))
        assertFalse(MediaType.isVideoUrl("https://www.bilibili.com/video/BV1"))
    }

    @Test
    fun `gif bytes are detected`() {
        assertTrue(MediaType.isGifBytes("GIF89a".toByteArray()))
        assertTrue(MediaType.isGifBytes("GIF87a".toByteArray()))
        assertFalse(MediaType.isGifBytes("PNG".toByteArray()))
    }

    @Test
    fun `http is upgraded and protocol relative is handled`() {
        assertEquals("https://x/a.jpg", MediaType.normalize("http://x/a.jpg"))
        assertEquals("https://x/a.jpg", MediaType.normalize("//x/a.jpg"))
    }

    @Test
    fun `thumbnail suffixes map to original image`() {
        assertEquals(
            "https://img.nga.cn/a.jpg",
            MediaType.originalImageUrl("https://img.nga.cn/a.jpg.medium.jpg"),
        )
        assertEquals(
            "https://img.nga.cn/a.png",
            MediaType.originalImageUrl("https://img.nga.cn/a.png.thumb.png"),
        )
        assertEquals(
            "https://img.nga.cn/a.jpg?x=1",
            MediaType.originalImageUrl("https://img.nga.cn/a.jpg.medium.jpg?x=1"),
        )
        assertNull(MediaType.originalImageUrl("https://img.nga.cn/a.jpg"))
        assertNull(MediaType.originalImageUrl("https://img.nga.cn/a.gif"))
    }

    @Test
    fun `media urls on nga hosts are cookie scoped`() {
        assertTrue(MediaType.isNgaUrl("https://img.nga.cn/a.jpg"))
        assertTrue(MediaType.isNgaUrl("https://bbs.ngabbs.com/read.php?tid=1"))
        assertFalse(MediaType.isNgaUrl("https://evilnga.cn/a.jpg"))
        assertFalse(MediaType.isNgaUrl("https://example.com/a.jpg"))
    }

    @Test
    fun `direct video flash becomes video block`() {
        val blocks = Bbcode.parse("[flash]https://v.nga.cn/a.mp4[/flash]")
        val video = blocks.filterIsInstance<Block.Video>().first()
        assertEquals("https://v.nga.cn/a.mp4", video.url)
    }

    @Test
    fun `external flash stays a link`() {
        val blocks = Bbcode.parse("[flash]https://www.bilibili.com/video/BV1[/flash]")
        val text = blocks.filterIsInstance<Block.Paragraph>()
            .flatMap { it.inlines }
            .filterIsInstance<Inline.Text>()
            .first()
        assertEquals("https://www.bilibili.com/video/BV1", text.style.link)
    }

    @Test
    fun `html video tag is converted`() {
        val blocks = Bbcode.parse("""<video src="https://v.nga.cn/a.mp4"></video>""")
        val video = blocks.filterIsInstance<Block.Video>().first()
        assertEquals("https://v.nga.cn/a.mp4", video.url)
    }
}
