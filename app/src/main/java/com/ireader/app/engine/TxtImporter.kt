package com.ireader.app.engine

import android.content.Context
import android.net.Uri
import com.ireader.app.data.BookRepository
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.charset.Charset

/**
 * TXT 导入与章节内容读取。
 *
 * 大文件策略：
 * - 导入时流式复制到内部存储，不整文件读入内存
 * - 章节扫描只保留每章的字节偏移，章节表数据量很小
 * - 阅读时按章节用 RandomAccessFile seek 读取，单章文本通常仅几十 KB
 */
object TxtImporter {

    private const val SAMPLE_SIZE = 4096
    private const val BUFFER_SIZE = 64 * 1024

    data class ImportResult(
        val bookId: Long,
        val title: String,
        val chapterCount: Int
    )

    /**
     * 在 IO 线程执行的完整导入流程。
     */
    fun import(
        context: Context,
        repository: BookRepository,
        uri: Uri,
        displayName: String
    ): ImportResult {
        val title = displayName.substringBeforeLast('.', displayName)

        val booksDir = File(context.filesDir, "books").apply { mkdirs() }
        val targetFile = File(booksDir, "book_${System.currentTimeMillis()}.txt")

        // 1. 复制原始字节
        context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "无法读取所选文件" }
            FileOutputStream(targetFile).use { output ->
                input.copyTo(output, BUFFER_SIZE)
            }
        }

        // 2. 检测编码
        val sample = ByteArray(SAMPLE_SIZE)
        val sampleLen = RandomAccessFile(targetFile, "r").use { raf ->
            raf.read(sample)
        }
        val detected = CharsetDetector.detect(sample.copyOf(sampleLen.coerceAtLeast(0)))

        // 3. UTF-16 或带 BOM 的文件统一转成无 BOM 的 UTF-8，后续引擎只处理 UTF-8/GBK
        val finalCharset = if (detected == Charsets.UTF_16LE ||
            detected == Charsets.UTF_16BE ||
            hasUtf8Bom(targetFile)
        ) {
            transcodeToUtf8(targetFile, detected)
            Charsets.UTF_8.name()
        } else {
            detected.name()
        }

        // 4. 扫描章节
        val rawChapters = ArrayList<Triple<Int, String, Long>>()
        var index = 0
        ByteLineScanner(targetFile.absolutePath).forEachLine { offset, bytes ->
            val line = String(bytes, Charset.forName(finalCharset))
            if (ChapterPattern.isChapterTitle(line)) {
                rawChapters.add(Triple(index, line.trim(), offset))
                index++
            }
        }

        val chapters = ArrayList<Triple<Int, String, Long>>()
        when {
            rawChapters.isEmpty() -> {
                // 完全没有章节标题：整本书作为一个章节
                chapters.add(Triple(0, title, 0L))
            }
            rawChapters[0].third > 0L -> {
                // 第一章之前有内容（封面/版权页等），补一个虚拟章节，避免内容丢失
                chapters.add(Triple(0, "开始阅读", 0L))
                rawChapters.forEach { (i, t, o) ->
                    chapters.add(Triple(i + 1, t, o))
                }
            }
            else -> chapters.addAll(rawChapters)
        }

        // 5. 落库
        val bookId = repository.saveBook(
            title = title,
            filePath = targetFile.absolutePath,
            charset = finalCharset,
            fileSize = targetFile.length(),
            chapters = chapters,
            addedTime = System.currentTimeMillis()
        )

        return ImportResult(bookId, title, chapters.size)
    }

    /**
     * 读取指定章节的文本。[endOffset] 为下一章的字节偏移，最后一章传文件长度。
     */
    fun readChapterText(
        filePath: String,
        charset: String,
        startOffset: Long,
        endOffset: Long
    ): String {
        val length = (endOffset - startOffset).toInt().coerceAtLeast(0)
        if (length == 0) return ""
        val bytes = ByteArray(length)
        RandomAccessFile(filePath, "r").use { raf ->
            raf.seek(startOffset)
            var readTotal = 0
            while (readTotal < length) {
                val read = raf.read(bytes, readTotal, length - readTotal)
                if (read == -1) break
                readTotal += read
            }
            return String(bytes, 0, readTotal, Charset.forName(charset))
        }
    }

    private fun hasUtf8Bom(file: File): Boolean {
        RandomAccessFile(file, "r").use { raf ->
            val b0 = raf.read()
            val b1 = raf.read()
            val b2 = raf.read()
            return b0 == 0xEF && b1 == 0xBB && b2 == 0xBF
        }
    }

    private fun transcodeToUtf8(file: File, source: Charset) {
        val sourceBytes = file.readBytes()
        val skipBom: Int = when {
            source == Charsets.UTF_16LE || source == Charsets.UTF_16BE -> 2
            source == Charsets.UTF_8 && hasUtf8Bom(file) -> 3
            else -> 0
        }
        val text = String(sourceBytes, skipBom, sourceBytes.size - skipBom, source)
        FileOutputStream(file).use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }
}
