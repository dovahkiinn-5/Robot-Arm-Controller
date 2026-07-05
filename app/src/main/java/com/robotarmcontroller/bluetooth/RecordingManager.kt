package com.robotarmcontroller.app.bluetooth

import android.os.Handler
import android.os.Looper

/**
 * Singleton perekam & pemutar gerakan servo.
 *
 * - Saat status RECORDING, setiap perubahan sudut dari KontrolFragment (lewat [recordFrame])
 *   disimpan sebagai [ServoFrame] beserta waktu relatif sejak rekaman dimulai.
 * - Saat [play] dipanggil, semua frame dikirim ulang ke [BluetoothLink] dengan jeda waktu
 *   yang sama seperti saat direkam.
 * - Penyimpanan ke Firebase (Firestore) ditangani terpisah oleh RecordingRepository,
 *   supaya kelas ini murni logika perekaman/pemutaran, tidak tahu-menahu soal cloud.
 */
object RecordingManager {

    enum class State { IDLE, RECORDING, PLAYING }

    data class ServoFrame(
        val tMs: Long,
        val base: Int,
        val shoulder: Int,
        val elbow: Int,
        val gripper: Int
    )

    interface Listener {
        fun onStateChanged(state: State) {}
        fun onFrameCountChanged(count: Int) {}
        fun onPlaybackProgress(index: Int, total: Int) {}
        fun onPlaybackFinished() {}
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = mutableSetOf<Listener>()

    private val frames = mutableListOf<ServoFrame>()
    private var recordStartTime = 0L
    private var playIndex = 0

    var state: State = State.IDLE
        private set

    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    val frameCount: Int
        get() = frames.size

    fun getFrames(): List<ServoFrame> = frames.toList()

    /** Muat rekaman yang diambil dari Firestore (misal untuk diputar ulang tanpa merekam baru). */
    fun loadFrames(loaded: List<ServoFrame>) {
        stopPlayback()
        frames.clear()
        frames.addAll(loaded)
        notifyFrameCountChanged()
    }

    fun startRecording() {
        if (state == State.PLAYING) return
        frames.clear()
        recordStartTime = System.currentTimeMillis()
        state = State.RECORDING
        notifyStateChanged()
        notifyFrameCountChanged()
    }

    fun stopRecording() {
        if (state != State.RECORDING) return
        state = State.IDLE
        notifyStateChanged()
    }

    /** Dipanggil oleh KontrolFragment tiap kali sudut servo berubah. No-op kalau tidak sedang merekam. */
    fun recordFrame(base: Int, shoulder: Int, elbow: Int, gripper: Int) {
        if (state != State.RECORDING) return
        val elapsed = System.currentTimeMillis() - recordStartTime
        frames.add(ServoFrame(elapsed, base, shoulder, elbow, gripper))
        notifyFrameCountChanged()
    }

    fun play() {
        if (frames.isEmpty() || state == State.PLAYING) return
        state = State.PLAYING
        playIndex = 0
        notifyStateChanged()
        scheduleNextFrame()
    }

    fun stopPlayback() {
        if (state != State.PLAYING) return
        state = State.IDLE
        mainHandler.removeCallbacksAndMessages(null)
        notifyStateChanged()
    }

    private fun scheduleNextFrame() {
        if (state != State.PLAYING) return
        if (playIndex >= frames.size) {
            state = State.IDLE
            notifyStateChanged()
            listeners.forEach { it.onPlaybackFinished() }
            return
        }

        val frame = frames[playIndex]
        val delay = if (playIndex == 0) 0L else frame.tMs - frames[playIndex - 1].tMs

        mainHandler.postDelayed({
            if (state != State.PLAYING) return@postDelayed
            BluetoothLink.send("${frame.base},${frame.shoulder},${frame.elbow},${frame.gripper}\n")
            listeners.forEach { it.onPlaybackProgress(playIndex, frames.size) }
            playIndex++
            scheduleNextFrame()
        }, delay.coerceAtLeast(0))
    }

    private fun notifyStateChanged() {
        listeners.forEach { it.onStateChanged(state) }
    }

    private fun notifyFrameCountChanged() {
        listeners.forEach { it.onFrameCountChanged(frames.size) }
    }
}
