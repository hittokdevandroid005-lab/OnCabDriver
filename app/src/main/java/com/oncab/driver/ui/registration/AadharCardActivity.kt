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

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.ProgressDialog
import android.content.Intent
import com.oncab.driver.Auth.LoginActivity
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.oncab.driver.Classes.AadhaarValidator
import com.oncab.driver.Classes.ImageCompressor
import com.oncab.driver.Classes.RegistrationFlowManager
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityAadharCardBinding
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

class AadharCardActivity : BaseActivity() {

    private lateinit var binding: ActivityAadharCardBinding
    private lateinit var sharedPreferences: SharedPreferences
    private var progressDialog: ProgressDialog? = null
    private var bitmap: Bitmap? = null
    private var bitmap1: Bitmap? = null
    private var isFront = true
    private var frontPath: String? = null
    private var backPath: String? = null
    private var alertDialog: AlertDialog? = null
    private var dialogBuilder: AlertDialog.Builder? = null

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
//        enableEdgeToEdge()
        binding = ActivityAadharCardBinding.inflate(layoutInflater)
        setContentView(binding.root)
//        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
//            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
//            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
//            insets
//        }

        if (savedInstanceState != null) {
            isFront = savedInstanceState.getBoolean("isFront")
            frontPath = savedInstanceState.getString("frontPath")
            backPath = savedInstanceState.getString("backPath")
            ImageCompressor.currentPhotoPath = savedInstanceState.getString("currentPhotoPath")

            restoreBitmaps()
        }

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        progressDialog = ProgressDialog(this)

        binding.cardAadhaarFront.setOnClickListener {
            isFront = true
            openDialog(R.layout.image_picker_popup)
        }

        binding.cardAadhaarBack.setOnClickListener {
            isFront = false
            openDialog(R.layout.image_picker_popup)
        }

        binding.etAadha.inputType = InputType.TYPE_CLASS_NUMBER
        binding.etAadha.keyListener = DigitsKeyListener.getInstance("0123456789")

