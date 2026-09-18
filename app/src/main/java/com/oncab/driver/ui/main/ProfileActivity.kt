package com.oncab.driver.ui.main

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.oncab.driver.Network.Urls
import com.oncab.driver.databinding.ActivityProfileBinding
import org.json.JSONException
import org.json.JSONObject
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ProfileActivity : BaseActivity() {

    private lateinit var binding: ActivityProfileBinding
    private lateinit var sharedPreferences: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)

        binding.backBtn.setOnClickListener { finish() }

        // Initial data from intent if available
        intent.getStringExtra("name")?.let { binding.userName.text = it }
        intent.getStringExtra("mobile")?.let { binding.mobileNumber.text = it }
        intent.getStringExtra("email")?.let { binding.emailId.text = it }

        fetchProfileData()
    }

    private fun fetchProfileData() {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isEmpty()) return

        binding.progressBar.visibility = android.view.View.VISIBLE
        val url = "${Urls.driverprofile}?driver_id=$driverId"

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.getRequest(url)
                withContext(Dispatchers.Main) {
                    if (!isFinishing && !isDestroyed) {
                        try {
                            if (response.isSuccessful) {
                                val responseStr = response.body()?.string() ?: ""
                                Log.d("ProfileActivity", "Response: $responseStr")
                                val jsonObject = JSONObject(responseStr)
                                if (jsonObject.optString("status") == "200") {
                                    val dataElement = jsonObject.opt("data")
                                    val data = when (dataElement) {
                                        is JSONObject -> dataElement
                                        is org.json.JSONArray -> if (dataElement.length() > 0) dataElement.getJSONObject(0) else null
                                        else -> null
                                    }

                                    data?.let {
                                        val fName = it.optString("first_name", it.optString("name"))
                                        val lName = it.optString("last_name", "")
                                        val name = if (lName.isNotEmpty()) "$fName $lName" else fName
                                        val mobile = it.optString("mobile", it.optString("phone", it.optString("phone_number")))
                                        val email = it.optString("email", it.optString("driver_email"))

                                        binding.userName.text = name
                                        binding.mobileNumber.text = mobile
                                        binding.emailId.text = email
                                    }
                                    binding.progressBar.visibility = android.view.View.GONE
                                } else {
                                    if (jsonObject.optString("status") == "401") {
                                        showAlert("Session expired. Please log in again.")
                                    }
                                    binding.progressBar.visibility = android.view.View.GONE
                                }
                            } else {
                                binding.progressBar.visibility = android.view.View.GONE
                                fetchProfileDataPost(driverId)
                            }
                        } catch (e: Exception) {
                            binding.progressBar.visibility = android.view.View.GONE
                        }
                    }
                }
            } catch (ex: Exception) {
                withContext(Dispatchers.Main) {
                    if (!isFinishing && !isDestroyed) {
                        binding.progressBar.visibility = android.view.View.GONE
                        fetchProfileDataPost(driverId)
                    }
                }
            }
        }
    }

    private fun fetchProfileDataPost(driverId: String) {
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
                                        binding.userName.text = it.optString("name", "${it.optString("first_name")} ${it.optString("last_name")}")
                                        binding.mobileNumber.text = it.optString("mobile", it.optString("phone"))
                                        binding.emailId.text = it.optString("email")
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
                        Log.e("ProfileActivity", "POST fallback failed: $e")
                        binding.progressBar.visibility = android.view.View.GONE
                    }
                }
            }
        }
    }
}







