package dev.folia.engine

import android.os.ParcelFileDescriptor
import dev.folia.domain.model.Prescription

/**
 * JNI 直通层：只做类型搬运，不含任何业务逻辑。
 * 方法名与 C++ bridge/jni_entry.cc 一一对应；将来由 Djinni 按 idl/player.djinni 生成同名绑定替换本文件。
 */
internal class NativePlayer {

    @Volatile
    private var handle: Long = nativeCreate()

    fun start(sampleRate: Int, channels: Int, framesPerBurst: Int): Boolean =
        handle != 0L && nativeStart(handle, sampleRate, channels, framesPerBurst)

    fun stop() {
        if (handle != 0L) nativeStop(handle)
    }

    /**
     * 装载音源。[fd] 所有权归本方法：C++ 侧会 dup 一份自用，
     * 无论成功与否，这里都负责关闭调用方交进来的那个 fd。
     * 调用方把 detachFd() 的结果直接传进来即可，不要再自己关。
     */
    fun loadFd(fd: Int, debugName: String): Boolean {
        if (handle == 0L) {
            closeQuietly(fd)
            return false
        }
        return try {
            nativeLoadFd(handle, fd, debugName)
        } finally {
            closeQuietly(fd)
        }
    }

    private fun closeQuietly(fd: Int) {
        if (fd < 0) return
        runCatching { ParcelFileDescriptor.adoptFd(fd).close() }
    }

    fun unload() {
        if (handle != 0L) nativeUnload(handle)
    }

    val sourceSampleRate: Int get() = if (handle == 0L) 0 else nativeSourceSampleRate(handle)
    val sourceDurationMicros: Long get() = if (handle == 0L) 0L else nativeSourceDurationMicros(handle)

    fun play() {
        if (handle != 0L) nativePlay(handle)
    }

    fun pause() {
        if (handle != 0L) nativePause(handle)
    }

    fun seek(micros: Long) {
        if (handle != 0L) nativeSeek(handle, micros)
    }

    fun setVolume(gain: Float) {
        if (handle != 0L) nativeSetVolume(handle, gain)
    }

    fun apply(prescription: Prescription) {
        if (handle == 0L) return
        nativeApplyPrescription(
            handle,
            prescription.passthrough,
            prescription.replayGainDb,
            prescription.preampDb,
            prescription.width,
            flattenBands(prescription),
        )
    }

    /** 返回打包后的 (type, arg)；无事件为 -1。 */
    fun pollEvent(): Int = if (handle == 0L) -1 else nativePollEvent(handle)

    val state: Int get() = if (handle == 0L) 0 else nativeState(handle)
    val latencySamples: Int get() = if (handle == 0L) 0 else nativeLatencySamples(handle)
    val positionMicros: Long get() = if (handle == 0L) 0L else nativePositionMicros(handle)
    val xruns: Long get() = if (handle == 0L) 0L else nativeXruns(handle)

    /** 最近一次失败原因（空串=正常）。只在出错时读，避免每帧跨 JNI 造字符串。 */
    val lastError: String get() = if (handle == 0L) "" else nativeLastError(handle)

    /**
     * 导出引擎最近日志。C++ 侧维护一份内存环形缓冲，因此不依赖 adb 也能取证。
     * 调用失败（so 未加载等）返回空串，绝不抛给调用方。
     */
    fun dumpLog(): String = runCatching { nativeDumpLog() }.getOrDefault("")

    fun release() {
        val current = handle
        handle = 0L
        if (current != 0L) nativeDestroy(current)
    }

    private fun flattenBands(prescription: Prescription): FloatArray {
        val bands = prescription.peq
        val flat = FloatArray(bands.size * BAND_STRIDE)
        bands.forEachIndexed { index, band ->
            val base = index * BAND_STRIDE
            flat[base] = band.type.ordinal.toFloat()
            flat[base + 1] = if (band.enabled) 1f else 0f
            flat[base + 2] = band.freqHz
            flat[base + 3] = band.gainDb
        }
        return flat
    }

    private external fun nativeCreate(): Long
    private external fun nativeDestroy(handle: Long)
    private external fun nativeStart(handle: Long, sampleRate: Int, channels: Int, burst: Int): Boolean
    private external fun nativeStop(handle: Long)
    private external fun nativeLoadFd(handle: Long, fd: Int, debugName: String): Boolean
    private external fun nativeUnload(handle: Long)
    private external fun nativeSourceSampleRate(handle: Long): Int
    private external fun nativeSourceDurationMicros(handle: Long): Long
    private external fun nativePlay(handle: Long)
    private external fun nativePause(handle: Long)
    private external fun nativeSeek(handle: Long, micros: Long)
    private external fun nativeSetVolume(handle: Long, gain: Float)
    private external fun nativeApplyPrescription(
        handle: Long,
        passthrough: Boolean,
        replayGainDb: Float,
        preampDb: Float,
        width: Float,
        bands: FloatArray,
    )
    private external fun nativePollEvent(handle: Long): Int
    private external fun nativeState(handle: Long): Int
    private external fun nativePositionMicros(handle: Long): Long
    private external fun nativeLatencySamples(handle: Long): Int
    private external fun nativeXruns(handle: Long): Long
    private external fun nativeLastError(handle: Long): String
    private external fun nativeDumpLog(): String

    private companion object {
        /** 每段 4 个标量（type/enabled/freq/gain），与 jni_entry.cc 的 per_band 对齐。 */
        const val BAND_STRIDE = 4

        init {
            System.loadLibrary("folia")
        }
    }
}
