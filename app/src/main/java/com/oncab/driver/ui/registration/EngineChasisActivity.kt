package com.oncab.driver.ui.registration

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.oncab.driver.Classes.RegistrationFlowManager
import com.oncab.driver.Network.Urls
import com.oncab.driver.databinding.ActivityEngineChasisBinding
import org.json.JSONException
import org.json.JSONObject
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class EngineChasisActivity : BaseActivity() {

    private lateinit var binding: ActivityEngineChasisBinding
    private var carid: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityEngineChasisBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Get car_id from Intent
        carid = intent.getStringExtra("car_id")

        if (carid != null) {
            Toast.makeText(this, "$carid", Toast.LENGTH_SHORT).show()
        } else {
            Log.e("TAG", "car_id is null")
        }

        val sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val savedEngine = sharedPreferences.getString("car_engine_number", "")
        val savedChassis = sharedPreferences.getString("car_chassis_number", "")

        if (!savedEngine.isNullOrEmpty() && savedEngine != "PENDING") {
            binding.etEngineNo.setText(savedEngine)
        }
        if (!savedChassis.isNullOrEmpty() && savedChassis != "PENDING") {
            binding.etChasisNo.setText(savedChassis)
        }

        binding.nextFab.setOnClickListener {
            val hasChasis = binding.etChasisNo.text.toString().isNotEmpty()
            val hasEngine = binding.etEngineNo.text.toString().isNotEmpty()

            if (hasChasis && hasEngine) {
                uploadBitmap()
            } else if (!hasChasis) {
                Toast.makeText(this, "Please enter Chassis Number", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Please enter Engine Number", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun uploadBitmap() {
        val engineNo = binding.etEngineNo.text.toString()
        val chassisNo = binding.etChasisNo.text.toString()

        getSharedPreferences("loginPref", MODE_PRIVATE).edit()
            .putString("car_engine_number", engineNo)
            .putString("car_chassis_number", chassisNo)
            .apply()

        val map = com.oncab.driver.Classes.AppData.getVehicleParams(this@EngineChasisActivity, carid.toString()).toMutableMap()
        map["car_engine_number"] = engineNo
        map["car_chassis_number"] = chassisNo

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.carSignUp, map)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val obj = JSONObject(response.body()?.string() ?: "")
                            val status = obj.getString("status")
                            if (status == "200") {
                                val objectData = obj.getJSONObject("data")
                                val carId = objectData.getString("car_id")
                                val nextIntent = RegistrationFlowManager.getNextActivity(this@EngineChasisActivity)
                                if (nextIntent != null) {
                                    nextIntent.putExtra("car_id", carId)
                                    startActivity(nextIntent)
                                }
                            } else {
                                Toast.makeText(this@EngineChasisActivity, obj.getString("message"), Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: JSONException) { e.printStackTrace() }
                    } else {
                        Toast.makeText(this@EngineChasisActivity, "Error: ${response.code()}", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@EngineChasisActivity, "Error: $e", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}







