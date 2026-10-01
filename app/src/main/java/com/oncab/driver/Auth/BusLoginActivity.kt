package com.oncab.driver.Auth

import android.app.ProgressDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.text.method.DigitsKeyListener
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
                val response = BusApiClient.apiService.sendLoginOtp(mapOf("mobile" to mobile))
                val body = if (response.isSuccessful) response.body()?.string() ?: "" else response.errorBody()?.string() ?: ""

                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    if (response.isSuccessful) {
                        val obj = JSONObject(body)
                        val status = obj.optString("status", "")
                        if (status == "200") {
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
                            val message = obj.optString("message", "Unable to send OTP. Please try again.")
                            showAlert(message)
                        }
                    } else {
                        showAlert("Unable to reach the shuttle server. Please try again.")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    showAlert("Network issue. Please check your internet connection and retry.")
                }
            }
        }
    }
}
