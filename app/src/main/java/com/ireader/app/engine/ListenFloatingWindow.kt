package com.ireader.app.engine

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

/**
 * 听书悬浮窗：半透明红色圆形，点击停止听书，显示 5 秒后自动隐藏。
 * 需要 SYSTEM_ALERT_WINDOW 权限。
 */
class ListenFloatingWindow(private val context: Context) {

    interface OnStopListener {
        fun onStopClicked()
    }

    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var floatView: TextView? = null
    private var listener: OnStopListener? = null

    private val autoHideRunnable = Runnable { removeView() }

    fun setListener(l: OnStopListener) {
        listener = l
    }

    fun hasPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    /**
     * 显示悬浮窗；无权限时直接忽略，由调用方引导授权。
     */
    fun show() {
        if (!hasPermission()) return
        removeView()

        val density = context.resources.displayMetrics.density
        // 64dp 圆形，保证手指点击有足够的容错区域。
        val size = (64 * density).toInt()

        val view = TextView(context).apply {
            text = "停止"
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            val bg = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                // 半透明红色
                setColor(Color.parseColor("#99FF0000"))
            }
            background = bg
            setOnClickListener {
                listener?.onStopClicked()
                hide()
            }
        }

        val params = WindowManager.LayoutParams(
            size,
            size,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (24 * density).toInt()
            y = (220 * density).toInt()
        }

        windowManager.addView(view, params)
        floatView = view

        handler.removeCallbacks(autoHideRunnable)
        handler.postDelayed(autoHideRunnable, AUTO_HIDE_MS)
    }

    fun hide() {
        handler.removeCallbacks(autoHideRunnable)
        removeView()
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun removeView() {
        floatView?.let { v ->
            try {
                windowManager.removeView(v)
            } catch (e: Exception) {
                // 视图已不存在时忽略
            }
        }
        floatView = null
    }

    companion object {
        private const val AUTO_HIDE_MS = 5000L
    }
}
