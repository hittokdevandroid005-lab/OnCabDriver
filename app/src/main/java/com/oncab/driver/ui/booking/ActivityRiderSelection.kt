package com.oncab.driver.ui.booking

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
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.oncab.driver.databinding.ActivityRiderSelectionBinding
import org.json.JSONException
import com.oncab.driver.Network.Urls
import org.json.JSONObject
import timber.log.Timber
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ActivityRiderSelection : AppCompatActivity() {

    private lateinit var binding: ActivityRiderSelectionBinding
    private var phone: String? = null
    private var driverName = ""
    private var courierName = ""
    private var driverId = 0
    private var courierId = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRiderSelectionBinding.inflate(layoutInflater)
        setContentView(binding.root)

        phone = intent.getStringExtra("phone")
        Log.e("phone number", phone ?: "")

        getDriverTypes()

        binding.cardDriver.setOnClickListener {
            val preferences = getSharedPreferences("loginPref", MODE_PRIVATE)
            preferences.edit().apply {
                putString("driver_type_id", driverId.toString())
                putString("driver_type_name", driverName)
                apply()
            }

            Log.e("DRIVER_TYPE_DEBUG", "Saved Driver ID = $driverId")
            Log.e("DRIVER_TYPE_DEBUG", "Saved Driver Name = $driverName")

            startActivity(
                Intent(applicationContext, ActivityVehicleType::class.java).apply {
                    putExtra("phone", phone)
                    putExtra("type_id", driverId)
                    putExtra("type_name", driverName)
                }
            )
        }

        binding.cardCourier.setOnClickListener {
            showComingSoonDialog()
        }
    }

    private fun getDriverTypes() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverType, mapOf())
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val responseBody = response.body()?.string() ?: ""
                            Timber.tag("response").e(responseBody)
                            val `object` = JSONObject(responseBody)
                            val dataArray = `object`.getJSONArray("data")

                            if (dataArray.length() > 0) {
                                val driverObj = dataArray.getJSONObject(0)
                                driverId = driverObj.getInt("id")
                                driverName = driverObj.getString("name")
                                binding.txtDriver.text = driverName
                            }

                            if (dataArray.length() > 1) {
                                val courierObj = dataArray.getJSONObject(1)
                                courierId = courierObj.getInt("id")
                                courierName = courierObj.getString("name")
                                binding.txtCourier.text = courierName
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                            Toast.makeText(this@ActivityRiderSelection, "Internal error occurred. Please try again.", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Toast.makeText(this@ActivityRiderSelection, "Server is currently busy. Please try later.", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@ActivityRiderSelection, "Network error. Please check your connection.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showComingSoonDialog() {
        AlertDialog.Builder(this).apply {
            setTitle("Coming Soon!")
            setMessage("We're brewing up something awesome! This feature is currently in the workshop and will be rolling out to you very soon.")
            setPositiveButton("Got it!") { dialog, _ -> dialog.dismiss() }
        }.create().show()
    }
}







