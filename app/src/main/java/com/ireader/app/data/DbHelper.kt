package com.ireader.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class DbHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    companion object {
        private const val DB_NAME = "ireader.db"
        private const val DB_VERSION = 1

        const val TABLE_BOOKS = "books"
        const val TABLE_CHAPTERS = "chapters"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_BOOKS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                file_path TEXT NOT NULL,
                charset TEXT NOT NULL,
                file_size INTEGER NOT NULL,
                chapter_count INTEGER NOT NULL,
                last_chapter_index INTEGER NOT NULL DEFAULT 0,
                last_char_offset INTEGER NOT NULL DEFAULT 0,
                added_time INTEGER NOT NULL,
                last_read_time INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_CHAPTERS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                book_id INTEGER NOT NULL,
                chapter_index INTEGER NOT NULL,
                title TEXT NOT NULL,
                start_byte_offset INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_chapters_book ON $TABLE_CHAPTERS(book_id, chapter_index)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_CHAPTERS")
        db.execSQL("DROP TABLE IF EXISTS $TABLE_BOOKS")
        onCreate(db)
    }

    fun insertBook(
        title: String,
        filePath: String,
        charset: String,
        fileSize: Long,
        chapterCount: Int,
        addedTime: Long
    ): Long {
        val values = ContentValues().apply {
            put("title", title)
            put("file_path", filePath)
            put("charset", charset)
            put("file_size", fileSize)
            put("chapter_count", chapterCount)
            put("added_time", addedTime)
        }
        return writableDatabase.insert(TABLE_BOOKS, null, values)
    }

    fun insertChapters(bookId: Long, chapters: List<Triple<Int, String, Long>>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            chapters.forEach { (index, title, offset) ->
                val values = ContentValues().apply {
                    put("book_id", bookId)
                    put("chapter_index", index)
                    put("title", title)
                    put("start_byte_offset", offset)
                }
                db.insert(TABLE_CHAPTERS, null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun updateProgress(bookId: Long, chapterIndex: Int, charOffset: Int, readTime: Long) {
        val values = ContentValues().apply {
            put("last_chapter_index", chapterIndex)
            put("last_char_offset", charOffset)
            put("last_read_time", readTime)
        }
        writableDatabase.update(
            TABLE_BOOKS,
            values,
            "id = ?",
            arrayOf(bookId.toString())
        )
    }

    fun deleteBook(bookId: Long) {
        writableDatabase.delete(TABLE_CHAPTERS, "book_id = ?", arrayOf(bookId.toString()))
        writableDatabase.delete(TABLE_BOOKS, "id = ?", arrayOf(bookId.toString()))
    }

    fun getBook(bookId: Long): Book? {
        readableDatabase.query(
            TABLE_BOOKS, null, "id = ?", arrayOf(bookId.toString()),
            null, null, null
        ).use { c ->
            if (!c.moveToFirst()) return null
            return cursorToBook(c)
        }
    }

    fun getAllBooks(): List<Book> {
        val result = ArrayList<Book>()
        readableDatabase.query(
            TABLE_BOOKS, null, null, null, null, null,
            "last_read_time DESC, added_time DESC"
        ).use { c ->
            while (c.moveToNext()) result.add(cursorToBook(c))
        }
        return result
    }

    fun getChapters(bookId: Long): List<Chapter> {
        val result = ArrayList<Chapter>()
        readableDatabase.query(
            TABLE_CHAPTERS, null, "book_id = ?", arrayOf(bookId.toString()),
            null, null, "chapter_index ASC"
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    Chapter(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        bookId = bookId,
                        index = c.getInt(c.getColumnIndexOrThrow("chapter_index")),
                        title = c.getString(c.getColumnIndexOrThrow("title")),
                        startByteOffset = c.getLong(c.getColumnIndexOrThrow("start_byte_offset"))
                    )
                )
            }
        }
        return result
    }

    private fun cursorToBook(c: android.database.Cursor): Book = Book(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        title = c.getString(c.getColumnIndexOrThrow("title")),
        filePath = c.getString(c.getColumnIndexOrThrow("file_path")),
        charset = c.getString(c.getColumnIndexOrThrow("charset")),
        fileSize = c.getLong(c.getColumnIndexOrThrow("file_size")),
        chapterCount = c.getInt(c.getColumnIndexOrThrow("chapter_count")),
        lastChapterIndex = c.getInt(c.getColumnIndexOrThrow("last_chapter_index")),
        lastCharOffset = c.getInt(c.getColumnIndexOrThrow("last_char_offset")),
        addedTime = c.getLong(c.getColumnIndexOrThrow("added_time")),
        lastReadTime = c.getLong(c.getColumnIndexOrThrow("last_read_time"))
    )
}
