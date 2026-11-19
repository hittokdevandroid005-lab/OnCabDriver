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
    private val HEARTBEAT_INTERVAL_MS = 30_000L
    private var lastServerUpdateTime = 0L
    
    private val serviceScope = CoroutineScope(Dispatchers.IO)

    private var networkCallback: android.net.ConnectivityManager.NetworkCallback? = null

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

        if (isOnline && isGpsEnabled) {
            Log.d("LOCATION_SYNC", "GPS Restored while Online! Forcing immediate GPS sync.")
            forceImmediateGpsSync(reason = "gps_restored")
        } else if (isOnline && !isGpsEnabled) {
            Log.e("LOCATION_INTEGRITY", "GPS turned OFF while Online! Forcing server to Offline.")
            forceOfflineOnServer()
        }
    }

    private fun registerNetworkCallback() {
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager ?: return
            networkCallback = object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    super.onAvailable(network)
                    Log.d("LOCATION_SYNC", "Internet RESTORED while Online! Forcing immediate GPS sync.")
                    forceImmediateGpsSync(reason = "internet_restored")
                }
            }
            val request = android.net.NetworkRequest.Builder()
                .addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, networkCallback!!)
        } catch (e: Exception) {
            Log.e("LOCATION_SYNC", "Network callback registration error: ${e.message}")
        }
    }

    private fun unregisterNetworkCallback() {
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            networkCallback?.let { cm?.unregisterNetworkCallback(it) }
        } catch (_: Exception) {}
    }

    fun forceImmediateGpsSync(reason: String = "manual_force") {
        val isOnline = sharedPreferences?.getString("online_status", "") == "You are Online"
        if (!isOnline) return

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        try {
            val fusedClient = LocationServices.getFusedLocationProviderClient(this)
            fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener { loc ->
                    if (loc != null) {
                        lastSentLocation = loc
                        lastServerUpdateTime = System.currentTimeMillis()
                        val speedVal = if (loc.hasSpeed()) String.format(java.util.Locale.US, "%.1f", loc.speed * 3.6) else "0.0"
                        val headingVal = if (loc.hasBearing()) String.format(java.util.Locale.US, "%.1f", loc.bearing) else "0.0"

                        Log.d("LOCATION_SYNC", "FORCE GPS SYNC ($reason): Lat ${loc.latitude}, Lng ${loc.longitude}")
                        updateLocation(loc.latitude.toString(), loc.longitude.toString(), speedVal, headingVal, isForceSync = true)
                    }
                }
        } catch (e: Exception) {
            Log.e("LOCATION_SYNC", "Force GPS sync error: ${e.message}")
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
                Log.e("LOCATION_INTEGRITY", "Failed to force offline: ${e.message}")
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
        registerNetworkCallback()

        Log.d("LOCATION_SERVICE", "Service Created - Integrity monitoring & Force Sync active")
    }

    override fun onDestroy() {
        try { unregisterReceiver(gpsStateReceiver) } catch (e: Exception) {}
        unregisterNetworkCallback()
        super.onDestroy()
    }
    
    private val visibilityChecker = object : Runnable {
        override fun run() {
            checkAppVisibilityAndManageLogo()
            visibilityHandler.postDelayed(this, 2000)
        }
    }

    private fun checkAppVisibilityAndManageLogo() {
        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val isOnline = sharedPreferences?.getString("online_status", "") == "You are Online"

        if (!isOnline) {
            hideFloatingLogo()
            return
        }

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
        } catch (_: Exception) {}

        if (isAppInForeground) {
            hideFloatingLogo()
        } else {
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
                            } catch (_: Exception) {}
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

                                if (isShuttle) {
                                    try {
                                        val broadcastIntent = Intent("com.oncab.driver.ACTION_OPEN_STOP_ACTIONS").apply {
                                            setPackage(packageName)
                                        }
                                        sendBroadcast(broadcastIntent)
                                    } catch (_: Exception) {}
                                }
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
            } catch (_: Exception) {}
            floatingView = null
        }
    }

    private val TRACKING_MIN_INTERVAL_MS = 10_000L
    private val STATUS_MIN_INTERVAL_MS = 30_000L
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
                    Log.d("LOCATION_SYNC", "Updating server: Moved ${location.distanceTo(lastSentLocation ?: location)}m or Heartbeat")
                    updateLocation(latitude.toString(), longitude.toString(), speedVal, headingVal)
                }
            }
        }
    }

    private fun updateLocation(lat: String, lang: String, speed: String = "0.0", heading: String = "0.0", isForceSync: Boolean = false) {
        val driverId = sharedPreferences?.getString("driver_id", "") ?: ""
        val busToken = sharedPreferences?.getString("bus_token", "") ?: ""
        val appMode = sharedPreferences?.getString("app_mode", "") ?: ""
        val vTypeId = sharedPreferences?.getString("vehicle_type_id", "1") ?: "1"

        val isShuttleDriver = appMode == "shuttle" || busToken.isNotEmpty() || vTypeId == "6"

        if (driverId.isEmpty() && !isShuttleDriver) return

        val onlineStatus = sharedPreferences?.getString("online_status", "") ?: ""
        if (onlineStatus != "You are Online") return

        val trackingParams = getCommonParams(driverId, lat, lang).toMutableMap()
        if (isForceSync) {
            trackingParams["is_force_sync"] = "true"
        }
        val statusParams = getCommonParams(driverId, lat, lang).toMutableMap()
        statusParams["type"] = "update_location"
        if (isForceSync) {
            statusParams["is_force_sync"] = "true"
        }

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
                    if (isForceSync) {
                        locParams["is_force_sync"] = "true"
                    }
                    val shuttleResp = com.oncab.driver.Network.BusApiClient.apiService.updateLocation(params = locParams)
                    if (!shuttleResp.isSuccessful) {
                        val code = shuttleResp.code()
                        if (code == 429) {
                            val retryAfter = shuttleResp.headers()["retry-after"]?.toLongOrNull() ?: 30L
                            val until = System.currentTimeMillis() + retryAfter * 1000L
                            sharedPreferences?.edit()?.putLong(PREF_KEY_RETRY_UNTIL, until)?.apply()
                        }
                    }
                } catch (e: Exception) {
                    Log.e("SHUTTLE_LOCATION", "Shuttle location update failed: ${e.message}")
                }
                return@launch
            }

            val now = System.currentTimeMillis()
            val serverRetryUntil = sharedPreferences?.getLong(PREF_KEY_RETRY_UNTIL, 0L) ?: 0L
            if (now < serverRetryUntil && !isForceSync) return@launch

            val lastTracking = sharedPreferences?.getLong(PREF_KEY_LAST_TRACKING, 0L) ?: 0L
            val lastStatus = sharedPreferences?.getLong(PREF_KEY_LAST_STATUS, 0L) ?: 0L
            val shouldSendTracking = isForceSync || (now - lastTracking) >= TRACKING_MIN_INTERVAL_MS
            val shouldSendStatus = isForceSync || (now - lastStatus) >= STATUS_MIN_INTERVAL_MS

            if (!shouldSendTracking && !shouldSendStatus) return@launch

            if (shouldSendTracking) sharedPreferences?.edit()?.putLong(PREF_KEY_LAST_TRACKING, now)?.apply()
            if (shouldSendStatus) sharedPreferences?.edit()?.putLong(PREF_KEY_LAST_STATUS, now)?.apply()

            try {
                if (shouldSendTracking) {
                    val trackingResponse = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.drivertracking, trackingParams)
                    if (!trackingResponse.isSuccessful && trackingResponse.code() == 429) {
                        val retryAfter = trackingResponse.headers()["retry-after"]?.toLongOrNull() ?: 30L
                        val until = System.currentTimeMillis() + retryAfter * 1000L
                        sharedPreferences?.edit()?.putLong(PREF_KEY_RETRY_UNTIL, until)?.apply()
                    }
                }
            } catch (_: Exception) {}

            try {
                if (shouldSendStatus) {
                    val statusResponse = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverstatus, statusParams)
                    if (!statusResponse.isSuccessful && statusResponse.code() == 429) {
                        val retryAfter = statusResponse.headers()["retry-after"]?.toLongOrNull() ?: 30L
                        val until = System.currentTimeMillis() + retryAfter * 1000L
                        sharedPreferences?.edit()?.putLong(PREF_KEY_RETRY_UNTIL, until)?.apply()
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun getCommonParams(driverId: String, lat: String, lang: String): Map<String, String> {
        val map = HashMap<String, String>()
        val vehicleTypeId = sharedPreferences?.getString("vehicle_type_id", "1") ?: "1"

        map["driver_id"] = driverId
        map["id"] = driverId
        map["driverId"] = driverId

        map["lat"] = lat
        map["long"] = lang
        map["lng"] = lang
        map["latitude"] = lat
        map["longitude"] = lang
        map["driver_lat"] = lat
        map["driver_long"] = lang
        map["driver_lng"] = lang

        map["type_id"] = vehicleTypeId
        map["vehicle_type_id"] = vehicleTypeId
        map["car_type_id"] = sharedPreferences?.getString("car_type_id", "") ?: ""

        val fcmToken = sharedPreferences?.getString("fcm_token", "")?.takeIf { it.isNotEmpty() && it != "token_error" }
            ?: sharedPreferences?.getString("device_id", "")?.takeIf { it.isNotEmpty() && it != "token_error" }
            ?: ""
        map["fcm_token"] = fcmToken
        map["device_id"] = fcmToken

        return map
    }

    override fun onBind(intent: Intent): IBinder? {
        return null
    }

    private fun hasRequiredLocationPermissions(): Boolean {
        return ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun startLocationService() {
        val channelId = "Location_notification_channel"
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val appMode = sharedPreferences?.getString("app_mode", "") ?: ""
        val busToken = sharedPreferences?.getString("bus_token", "") ?: ""
        val vTypeId = sharedPreferences?.getString("vehicle_type_id", "") ?: ""
        val isShuttle = appMode == "shuttle" || appMode == "bus" || busToken.isNotEmpty() || vTypeId == "6"

        val targetClass = if (isShuttle) com.oncab.driver.ui.main.BusActivity::class.java else Dashboard::class.java

        val intent = Intent(this, targetClass).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isOnline = sharedPreferences?.getString("online_status", "") == "You are Online"
        val title = if (isOnline) "You're Online" else "OnCab Partner"
        val text = if (isOnline) "Looking for rides..." else "Tap to go online"

        val builder = NotificationCompat.Builder(this, channelId).apply {
            setSmallIcon(R.drawable.logo_partnermain)
            setContentTitle(title)
            setContentText(text)
            setContentIntent(pendingIntent)
            setOngoing(true)
            priority = NotificationCompat.PRIORITY_HIGH
            setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "Driver Status",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Shows your current online status"
                setSound(null, null)
                enableLights(false)
            }
            notificationManager.createNotificationChannel(channel)
        }

        // CRITICAL: MUST call startForeground FIRST before any return!
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                AppData.LOCATION_SERVICE_ID,
                builder.build(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(AppData.LOCATION_SERVICE_ID, builder.build())
        }

        if (!hasRequiredLocationPermissions()) {
            Log.w("LOCATION_SERVICE", "Location permissions missing. Skipping location updates.")
            return
        }

        val isWorkingOnTrip = sharedPreferences?.getString("current_order_id", "")?.isNotEmpty() == true
        val priority = Priority.PRIORITY_HIGH_ACCURACY
        val interval = if (isWorkingOnTrip) 5000L else 10000L
        
        val locationRequest = LocationRequest.Builder(priority, interval)
            .setMinUpdateIntervalMillis(5000)
            .setMaxUpdateDelayMillis(interval)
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
                wakeLock?.acquire()
                Log.d("LOCATION_SERVICE", "WakeLock Acquired")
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
                    try {
                        val isOnline = getSharedPreferences("loginPref", MODE_PRIVATE).getString("online_status", "") == "You are Online"
                        if (!isOnline) {
                            hideFloatingLogo()
                        } else {
                            if (floatingView != null) {
                                hideFloatingLogo()
                            } else {
                                if (android.provider.Settings.canDrawOverlays(this)) {
                                    showFloatingLogo()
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
