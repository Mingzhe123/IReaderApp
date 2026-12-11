package com.ireader.app.ui.reader

import android.content.res.ColorStateList
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.widget.SeekBar
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.ireader.app.App
import com.ireader.app.R
import com.ireader.app.data.Book
import com.ireader.app.data.Chapter
import com.ireader.app.data.ReaderSettings
import com.ireader.app.databinding.ActivityReaderBinding
import com.ireader.app.databinding.DialogChapterBinding
import com.ireader.app.engine.BookPager
import com.ireader.app.engine.ReaderTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReaderActivity : AppCompatActivity() {

    private lateinit var binding: ActivityReaderBinding
    private val repository get() = (application as App).repository
    private val settings get() = ReaderSettings.instance

    private var book: Book? = null
    private var chapters: List<Chapter> = emptyList()
    private var pager: BookPager? = null

    private var dataReady = false
    private var viewReady = false
    private var menuVisible = false

    private val spacingCycle = floatArrayOf(1.2f, 1.4f, 1.6f, 1.8f, 2.0f)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReaderBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val bookId = intent.getLongExtra(EXTRA_BOOK_ID, -1L)
        if (bookId == -1L) {
            finish()
            return
        }

        binding.readerView.onViewReady = { _, _ ->
            viewReady = true
            tryInit()
        }
        binding.readerView.onCenterTap = { toggleMenu() }
        binding.readerView.onPageChanged = { saveProgress() }

        binding.btnBack.setOnClickListener { finish() }
        binding.tabChapter.setOnClickListener { showChapterDialog() }
        binding.tabBrightness.setOnClickListener { togglePanel(binding.panelBrightness) }
        binding.tabSettings.setOnClickListener { togglePanel(binding.panelSettings) }
        binding.tabNight.setOnClickListener { switchNightMode() }

        binding.seekBrightness.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar?, progress: Int, fromUser: Boolean
                ) {
                    if (fromUser) applyManualBrightness(progress / 100f)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            }
        )
        binding.btnSystemBrightness.setOnClickListener { useSystemBrightness() }

        binding.btnFontMinus.setOnClickListener { changeFontSize(-1f) }
        binding.btnFontPlus.setOnClickListener { changeFontSize(1f) }
        binding.btnLineSpacing.setOnClickListener { cycleLineSpacing() }

        listOf(
            binding.theme0 to 0,
            binding.theme1 to 1,
            binding.theme2 to 2,
            binding.theme3 to 3
        ).forEach { (view, index) ->
            view.setOnClickListener { selectTheme(index) }
        }

        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                val b = repository.getBook(bookId)
                val cs = repository.getChapters(bookId)
                b to cs
            }
            book = data.first
            chapters = data.second
            if (book == null) {
                finish()
                return@launch
            }
            binding.textBookTitle.text = book!!.title
            dataReady = true
            tryInit()
        }
    }

    /**
     * 数据与 View 尺寸都就绪后创建分页引擎并恢复上次位置。
     */
    private fun tryInit() {
        if (!dataReady || !viewReady || pager != null) return
        val b = book ?: return

        val p = BookPager(
            filePath = b.filePath,
            charset = b.charset,
            chapters = chapters,
            contentWidth = binding.readerView.contentWidth(),
            contentHeight = binding.readerView.contentHeight()
        )
        p.configTypography(
            textSizePx = settings.textSizeSp * resources.displayMetrics.scaledDensity,
            lineSpacing = settings.lineSpacing,
            textColor = ReaderTheme.of(settings.themeIndex).textColor
        )
        // 直接定位到上次阅读的章节与章节内偏移
        p.loadChapter(b.lastChapterIndex, b.lastCharOffset)
        pager = p
        binding.readerView.attach(p)
        applyTheme()
        initBrightnessPanel()
        binding.btnLineSpacing.text = formatSpacing(settings.lineSpacing)
    }

    // ---------------- 菜单显隐 ----------------

    private fun toggleMenu() {
        if (menuVisible) hideMenu() else showMenu()
    }

    private fun showMenu() {
        menuVisible = true
        binding.topBar.visibility = View.VISIBLE
        binding.bottomContainer.visibility = View.VISIBLE
    }

    private fun hideMenu() {
        menuVisible = false
        binding.topBar.visibility = View.GONE
        binding.bottomContainer.visibility = View.GONE
        binding.panelBrightness.visibility = View.GONE
        binding.panelSettings.visibility = View.GONE
    }

    private fun togglePanel(panel: View) {
        val newVisibility = if (panel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        binding.panelBrightness.visibility = View.GONE
        binding.panelSettings.visibility = View.GONE
        panel.visibility = newVisibility
    }

    // ---------------- 章节目录 ----------------

    private fun showChapterDialog() {
        val p = pager ?: return
        val dialogBinding = DialogChapterBinding.inflate(layoutInflater)
        val dialog = BottomSheetDialog(this)
        dialog.setContentView(dialogBinding.root)

        dialogBinding.textChapterHeader.text = "目录（${chapters.size} 章）"
        val accent = getColor(R.color.primary)
        val normal = ReaderTheme.of(settings.themeIndex).barTextColor
        dialogBinding.textChapterHeader.setTextColor(normal)

        dialogBinding.recyclerChapters.adapter = ChapterAdapter(
            chapters = chapters,
            currentIndex = p.chapterIndex,
            accentColor = accent,
            normalColor = normal,
            onClick = { index ->
                p.loadChapter(index, 0)
                saveProgress()
                dialog.dismiss()
                hideMenu()
            }
        )
        dialogBinding.recyclerChapters.layoutManager =
            androidx.recyclerview.widget.LinearLayoutManager(this)
        dialogBinding.recyclerChapters.scrollToPosition(p.chapterIndex)
        dialog.show()
    }

    // ---------------- 夜间模式 ----------------

    private fun switchNightMode() {
        settings.themeIndex = if (settings.themeIndex == 3) 0 else 3
        applyTheme()
        rebuildPager()
    }

    private fun selectTheme(index: Int) {
        settings.themeIndex = index
        applyTheme()
        rebuildPager()
    }

    // ---------------- 字号 / 行距 ----------------

    private fun changeFontSize(delta: Float) {
        settings.textSizeSp = settings.textSizeSp + delta
        rebuildPager()
    }

    private fun cycleLineSpacing() {
        val current = settings.lineSpacing
        val next = spacingCycle.firstOrNull { it > current + 0.01f }
            ?: spacingCycle.first()
        settings.lineSpacing = next
        binding.btnLineSpacing.text = formatSpacing(next)
        rebuildPager()
    }

    private fun formatSpacing(value: Float): String =
        String.format(java.util.Locale.US, "%.1f", value)

    /**
     * 排版参数变化后重新分页，保持当前章节内位置。
     */
    private fun rebuildPager() {
        val p = pager ?: return
        p.configTypography(
            textSizePx = settings.textSizeSp * resources.displayMetrics.scaledDensity,
            lineSpacing = settings.lineSpacing,
            textColor = ReaderTheme.of(settings.themeIndex).textColor
        )
        binding.readerView.refreshAfterSettingsChanged()
        saveProgress()
    }

    // ---------------- 主题着色 ----------------

    private fun applyTheme() {
        val theme = ReaderTheme.of(settings.themeIndex)
        binding.readerView.applyTheme(theme)

        binding.topBar.setBackgroundColor(theme.barBackground)
        binding.bottomBar.setBackgroundColor(theme.barBackground)
        binding.panelBrightness.setBackgroundColor(theme.barBackground)
        binding.panelSettings.setBackgroundColor(theme.barBackground)

        binding.textBookTitle.setTextColor(theme.barTextColor)
        tintBarIcons(theme.barTextColor)
        tintPanelTexts(theme.barTextColor)

        val light = settings.themeIndex != 3
        WindowInsetsControllerCompat(window, binding.root)
            .isAppearanceLightStatusBars = light
        window.statusBarColor = theme.barBackground
    }

    private fun tintBarIcons(color: Int) {
        binding.btnBack.imageTintList = ColorStateList.valueOf(color)
        val tabIcons = listOf(
            R.id.tabChapter,
            R.id.tabBrightness,
            R.id.tabNight,
            R.id.tabSettings
        ).map { id ->
            binding.root.findViewById<android.widget.LinearLayout>(id)
                .getChildAt(0) as android.widget.ImageView
        }
        tabIcons.forEach { it.imageTintList = ColorStateList.valueOf(color) }

        val tabLabels = listOf(
            R.id.tabChapter,
            R.id.tabBrightness,
            R.id.tabNight,
            R.id.tabSettings
        ).map { id ->
            binding.root.findViewById<android.widget.LinearLayout>(id)
                .getChildAt(1) as android.widget.TextView
        }
        tabLabels.forEach { it.setTextColor(color) }
    }

    private fun tintPanelTexts(color: Int) {
        val panels = listOf(binding.panelBrightness, binding.panelSettings)
        panels.forEach { panel ->
            for (i in 0 until panel.childCount) {
                val child = panel.getChildAt(i)
                if (child is android.widget.TextView) child.setTextColor(color)
                if (child is android.widget.LinearLayout) {
                    for (j in 0 until child.childCount) {
                        val grand = child.getChildAt(j)
                        if (grand is android.widget.TextView) grand.setTextColor(color)
                    }
                }
            }
        }
    }

    // ---------------- 亮度 ----------------

    private fun initBrightnessPanel() {
        when (settings.brightness) {
            -1f -> {
                val system = readSystemBrightness()
                binding.seekBrightness.progress = (system / 255f * 100).toInt()
                window.attributes = window.attributes.apply {
                    screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
            }
            else -> {
                val progress = (settings.brightness * 100).toInt()
                binding.seekBrightness.progress = progress
                applyManualBrightness(settings.brightness)
            }
        }
    }

    private fun applyManualBrightness(value: Float) {
        val v = value.coerceIn(0.01f, 1f)
        window.attributes = window.attributes.apply { screenBrightness = v }
        settings.brightness = v
    }

    private fun useSystemBrightness() {
        settings.brightness = -1f
        window.attributes = window.attributes.apply {
            screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        binding.seekBrightness.progress =
            (readSystemBrightness() / 255f * 100).toInt()
    }

    private fun readSystemBrightness(): Int = try {
        Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS)
    } catch (e: Exception) {
        128
    }

    // ---------------- 进度持久化 ----------------

    private fun saveProgress() {
        val p = pager ?: return
        val b = book ?: return
        repository.saveProgress(b.id, p.chapterIndex, p.currentChapterOffset())
    }

    override fun onPause() {
        super.onPause()
        saveProgress()
    }

    companion object {
        const val EXTRA_BOOK_ID = "extra_book_id"
    }
}
