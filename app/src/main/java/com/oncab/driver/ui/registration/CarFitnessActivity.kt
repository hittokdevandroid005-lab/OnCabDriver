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

import android.app.Activity.RESULT_OK
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Intent
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.text.format.DateFormat
import android.widget.DatePicker
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import com.oncab.driver.Classes.ImageCompressor
import com.oncab.driver.Classes.RegistrationFlowManager
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityCarFitnessBinding
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Calendar
import kotlin.jvm.java
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody

class CarFitnessActivity : BaseActivity() {

    private lateinit var binding: ActivityCarFitnessBinding

    private var dialogBuilder: AlertDialog.Builder? = null
    private var alertDialog: AlertDialog? = null

    private var PICK_IMAGE_REQUEST = 101
    private var CAMERA_IMAGE_REQUEST = 102

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            pickByCamera()
        } else {
            Toast.makeText(this, "Camera permission is required to take photos. Please enable it in settings.", Toast.LENGTH_LONG).show()
        }
    }

    private fun checkCameraPermission() {
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            pickByCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private var carid: String = ""

    private var fitnessPath: String? = null
    private var imageFile: File? = null
    private var bitmap: Bitmap? = null
    private var filePath: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityCarFitnessBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (savedInstanceState != null) {
            fitnessPath = savedInstanceState.getString("fitnessPath")
            ImageCompressor.currentPhotoPath = savedInstanceState.getString("currentPhotoPath")
            
            fitnessPath?.let {
                val uri = Uri.parse(it)
                bitmap = ImageCompressor.handleSamplingAndRotation(this, uri)
                binding.carFitnessImage.setImageBitmap(bitmap)
            }
        }

        carid = intent.getStringExtra("car_id").toString()

        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val savedExpiryDate = sharedPreferences.getString("car_fitness_expired", "")

        if (!savedExpiryDate.isNullOrEmpty() && savedExpiryDate != "1 Jan 2000" && savedExpiryDate != "2000-01-01") {
            binding.expiryDate.text = savedExpiryDate
            binding.expiryDate.visibility = android.view.View.VISIBLE
        }

        binding.nextFab.setOnClickListener {
            val hasExpiryDate = binding.expiryDate.text.toString().isNotEmpty()
            val hasFile = fitnessPath != null || bitmap != null

            if (hasExpiryDate && hasFile) {
                uploadBitmap(bitmap!!)
            } else if (!hasFile) {
                Toast.makeText(this, "Please upload Car Fitness Image", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Please select expiry date", Toast.LENGTH_SHORT).show()
            }
        }

        binding.constraintLayout2.setOnClickListener {
            openDialog(R.layout.image_picker_popup)
        }

        binding.expiryDateCard.setOnClickListener {
            expDatePickerDialog()
        }
    }

    private fun openDialog(layout: Int) {

        dialogBuilder = AlertDialog.Builder(this)

        val layoutView = layoutInflater.inflate(layout, null)

        dialogBuilder!!.setView(layoutView)

        val camera = layoutView.findViewById<AppCompatButton>(R.id.camera)
        val gallery = layoutView.findViewById<AppCompatButton>(R.id.gallery)

        camera.setOnClickListener {

            checkCameraPermission()
            alertDialog?.dismiss()
        }

        gallery.setOnClickListener {

            pickFromGallery()
            alertDialog?.dismiss()
        }

        alertDialog = dialogBuilder!!.create()

        alertDialog!!.window?.attributes?.windowAnimations =
            R.style.DialogAnimation

        alertDialog!!.window?.setBackgroundDrawable(
            ColorDrawable(Color.TRANSPARENT)
        )

        alertDialog!!.setCanceledOnTouchOutside(false)

        alertDialog!!.show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("fitnessPath", fitnessPath)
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

    private fun expDatePickerDialog() {

        val calendar = Calendar.getInstance()

        val YEAR = calendar.get(Calendar.YEAR)
        val MONTH = calendar.get(Calendar.MONTH)
        val DATE = calendar.get(Calendar.DATE)

        val datePickerDialog = DatePickerDialog(
            this,
            { _: DatePicker, year: Int, month: Int, dayOfMonth: Int ->

                val selectedDate = Calendar.getInstance()
                selectedDate.set(Calendar.YEAR, year)
                selectedDate.set(Calendar.MONTH, month)
                selectedDate.set(Calendar.DATE, dayOfMonth)

                if (selectedDate.before(Calendar.getInstance())) {
                    Toast.makeText(this, "Expiry date must be in the future", Toast.LENGTH_SHORT).show()
                } else {
                    binding.expiryDate.visibility = android.view.View.VISIBLE
                    val charSequence: CharSequence = DateFormat.format("d MMM yyyy", selectedDate)
                    binding.expiryDate.text = charSequence
                }
            },
            YEAR,
            MONTH,
            DATE
        )
        datePickerDialog.datePicker.minDate = System.currentTimeMillis() - 1000
        datePickerDialog.show()
    }

    private fun startDialog(layout: Int) {

        dialogBuilder = AlertDialog.Builder(this)

        val layoutView = layoutInflater.inflate(layout, null)

        dialogBuilder!!.setView(layoutView)

        val compatButton =
            layoutView.findViewById<AppCompatButton>(R.id.ok)

        compatButton.setOnClickListener {
            alertDialog?.dismiss()
        }

        alertDialog = dialogBuilder!!.create()

        alertDialog!!.window?.attributes?.windowAnimations =
            R.style.DialogAnimation

        alertDialog!!.window?.setBackgroundDrawable(
            ColorDrawable(Color.TRANSPARENT)
        )

        alertDialog!!.setCanceledOnTouchOutside(false)

        alertDialog!!.show()
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {

        super.onActivityResult(requestCode, resultCode, data)

        if (resultCode == RESULT_OK) {

            binding.check.visibility = android.view.View.VISIBLE

            when (requestCode) {

                PICK_IMAGE_REQUEST -> {
                    data?.data?.let { picUri ->
                        fitnessPath = picUri.toString()
                        startDialog(R.layout.file_uploaded_popup)
                        bitmap = ImageCompressor.handleSamplingAndRotation(this, picUri)
                        binding.carFitnessImage.setImageBitmap(bitmap)
                    }
                }
                CAMERA_IMAGE_REQUEST -> {
                    startDialog(R.layout.file_uploaded_popup)
                    ImageCompressor.currentPhotoPath?.let { path ->
                        val file = File(path)
                        if (file.exists() && file.length() > 0) {
                            val photoURI = ImageCompressor.getUriForFile(this, file)
                            fitnessPath = photoURI.toString()
                            bitmap = ImageCompressor.handleSamplingAndRotation(this, photoURI)
                            binding.carFitnessImage.setImageBitmap(bitmap)
                        } else {
                            Toast.makeText(this, "Capture failed.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }

    private fun uploadBitmap(bitmap: Bitmap) {
        val builder = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)
        val imageName = System.currentTimeMillis()
        val bytes = ImageCompressor.compressBitmap(bitmap)
        builder.addFormDataPart("car_fitness_img", "$imageName.jpg", bytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))

        val fitnessExpired = binding.expiryDate.text.toString().trim()
        getSharedPreferences("loginPref", MODE_PRIVATE).edit()
            .putString("car_fitness_expired", fitnessExpired)
            .apply()

        val map = com.oncab.driver.Classes.AppData.getVehicleParams(this@CarFitnessActivity, carid).toMutableMap()
        map["car_fitness_expired"] = fitnessExpired
        for ((key, value) in map) { builder.addFormDataPart(key, value) }

        val requestBody = builder.build()
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postMultipart(Urls.carSignUp, requestBody)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val obj = JSONObject(response.body()?.string() ?: "")
                            val status = obj.getString("status")
                            if (status == "200") {
                                val objectData = obj.getJSONObject("data")
                                val carId = objectData.getString("car_id")
                                val nextIntent = RegistrationFlowManager.getNextActivity(this@CarFitnessActivity)
                                if (nextIntent != null) {
                                    nextIntent.putExtra("car_id", carId)
                                    startActivity(nextIntent)
                                }
                            } else {
                                Toast.makeText(this@CarFitnessActivity, obj.getString("message"), Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: JSONException) { e.printStackTrace() }
                    } else {
                        Toast.makeText(this@CarFitnessActivity, "Error: ${response.code()}", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@CarFitnessActivity, "Error: $e", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}







