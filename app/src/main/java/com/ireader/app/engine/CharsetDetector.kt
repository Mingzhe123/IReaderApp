package com.ireader.app.engine

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * TXT 编码检测：
 * 1. BOM 识别 UTF-8 / UTF-16LE / UTF-16BE
 * 2. 无 BOM 时严格尝试 UTF-8 解码采样，失败则按 GBK 处理（国内 Windows 最常见）
 */
object CharsetDetector {

    val GBK: Charset = Charset.forName("GBK")

    fun detect(sample: ByteArray): Charset {
        if (sample.size >= 3 &&
            (sample[0].toInt() and 0xFF) == 0xEF &&
            (sample[1].toInt() and 0xFF) == 0xBB &&
            (sample[2].toInt() and 0xFF) == 0xBF
        ) {
            return Charsets.UTF_8
        }
        if (sample.size >= 2 &&
            (sample[0].toInt() and 0xFF) == 0xFF &&
            (sample[1].toInt() and 0xFF) == 0xFE
        ) {
            return Charsets.UTF_16LE
        }
        if (sample.size >= 2 &&
            (sample[0].toInt() and 0xFF) == 0xFE &&
            (sample[1].toInt() and 0xFF) == 0xFF
        ) {
            return Charsets.UTF_16BE
        }

        // 采样可能在多字节字符中间被截断，末尾最多回退 3 字节再严格解码
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        for (trim in 0..3) {
            val len = sample.size - trim
            if (len <= 0) break
            try {
                decoder.decode(ByteBuffer.wrap(sample, 0, len))
                return Charsets.UTF_8
            } catch (e: Exception) {
                decoder.reset()
            }
        }
        return GBK
    }
}
