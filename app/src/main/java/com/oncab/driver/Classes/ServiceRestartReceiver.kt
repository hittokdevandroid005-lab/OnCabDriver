package com.oncab.driver.Classes

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class ServiceRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val sharedPreferences = context.getSharedPreferences("loginPref", Context.MODE_PRIVATE)
        val isOnline = sharedPreferences.getString("online_status", "") == "You are Online"
        
        // Only restart if the driver was Online
        if (isOnline) {
            val serviceIntent = Intent(context, LocationService::class.java).apply {
                action = AppData.ACTION_START_LOCATION_SERVICE
            }
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        }
    }
}
