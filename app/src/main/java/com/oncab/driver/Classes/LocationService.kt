package com.oncab.driver.Classes

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.*
import com.oncab.driver.Network.Urls
import com.oncab.driver.ui.main.Dashboard
import com.oncab.driver.R
import org.json.JSONException
import org.json.JSONObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.HashMap
import kotlin.jvm.java

class LocationService : Service() {

    private var sharedPreferences: SharedPreferences? = null
    private var wakeLock: android.os.PowerManager.WakeLock? = null
    private lateinit var windowManager: WindowManager
    private var floatingView: View? = null
    private val visibilityHandler = Handler(Looper.getMainLooper())
    
    private var lastSentLocation: android.location.Location? = null
    private val MIN_DISTANCE_UPDATE_METERS = 20f
    private val HEARTBEAT_INTERVAL_MS = 180_000L // 3 minutes
    private var lastServerUpdateTime = 0L
    
    private val serviceScope = CoroutineScope(Dispatchers.IO)

    private val gpsStateReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == android.location.LocationManager.PROVIDERS_CHANGED_ACTION) {
                checkGpsAndSyncStatus()
            }
        }
    }

    private fun checkGpsAndSyncStatus() {
        val locationManager = getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
        val isGpsEnabled = locationManager.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)
        val isOnline = sharedPreferences?.getString("online_status", "") == "You are Online"

        if (isOnline && !isGpsEnabled) {
            android.util.Log.e("LOCATION_INTEGRITY", "GPS turned OFF while Online! Forcing server to Offline.")
            forceOfflineOnServer()
        }
    }

    private fun forceOfflineOnServer() {
        val appMode = sharedPreferences?.getString("app_mode", "cab") ?: "cab"
        val busToken = sharedPreferences?.getString("bus_token", "") ?: ""
        val vTypeId = sharedPreferences?.getString("vehicle_type_id", "4") ?: "4"
        val isShuttleDriver = appMode == "shuttle" || busToken.isNotEmpty() || vTypeId == "6"

        serviceScope.launch {
            try {
                if (isShuttleDriver) {
                    com.oncab.driver.Network.BusApiClient.apiService.updateDutyStatus(mapOf("online_status" to "Offline"))
                } else {
                    val driverId = sharedPreferences?.getString("driver_id", "") ?: return@launch
                    val params = mutableMapOf("driver_id" to driverId, "id" to driverId, "type" to "checkout")
                    com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.drivercheckingcheckout, params)
                }
                sharedPreferences?.edit()?.putString("online_status", "You are Offline")?.apply()
                updateStatusUIInDashboard()
            } catch (e: Exception) {
                android.util.Log.e("LOCATION_INTEGRITY", "Failed to force offline: ${e.message}")
            }
        }
    }

    private fun updateStatusUIInDashboard() {
        visibilityHandler.post {
            val intent = Intent("com.oncab.driver.UPDATE_UI")
            intent.putExtra("status", "You are Offline")
            sendBroadcast(intent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        
        val filter = android.content.IntentFilter(android.location.LocationManager.PROVIDERS_CHANGED_ACTION)
        registerReceiver(gpsStateReceiver, filter)
        
        android.util.Log.d("LOCATION_SERVICE", "Service Created - Integrity monitoring active")
    }

    override fun onDestroy() {
        try { unregisterReceiver(gpsStateReceiver) } catch (e: Exception) {}
        super.onDestroy()
    }
    
    private val visibilityChecker = object : Runnable {
        override fun run() {
            checkAppVisibilityAndManageLogo()
            visibilityHandler.postDelayed(this, 2000)
        }
    }

    private fun checkAppVisibilityAndManageLogo() {
        // Ensure we have fresh prefs for online status
        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val isOnline = sharedPreferences?.getString("online_status", "") == "You are Online"

        if (!isOnline) {
            hideFloatingLogo()
            return
        }

        // PROFESSIONAL CHECK: Use ActivityManager to see if our package is the current foreground
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        var isAppInForeground = false
        
        try {
            val appProcesses = activityManager.runningAppProcesses
            if (appProcesses != null) {
                val packageName = packageName
                for (appProcess in appProcesses) {
                    if (appProcess.importance == android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND && appProcess.processName == packageName) {
                        isAppInForeground = true
                        break
                    }
                }
            }
        } catch (e: Exception) {
            // Fallback: If we can't check processes, assume foreground if screen is ON and activity was recently seen
        }

        if (isAppInForeground) {
            hideFloatingLogo()
        } else {
            // Ensure Overlay permission is still granted
            if (android.provider.Settings.canDrawOverlays(this)) {
                showFloatingLogo()
            } else {
                hideFloatingLogo()
            }
        }
    }

    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    private fun showFloatingLogo() {
        if (floatingView != null) return
        
        try {
            windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val contextThemeWrapper = androidx.appcompat.view.ContextThemeWrapper(this, R.style.Theme_CabDriver)
            floatingView = LayoutInflater.from(contextThemeWrapper).inflate(R.layout.layout_floating_logo, null)

            val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )

            params.gravity = Gravity.TOP or Gravity.START
            params.x = 20
            params.y = 200

            val logoContainer = floatingView!!.findViewById<View>(R.id.logo_container)
            logoContainer.setOnTouchListener(object : View.OnTouchListener {
                private var initialX = 0
                private var initialY = 0
                private var initialTouchX = 0f
                private var initialTouchY = 0f
                private var startTime = 0L

                override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                    when (event?.action) {
                        MotionEvent.ACTION_DOWN -> {
                            initialX = params.x
                            initialY = params.y
                            initialTouchX = event.rawX
                            initialTouchY = event.rawY
                            startTime = System.currentTimeMillis()
                            return true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            params.x = initialX + (event.rawX - initialTouchX).toInt()
                            params.y = initialY + (event.rawY - initialTouchY).toInt()
                            try {
                                windowManager.updateViewLayout(floatingView, params)
                            } catch (e: Exception) {}
                            return true
                        }
                        MotionEvent.ACTION_UP -> {
                            val duration = System.currentTimeMillis() - startTime
                            val distance = Math.sqrt(Math.pow((event.rawX - initialTouchX).toDouble(), 2.0) + Math.pow((event.rawY - initialTouchY).toDouble(), 2.0))
                            if (duration < 500 && distance < 20) {
                                val appMode = sharedPreferences?.getString("app_mode", "cab") ?: "cab"
                                val busToken = sharedPreferences?.getString("bus_token", "") ?: ""
                                val vTypeId = sharedPreferences?.getString("vehicle_type_id", "4") ?: "4"
                                val isShuttle = appMode == "shuttle" || busToken.isNotEmpty() || vTypeId == "6"

                                val targetClass = if (isShuttle) com.oncab.driver.ui.main.BusActivity::class.java else Dashboard::class.java
                                val intent = Intent(this@LocationService, targetClass).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                }
                                startActivity(intent)
                            }
                            return true
                        }
                    }
                    return false
                }
            })

            windowManager.addView(floatingView, params)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun hideFloatingLogo() {
        floatingView?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {}
            floatingView = null
        }
    }

    // Rate limiting constants to avoid server 429 responses
    private val TRACKING_MIN_INTERVAL_MS = 10_000L // Increased from 5s to 10s to avoid 429
    private val STATUS_MIN_INTERVAL_MS = 30_000L // send status updates at most once every 30s
    private val PREF_KEY_LAST_TRACKING = "last_tracking_time"
    private val PREF_KEY_LAST_STATUS = "last_status_time"
    private val PREF_KEY_RETRY_UNTIL = "server_retry_until"


    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(locationResult: LocationResult) {
            super.onLocationResult(locationResult)
            locationResult.lastLocation?.let { location ->
                val latitude = location.latitude
                val longitude = location.longitude

                sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
                
                // OPTIMIZATION: Update database if driver moved significatly (>20m) OR if 3 mins passed (Heartbeat)
                val now = System.currentTimeMillis()
                val shouldUpdateServer: Boolean
                if (lastSentLocation == null) {
                    shouldUpdateServer = true
                } else {
                    val distance = location.distanceTo(lastSentLocation!!)
                    val timeSinceLastUpdate = now - lastServerUpdateTime
                    shouldUpdateServer = distance >= MIN_DISTANCE_UPDATE_METERS || timeSinceLastUpdate >= HEARTBEAT_INTERVAL_MS
                }

                sharedPreferences?.edit()?.apply {
                    putString("latitude", latitude.toString())
                    putString("longitude", longitude.toString())
                    putLong("location_timestamp", now)
                    apply()
                }

                if (shouldUpdateServer) {
                    lastSentLocation = location
                    lastServerUpdateTime = now
                    val speedVal = if (location.hasSpeed()) String.format(java.util.Locale.US, "%.1f", location.speed * 3.6) else "0.0"
                    val headingVal = if (location.hasBearing()) String.format(java.util.Locale.US, "%.1f", location.bearing) else "0.0"
                    android.util.Log.d("LOCATION_SYNC", "Updating server: Moved ${location.distanceTo(lastSentLocation ?: location)}m or Heartbeat")
                    updateLocation(latitude.toString(), longitude.toString(), speedVal, headingVal)
                }
            }
        }
    }

    private fun updateLocation(lat: String, lang: String, speed: String = "0.0", heading: String = "0.0") {
        val driverId = sharedPreferences?.getString("driver_id", "") ?: ""
        val busToken = sharedPreferences?.getString("bus_token", "") ?: ""
        val appMode = sharedPreferences?.getString("app_mode", "") ?: ""
        val vTypeId = sharedPreferences?.getString("vehicle_type_id", "1") ?: "1"

        // For Shuttle Bus drivers, busToken or appMode == "shuttle" or vTypeId == "6" allows updating location
        val isShuttleDriver = appMode == "shuttle" || busToken.isNotEmpty() || vTypeId == "6"

        if (driverId.isEmpty() && !isShuttleDriver) {
            return
        }

        // Only update location if the driver is Online
        val onlineStatus = sharedPreferences?.getString("online_status", "") ?: ""

        if (onlineStatus != "You are Online" && !isShuttleDriver) {
            Log.d("DRIVER_LOCATION", "Skipping location update because driver is Offline")
            return
        }

        Log.e("DRIVER_LOCATION_UPLOAD", "Driver ID: $driverId, Lat: $lat, Long: $lang, Speed: $speed, Heading: $heading")

        val trackingParams = getCommonParams(driverId, lat, lang)
        val statusParams = getCommonParams(driverId, lat, lang).toMutableMap()
        statusParams["type"] = "update_location"

        serviceScope.launch {
            if (isShuttleDriver) {
                try {
                    val activeTripId = sharedPreferences?.getString("active_trip_id", "") ?: ""
                    val locParams = mutableMapOf<String, String>(
                        "latitude" to lat,
                        "longitude" to lang,
                        "speed" to speed,
                        "heading" to heading
                    )
                    if (activeTripId.isNotEmpty() && activeTripId != "null") {
                        locParams["trip_id"] = activeTripId
                    }
                    Log.d("SHUTTLE_LOCATION", "Sending shuttle location payload: $locParams")
                    val shuttleResp = com.oncab.driver.Network.BusApiClient.apiService.updateLocation(params = locParams)
                    if (shuttleResp.isSuccessful) {
                        val respStr = shuttleResp.body()?.string() ?: ""
                        Log.d("SHUTTLE_LOCATION", "UpdateLocation success: $respStr")
                    } else {
                        val code = shuttleResp.code()
                        val err = shuttleResp.errorBody()?.string()
                        Log.e("SHUTTLE_LOCATION", "UpdateLocation failed: $code - $err")
                        if (code == 429) {
                            val retryAfter = shuttleResp.headers()["retry-after"]?.toLongOrNull() ?: 30L
                            val until = System.currentTimeMillis() + retryAfter * 1000L
                            sharedPreferences?.edit()?.putLong(PREF_KEY_RETRY_UNTIL, until)?.apply()
                            Log.w("DRIVER_LOCATION_RATE", "Received 429 from shuttle update. retry-after=$retryAfter seconds. Pausing until $until")
                        }
                    }
                } catch (e: Exception) {
                    Log.e("SHUTTLE_LOCATION", "Shuttle location update failed: ${e.message}")
                }
                return@launch // Stop execution here for Shuttle Bus drivers to prevent sending location to Cab Control Server
            }

            val now = System.currentTimeMillis()

            // Respect server-specified retry window (from previous 429 Retry-After)
            val serverRetryUntil = sharedPreferences?.getLong(PREF_KEY_RETRY_UNTIL, 0L) ?: 0L
            if (now < serverRetryUntil) {
                Log.w("DRIVER_LOCATION_RATE", "Skipping network calls until serverRetryUntil=${serverRetryUntil} (now=$now)")
                return@launch
            }

            // Throttle tracking and status calls to avoid exceeding rate limits
            val lastTracking = sharedPreferences?.getLong(PREF_KEY_LAST_TRACKING, 0L) ?: 0L
            val lastStatus = sharedPreferences?.getLong(PREF_KEY_LAST_STATUS, 0L) ?: 0L
            val shouldSendTracking = (now - lastTracking) >= TRACKING_MIN_INTERVAL_MS
            val shouldSendStatus = (now - lastStatus) >= STATUS_MIN_INTERVAL_MS

            if (!shouldSendTracking && !shouldSendStatus) {
                Log.d("DRIVER_LOCATION_RATE", "Skipping both tracking and status: lastTracking=$lastTracking lastStatus=$lastStatus now=$now")
                return@launch
            }

            // Update preference timestamps proactively to avoid concurrent sends
            if (shouldSendTracking) {
                sharedPreferences?.edit()?.putLong(PREF_KEY_LAST_TRACKING, now)?.apply()
            }
            if (shouldSendStatus) {
                sharedPreferences?.edit()?.putLong(PREF_KEY_LAST_STATUS, now)?.apply()
            }
            try {
                // 1. Primary Tracking API
                if (shouldSendTracking) {
                    val trackingResponse = com.oncab.driver.Network.ApiClient.apiService.postForm(
                        Urls.drivertracking, trackingParams)
                    if (trackingResponse.isSuccessful) {
                        val trackingStr = trackingResponse.body()?.string() ?: ""
                        Log.e("DRIVER_LOCATION_RESPONSE", "Tracking API Success: $trackingStr")
                    } else {
                        val code = trackingResponse.code()
                        val err = trackingResponse.errorBody()?.string()
                        Log.e("DRIVER_LOCATION_RESPONSE", "Tracking API Failed: $code - $err")

                        if (code == 429) {
                            // Honor server's Retry-After header (seconds)
                            val retryAfter = trackingResponse.headers()["retry-after"]?.toLongOrNull() ?: 30L
                            val until = System.currentTimeMillis() + retryAfter * 1000L
                            sharedPreferences?.edit()?.putLong(PREF_KEY_RETRY_UNTIL, until)?.apply()
                            Log.w("DRIVER_LOCATION_RATE", "Received 429 from tracking API. retry-after=$retryAfter seconds. Will pause until $until")
                        }
                    }
                } else {
                    Log.d("DRIVER_LOCATION_RATE", "Not sending tracking (sent recently)")
                }
            } catch (e: Exception) {
                Log.e("DRIVER_LOCATION_ERROR", "Tracking API Error: ${e.message}")
            }

            try {
                // 2. Status API (Often used for searchable location)
                if (shouldSendStatus) {
                    val statusResponse = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverstatus, statusParams)
                    if (statusResponse.isSuccessful) {
                        val statusStr = statusResponse.body()?.string() ?: ""
                        Log.e("DRIVER_LOCATION_RESPONSE", "Status API Success: $statusStr")
                    } else {
                        val code = statusResponse.code()
                        val err = statusResponse.errorBody()?.string()
                        Log.e("DRIVER_LOCATION_RESPONSE", "Status API Failed: $code - $err")
                        if (code == 429) {
                            val retryAfter = statusResponse.headers()["retry-after"]?.toLongOrNull() ?: 30L
                            val until = System.currentTimeMillis() + retryAfter * 1000L
                            sharedPreferences?.edit()?.putLong(PREF_KEY_RETRY_UNTIL, until)?.apply()
                            Log.w("DRIVER_LOCATION_RATE", "Received 429 from status API. retry-after=$retryAfter seconds. Will pause until $until")
                        }
                    }
                } else {
                    Log.d("DRIVER_LOCATION_RATE", "Not sending status (sent recently)")
                }
            } catch (e: Exception) {
                Log.e("DRIVER_LOCATION_ERROR", "Status API Error: ${e.message}")
            }
        }
    }

    private fun getCommonParams(driverId: String, lat: String, lang: String): Map<String, String> {
        val map = HashMap<String, String>()
        // Car (Sedan/Mini) is ID 4, Auto is 3, Bike is 1 as per server JSON
        val vehicleTypeId = sharedPreferences?.getString("vehicle_type_id", "1") ?: "1"
        val carTypeId = sharedPreferences?.getString("car_type_id", "") ?: ""

        Log.e("BIKE_DRIVER_SYNC", "--- HEARTBEAT --- ID: $driverId | VehicleType: $vehicleTypeId (1=Bike)")
        Log.d("DRIVER_LOCATION_UPLOAD", "Syncing with ID: $driverId, Type: $vehicleTypeId, CarType: $carTypeId")

        // Driver ID variants
        map["driver_id"] = driverId
        map["id"] = driverId
        map["driverId"] = driverId

        // Location variants
        map["lat"] = lat
        map["long"] = lang
        map["lng"] = lang
        map["latitude"] = lat
        map["longitude"] = lang
        map["driver_lat"] = lat
        map["driver_long"] = lang
        map["driver_lng"] = lang

        // Vehicle/Type info
        map["type_id"] = vehicleTypeId
        map["vehicle_type_id"] = vehicleTypeId
        map["car_type_id"] = sharedPreferences?.getString("car_type_id", "") ?: ""

        val fcmToken = sharedPreferences?.getString("fcm_token", "")?.takeIf { it.isNotEmpty() && it != "token_error" }
            ?: sharedPreferences?.getString("device_id", "")?.takeIf { it.isNotEmpty() && it != "token_error" }
            ?: ""
        map["fcm_token"] = fcmToken
        map["device_id"] = fcmToken
        
        // Log token presence
        if (fcmToken.isEmpty()) {
            Log.e("BIKE_SYNC_DATA", "CRITICAL ERROR: FCM Token is EMPTY in SharedPreferences!")
        }

        return map
    }

    override fun onBind(intent: Intent): IBinder? {
        throw UnsupportedOperationException("Working on it")
    }

    private fun hasRequiredLocationPermissions(): Boolean {
        val hasLocationPermission = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return hasLocationPermission && ActivityCompat.checkSelfPermission(this, Manifest.permission.FOREGROUND_SERVICE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }

        return hasLocationPermission
    }

    private fun startLocationService() {
        if (!hasRequiredLocationPermissions()) {
            Log.w("LOCATION_SERVICE", "Skipping foreground location service start because required permissions are missing.")
            return
        }

        val channelId = "Location_notification_channel"
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val intent = Intent(this, Dashboard::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Standardize behavior like Uber/Ola
        val isOnline = sharedPreferences?.getString("online_status", "") == "You are Online"
        val title = if (isOnline) "You're Online" else "OnCab Partner"
        val text = if (isOnline) "Looking for rides..." else "Tap to go online"

        val builder = NotificationCompat.Builder(this, channelId).apply {
            setSmallIcon(R.drawable.logo_partnermain) // Professional App logo
            setContentTitle(title)
            setContentText(text)
            setContentIntent(pendingIntent)
            setOngoing(true)
            priority = NotificationCompat.PRIORITY_HIGH // Increased priority for reliability
            
            // Critical for Android 10+ background location
            setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "Driver Status",
                NotificationManager.IMPORTANCE_HIGH // High importance keeps service alive on Oppo/Vivo
            ).apply {
                description = "Shows your current online status"
                setSound(null, null) 
                enableLights(false)
            }
            notificationManager.createNotificationChannel(channel)
        }

        // IMPORTANT: startForeground MUST be called before any early returns to avoid ANR/Crash on Android 12+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                AppData.LOCATION_SERVICE_ID,
                builder.build(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(AppData.LOCATION_SERVICE_ID, builder.build())
        }

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        // Optimization for Background Stability & Battery
        val isWorkingOnTrip = sharedPreferences?.getString("current_order_id", "")?.isNotEmpty() == true
        
        // PROFESSIONAL: Always use High Accuracy when Online to catch 20m movements accurately
        // Uber/Ola standards: High accuracy while looking for or doing rides.
        val priority = Priority.PRIORITY_HIGH_ACCURACY
        val interval = if (isWorkingOnTrip) 5000L else 10000L // Fast updates to ensure 20m is hit correctly
        
        val locationRequest = LocationRequest.Builder(priority, interval)
            .setMinUpdateIntervalMillis(5000)
            .setMaxUpdateDelayMillis(interval) // Remove large delay for immediate syncing
            .build()

        try {
            LocationServices.getFusedLocationProviderClient(this)
                .requestLocationUpdates(locationRequest, locationCallback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            Log.e("LOCATION_SERVICE", "SecurityException: ${e.message}")
        }
            
        updateWakeLock()
    }

    private fun updateWakeLock() {
        val isOnline = sharedPreferences?.getString("online_status", "") == "You are Online"
        
        if (isOnline) {
            if (wakeLock == null) {
                val powerManager = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
                wakeLock = powerManager.newWakeLock(
                    android.os.PowerManager.PARTIAL_WAKE_LOCK,
                    "OnCab:LocationWakeLock"
                )
                // Hold indefinitely while Online to ensure tracking works with screen off
                wakeLock?.acquire()
                Log.d("LOCATION_SERVICE", "WakeLock Acquired - CPU will stay awake for tracking")
            }
        } else {
            stopWakeLock()
        }
    }

    private fun stopWakeLock() {
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
        wakeLock = null
    }

    private fun stopLocation() {
        stopWakeLock()
        LocationServices.getFusedLocationProviderClient(this).removeLocationUpdates(locationCallback)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        
        // WATCHDOG: Ensure service is monitored
        scheduleServiceWatchdog()
        
        intent?.action?.let { action ->
            when (action) {
                AppData.ACTION_START_LOCATION_SERVICE -> {
                    startLocationService()
                    visibilityHandler.removeCallbacks(visibilityChecker)
                    visibilityHandler.post(visibilityChecker)
                }
                AppData.ACTION_STOP_LOCATION_SERVICE -> {
                    stopLocation()
                    visibilityHandler.removeCallbacks(visibilityChecker)
                    cancelServiceWatchdog()
                }
                AppData.ACTION_TOGGLE_FLOATING_LOGO -> {
                    // Toggle overlay visibility without stopping the service — only while driver is Online
                    try {
                        val isOnline = getSharedPreferences("loginPref", MODE_PRIVATE).getString("online_status", "") == "You are Online"
                        if (!isOnline) {
                            // Ensure overlay is hidden when offline
                            hideFloatingLogo()
                            Log.w("LOCATION_SERVICE", "Toggle requested but driver is Offline — overlay will remain hidden")
                        } else {
                            if (floatingView != null) {
                                hideFloatingLogo()
                                Log.d("LOCATION_SERVICE", "Floating logo hidden via toggle")
                            } else {
                                // Only show if overlay permission still granted
                                if (android.provider.Settings.canDrawOverlays(this)) {
                                    showFloatingLogo()
                                    Log.d("LOCATION_SERVICE", "Floating logo shown via toggle")
                                } else {
                                    Log.w("LOCATION_SERVICE", "Cannot show floating logo: overlay permission missing")
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.e("LOCATION_SERVICE", "Error toggling floating logo: ${e.message}")
                    }
                }
            }
        }
        updateWakeLock()
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // PROFESSIONAL TRICK: If user swipes app away, restart service immediately
        val restartServiceIntent = Intent(applicationContext, this.javaClass).apply {
            action = AppData.ACTION_START_LOCATION_SERVICE
            setPackage(packageName)
        }
        val restartServicePendingIntent = PendingIntent.getService(
            applicationContext, 1, restartServiceIntent,
            PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarmService = applicationContext.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
        alarmService.set(
            android.app.AlarmManager.ELAPSED_REALTIME,
            android.os.SystemClock.elapsedRealtime() + 1000,
            restartServicePendingIntent
        )
        super.onTaskRemoved(rootIntent)
    }

    private fun scheduleServiceWatchdog() {
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
        val intent = Intent(this, ServiceRestartReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            this, 101, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        // Repeat every 15 minutes to ensure service is alive
        alarmManager.setInexactRepeating(
            android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP,
            android.os.SystemClock.elapsedRealtime() + 900000,
            900000,
            pendingIntent
        )
    }

    private fun cancelServiceWatchdog() {
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
        val intent = Intent(this, ServiceRestartReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            this, 101, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)
    }
}


