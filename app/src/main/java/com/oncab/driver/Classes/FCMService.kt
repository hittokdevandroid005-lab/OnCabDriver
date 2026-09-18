package com.oncab.driver.Classes

import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.oncab.driver.ui.booking.NewReqNotification
import com.oncab.driver.R

class FCMService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val data = intent?.extras
        // Extract the data from the intent
        val activityToOpen = data?.getString("activity")

        //openActivityIntent = new Intent(this, Class.forName(activityToOpen));
        val openActivityIntent = Intent(this, NewReqNotification::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        startActivity(openActivityIntent)

        // Display a notification to keep the service running in the foreground
        val builder = NotificationCompat.Builder(this, "channel_id")
            .setSmallIcon(R.mipmap.ic_logo)
            .setContentTitle("Notification Service")
            .setContentText("Running in the foreground")
        startForeground(1, builder.build())

        return START_STICKY
    }

    override fun onBind(intent: Intent): IBinder? {
        return null
    }
}

