package com.oncab.driver.ui.registration

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.app.AlertDialog
import android.content.Intent
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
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
import com.oncab.driver.databinding.ActivityTaxBinding
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody

class TaxActivity : BaseActivity() {

    private lateinit var binding: ActivityTaxBinding

    private var alertDialog: AlertDialog? = null
    private var taxPath: String? = null
    private var bitmap: Bitmap? = null
    private var carid: String? = null

    companion object {
        private const val PICK_IMAGE_REQUEST = 101
        private const val CAMERA_IMAGE_REQUEST = 102
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()

        binding = ActivityTaxBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (savedInstanceState != null) {
            taxPath = savedInstanceState.getString("taxPath")
            ImageCompressor.currentPhotoPath = savedInstanceState.getString("currentPhotoPath")
            
            taxPath?.let {
                val uri = Uri.parse(it)
                bitmap = ImageCompressor.handleSamplingAndRotation(this, uri)
                binding.taxCertificateImage.setImageBitmap(bitmap)
            }
        }

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        carid = intent.getStringExtra("car_id")

        binding.constraintLayout2.setOnClickListener {
            openDialog(R.layout.image_picker_popup)
        }

        binding.nextFab.setOnClickListener {
            if (taxPath != null || bitmap != null) {
                bitmap?.let {
                    uploadBitmap(it)
                }
            } else {
                Toast.makeText(this, "Please upload Road Tax Certificate Image", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("taxPath", taxPath)
        outState.putString("currentPhotoPath", ImageCompressor.currentPhotoPath)
    }

    private fun openDialog(layoutId: Int) {

        val dialogBuilder = AlertDialog.Builder(this)
        val layoutView = layoutInflater.inflate(layoutId, null)

        dialogBuilder.setView(layoutView)

        val camera = layoutView.findViewById<AppCompatButton>(R.id.camera)
        val gallery = layoutView.findViewById<AppCompatButton>(R.id.gallery)

        camera.setOnClickListener {

            pickByCamera()
            alertDialog?.dismiss()
        }

        gallery.setOnClickListener {

            pickFromGallery()
            alertDialog?.dismiss()
        }

        alertDialog = dialogBuilder.create()

        alertDialog?.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        alertDialog?.setCanceledOnTouchOutside(false)
        alertDialog?.show()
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

    private fun startDialog(layout: Int) {

        val dialogBuilder = AlertDialog.Builder(this)
        val layoutView = layoutInflater.inflate(layout, null)

        dialogBuilder.setView(layoutView)

        val compatButton = layoutView.findViewById<AppCompatButton>(R.id.ok)

        compatButton.setOnClickListener {
            alertDialog?.dismiss()
        }

        alertDialog = dialogBuilder.create()

        alertDialog?.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        alertDialog?.setCanceledOnTouchOutside(false)
        alertDialog?.show()
    }

    @Deprecated("Deprecated in Java")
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
                        taxPath = picUri.toString()
                        startDialog(R.layout.file_uploaded_popup)
                        bitmap = ImageCompressor.handleSamplingAndRotation(this, picUri)
                        binding.taxCertificateImage.setImageBitmap(bitmap)
                    }
                }
                CAMERA_IMAGE_REQUEST -> {
                    startDialog(R.layout.file_uploaded_popup)
                    ImageCompressor.currentPhotoPath?.let { path ->
                        val file = File(path)
                        if (file.exists() && file.length() > 0) {
                            val photoURI = ImageCompressor.getUriForFile(this, file)
                            taxPath = photoURI.toString()
                            bitmap = ImageCompressor.handleSamplingAndRotation(this, photoURI)
                            binding.taxCertificateImage.setImageBitmap(bitmap)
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
        builder.addFormDataPart("tax_img", "$imageName.jpg", bytes.toRequestBody("image/jpeg".toMediaTypeOrNull()))

        val map = com.oncab.driver.Classes.AppData.getVehicleParams(this@TaxActivity, carid ?: "").toMutableMap()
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
                                val nextIntent = RegistrationFlowManager.getNextActivity(this@TaxActivity)
                                if (nextIntent != null) {
                                    nextIntent.putExtra("car_id", carId)
                                    startActivity(nextIntent)
                                }
                            } else {
                                Toast.makeText(this@TaxActivity, obj.getString("message"), Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: JSONException) { e.printStackTrace() }
                    } else {
                        Toast.makeText(this@TaxActivity, "Error: ${response.code()}", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@TaxActivity, "Error: $e", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}







