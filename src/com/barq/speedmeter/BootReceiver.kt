package com.barq.speedmeter

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val isBoot = action == Intent.ACTION_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON"
        val isPackageReplaced = action == Intent.ACTION_MY_PACKAGE_REPLACED

        if ((isBoot && BarqPrefs.isStartOnBoot(context) && BarqPrefs.isServiceEnabled(context)) ||
            (isPackageReplaced && BarqPrefs.isServiceEnabled(context))
        ) {
            SpeedMonitorService.start(context)
        }
    }
}
