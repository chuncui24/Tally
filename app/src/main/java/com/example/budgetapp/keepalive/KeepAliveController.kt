package com.example.budgetapp.keepalive

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.budgetapp.service.KeepAliveService

/**
 * 统一协调应用前后台切换时的保活服务与后台隐藏。
 * Activity 计数由 MyApplication 的 ActivityLifecycleCallbacks 维护。
 *
 * 后台隐藏采用「离开应用后结束并移除最近任务」的方式，而不是只改 excludeFromRecents 标志：
 * 后者在部分 Android 版本 / 厂商 Recents 上对当前任务不生效。任务移除后进程由已启动的
 * 前台保活服务承接，所以自动记账、截图识别与周期提醒仍可运行；从桌面图标即可重新进入。
 */
object KeepAliveController {
    private const val TAG = "TallyKeepAliveController"
    private val startedActivities = java.util.Collections.synchronizedSet(
        java.util.Collections.newSetFromMap(java.util.WeakHashMap<Activity, Boolean>())
    )

    @JvmStatic
    fun onActivityStarted(context: Context, activity: Activity) {
        val first = synchronized(this) {
            startedActivities.add(activity)
            startedActivities.size == 1
        }
        Log.d(TAG, "onActivityStarted ${activity.javaClass.simpleName} -> active=${startedActivities.size}")
        if (!first) return
        try {
            if (KeepAliveSettings.isEnabled(context)) {
                if (KeepAliveSettings.isHideNotificationInForegroundEnabled(context)) {
                    KeepAliveService.stop(context)
                } else {
                    KeepAliveService.startIfEnabled(context)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "onActivityStarted failed", t)
        }
    }

    @JvmStatic
    fun onActivityStopped(context: Context, activity: Activity) {
        val empty = synchronized(this) {
            startedActivities.remove(activity)
            startedActivities.isEmpty()
        }
        Log.d(TAG, "onActivityStopped ${activity.javaClass.simpleName} -> active=${startedActivities.size}")
        if (!empty) return
        try {
            // 先把前台服务拉起来，确保移除最近任务卡片后进程仍有合法保活载体。
            if (KeepAliveSettings.isEnabled(context)) {
                KeepAliveService.startIfEnabled(context)
            }
            if (KeepAliveSettings.isBackgroundHideRecentsEnabled(context)) {
                val appContext = context.applicationContext
                // 等 Activity 的 stop 事务提交后再移除任务，避免部分系统忽略 stopped 瞬间的 finish 请求。
                Handler(Looper.getMainLooper()).postDelayed({
                    val stillBackground = synchronized(this) { startedActivities.isEmpty() }
                    if (stillBackground && KeepAliveSettings.isBackgroundHideRecentsEnabled(appContext)) {
                        try {
                            activity.finishAndRemoveTask()
                            Log.d(TAG, "finishAndRemoveTask executed for background hide")
                        } catch (t: Throwable) {
                            Log.w(TAG, "finishAndRemoveTask failed", t)
                        }
                    }
                }, 260L)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "onActivityStopped failed", t)
        }
    }
}
