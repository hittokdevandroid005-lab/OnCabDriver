package com.oncab.driver.ui.registration

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.result.contract.ActivityResultContracts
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
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.oncab.driver.Classes.DLValidator
import com.oncab.driver.Classes.ImageCompressor
import com.oncab.driver.Classes.RegistrationFlowManager
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityDrivingLicenceBinding
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody

class DrivingLicenceActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDrivingLicenceBinding
    private lateinit var sharedPreferences: SharedPreferences
    private var progressDialog: ProgressDialog? = null
    private var bitmap: Bitmap? = null
    private var bitmap1: Bitmap? = null
    private var frontPath: String? = null
    private var backPath: String? = null
    private var isPickingFront = true
    private var alertDialog: AlertDialog? = null
    private var dialogBuilder: AlertDialog.Builder? = null

    private var currentCameraRequest = CAMERA_IMAGE_REQUEST

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            pickByCamera(currentCameraRequest)
        } else {
            showAlert("Camera permission is required to take photos. Please enable it in settings.")
        }
    }

    private fun checkCameraPermission(requestCode: Int) {
        currentCameraRequest = requestCode
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            pickByCamera(requestCode)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
//        enableEdgeToEdge()
        binding = ActivityDrivingLicenceBinding.inflate(layoutInflater)
        setContentView(binding.root)

//        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
//            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
//            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
//            insets
//        }

        if (savedInstanceState != null) {
            frontPath = savedInstanceState.getString("frontPath")
            backPath = savedInstanceState.getString("backPath")
            isPickingFront = savedInstanceState.getBoolean("isPickingFront")
            ImageCompressor.currentPhotoPath = savedInstanceState.getString("currentPhotoPath")

            restoreBitmaps()
        }

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        progressDialog = ProgressDialog(this)

        // Show skip button only for E-Rickshaw (vehicle type 2)
        val vehicleTypeId = sharedPreferences.getString("vehicle_type_id", "4") ?: "4"
        if (vehicleTypeId == "2") {
            binding.btnSkip.visibility = View.VISIBLE
            binding.btnSkip.setOnClickListener {
                val skipIntent = RegistrationFlowManager.skipActivity(this@DrivingLicenceActivity)
                if (skipIntent != null) {
                    startActivity(skipIntent)
                }
            }
        }

        binding.cardDlFront.setOnClickListener { openDialog(R.layout.image_picker_popup, true) }
        binding.cardDlBack.setOnClickListener { openDialog(R.layout.image_picker_popup, false) }

        binding.etDlNo.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                binding.etDlNo.hint = ""
            } else {
                binding.etDlNo.hint = "Enter Driving Licence Number"
            }
        }

        binding.etLicenseExpiryDate.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                binding.etLicenseExpiryDate.hint = ""
            } else {
                binding.etLicenseExpiryDate.hint = "Select License Expiry Date (DD-MM-YYYY)"
            }
        }

        binding.nextFab.setOnClickListener {
            if (validateInputs()) {
                progressDialog?.apply {
                    setTitle("onCab Driver")
                    setMessage("Uploading...")
                    show()
                }
                uploadBitmap(bitmap, bitmap1)
            }
        }

        binding.etLicenseExpiryDate.setOnClickListener { showLicenseExpiryDatePickerDialog() }
    }

    private fun restoreBitmaps() {
        frontPath?.let {
            val uri = Uri.parse(it)
            bitmap = ImageCompressor.handleSamplingAndRotation(this, uri)
            binding.imgFront.setImageBitmap(bitmap)
            binding.frontPlaceholder.visibility = View.GONE
        }
        backPath?.let {
            val uri = Uri.parse(it)
            bitmap1 = ImageCompressor.handleSamplingAndRotation(this, uri)
            binding.imgBack.setImageBitmap(bitmap1)
            binding.backPlaceholder.visibility = View.GONE
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("frontPath", frontPath)
        outState.putString("backPath", backPath)
        outState.putBoolean("isPickingFront", isPickingFront)
        outState.putString("currentPhotoPath", ImageCompressor.currentPhotoPath)
    }

    private fun validateInputs(): Boolean {
        val dlNumber = binding.etDlNo.text.toString().trim()
        val expiryDate = binding.etLicenseExpiryDate.text.toString().trim()

        if (dlNumber.isEmpty()) {
            binding.etDlNo.error = "Enter Driving Licence number"
            binding.etDlNo.requestFocus()
            return false
        }

        if (!DLValidator.isValidDrivingLicence(dlNumber)) {
            binding.etDlNo.error = "Enter valid 15-character DL (e.g., MH0420100034761)"
            binding.etDlNo.requestFocus()
            return false
        }

        if (expiryDate.isEmpty()) {
            binding.etLicenseExpiryDate.error = "Select License Expiry Date"
            binding.etLicenseExpiryDate.requestFocus()
            return false
        }

        if (bitmap == null) {
            showAlert("Please upload the front image of your Driving Licence card to proceed.")
            return false
        }

        if (bitmap1 == null) {
            showAlert("Please upload the back image of your Driving Licence card to proceed.")
            return false
        }

        binding.etDlNo.error = null
        binding.etLicenseExpiryDate.error = null
        return true
    }

    private fun showLicenseExpiryDatePickerDialog() {
        val calendar = Calendar.getInstance()
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH)
        val day = calendar.get(Calendar.DAY_OF_MONTH)

        val datePickerDialog = DatePickerDialog(this, {
                _, selectedYear, selectedMonth, selectedDayOfMonth ->
            val selectedDate = Calendar.getInstance()
            selectedDate.set(selectedYear, selectedMonth, selectedDayOfMonth)

            if (selectedDate.before(Calendar.getInstance())) {
                showExpiredLicenseDialog()
            } else {
                val dateFormat = SimpleDateFormat("dd-MM-yyyy", Locale.US)
                binding.etLicenseExpiryDate.setText(dateFormat.format(selectedDate.time))
            }
        }, year, month, day)

        // Disable past dates by setting minDate to today
        datePickerDialog.datePicker.minDate = System.currentTimeMillis()
        datePickerDialog.show()
    }

    private fun showExpiredLicenseDialog() {
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Invalid Document")
        builder.setMessage("Sorry, you cannot register with an expired Driving Licence. Please provide a valid, non-expired document.")
        builder.setIcon(R.drawable.warning)

        builder.setPositiveButton("OK") { dialog, _ ->
            dialog.dismiss()
        }

        val dialog = builder.create()
        dialog.setCanceledOnTouchOutside(false)
        dialog.show()
    }

    private fun openDialog(layoutResId: Int, isFront: Boolean) {
        isPickingFront = isFront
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
            if (isFront) checkCameraPermission(CAMERA_IMAGE_REQUEST) else checkCameraPermission(CAMERA_IMAGE_REQUEST1)
            alertDialog?.dismiss()
        }

        gallery.setOnClickListener {
            if (isFront) pickFromGallery(PICK_IMAGE_REQUEST) else pickFromGallery(PICK_IMAGE_REQUEST1)
            alertDialog?.dismiss()
        }
    }

    private fun pickFromGallery(requestCode: Int) {
        val intent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        startActivityForResult(intent, requestCode)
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

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return

        try {
            when (requestCode) {
                PICK_IMAGE_REQUEST -> {
                    data?.data?.let { uri ->
                        frontPath = uri.toString()
                        startDialog(R.layout.file_uploaded_popup)

                        bitmap = ImageCompressor.handleSamplingAndRotation(this, uri)
                        binding.imgFront.setImageBitmap(bitmap)
                        binding.frontPlaceholder.visibility = View.GONE
                        binding.imgFront.alpha = 0f
                        binding.imgFront.animate().alpha(1f).duration = 300
                    }
                }
                PICK_IMAGE_REQUEST1 -> {
                    data?.data?.let { uri ->
                        backPath = uri.toString()
                        startDialog(R.layout.file_uploaded_popup)

                        bitmap1 = ImageCompressor.handleSamplingAndRotation(this, uri)
                        binding.imgBack.setImageBitmap(bitmap1)
                        binding.backPlaceholder.visibility = View.GONE
                        binding.imgBack.alpha = 0f
                        binding.imgBack.animate().alpha(1f).duration = 300
                    }
                }
                CAMERA_IMAGE_REQUEST -> {
                    startDialog(R.layout.file_uploaded_popup)

                    ImageCompressor.currentPhotoPath?.let { path ->
                        val file = File(path)
                        if (file.exists() && file.length() > 0) {
                            val photoURI = ImageCompressor.getUriForFile(this, file)
                            frontPath = photoURI.toString()
                            bitmap = ImageCompressor.handleSamplingAndRotation(this, photoURI)
                            binding.imgFront.setImageBitmap(bitmap)
                            binding.frontPlaceholder.visibility = View.GONE
                            binding.imgFront.alpha = 0f
                            binding.imgFront.animate().alpha(1f).duration = 300
                        }
                    }
                }
                CAMERA_IMAGE_REQUEST1 -> {
                    startDialog(R.layout.file_uploaded_popup)
                    ImageCompressor.currentPhotoPath?.let { path ->
                        val file = File(path)
                        if (file.exists() && file.length() > 0) {
                            val photoURI = ImageCompressor.getUriForFile(this, file)
                            backPath = photoURI.toString()
                            bitmap1 = ImageCompressor.handleSamplingAndRotation(this, photoURI)
                            binding.imgBack.setImageBitmap(bitmap1)
                            binding.backPlaceholder.visibility = View.GONE
                            binding.imgBack.alpha = 0f
                            binding.imgBack.animate().alpha(1f).duration = 300
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            showAlert("An error occurred while selecting the image.")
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

    private fun uploadBitmap(bitmap: Bitmap?, bitmap1: Bitmap?) {
        val builder = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)
        val time = System.currentTimeMillis().toString()

        bitmap?.let {
            val bytes = ImageCompressor.compressBitmap(it)
            builder.addFormDataPart("driving_licence_img", "$time.jpg", bytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))
        }
        bitmap1?.let {
            val bytes = ImageCompressor.compressBitmap(it)
            builder.addFormDataPart("driving_licence_back_img", "${time}_back.jpg", bytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))
        }

        builder.addFormDataPart("driver_id", sharedPreferences.getString("driver_id", "") ?: "")
        builder.addFormDataPart("driving_licence", binding.etDlNo.text.toString())
        builder.addFormDataPart("license_expiry_date", binding.etLicenseExpiryDate.text.toString())

        val requestBody = builder.build()

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postMultipart(Urls.drivingLicence, requestBody)
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    if (response.isSuccessful) {
                        try {
                            val responseStr = response.body()?.string() ?: ""
                            val obj = JSONObject(responseStr)
                            val status = obj.optString("status", "")
                            val message = obj.optString("message", "Upload failed")

                            if (status == "200") {
                                val nextIntent = RegistrationFlowManager.getNextActivity(this@DrivingLicenceActivity)
                                if (nextIntent != null) {
                                    startActivity(nextIntent)
                                }
                            } else {
                                showAlert(message)
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                            showAlert("Parsing Error: ${e.message}")
                        }
                    } else {
                        showAlert("Error: ${response.code()}")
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

    private fun showAlert(message: String) {
        AlertDialog.Builder(this)
            .setIcon(R.drawable.cab_logo)
            .setTitle("OnCab Driver")
            .setMessage(message)
            .setPositiveButton("OK") { dialog, _ -> dialog.dismiss() }
            .show()
    }

    companion object {
        private const val PICK_IMAGE_REQUEST = 101
        private const val PICK_IMAGE_REQUEST1 = 103
        private const val CAMERA_IMAGE_REQUEST = 102
        private const val CAMERA_IMAGE_REQUEST1 = 104
    }
}
