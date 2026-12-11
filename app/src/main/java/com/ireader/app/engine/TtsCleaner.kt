package com.ireader.app.engine

/**
 * 一个可朗读段落。[originalStart]/[originalEnd] 为其在章节 processed 文本中的偏移，
 * 用于把 TTS 朗读位置映射回阅读位置。
 */
data class SpeakSegment(
    val text: String,
    val originalStart: Int,
    val originalEnd: Int
)

data class CleanResult(
    val segments: List<SpeakSegment>,
    /** 是否识别到“本章完”等标记（之后内容不再朗读） */
    val chapterEndMark: Boolean
)

/**
 * 听书文本清洗：
 * - 跳过成对分隔线（------------）包裹的作者留言/更新说明/占位块；单条分隔线仅作装饰丢弃
 * - 过滤作者留言（作者的话/作者说/PS/求票/感谢打赏/链接）
 * - 识别“本章完/本章节完/（完）”作为章节结束信号
 */
object TtsCleaner {

    private val dividerRegex = Regex("^[-=*_·~.]{3,}$")
    private val psRegex = Regex("^[Pp][Ss][:：.\\s]")
    private val authorNoteRegex =
        Regex("^(作者的话|作者说|作者留言|作者注|作者题外话|作者有话要说)")
    private val askVoteRegex =
        Regex("^求.*(月票|推荐票|订阅|打赏|收藏|鲜花|票|支持)")
    private val thanksRegex =
        Regex("^(感谢|谢谢).*(打赏|月票|订阅|支持|票)")
    private val urlRegex = Regex("^(https?://|www\\.)")
    private val endMarkRegex = Regex(".*(本章完|本章节完|章节完|【完】|\\[完]).*")
    private val shortEndRegex = Regex("^[（(【\\[].{0,4}完[）)】\\]]$")

    fun clean(chapterText: String, startOffset: Int): CleanResult {
        val lines = chapterText.split('\n')
        // 每行在原文本中的起始偏移（换行符占 1）
        val lineStart = IntArray(lines.size)
        var acc = 0
        for (i in lines.indices) {
            lineStart[i] = acc
            acc += lines[i].length + 1
        }

        val segments = ArrayList<SpeakSegment>()
        var chapterEndMark = false
        var skippingAuthorBlock = false
        var i = 0

        while (i < lines.size) {
            val rawLine = lines[i]
            val trimmed = rawLine.trim().trim('　').trim()

            if (isDivider(trimmed)) {
                // 向后查找下一条分隔线，判断是否成对
                var j = i + 1
                var sawChapter = false
                while (j < lines.size && !isDivider(lines[j].trim().trim('　').trim())) {
                    val t = lines[j].trim().trim('　').trim()
                    if (t.isNotEmpty() && ChapterPattern.isChapterTitle(t)) sawChapter = true
                    j++
                }
                skippingAuthorBlock = false
                i = if (j < lines.size && !sawChapter) {
                    // 成对分隔线块：跳过中间内容，保留结束分隔线 j，
                    // 因为它可能是相邻下一个块的起点
                    j
                } else {
                    // 单条装饰分隔线：仅丢弃本行
                    i + 1
                }
                continue
            }

            if (trimmed.isNotEmpty()) {
                when {
                    isEndMark(trimmed) -> {
                        chapterEndMark = true
                        break
                    }
                    authorNoteRegex.containsMatchIn(trimmed) -> {
                        skippingAuthorBlock = true
                    }
                    skippingAuthorBlock -> {
                        // 作者留言块内，等待空行结束（空行在下方分支处理）
                    }
                    shouldDrop(trimmed) -> {
                        // 直接丢弃
                    }
                    lineStart[i] + rawLine.length > startOffset -> {
                        segments.add(
                            SpeakSegment(
                                text = trimmed,
                                originalStart = lineStart[i],
                                originalEnd = lineStart[i] + rawLine.length
                            )
                        )
                    }
                }
            } else if (skippingAuthorBlock) {
                // 空行结束作者留言块
                skippingAuthorBlock = false
            }

            i++
        }

        return CleanResult(segments, chapterEndMark)
    }

    private fun isDivider(line: String): Boolean =
        line.isNotEmpty() && dividerRegex.matches(line)

    private fun isEndMark(line: String): Boolean {
        if (endMarkRegex.matches(line)) return true
        if (line.length <= 10 && shortEndRegex.matches(line)) return true
        return false
    }

    private fun shouldDrop(line: String): Boolean {
        // 用 containsMatchIn 而非 matches，避免行尾标点（。！）导致整行匹配失败
        if (psRegex.containsMatchIn(line)) return true
        if (askVoteRegex.containsMatchIn(line)) return true
        if (thanksRegex.containsMatchIn(line)) return true
        if (urlRegex.containsMatchIn(line)) return true
        return false
    }
}
