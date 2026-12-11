package com.ireader.app.engine

import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.ireader.app.data.Chapter
import java.io.File

/**
 * 单页信息：字符偏移均相对于【所在块】，绘制时需要叠加块在章节中的起始偏移。
 */
data class Page(
    val startLine: Int,
    val endLine: Int,
    val startOffset: Int,
    val endOffset: Int
)

class Chunk(
    val startInChapter: Int,
    val text: String,
    val layout: StaticLayout,
    val pages: List<Page>
)

/**
 * 分页引擎：按章节加载文本 -> 段落预处理 -> 超长文本分块 -> StaticLayout 按高度分页。
 * 所有耗时操作由调用方放在 IO 线程；重新设置字号/行距后调用 [rebuild] 即可保持位置重新分页。
 */
class BookPager(
    private val filePath: String,
    private val charset: String,
    private val chapters: List<Chapter>,
    private val contentWidth: Int,
    private val contentHeight: Int
) {
    var chapterIndex: Int = 0
        private set
    private var chunks: List<Chunk> = emptyList()
    private var pageCountInChapter: Int = 0
    var globalPageIndex: Int = 0
        private set

    private var textSizePx: Float = 0f
    private var lineSpacing: Float = 1.4f
    private var textColor: Int = 0

    val chapterCount: Int get() = chapters.size

    fun configTypography(textSizePx: Float, lineSpacing: Float, textColor: Int) {
        this.textSizePx = textSizePx
        this.lineSpacing = lineSpacing
        this.textColor = textColor
    }

    /**
     * 加载指定章节并定位到章节内字符偏移 [targetOffset]。
     */
    fun loadChapter(index: Int, targetOffset: Int = 0) {
        chapterIndex = index.coerceIn(0, chapters.lastIndex)
        rebuildContent()
        globalPageIndex = findPageByChapterOffset(targetOffset)
    }

    /**
     * 字号/行距/主题变化后重新分页，保持当前章节内位置。
     */
    fun rebuild() {
        val keepOffset = currentChapterOffset()
        rebuildContent()
        globalPageIndex = findPageByChapterOffset(keepOffset)
    }

    private fun rebuildContent() {
        val chapter = chapters[chapterIndex]
        val endOffset = if (chapterIndex + 1 < chapters.size) {
            chapters[chapterIndex + 1].startByteOffset
        } else {
            File(filePath).length()
        }
        val raw = TxtImporter.readChapterText(
            filePath, charset, chapter.startByteOffset, endOffset
        )
        val processed = preprocess(raw)
        chunks = buildChunks(processed)
        pageCountInChapter = chunks.sumOf { it.pages.size }
    }

    /**
     * 段落预处理：统一换行符，去掉行首原有空白后补两个全角空格实现首行缩进，保留空行。
     */
    private fun preprocess(raw: String): String {
        val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
        val sb = StringBuilder(normalized.length + 64)
        normalized.split('\n').forEach { line ->
            val content = line.trim()
            if (content.isEmpty()) {
                sb.append('\n')
            } else {
                sb.append('　').append('　').append(content).append('\n')
            }
        }
        return sb.toString()
    }

    private fun buildChunks(text: String): List<Chunk> {
        if (text.isEmpty()) {
            return listOf(buildChunk(0, ""))
        }
        val result = ArrayList<Chunk>()
        var start = 0
        while (start < text.length) {
            var end = (start + MAX_CHUNK_CHARS).coerceAtMost(text.length)
            if (end < text.length) {
                // 尽量在换行处切块，避免把一行拆到两个块里
                val nl = text.lastIndexOf('\n', end)
                if (nl > start) end = nl + 1
            }
            val chunkText = text.substring(start, end)
            result.add(buildChunk(start, chunkText))
            start = end
        }
        return result
    }

    private fun buildChunk(startInChapter: Int, text: String): Chunk {
        val paint = TextPaint().apply {
            textSize = textSizePx
            color = textColor
            isAntiAlias = true
        }
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, lineSpacing)
            .setIncludePad(false)
            .build()
        val pages = paginateLayout(layout)
        return Chunk(startInChapter, text, layout, pages)
    }

    private fun paginateLayout(layout: StaticLayout): List<Page> {
        val pages = ArrayList<Page>()
        var startLine = 0
        while (startLine < layout.lineCount) {
            val top = layout.getLineTop(startLine)
            var endLine = startLine + 1
            while (endLine < layout.lineCount &&
                layout.getLineBottom(endLine) - top <= contentHeight
            ) {
                endLine++
            }
            pages.add(
                Page(
                    startLine = startLine,
                    endLine = endLine,
                    startOffset = layout.getLineStart(startLine),
                    endOffset = layout.getLineVisibleEnd(endLine - 1)
                )
            )
            startLine = endLine
        }
        if (pages.isEmpty()) {
            pages.add(Page(0, layout.lineCount, 0, 0))
        }
        return pages
    }

    /**
     * 全局页索引 -> 所在块与页
     */
    fun resolvePage(globalIndex: Int): Pair<Chunk, Page> {
        val clamped = globalIndex.coerceIn(0, pageCountInChapter - 1)
        var remaining = clamped
        for (chunk in chunks) {
            if (remaining < chunk.pages.size) {
                return chunk to chunk.pages[remaining]
            }
            remaining -= chunk.pages.size
        }
        val last = chunks.last()
        return last to last.pages.last()
    }

    fun currentChunkPage(): Pair<Chunk, Page> = resolvePage(globalPageIndex)

    fun pageCount(): Int = pageCountInChapter

    /**
     * 翻到下一页。返回 true 表示翻到了下一章节。
     */
    fun nextPage(): Boolean {
        if (globalPageIndex < pageCountInChapter - 1) {
            globalPageIndex++
            return false
        }
        if (chapterIndex < chapters.lastIndex) {
            loadChapter(chapterIndex + 1, 0)
            return true
        }
        return false
    }

    /**
     * 翻到上一页。返回 true 表示回到了上一章节。
     */
    fun prevPage(): Boolean {
        if (globalPageIndex > 0) {
            globalPageIndex--
            return false
        }
        if (chapterIndex > 0) {
            loadChapter(chapterIndex - 1, Int.MAX_VALUE)
            return true
        }
        return false
    }

    /**
     * 当前位置在章节内的字符偏移。
     */
    fun currentChapterOffset(): Int {
        if (chunks.isEmpty()) return 0
        val (chunk, page) = currentChunkPage()
        return chunk.startInChapter + page.startOffset
    }

    fun currentChapterTitle(): String = chapters[chapterIndex].title

    /**
     * 当前章节预处理后的完整文本（与 [currentChapterOffset] 同一偏移体系），
     * 听书清洗基于该文本，保证朗读位置与阅读位置可互相映射。
     */
    fun currentProcessedText(): String {
        if (chunks.isEmpty()) return ""
        val sb = StringBuilder()
        chunks.forEach { sb.append(it.text) }
        return sb.toString()
    }

    /**
     * 听书朗读到某字符偏移时，让阅读页定位到包含该偏移的页（不重新加载章节）。
     */
    fun locateWithinChapter(chapterOffset: Int) {
        globalPageIndex = findPageByChapterOffset(chapterOffset)
    }

    fun hasNextChapter(): Boolean = chapterIndex < chapters.lastIndex

    fun hasPrevChapter(): Boolean = chapterIndex > 0

    private fun findPageByChapterOffset(offset: Int): Int {
        if (offset <= 0) return 0
        var global = 0
        for (chunk in chunks) {
            val local = offset - chunk.startInChapter
            chunk.pages.forEachIndexed { i, page ->
                if (local >= page.startOffset && local < page.endOffset.coerceAtLeast(page.startOffset + 1)) {
                    return global + i
                }
            }
            // 落在块间空隙时，取该块最后一页
            if (offset < chunk.startInChapter + chunk.text.length) {
                return global + (chunk.pages.lastIndex)
            }
            global += chunk.pages.size
        }
        return pageCountInChapter - 1
    }

    /**
     * 全书阅读进度 0..1，按章节比例估算。
     */
    fun progress(): Float {
        if (chapters.size <= 1) {
            if (pageCountInChapter <= 1) return 0f
            return globalPageIndex.toFloat() / (pageCountInChapter - 1)
        }
        val chapterPart = chapterIndex.toFloat() / chapters.size
        val pagePart = if (pageCountInChapter > 1) {
            globalPageIndex.toFloat() / pageCountInChapter / chapters.size
        } else 0f
        return (chapterPart + pagePart).coerceIn(0f, 1f)
    }

    companion object {
        /** 单块最大字符数，防止超长无章节文本构建超大 StaticLayout */
        private const val MAX_CHUNK_CHARS = 200_000
    }
}
