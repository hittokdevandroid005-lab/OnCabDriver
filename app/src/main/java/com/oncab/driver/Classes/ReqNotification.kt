package com.oncab.driver.Classes

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.oncab.driver.Network.Urls
import com.oncab.driver.ui.booking.NewReqNotification
import com.oncab.driver.ui.main.Dashboard
import com.oncab.driver.R

class ReqNotification : FirebaseMessagingService() {

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        
        // HEARTBEAT: Ensure tracking system is alive on every incoming FCM
        val prefs = getSharedPreferences("loginPref", MODE_PRIVATE)
        val isOnline = prefs.getString("online_status", "") == "You are Online"
        if (isOnline) {
            val serviceIntent = Intent(applicationContext, LocationService::class.java).apply {
                action = AppData.ACTION_START_LOCATION_SERVICE
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
        }

        // EXTREMELY VERBOSE LOGGING FOR DEBUGGING
        android.util.Log.e("FCM_DEBUG_ALL", "========== NEW MESSAGE RECEIVED ==========")
        android.util.Log.e("FCM_DEBUG_ALL", "From: ${remoteMessage.from}")
        
        val data = remoteMessage.data
        if (data.isNotEmpty()) {
            android.util.Log.e("FCM_DEBUG_ALL", "--- DATA PAYLOAD START ---")
            for ((key, value) in data) {
                android.util.Log.e("FCM_DEBUG_ALL", "Key: [$key] -> Value: [$value]")
            }
            android.util.Log.e("FCM_DEBUG_ALL", "--- DATA PAYLOAD END ---")
        } else {
            android.util.Log.e("FCM_DEBUG_ALL", "Data payload is empty!")
        }

        val notifTitle = remoteMessage.notification?.title ?: data["title"] ?: "New Request"
        val notifBody = remoteMessage.notification?.body ?: data["body"] ?: "You have a new booking"
        val rideStatus = data["status"] ?: data["ride_status"] ?: data["order_status"] ?: ""
        
        android.util.Log.e("FCM_STABILIZATION", "Processing: title='$notifTitle', status='$rideStatus'")

        // ===== CANCELLATION CHECK =====
        val isCancelled = rideStatus.contains("cancel", ignoreCase = true) || 
                          notifTitle.contains("cancel", ignoreCase = true) || 
                          notifBody.contains("cancel", ignoreCase = true) ||
                          rideStatus.contains("decline", ignoreCase = true) ||
                          notifTitle.contains("decline", ignoreCase = true) ||
                          notifBody.contains("decline", ignoreCase = true)

        if (isCancelled) {
            val cancelledOrderId = (data["order_id"] ?: data["booking_id"] ?: "").replace("#", "").replace("/", "").trim()
            val reason = data["reason"] ?: data["cancel_reason"] ?: "The customer has cancelled this booking."
            
            val prefs = getSharedPreferences("loginPref", MODE_PRIVATE)
            val currentOrderId = (prefs.getString("current_order_id", "") ?: "").replace("#", "").replace("/", "").trim()

            Log.e(TAG, "onMessageReceived: Ride Cancelled. CancelledID='$cancelledOrderId', ActiveID='$currentOrderId'")

            // ONLY clear preferences and broadcast if the cancelled order is the one we are currently doing
            if (cancelledOrderId.isNotEmpty() && currentOrderId.isNotEmpty() && cancelledOrderId == currentOrderId) {
                Log.e(TAG, "Confirmed cancellation for ACTIVE ride. Cleaning data.")
                prefs.edit().apply {
                    remove("current_trip_status")
                    remove("current_order_id")
                    remove("driver_stack_id")
                    remove("s_lat")
                    remove("s_long")
                    remove("d_lat")
                    remove("d_long")
                    remove("amount")
                    remove("name")
                    remove("source")
                    remove("destination")
                    remove("user_mobile")
                    remove("customer_user_id")
                    apply()
                }

                val cancelIntent = Intent("com.oncab.driver.RIDE_CANCELLED")
                cancelIntent.putExtra("order_id", cancelledOrderId)
                cancelIntent.putExtra("cancel_reason", reason)
                androidx.localbroadcastmanager.content.LocalBroadcastManager.getInstance(applicationContext).sendBroadcast(cancelIntent)

                try {
                    val dashIntent = Intent(applicationContext, Dashboard::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        putExtra("from_cancel", true)
                        putExtra("cancel_reason", reason)
                    }
                    startActivity(dashIntent)
                } catch (e: Exception) {}
            } else {
                Log.w(TAG, "Received cancellation for a non-active order ($cancelledOrderId). Ignoring cleanup.")
            }

            showSimpleNotification("Ride Cancelled", reason)
            return
        }
        
        // ===== ACCEPTANCE CHECK (User accepted driver's bid) =====
        if (rideStatus.equals("Accept", ignoreCase = true) || notifTitle.contains("Order Accept", ignoreCase = true)) {
            Log.e(TAG, ">>> DEBUG: USER ACCEPTED CUSTOM BID <<<")
            Log.e(TAG, "FCM Acceptance Payload: $data")

            val rawOrderId = data["order_id"] ?: data["booking_id"] ?: data["id"] ?: ""
            var orderIdInMsg = rawOrderId.replace("#", "").replace("/", "").trim()
            
            // CRITICAL: If server didn't send order_id in FCM, try to get it from SharedPreferences
            // (It was saved there when driver sent the custom bid)
            if (orderIdInMsg.isEmpty()) {
                val prefs = getSharedPreferences("loginPref", MODE_PRIVATE)
                val savedOrderId = prefs.getString("current_order_id", "") ?: ""
                if (savedOrderId.isNotEmpty()) {
                    orderIdInMsg = savedOrderId
                    Log.d(TAG, "Order ID recovered from SharedPreferences: $orderIdInMsg")
                } else {
                    Log.e(TAG, "CRITICAL: Order ID not in FCM data and not in SharedPreferences!")
                    return
                }
            }
            
            Log.d(TAG, "Acceptance Order ID: '$orderIdInMsg' (Raw: '$rawOrderId')")

            // CRITICAL FIX: Save order_id AND booking type to SharedPreferences BEFORE launching AcceptActivity
            // This ensures that even if the activity is killed/recreated, the order_id and type are preserved
            // The server needs to know it's a "Custom" booking to send proper cancellation notifications to the passenger
            try {
                val prefs = getSharedPreferences("loginPref", MODE_PRIVATE)
                val rideType = data["type"] ?: data["ride_type"] ?: "Custom" // Default to Custom for custom bids
                prefs.edit().apply {
                    putString("current_order_id", orderIdInMsg)
                    putString("ride_type", rideType)
                    putString("type", rideType)
                    apply()
                }
                Log.d(TAG, "Order ID saved to SharedPreferences: $orderIdInMsg, Type: $rideType")
            } catch (e: Exception) {
                Log.e(TAG, "Error saving order_id/type to prefs: ${e.message}")
            }
            
            // 1. Broadcast to NewReqNotification if it's currently open
            val acceptIntent = Intent("com.oncab.driver.CUSTOM_ORDER_ACCEPTED")
            acceptIntent.putExtra("order_id", orderIdInMsg)
            androidx.localbroadcastmanager.content.LocalBroadcastManager.getInstance(applicationContext).sendBroadcast(acceptIntent)
            
            // 2. Also directly launch AcceptActivity as the primary action
            try {
                val rideType = data["type"] ?: data["ride_type"] ?: "Custom"
                val nextIntent = Intent(applicationContext, com.oncab.driver.ui.booking.AcceptActivity::class.java).apply {
                    putExtra("order_id", orderIdInMsg)
                    putExtra("type", rideType)
                    putExtra("ride_type", rideType)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                startActivity(nextIntent)
            } catch (e: Exception) {
                Log.e(TAG, "Error launching AcceptActivity: ${e.message}")
            }
            
            showSimpleNotification("Ride Confirmed", "The customer has accepted your offer for Order #$orderIdInMsg!")
            return
        }

        // ===== BOOKING REQUEST =====
        if (data.isNotEmpty()) {
            if (data.containsKey("order_id") || data.containsKey("amount") || data.containsKey("driver_stack_id")) {
                showBookingNotification(data)
            } else {
                showSimpleNotification(notifTitle, notifBody)
            }
        }

        remoteMessage.notification?.let { notification ->
            if (data.isEmpty()) {
                showSimpleNotification(notification.title, notification.body)
            }
        }
    }

    private fun showBookingNotification(data: Map<String, String>) {
        // PROFESSIONAL INTEGRITY CHECK: Reject order if GPS is disabled
        val locationManager = getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
        val isGpsEnabled = locationManager.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)

        val orderIdRaw = data["order_id"] ?: data["booking_id"] ?: data["id"] ?: ""
        val orderId = orderIdRaw.replace("#", "").replace("/", "").trim()

        if (!isGpsEnabled) {
            android.util.Log.e("INTEGRITY", "Order received but GPS is OFF. Auto-declining order $orderId.")
            return
        }
        
        // Comprehensive User ID detection
        val userName = data["user_name"] ?: data["name"] ?: data["customer_name"] ?: "Customer"
        val userMobile = data["user_mobile"] ?: data["mobile"] ?: data["phone"] ?: ""
        val userId = data["user_id"] ?: data["customer_id"] ?: data["customer_user_id"] ?: data["id"] ?: ""
        
        // Comprehensive Amount/Fare detection
        // User App Dev Update: Param 23 (amount) and Param 30 (total_fare) now carry ORIGINAL FARE.
        // Param 42 (final_amount) now carries DISCOUNTED FARE.
        
        val fcmAmount = data["amount"] ?: data["Amount"] ?: "0"
        val fcmTotalFare = data["total_fare"] ?: data["TotalFare"] ?: "0"
        val fcmOriginal = data["original_amount"] ?: data["OriginalAmount"] ?: "0"
        val fcmFinal = data["final_amount"] ?: data["FinalAmount"] ?: "0"
        
        // Priority for Driver Sight: original_amount > total_fare > amount
        // Logic: Server sends original_amount via Cron Job. 
        // We must ensure we don't accept "0" or "null" strings.
        val originalAmountValue = when {
            fcmOriginal.isNotEmpty() && fcmOriginal != "0" && fcmOriginal != "0.0" && fcmOriginal != "null" -> fcmOriginal
            fcmTotalFare.isNotEmpty() && fcmTotalFare != "0" && fcmTotalFare != "0.0" && fcmTotalFare != "null" -> fcmTotalFare
            else -> fcmAmount
        }
        
        // 2. Identify Final (Discounted) Fare for User's actual payment
        val finalAmountValue = when {
            fcmFinal.isNotEmpty() && fcmFinal != "0" && fcmFinal != "0.0" && fcmFinal != "null" -> fcmFinal
            else -> fcmAmount
        }
        
        val discountAmountValue = data["offer_discount_amount"] ?: data["discount"] ?: "0"

        android.util.Log.e("FCM_PRICE_SYNC", "Detected Payload: Amount=$fcmAmount, TotalFare=$fcmTotalFare, Original=$fcmOriginal, Final=$fcmFinal")
        android.util.Log.e("FCM_PRICE_SYNC", "Driver will see: $originalAmountValue | User pays: $finalAmountValue")
        
        val sourceRaw = data["source_address"] ?: data["source"] ?: data["pickup_address"] ?: data["pickup"] ?: data["pickup_location"] ?: ""
        val destinationRaw = data["destination_address"] ?: data["destination"] ?: data["drop_address"] ?: data["drop"] ?: data["drop_location"] ?: ""

        var source = stripGenericNames(sourceRaw)
        var destination = stripGenericNames(destinationRaw)

        // If addresses are missing, try a quick Geocode fallback
        if (source.isEmpty() || destination.isEmpty()) {
            try {
                val geocoder = android.location.Geocoder(this, java.util.Locale.getDefault())
                val sLat = data["source_lat"] ?: data["pickup_lat"]
                val sLng = data["source_long"] ?: data["pickup_long"]
                
                @Suppress("DEPRECATION")
                if (sLat != null && sLng != null && source.isEmpty()) {
                    val addrs = geocoder.getFromLocation(sLat.toDouble(), sLng.toDouble(), 1)
                    if (!addrs.isNullOrEmpty()) source = stripGenericNames(addrs[0].getAddressLine(0))
                }
                
                val dLat = data["destination_lat"]
                val dLng = data["destination_long"]
                @Suppress("DEPRECATION")
                if (dLat != null && dLng != null && destination.isEmpty()) {
                    val addrs = geocoder.getFromLocation(dLat.toDouble(), dLng.toDouble(), 1)
                    if (!addrs.isNullOrEmpty()) destination = stripGenericNames(addrs[0].getAddressLine(0))
                }
            } catch (e: Exception) {
                Log.e("FCM_GEO", "Geocode failed: ${e.message}")
            }
        }
        
        // Final fallback if still empty
        if (source.isEmpty()) source = "Location set on map"
        if (destination.isEmpty()) destination = "Location set on map"

        // Extract Offer Details
        val offerId = data["offer_id"] ?: data["coupon_id"] ?: ""
        val offerType = data["offer_type"] ?: "" // FLAT or PERCENTAGE
        val offerValue = data["offer_value"] ?: "0"
        val maxDiscount = data["max_discount"] ?: "0"

        val intent = Intent(this, NewReqNotification::class.java).apply {
            putExtra("source_lat", data["source_lat"] ?: data["pickup_lat"] ?: "0.0")
            putExtra("source_long", data["source_long"] ?: data["pickup_long"] ?: "0.0")
            putExtra("destination_lat", data["destination_lat"] ?: "0.0")
            putExtra("destination_long", data["destination_long"] ?: "0.0")
            
            // Driver-specific IDs
            putExtra("driver_stack_id", data["driver_stack_id"] ?: data["stack_id"])
            
            // User/Customer Details
            putExtra("user_name", userName)
            putExtra("user_mobile", userMobile)
            putExtra("user_id", userId) 
            
            // Trip Details
            putExtra("amount", finalAmountValue)
            putExtra("original_amount", originalAmountValue)
            putExtra("discount_amount", discountAmountValue)
            putExtra("offer_id", offerId)
            putExtra("offer_type", offerType)
            putExtra("offer_value", offerValue)
            putExtra("max_discount", maxDiscount)

            putExtra("stoppage", data["stoppage"])
            putExtra("source", source)
            putExtra("destination", destination)
            putExtra("order_id", orderId)
            
            // Pass Distance and Time if available
            putExtra("destination_distance", data["destination_distance"] ?: data["distance"] ?: data["trip_distance"] ?: "0")
            putExtra("destination_time", data["destination_time"] ?: data["time"] ?: data["trip_time"] ?: "0 mins")
            putExtra("stoppage_distance", data["stoppage_distance"] ?: data["arrival_distance"] ?: "0")
            putExtra("stoppage_time", data["stoppage_time"] ?: data["arrival_time"] ?: "0 mins")
            
            // Type Detection
            putExtra("type", data["type"]) 
            putExtra("ride_type", data["ride_type"] ?: data["type"])
            putExtra("type_id", data["type_id"])
            
            putExtra("vehicle_type", data["vehicle_type"] ?: data["car_type"] ?: "")
            putExtra("payment_type", data["payment_type"] ?: "Cash")
            putExtra("received_at", System.currentTimeMillis())
            putExtra("timer", data["booking_waiting"] ?: data["timer"] ?: "15")
            
            // Extract Min/Max amounts for Custom Booking
            putExtra("min_amount", data["min_amount"])
            putExtra("max_amount", data["max_amount"])

            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        val pendingIntentFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val fullScreenPendingIntent = PendingIntent.getActivity(this, System.currentTimeMillis().toInt(), intent, pendingIntentFlags)

        val soundUri = Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://$packageName/${R.raw.sound_effect_23}")
        
        val bigText = "Pickup: $source\nDrop-off: $destination"
        
        val builder = NotificationCompat.Builder(this, FCM_CHANNEL_ID).apply {
            setSmallIcon(R.drawable.logo_partnermain)
            setContentTitle("New Ride: $userName • ₹$originalAmountValue")
            setContentText("Pickup: $source")
            setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            setPriority(NotificationCompat.PRIORITY_MAX)
            setCategory(NotificationCompat.CATEGORY_CALL) 
            setFullScreenIntent(fullScreenPendingIntent, true)
            setAutoCancel(true)
            setSound(soundUri)
            setVibrate(longArrayOf(0, 1000, 500, 1000))
            setContentIntent(fullScreenPendingIntent)
            setOngoing(true) 
            setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        }
        
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(FCM_CHANNEL_ID, "Booking Alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                setSound(soundUri, attributes)
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }

        manager.notify(53, builder.build())
        playEmergencyAlert()
        
        try { startActivity(intent) } catch (e: Exception) {}
    }

    private fun showSimpleNotification(title: String?, body: String?) {
        val intent = Intent(this, Dashboard::class.java).apply {
            putExtra("from_cancel", title?.contains("Cancel", ignoreCase = true) == true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val builder = NotificationCompat.Builder(this, FCM_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_logo)
            .setContentTitle(title ?: "OnCab Notification")
            .setContentText(body ?: "")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(1002, builder.build())
    }

    override fun onNewToken(s: String) {
        super.onNewToken(s)
        try {
            getSharedPreferences("loginPref", MODE_PRIVATE).edit().putString("fcm_token", s).apply()
            uploadTokenToServer(s)
        } catch (e: Exception) {}
    }

    private fun uploadTokenToServer(newToken: String) {
        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isEmpty()) return

        val params = HashMap<String, String>()
        params["driver_id"] = driverId
        params["device_id"] = newToken
        params["fcm_token"] = newToken
        
        CoroutineScope(Dispatchers.IO).launch {
            try { com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverupdateprofile, params) } catch (e: Exception) {}
        }
    }

    private fun playEmergencyAlert() {
        try {
            stopEmergencyAlert()
            mediaPlayer = MediaPlayer.create(this, R.raw.sound_effect_23)
            mediaPlayer?.apply { isLooping = true; setVolume(1.0f, 1.0f); start() }
        } catch (e: Exception) {}
    }

    private fun stripGenericNames(address: String): String {
        var result = address.replace(", India", "").replace(", West Bengal", "")

        val parts = result.split(",").map { it.trim() }.toMutableList()
        // Remove Plus Codes
        if (parts.isNotEmpty() && parts[0].contains("+") && parts[0].length <= 11) {
            parts.removeAt(0)
        }

        result = parts.joinToString(", ")

        // Remove PIN Codes (6 digits)
        result = result.replace(Regex("\\b\\d{6}\\b"), "")

        // Final cleanup for commas
        result = result.replace(Regex(",\\s*,"), ",").trim().removeSuffix(",").trim()

        return if (result.isEmpty()) address else result
    }

    companion object {
        const val TAG = "Hittok2"
        const val FCM_CHANNEL_ID = "OnCab_Booking_Alerts_v3"
        var mediaPlayer: MediaPlayer? = null

        fun stopEmergencyAlert() {
            try {
                mediaPlayer?.let { if (it.isPlaying) it.stop(); it.release() }
                mediaPlayer = null
            } catch (e: Exception) {}
        }
    }
}
