package com.oncab.driver.ui.unused

import com.oncab.driver.Activity.*
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Base64
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.oncab.driver.Network.Urls
import com.oncab.driver.databinding.ActivityKotlinTestBinding
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull

class KotlinTest : AppCompatActivity() {


    var imageFile: File? = null
    var bitmap: Bitmap? = null
    var filePath: String? = null
    var binding: ActivityKotlinTestBinding? = null
    var str = ArrayList<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityKotlinTestBinding.inflate(layoutInflater)
        //setContentView(binding.getRoot())

        str.add("Abc")
        str.add("cde")
        str.add("efg")

        val encodeByte: ByteArray = Base64.decode(str.get(0), Base64.DEFAULT)
        bitmap = BitmapFactory.decodeByteArray(encodeByte, 0, encodeByte.size)

        uploadBitmap(bitmap!!)


    }


    fun getPath(contentUri: Uri?): String? {
        var res: String? = null
        val proj = arrayOf(MediaStore.Images.Media.DATA)
        val cursor = contentResolver.query(contentUri!!, proj, "", null, "")
        if (cursor!!.moveToFirst()) {
            val column_index = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATA)
            res = cursor.getString(column_index)
        }
        cursor.close()
        return res
    }


    private fun uploadBitmap(bitmap: Bitmap) {
        val builder = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)
        val imageName = System.currentTimeMillis()
        builder.addFormDataPart("image", "$imageName.png", okhttp3.RequestBody.create("image/png".toMediaTypeOrNull(), getFileDataFromDrawable(bitmap)!!))
        builder.addFormDataPart("data", "text")

        val requestBody = builder.build()
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postMultipart(Urls.driversignup2, requestBody)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val obj = JSONObject(response.body()?.string() ?: "")
                            val status = obj.getString("status")
                            if (status == "200") {
                                startActivity(Intent(applicationContext, RegMainActivity::class.java))
                            } else {
                                Toast.makeText(applicationContext, "" + obj.getString("message"), Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                        }
                    } else {
                        Toast.makeText(applicationContext, "Error: ${response.code()}", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(applicationContext, "Error: $e", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun getFileDataFromDrawable(bitmap: Bitmap): ByteArray? {
        val byteArrayOutputStream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 80, byteArrayOutputStream)
        return byteArrayOutputStream.toByteArray()
    }

}






