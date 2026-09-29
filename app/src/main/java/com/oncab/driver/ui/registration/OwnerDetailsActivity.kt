package com.oncab.driver.ui.registration

import android.text.InputType
import android.text.method.DigitsKeyListener
import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.core.content.ContextCompat
import com.oncab.driver.Auth.LoginActivity
import com.oncab.driver.Classes.ImageCompressor
import com.oncab.driver.Model.CityModel
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityOwnerDetailsBinding
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.oncab.driver.Classes.FacebookAnalyticsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody

class OwnerDetailsActivity : BaseActivity() {

    private lateinit var binding: ActivityOwnerDetailsBinding
    private var filePath: String? = null
    private var authorizedLetterBitmap: Bitmap? = null
    private var bitmap: Bitmap? = null
    private var progressDialog: ProgressDialog? = null
    private lateinit var sharedPreferences: SharedPreferences
    private var alertDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOwnerDetailsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (savedInstanceState != null) {
            ImageCompressor.currentPhotoPath = savedInstanceState.getString("currentPhotoPath")
        }

        progressDialog = ProgressDialog(this)

        binding.etMobile.inputType = InputType.TYPE_CLASS_NUMBER
        binding.etMobile.keyListener = DigitsKeyListener.getInstance("0123456789")
        binding.etEmail.inputType = InputType.TYPE_CLASS_TEXT

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)

        binding.etName.addTextChangedListener(textWatcher)
        binding.etEmail.addTextChangedListener(textWatcher)
        binding.etMobile.addTextChangedListener(textWatcher)
        binding.etAddress.addTextChangedListener(textWatcher)

        // Ensure fields are always editable by default
        setFieldsEnabled(true)

        binding.profilePicture.setOnClickListener {
            openDialog(R.layout.camera_gallery_popup, CAMERA_IMAGE_REQUEST, PICK_IMAGE_REQUEST)
        }

        binding.llAuthorizedLetter.setOnClickListener {
            openDialog(R.layout.camera_gallery_popup, AUTHORIZED_LETTER_CAMERA_IMAGE_REQUEST, AUTHORIZED_LETTER_PICK_IMAGE_REQUEST)
        }

        binding.rgOwnerType.setOnCheckedChangeListener { _, checkedId ->
            if (checkedId == R.id.rbMyself) {
                // Prefill from SharedPreferences but keep enabled so user can edit or fill if data is missing
                val ownName = sharedPreferences.getString("driver_name", "") ?: ""
                val ownEmail = sharedPreferences.getString("driver_email", "") ?: ""
                val ownPhone = sharedPreferences.getString("Phone", "") ?: ""
                val ownAddress = sharedPreferences.getString("driver_address", "") ?: ""

                binding.etName.setText(ownName)
                binding.etEmail.setText(ownEmail)
                binding.etMobile.setText(ownPhone)
                binding.etAddress.setText(ownAddress)

                // Allow user to fill/edit data even if Myself is selected
                setFieldsEnabled(true)

                binding.tvAuthorizedLetter.visibility = View.GONE
                binding.llAuthorizedLetter.visibility = View.GONE

                val photoPath = sharedPreferences.getString("driver_photo_path", "")
                if (!photoPath.isNullOrEmpty()) {
                    try {
                        val file = File(photoPath)
                        if (file.exists()) {
                            bitmap = android.graphics.BitmapFactory.decodeFile(file.absolutePath)
                            binding.profilePicture.setImageBitmap(bitmap)
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            } else if (checkedId == R.id.rbOther) {
                // Clear fields for manual entry
                binding.etName.setText("")
                binding.etEmail.setText("")
                binding.etMobile.setText("")
                binding.etAddress.setText("")

                setFieldsEnabled(true)

                binding.profilePicture.setImageResource(R.drawable.driver)
                bitmap = null

                binding.tvAuthorizedLetter.visibility = View.VISIBLE
                binding.llAuthorizedLetter.visibility = View.VISIBLE
            }
        }

        // Default selection to Myself and trigger pre-fill logic
        binding.rbMyself.isChecked = true

        binding.btnContinue.setOnClickListener {
            val name = binding.etName.text.toString().trim()
            val email = binding.etEmail.text.toString().trim()
            val phone = binding.etMobile.text.toString().trim()
            val address = binding.etAddress.text.toString().trim()

            // Email address not empty fill required but validation not required
            if (name.isEmpty() || email.isEmpty() || phone.isEmpty() || address.isEmpty()) {
                showAlert("Please fill all details")
                return@setOnClickListener
            }

            if (binding.rbOther.isChecked && authorizedLetterBitmap == null) {
                showAlert("Please upload Authorized Letter")
                return@setOnClickListener
            }

            // Save text inputs to SharedPreferences (using consistent keys)
            sharedPreferences.edit().apply {
                putString("driver_name", name)
                putString("driver_email", email)
                putString("Phone", phone)
                putString("driver_address", address)
                apply()
            }

            progressDialog?.apply {
                setTitle("onCab Driver")
                setMessage("Please wait")
                setIcon(R.drawable.cab_logo)
                show()
            }
            uploadData()
        }

        binding.backBtn.setOnClickListener {
            onBackPressed()
        }
    }

    private fun setFieldsEnabled(enabled: Boolean) {
        binding.etName.isEnabled = enabled
        binding.etEmail.isEnabled = enabled
        binding.etMobile.isEnabled = enabled
        binding.etAddress.isEnabled = enabled

        binding.etName.isFocusable = enabled
        binding.etName.isFocusableInTouchMode = enabled
        binding.etEmail.isFocusable = enabled
        binding.etEmail.isFocusableInTouchMode = enabled
        binding.etMobile.isFocusable = enabled
        binding.etMobile.isFocusableInTouchMode = enabled
        binding.etAddress.isFocusable = enabled
        binding.etAddress.isFocusableInTouchMode = enabled
    }

    private val textWatcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            updateContinueButtonState()
        }
        override fun afterTextChanged(editable: Editable?) {}
    }

    private fun updateContinueButtonState() {
        val name = binding.etName.text.toString().trim()
        val email = binding.etEmail.text.toString().trim()
        val phone = binding.etMobile.text.toString().trim()
        val address = binding.etAddress.text.toString().trim()

        if (name.isNotEmpty() && email.isNotEmpty() && phone.isNotEmpty() && address.isNotEmpty()) {
            binding.btnContinue.setBackground(ContextCompat.getDrawable(this@OwnerDetailsActivity, R.drawable.button_background))
        } else {
            binding.btnContinue.setBackground(ContextCompat.getDrawable(this@OwnerDetailsActivity, R.drawable.btn_bg_grey))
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

        // Set the width to 85% of the screen width to provide space on sides
        val displayMetrics = resources.displayMetrics
        val width = (displayMetrics.widthPixels * 0.85).toInt()
        dialog.window?.setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    private fun openDialog(layoutResId: Int, cameraRequestCode: Int, galleryRequestCode: Int) {
        val layoutView = layoutInflater.inflate(layoutResId, null)
        val camera = layoutView.findViewById<AppCompatButton>(R.id.camera)
        val gallery = layoutView.findViewById<AppCompatButton>(R.id.gallery)

        alertDialog = AlertDialog.Builder(this).apply {
            setView(layoutView)
        }.create().apply {
            window?.attributes?.windowAnimations = R.style.DialogAnimation
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setCanceledOnTouchOutside(false)
            show()
        }

        camera.setOnClickListener {
            pickByCamera(cameraRequestCode)
            alertDialog?.dismiss()
        }

        gallery.setOnClickListener {
            pickFromGallery(galleryRequestCode)
            alertDialog?.dismiss()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("currentPhotoPath", ImageCompressor.currentPhotoPath)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        ImageCompressor.currentPhotoPath = savedInstanceState.getString("currentPhotoPath")
    }

    private fun pickByCamera(requestCode: Int) {
        val photoFile: File? = try {
            ImageCompressor.createImageFile(this)
        } catch (ex: IOException) {
            null
        }
        photoFile?.also {
            val photoURI: Uri = ImageCompressor.getUriForFile(this, it)
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, photoURI)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            startActivityForResult(intent, requestCode)
        }
    }

    private fun pickFromGallery(requestCode: Int) {
        val intent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        startActivityForResult(intent, requestCode)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode == RESULT_OK) {
            when (requestCode) {
                PICK_IMAGE_REQUEST -> {
                    data?.data?.let { uri ->
                        val path = getPath(uri)
                        if (path != null) {
                            try {
                                startDialog(R.layout.file_uploaded_popup)
                                bitmap = ImageCompressor.handleSamplingAndRotation(this, uri)
                                binding.profilePicture.setImageBitmap(bitmap)
                                updateContinueButtonState()
                                sharedPreferences.edit().putString("driver_photo_path", path).apply()
                            } catch (e: IOException) {
                                e.printStackTrace()
                            }
                        }
                    }
                }
                CAMERA_IMAGE_REQUEST -> {
                    ImageCompressor.currentPhotoPath?.let { path ->
                        val file = File(path)
                        if (file.exists() && file.length() > 0) {
                            val photoURI = ImageCompressor.getUriForFile(this, file)
                            bitmap = ImageCompressor.handleSamplingAndRotation(this, photoURI)
                            binding.profilePicture.setImageBitmap(bitmap)
                            updateContinueButtonState()
                            sharedPreferences.edit().putString("driver_photo_path", path).apply()
                        }
                    }
                }
                AUTHORIZED_LETTER_PICK_IMAGE_REQUEST -> {
                    data?.data?.let { uri ->
                        val fileName = getPath(uri)?.substringAfterLast('/') ?: "Unknown File"
                        binding.tvAuthorizedLetterFileName.text = fileName
                        try {
                            authorizedLetterBitmap = ImageCompressor.handleSamplingAndRotation(this, uri)
                        } catch (e: IOException) {
                            e.printStackTrace()
                        }
                    }
                }
                AUTHORIZED_LETTER_CAMERA_IMAGE_REQUEST -> {
                    ImageCompressor.currentPhotoPath?.let { path ->
                        val file = File(path)
                        if (file.exists() && file.length() > 0) {
                            val photoURI = ImageCompressor.getUriForFile(this, file)
                            authorizedLetterBitmap = ImageCompressor.handleSamplingAndRotation(this, photoURI)
                            binding.tvAuthorizedLetterFileName.text = "Authorized_Letter_Photo.jpg"
                        }
                    }
                }
            }
        }
    }

    private fun startDialog(layout: Int) {
        val layoutView = layoutInflater.inflate(layout, null)
        val okBtn = layoutView.findViewById<AppCompatButton>(R.id.ok)

        val dialog = AlertDialog.Builder(this).apply {
            setView(layoutView)
        }.create().apply {
            window?.attributes?.windowAnimations = R.style.DialogAnimation
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setCanceledOnTouchOutside(false)
            show()
        }
        okBtn.setOnClickListener { dialog.dismiss() }
    }

    private fun getPath(contentUri: Uri): String? {
        val proj = arrayOf(MediaStore.Images.Media.DATA)
        val cursor = contentResolver.query(contentUri, proj, null, null, null)
        return cursor?.use {
            if (it.moveToFirst()) {
                val columnIndex = it.getColumnIndexOrThrow(MediaStore.Images.Media.DATA)
                it.getString(columnIndex)
            } else null
        }
    }

    private fun uploadData() {
        val builder = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)
        val time = System.currentTimeMillis().toString()

        bitmap?.let {
            val bytes = ImageCompressor.compressBitmap(it)
            builder.addFormDataPart("profile_image", "$time.jpg", bytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))
        }
        authorizedLetterBitmap?.let {
            val bytes = ImageCompressor.compressBitmap(it)
            builder.addFormDataPart("authorized_letter", "${time}_letter.jpg", bytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))
        }

        builder.addFormDataPart("owner_name", binding.etName.text.toString().trim())
        builder.addFormDataPart("owner_email", binding.etEmail.text.toString().trim())
        builder.addFormDataPart("driver_id", sharedPreferences.getString("driver_id", "") ?: "")
        builder.addFormDataPart("owner_mobile", binding.etMobile.text.toString().trim())
        builder.addFormDataPart("owner_address", binding.etAddress.text.toString().trim())
        
        // Ensure backend sets user as driver and customer (Single Account Logic)
        builder.addFormDataPart("is_driver", "1")
        builder.addFormDataPart("is_customer", "1")

        val requestBody = builder.build()

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postMultipart(Urls.driversignup, requestBody)
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    if (response.isSuccessful) {
                        try {
                            val responseStr = response.body()?.string() ?: ""
                            val obj = JSONObject(responseStr)
                            val status = obj.optString("status", "")

                            if (status == "200") {
                                val dataObj = obj.optJSONObject("data")
                                sharedPreferences.edit().apply {
                                    val driverUserId = dataObj?.optString("driver_user_id", "") ?: ""
                                    if (driverUserId.isNotEmpty()) {
                                        putString("driver_user_id", driverUserId)
                                    }

                                    val userId = dataObj?.optString("user_id", obj.optString("user_id", "")) ?: ""
                                    if (userId.isNotEmpty()) {
                                        putString("user_id", userId)
                                    }

                                    // Save customer/driver flags
                                    if (dataObj?.has("is_customer") == true) {
                                        putString("is_customer", dataObj.optString("is_customer"))
                                    }
                                    if (dataObj?.has("is_driver") == true) {
                                        putString("is_driver", dataObj.optString("is_driver"))
                                    }
                                    apply()
                                }
                                
                                val driverId = dataObj?.optString("driver_id", "") ?: sharedPreferences.getString("driver_id", "") ?: ""
                                val prefsManager = com.oncab.driver.Classes.PrefsManager(this@OwnerDetailsActivity)
                                val sessionManager = com.oncab.driver.Classes.SessionManager(this@OwnerDetailsActivity)

                                // After registration, require the driver to login again for session creation
                                // (This preserves the server-side login/OTP verification flow.)
                                if (driverId.isNotEmpty()) {
                                    prefsManager.driverId = driverId
                                    // Do NOT mark isLogin = true and do NOT create a local session here.
                                    // Server-side login should be performed next.
                                    fetchReferralCodeSilently(driverId)
                                }

                                // Clear pending registration activity as registration is complete!
                                prefsManager.remove("pending_registration_activity")
                                sharedPreferences.edit().remove("pending_registration_activity").commit()

                                openRegistrationCompleteDialog(R.layout.registration_complete_popup)
                            } else {
                                // Frontend-side error handling
                                when (status) {
                                    "400" -> showAlert("Validation failed. Please check your inputs.")
                                    "401" -> showAlert("Session expired. Please log in again.")
                                    else -> showAlert("Upload failed. Please check your internet and try again.")
                                }
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                            showAlert("Technical issue occurred while processing data.")
                        }
                    } else {
                        when (response.code()) {
                            413 -> showAlert("Profile image is too large.")
                            500 -> showAlert("Server is experiencing issues. Please try again later.")
                            else -> showAlert("Unable to connect to server.")
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    showAlert("Internet connectivity problem. Please check your data.")
                }
            }
        }
    }

    private fun fetchReferralCodeSilently(driverId: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.getDriverReferralQr(driverId)
                if (response.isSuccessful) {
                    val responseStr = response.body()?.string() ?: ""
                    val obj = JSONObject(responseStr)
                    if (obj.optString("status") == "200") {
                        val data = obj.optJSONObject("data")
                        val code = data?.optString("code", "") ?: ""
                        val qrUrl = data?.optString("qrcode", "") ?: ""
                        val bannerUrl = data?.optString("referral_banner", "") ?: ""

                        sharedPreferences.edit().apply {
                            putString("referral_code", code)
                            putString("referralId", code)
                            putString("referral_qr_url", qrUrl)
                            putString("referral_banner_url", bannerUrl)
                            apply()
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun openRegistrationCompleteDialog(layout: Int) {
        // Log Facebook Complete Registration Event
        FacebookAnalyticsHelper.logCompleteRegistration(this, "In-App Form")

        val layoutView = layoutInflater.inflate(layout, null)
        val okBtn = layoutView.findViewById<AppCompatButton>(R.id.okBtn2)

        alertDialog = AlertDialog.Builder(this).apply {
            setView(layoutView)
        }.create().apply {
            setCanceledOnTouchOutside(false)
            window?.attributes?.windowAnimations = R.style.DialogAnimation
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            show()
        }

        okBtn.setOnClickListener {
            // Redirect to Login so the driver can authenticate (OTP) and obtain a real server session
            val phone = sharedPreferences.getString("Phone", "") ?: ""
            val intent = Intent(this, com.oncab.driver.Auth.LoginActivity::class.java).apply {
                putExtra("mobile", phone)
                putExtra("from_registration", true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            finish()
            alertDialog?.dismiss()
        }
    }

    companion object {
        private const val PICK_IMAGE_REQUEST = 101
        private const val CAMERA_IMAGE_REQUEST = 102
        private const val AUTHORIZED_LETTER_PICK_IMAGE_REQUEST = 103
        private const val AUTHORIZED_LETTER_CAMERA_IMAGE_REQUEST = 104
    }
}
