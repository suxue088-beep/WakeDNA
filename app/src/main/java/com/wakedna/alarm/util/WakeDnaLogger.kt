package com.wakedna.alarm.util

import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 统一的状态诊断日志工具：
 * 1. 输出到 Android Logcat（Tag 统一为 WakeDNA，方便通过 `adb logcat -s WakeDNA` 过滤）
 * 2. 同时保留最近 200 条内存环形日志，便于后续排查与单元测试验证
 */
object WakeDnaLogger {

    const val TAG = "WakeDNA"
    private const val MAX_ENTRIES = 200

    private val lock = Any()
    private val ringBuffer = ArrayDeque<String>(MAX_ENTRIES)

    fun i(component: String, message: String) {
        record("I", component, message)
        runCatching { Log.i(TAG, "[$component] $message") }
    }

    fun w(component: String, message: String, throwable: Throwable? = null) {
        val fullMsg = if (throwable != null) "$message | err=${throwable.javaClass.simpleName}: ${throwable.message}" else message
        record("W", component, fullMsg)
        runCatching {
            if (throwable != null) Log.w(TAG, "[$component] $message", throwable)
            else Log.w(TAG, "[$component] $message")
        }
    }

    fun e(component: String, message: String, throwable: Throwable? = null) {
        val fullMsg = if (throwable != null) "$message | err=${throwable.javaClass.simpleName}: ${throwable.message}" else message
        record("E", component, fullMsg)
        runCatching {
            if (throwable != null) Log.e(TAG, "[$component] $message", throwable)
            else Log.e(TAG, "[$component] $message")
        }
    }

    fun recentLogs(): List<String> = synchronized(lock) { ringBuffer.toList() }

    fun clearForTest() = synchronized(lock) { ringBuffer.clear() }

    private fun record(level: String, component: String, message: String) {
        val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        val line = "$ts $level/$component: $message"
        synchronized(lock) {
            if (ringBuffer.size >= MAX_ENTRIES) {
                ringBuffer.removeFirst()
            }
            ringBuffer.addLast(line)
        }
    }
}
