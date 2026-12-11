package com.ireader.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TtsCleanerTest {

    // processed 文本里正文行带两个全角空格缩进，分隔线同样带缩进
    private val sample = buildString {
        append("　　正文第一段内容。\n")
        append("　　正文第二段内容。\n")
        append("　　------------\n")
        append("　　每周一爆更说明\n")
        append("　　这是作者留言，不应该被朗读。\n")
        append("　　周一了，求订阅，求推荐票。\n")
        append("　　------------\n")
        append("　　留言块之后的正文，应该保留。\n")
    }

    @Test
    fun pairedDividerBlock_isFiltered() {
        val result = TtsCleaner.clean(sample, 0)
        val texts = result.segments.map { it.text }

        assertTrue(texts.contains("正文第一段内容。"))
        assertTrue(texts.contains("正文第二段内容。"))
        assertTrue(texts.contains("留言块之后的正文，应该保留。"))

        assertFalse(texts.any { it.contains("每周一爆更说明") })
        assertFalse(texts.any { it.contains("作者留言") })
        assertFalse(texts.any { it.contains("求订阅") })
        // 分隔线本身也不应出现
        assertFalse(texts.any { it.contains("----") })
    }

    @Test
    fun singleDivider_keepsFollowingContent() {
        val text = buildString {
            append("　　分隔线前的正文。\n")
            append("　　------------\n")
            append("　　分隔线后的正文，没有成对分隔线，必须保留。\n")
        }
        val result = TtsCleaner.clean(text, 0)
        val texts = result.segments.map { it.text }
        assertTrue(texts.contains("分隔线前的正文。"))
        assertTrue(texts.contains("分隔线后的正文，没有成对分隔线，必须保留。"))
    }

    @Test
    fun psVoteUrl_areDropped() {
        val text = buildString {
            append("　　正常正文一段。\n")
            append("　　PS：这是ps说明。\n")
            append("　　求月票求推荐票。\n")
            append("　　感谢大家的打赏和月票支持。\n")
            append("　　https://example.com/abc\n")
            append("　　正常正文二段。\n")
        }
        val result = TtsCleaner.clean(text, 0)
        val joined = result.segments.joinToString("|")
        assertTrue(joined.contains("正常正文一段。"))
        assertTrue(joined.contains("正常正文二段。"))
        assertFalse(joined.contains("ps说明"))
        assertFalse(joined.contains("求月票"))
        assertFalse(joined.contains("打赏"))
        assertFalse(joined.contains("example.com"))
    }

    @Test
    fun chapterEndMark_truncatesRest() {
        val text = buildString {
            append("　　结束标记前的正文。\n")
            append("　　（本章完）\n")
            append("　　标记后的内容应被丢弃。\n")
        }
        val result = TtsCleaner.clean(text, 0)
        assertTrue(result.chapterEndMark)
        val texts = result.segments.map { it.text }
        assertTrue(texts.contains("结束标记前的正文。"))
        assertFalse(texts.any { it.contains("丢弃") })
    }

    @Test
    fun authorNoteBlock_isSkippedUntilBlankLine() {
        val text = buildString {
            append("　　作者的话\n")
            append("　　这一段是作者留言内容。\n")
            append("\n")
            append("　　空行之后恢复正文，应保留。\n")
        }
        val result = TtsCleaner.clean(text, 0)
        val texts = result.segments.map { it.text }
        assertFalse(texts.any { it.contains("作者留言内容") })
        assertTrue(texts.contains("空行之后恢复正文，应保留。"))
    }

    @Test
    fun segmentOffsets_mapBackToSource() {
        val result = TtsCleaner.clean(sample, 0)
        // 每个段的偏移区间应能从原文取回对应内容
        result.segments.forEach { seg ->
            val snippet = sample.substring(seg.originalStart, seg.originalEnd)
            assertTrue(snippet.contains(seg.text))
            assertTrue(seg.originalEnd >= seg.originalStart)
        }
    }

    @Test
    fun realBookChapter_authorNoteBlockFiltered() {
        // 模块工作目录为 app/，真实样本在项目根
        val file = File("../sample_book.txt")
        if (!file.exists()) {
            println("sample_book.txt 不存在，跳过真实样本测试")
            return
        }
        val raw = file.readText(Charsets.UTF_8)
        val lines = raw.split('\n')
        // 第二四七零章：行 315559..315729（0 基索引 315558..315728）
        val chapterRaw = lines.subList(315558, 315729).joinToString("\n")
        // 模拟 BookPager.preprocess
        val processed = chapterRaw.replace("\r\n", "\n").split('\n').joinToString("\n") { line ->
            val c = line.trim()
            if (c.isEmpty()) "" else "　　$c"
        }
        val result = TtsCleaner.clean(processed, 0)
        val texts = result.segments.map { it.text }

        assertFalse(texts.any { it.contains("每周一爆更说明") })
        assertFalse(texts.any { it.contains("更新说明") })
        assertFalse(texts.any { it.contains("带节奏") })
        assertFalse(texts.any { it.contains("----") })
        // 该章正文应存在
        assertTrue(result.segments.isNotEmpty())
    }
}
