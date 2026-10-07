package com.oncab.driver.ui.main

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.google.firebase.messaging.FirebaseMessaging
import com.oncab.driver.Classes.AppData
import com.oncab.driver.Classes.AppUpdateHelper
import com.oncab.driver.Classes.LocationService
import com.oncab.driver.Classes.ReqNotification
import com.oncab.driver.Fragment.*
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityDashboardBinding
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.isActive
import org.json.JSONObject

class Dashboard : BaseActivity() {

    private lateinit var binding: ActivityDashboardBinding
    private var cancelDialog: android.app.AlertDialog? = null
    private lateinit var appUpdateHelper: AppUpdateHelper
    private var lastTabClickTime = 0L
    private val TAB_CLICK_THROTTLE_MS = 300L

    private val updateLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) {
            android.util.Log.e("UPDATE", "Update flow failed! Result code: " + result.resultCode)
            // If mandatory update is cancelled on Dashboard, exit app
            finishAffinity()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
//        enableEdgeToEdge()
        binding = ActivityDashboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        updateScreenStayAlive()

        /*ViewCompat.setOnApplyWindowInsetsListener(binding.appBar) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, systemBars.top, 0, 0)
            insets
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomNavigationView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, 0, 0, systemBars.bottom)
            insets
        }*/

        checkCancellationExtra(intent)
        updateFCMToken()
        requestBatteryOptimizations()
        createNotificationChannel()
        
        val vehicleTypeId = getSharedPreferences("loginPref", MODE_PRIVATE).getString("vehicle_type_id", "4") ?: "4"
        if (vehicleTypeId == "6") {
            // Bus Driver Section - Redirect or load specific fragments
            android.util.Log.d("DASHBOARD", "Loading BUS Driver UI")
            // For now, loading the standard HomeFragment but prepared for redirection
            replaceFragment(HomeFragment())
        } else {
            replaceFragment(HomeFragment())
        }

        appUpdateHelper = AppUpdateHelper(this)
        appUpdateHelper.checkForUpdate(updateLauncher, forceUpdate = true)

        // PERIODIC SESSION VALIDATION (Disabled per user request)
        // startPeriodicSessionValidation()

        binding.bottomNavigationView.setOnItemSelectedListener { item ->
            val now = System.currentTimeMillis()
            if (now - lastTabClickTime < TAB_CLICK_THROTTLE_MS) return@setOnItemSelectedListener false
            lastTabClickTime = now

            val currentFragment = supportFragmentManager.findFragmentById(R.id.frame_layout)
            
            // OPTIMIZATION: Don't reload if the same tab is clicked again (Fixes Lag)
            when (item.itemId) {
                R.id.home -> if (currentFragment !is HomeFragment) replaceFragment(HomeFragment())
                R.id.inbox -> if (currentFragment !is InboxFragment) replaceFragment(InboxFragment())
                R.id.earnings2 -> if (currentFragment !is EarningFragment) replaceFragment(EarningFragment())
                R.id.wallet -> if (currentFragment !is WalletFragment) replaceFragment(WalletFragment())
                R.id.account -> if (currentFragment !is AccountFragment) replaceFragment(AccountFragment())
            }
            true
        }
    }

    override fun onResume() {
        super.onResume()
        if (::appUpdateHelper.isInitialized) {
            appUpdateHelper.onResumeCheck(updateLauncher)
        }
        updateScreenStayAlive() // Refresh floating logo and screen state
        
        // Final fallback to ensure screen stays alive if online
        val isOnline = getSharedPreferences("loginPref", MODE_PRIVATE).getString("online_status", "") == "You are Online"
        if (isOnline) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            
            // Check for Chinese ROM background restrictions
            checkChineseRomRestrictions()
        }
    }

    private fun checkChineseRomRestrictions() {
        val manufacturer = Build.MANUFACTURER.lowercase()
        val prefs = getSharedPreferences("loginPref", MODE_PRIVATE)
        val hasSeenRestrictionWarning = prefs.getBoolean("has_seen_rom_warning", false)
        
        if (!hasSeenRestrictionWarning && (manufacturer.contains("oppo") || manufacturer.contains("vivo") || manufacturer.contains("xiaomi"))) {
            android.app.AlertDialog.Builder(this)
                .setTitle("Background Reliability")
                .setMessage("To ensure your location updates correctly while you are using other apps, please enable 'Auto-start' and 'Background Activity' for OnCab in your phone settings.")
                .setPositiveButton("Open Settings") { _, _ ->
                    prefs.edit().putBoolean("has_seen_rom_warning", true).apply()
                    try {
                        val intent = Intent().apply {
                            action = android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                            data = android.net.Uri.parse("package:$packageName")
                        }
                        startActivity(intent)
                    } catch (e: Exception) {}
                }
                .setNegativeButton("Later", null)
                .show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::appUpdateHelper.isInitialized) {
            appUpdateHelper.unregisterListener()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        checkCancellationExtra(intent)
    }

    private fun checkCancellationExtra(intent: Intent?) {
        if (intent?.getBooleanExtra("from_cancel", false) == true) {
            showRideCancelledDialog()
            // Clear the extra so it doesn't show again on rotate or resume
            intent.removeExtra("from_cancel")
        }
    }

    private fun showRideCancelledDialog() {
        // If a dialog is already showing, just update it or ignore to avoid duplicates
        if (cancelDialog?.isShowing == true) {
            return
        }

        val layoutView = layoutInflater.inflate(R.layout.ride_cancel_by_user, null)
        cancelDialog = android.app.AlertDialog.Builder(this).apply {
            setView(layoutView)
        }.create()

        cancelDialog?.window?.attributes?.windowAnimations = R.style.DialogAnimation
        cancelDialog?.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))

        val reason = intent.getStringExtra("cancel_reason")
        val orderId = intent.getStringExtra("order_id")
        val userName = intent.getStringExtra("user_name")
        val source = intent.getStringExtra("source")

        if (!reason.isNullOrEmpty()) {
            layoutView.findViewById<android.widget.TextView>(R.id.title_text).text = reason
        }

        if (!orderId.isNullOrEmpty()) {
            layoutView.findViewById<android.widget.TextView>(R.id.orderId).text = "Booking ID: #$orderId"
        } else {
            layoutView.findViewById<android.widget.TextView>(R.id.orderId).visibility = android.view.View.GONE
        }

        if (!userName.isNullOrEmpty()) {
            layoutView.findViewById<android.widget.TextView>(R.id.userName).text = "User: $userName"
        } else {
            layoutView.findViewById<android.widget.TextView>(R.id.userName).visibility = android.view.View.GONE
        }

        if (!source.isNullOrEmpty()) {
            layoutView.findViewById<android.widget.TextView>(R.id.source).text = "Pickup: $source"
        } else {
            layoutView.findViewById<android.widget.TextView>(R.id.source).visibility = android.view.View.GONE
        }

        layoutView.findViewById<android.view.View>(R.id.okBtn).setOnClickListener {
            cancelDialog?.dismiss()
        }

        cancelDialog?.setCancelable(true)
        cancelDialog?.show()
    }

    fun selectTab(itemId: Int) {
        binding.bottomNavigationView.selectedItemId = itemId
    }

    fun updateFCMToken() {

        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        // Aggressive retrieval: try all possible keys
        val driverId = sharedPreferences.getString("driver_id", "")?.takeIf { it.isNotEmpty() }
            ?: sharedPreferences.getString("id", "")?.takeIf { it.isNotEmpty() }
            ?: ""

        if (driverId.isEmpty()) {
            android.util.Log.e("FCM_STABILIZATION", "Cannot update token: driver_id is ABSOLUTELY empty. Please log in again.")
            android.util.Log.d("FCM_STABILIZATION", "Prefs dump for debugging: ${sharedPreferences.all}")
            android.util.Log.d("FCM_STABILIZATION", "Prefs dump for debugging: ${sharedPreferences.all}")
            return
        }

        android.util.Log.d("FCM_STABILIZATION", "Attempting token fetch for driver: $driverId")

        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (task.isSuccessful) {
                val token = task.result
                android.util.Log.e("FCM_TOKEN_SYNC", "SUCCESS! Token fetched: $token")
                android.util.Log.e("FCM_TOKEN_SYNC", "Driver ID: $driverId | Vehicle Type: ${sharedPreferences.getString("vehicle_type_id", "1")}")

                if (token != null) {
                    // Aggressively sync token on every dashboard launch to ensure backend has it
                    sharedPreferences.edit().putString("fcm_token", token).apply()

                    val params = HashMap<String, String>()
                    params["driver_id"] = driverId
                    params["id"] = driverId
                    params["driverId"] = driverId
                    params["fcm_token"] = token
                    params["device_id"] = token
                    params["name"] = sharedPreferences.getString("driver_name", "Driver") ?: "Driver"
                    params["mobile"] = sharedPreferences.getString("Phone", "") ?: ""
                    // Car (Sedan/Mini) is ID 4, Auto is 3, Bike is 1
                    params["vehicle_type_id"] = sharedPreferences.getString("vehicle_type_id", "4") ?: "4"
                    
                    val carTypeId = sharedPreferences.getString("car_type_id", "") ?: ""
                    if (carTypeId.isNotEmpty()) {
                        params["car_type_id"] = carTypeId
                    }

                    lifecycleScope.launch(Dispatchers.IO) {
                        try {
                            val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverupdateprofile, params)
                            withContext(Dispatchers.Main) {
                                if (response.isSuccessful) {
                                    android.util.Log.e("FCM_SYNC_STATUS", "Token SYNCED to server for ID: $driverId")
                                    android.util.Log.d("FCM_SYNC_STATUS", "Token: $token")
                                } else {
                                    android.util.Log.e("FCM_SYNC_STATUS", "Server rejected token: ${response.code()}")
                                    // Silent failure for background sync is usually better to avoid annoying the user
                                }
                            }
                        } catch (e: Exception) {
                            android.util.Log.e("FCM_SYNC_STATUS", "Sync Network Error: $e")
                        }
                    }
                }
            } else {
                val error = task.exception
                val msg = error?.message ?: "Unknown Error"
                android.util.Log.e("FCM_STABILIZATION", "FATAL: Token fetch failed: $msg")

                if (msg.contains("FIS_AUTH_ERROR") || msg.contains("Firebase Installations Service is unavailable")) {
                    android.util.Log.e("FCM_STABILIZATION", "CRITICAL SECURITY ERROR: Google is blocking this device.")
                    android.util.Log.e("FCM_STABILIZATION", "Reason: SHA-256 fingerprint is MISSING or WRONG in Firebase Console.")
                }

                // Rapid retry for debugging
                binding.root.postDelayed({ updateFCMToken() }, 10000)
            }
        }
    }

    private fun requestBatteryOptimizations() {
        val packageName = packageName
        val pm = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            try {
                val intent = Intent().apply {
                    action = android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
                    data = android.net.Uri.parse("package:$packageName")
                }
                startActivity(intent)
            } catch (e: Exception) {
                android.util.Log.e("BATTERY_OPT", "Could not request ignore battery optimizations", e)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val sound = android.net.Uri.parse("${android.content.ContentResolver.SCHEME_ANDROID_RESOURCE}://$packageName/${R.raw.sound_effect_23}")
            val attributes = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
                .build()

            val channel = NotificationChannel(
                ReqNotification.FCM_CHANNEL_ID,
                "Booking Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Receive new trip requests"
                enableLights(true)
                enableVibration(true)
                setSound(sound, attributes)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun replaceFragment(fragment: Fragment) {
        val fragmentManager = supportFragmentManager
        val fragmentTransaction = fragmentManager.beginTransaction()

        // Add subtle animation for smoothness
        fragmentTransaction.setCustomAnimations(
            android.R.anim.fade_in,
            android.R.anim.fade_out
        )
        
        fragmentTransaction.replace(R.id.frame_layout, fragment)
        
        // Only add to backstack if it's not the home fragment to avoid empty screens
        if (fragment !is HomeFragment) {
            fragmentTransaction.addToBackStack(fragment.javaClass.simpleName)
        } else {
            // Memory Optimization: If going back to home, clear the entire backstack
            fragmentManager.popBackStack(null, androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE)
        }

        fragmentTransaction.commit()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        super.onBackPressed()
        val fragmentManager = supportFragmentManager
        val currentFragment = fragmentManager.findFragmentById(R.id.frame_layout)

        if (currentFragment is HomeFragment) {
            // If we are on home fragment, show exit confirmation dialog
            showExitDialog()
        } else {
            if (fragmentManager.backStackEntryCount > 0) {
                // If there's a backstack (e.g. from sub-navigation), pop it
                fragmentManager.popBackStack()
                // Synchronize bottom navigation selection
                updateBottomNavSelection()
            } else {
                // If no backstack but not on home, go to home
                binding.bottomNavigationView.selectedItemId = R.id.home
                replaceFragment(HomeFragment())
            }
        }
    }

    private fun updateBottomNavSelection() {
        // Delay slightly to allow fragment manager to update
        binding.root.post {
            val currentFragment = supportFragmentManager.findFragmentById(R.id.frame_layout)
            when (currentFragment) {
                is HomeFragment -> binding.bottomNavigationView.selectedItemId = R.id.home
                is InboxFragment -> binding.bottomNavigationView.selectedItemId = R.id.inbox
                is EarningFragment -> binding.bottomNavigationView.selectedItemId = R.id.earnings2
                is WalletFragment -> binding.bottomNavigationView.selectedItemId = R.id.wallet
                is AccountFragment -> binding.bottomNavigationView.selectedItemId = R.id.account
            }
        }
    }

    private fun showExitDialog() {
        android.app.AlertDialog.Builder(this).apply {
            setTitle("Exit App")
            setMessage("Are you sure you want to exit?")
            setPositiveButton("Yes") { _, _ ->
                finishAffinity()
            }
            setNegativeButton("No", null)
            show()
        }
    }

    private fun isLocationRunning(): Boolean {
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager?
        activityManager?.let {
            for (service in it.getRunningServices(Int.MAX_VALUE)) {
                if (LocationService::class.java.name == service.service.className) {
                    if (service.foreground) {
                        return true
                    }
                }
            }
        }
        return false
    }

    fun updateScreenStayAlive() {
        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val isOnline = sharedPreferences.getString("online_status", "") == "You are Online"

        if (isOnline) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            android.util.Log.d("DASHBOARD_POWER", "Screen will stay ON (Driver is Online)")
            
            // Check Overlay permission and request if missing
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !android.provider.Settings.canDrawOverlays(this)) {
                requestOverlayPermission()
            }
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            android.util.Log.d("DASHBOARD_POWER", "Screen will sleep normally (Driver is Offline)")
        }
        
        // Also tell the background service to update its notification logo/text
        refreshLocationServiceNotification()
    }

    private fun requestOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (!android.provider.Settings.canDrawOverlays(this)) {
                androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("Floating Shortcut Required")
                    .setMessage("OnCab needs 'Display over other apps' permission to show a quick shortcut while you use other apps. This helps you return to the app quickly during a ride.")
                    .setPositiveButton("Allow") { _, _ ->
                        val intent = Intent(
                            android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            android.net.Uri.parse("package:$packageName")
                        )
                        startActivity(intent)
                    }
                    .setNegativeButton("Later", null)
                    .show()
            }
        }
    }

    fun refreshLocationServiceNotification() {
        if (isLocationRunning()) {
            val intent = Intent(this, LocationService::class.java).apply {
                action = AppData.ACTION_START_LOCATION_SERVICE // Calling start again with same ID refreshes notification
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }
    }

    private val gpsLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            android.util.Log.d("GPS_DEBUG", "User enabled GPS via direct popup")
            if (hasRequiredPermissions()) {
                startLocationService()
            }
        } else {
            android.util.Log.e("GPS_DEBUG", "User declined GPS via direct popup")
        }
    }

    private fun checkGpsStatus() {
        // Rapido-style: If logged in, we highly prefer GPS to be ON for map and accuracy
        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val isLoginValue = sharedPreferences.all["isLogin"]
        val isLogin = when (isLoginValue) {
            is Boolean -> isLoginValue
            is String -> isLoginValue == "Yes" || isLoginValue == "1" || isLoginValue.equals("true", true)
            is Int -> isLoginValue == 1
            else -> false
        }
        if (!isLogin) return

        val locationRequest = com.google.android.gms.location.LocationRequest.Builder(
            com.google.android.gms.location.Priority.PRIORITY_HIGH_ACCURACY, 1000
        ).build()

        val builder = com.google.android.gms.location.LocationSettingsRequest.Builder()
            .addLocationRequest(locationRequest)
            .setAlwaysShow(true)

        val client = com.google.android.gms.location.LocationServices.getSettingsClient(this)
        val task = client.checkLocationSettings(builder.build())

        task.addOnFailureListener { exception ->
            if (exception is com.google.android.gms.common.api.ResolvableApiException) {
                try {
                    val intentSenderRequest = androidx.activity.result.IntentSenderRequest.Builder(exception.resolution).build()
                    gpsLauncher.launch(intentSenderRequest)
                } catch (e: Exception) {}
            }
        }
    }

    override fun onStart() {
        super.onStart()
        updateScreenStayAlive()
        checkGpsStatus() // Direct Rapido-style GPS check

        checkActiveOrderAndRedirect()

        // Permissions are now handled in SplashActivity to ensure they are granted before the app starts
        if (hasRequiredPermissions()) {
            startLocationService()
        }
    }

    private fun checkActiveOrderAndRedirect() {
        val prefsManager = com.oncab.driver.Classes.PrefsManager(this)
        val currentOrderId = prefsManager.currentOrderId
        if (currentOrderId.isNotEmpty()) {
            val intent = Intent(this, AcceptActivity::class.java).apply {
                putExtra("order_id", currentOrderId)
                putExtra("driver_stack_id", prefsManager.driverStackId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            }
            startActivity(intent)
            return
        }

        // Recovery for Clear Cache/Data: Query server if local current_order_id was wiped
        val driverId = prefsManager.driverId
        if (driverId.isNotEmpty()) {
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val response = com.oncab.driver.Network.ApiClient.apiService.postForm(
                        com.oncab.driver.Network.Urls.drivercurrentorderstatus, 
                        mapOf("driver_id" to driverId)
                    )
                    val respStr = if (response.isSuccessful) response.body()?.string() ?: "" else ""
                    if (respStr.isNotEmpty()) {
                        val json = JSONObject(respStr)
                        if (json.optString("status") == "200") {
                            val data = prefsManager.extractOrderData(json)
                            if (data != null) {
                                val serverStatus = data.optString("status", "")
                                val isCancelled = serverStatus.contains("Cancel", ignoreCase = true) || 
                                                  serverStatus.contains("Decline", ignoreCase = true) || 
                                                  serverStatus.equals("No", ignoreCase = true)

                                if (!isCancelled) {
                                    val serverOrderId = prefsManager.restoreActiveOrderFromData(data)
                                    if (serverOrderId.isNotEmpty() && serverOrderId != "null") {
                                        withContext(Dispatchers.Main) {
                                            val intent = Intent(this@Dashboard, AcceptActivity::class.java).apply {
                                                putExtra("order_id", serverOrderId)
                                                putExtra("driver_stack_id", prefsManager.driverStackId)
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            startActivity(intent)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.e("DASHBOARD_ORDER_SYNC", "Failed to check active order: ${e.message}")
                }
            }
        }
    }

    private fun hasRequiredPermissions(): Boolean {
        val permissions = mutableListOf<String>().apply {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        return permissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun startLocationService() {
        if (!isLocationRunning()) {
            val intent = Intent(this, LocationService::class.java).apply {
                action = AppData.ACTION_START_LOCATION_SERVICE
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }
    }

    private fun stopLocationService() {
        if (isLocationRunning()) {
            val intent = Intent(this, LocationService::class.java).apply {
                action = AppData.ACTION_STOP_LOCATION_SERVICE
            }
            startService(intent)
        }
    }

    override fun onStop() {
        super.onStop()
        //stopLocationService();
    }

    private fun startPeriodicSessionValidation() {
        // Disabled per user request (driver-validate-session commented out)
        /*
        val sessionManager = com.oncab.driver.Classes.SessionManager(this)
        lifecycleScope.launch(Dispatchers.IO) {
            while (isActive) {
                val sessionId = sessionManager.getSessionId()
                val prefsManager = com.oncab.driver.Classes.PrefsManager(this@Dashboard)
                val driverId = prefsManager.driverId

                if (driverId.isNotEmpty() && !sessionId.isNullOrEmpty()) {
                    try {
                        val response = com.oncab.driver.Network.ApiClient.apiService.validateSession(
                            com.oncab.driver.Network.SessionValidationRequest(sessionId)
                        )

                        val isCode401 = response.code() == 401
                        val body = response.body()
                        val isInvalid = isCode401 || (response.isSuccessful && body != null && (!body.valid || body.status != 200))

                        if (isInvalid) {
                            android.util.Log.e("SESSION_VALIDATION", "Session invalid/revoked from backend (valid=${body?.valid}, status=${body?.status}). Calling driver-logout API.")

                            // 1. Send checkout to server so driver status is set to Offline
                            try {
                                val checkoutParams = mapOf(
                                    "driver_id" to driverId,
                                    "id" to driverId,
                                    "type" to "checkout",
                                    "lat" to prefsManager.lastLat,
                                    "long" to prefsManager.lastLng
                                )
                                com.oncab.driver.Network.ApiClient.apiService.postForm(
                                    com.oncab.driver.Network.Urls.drivercheckingcheckout, checkoutParams
                                )
                            } catch (_: Exception) {}

                            // 2. Call driver-logout API
                            try {
                                com.oncab.driver.Network.ApiClient.apiService.driverLogout(driverId)
                            } catch (_: Exception) {}

                            // 3. Broadcast logout event to redirect driver to LoginActivity
                            withContext(Dispatchers.Main) {
                                val intent = Intent("com.oncab.driver.ACTION_LOGOUT").apply {
                                    setPackage(packageName)
                                }
                                sendBroadcast(intent)
                            }
                            break
                        } else if (response.isSuccessful && body?.valid == true) {
                            body.data?.expires_at?.let { expiry ->
                                sessionManager.updateSessionExpiry(expiry)
                            }
                        }
                    } catch (e: Exception) {
                        android.util.Log.w("SESSION", "Periodic check network error: ${e.message}")
                    }
                }
                kotlinx.coroutines.delay(30000)
            }
        }
        */
    }

    companion object {
        private const val REQUEST_CODE = 12
    }
}







