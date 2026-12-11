package com.ireader.app.data

import android.content.Context

class BookRepository(context: Context) {

    private val dbHelper = DbHelper(context.applicationContext)

    fun getAllBooks(): List<Book> = dbHelper.getAllBooks()

    fun getBook(bookId: Long): Book? = dbHelper.getBook(bookId)

    fun getChapters(bookId: Long): List<Chapter> = dbHelper.getChapters(bookId)

    fun saveBook(
        title: String,
        filePath: String,
        charset: String,
        fileSize: Long,
        chapters: List<Triple<Int, String, Long>>,
        addedTime: Long
    ): Long {
        val bookId = dbHelper.insertBook(
            title, filePath, charset, fileSize, chapters.size, addedTime
        )
        dbHelper.insertChapters(bookId, chapters)
        return bookId
    }

    fun saveProgress(bookId: Long, chapterIndex: Int, charOffset: Int) {
        dbHelper.updateProgress(bookId, chapterIndex, charOffset, System.currentTimeMillis())
    }

    fun deleteBook(bookId: Long) = dbHelper.deleteBook(bookId)
}
