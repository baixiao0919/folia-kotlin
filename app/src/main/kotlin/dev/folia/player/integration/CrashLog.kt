package dev.folia.player.integration

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 崩溃落盘：把最后一次未捕获异常的堆栈写到 `files/last_crash.txt`。
 *
 * 为什么需要它：这个 App 的功能大多在触屏上"一进就崩"，而用户没法连 adb 抓 logcat。
 * 有了这份文件，设置 › 高级 › 开发者 里能直接看到堆栈，截图即可定位，不必再猜。
 *
 * 只做记录，不吞异常——原来没有 handler 时交回系统，行为不变；有 handler 时先写文件
 * 再转交，保证系统的崩溃流程（杀进程、上报）照常。
 */
object CrashLog {

    private const val FILE_NAME = "last_crash.txt"

    /** 只保留最近一次崩溃的前 [MAX_CHARS] 个字符：够看堆栈顶几帧，也不会把文件写爆。 */
    private const val MAX_CHARS = 8000

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(appContext, thread, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String? = runCatching {
        val file = File(context.filesDir, FILE_NAME)
        if (file.isFile) file.readText().ifBlank { null } else null
    }.getOrNull()

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE_NAME).delete() }
    }

    private fun write(context: Context, thread: Thread, error: Throwable) {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val body = buildString {
            appendLine("时间：$stamp")
            appendLine("线程：${thread.name}")
            appendLine(error.stackTraceToString())
        }.take(MAX_CHARS)
        File(context.filesDir, FILE_NAME).writeText(body)
    }
}
