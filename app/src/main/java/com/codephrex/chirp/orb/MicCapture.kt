package com.codephrex.chirp.orb

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.util.concurrent.atomic.AtomicBoolean

/** Local-only audio preview. Call start/stop on the UI thread; callbacks run on worker. */
internal class MicCapture(private val context: Context) {
    private var worker: Thread? = null
    private val active = AtomicBoolean(false)

    @Synchronized
    fun start(onFrame: (PcmAnalyzer.Frame) -> Unit, onError: (String) -> Unit): Boolean {
        if (worker?.isAlive == true) return false
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            onError("Microphone permission required")
            return false
        }
        active.set(true)
        worker = Thread({ capture(onFrame, onError) }, "chirp-mic-preview").also { it.start() }
        return true
    }

    fun stop() { active.set(false) }

    @SuppressLint("MissingPermission")
    private fun capture(onFrame: (PcmAnalyzer.Frame) -> Unit, onError: (String) -> Unit) {
        var recorder: AudioRecord? = null
        val samples = ShortArray(512)
        try {
            val rate = 16000
            val channel = AudioFormat.CHANNEL_IN_MONO
            val format = AudioFormat.ENCODING_PCM_16BIT
            val minimum = AudioRecord.getMinBufferSize(rate, channel, format)
            check(minimum > 0) { "Microphone format unavailable" }
            if (!active.get()) return
            val input = AudioRecord(MediaRecorder.AudioSource.MIC, rate, channel, format, maxOf(minimum, 2048))
            recorder = input
            check(input.state == AudioRecord.STATE_INITIALIZED) { "Microphone unavailable" }
            if (!active.get()) return
            input.startRecording()
            check(input.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Microphone start failed" }
            while (active.get()) {
                val count = input.read(samples, 0, samples.size, AudioRecord.READ_NON_BLOCKING)
                if (count < 0) error("Microphone read failed")
                if (count == 0) { Thread.sleep(8); continue }
                val frame = PcmAnalyzer.analyze(samples, count, rate)
                if (active.get()) onFrame(frame)
            }
        } catch (e: Exception) {
            if (active.get()) onError("Microphone capture unavailable")
        } finally {
            active.set(false)
            samples.fill(0)
            recorder?.let {
                try { if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop() }
                finally { it.release() }
            }
            onFrame(PcmAnalyzer.Frame(0f, 0f, 0f, 0f))
        }
    }
}
