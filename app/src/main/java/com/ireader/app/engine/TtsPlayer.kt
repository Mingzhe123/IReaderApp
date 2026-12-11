package com.ireader.app.engine

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

/**
 * TTS 播放器：逐段入队朗读，支持暂停/继续（stop + 记录位置重建队列）、
 * 语速调节、朗读位置回调与整章完成回调。
 */
class TtsPlayer(context: Context) {

    companion object {
        private const val TAG = "TtsPlayer"
    }

    enum class State { INITIALIZING, IDLE, PLAYING, PAUSED, FINISHED }

    interface Callback {
        fun onStateChanged(state: State)
        fun onPosition(originalOffset: Int)
        fun onAllDone()
        fun onError(message: String)
    }

    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var callback: Callback? = null

    var state: State = State.INITIALIZING
        private set

    private var segments: List<SpeakSegment> = emptyList()
    private var generation = 0
    private var resumeSegment = 0
    private var resumeChar = 0
    private var lastRangeOffset = 0

    var speechRate: Float = 1.0f
        private set

    private var pendingPlay: Pair<List<SpeakSegment>, Int>? = null

    fun setCallback(cb: Callback) {
        callback = cb
    }

    init {
        tts = TextToSpeech(appContext) { status ->
            Log.i(TAG, "onInit status=$status")
            if (status == TextToSpeech.SUCCESS) {
                val t = tts ?: return@TextToSpeech
                val langResult = t.setLanguage(Locale.CHINESE)
                Log.i(TAG, "setLanguage result=$langResult")
                if (langResult == TextToSpeech.LANG_MISSING_DATA ||
                    langResult == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    callback?.onError("系统缺少中文语音引擎，请在系统设置中安装 TTS 语音数据")
                    return@TextToSpeech
                }
                t.setOnUtteranceProgressListener(progressListener)
                updateState(State.IDLE)
                pendingPlay?.let { (segs, start) ->
                    pendingPlay = null
                    play(segs, start)
                }
            } else {
                callback?.onError("TTS 引擎初始化失败")
            }
        }
    }

    /**
     * 播放给定段落，[startOffset] 为章节内起始偏移，早于该偏移的段落跳过。
     */
    fun play(segments: List<SpeakSegment>, startOffset: Int = 0) {
        if (state == State.INITIALIZING) {
            pendingPlay = segments to startOffset
            return
        }
        if (segments.isEmpty()) {
            updateState(State.FINISHED)
            callback?.onAllDone()
            return
        }
        generation++
        this.segments = segments
        this.resumeSegment = segments.indexOfFirst { it.originalEnd > startOffset }
            .coerceAtLeast(0)
        this.resumeChar = 0
        Log.i(TAG, "play segs=${segments.size} startOffset=$startOffset resumeSeg=$resumeSegment")
        enqueueFrom(resumeSegment, 0)
        updateState(State.PLAYING)
    }

    fun pause() {
        if (state != State.PLAYING) return
        // resumeSegment 已由 onDone 维护为当前正在朗读的段，先保存。
        val currentSeg = resumeSegment
        // 递增 generation，使队列中已有 utterance 的 id 全部过期：
        // tts.stop() 触发的异步 onDone/onRangeStart 会被 parseUtterance 过滤，
        // 避免暂停后状态被错误推进、跳过当前段或误触发 onAllDone 自动跳章。
        generation++
        tts?.stop()
        resumeSegment = currentSeg
        // 该引擎不回调 onRangeStart，拿不到段内位置，继续时从当前段开头重读。
        resumeChar = 0
        lastRangeOffset = 0
        updateState(State.PAUSED)
    }

    fun resume() {
        if (state != State.PAUSED) return
        enqueueFrom(resumeSegment, 0)
        updateState(State.PLAYING)
    }

    fun stop() {
        generation++
        tts?.stop()
        segments = emptyList()
        updateState(State.IDLE)
    }

    fun setRate(rate: Float) {
        speechRate = rate.coerceIn(0.5f, 2.5f)
        tts?.setSpeechRate(speechRate)
    }

    fun isActive(): Boolean = state == State.PLAYING || state == State.PAUSED

    fun shutdown() {
        generation++
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    private fun enqueueFrom(segmentIndex: Int, charInSegment: Int) {
        val t = tts ?: return
        t.stop()
        if (segmentIndex !in segments.indices) {
            updateState(State.FINISHED)
            callback?.onAllDone()
            return
        }
        resumeSegment = segmentIndex
        var queued = 0
        segments.forEachIndexed { i, seg ->
            if (i < segmentIndex) return@forEachIndexed
            val text = if (i == segmentIndex) {
                seg.text.substring(charInSegment.coerceAtMost(seg.text.length))
            } else seg.text
            if (text.isBlank()) return@forEachIndexed
            val mode = if (i == segmentIndex) TextToSpeech.QUEUE_FLUSH
            else TextToSpeech.QUEUE_ADD
            val params = Bundle()
            val r = t.speak(text, mode, params, utteranceId(i))
            queued++
            if (i <= segmentIndex + 1) Log.i(TAG, "speak[$i] result=$r text=${text.take(40)}")
        }
        Log.i(TAG, "enqueueFrom idx=$segmentIndex char=$charInSegment queued=$queued")
    }

    private fun utteranceId(index: Int) = "utt_${generation}_$index"

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {}

        override fun onDone(utteranceId: String?) {
            val index = parseUtterance(utteranceId) ?: return
            // 双保险：非播放态（暂停/停止/结束）到达的回调一律忽略。
            if (state != State.PLAYING) return
            Log.i(TAG, "onDone idx=$index lastIndex=${segments.lastIndex}")
            // 该引擎不回调 onRangeStart，用段落边界驱动页面跟随与暂停定位
            segments.getOrNull(index)?.let { seg ->
                callback?.onPosition(seg.originalEnd)
                resumeSegment = index + 1
                lastRangeOffset = 0
            }
            if (index >= segments.lastIndex) {
                updateState(State.FINISHED)
                Log.i(TAG, "all segments done -> onAllDone")
                callback?.onAllDone()
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            // 中断造成的错误忽略，真实错误由初始化流程提示
        }

        override fun onRangeStart(
            utteranceId: String?,
            start: Int,
            end: Int,
            frame: Int
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val index = parseUtterance(utteranceId) ?: return
            if (state != State.PLAYING) return
            val seg = segments.getOrNull(index) ?: return
            // 首段可能被 substring 截断，start 是相对截断后文本的位置，需加回截断偏移
            val prefix = if (index == resumeSegment) resumeChar else 0
            val originalOffset = seg.originalStart + prefix + start
            lastRangeOffset = prefix + start
            Log.i(TAG, "onRangeStart idx=$index start=$start origOffset=$originalOffset")
            callback?.onPosition(originalOffset)
        }
    }

    private fun parseUtterance(id: String?): Int? {
        if (id == null || !id.startsWith("utt_")) return null
        val parts = id.split("_")
        if (parts.size != 3) return null
        if (parts[1] != generation.toString()) return null // 过期队列
        return parts[2].toIntOrNull()
    }

    private fun updateState(newState: State) {
        state = newState
        callback?.onStateChanged(newState)
    }
}
