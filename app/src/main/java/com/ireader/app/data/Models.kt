package com.ireader.app.data

/**
 * 书籍信息
 * [lastChapterIndex] / [lastCharOffset] 共同记录上次阅读位置：
 * 章节序号 + 该章节内的字符偏移量
 */
data class Book(
    val id: Long,
    val title: String,
    val filePath: String,
    val charset: String,
    val fileSize: Long,
    val chapterCount: Int,
    val lastChapterIndex: Int,
    val lastCharOffset: Int,
    val addedTime: Long,
    val lastReadTime: Long
)

/**
 * 章节信息。[startByteOffset] 为章节标题在文件中的字节偏移，
 * 阅读时用 RandomAccessFile 直接 seek，避免从头扫描大文件。
 */
data class Chapter(
    val id: Long,
    val bookId: Long,
    val index: Int,
    val title: String,
    val startByteOffset: Long
)
