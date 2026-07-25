package com.scrollmeter.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.scrollmeter.service.ScrollForegroundService

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action in listOf(
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED
            )
        ) {
            val serviceIntent = Intent(context, ScrollForegroundService::class.java).apply {
                action = ScrollForegroundService.ACTION_START
            }
            context.startForegroundService(serviceIntent)
        }
    }
}
