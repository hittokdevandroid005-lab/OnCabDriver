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
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import com.google.firebase.messaging.FirebaseMessaging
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
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) {
            Log.e("UPDATE", "Mandatory update cancelled or failed.")
            proceedToNextActivity()
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineLocationGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarseLocationGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false

        if (fineLocationGranted || coarseLocationGranted) {
            proceedToNextActivity()
        } else {
            Toast.makeText(this, "Location permission is recommended for live route tracking.", Toast.LENGTH_SHORT).show()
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

        val serverUrl = com.oncab.driver.BuildConfig.SERVER_URL
        if (serverUrl.contains("control", ignoreCase = true)) {
            viewStatusDot.backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#4CAF50"))
        } else {
            viewStatusDot.backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#FF9800"))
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

                sharedPreferences.edit()
                    .putString("fcm_token", fcmToken)
                    .putString("device_id", fcmToken)
                    .apply()

                Log.d("FCM_TOKEN", fcmToken)
                syncTokenToDatabase(driverId, fcmToken)
            }
        }

        appUpdateHelper = AppUpdateHelper(this)
        appUpdateHelper.checkForUpdate(updateLauncher, forceUpdate = true) {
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

        val isShuttle = appMode == "shuttle" || vehicleTypeId == "6" || busToken.isNotEmpty()
        val hasShuttleId = busDriverId.isNotEmpty() || (vehicleTypeId == "6" && driverId.isNotEmpty())

        if (isShuttle && (busToken.isNotEmpty() || hasShuttleId || (isLogin && vehicleTypeId == "6"))) {
            return "shuttle"
        }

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

        if (mode == null) {
            proceedToNextActivity()
            return
        }

        val permissions = mutableListOf<String>().apply {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val missingPermissions = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (missingPermissions.isNotEmpty()) {
            requestPermissionLauncher.launch(missingPermissions.toTypedArray())
        } else {
            proceedToNextActivity()
        }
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

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val updateResponse = ApiClient.apiService.updateDeviceId(driverId, newToken)
                if (updateResponse.isSuccessful) {
                    Log.d("SPLASH_SYNC", "update-device-id SUCCESS for ID: $driverId")
                }

                ApiClient.apiService.postForm(Urls.driverupdateprofile, params)
                Log.d("SPLASH_SYNC", "Profile update called for ID: $driverId")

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

        val pendingActivityName = sharedPreferences.getString("pending_registration_activity", "")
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

    private fun continueNavigationAfterSessionCheck(prefsManager: com.oncab.driver.Classes.PrefsManager, vehicleTypeId: String, driverId: String) {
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
