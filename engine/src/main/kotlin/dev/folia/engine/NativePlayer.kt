package dev.folia.engine

import android.os.ParcelFileDescriptor
import dev.folia.domain.model.Prescription

/**
 * 从桥上传回的一条引擎事件。字段与 `idl/player.djinni` 的 player_event 一一对应：
 * [type] 事件类别、[arg] 附加码（如状态值）、[value] 结构化载荷（如错误码/微秒）。
 *
 * 用三元组而不是打包 int，是因为 value 是 64 位——打包会截断它，
 * 后续的 seek 完成、错误详情都依赖这个值。
 */
internal data class PlayerEvent(val type: Int, val arg: Int, val value: Long)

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

    /**
     * 应用整份调音配方：序列化为 protobuf 后一次性过桥。
     * 返回 false 表示引擎侧拒绝（字节损坏或引擎未就绪），调用方据此决定是否提示。
     */
    fun apply(prescription: Prescription): Boolean {
        if (handle == 0L) return false
        return nativeApplyPrescription(handle, PrescriptionCodec.encode(prescription))
    }

    /** 取一条事件；队列空返回 null。 */
    fun pollEvent(): PlayerEvent? {
        if (handle == 0L) return null
        val raw = nativePollEvent(handle) ?: return null
        if (raw.size < 3) return null
        return PlayerEvent(raw[0].toInt(), raw[1].toInt(), raw[2])
    }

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

    /** bytes = Prescription 的 protobuf 序列化结果；返回是否被引擎接受。 */
    private external fun nativeApplyPrescription(handle: Long, bytes: ByteArray): Boolean
    private external fun nativePollEvent(handle: Long): LongArray?
    private external fun nativeState(handle: Long): Int
    private external fun nativePositionMicros(handle: Long): Long
    private external fun nativeLatencySamples(handle: Long): Int
    private external fun nativeXruns(handle: Long): Long
    private external fun nativeLastError(handle: Long): String
    private external fun nativeDumpLog(): String

    private companion object {
        init {
            System.loadLibrary("folia")
        }
    }
}
