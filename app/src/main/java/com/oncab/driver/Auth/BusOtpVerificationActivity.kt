package com.oncab.driver.Auth

import android.Manifest
import android.annotation.SuppressLint
import android.app.ProgressDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.Network.BusApiClient
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityBusOtpVerificationBinding
import com.oncab.driver.ui.main.BusActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import android.content.BroadcastReceiver
import android.util.Log
import androidx.annotation.RequiresApi
import com.google.firebase.messaging.FirebaseMessaging

class BusOtpVerificationActivity : BaseActivity() {
    private lateinit var binding: ActivityBusOtpVerificationBinding
    private var progressDialog: ProgressDialog? = null
    private lateinit var sharedPreferences: android.content.SharedPreferences
    private var smsReceiver: BroadcastReceiver? = null

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false

        if (fineGranted || coarseGranted) {
            startBusActivity()
        } else {
            Toast.makeText(this, "Location permission is recommended for live shuttle tracking.", Toast.LENGTH_SHORT).show()
            startBusActivity()
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBusOtpVerificationBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        progressDialog = ProgressDialog(this)

        val phone = intent.getStringExtra("mobile") ?: ""
        binding.mobileNumber.text = phone

        binding.otpView.setText("")
        binding.otpView.importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO

        // Fetch FCM Token/Device ID early and store in SharedPreferences like the Cab section
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (task.isSuccessful && !task.result.isNullOrEmpty()) {
                val fcmToken = task.result
                sharedPreferences.edit()
                    .putString("fcm_token", fcmToken)
                    .putString("device_id", fcmToken)
                    .apply()
                Log.d("FCM_SHUTTLE_INIT", "FCM Token retrieved and saved: $fcmToken")
            }
        }

        binding.btnValidate.setOnClickListener {
            val otp = binding.otpView.text.toString().trim()
            if (otp.length < 4) {
                showAlert("Please enter the OTP sent to your mobile number.")
                return@setOnClickListener
            }
            verifyOtp(phone, otp)
        }
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestLocationPermission() {
        val permissions = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions += Manifest.permission.POST_NOTIFICATIONS
        }
        locationPermissionLauncher.launch(permissions.toTypedArray())
    }

    private fun startBusActivity() {
        startActivity(Intent(this@BusOtpVerificationActivity, BusActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        })
        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        finish()
    }

    private fun verifyOtp(mobile: String, otp: String) {
        progressDialog?.apply {
            setTitle("OnCab Shuttle")
            setMessage("Verifying OTP...")
            setCancelable(false)
            show()
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val savedDeviceId = sharedPreferences.getString("device_id", "")
                    ?: sharedPreferences.getString("fcm_token", "")
                    ?: ""

                val payload = mutableMapOf<String, String>(
                    "mobile" to mobile,
                    "otp" to otp
                )

                if (savedDeviceId.isNotBlank() && savedDeviceId != "token_error" && savedDeviceId != "bus_android_device") {
                    payload["device_id"] = savedDeviceId
                }

                val response = BusApiClient.apiService.verifyLoginOtp(payload)
                val rawBody = if (response.isSuccessful) {
                    response.body()?.string() ?: ""
                } else {
                    response.errorBody()?.string() ?: ""
                }

                Log.d("BusOtpVerification", "Response code: ${response.code()}, body: $rawBody")

                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()

                    if (rawBody.isBlank()) {
                        showAlert("Server returned an empty response (HTTP ${response.code()}). Please try again.")
                        return@withContext
                    }

                    try {
                        val obj = JSONObject(rawBody)
                        val statusStr = obj.optString("status", "")
                        val statusInt = obj.optInt("status", -1)
                        val isSuccess = obj.optBoolean("success", false) || statusStr == "200" || statusInt == 200 || obj.optInt("code", -1) == 200

                        if (response.isSuccessful && isSuccess) {
                            val data = obj.optJSONObject("data") ?: JSONObject()
                            val token = data.optString("token", "")
                            val driver = data.optJSONObject("driver") ?: JSONObject()
                            val driverId = driver.optString("id", driver.optString("driver_user_id", ""))
                            val driverName = driver.optString("name", "Driver")

                            val prefsManager = com.oncab.driver.Classes.PrefsManager(this@BusOtpVerificationActivity)
                            val sessionManager = com.oncab.driver.Classes.SessionManager(this@BusOtpVerificationActivity)

                            prefsManager.isLogin = true
                            prefsManager.driverId = driverId
                            prefsManager.driverName = driverName
                            prefsManager.vehicleTypeId = "6"

                            sharedPreferences.edit()
                                .putString("app_mode", "shuttle")
                                .putString("bus_token", token)
                                .putString("bus_driver_id", driverId)
                                .putString("bus_driver_name", driverName)
                                .putString("vehicle_type_id", "6")
                                .putString("isLogin", "Yes")
                                .putString("driver_id", driverId)
                                .putString("driver_name", driverName)
                                .commit()

                            sessionManager.saveSession("session_$driverId", driverId, null, token.ifEmpty { null })

                            if (hasLocationPermission()) {
                                startBusActivity()
                            } else {
                                requestLocationPermission()
                            }
                        } else {
                            val message = obj.optString("message", "OTP verification failed. Please check your OTP and try again.")
                            showAlert(message)
                        }
                    } catch (e: Exception) {
                        Log.e("BusOtpVerification", "JSON Parsing error for body: $rawBody", e)
                        showAlert("Server response error (HTTP ${response.code()}). Please try again later.")
                    }
                }
            } catch (e: Exception) {
                Log.e("BusOtpVerification", "Network or unexpected exception in verifyOtp", e)
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    val errorMsg = e.localizedMessage ?: "Unknown network error"
                    showAlert("Unable to verify OTP ($errorMsg). Please check your internet connection and retry.")
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (smsReceiver != null) {
            try {
                unregisterReceiver(smsReceiver)
            } catch (e: IllegalArgumentException) {
                Log.w("SMSR", "smsReceiver not registered or already unregistered")
            }
            smsReceiver = null
        }
    }
}
