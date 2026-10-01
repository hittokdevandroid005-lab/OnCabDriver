package com.oncab.driver.Auth

import android.app.ProgressDialog
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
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

class BusOtpVerificationActivity : BaseActivity() {
    private lateinit var binding: ActivityBusOtpVerificationBinding
    private var progressDialog: ProgressDialog? = null
    private lateinit var sharedPreferences: android.content.SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBusOtpVerificationBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        progressDialog = ProgressDialog(this)

        val phone = intent.getStringExtra("mobile") ?: ""
        val otpDemo = intent.getStringExtra("otp_demo") ?: ""
        binding.mobileNumber.text = phone

        if (otpDemo.isNotEmpty()) {
            binding.otpView.setText(otpDemo)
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

    private fun verifyOtp(mobile: String, otp: String) {
        progressDialog?.apply {
            setTitle("OnCab Shuttle")
            setMessage("Verifying OTP...")
            setCancelable(false)
            show()
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val deviceId = sharedPreferences.getString("device_id", "") ?: ""
                val response = BusApiClient.apiService.verifyLoginOtp(
                    mapOf(
                        "mobile" to mobile,
                        "otp" to otp,
                        "device_id" to deviceId.ifEmpty { "bus_android_device" }
                    )
                )
                val body = if (response.isSuccessful) response.body()?.string() ?: "" else response.errorBody()?.string() ?: ""

                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    if (response.isSuccessful) {
                        val obj = JSONObject(body)
                        val status = obj.optString("status", "")
                        if (status == "200") {
                            val data = obj.optJSONObject("data") ?: JSONObject()
                            val token = data.optString("token", "")
                            val driver = data.optJSONObject("driver") ?: JSONObject()
                            val driverId = driver.optString("id", driver.optString("driver_user_id", ""))
                            val driverName = driver.optString("name", "Driver")

                            sharedPreferences.edit()
                                .putString("app_mode", "shuttle")
                                .putString("bus_token", token)
                                .putString("bus_driver_id", driverId)
                                .putString("bus_driver_name", driverName)
                                .putString("vehicle_type_id", "6")
                                .putString("isLogin", "Yes")
                                .putString("driver_id", driverId)
                                .putString("driver_name", driverName)
                                .apply()

                            startActivity(Intent(this@BusOtpVerificationActivity, BusActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                            })
                            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
                            finish()
                        } else {
                            val message = obj.optString("message", "OTP verification failed. Please try again.")
                            showAlert(message)
                        }
                    } else {
                        showAlert("Shuttle login server error. Please try again.")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    showAlert("Unable to verify OTP. Please check your internet connection and retry.")
                }
            }
        }
    }
}
