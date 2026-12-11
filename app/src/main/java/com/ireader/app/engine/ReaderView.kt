package com.ireader.app.engine

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/**
 * 阅读渲染 View：背景 + StaticLayout 按页绘制 + 底部页码，
 * 支持点击左右区域翻页、点击中间呼出菜单、水平拖动翻页（带平滑动画）。
 */
class ReaderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private var pager: BookPager? = null
    private var theme: ReaderTheme = ReaderTheme.of(0)

    private val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12f * resources.displayMetrics.scaledDensity
    }

    /** 拖动/动画产生的水平偏移，范围 [-width, width]，负值向左（下一页） */
    private var dragOffsetX = 0f
    private var dragging = false
    private var animating = false

    var onCenterTap: (() -> Unit)? = null
    var onPageChanged: (() -> Unit)? = null
    var onViewReady: ((contentWidth: Int, contentHeight: Int) -> Unit)? = null

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                if (animating) return true
                val w = width.toFloat()
                when {
                    e.x < w / 3f -> startTurnAnimation(forward = false)
                    e.x > w * 2f / 3f -> startTurnAnimation(forward = true)
                    else -> onCenterTap?.invoke()
                }
                return true
            }

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                if (animating || abs(distanceX) <= abs(distanceY)) return false
                dragging = true
                val target = dragOffsetX - distanceX
                dragOffsetX = target.coerceIn(-width.toFloat(), width.toFloat())
                constrainAtBookEdge()
                invalidate()
                return true
            }

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (!dragging || abs(velocityX) <= abs(velocityY)) return false
                if (abs(velocityX) > 480) {
                    // 速度达标即确认翻页；方向由 finishDrag 按 dragOffsetX 正负判断，
                    // 不能用 velocityX<0 决定 commit，否则向右回滑会被误判为回弹
                    finishDrag(commit = true)
                    return true
                }
                return false
            }
        }
    )

    fun attach(bookPager: BookPager) {
        pager = bookPager
        applyTheme(ReaderTheme.of(com.ireader.app.data.ReaderSettings.instance.themeIndex))
        invalidate()
    }

    fun applyTheme(theme: ReaderTheme) {
        this.theme = theme
        setBackgroundColor(theme.background)
        footerPaint.color = theme.textColor
        invalidate()
    }

    fun refreshAfterSettingsChanged() {
        pager?.rebuild()
        invalidate()
        onPageChanged?.invoke()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0 && (w != oldw || h != oldh)) {
            onViewReady?.invoke(contentWidth(), contentHeight())
        }
    }

    fun contentWidth(): Int = width - paddingLeft - paddingRight

    fun contentHeight(): Int = height - paddingTop - paddingBottom

    override fun onTouchEvent(event: MotionEvent): Boolean {
        gestureDetector.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL
        ) {
            // onFling 可能已经启动动画，这里必须跳过，否则会重复 commit 多翻一页
            if (dragging && !animating) {
                finishDrag(commit = abs(dragOffsetX) > width / 3f)
            }
        }
        return true
    }

    /**
     * 书籍首尾页禁止继续向边界外拖
     */
    private fun constrainAtBookEdge() {
        val p = pager ?: return
        if (dragOffsetX > 0f && p.chapterIndex == 0 &&
            p.globalPageIndex == 0 && p.chapterCount > 0
        ) {
            dragOffsetX = 0f
        }
        if (dragOffsetX < 0f && p.chapterIndex == p.chapterCount - 1 &&
            p.globalPageIndex == p.pageCount() - 1
        ) {
            dragOffsetX = 0f
        }
    }

    private fun finishDrag(commit: Boolean) {
        if (animating) return // 防重入：动画已在运行时不再启动第二个
        val forward = dragOffsetX < 0f
        if (commit && dragOffsetX != 0f) {
            animateToEdge(forward)
        } else {
            springBack()
        }
    }

    private fun startTurnAnimation(forward: Boolean) {
        val p = pager ?: return
        if (forward) {
            if (p.chapterIndex == p.chapterCount - 1 &&
                p.globalPageIndex == p.pageCount() - 1
            ) return
        } else {
            if (p.chapterIndex == 0 && p.globalPageIndex == 0) return
        }
        animateToEdge(forward)
    }

    private fun animateToEdge(forward: Boolean) {
        val from = dragOffsetX
        val to = if (forward) -width.toFloat() else width.toFloat()
        animating = true
        ValueAnimator.ofFloat(from, to).apply {
            duration = 260
            addUpdateListener { anim ->
                dragOffsetX = anim.animatedValue as Float
                invalidate()
                if (dragOffsetX == to) {
                    commitTurn(forward)
                }
            }
            start()
        }
    }

    private fun springBack() {
        val from = dragOffsetX
        animating = true
        ValueAnimator.ofFloat(from, 0f).apply {
            duration = 220
            addUpdateListener { anim ->
                dragOffsetX = anim.animatedValue as Float
                invalidate()
                if (dragOffsetX == 0f) {
                    animating = false
                    dragging = false
                }
            }
            start()
        }
    }

    private fun commitTurn(forward: Boolean) {
        val p = pager ?: return
        if (forward) p.nextPage() else p.prevPage()
        dragOffsetX = 0f
        dragging = false
        animating = false
        invalidate()
        onPageChanged?.invoke()
    }

    override fun onDraw(canvas: Canvas) {
        val p = pager ?: return
        canvas.drawColor(theme.background)

        val (chunk, page) = p.currentChunkPage()
        drawPage(canvas, chunk, page, dragOffsetX)

        // 拖动/动画期间露出相邻页
        if (dragOffsetX != 0f) {
            val forward = dragOffsetX < 0f
            drawNeighbor(canvas, forward)
        }

        drawFooter(canvas, p)
    }

    private fun drawNeighbor(canvas: Canvas, forward: Boolean) {
        val p = pager ?: return
        val neighborGlobal = p.globalPageIndex + if (forward) 1 else -1
        if (forward && neighborGlobal < p.pageCount()) {
            val (chunk, page) = p.resolvePage(neighborGlobal)
            drawPage(canvas, chunk, page, width.toFloat() + dragOffsetX)
        } else if (!forward && neighborGlobal >= 0) {
            val (chunk, page) = p.resolvePage(neighborGlobal)
            drawPage(canvas, chunk, page, -width.toFloat() + dragOffsetX)
        } else {
            // 跨章翻页：相邻侧只画背景，commit 后新章节从边缘进入
            val bgX = if (forward) width.toFloat() + dragOffsetX
            else -width.toFloat() + dragOffsetX
            canvas.drawRect(
                bgX, 0f, bgX + width, height.toFloat(),
                Paint().apply { color = theme.background }
            )
        }
    }

    private fun drawPage(canvas: Canvas, chunk: Chunk, page: Page, dx: Float) {
        canvas.save()
        canvas.translate(dx, 0f)
        canvas.clipRect(
            paddingLeft.toFloat(),
            paddingTop.toFloat(),
            (width - paddingRight).toFloat(),
            (paddingTop + contentHeight()).toFloat()
        )
        val lineTop = chunk.layout.getLineTop(page.startLine)
        canvas.translate(
            paddingLeft.toFloat(),
            paddingTop.toFloat() - lineTop
        )
        chunk.layout.draw(canvas)
        canvas.restore()
    }

    private fun drawFooter(canvas: Canvas, p: BookPager) {
        val percent = (p.progress() * 100).toInt()
        val text = "${p.currentChapterTitle()}  ${p.globalPageIndex + 1}/${p.pageCount()}  $percent%"
        footerPaint.color = theme.textColor
        val textWidth = footerPaint.measureText(text)
        val x = (width - textWidth) / 2f
        val y = height - 12f * resources.displayMetrics.density
        canvas.drawText(text, x, y, footerPaint)
    }
}
