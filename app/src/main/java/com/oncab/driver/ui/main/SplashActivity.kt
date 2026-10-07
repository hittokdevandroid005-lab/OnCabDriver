package com.oncab.driver.ui.main

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import com.google.firebase.messaging.FirebaseMessaging
import com.oncab.driver.Auth.OtpVerificationActivity
import com.oncab.driver.Classes.AppUpdateHelper
import com.oncab.driver.Network.ApiClient
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import kotlinx.coroutines.withContext
import org.json.JSONObject

@SuppressLint("CustomSplashScreen")
class SplashActivity : BaseActivity() {

    private lateinit var sharedPreferences: SharedPreferences
    private var token: String? = null
    private lateinit var appUpdateHelper: AppUpdateHelper

    private val updateLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) {
            // If immediate update is cancelled or fails, we don't proceed.
            // We force the update check again or exit to ensure they can't bypass it.
            android.util.Log.e("UPDATE", "Mandatory update cancelled or failed.")
            finish() 
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineLocationGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarseLocationGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false
        val foregroundLocationGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions[Manifest.permission.FOREGROUND_SERVICE_LOCATION] ?: false
        } else {
            true
        }

        if ((fineLocationGranted || coarseLocationGranted) && foregroundLocationGranted) {
            // Location granted, check for background location if needed
            checkBackgroundLocationPermission()
        } else {
            Toast.makeText(this, "Location permission is required for the app to function.", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private val backgroundLocationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            proceedToNextActivity()
        } else {
            // Background location is highly recommended for drivers but technically foreground location is enough for simple tracking
            // We'll proceed but maybe warn them
            proceedToNextActivity()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)

        val tvVersion = findViewById<android.widget.TextView>(R.id.tvVersion)
        val viewStatusDot = findViewById<android.view.View>(R.id.viewStatusDot)

        val version = com.oncab.driver.BuildConfig.VERSION_NAME
        tvVersion.text = "App Version $version"

        // Environment Indicator Logic (Dot color only)
        val serverUrl = com.oncab.driver.BuildConfig.SERVER_URL
        if (serverUrl.contains("control", ignoreCase = true)) {
            viewStatusDot.backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#4CAF50")) // Green for LIVE
        } else {
            viewStatusDot.backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#FF9800")) // Orange for TESTING
        }

        val ivGif = findViewById<android.widget.ImageView>(R.id.ivGif)
        ivGif.alpha = 0f
        ivGif.translationX = -500f
        ivGif.animate().alpha(1f).translationX(0f).setDuration(1000).start()

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val prefsManager = com.oncab.driver.Classes.PrefsManager(this)
        val sessionManager = com.oncab.driver.Classes.SessionManager(this)

        val isLogin = prefsManager.isLogin
        val driverId = prefsManager.driverId

        if (isLogin && driverId.isNotEmpty() && sessionManager.isLoggedIn()) {

            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->

                if (!task.isSuccessful) {
                    Log.e("FCM", "Unable to get FCM Token", task.exception)
                    return@addOnCompleteListener
                }

                val fcmToken = task.result ?: return@addOnCompleteListener

                // Save latest token locally
                sharedPreferences.edit()
                    .putString("fcm_token", fcmToken)
                    .putString("device_id", fcmToken)
                    .apply()

                Log.d("FCM_TOKEN", fcmToken)

                // Update server every app launch using the full profile update params
                syncTokenToDatabase(driverId, fcmToken)
            }

        }

