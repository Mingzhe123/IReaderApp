package com.ireader.app.engine

/**
 * 章节标题规则。要求整行较短，避免正文中提到“第三章”时误判。
 */
object ChapterPattern {

    private const val CN_NUM = "0-9零〇一二三四五六七八九十百千万两"

    private val patterns = listOf(
        // 第1章 / 第十二章 / 第三节 / 第100回
        Regex("^\\s*第[$CN_NUM]+[章节回卷集部].{0,25}$"),
        // Chapter 1 / CHAPTER XII
        Regex("^\\s*Chapter\\s+[0-9IVXLCDMivxlcdm]+\\b.{0,25}$"),
        // 序章、序言、前言、引子、楔子、后记、尾声、番外（可带冒号与副标题）
        Regex("^\\s*(序章|序言|前言|引子|楔子|后记|尾声|番外)[\\s:：.．-].{0,20}$"),
        Regex("^\\s*(序章|序言|前言|引子|楔子|后记|尾声|番外)\\s*$")
    )

    fun isChapterTitle(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.length > 30) return false
        return patterns.any { it.matches(trimmed) }
    }
}
