package com.ireader.app.data

import android.content.Context
import android.content.SharedPreferences

/**
 * 阅读设置：字号、行距、背景主题、屏幕亮度。
 * 全局单例，阅读页修改后即时生效并持久化。
 */
class ReaderSettings private constructor(private val sp: SharedPreferences) {

    /** 正文字号（sp），范围 14..30 */
    var textSizeSp: Float
        get() = sp.getFloat(KEY_TEXT_SIZE, 18f)
        set(value) = sp.edit().putFloat(KEY_TEXT_SIZE, value.coerceIn(14f, 30f)).apply()

    /** 行距倍数，范围 1.0..2.0 */
    var lineSpacing: Float
        get() = sp.getFloat(KEY_LINE_SPACING, 1.4f)
        set(value) = sp.edit().putFloat(KEY_LINE_SPACING, value.coerceIn(1.0f, 2.0f)).apply()

    /** 背景主题：0 简约白 1 羊皮纸 2 护眼绿 3 夜间 */
    var themeIndex: Int
        get() = sp.getInt(KEY_THEME, 0)
        set(value) = sp.edit().putInt(KEY_THEME, value.coerceIn(0, 3)).apply()

    /**
     * 屏幕亮度：-1 表示跟随系统，0..1 为手动亮度
     */
    var brightness: Float
        get() = sp.getFloat(KEY_BRIGHTNESS, -1f)
        set(value) = sp.edit().putFloat(KEY_BRIGHTNESS, value).apply()

    companion object {
        private const val PREF_NAME = "reader_settings"
        private const val KEY_TEXT_SIZE = "text_size"
        private const val KEY_LINE_SPACING = "line_spacing"
        private const val KEY_THEME = "theme"
        private const val KEY_BRIGHTNESS = "brightness"

        lateinit var instance: ReaderSettings
            private set

        fun init(context: Context) {
            if (!::instance.isInitialized) {
                instance = ReaderSettings(
                    context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                )
            }
        }
    }
}
