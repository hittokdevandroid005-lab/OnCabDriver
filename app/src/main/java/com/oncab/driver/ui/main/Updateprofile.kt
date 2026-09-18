package com.oncab.driver.ui.main

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.app.ProgressDialog
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.UpdateDriverDetailsLayoutBinding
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

class Updateprofile : BaseActivity() {

    private lateinit var binding: UpdateDriverDetailsLayoutBinding
    private var imageFile: File? = null
    private var bitmap: Bitmap? = null
    private var filePath: String? = null
    private lateinit var sharedPreferences: SharedPreferences
    private var progressDialog: ProgressDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = UpdateDriverDetailsLayoutBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.driverId.text = intent.getStringExtra("id")
        binding.etDriverPhone.setText(intent.getStringExtra("phone"))
        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        progressDialog = ProgressDialog(this)

        binding.ivProfile.setOnClickListener {
            uploadProfilePic()
        }

        binding.closeBtn.setOnClickListener {
            finish()
        }

        binding.updateBtn.setOnClickListener {
            uploadBitmap(bitmap)
        }

        fetchCurrentProfile()
    }

    private fun fetchCurrentProfile() {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isEmpty()) return

        binding.progressBar.visibility = android.view.View.VISIBLE
        
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverprofile, mapOf("driver_id" to driverId))
                withContext(Dispatchers.Main) {
                    if (!isFinishing && !isDestroyed) {
                        try {
                            binding.progressBar.visibility = android.view.View.GONE
                            if (response.isSuccessful) {
                                val responseStr = response.body()?.string() ?: ""
                                val jsonObject = JSONObject(responseStr)
                                if (jsonObject.optString("status") == "200") {
                                    val dataElement = jsonObject.opt("data")
                                    val data = when (dataElement) {
                                        is JSONObject -> dataElement
                                        is org.json.JSONArray -> if (dataElement.length() > 0) dataElement.getJSONObject(0) else null
                                        else -> null
                                    }

                                    data?.let {
                                        binding.etDriverName.setText(it.optString("first_name", it.optString("name")))
                                        binding.etDriverEmail.setText(it.optString("email", it.optString("driver_email")))
                                        binding.etDriverAddress.setText(it.optString("address", it.optString("driver_address")))
                                        
                                        val photo = it.optString("photo", it.optString("profile_image"))
                                        if (photo.isNotEmpty()) {
                                            com.bumptech.glide.Glide.with(this@Updateprofile)
                                                .load(photo)
                                                .placeholder(R.drawable.profile_user)
                                                .into(binding.driverProfilePic)
                                        }
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                            binding.progressBar.visibility = android.view.View.GONE
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (!isFinishing && !isDestroyed) {
                        Log.e("Updateprofile", "Error fetching profile: $e") 
                        binding.progressBar.visibility = android.view.View.GONE
                    }
                }
            }
        }
    }

    private fun uploadProfilePic() {
        val intent = Intent(Intent.ACTION_PICK)
        intent.type = "image/*"
        startActivityForResult(intent, PICK_IMAGE_REQUEST)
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

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode == RESULT_OK && data != null && data.data != null) {
            when (requestCode) {
                PICK_IMAGE_REQUEST -> {
                    val picUri = data.data!!
                    filePath = getPath(picUri)
                    if (filePath != null) {
                        imageFile = File(filePath!!)
                        try {
                            bitmap = MediaStore.Images.Media.getBitmap(contentResolver, picUri)
                            binding.driverProfilePic.setImageBitmap(bitmap)
                        } catch (e: IOException) {
                            e.printStackTrace()
                        }
                    }
                }
            }
        }
    }

    private fun uploadBitmap(bitmap: Bitmap?) {
        progressDialog?.apply {
            setTitle("OnCab Driver")
            setMessage("Please wait..")
            show()
        }

        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        val name = binding.etDriverName.text.toString()
        val email = binding.etDriverEmail.text.toString()
        val address = binding.etDriverAddress.text.toString()
        val phone = binding.etDriverPhone.text.toString().replace("+91", "").replace(" ", "").trim()

        val builder = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)
        builder.addFormDataPart("driver_id", driverId)
        builder.addFormDataPart("id", driverId)
        builder.addFormDataPart("driverId", driverId)
        builder.addFormDataPart("owner_id", driverId)
        builder.addFormDataPart("name", name)
        builder.addFormDataPart("first_name", name)
        builder.addFormDataPart("email", email)
        builder.addFormDataPart("address", address)
        builder.addFormDataPart("driver_address", address)
        builder.addFormDataPart("mobile", phone)

        bitmap?.let {
            val fileData = getFileDataFromDrawable(it)
            val requestFile = okhttp3.RequestBody.create("image/png".toMediaTypeOrNull(), fileData)
            builder.addFormDataPart("photo", "${System.currentTimeMillis()}.png", requestFile)
            builder.addFormDataPart("profile_image", "${System.currentTimeMillis()}.png", requestFile)
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postMultipart(Urls.driverupdateprofile, builder.build())
                withContext(Dispatchers.Main) {
                    if (!isFinishing && !isDestroyed) {
                        if (response.isSuccessful) {
                            try {
                                val responseStr = response.body()?.string() ?: ""
                                Log.d("UPDATE_RESPONSE", responseStr)
                                val obj = JSONObject(responseStr)
                                if (obj.optString("status") == "200") {
                                    progressDialog?.dismiss()
                                    Toast.makeText(applicationContext, "Profile updated successfully", Toast.LENGTH_SHORT).show()
                                    finish()
                                } else {
                                    progressDialog?.dismiss()
                                    val errorMsg = when(obj.optString("status")) {
                                        "400" -> "Invalid details. Please check and try again."
                                        "401" -> "Session expired. Please login again."
                                        else -> "Update failed. Please try later."
                                    }
                                    showAlert(errorMsg)
                                }
                            } catch (e: Exception) {
                                e.printStackTrace()
                                progressDialog?.dismiss()
                                showAlert("Technical error occurred while updating.")
                            }
                        } else {
                            progressDialog?.dismiss()
                            showAlert("Server communication error. Please retry.")
                        }
                    }
                }
            } catch (ex: Exception) {
                withContext(Dispatchers.Main) {
                    if (!isFinishing && !isDestroyed) {
                        progressDialog?.dismiss()
                        showAlert("Network connectivity issue. Please check your internet.")
                    }
                }
            }
        }
    }

    private fun getFileDataFromDrawable(bitmap: Bitmap): ByteArray {
        val bos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 80, bos)
        return bos.toByteArray()
    }

    companion object {
        private const val PICK_IMAGE_REQUEST = 103
    }
}