        binding.etAadha.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                binding.etAadha.hint = ""
            } else {
                binding.etAadha.hint = "Enter Aadhar Number (9878 9897 6576)"
            }
        }

        binding.etBirthDate.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                binding.etBirthDate.hint = ""
            } else {
                binding.etBirthDate.hint = "Select Birth Date (DD-MM-YYYY)"
            }
        }

        binding.nextFab.setOnClickListener {
            if (validateInputs()) {
                progressDialog?.apply {
                    setTitle("onCab Driver")
                    setMessage("Uploading...")
                    show()
                }
                uploadData()
            }
        }

        // Handle previousFab for back navigation
        binding.previousFab.setOnClickListener {
            onBackPressed()
        }

        binding.etBirthDate.setOnClickListener { showDatePickerDialog() }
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

    private fun restoreBitmaps() {
        frontPath?.let {
            val uri = Uri.parse(it)
            bitmap = ImageCompressor.handleSamplingAndRotation(this, uri)
            binding.imgAadhaarFront.setImageBitmap(bitmap)
            binding.cardFront.visibility = View.GONE
        }
        backPath?.let {
            val uri = Uri.parse(it)
            bitmap1 = ImageCompressor.handleSamplingAndRotation(this, uri)
            binding.imgAadhaarBack.setImageBitmap(bitmap1)
            binding.cardBack.visibility = View.GONE
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("isFront", isFront)
        outState.putString("frontPath", frontPath)
        outState.putString("backPath", backPath)
        outState.putString("currentPhotoPath", ImageCompressor.currentPhotoPath)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        isFront = savedInstanceState.getBoolean("isFront")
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
        if (resultCode != RESULT_OK) return

        try {
            when (requestCode) {
                PICK_IMAGE_REQUEST, PICK_IMAGE_REQUEST1 -> {
                    data?.data?.let { uri ->
                        if (isFront) frontPath = uri.toString() else backPath = uri.toString()
                        startDialog(R.layout.file_uploaded_popup)
                        val selectedBitmap = ImageCompressor.handleSamplingAndRotation(this, uri)
                        selectedBitmap?.let { handleImageResult(it) }
                    }
                }
                CAMERA_IMAGE_REQUEST -> {
                    startDialog(R.layout.file_uploaded_popup)
                    ImageCompressor.currentPhotoPath?.let { path ->
                        val file = File(path)
                        if (file.exists() && file.length() > 0) {
                            val photoURI = ImageCompressor.getUriForFile(this, file)
                            if (isFront) frontPath = photoURI.toString() else backPath = photoURI.toString()
                            val capturedBitmap = ImageCompressor.handleSamplingAndRotation(this, photoURI)
                            capturedBitmap?.let { handleImageResult(it) }
                        } else {
                            showAlert("Camera capture failed. Please try again.")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun startDialog(layout: Int) {
        dialogBuilder = AlertDialog.Builder(this)
        val layoutView = layoutInflater.inflate(layout, null)
        dialogBuilder!!.setView(layoutView)
        val compatButton = layoutView.findViewById<AppCompatButton>(R.id.ok)
        compatButton.setOnClickListener {
            alertDialog?.dismiss()
        }
        alertDialog = dialogBuilder!!.create()
        alertDialog!!.window!!.attributes.windowAnimations = R.style.DialogAnimation
        alertDialog!!.window!!.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        alertDialog!!.setCanceledOnTouchOutside(false)
        alertDialog!!.show()
    }

    private fun handleImageResult(selectedBitmap: Bitmap) {
        if (isFront) {
            bitmap = selectedBitmap
            binding.imgAadhaarFront.apply {
                setImageBitmap(bitmap)
                alpha = 0f
                animate().alpha(1f).duration = 300
            }
            binding.cardFront.visibility = View.GONE
        } else {
            bitmap1 = selectedBitmap
            binding.imgAadhaarBack.apply {
                setImageBitmap(bitmap1)
                alpha = 0f
                animate().alpha(1f).duration = 300
            }
            binding.cardBack.visibility = View.GONE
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

    private fun validateInputs(): Boolean {
        val aadhaar = binding.etAadha.text.toString().trim()

        if (aadhaar.isEmpty()) {
            binding.etAadha.error = "Enter Aadhaar number"
            binding.etAadha.requestFocus()
            return false
        }

        if (!AadhaarValidator.isValidAadhaar(aadhaar)) {
            binding.etAadha.error = "Enter valid 12-digit Aadhaar"
            binding.etAadha.requestFocus()
            return false
        }

        if (bitmap == null) {
            showAlert("Please upload the front image of your Aadhaar card to proceed.")
            return false
        }

        if (bitmap1 == null) {
            showAlert("Please upload the back image of your Aadhaar card to proceed.")
            return false
        }

        val birthDate = binding.etBirthDate.text.toString().trim()
        if (birthDate.isEmpty()) {
            binding.etBirthDate.error = "Select Birth Date"
            binding.etBirthDate.requestFocus()
            return false
        }

        binding.etAadha.error = null
        binding.etBirthDate.error = null
        return true
    }

    private fun showDatePickerDialog() {
        val calendar = Calendar.getInstance()
        val currentYear = calendar.get(Calendar.YEAR)
        val currentMonth = calendar.get(Calendar.MONTH)
        val currentDay = calendar.get(Calendar.DAY_OF_MONTH)

        val datePickerDialog = DatePickerDialog(this, { _, selectedYear, selectedMonth, selectedDayOfMonth ->
            val selectedDate = Calendar.getInstance().apply {
                set(selectedYear, selectedMonth, selectedDayOfMonth)
            }
            val eighteenYearsAgo = Calendar.getInstance().apply {
                add(Calendar.YEAR, -18)
            }
            if (selectedDate.after(eighteenYearsAgo)) {
                showAgeRestrictionDialog()
                binding.etBirthDate.setText("")
            } else {
                val dateFormat = SimpleDateFormat("dd-MM-yyyy", Locale.US)
                binding.etBirthDate.setText(dateFormat.format(selectedDate.time))
            }

        }, currentYear, currentMonth, currentDay)

        datePickerDialog.datePicker.maxDate = System.currentTimeMillis()
        datePickerDialog.show()
    }

    private fun showAgeRestrictionDialog() {
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Eligibility Check")
        builder.setMessage("Sorry, you must be 18 years or older to register as an OnCab Driver.")
        builder.setIcon(R.drawable.warning)

        builder.setPositiveButton("OK") { dialog, _ ->
            dialog.dismiss()
        }

        val dialog = builder.create()
        dialog.setCanceledOnTouchOutside(false) // Prevents closing by clicking outside
        dialog.show()
    }

    private fun uploadData() {
        val builder = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)
        val time = System.currentTimeMillis().toString()
        bitmap?.let {
            val bytes = ImageCompressor.compressBitmap(it)
            builder.addFormDataPart("aadhar_img", "$time.jpg", bytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))
        }
        bitmap1?.let {
            val bytes = ImageCompressor.compressBitmap(it)
            builder.addFormDataPart("aadhar_back_img", "${time}_back.jpg", bytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))
        }

        builder.addFormDataPart("driver_id", sharedPreferences.getString("driver_id", "") ?: "")
        builder.addFormDataPart("birth_day", binding.etBirthDate.text.toString())
        builder.addFormDataPart("aadhar", binding.etAadha.text.toString())
        
        // Ensure backend sets user as driver and customer (Single Account Logic)
        builder.addFormDataPart("is_driver", "1")
        builder.addFormDataPart("is_customer", "1")

        val requestBody = builder.build()

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postMultipart(Urls.driversignup2, requestBody)
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    if (response.isSuccessful) {
                        try {
                            val responseStr = response.body()?.string() ?: ""
                            val obj = JSONObject(responseStr)
                            val status = obj.optString("status", "")
                            val message = obj.optString("message", "Upload failed")

                            if (status == "200") {
                                val nextIntent = RegistrationFlowManager.getNextActivity(this@AadharCardActivity)
                                if (nextIntent != null) {
                                    startActivity(nextIntent)
                                } else {
                                    openRegistrationCompleteDialog(R.layout.registration_complete_popup)
                                }
                            } else {
                                showAlert(message)
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                            showAlert("Parsing Error: ${e.message}")
                        }
                    } else {
                        showAlert("Error ${response.code()}: ${response.message()}")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    showAlert("Error: ${e.message}")
                }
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

    companion object {
        private const val PICK_IMAGE_REQUEST = 101
        private const val PICK_IMAGE_REQUEST1 = 103
        private const val CAMERA_IMAGE_REQUEST = 102
    }
}
