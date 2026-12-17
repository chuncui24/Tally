package com.example.budgetapp.keepalive

import android.app.ActivityManager
import android.content.Context
import android.util.Log

/**
 * 后台隐藏：把本应用的最近任务卡片从 Recents 中排除，前台恢复时再还原。
 * 任务本身不被销毁，配合前台服务保活后仍能从桌面图标立即回到原页面。
 */
object BackgroundHideHelper {
    private const val TAG = "TallyBackgroundHide"

    @JvmStatic
    fun setTasksHidden(context: Context, hidden: Boolean) {
        try {
            val am = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return
            am.appTasks.forEach { task ->
                try {
                    task.setExcludeFromRecents(hidden)
                } catch (t: Throwable) {
                    Log.w(TAG, "setExcludeFromRecents failed", t)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to update recents visibility", t)
        }
    }
}
