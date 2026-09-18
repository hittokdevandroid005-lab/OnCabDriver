package com.oncab.driver.ui.registration

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.result.contract.ActivityResultContracts
import android.text.InputType
import android.text.method.DigitsKeyListener
import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.activity.enableEdgeToEdge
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
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.core.content.ContextCompat
import com.oncab.driver.Auth.LoginActivity
import com.oncab.driver.Classes.AppData
import com.oncab.driver.Classes.ImageCompressor
import com.oncab.driver.Classes.RegistrationFlowManager
import com.oncab.driver.Model.CityModel
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityDriverDetailsBinding
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody

class DriverDetailsActivity : BaseActivity() {

    private lateinit var binding: ActivityDriverDetailsBinding
    private var carId: String? = null
    private val cityModels = ArrayList<CityModel>()
    private var cityName: String? = null
    private var cityId: String? = null
    private var filePath: String? = null
    private var photoPath: String? = null
    private var imageFile: File? = null
    private var bitmap: Bitmap? = null
    private var bitmap2: Bitmap? = null
    private var bitmapFront: Bitmap? = null
    private var bitmapBack: Bitmap? = null
    private var currentImageType = 0 // 0: profile, 1: front, 2: back
    private lateinit var sharedPreferences: SharedPreferences
    private var sex: String? = null
    private var progressDialog: ProgressDialog? = null
    private var alertDialog: AlertDialog? = null
    private var builder: AlertDialog.Builder? = null
    private var token: String? = null

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            pickByCamera()
        } else {
            showAlert("Camera permission is required to take photos. Please enable it in settings.")
        }
    }

    private fun checkCameraPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            pickByCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        /*enableEdgeToEdge()*/
        binding = ActivityDriverDetailsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        /* ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
             val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
             v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
             insets
         }*/

        if (savedInstanceState != null) {
            photoPath = savedInstanceState.getString("photoPath")
            ImageCompressor.currentPhotoPath = savedInstanceState.getString("currentPhotoPath")

            photoPath?.let {
                val uri = Uri.parse(it)
                bitmap = ImageCompressor.handleSamplingAndRotation(this, uri)
                binding.profilePicture.setImageBitmap(bitmap)
            }
        }

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val savedPhone = sharedPreferences.getString("Phone", "")
        binding.etMobile.setText("+91 $savedPhone")
        binding.etMobile.inputType = InputType.TYPE_CLASS_PHONE
        binding.etMobile.keyListener = DigitsKeyListener.getInstance("0123456789 +")
        progressDialog = ProgressDialog(this)

        com.google.firebase.messaging.FirebaseMessaging.getInstance().token
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    token = task.result
                    Log.d("token", token ?: "")
                }
            }

        binding.etName.addTextChangedListener(textWatcher)
        binding.etEmail.inputType = android.text.InputType.TYPE_CLASS_TEXT
        binding.etEmail.addTextChangedListener(textWatcher)
        binding.etDlNo.addTextChangedListener(textWatcher)
        binding.etLicenseExpiryDate.addTextChangedListener(textWatcher)
        binding.etReferral.addTextChangedListener(textWatcher)
