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
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.text.InputFilter
import android.text.Spanned
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.oncab.driver.Classes.ImageCompressor
import com.oncab.driver.Classes.RegistrationFlowManager
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityBlueBookBinding
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody

class BlueBookActivity : BaseActivity() {

    private lateinit var binding: ActivityBlueBookBinding

    private lateinit var sharedPreferences: SharedPreferences

    private var bitmap: Bitmap? = null
    private var bitmap1: Bitmap? = null
    private var frontPath: String? = null
    private var backPath: String? = null

    private lateinit var dialogBuilder: AlertDialog.Builder
    private lateinit var alertDialog: AlertDialog

    private var currentCameraRequest = CAMERA_IMAGE_REQUEST

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            if (currentCameraRequest == CAMERA_IMAGE_REQUEST) pickByCamera() else pickByCamera1()
        } else {
            showAlert("Camera permission is required to take photos. Please enable it in settings.")
        }
    }

    private fun checkCameraPermission(requestCode: Int) {
        currentCameraRequest = requestCode
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            if (requestCode == CAMERA_IMAGE_REQUEST) pickByCamera() else pickByCamera1()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    companion object {

        const val PICK_IMAGE_REQUEST = 101
        const val PICK_IMAGE_REQUEST1 = 103
        const val CAMERA_IMAGE_REQUEST = 102
        const val CAMERA_IMAGE_REQUEST1 = 104
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

       /* enableEdgeToEdge()*/

        binding = ActivityBlueBookBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (savedInstanceState != null) {
            frontPath = savedInstanceState.getString("frontPath")
            backPath = savedInstanceState.getString("backPath")
            ImageCompressor.currentPhotoPath = savedInstanceState.getString("currentPhotoPath")

            restoreBitmaps()
        }

//        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
//            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
//            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
//            insets
//        }

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        /*binding.etEngineNumber.setText(sharedPreferences.getString("car_engine_number", ""))
        binding.etChassisNumber.setText(sharedPreferences.getString("car_chassis_number", ""))*/

        // Input filter for Alphanumeric only (no spaces/special characters)
        // Also automatically converts lowercase to uppercase (AllCaps)
        val alphanumericFilter = object : InputFilter {
            override fun filter(source: CharSequence, start: Int, end: Int, dest: Spanned, dstart: Int, dend: Int): CharSequence? {
                val filtered = StringBuilder()
                for (i in start until end) {
                    val char = source[i]
                    if (Character.isLetterOrDigit(char)) {
                        // Automatically convert to uppercase while filtering
                        filtered.append(Character.toUpperCase(char))
                    }
                }
                // If we didn't change anything, return null to accept original
                // If we changed letters to uppercase, return the filtered string
                return if (filtered.length == (end - start)) {
                    if (filtered.toString() == source.subSequence(start, end).toString()) null
                    else filtered.toString()
                } else {
                    filtered.toString()
                }
            }
        }

        binding.etEngineNumber.filters = arrayOf(alphanumericFilter, InputFilter.LengthFilter(17))
        binding.etChassisNumber.filters = arrayOf(alphanumericFilter, InputFilter.LengthFilter(17))

        // Hint hiding logic
        binding.etEngineNumber.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) binding.etEngineNumber.hint = "" else binding.etEngineNumber.hint = "Enter Engine Number"
        }
        binding.etChassisNumber.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) binding.etChassisNumber.hint = "" else binding.etChassisNumber.hint = "Enter Chassis Number"
        }

        // Show skip button only for vehicle types where it is marked as optional in RegistrationFlowManager
        val vehicleTypeId = sharedPreferences.getString("vehicle_type_id", "4") ?: "4"
        if (RegistrationFlowManager.isActivityOptional(BlueBookActivity::class.java, vehicleTypeId)) {
            binding.btnSkip.visibility = View.VISIBLE
            binding.btnSkip.setOnClickListener {
                val skipIntent = RegistrationFlowManager.skipActivity(this@BlueBookActivity)
                if (skipIntent != null) {
                    startActivity(skipIntent)
                }
            }
        }

        binding.nextFab.setOnClickListener {

            val engineNumber = binding.etEngineNumber.text.toString().trim()
            val chassisNumber = binding.etChassisNumber.text.toString().trim()

            if (engineNumber.length < 11) {
                binding.etEngineNumber.error = "Engine number must be 11 to 17 characters"
                return@setOnClickListener
            }

            if (chassisNumber.length != 17) {
                binding.etChassisNumber.error = "Chassis number must be exactly 17 characters"
                return@setOnClickListener
            }

            if (bitmap == null) {
                showAlert("Upload front image")
                return@setOnClickListener
            }

            if (bitmap1 == null) {
                showAlert("Upload back image")
                return@setOnClickListener
            }

            // Save text inputs to SharedPreferences
            sharedPreferences.edit().apply {
                putString("car_engine_number", engineNumber)
                putString("car_chassis_number", chassisNumber)
                apply()
            }

            // If E-Rickshaw fills BlueBook (not skipping), clear the skip flag
            // so Insurance and PurchaseExpiry are shown
            if (vehicleTypeId == "2") {
                sharedPreferences.edit().putBoolean("erickshaw_bluebook_skipped", false).apply()
            }

            uploadBitmap(bitmap!!, bitmap1!!)
        }

        // Handle previousFab for back navigation
        binding.previousFab.setOnClickListener {
            onBackPressed()
        }

        binding.cardBlueFront.setOnClickListener {
            openDialog()
        }

        binding.cardBlueBack.setOnClickListener {
            openDialog2()
        }

        /*  binding.removeFront.setOnClickListener {
              bitmap = null
              binding.imgBlueFront.setImageDrawable(null)
              binding.layoutFront.visibility = View.VISIBLE
              binding.checkFront.visibility = View.GONE
              binding.removeFront.visibility = View.GONE
          }

          binding.removeBack.setOnClickListener {
              bitmap1 = null
              binding.imgBlueBack.setImageDrawable(null)
              binding.layoutBack.visibility = View.VISIBLE
              binding.checkBack.visibility = View.GONE
              binding.removeBack.visibility = View.GONE
          }*/
    }

    private fun restoreBitmaps() {
        frontPath?.let {
            val uri = Uri.parse(it)
            bitmap = ImageCompressor.handleSamplingAndRotation(this, uri)
            binding.imgBlueFront.setImageBitmap(bitmap)
            binding.imgBlueFront.visibility = View.VISIBLE
            binding.layoutFront.visibility = View.GONE
        }
        backPath?.let {
            val uri = Uri.parse(it)
            bitmap1 = ImageCompressor.handleSamplingAndRotation(this, uri)
            binding.imgBlueBack.setImageBitmap(bitmap1)
            binding.imgBlueBack.visibility = View.VISIBLE
            binding.layoutBack.visibility = View.GONE
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("frontPath", frontPath)
        outState.putString("backPath", backPath)
        outState.putString("currentPhotoPath", ImageCompressor.currentPhotoPath)
    }

    private fun openDialog() {

        dialogBuilder = AlertDialog.Builder(this)

        val layoutView = layoutInflater.inflate(R.layout.image_picker_popup, null)

        dialogBuilder.setView(layoutView)

        val camera = layoutView.findViewById<AppCompatButton>(R.id.camera)
        val gallery = layoutView.findViewById<AppCompatButton>(R.id.gallery)

        camera.setOnClickListener {
            checkCameraPermission(CAMERA_IMAGE_REQUEST)
            alertDialog.dismiss()
        }

        gallery.setOnClickListener {
            pickFromGallery()
            alertDialog.dismiss()
        }

        alertDialog = dialogBuilder.create()

        alertDialog.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        alertDialog.setCanceledOnTouchOutside(false)
        alertDialog.show()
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
    private fun openDialog2() {

        dialogBuilder = AlertDialog.Builder(this)

        val layoutView = layoutInflater.inflate(R.layout.image_picker_popup, null)

        dialogBuilder.setView(layoutView)

        val camera = layoutView.findViewById<AppCompatButton>(R.id.camera)
        val gallery = layoutView.findViewById<AppCompatButton>(R.id.gallery)

        camera.setOnClickListener {
            checkCameraPermission(CAMERA_IMAGE_REQUEST1)
            alertDialog.dismiss()
        }

        gallery.setOnClickListener {
            pickFromGallery1()
            alertDialog.dismiss()
        }

        alertDialog = dialogBuilder.create()

        alertDialog.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        alertDialog.setCanceledOnTouchOutside(false)
        alertDialog.show()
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
            }
            startActivityForResult(intent, CAMERA_IMAGE_REQUEST)
        }
    }

    private fun pickFromGallery() {
        val intent = Intent(Intent.ACTION_PICK)
        intent.type = "image/*"
        startActivityForResult(intent, PICK_IMAGE_REQUEST)
    }

    private fun pickByCamera1() {
        val photoFile: File? = try {
            ImageCompressor.createImageFile(this)
        } catch (ex: IOException) {
            null
        }
        photoFile?.also {
            val photoURI: Uri = ImageCompressor.getUriForFile(this, it)
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, photoURI)
            }
            startActivityForResult(intent, CAMERA_IMAGE_REQUEST1)
        }
    }

    private fun pickFromGallery1() {
        val intent = Intent(Intent.ACTION_PICK)
        intent.type = "image/*"
        startActivityForResult(intent, PICK_IMAGE_REQUEST1)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (resultCode == RESULT_OK) {

            try {

                if (requestCode == PICK_IMAGE_REQUEST) {

                    val uri: Uri? = data?.data

                    uri?.let {
                        frontPath = it.toString()
                        startDialog(R.layout.file_uploaded_popup)
                        bitmap = ImageCompressor.handleSamplingAndRotation(this, it)

                        binding.imgBlueFront.setImageBitmap(bitmap)
                        binding.imgBlueFront.visibility = View.VISIBLE
                        binding.layoutFront.visibility = View.GONE
                    }

                } else if (requestCode == PICK_IMAGE_REQUEST1) {

                    val uri: Uri? = data?.data

                    uri?.let {
                        backPath = it.toString()
                        startDialog(R.layout.file_uploaded_popup)
                        bitmap1 = ImageCompressor.handleSamplingAndRotation(this, it)

                        binding.imgBlueBack.setImageBitmap(bitmap1)
                        binding.imgBlueBack.visibility = View.VISIBLE
                        binding.layoutBack.visibility = View.GONE
                    }

                } else if (requestCode == CAMERA_IMAGE_REQUEST) {

                    ImageCompressor.currentPhotoPath?.let { path ->
                        val file = File(path)
                        if (file.exists() && file.length() > 0) {
                            val photoURI = ImageCompressor.getUriForFile(this, file)
                            frontPath = photoURI.toString()
                            startDialog(R.layout.file_uploaded_popup)
                            bitmap = ImageCompressor.handleSamplingAndRotation(this, photoURI)

                            binding.imgBlueFront.setImageBitmap(bitmap)
                            binding.imgBlueFront.visibility = View.VISIBLE
                            binding.layoutFront.visibility = View.GONE
                        }
                    }

                } else if (requestCode == CAMERA_IMAGE_REQUEST1) {

                    ImageCompressor.currentPhotoPath?.let { path ->
                        val file = File(path)
                        if (file.exists() && file.length() > 0) {
                            val photoURI = ImageCompressor.getUriForFile(this, file)
                            backPath = photoURI.toString()
                            startDialog(R.layout.file_uploaded_popup)
                            bitmap1 = ImageCompressor.handleSamplingAndRotation(this, photoURI)

                            binding.imgBlueBack.setImageBitmap(bitmap1)
                            binding.imgBlueBack.visibility = View.VISIBLE
                            binding.layoutBack.visibility = View.GONE
                        }
                    }
                }

            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun showFullScreenImage(bitmap: Bitmap) {
        val dialog = AlertDialog.Builder(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen).create()
        val imageView = ImageView(this)
        imageView.setImageBitmap(bitmap)
        imageView.scaleType = ImageView.ScaleType.FIT_CENTER
        dialog.setView(imageView)
        imageView.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun startDialog(layout: Int) {
        dialogBuilder = AlertDialog.Builder(this)
        val layoutView = layoutInflater.inflate(layout, null)
        dialogBuilder.setView(layoutView)
        val ok = layoutView.findViewById<AppCompatButton>(R.id.ok)
        ok.setOnClickListener {
            alertDialog.dismiss()
        }
        alertDialog = dialogBuilder.create()
        alertDialog.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        alertDialog.setCanceledOnTouchOutside(false)
        alertDialog.show()
    }

    private fun uploadBitmap(bitmap: Bitmap, bitmap1: Bitmap) {
        val builder = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)
        val imageName = System.currentTimeMillis().toString()

        val bytes = ImageCompressor.compressBitmap(bitmap)
        builder.addFormDataPart("blue_book_img", "$imageName.jpg", bytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))

        val bytes1 = ImageCompressor.compressBitmap(bitmap1)
        builder.addFormDataPart("blue_book_back_img", "${imageName}_back.jpg", bytes1.toRequestBody("image/jpeg".toMediaTypeOrNull()))

        val map = HashMap<String, String>()
        val carId = intent.getStringExtra("car_id") ?: ""
        val enginenum = binding.etEngineNumber.text.toString()
        val chasisnum = binding.etChassisNumber.text.toString()

        map.putAll(com.oncab.driver.Classes.AppData.getVehicleParams(this@BlueBookActivity, carId))
        map["car_engine_number"] = enginenum
        map["car_chassis_number"] = chasisnum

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
                            val responseStr = response.body()?.string() ?: ""
                            val obj = JSONObject(responseStr)
                            val status = obj.getString("status")

                            if (status == "200") {
                                val objectData = obj.getJSONObject("data")
                                val returnedCarId = objectData.getString("car_id")

//                                Toast.makeText(this@BlueBookActivity, "Upload Successful", Toast.LENGTH_SHORT).show()
//                                showAlert("Upload Successful")
                                val nextIntent = RegistrationFlowManager.getNextActivity(this@BlueBookActivity)
                                if (nextIntent != null) {
                                    nextIntent.putExtra("car_id", returnedCarId)
                                    startActivity(nextIntent)
                                }
                            } else {
//                                Toast.makeText(this@BlueBookActivity, obj.getString("message"), Toast.LENGTH_SHORT).show()
                                showAlert(obj.getString("message"))
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    } else {
//                        Toast.makeText(this@BlueBookActivity, "Error: ${response.code()}", Toast.LENGTH_LONG).show()
                        showAlert("Error: ${response.code()}")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
//                    Toast.makeText(this@BlueBookActivity, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    showAlert("Error: ${e.message}")
                }
            }
        }
    }

    private fun getFileDataFromDrawable(bitmap: Bitmap): ByteArray {

        val byteArrayOutputStream = ByteArrayOutputStream()

        bitmap.compress(
            Bitmap.CompressFormat.PNG,
            80,
            byteArrayOutputStream
        )

        return byteArrayOutputStream.toByteArray()
    }
}

