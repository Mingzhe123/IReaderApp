package com.ireader.app.engine

import android.graphics.Color

/**
 * 四套阅读主题，与设置面板对应。
 */
data class ReaderTheme(
    val background: Int,
    val textColor: Int,
    val barBackground: Int,
    val barTextColor: Int
) {
    companion object {
        val THEMES = listOf(
            // 0 简约白
            ReaderTheme(
                background = Color.parseColor("#F5F0E6"),
                textColor = Color.parseColor("#333333"),
                barBackground = Color.parseColor("#FFFFFF"),
                barTextColor = Color.parseColor("#333333")
            ),
            // 1 羊皮纸
            ReaderTheme(
                background = Color.parseColor("#E8DCC0"),
                textColor = Color.parseColor("#5B4636"),
                barBackground = Color.parseColor("#F2E8D2"),
                barTextColor = Color.parseColor("#5B4636")
            ),
            // 2 护眼绿
            ReaderTheme(
                background = Color.parseColor("#C7EDCC"),
                textColor = Color.parseColor("#2F4F33"),
                barBackground = Color.parseColor("#D8F2DB"),
                barTextColor = Color.parseColor("#2F4F33")
            ),
            // 3 夜间
            ReaderTheme(
                background = Color.parseColor("#1A1A1A"),
                textColor = Color.parseColor("#999999"),
                barBackground = Color.parseColor("#2B2B2B"),
                barTextColor = Color.parseColor("#DDDDDD")
            )
        )

        fun of(index: Int): ReaderTheme = THEMES[index.coerceIn(0, THEMES.size - 1)]
    }
}
