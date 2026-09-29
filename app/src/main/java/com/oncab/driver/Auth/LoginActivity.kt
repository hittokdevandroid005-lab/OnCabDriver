package com.oncab.driver.Auth

import android.app.ProgressDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.text.method.DigitsKeyListener
import android.view.View
import android.widget.Toast
import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.Network.Urls
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.widget.TextView
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityLoginBinding
import org.json.JSONException
import org.json.JSONObject
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import android.annotation.SuppressLint

class LoginActivity : BaseActivity() {

    private lateinit var binding: ActivityLoginBinding
    private var progressDialog: ProgressDialog? = null

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineLocationGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        
        if (fineLocationGranted) {
            // After foreground location, request background location (Rapido style)
            checkBackgroundLocation()
        } else {
            showAlert("Location permission is mandatory for OnCab drivers to receive rides. Please allow it to continue.")
        }
    }

    @SuppressLint("InlinedApi")
    private fun checkBackgroundLocation() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                // Show specific instruction for background location
                androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("Always Track Location")
                    .setMessage("To receive ride requests even when the app is in background, please select 'Allow all the time' in the next screen.")
                    .setPositiveButton("Settings") { _, _ ->
                        requestBackgroundPermissionLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    }
                    .setCancelable(false)
                    .show()
            } else {
                checkGpsAndProceed()
            }
        } else {
            checkGpsAndProceed()
        }
    }

    private val requestBackgroundPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        checkGpsAndProceed()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)
        progressDialog = ProgressDialog(this)

        if (intent.getBooleanExtra("session_expired", false)) {
            val msg = intent.getStringExtra("session_expired_msg")
                ?: "Your session has expired or was revoked on another device. Please log in again."
            showSessionExpiredDialog(msg)
        }

        // Show message after registration completes and user is redirected here
        if (intent.getBooleanExtra("from_registration", false)) {
            val phonePref = intent.getStringExtra("mobile") ?: getSharedPreferences("loginPref", MODE_PRIVATE).getString("Phone", "")
            if (!phonePref.isNullOrEmpty()) {
                binding.etMobileNumber.setText(phonePref)
            }
            showAlert("Registration successful. Please login using the OTP sent to your mobile number.")
        }

        com.google.firebase.messaging.FirebaseMessaging.getInstance().token
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val tokenStr = task.result
                    getSharedPreferences("loginPref", MODE_PRIVATE).edit()
                        .putString("fcm_token", tokenStr)
                        .putString("device_id", tokenStr)
                        .apply()
                }
            }

        binding.etMobileNumber.requestFocus()
        binding.etMobileNumber.setOnEditorActionListener { _, _, _ -> true }

        // Strictly numeric restriction
        binding.etMobileNumber.inputType = InputType.TYPE_CLASS_NUMBER
        binding.etMobileNumber.keyListener = DigitsKeyListener.getInstance("0123456789")

        updateUiBasedOnType()

        binding.signInBtn.setOnClickListener {
            val phone = binding.etMobileNumber.text.toString().trim()
            if (isValidIndianMobile(phone)) {
                handleLoginWithPermission()
            } else {
                showAlert("Please enter a valid 10-digit Indian mobile number")
            }
        }
    }

    private fun handleLoginWithPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            checkGpsAndProceed()
        } else {
            showRapidoStylePermissionDialog()
        }
    }

    private fun checkGpsAndProceed() {
        val locationRequest = com.google.android.gms.location.LocationRequest.Builder(
            com.google.android.gms.location.Priority.PRIORITY_HIGH_ACCURACY, 1000
        ).build()

        val builder = com.google.android.gms.location.LocationSettingsRequest.Builder()
            .addLocationRequest(locationRequest)
            .setAlwaysShow(true)

        val client = com.google.android.gms.location.LocationServices.getSettingsClient(this)
        val task = client.checkLocationSettings(builder.build())

        task.addOnSuccessListener {
            // GPS is already ON, proceed to login
            showLoading()
            uploadBitmap()
        }

        task.addOnFailureListener { exception ->
            if (exception is com.google.android.gms.common.api.ResolvableApiException) {
                try {
                    // This will show the "Direct" Rapido-style popup to turn on GPS
                    exception.startResolutionForResult(this, 1001)
                } catch (sendEx: android.content.IntentSender.SendIntentException) {
                    // Ignore the error
                }
            } else {
                showAlert("Please turn on GPS/Location to receive rides.")
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1001) {
            if (resultCode == RESULT_OK) {
                // User turned on GPS from the direct popup
                showLoading()
                uploadBitmap()
            } else {
                Toast.makeText(this, "GPS is required to receive rides.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showRapidoStylePermissionDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_message, null)
        val tvTitle = view.findViewById<TextView>(R.id.tvTitle)
        val tvMessage = view.findViewById<TextView>(R.id.tvMessage)
        val btnOk = view.findViewById<MaterialButton>(R.id.btnOk)

        tvTitle.text = "Location Access"
        tvMessage.text = "OnCab needs your location to connect you with nearby passengers and provide accurate ride tracking. This is required even when the app is in use."
        btnOk.text = "ALLOW"

        val dialog = AlertDialog.Builder(this)
            .setView(view)
            .create()

        dialog.setCancelable(false)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        btnOk.setOnClickListener {
            dialog.dismiss()
            requestPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }

        dialog.show()
    }

    private fun isValidIndianMobile(phone: String): Boolean {
        // Indian mobile numbers: 10 digits, starts with 6, 7, 8, or 9
        val regex = "^[6-9]\\d{9}$".toRegex()
        return phone.matches(regex)
    }

    private fun showSessionExpiredDialog(message: String) {
        val view = layoutInflater.inflate(R.layout.dialog_message, null)

        val tvTitle = view.findViewById<TextView>(R.id.tvTitle)
        val tvMessage = view.findViewById<TextView>(R.id.tvMessage)
        val btnOk = view.findViewById<MaterialButton>(R.id.btnOk)

        tvTitle.text = "Session Expired"
        tvMessage.text = message
        btnOk.text = "Sign In Again"

        val dialog = AlertDialog.Builder(this)
            .setView(view)
            .create()

        dialog.setCancelable(false)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        btnOk.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()

        val displayMetrics = resources.displayMetrics
        val width = (displayMetrics.widthPixels * 0.85).toInt()
        dialog.window?.setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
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

        val displayMetrics = resources.displayMetrics
        val width = (displayMetrics.widthPixels * 0.85).toInt()
        dialog.window?.setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun updateUiBasedOnType() {
        val type = intent.getStringExtra("type") ?: "login"
        if (type == "register") {
            binding.textView54.text = "Let's get started."
            binding.textView55.text = "Create an account."
            binding.textView56.text = "Join our community today!"
            binding.signInBtn.text = "Register"
        } else {
            binding.textView54.text = "Let's sign you in."
            binding.textView55.text = "Welcome back."
            binding.textView56.text = "You've been missed!"
            binding.signInBtn.text = "Sign In"
        }
    }

    private fun showLoading() {
        progressDialog?.apply {
            setTitle("OnCab Driver")
            setMessage("Please wait")
            setIcon(R.drawable.adobe_express_file)
            show()
        }
    }

    private fun uploadBitmap() {
        val mobileStr = binding.etMobileNumber.text.toString().trim()
        val tokenStr = getSharedPreferences("loginPref", MODE_PRIVATE).getString("fcm_token", "") ?: ""
        
        val params = mutableMapOf(
            "mobile" to mobileStr,
            "device_id" to tokenStr,
            "fcm_token" to tokenStr
        )

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.getDriverOtp(params)
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    if (response.isSuccessful) {
                        val responseStr = response.body()?.string() ?: ""
                        try {
                            val obj = JSONObject(responseStr)
                            val status = obj.optString("status", "")

                            if (status == "200") {
                                val dataObj = obj.optJSONObject("data")
                                val otp = dataObj?.optString("otp", "") ?: ""
                                val driverId = dataObj?.optString("id", dataObj.optString("driver_id", "")) ?: ""

                                val mobile = binding.etMobileNumber.text.toString().trim()
                                binding.etMobileNumber.setText("")

                                val intent = Intent(this@LoginActivity, OtpVerificationActivity::class.java)
                                intent.putExtra("otp", otp)
                                intent.putExtra("mobile", mobile)
                                intent.putExtra("driver_id", driverId)
                                startActivity(intent)
                                overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)

                            } else {
                                // Frontend-side error handling
                                when (status) {
                                    "404" -> showAlert("Mobile number not registered. Please register as a driver.")
                                    "401" -> showAlert("Unauthorized access. Please try again.")
                                    "400" -> showAlert("Invalid request. Please check your mobile number.")
                                    else -> showAlert("Unable to send OTP. Please try again later.")
                                }
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                            showAlert("Technical error occurred. Please try again.")
                        }
                    } else {
                        when (response.code()) {
                            429 -> showAlert("Too many attempts. Please try again in a few minutes.")
                            500 -> showAlert("Server is temporarily down. Please try again later.")
                            else -> showAlert("Network error. Please check your connection.")
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    showAlert("Check your internet connection and try again.")
                }
            }
        }
    }
}
