package com.example.budgetapp.keepalive

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.budgetapp.service.KeepAliveService

/** 重启设备或应用更新后，在用户已开启保活的前提下恢复后台服务。 */
class KeepAliveBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }
        try {
            KeepAliveService.startIfEnabled(context.applicationContext)
        } catch (t: Throwable) {
            Log.w("TallyKeepAliveBoot", "restart keep-alive service failed", t)
        }
    }
}
