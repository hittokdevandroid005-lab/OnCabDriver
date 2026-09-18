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
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.oncab.driver.Classes.ImageCompressor
import com.oncab.driver.Classes.RegistrationFlowManager
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityPollutionPhotoBinding
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Calendar
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody

class PollutionPhotoActivity : BaseActivity() {

    private lateinit var binding: ActivityPollutionPhotoBinding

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

    private var pollutionPath: String? = null
    private var bitmap: Bitmap? = null
    private var carid: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()

        binding = ActivityPollutionPhotoBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (savedInstanceState != null) {
            pollutionPath = savedInstanceState.getString("pollutionPath")
            ImageCompressor.currentPhotoPath = savedInstanceState.getString("currentPhotoPath")
            
            pollutionPath?.let {
                val uri = Uri.parse(it)
                bitmap = ImageCompressor.handleSamplingAndRotation(this, uri)
                binding.psuImage.setImageBitmap(bitmap)
            }
        }

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        carid = intent.getStringExtra("car_id")

        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val savedExpiryDate = sharedPreferences.getString("pollution_expired_date", "")

        if (!savedExpiryDate.isNullOrEmpty() && savedExpiryDate != "1 Jan 2000" && savedExpiryDate != "2000-01-01") {
            binding.expiryDate.text = savedExpiryDate
            binding.expiryDate.visibility = android.view.View.VISIBLE
        }

        binding.nextFab.setOnClickListener {
            val hasExpiryDate = binding.expiryDate.text.toString().isNotEmpty()
            val hasFile = pollutionPath != null || bitmap != null

            if (hasExpiryDate && hasFile) {
                uploadBitmap(bitmap!!)
            } else if (!hasFile) {
                Toast.makeText(this, "Please upload Pollution Certificate Image", Toast.LENGTH_SHORT).show()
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

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("pollutionPath", pollutionPath)
        outState.putString("currentPhotoPath", ImageCompressor.currentPhotoPath)
    }

    private fun expDatePickerDialog() {

        val calendar = Calendar.getInstance()

        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH)
        val date = calendar.get(Calendar.DATE)

        val datePickerDialog = DatePickerDialog(
            this,
            { _: DatePicker, y: Int, m: Int, dayOfMonth: Int ->

                val selectedDate = Calendar.getInstance()
                selectedDate.set(Calendar.YEAR, y)
                selectedDate.set(Calendar.MONTH, m)
                selectedDate.set(Calendar.DATE, dayOfMonth)

                if (selectedDate.before(Calendar.getInstance())) {
                    Toast.makeText(this, "Expiry date must be in the future", Toast.LENGTH_SHORT).show()
                } else {
                    binding.expiryDate.visibility = android.view.View.VISIBLE
                    val charSequence = DateFormat.format("d MMM yyyy", selectedDate)
                    binding.expiryDate.text = charSequence
                }
            },
            year,
            month,
            date
        )
        datePickerDialog.datePicker.minDate = System.currentTimeMillis() - 1000
        datePickerDialog.show()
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

        alertDialog!!.window!!.attributes.windowAnimations = R.style.DialogAnimation

        alertDialog!!.window!!.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        alertDialog!!.setCanceledOnTouchOutside(false)

        alertDialog!!.show()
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

        val photoPickerIntent = Intent(Intent.ACTION_PICK)

        photoPickerIntent.type = "image/*"

        startActivityForResult(photoPickerIntent, PICK_IMAGE_REQUEST)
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
                        pollutionPath = picUri.toString()
                        startDialog(R.layout.file_uploaded_popup)
                        bitmap = ImageCompressor.handleSamplingAndRotation(this, picUri)
                        binding.psuImage.setImageBitmap(bitmap)
                    }
                }
                CAMERA_IMAGE_REQUEST -> {
                    startDialog(R.layout.file_uploaded_popup)
                    ImageCompressor.currentPhotoPath?.let { path ->
                        val file = File(path)
                        if (file.exists() && file.length() > 0) {
                            val photoURI = ImageCompressor.getUriForFile(this, file)
                            pollutionPath = photoURI.toString()
                            bitmap = ImageCompressor.handleSamplingAndRotation(this, photoURI)
                            binding.psuImage.setImageBitmap(bitmap)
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
        builder.addFormDataPart("pollution_certificate_img", "$imageName.jpg", bytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))

        val pollutionDate = binding.expiryDate.text.toString()

        getSharedPreferences("loginPref", MODE_PRIVATE).edit()
            .putString("pollution_expired_date", pollutionDate)
            .apply()

        val map = com.oncab.driver.Classes.AppData.getVehicleParams(this@PollutionPhotoActivity, carid.toString()).toMutableMap()
        map["pollution_expired_date"] = pollutionDate

        for ((key, value) in map) {
            builder.addFormDataPart(key, value)
        }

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
                                val newCarId = objectData.getString("car_id")

                                Toast.makeText(this@PollutionPhotoActivity, "Upload Successful", Toast.LENGTH_SHORT).show()

                                val nextIntent = RegistrationFlowManager.getNextActivity(this@PollutionPhotoActivity)
                                if (nextIntent != null) {
                                    nextIntent.putExtra("car_id", newCarId)
                                    startActivity(nextIntent)
                                }
                            } else {
                                Toast.makeText(this@PollutionPhotoActivity, obj.getString("message"), Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                        }
                    } else {
                        Toast.makeText(this@PollutionPhotoActivity, "Error: ${response.code()}", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@PollutionPhotoActivity, "Error: $e", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}







