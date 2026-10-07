package com.oncab.driver.Auth

import android.app.ProgressDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.text.method.DigitsKeyListener
import android.util.Log
import androidx.lifecycle.lifecycleScope
import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.Network.BusApiClient
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityBusLoginBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

class BusLoginActivity : BaseActivity() {
    private lateinit var binding: ActivityBusLoginBinding
    private var progressDialog: ProgressDialog? = null

    companion object {
        private const val TAG = "BusLoginActivity"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBusLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        progressDialog = ProgressDialog(this)

        binding.etMobileNumber.inputType = InputType.TYPE_CLASS_NUMBER
        binding.etMobileNumber.keyListener = DigitsKeyListener.getInstance("0123456789")

        binding.btnContinue.setOnClickListener {
            val mobile = binding.etMobileNumber.text.toString().trim()
            if (!mobile.matches("^[6-9]\\d{9}$".toRegex())) {
                showAlert("Please enter a valid 10-digit Indian mobile number")
                return@setOnClickListener
            }

            requestOtp(mobile)
        }
    }

    private fun requestOtp(mobile: String) {
        progressDialog?.apply {
            setTitle("OnCab Shuttle")
            setMessage("Sending OTP...")
            setCancelable(false)
            show()
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                Log.d(TAG, "Requesting OTP for mobile: $mobile")
                val response = BusApiClient.apiService.sendLoginOtp(mapOf("mobile" to mobile))
                val rawBody = if (response.isSuccessful) {
                    response.body()?.string() ?: ""
                } else {
                    response.errorBody()?.string() ?: ""
                }

                Log.d(TAG, "Response code: ${response.code()}, body: $rawBody")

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
                            val mobilePref = getSharedPreferences("loginPref", MODE_PRIVATE)
                            mobilePref.edit().putString("bus_phone", mobile).apply()

                            val otpDemo = obj.optJSONObject("data")?.optString("otp_demo", "") ?: ""
                            val intent = Intent(this@BusLoginActivity, BusOtpVerificationActivity::class.java)
                            intent.putExtra("mobile", mobile)
                            intent.putExtra("otp_demo", otpDemo)
                            startActivity(intent)
                            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
                            finish()
                        } else {
                            val message = obj.optString("message", "Unable to send OTP. Please check your credentials and try again.")
                            showAlert(message)
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "JSON Parsing error for body: $rawBody", e)
                        showAlert("Server response error (HTTP ${response.code()}). Please try again later.")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Network or unexpected exception in requestOtp", e)
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    val errorMsg = e.localizedMessage ?: "Unknown network error"
                    showAlert("Network issue: $errorMsg. Please check your connection and retry.")
                }
            }
        }
    }
}
