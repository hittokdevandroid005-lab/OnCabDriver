package com.oncab.driver.Classes

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ScreenStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != null) {
            wasScreenOFF = intent.action == Intent.ACTION_SCREEN_OFF
            if (wasScreenOFF) {
                // Check if you have a pending notification and display a full-screen notification.
                // You can use a transparent activity with a custom layout to achieve a full-screen effect.
                // Launch the transparent activity here.

                //Intent myNewActivity = new Intent(context, AcceptActivity.class);
                //context.startActivity(myNewActivity);
            }
        }
    }

    companion object {
        var wasScreenOFF: Boolean = false
    }
}
