package com.example.budgetapp.capture

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import java.util.concurrent.TimeUnit

/**
 * Root 截图与命令入口。仅在用户明确选择「Root 免授权」或切换相关开关时调用 su，
 * 避免在普通启动路径反复触发授权提示。
 */
object RootHelper {
    private const val TAG = "TallyRootHelper"

    @Volatile private var cachedAccess: Boolean? = null
    @Volatile private var lastCheckAt = 0L

    /** 只检查 su 可执行文件是否存在，不主动拉起授权弹窗。 */
    @JvmStatic
    fun isSuAvailable(): Boolean {
        return try {
            val process = ProcessBuilder("sh", "-c", "command -v su >/dev/null 2>&1").start()
            process.waitFor(2, TimeUnit.SECONDS) && process.exitValue() == 0
        } catch (_: Throwable) {
            false
        }
    }

    @JvmStatic
    fun hasRootAccess(forceRefresh: Boolean = false): Boolean {
        val now = System.currentTimeMillis()
        cachedAccess?.let { cached ->
            val ttl = if (cached) Long.MAX_VALUE else 5 * 60 * 1000L
            if (!forceRefresh && now - lastCheckAt < ttl) return cached
        }
        synchronized(this) {
            cachedAccess?.let { cached ->
                val ttl = if (cached) Long.MAX_VALUE else 5 * 60 * 1000L
                if (!forceRefresh && now - lastCheckAt < ttl) return cached
            }
            val ok = try {
                val process = ProcessBuilder("su", "-c", "id").start()
                if (!process.waitFor(30, TimeUnit.SECONDS)) {
                    process.destroy()
                    false
                } else {
                    process.exitValue() == 0
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Root not available: ${t.message}")
                false
            }
            cachedAccess = ok
            lastCheckAt = System.currentTimeMillis()
            return ok
        }
    }

    @JvmStatic
    fun invalidateCache() {
        cachedAccess = null
        lastCheckAt = 0L
    }

    /** 必须在后台线程调用。 */
    @JvmStatic
    fun captureScreenshot(): Bitmap? {
        // 直接执行截图命令：首次使用时 Magisk/KernelSU 会弹出授权框，
        // 不提前做一次短超时的 `su -c id` 探测，以免用户在授权框上操作时被误判失败。
        return try {
            val process = ProcessBuilder("su", "-c", "screencap -p").start()
            val bitmap = process.inputStream.use { BitmapFactory.decodeStream(it) }
            val code = process.waitFor()
            if (code == 0) {
                cachedAccess = true
                lastCheckAt = System.currentTimeMillis()
                bitmap
            } else {
                invalidateCache()
                null
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Root screencap failed", t)
            invalidateCache()
            null
        }
    }

    @JvmStatic
    fun exec(command: String, timeoutSeconds: Long = 5L): String? {
        if (!hasRootAccess()) return null
        return try {
            val process = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroy()
                null
            } else if (process.exitValue() == 0) {
                output
            } else {
                null
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Root exec failed: $command", t)
            invalidateCache()
            null
        }
    }
}
