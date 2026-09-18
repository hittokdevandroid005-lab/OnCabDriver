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
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.oncab.driver.Auth.LoginActivity
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityAuthorizedLetterBinding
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

class AuthorizedLetterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAuthorizedLetterBinding

    private var dialogBuilder: AlertDialog.Builder? = null
    private var alertDialog: AlertDialog? = null

    private val PICK_IMAGE_REQUEST = 101
    private val CAMERA_IMAGE_REQUEST = 102

    private var imageFile: File? = null
    private var bitmap: Bitmap? = null
    private var filePath: String? = null
    private var carId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        binding = ActivityAuthorizedLetterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        carId = intent.getStringExtra("car_id")

        binding.nextFab.setOnClickListener {
            if (filePath != null || bitmap != null) {
                uploadBitmap(bitmap!!)
            } else {
                Toast.makeText(this, "Please select an image to upload..", Toast.LENGTH_SHORT).show()
            }
        }

        binding.constraintLayout2.setOnClickListener {
            openDialog(R.layout.image_picker_popup)
        }
    }

    private fun openDialog(layout: Int) {
        dialogBuilder = AlertDialog.Builder(this)
        val layoutView = layoutInflater.inflate(layout, null)
        dialogBuilder!!.setView(layoutView)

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
        val photoPickerIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        startActivityForResult(photoPickerIntent, CAMERA_IMAGE_REQUEST)
    }

    private fun pickFromGallery() {
        val photoPickerIntent = Intent(Intent.ACTION_PICK)
        photoPickerIntent.type = "image/*"
        startActivityForResult(photoPickerIntent, PICK_IMAGE_REQUEST)
    }

    private fun getPath(contentUri: Uri): String? {
        var res: String? = null
        val proj = arrayOf(MediaStore.Images.Media.DATA)
        val cursor: Cursor? = contentResolver.query(contentUri, proj, "", null, "")
        if (cursor != null && cursor.moveToFirst()) {
            val columnIndex = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATA)
            res = cursor.getString(columnIndex)
        }
        cursor?.close()
        return res
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode == RESULT_OK && data != null && data.data != null) {
            binding.check.visibility = android.view.View.VISIBLE
            when (requestCode) {
                PICK_IMAGE_REQUEST -> {
                    val picUri = data.data
                    filePath = getPath(picUri!!)
                    imageFile = File(getPath(picUri)!!)
                    if (filePath != null) {
                        try {
                            startDialog(R.layout.file_uploaded_popup)
                            bitmap = MediaStore.Images.Media.getBitmap(contentResolver, picUri)
                            binding.authLetterImage.setImageBitmap(bitmap)
                        } catch (e: IOException) {
                            e.printStackTrace()
                        }
                    }
                }
            }
        } else if (requestCode == CAMERA_IMAGE_REQUEST && data != null) {
            startDialog(R.layout.file_uploaded_popup)
            bitmap = data.extras?.get("data") as Bitmap?
            try {
                binding.authLetterImage.setImageBitmap(bitmap)
                filePath = "camera_image.png"
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun uploadBitmap(bitmap: Bitmap) {
        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val requestUrl = Urls.carSignUp

        val builder = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)
        val imageName = System.currentTimeMillis()
        builder.addFormDataPart("authorized_letter_img", "$imageName.png", okhttp3.RequestBody.create("image/png".toMediaTypeOrNull(), getFileDataFromDrawable(bitmap)))

        val targetCarId = carId ?: sharedPreferences.getString("car_id", "") ?: ""
        val map = com.oncab.driver.Classes.AppData.getVehicleParams(this@AuthorizedLetterActivity, targetCarId).toMutableMap()
        map["driver_id"] = sharedPreferences.getString("driver_id", "") ?: ""
        for ((key, value) in map) { builder.addFormDataPart(key, value) }

        val requestBody = builder.build()
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postMultipart(requestUrl, requestBody)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val obj = JSONObject(response.body()?.string() ?: "")
                            val status = obj.getString("status")
                            if (status == "200") {
                                Toast.makeText(this@AuthorizedLetterActivity, "Upload Successful", Toast.LENGTH_SHORT).show()
                                openRegistrationCompleteDialog(R.layout.registration_complete_popup)
                            } else {
                                Toast.makeText(this@AuthorizedLetterActivity, obj.getString("message"), Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: JSONException) { e.printStackTrace() }
                    } else {
                        Toast.makeText(this@AuthorizedLetterActivity, "Error: ${response.code()}", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@AuthorizedLetterActivity, "Error: $e", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun openRegistrationCompleteDialog(layout: Int) {
        val dialogBuilder = AlertDialog.Builder(this)
        val layoutView = layoutInflater.inflate(layout, null)
        dialogBuilder.setView(layoutView)
        val okBtn2 = layoutView.findViewById<AppCompatButton>(R.id.okBtn2)

        okBtn2.setOnClickListener {
            val intent = Intent(this, LoginActivity::class.java)
            startActivity(intent)
            finishAffinity()
            alertDialog?.dismiss()
        }

        alertDialog = dialogBuilder.create()
        alertDialog?.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        alertDialog?.setCanceledOnTouchOutside(false)
        alertDialog?.show()
    }

    private fun getFileDataFromDrawable(bitmap: Bitmap): ByteArray {
        val byteArrayOutputStream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 80, byteArrayOutputStream)
        return byteArrayOutputStream.toByteArray()
    }
}







