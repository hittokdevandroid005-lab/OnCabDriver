package com.oncab.driver.ui.registration

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.activity.result.contract.ActivityResultContracts
import java.io.ByteArrayOutputStream
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.chip.ChipGroup
import com.oncab.driver.Classes.RegistrationFlowManager
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityCarColorBinding
import org.json.JSONException
import org.json.JSONObject
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull

class CarColorActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCarColorBinding
    private var carid: String = ""
    private var numberPlateBitmap: Bitmap? = null

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) {
        if (it != null) {
            binding.numberPlateImage.setImageURI(it)
            val drawable = binding.numberPlateImage.drawable as BitmapDrawable
            numberPlateBitmap = drawable.bitmap
        }
    }
    private var chipText: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityCarColorBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Get Intent Data
        carid = intent.getStringExtra("car_id").toString()

        Log.e("CAR_ID", carid)

        binding.numberPlateImage.setOnClickListener {
            pickImage.launch("image/*")
        }

        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val savedColor = sharedPreferences.getString("car_color", "")
        
        if (!savedColor.isNullOrEmpty() && savedColor != "PENDING") {
            binding.etCarColor.setText(savedColor)
            // Optional: You could also iterate over chipGroup to select the matching chip
        }

        binding.nextFab.setOnClickListener {

            if (binding.etCarColor.text.toString().isNotEmpty() && numberPlateBitmap != null) {
                uploadBitmap()
            } else if (numberPlateBitmap == null) {
                Toast.makeText(
                    this,
                    "Please upload number plate image",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                Toast.makeText(
                    this,
                    "Select your car color",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        // Chip Selection
        binding.chpGroup.setOnCheckedChangeListener { _: ChipGroup, checkedId: Int ->

            when (checkedId) {

                R.id.chipWhite -> {
                    chipText = binding.chipWhite.text.toString()
                }

                R.id.chipBlack -> {
                    chipText = binding.chipBlack.text.toString()
                }

                R.id.chipBlue -> {
                    chipText = binding.chipBlue.text.toString()
                }

                R.id.chipBrown -> {
                    chipText = binding.chipBrown.text.toString()
                }

                R.id.chipGray -> {
                    chipText = binding.chipGray.text.toString()
                }

                R.id.chipOrange -> {
                    chipText = binding.chipOrange.text.toString()
                }

                R.id.chipRed -> {
                    chipText = binding.chipRed.text.toString()
                }

                R.id.chipSilver -> {
                    chipText = binding.chipSilver.text.toString()
                }
            }

            binding.etCarColor.setText(chipText)
        }
    }

    private fun uploadBitmap() {
        val builder = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)
        numberPlateBitmap?.let {
            val bos = ByteArrayOutputStream()
            it.compress(Bitmap.CompressFormat.PNG, 80, bos)
            builder.addFormDataPart("number_plate_img", "number_plate.png", okhttp3.RequestBody.create("image/png".toMediaTypeOrNull(), bos.toByteArray()))
        }

        val color = binding.etCarColor.text.toString()
        getSharedPreferences("loginPref", MODE_PRIVATE).edit()
            .putString("car_color", color)
            .apply()

        val map = com.oncab.driver.Classes.AppData.getVehicleParams(this@CarColorActivity, carid).toMutableMap()
        map["car_color"] = color
        for ((key, value) in map) { builder.addFormDataPart(key, value) }

        val requestBody = builder.build()
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postMultipart(com.oncab.driver.Network.Urls.carSignUp, requestBody)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val obj = JSONObject(response.body()?.string() ?: "")
                            val status = obj.getString("status")
                            if (status == "200") {
                                val objectData = obj.getJSONObject("data")
                                val carId = objectData.getString("car_id")
                                val nextIntent = RegistrationFlowManager.getNextActivity(this@CarColorActivity)
                                if (nextIntent != null) {
                                    nextIntent.putExtra("car_id", carId)
                                    startActivity(nextIntent)
                                }
                            } else {
                                Toast.makeText(this@CarColorActivity, obj.getString("message"), Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: JSONException) { e.printStackTrace() }
                    } else {
                        Toast.makeText(this@CarColorActivity, "Error: ${response.code()}", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@CarColorActivity, "Error: $e", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}