//        binding.etAddress.addTextChangedListener(textWatcher)

        binding.btnContinue.setOnClickListener {
            if (validateInputs()) {
                bitmap?.let {
                    try {
                        val file = java.io.File(cacheDir, "driver_profile_temp.png")
                        val out = java.io.FileOutputStream(file)
                        it.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                        out.flush()
                        out.close()
                        sharedPreferences.edit().putString("driver_photo_path", file.absolutePath).apply()
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                progressDialog?.apply {
                    setTitle("OnCab Driver")
                    setMessage("Please wait...")
                    setIcon(R.drawable.cab_logo)
                    show()
                }
                uploadBitmap(bitmap, bitmap2)
            }
        }

        binding.radioGrp.setOnCheckedChangeListener { _, checkedId ->
            sex = when (checkedId) {
                R.id.rbMale -> "Male"
                R.id.rbFemale -> "Female"
                R.id.rbOther -> "Other"
                else -> null
            }
            Log.d("DriverDetails", "Selected sex: $sex")
            updateContinueButtonState()
        }

        binding.backBtn.setOnClickListener { onBackPressed() }

        binding.profilePicture.setOnClickListener {
            currentImageType = 0
            openDialog(R.layout.image_picker_popup)
        }

        binding.btnUploadFront.setOnClickListener {
            currentImageType = 1
            openDialog(R.layout.image_picker_popup)
        }

        binding.btnUploadBack.setOnClickListener {
            currentImageType = 2
            openDialog(R.layout.image_picker_popup)
        }

        binding.etLicenseExpiryDate.setOnClickListener { showLicenseExpiryDatePickerDialog() }

        getCity()

        binding.selectCity.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {

            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                if (position == 0) {
                    cityId = null
                    cityName = null
                    updateContinueButtonState()
                    return
                }
                cityName = cityModels[position].name
                cityId = cityModels[position].id
                updateContinueButtonState()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        // Hide DL details for specific vehicle types
        val vehicleTypeId = sharedPreferences.getString("vehicle_type_id", "") ?: ""
        if (vehicleTypeId != "1" && vehicleTypeId != "4") { // Hide for everything except Bike(1) and Car(4)
            binding.llDlDetails.visibility = View.GONE
        }
    }

    private fun updateContinueButtonState() {
        val name = binding.etName.text.toString().trim()
        val email = binding.etEmail.text.toString().trim()
        val dlNo = binding.etDlNo.text.toString().trim()
        val expiryDate = binding.etLicenseExpiryDate.text.toString().trim()

        val vehicleTypeId = sharedPreferences.getString("vehicle_type_id", "") ?: ""
        val isDlRequired = vehicleTypeId == "1" || vehicleTypeId == "4" // Required for Bike(1) and Car(4)

        val dlFilled = if (isDlRequired) {
            dlNo.isNotEmpty() && expiryDate.isNotEmpty() && bitmapFront != null && bitmapBack != null
        } else {
            true
        }

        val isAllFilled = name.isNotEmpty() && email.isNotEmpty() &&
                !cityId.isNullOrEmpty() && bitmap != null &&
                dlFilled && !sex.isNullOrEmpty()

        if (isAllFilled) {
            binding.btnContinue.setBackgroundResource(R.drawable.button_background)
        } else {
            // Keep the same background or set to a disabled state if you have one
            binding.btnContinue.setBackgroundResource(R.drawable.button_background)
        }
    }

    private fun validateInputs(): Boolean {
        val name = binding.etName.text.toString().trim()
        val email = binding.etEmail.text.toString().trim()
        val phone = sharedPreferences.getString("Phone", "")
//        val address = binding.etAddress.text.toString().trim()

        if (name.isEmpty()) {
            binding.etName.error = "Enter full name"
            binding.etName.requestFocus()
            return false
        }
        if (name.length < 3) {
            binding.etName.error = "Name must be at least 3 characters"
            binding.etName.requestFocus()
            return false
        }
        if (email.isEmpty()) {
            binding.etEmail.error = "Enter email address"
            binding.etEmail.requestFocus()
            return false
        }
        if (phone == null || phone.length != 10) {
            showAlert("Invalid phone number")
            return false
        }
//        if (address.isEmpty()) {
//            binding.etAddress.error = "Enter address"
//            binding.etAddress.requestFocus()
//            return false
//        }
//        if (address.length < 5) {
//            binding.etAddress.error = "Address too short"
//            binding.etAddress.requestFocus()
//            return false
//        }
        if (sex.isNullOrEmpty()) {
            showAlert("Select gender")
            return false
        }
        if (cityId.isNullOrEmpty()) {
            showAlert("Select city")
            return false
        }
        if (bitmap == null) {
            showAlert("Upload profile picture")
            return false
        }

        val vehicleTypeId = sharedPreferences.getString("vehicle_type_id", "") ?: ""
        val isDlRequired = vehicleTypeId == "1" || vehicleTypeId == "4" // Required for Bike(1) and Car(4)

        if (isDlRequired) {
            if (binding.etDlNo.text.toString().trim().isEmpty()) {
                binding.etDlNo.error = "Enter DL Number"
                binding.etDlNo.requestFocus()
                return false
            }

            val expiryDateText = binding.etLicenseExpiryDate.text.toString().trim()
            if (expiryDateText.isEmpty()) {
                showAlert("Please select your License Expiry Date")
                return false
            }

            if (bitmapFront == null) {
                showAlert("Upload license front photo")
                return false
            }
            if (bitmapBack == null) {
                showAlert("Upload license back photo")
                return false
            }
        }
        return true
    }

    private fun showLicenseExpiryDatePickerDialog() {
        val calendar = Calendar.getInstance()
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH)
        val day = calendar.get(Calendar.DAY_OF_MONTH)

        val datePickerDialog = android.app.DatePickerDialog(this, {
                _, selectedYear, selectedMonth, selectedDayOfMonth ->
            val selectedDate = Calendar.getInstance()
            selectedDate.set(selectedYear, selectedMonth, selectedDayOfMonth)

            val dateFormat = SimpleDateFormat("dd-MM-yyyy", Locale.US)
            val dateString = dateFormat.format(selectedDate.time)
            binding.etLicenseExpiryDate.setText(dateString)

            // Explicitly trigger validation check
            updateContinueButtonState()
        }, year, month, day)

        datePickerDialog.datePicker.minDate = System.currentTimeMillis()
        datePickerDialog.show()
    }

    private fun openDialog(layoutResId: Int) {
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
            checkCameraPermission()
            alertDialog?.dismiss()
        }
        gallery.setOnClickListener {
            pickFromGallery()
            alertDialog?.dismiss()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("photoPath", photoPath)
        outState.putString("currentPhotoPath", ImageCompressor.currentPhotoPath)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        ImageCompressor.currentPhotoPath = savedInstanceState.getString("currentPhotoPath")
    }

    private fun pickByCamera() {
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
            startActivityForResult(intent, CAMERA_IMAGE_REQUEST)
        }
    }

    private fun pickFromGallery() {
        val intent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        startActivityForResult(intent, PICK_IMAGE_REQUEST)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode == RESULT_OK) {
            when (requestCode) {
                PICK_IMAGE_REQUEST -> {
                    data?.data?.let { uri ->
                        val selectedBitmap = ImageCompressor.handleSamplingAndRotation(this, uri)
                        handleImageResult(selectedBitmap, uri.toString())
                    }
                }
                CAMERA_IMAGE_REQUEST -> {
                    ImageCompressor.currentPhotoPath?.let { path ->
                        val file = File(path)
                        if (file.exists() && file.length() > 0) {
                            val photoURI = ImageCompressor.getUriForFile(this, file)
                            val selectedBitmap = ImageCompressor.handleSamplingAndRotation(this, photoURI)
                            handleImageResult(selectedBitmap, photoURI.toString())
                        } else {
                            showAlert("Camera capture failed.")
                        }
                    }
                }
            }
        }
    }

    private fun handleImageResult(selectedBitmap: Bitmap?, path: String) {
        when (currentImageType) {
            0 -> {
                bitmap = selectedBitmap
                photoPath = path
                binding.profilePicture.setImageBitmap(bitmap)
            }
            1 -> {
                bitmapFront = selectedBitmap
                binding.ivLicenseFront.setImageBitmap(bitmapFront)
                binding.plusFront.visibility = View.GONE
            }
            2 -> {
                bitmapBack = selectedBitmap
                binding.ivLicenseBack.setImageBitmap(bitmapBack)
                binding.plusBack.visibility = View.GONE
            }
        }
        updateContinueButtonState()
    }

    private fun uploadBitmap(bitmap: Bitmap?, bitmap2: Bitmap?) {
        val builder = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)
        val time = System.currentTimeMillis().toString()

        bitmap?.let {
            val bytes = ImageCompressor.compressBitmap(it)
            builder.addFormDataPart("photo", "$time.jpg", bytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))
        }

        bitmapFront?.let {
            val bytes = ImageCompressor.compressBitmap(it)
            builder.addFormDataPart("driving_licence_img", "${time}_front.jpg", bytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))
        }

        bitmapBack?.let {
            val bytes = ImageCompressor.compressBitmap(it)
            builder.addFormDataPart("driving_licence_back_img", "${time}_back.jpg", bytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))
        }

        builder.addFormDataPart("name", binding.etName.text.toString())
        builder.addFormDataPart("email", binding.etEmail.text.toString())
        builder.addFormDataPart("mobile", sharedPreferences.getString("Phone", "") ?: "")
        builder.addFormDataPart("zone", cityId ?: "1")
        builder.addFormDataPart("sex", sex ?: "")
        builder.addFormDataPart("driver_type_id", sharedPreferences.getString("driver_type_id", "") ?: "")
        builder.addFormDataPart("vehicle_type_id", sharedPreferences.getString("vehicle_type_id", "") ?: "")
        builder.addFormDataPart("car_type_id", sharedPreferences.getString("car_type_id", "") ?: "")

        // Ensure FCM token is available with reliable fallback chain
        val fcmToken = when {
            !token.isNullOrEmpty() && token != "token_error" -> token!!
            else -> sharedPreferences.getString("fcm_token", "")?.takeIf { it.isNotEmpty() && it != "token_error" } ?: "token_error"
        }
        builder.addFormDataPart("device_id", fcmToken)
        builder.addFormDataPart("fcm_token", fcmToken)
        Log.e("DRIVER_SIGNUP_REQUEST", "device_id=$fcmToken, fcm_token=$fcmToken, mobile=${sharedPreferences.getString("Phone", "")}")

        builder.addFormDataPart("driving_licence", binding.etDlNo.text.toString().trim())
        builder.addFormDataPart("licence_expiry_date", binding.etLicenseExpiryDate.text.toString().trim())

        val referral = binding.etReferral.text.toString().trim()
        if (referral.isNotEmpty()) {
            builder.addFormDataPart("referral", referral)
        }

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
                            Log.d("SIGNUP_RESPONSE", responseStr)
                            Log.e("DRIVER_SIGNUP_RESPONSE", "Response: $responseStr")
                            val obj = JSONObject(responseStr)
                            val status = obj.optString("status", "")

                            if (status == "200") {
                                val dataObj = obj.optJSONObject("data")
                                val driverId = dataObj?.optString("driver_id", "") ?: ""
                                val carId = dataObj?.optString("car_id", "") ?: dataObj?.optString("vehicle_id", "") ?: ""
                                if (driverId.isNotEmpty()) {
                                    sharedPreferences.edit().apply {
                                        putString("driver_id", driverId)
                                        putString("driver_name", binding.etName.text.toString().trim())
                                        putString("driver_email", binding.etEmail.text.toString().trim())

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

//                                        putString("driver_address", binding.etAddress.text.toString().trim())
                                        if (carId.isNotEmpty()) {
                                            putString("car_id", carId)
                                            putString("vehicle_id", carId)
                                        }
                                        apply()
                                    }
                                    AppData.ownerId = driverId
                                    val nextIntent = RegistrationFlowManager.getNextActivity(this@DriverDetailsActivity)
                                    if (nextIntent != null) {
                                        startActivity(nextIntent)
                                    } else {
                                        openRegistrationCompleteDialog(R.layout.registration_complete_popup)
                                    }
                                } else {
                                    showAlert("Server configuration error. Please try again.")
                                }
                            } else {
                                // Frontend-side error handling
                                when (status) {
                                    "400" -> showAlert("Invalid details. Please check your information.")
                                    "409" -> showAlert("Mobile or Email already registered.")
                                    else -> showAlert("Registration failed. Please try again.")
                                }
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                            showAlert("Unable to process registration data. Please retry.")
                        }
                    } else {
                        when (response.code()) {
                            413 -> showAlert("Images are too large. Please upload smaller photos.")
                            500 -> showAlert("Server error. Please try again later.")
                            else -> showAlert("Network connection failed.")
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    showAlert("Internet connection issue. Please check your data.")
                }
            }
        }
    }

    private val textWatcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            updateContinueButtonState()
        }
        override fun afterTextChanged(editable: Editable?) {}
    }

    private fun getCity() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driver_zone, emptyMap())
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val obj = JSONObject(response.body()?.string() ?: "")
                            if (obj.getString("status") == "200") {
                                val jsonArray = obj.getJSONArray("data")
                                cityModels.clear()

                                cityModels.add(CityModel("", "Select Your City") )

                                for (i in 0 until jsonArray.length()) {
                                    val innerObj = jsonArray.getJSONObject(i)

                                    cityModels.add(CityModel(innerObj.getString("id"), innerObj.getString("name"))
                                    )
                                }
                                val adapter = ArrayAdapter(this@DriverDetailsActivity, android.R.layout.simple_spinner_item,cityModels)
                                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)

                                binding.selectCity.adapter = adapter
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun getFileDataFromDrawable(bitmap: Bitmap): ByteArray {
        val bos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 80, bos)
        return bos.toByteArray()
    }

    private fun openRegistrationCompleteDialog(layout: Int) {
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
            startActivity(Intent(applicationContext, LoginActivity::class.java))
            finish()
            alertDialog?.dismiss()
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

    companion object {
        private const val PICK_IMAGE_REQUEST = 101
        private const val CAMERA_IMAGE_REQUEST = 102
    }
}
