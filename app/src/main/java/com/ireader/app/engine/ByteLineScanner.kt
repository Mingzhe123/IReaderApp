package com.ireader.app.engine

import java.io.ByteArrayOutputStream
import java.io.FileInputStream

/**
 * 按字节扫描文本行，回调每行的【字节起始偏移】和原始字节。
 * UTF-8 / GBK 的多字节序列中不会出现 0x0A，因此按换行字节切分对这两种编码安全。
 * 使用 16KB 缓冲区批量读取，10M 以上文件可在秒级完成。
 */
class ByteLineScanner(private val filePath: String) {

    fun forEachLine(action: (lineStartOffset: Long, lineBytes: ByteArray) -> Unit) {
        val readBuffer = ByteArray(16 * 1024)
        val lineBuffer = ByteArrayOutputStream(256)
        var lineStart = 0L
        var position = 0L

        FileInputStream(filePath).use { fis ->
            while (true) {
                val read = fis.read(readBuffer)
                if (read == -1) {
                    if (lineBuffer.size() > 0) {
                        action(lineStart, stripCR(lineBuffer))
                    }
                    return
                }
                for (i in 0 until read) {
                    val b = readBuffer[i]
                    if (b == 0x0A.toByte()) {
                        action(lineStart, stripCR(lineBuffer))
                        lineBuffer.reset()
                        lineStart = position + i + 1
                    } else {
                        lineBuffer.write(b.toInt())
                    }
                }
                position += read
            }
        }
    }

    private fun stripCR(out: ByteArrayOutputStream): ByteArray {
        val bytes = out.toByteArray()
        if (bytes.isNotEmpty() && bytes.last() == 0x0D.toByte()) {
            return bytes.copyOf(bytes.size - 1)
        }
        return bytes
    }
}
