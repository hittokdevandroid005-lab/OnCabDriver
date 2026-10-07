package com.oncab.driver.Auth

import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.CountDownTimer
import android.util.Log
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.button.MaterialButton
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import com.google.firebase.messaging.FirebaseMessaging
import com.oncab.driver.Activity.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityOtpVerificationBinding
import org.json.JSONException
import org.json.JSONObject
import timber.log.Timber
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class OtpVerificationActivity : BaseActivity() {
    private lateinit var binding: ActivityOtpVerificationBinding
    private var progressDialog: ProgressDialog? = null
    private lateinit var sharedPreferences: SharedPreferences
    private var token: String? = null
    private var alertDialog: AlertDialog? = null
    private var countDownTimer: CountDownTimer? = null
    private var isTimerRunning = false
    private var receivedOtp: String? = null
    private var fcmTokenRetrieved = false

    private var lastReceivedDriverId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOtpVerificationBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.mobileNumber.text = intent.getStringExtra("mobile")
        receivedOtp = intent.getStringExtra("otp")
        binding.otpView.setAnimationEnable(true)
        progressDialog = ProgressDialog(this)

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)

        binding.tvResendOTP.setOnClickListener {
            if (!isTimerRunning) {
                resendOtp()
                startResendTimer()
            }
        }

        // Fetch FCM token early and store in SharedPreferences for reliable access
        FirebaseMessaging.getInstance().token
            .addOnCompleteListener { task ->
                if (!task.isSuccessful) {
                    Log.e("FCM_TOKEN_INIT", "Failed to retrieve FCM token: ${task.exception?.message}")
                    fcmTokenRetrieved = true // Mark as retrieved even if failed
                    return@addOnCompleteListener
                }
                token = task.result
                fcmTokenRetrieved = true
                Log.d("FCM_TOKEN_INIT", "FCM Token retrieved: $token")
                // Save to SharedPreferences for immediate availability to OTP verification
                if (!token.isNullOrEmpty()) {
                    sharedPreferences.edit().putString("fcm_token", token).apply()
                    Log.d("FCM_TOKEN_INIT", "Token saved to SharedPreferences")
                }
            }

        binding.otpView.setOnEditorActionListener { _, _, _ -> true }

        binding.otpView.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                if (s?.length == 6) {
                    binding.btnvalidate.performClick()
                }
            }
        })

        binding.btnvalidate.setOnClickListener {
            val enteredOtp = binding.otpView.text.toString()

            if (enteredOtp.length < 6) {
                showAlert("Please enter the 6-digit verification code.")
                return@setOnClickListener
            }

            if (receivedOtp == null || receivedOtp == enteredOtp) {
                progressDialog?.apply {
                    setTitle("onCab Driver")
                    setMessage("Please wait")
                    show()
                }
                verifyOtpOnServer(enteredOtp)
            } else {
                showAlert("Invalid OTP. Please check and try again.")
                progressDialog?.dismiss()
            }
        }

        // Start resend timer immediately on screen open
        startResendTimer()
    }

    private fun startResendTimer() {
        isTimerRunning = true
        binding.tvResendOTP.isEnabled = false
        binding.tvResendOTP.alpha = 0.5f

        countDownTimer = object : CountDownTimer(60000, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val seconds = millisUntilFinished / 1000
                binding.tvResendOTP.text = "Resend OTP in 00:${if (seconds < 10) "0$seconds" else seconds.toString()}"
            }
            override fun onFinish() {
                isTimerRunning = false
                binding.tvResendOTP.isEnabled = true
                binding.tvResendOTP.alpha = 1f
                binding.tvResendOTP.text = "Resend OTP"
            }
        }.start()
    }

    private fun resendOtp() {
        val params = mapOf("mobile" to (intent.getStringExtra("mobile") ?: ""))
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.getDriverOtp(params)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        val responseStr = response.body()?.string() ?: ""
                        Timber.tag("API_RESPONSE").e(responseStr)
                        try {
                            val obj = JSONObject(responseStr)
                            val status = obj.getString("status")
                            if (status == "200") {
                                progressDialog?.dismiss()
                                val dataObj = obj.getJSONObject("data")
                                receivedOtp = dataObj.getString("otp")
                                showAlert("OTP Resent Successfully")
                            } else {
                                progressDialog?.dismiss()
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                        }
                    } else {
                        progressDialog?.dismiss()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                }
            }
        }
    }

    override fun showAlert(message: String) {
        val view = layoutInflater.inflate(R.layout.dialog_message, null)
        val tvTitle = view.findViewById<TextView>(R.id.tvTitle)
        val tvMessage = view.findViewById<TextView>(R.id.tvMessage)
        val btnOk = view.findViewById<MaterialButton>(R.id.btnOk)

        tvTitle.text = "OnCab Partner"
        tvMessage.text = message

        val dialog = AlertDialog.Builder(this)
            .setView(view)
            .create()

        dialog.setCancelable(false)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        btnOk.setOnClickListener {
            dialog.dismiss()
        }
        dialog.show()
    }

    private suspend fun getFcmToken(): String {
        if (!token.isNullOrEmpty() && token != "token_error") return token!!
        val savedToken = sharedPreferences.getString("fcm_token", "") ?: ""
        if (savedToken.isNotEmpty() && savedToken != "token_error") {
            token = savedToken
            return savedToken
        }
        return try {
            val fetched = com.google.android.gms.tasks.Tasks.await(
                FirebaseMessaging.getInstance().token,
                5,
                java.util.concurrent.TimeUnit.SECONDS
            )
            if (!fetched.isNullOrEmpty()) {
                token = fetched
                sharedPreferences.edit().putString("fcm_token", fetched).apply()
                fetched
            } else {
                "token_error"
            }
        } catch (e: Exception) {
            Log.e("TOKEN_FETCH", "Failed to fetch FCM token: ${e.message}")
            "token_error"
        }
    }

    private fun verifyOtpOnServer(otp: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val fcmToken = getFcmToken()
            if (fcmToken == "token_error" || fcmToken.isEmpty()) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    showAlert("Could not secure Device ID. Please check your internet and try again.")
                }
                return@launch
            }
            
            val params = mutableMapOf(
                "mobile" to (intent.getStringExtra("mobile") ?: ""),
                "otp" to otp,
                "pin" to otp,
                "fcm_token" to fcmToken,
                "device_id" to fcmToken
            )

            Log.e("OTP_VERIFY_REQUEST", "mobile=${params["mobile"]}, device_id=$fcmToken")

            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.verifyDriverOtp(params)
                withContext(Dispatchers.Main) {
                    val responseStr = if (response.isSuccessful) {
                        response.body()?.string() ?: ""
                    } else {
                        response.errorBody()?.string() ?: ""
                    }

                    if (responseStr.isNotEmpty()) {
                        try {
                            val obj = JSONObject(responseStr)
                            val status = obj.optString("status", "")
                            val message = obj.optString("message", "")
                            if (status == "200" && response.isSuccessful) {
                                proceedWithUpload()
                            } else {
                                progressDialog?.dismiss()
                                showAlert(if (message.isNotEmpty()) message else "Invalid OTP. Please check and try again.")
                            }
                        } catch (e: JSONException) {
                            progressDialog?.dismiss()
                            if (response.isSuccessful) proceedWithUpload() else handleHttpError(response.code())
                        }
                    } else {
                        progressDialog?.dismiss()
                        handleHttpError(response.code())
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    showAlert("Internet connectivity issue. Please try again.")
                }
            }
        }
    }

    private fun handleHttpError(code: Int) {
        when (code) {
            429 -> showAlert("Too many attempts. Please wait a moment.")
            401 -> showAlert("Invalid OTP. Please check and try again.")
            400 -> showAlert("Expired or invalid OTP. Please resend.")
            500, 502, 503 -> showAlert("Server is temporarily busy. Please try later.")
            else -> showAlert("Connection lost. Please check your internet.")
        }
    }

    private fun proceedWithUpload(forceLogin: Boolean = false) {
        lifecycleScope.launch(Dispatchers.IO) {
            val finalToken = getFcmToken()
            if (finalToken == "token_error" || finalToken.isEmpty()) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    showAlert("Required Device ID missing. Please restart the app.")
                }
                return@launch
            }

            val params = mutableMapOf(
                "mobile" to (intent.getStringExtra("mobile") ?: ""),
                "device_id" to finalToken,
                "fcm_token" to finalToken
            )

            if (forceLogin) {
                params["force_login"] = "1"
            }

            val driverIdParam = lastReceivedDriverId ?: intent.getStringExtra("driver_id") ?: ""
            if (driverIdParam.isNotEmpty()) {
                params["driver_id"] = driverIdParam
                params["id"] = driverIdParam
            }

            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.driverLogin(params)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful || response.code() == 409) {
                        val responseData = (if (response.isSuccessful) response.body()?.string() else response.errorBody()?.string()) ?: ""
                        Log.e("DRIVER_LOGIN_RESPONSE", "Response: $responseData")
                        val obj = JSONObject(responseData)
                        val status = obj.optString("status", "")
                        val dataObj = obj.optJSONObject("data")

                        fun extractId(json: JSONObject?): String {
                            if (json == null) return ""
                            val id = (json.opt("driver_id") ?: json.opt("id") ?: json.opt("driverId") ?: json.opt("owner_id") ?: "").toString().trim()
                            return if (id == "null") "" else id
                        }

                        val extractedId = extractId(dataObj).ifEmpty { extractId(obj) }
                        if (extractedId.isNotEmpty()) {
                            lastReceivedDriverId = extractedId
                        }

                        if (status == "409" || response.code() == 409) {
                            progressDialog?.dismiss()
                            handleDeviceConflict(obj)
                            return@withContext
                        }

                        // USE PREFS MANAGER FOR ROBUST SAVING
                        val prefsManager = com.oncab.driver.Classes.PrefsManager(this@OtpVerificationActivity)

                        if (status != "404") {
                            if (extractedId.isNotEmpty()) {
                                prefsManager.driverId = extractedId
                            }
                            
                            dataObj?.let { data ->
                                prefsManager.driverUserId = data.optString("driver_user_id", "")
                                prefsManager.userId = data.optString("user_id", "")
                                prefsManager.isCustomer = data.optString("is_customer", "")
                                prefsManager.isDriver = data.optString("is_driver", "")
                                prefsManager.referralId = data.optString("referral", "")
                                prefsManager.driverName = data.optString("name", data.optString("first_name", ""))
                                prefsManager.driverAddress = data.optString("address", "")
                                prefsManager.driverEmail = data.optString("email", "")
                                
                                val appStatus = data.optString("approval_status", data.optString("is_approved", ""))
                                if (appStatus.isNotEmpty()) {
                                    prefsManager.approvalStatus = appStatus
                                    prefsManager.isApproved = appStatus.equals("Approve", true) || appStatus.equals("Approved", true) || appStatus.equals("Yes", true)
                                }
                                
                                val carId = data.optString("car_id", data.optString("vehicle_id", ""))
                                if (carId.isNotEmpty() && carId != "null") {
                                    prefsManager.carId = carId
                                }
                                
                                val vTypeId = data.optString("vehicle_type_id", data.optString("type_id", ""))
                                if (vTypeId.isNotEmpty() && vTypeId != "null") {
                                    prefsManager.vehicleTypeId = vTypeId
                                }
                            }
                            
                            prefsManager.isLogin = status == "200" && extractedId.isNotEmpty()
                            prefsManager.phone = intent.getStringExtra("mobile") ?: ""
                            sharedPreferences.edit()
                                .putString("app_mode", "cab")
                                .remove("bus_token")
                                .remove("bus_driver_id")
                                .apply()
                        }

                        when (status) {
                            "200" -> {
                                progressDialog?.dismiss()
                                
                                // Registration complete - Clear any stale registration flow markers
                                prefsManager.remove("pending_registration_activity")
                                sharedPreferences.edit().remove("pending_registration_activity").commit()

                                // Session Management
                                val sessionManager = com.oncab.driver.Classes.SessionManager(this@OtpVerificationActivity)
                                val sessionId = dataObj?.optString("session_id") ?: obj.optString("session_id", "")
                                val sessionToken = dataObj?.optString("plain_text_token") ?: obj.optString("plain_text_token", dataObj?.optString("token") ?: obj.optString("token", ""))
                                val expiresAt = dataObj?.optString("expires_at") ?: obj.optString("expires_at", "")
                                
                                val effectiveSessionId = if (sessionId.isNotEmpty()) sessionId else "session_$extractedId"
                                sessionManager.saveSession(effectiveSessionId, extractedId, expiresAt, sessionToken)

                                if (extractedId.isNotEmpty()) {
                                    // Professional Recovery: Check for active order immediately after login
                                    checkForActiveOrderAndProceed(extractedId)
                                } else {
                                    val fallbackIntent = Intent(this@OtpVerificationActivity, ActivityRiderSelection::class.java).apply {
                                        putExtra("phone", intent.getStringExtra("mobile") ?: "")
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                                    }
                                    showLoginStatusDialog("Profile synchronization failed", fallbackIntent)
                                }
                            }
                            "400" -> {
                                progressDialog?.dismiss()
                                val fallbackIntent = Intent(this@OtpVerificationActivity, ActivityRiderSelection::class.java).apply {
                                    putExtra("phone", intent.getStringExtra("mobile") ?: "")
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                                }
                                showLoginStatusDialog("Registration incomplete. Please provide missing details.", fallbackIntent)
                            }
                            "404" -> {
                                progressDialog?.dismiss()
                                showRegistrationPrompt()
                            }
                            else -> {
                                progressDialog?.dismiss()
                                val vId = dataObj?.optString("vehicle_type_id", "") ?: ""
                                val cId = dataObj?.optString("car_id", "") ?: ""
                                val dTypeId = dataObj?.optString("driver_type_id", "") ?: ""
                                
                                val targetIntent = getTargetIntentForStatus(status, cId, dTypeId, vId)
                                val activityClassName = targetIntent.component?.className
                                val isRequired = activityClassName != null && com.oncab.driver.Classes.RegistrationFlowManager.isActivityRequiredForVehicleType(activityClassName, vId)

                                if (activityClassName != null && !isRequired) {
                                    val intent = Intent(this@OtpVerificationActivity, Dashboard::class.java)
                                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                                    startActivity(intent)
                                    finish()
                                } else {
                                    if (activityClassName != null) {
                                        sharedPreferences.edit().putString("pending_registration_activity", activityClassName).apply()
                                    }
                                    targetIntent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                                    showLoginStatusDialog("Continue your registration to start driving.", targetIntent)
                                }
                            }
                        }
                    } else {
                        progressDialog?.dismiss()
                        val fallbackIntent = Intent(this@OtpVerificationActivity, ActivityRiderSelection::class.java).apply {
                            putExtra("phone", intent.getStringExtra("mobile") ?: "")
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        }
                        showLoginStatusDialog("Service temporarily unavailable. Please try later.", fallbackIntent)
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    val fallbackIntent = Intent(this@OtpVerificationActivity, ActivityRiderSelection::class.java).apply {
                        putExtra("phone", intent.getStringExtra("mobile") ?: "")
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    showLoginStatusDialog("Network connectivity issue. Please check your data.", fallbackIntent)
                }
            }
        }
    }

    private fun checkForActiveOrderAndProceed(driverId: String) {
        val prefsManager = com.oncab.driver.Classes.PrefsManager(this)
        
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val params = mapOf(
                    "driver_id" to driverId,
                    "id" to driverId,
                    "driverId" to driverId,
                    "user_id" to prefsManager.userId,
                    "mobile" to prefsManager.phone
                )
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.drivercurrentorderstatus, params)
                val responseStr = if (response.isSuccessful) response.body()?.string() ?: "" else response.errorBody()?.string() ?: ""
                
                Log.d("ACTIVE_ORDER_RECOVERY", "drivercurrentorderstatus response: $responseStr")

                withContext(Dispatchers.Main) {
                    if (responseStr.isNotEmpty()) {
                        val json = JSONObject(responseStr)
                        val statusVal = json.opt("status")
                        val isStatusOk = statusVal == 200 || statusVal.toString() == "200"

                        if (isStatusOk) {
                            val data = prefsManager.extractOrderData(json)
                            if (data != null) {
                                val serverStatus = data.optString("status", "")
                                val isCancelled = serverStatus.contains("Cancel", ignoreCase = true) || 
                                                  serverStatus.contains("Decline", ignoreCase = true) || 
                                                  serverStatus.equals("No", ignoreCase = true) ||
                                                  serverStatus.contains("Complete", ignoreCase = true) ||
                                                  serverStatus.contains("Finish", ignoreCase = true)

                                if (!isCancelled) {
                                    val orderId = prefsManager.restoreActiveOrderFromData(data)
                                    if (orderId.isNotEmpty() && orderId != "null" && orderId != "0") {
                                        Log.d("ACTIVE_ORDER_RECOVERY", "LAUNCHING ACCEPT ACTIVITY WITH ORDER: $orderId")
                                        val intent = Intent(this@OtpVerificationActivity, AcceptActivity::class.java).apply {
                                            putExtra("order_id", orderId)
                                            putExtra("driver_stack_id", prefsManager.driverStackId)
                                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                                        }
                                        startActivity(intent)
                                        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
                                        finish()
                                        return@withContext
                                    }
                                }
                            }
                        }
                    }
                    
                    // No active order found or failed, go to Dashboard/Bus UI
                    if (prefsManager.vehicleTypeId == "6") {
                        startActivity(Intent(this@OtpVerificationActivity, BusActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        })
                    } else {
                        startActivity(Intent(this@OtpVerificationActivity, Dashboard::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        })
                    }
                    overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
                    finish()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (prefsManager.vehicleTypeId == "6") {
                        startActivity(Intent(this@OtpVerificationActivity, BusActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        })
                    } else {
                        startActivity(Intent(this@OtpVerificationActivity, Dashboard::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        })
                    }
                    finish()
                }
            }
        }
    }

    private fun handleDeviceConflict(obj: JSONObject) {
        val existingSession = obj.optJSONObject("existing_session_info")
        val existingDevice = existingSession?.optString("device_id", "Unknown") ?: "Unknown"
        val lastActivity = existingSession?.optString("last_activity", "Unknown") ?: "Unknown"
        val mobile = intent.getStringExtra("mobile") ?: ""

        val view = layoutInflater.inflate(R.layout.dialog_device_conflict, null)
        val tvTitle = view.findViewById<TextView>(R.id.tvTitle)
        val tvMessage = view.findViewById<TextView>(R.id.tvMessage)
        val btnCancel = view.findViewById<MaterialButton>(R.id.btnCancel)
        val btnSwitch = view.findViewById<MaterialButton>(R.id.btnSwitch)

        tvTitle.text = "Device Conflict"
        tvMessage.text = "You are currently logged in on another device.\n\n" +
                "Device: $existingDevice\n" +
                "Last Active: $lastActivity\n\n" +
                "Would you like to log out from the other device and switch to this device?"

        val dialog = AlertDialog.Builder(this)
            .setView(view)
            .create()

        dialog.setCancelable(false)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        btnCancel.setOnClickListener {
            dialog.dismiss()
            Toast.makeText(this, "Please use your existing device to continue.", Toast.LENGTH_LONG).show()
        }

        btnSwitch.setOnClickListener {
            dialog.dismiss()
            confirmDeviceSwitch(mobile)
        }

        dialog.show()

        val displayMetrics = resources.displayMetrics
        val width = (displayMetrics.widthPixels * 0.88).toInt()
        dialog.window?.setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun confirmDeviceSwitch(mobile: String) {
        progressDialog?.setMessage("Confirming device switch...")
        progressDialog?.show()
        
        lifecycleScope.launch(Dispatchers.IO) {
            val finalToken = getFcmToken()
            val request = com.oncab.driver.Network.DeviceSwitchRequest(
                mobile = mobile,
                device_id = finalToken,
                confirm_switch = true
            )
            
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.confirmDeviceSwitch(request)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        val responseData = response.body()?.string() ?: ""
                        val resObj = JSONObject(responseData)
                        if (resObj.optString("status") == "200" || resObj.optInt("status") == 200) {
                            // Proceed with login again
                            proceedWithUpload()
                        } else {
                            progressDialog?.dismiss()
                            showAlert(resObj.optString("message", "Device switch failed"))
                        }
                    } else {
                        progressDialog?.dismiss()
                        showAlert("Server communication error during device switch.")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    showAlert("Network error during device switch: ${e.message}")
                }
            }
        }
    }

    private fun showLoginStatusDialog(msg: String, targetIntent: Intent) {
        val layoutView = layoutInflater.inflate(R.layout.login_status_popup, null)
        val reg = layoutView.findViewById<AppCompatButton>(R.id.okButton)
        val tvHeader = layoutView.findViewById<TextView>(R.id.headerText)
        tvHeader.text = msg

        alertDialog = AlertDialog.Builder(this).apply {
            setView(layoutView)
        }.create().apply {
            setCanceledOnTouchOutside(false)
            window?.attributes?.windowAnimations = R.style.DialogAnimation
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            show()
        }

        reg.setOnClickListener {
            startActivity(targetIntent)
            finish()
            alertDialog?.dismiss()
        }
    }

    private fun getTargetIntentForStatus(status: String, carId: String, driverTypeId: String, vehicleTypeId: String): Intent {
        val context = this@OtpVerificationActivity
        val phone = intent.getStringExtra("mobile") ?: ""

        // For E-Rickshaw (vehicle type 2), Driving Licence (203) is optional.
        // If the backend returns 203, we can jump forward to ModelDetailsActivity (201).
        if (vehicleTypeId == "2" && status == "203") {
            return Intent(context, ModelDetailsActivity::class.java).putExtra("car_id", carId)
        }

        // For E-Rickshaw (vehicle type 2), Blue Book (205) is also optional.
        if (vehicleTypeId == "2" && status == "205") {
            if (sharedPreferences.getBoolean("erickshaw_bluebook_skipped", false)) {
                return Intent(context, GarageAddressActivity::class.java).putExtra("car_id", carId)
            }
            return Intent(context, BlueBookActivity::class.java).putExtra("car_id", carId)
        }

        return when (status) {
            "404" -> Intent(context, ActivityRiderSelection::class.java).putExtra("phone", phone)
            "201" -> Intent(context, ModelDetailsActivity::class.java).putExtra("car_id", carId)
            "202" -> if (driverTypeId.isEmpty()) {
                Intent(context, ActivityRiderSelection::class.java).putExtra("phone", phone)
            } else {
                Intent(context, DriverDetailsActivity::class.java)
            }
            "203" -> Intent(context, DrivingLicenceActivity::class.java)
            "204" -> Intent(context, AadharCardActivity::class.java)
            "205" -> Intent(context, BlueBookActivity::class.java).putExtra("car_id", carId)
            "206" -> Intent(context, NumberPlateImageActivity::class.java).putExtra("car_id", carId)
            "207" -> Intent(context, CarPictureActivity::class.java).putExtra("car_id", carId)
            "208" -> Intent(context, CarFitnessActivity::class.java).putExtra("car_id", carId)
            "209" -> Intent(context, EngineChasisActivity::class.java).putExtra("car_id", carId)
            "300" -> Intent(context, InsuranceNumberPhotoActivity::class.java).putExtra("car_id", carId)
            "301" -> Intent(context, ModelDetailsActivity::class.java).putExtra("car_id", carId)
            "302" -> Intent(context, PollutionPhotoActivity::class.java).putExtra("car_id", carId)
            "303" -> Intent(context, CarColorActivity::class.java).putExtra("car_id", carId)
            "304" -> Intent(context, TaxActivity::class.java).putExtra("car_id", carId)
            "305" -> Intent(context, PurchaseExpiryActivity::class.java).putExtra("car_id", carId)
            "306" -> Intent(context, GarageAddressActivity::class.java).putExtra("car_id", carId)
            "307" -> Intent(context, OwnerDetailsActivity::class.java).putExtra("car_id", carId)
            else -> Intent(context, ActivityRiderSelection::class.java).putExtra("phone", phone)
        }
    }

    private fun showRegistrationPrompt() {
        val view = layoutInflater.inflate(R.layout.dialog_message, null)
        val tvTitle = view.findViewById<TextView>(R.id.tvTitle)
        val tvMessage = view.findViewById<TextView>(R.id.tvMessage)
        val btnOk = view.findViewById<MaterialButton>(R.id.btnOk)

        tvTitle.text = "Account Not Found"
        tvMessage.text = "No account found with this mobile number. Would you like to register as a driver?"
        btnOk.text = "Register"

        val dialog = AlertDialog.Builder(this).setView(view).create()
        dialog.setCancelable(true)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        btnOk.setOnClickListener {
            dialog.dismiss()
            val intent = Intent(this, ActivityRiderSelection::class.java).apply {
                putExtra("phone", intent.getStringExtra("mobile") ?: "")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            finish()
        }
        dialog.show()
    }

    override fun onDestroy() {
        super.onDestroy()
        countDownTimer?.cancel()
    }
}