//        FirebaseMessaging.getInstance().token
//            .addOnCompleteListener { task ->
//                if (!task.isSuccessful) {
//                    Log.e("SPLASH_FCM", "Fetching FCM registration token failed", task.exception)
//                    return@addOnCompleteListener
//                }
//                token = task.result
//                Log.d("SPLASH_FCM", "FCM Token: $token")
//                token?.let {
//                    sharedPreferences.edit()
//                        .putString("fcm_token", it)
//                        .putString("device_id", it)
//                        .apply()
//
//                    // If user is already logged in, sync the token to the database immediately
//                    val isLogin = sharedPreferences.getString("isLogin", "")
//                    val driverId = sharedPreferences.getString("driver_id", "") ?: ""
//                    if ((isLogin == "Yes" || isLogin == "1") && driverId.isNotEmpty()) {
//                        syncTokenToDatabase(driverId, it)
//                    }
//                }
//            }

        appUpdateHelper = AppUpdateHelper(this)
        // Set forceUpdate = true to enable 'IMMEDIATE' flow (blocks app usage until updated)
        appUpdateHelper.checkForUpdate(updateLauncher, forceUpdate = true) {
            // This block runs if NO update is available
            Handler(Looper.getMainLooper()).postDelayed({
                checkAndRequestPermissions()
            }, 1000)
        }
    }

    override fun onResume() {
        super.onResume()
        if (::appUpdateHelper.isInitialized) {
            appUpdateHelper.onResumeCheck(updateLauncher)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::appUpdateHelper.isInitialized) {
            appUpdateHelper.unregisterListener()
        }
    }

    private fun getLoggedInMode(): String? {
        val prefsManager = com.oncab.driver.Classes.PrefsManager(this)
        val busToken = sharedPreferences.getString("bus_token", "") ?: ""
        val busDriverId = sharedPreferences.getString("bus_driver_id", "") ?: ""
        val appMode = sharedPreferences.getString("app_mode", "") ?: ""
        val isLogin = prefsManager.isLogin
        val driverId = prefsManager.driverId
        val vehicleTypeId = prefsManager.vehicleTypeId

        // 1. Check Shuttle Bus Driver Mode
        val isShuttle = appMode == "shuttle" || vehicleTypeId == "6" || busToken.isNotEmpty()
        val hasShuttleId = busDriverId.isNotEmpty() || (vehicleTypeId == "6" && driverId.isNotEmpty())

        if (isShuttle && (busToken.isNotEmpty() || hasShuttleId || (isLogin && vehicleTypeId == "6"))) {
            return "shuttle"
        }

        // 2. Check Cab Driver Mode
        val hasCabId = driverId.isNotEmpty() && driverId != "null" && driverId != "0"
        if ((isLogin || appMode == "cab") && hasCabId && !isShuttle) {
            return "cab"
        }

        if (hasCabId && isLogin) {
            return "cab"
        }

        return null
    }

    private fun checkAndRequestPermissions() {
        val mode = getLoggedInMode()

        // If not logged in, proceed to login/landing first. 
        if (mode == null) {
            proceedToNextActivity()
            return
        }

        val permissions = mutableListOf<String>().apply {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.FOREGROUND_SERVICE_LOCATION)
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val missingPermissions = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (missingPermissions.isNotEmpty()) {
            requestPermissionLauncher.launch(missingPermissions.toTypedArray())
        } else {
            checkBackgroundLocationPermission()
        }
    }


    private fun checkBackgroundLocationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                showBackgroundLocationExplanation()
            } else {
                proceedToNextActivity()
            }
        } else {
            proceedToNextActivity()
        }
    }

    private fun showBackgroundLocationExplanation() {
        val layoutView = layoutInflater.inflate(R.layout.dialog_background_location, null)
        val dialog = AlertDialog.Builder(this).apply {
            setView(layoutView)
            setCancelable(false)
        }.create()

        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))

        layoutView.findViewById<android.widget.Button>(R.id.btnPositive).setOnClickListener {
            dialog.dismiss()
            backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }

        layoutView.findViewById<android.widget.Button>(R.id.btnNegative).setOnClickListener {
            dialog.dismiss()
            proceedToNextActivity()
        }

        dialog.show()
    }

    private fun syncTokenToDatabase(driverId: String, newToken: String) {
        val phone = sharedPreferences.getString("Phone", "") ?: ""
        
        val params = HashMap<String, String>()
        params["driver_id"] = driverId
        params["id"] = driverId
        params["driverId"] = driverId
        params["fcm_token"] = newToken
        params["device_id"] = newToken
        params["mobile"] = phone
        params["name"] = sharedPreferences.getString("driver_name", "Driver") ?: "Driver"
        params["vehicle_type_id"] = sharedPreferences.getString("vehicle_type_id", "4") ?: "4"
        
        val carTypeId = sharedPreferences.getString("car_type_id", "") ?: ""
        if (carTypeId.isNotEmpty()) {
            params["car_type_id"] = carTypeId
        }

        // Use lifecycleScope to sync the token without blocking the splash screen
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // 1. Use the dedicated update-device-id API (Requested by user)
                val updateResponse = ApiClient.apiService.updateDeviceId(driverId, newToken)
                if (updateResponse.isSuccessful) {
                    Log.d("SPLASH_SYNC", "update-device-id SUCCESS for ID: $driverId")
                }

                // 2. Update Profile (Standard)
                ApiClient.apiService.postForm(Urls.driverupdateprofile, params)
                Log.d("SPLASH_SYNC", "Profile update called for ID: $driverId")

                // 3. Call Driver Login (Fallback sync)
                if (phone.isNotEmpty()) {
                    val loginParams = mapOf(
                        "mobile" to phone,
                        "device_id" to newToken,
                        "fcm_token" to newToken,
                        "driver_id" to driverId,
                        "id" to driverId
                    )
                    ApiClient.apiService.driverLogin(loginParams)
                    Log.d("SPLASH_SYNC", "Driver Login called for DeviceID sync: $newToken")
                }
            } catch (e: Exception) {
                Log.e("SPLASH_SYNC", "Failed to sync token: ${e.message}")
            }
        }
    }

    private fun proceedToNextActivity() {
        val prefsManager = com.oncab.driver.Classes.PrefsManager(this)
        val sessionManager = com.oncab.driver.Classes.SessionManager(this)
        val mode = getLoggedInMode()

        if (mode != null) {
            prefsManager.remove("pending_registration_activity")
            sharedPreferences.edit().remove("pending_registration_activity").commit()

            // 1. SHUTTLE DRIVER LOGGED IN -> Open Shuttle Dashboard (BusActivity)
            if (mode == "shuttle") {
                sharedPreferences.edit().putString("app_mode", "shuttle").putString("vehicle_type_id", "6").commit()
                val busDriverId = sharedPreferences.getString("bus_driver_id", "") ?: prefsManager.driverId
                if (!sessionManager.isLoggedIn() && busDriverId.isNotEmpty()) {
                    val busToken = sharedPreferences.getString("bus_token", null)
                    sessionManager.saveSession("session_$busDriverId", busDriverId, null, busToken)
                }
                startActivity(Intent(this, BusActivity::class.java))
                overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
                finish()
                return
            }

            // 2. CAB DRIVER LOGGED IN -> Open Cab Dashboard (Dashboard / HomeFragment)
            if (mode == "cab") {
                sharedPreferences.edit().putString("app_mode", "cab").commit()
                val driverId = prefsManager.driverId
                if (!sessionManager.isLoggedIn() && driverId.isNotEmpty()) {
                    sessionManager.saveSession("session_$driverId", driverId, null, null)
                }
                continueNavigationAfterSessionCheck(prefsManager, prefsManager.vehicleTypeId, driverId)
                return
            }
        }

        // NOT LOGGED IN OR SESSION EXPIRED
        val pendingActivityName = sharedPreferences.getString("pending_registration_activity", "")

        // SECURITY: Only resume registration if they haven't finished it yet (isLogin is false)
        val isLogin = prefsManager.isLogin
        if (!isLogin && !pendingActivityName.isNullOrEmpty()) {
            try {
                val pendingActivityClass = Class.forName(pendingActivityName)
                val intent = Intent(this, pendingActivityClass)
                intent.putExtra("phone", sharedPreferences.getString("Phone", ""))
                intent.putExtra("mobile", sharedPreferences.getString("Phone", ""))
                intent.putExtra("driver_id", sharedPreferences.getString("driver_id", ""))
                intent.putExtra("car_id", sharedPreferences.getString("car_id", ""))
                startActivity(intent)
            } catch (e: Exception) {
                Log.e("SPLASH_RESUME", "Failed to resume activity: $pendingActivityName", e)
                startActivity(Intent(this, AppModeSelectionActivity::class.java))
            }
        } else {
            startActivity(Intent(this, AppModeSelectionActivity::class.java))
        }
        finish()
    }

    private suspend fun validateSessionOnStartup(sessionManager: com.oncab.driver.Classes.SessionManager, sessionId: String): Boolean {
        // Disabled per user request (driver-validate-session commented out)
        return true
    }

    private fun continueNavigationAfterSessionCheck(prefsManager: com.oncab.driver.Classes.PrefsManager, vehicleTypeId: String, driverId: String) {
        // Check for active order even if local prefs are empty (Recovery from Clear Data)
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = ApiClient.apiService.postForm(Urls.drivercurrentorderstatus, mapOf("driver_id" to driverId))
                val respStr = if (response.isSuccessful) response.body()?.string() ?: "" else ""

                withContext(Dispatchers.Main) {
                    if (respStr.isNotEmpty()) {
                        val json = JSONObject(respStr)
                        val statusVal = json.opt("status")
                        val isStatusOk = statusVal == 200 || statusVal.toString() == "200"

                        if (isStatusOk) {
                            val data = prefsManager.extractOrderData(json)
                            if (data != null) {
                                val serverStatus = data.optString("status", "")
                                val isCancelled = serverStatus.contains("Cancel", ignoreCase = true) ||
                                                  serverStatus.contains("Decline", ignoreCase = true) ||
                                                  serverStatus.equals("No", ignoreCase = true)

                                if (!isCancelled) {
                                    val orderId = prefsManager.restoreActiveOrderFromData(data)
                                    if (orderId.isNotEmpty() && orderId != "null") {
                                        val intent = Intent(this@SplashActivity, AcceptActivity::class.java).apply {
                                            putExtra("order_id", orderId)
                                            putExtra("driver_stack_id", prefsManager.driverStackId)
                                        }
                                        startActivity(intent)
                                        finish()
                                        return@withContext
                                    }
                                }
                            }
                        }
                    }

                    // Normal flow if no active ride found
                    navigateToDashboard(vehicleTypeId)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { navigateToDashboard(vehicleTypeId) }
            }
        }
    }

    private fun navigateToDashboard(vehicleTypeId: String) {
        val selectedMode = sharedPreferences.getString("app_mode", "cab")
        val isShuttle = selectedMode == "shuttle" || vehicleTypeId == "6"

        if (isShuttle) {
            startActivity(Intent(this, BusActivity::class.java))
        } else {
            startActivity(Intent(this, Dashboard::class.java))
        }
        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        finish()
    }
}