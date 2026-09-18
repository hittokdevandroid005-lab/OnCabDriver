package com.oncab.driver.ui.wallet

import android.app.ProgressDialog
import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.oncab.driver.Adapter.IncentiveAdapter
import com.oncab.driver.Model.IncentiveModel
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityIncentiveBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

class IncentiveActivity : AppCompatActivity() {

    private lateinit var binding: ActivityIncentiveBinding
    private lateinit var sharedPreferences: SharedPreferences
    private var progressDialog: ProgressDialog? = null
    private var currentCompletedRides: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityIncentiveBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        progressDialog = ProgressDialog(this)
        
        binding.backBtn.setOnClickListener { finish() }
        
        binding.recycler.layoutManager = LinearLayoutManager(this)

        fetchData()
    }

    private fun fetchData() {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        // Get vehicle_type_id strictly from sharedPreferences as saved during login/registration
        val vehicleTypeId = sharedPreferences.getString("vehicle_type_id", "") ?: ""

        if (driverId.isEmpty() || vehicleTypeId.isEmpty()) {
            Log.e("INCENTIVE_API", "Missing Driver ID ($driverId) or Vehicle Type ID ($vehicleTypeId)")
            Toast.makeText(this, "Profile information missing. Please log in again.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        Log.d("INCENTIVE_API", "Fetching for Driver: $driverId, VehicleType: $vehicleTypeId")

        progressDialog?.apply {
            setMessage("Loading incentives...")
            setCancelable(false)
            show()
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // The driver-incentive API provides all necessary trip counts (complete_trip, number_trip)
                // so we no longer need to fetch the profile data separately for progress.
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverIncentive, mapOf(
                    "driver_id" to driverId,
                    "vehicle_type_id" to vehicleTypeId
                ))

                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    if (response.isSuccessful) {
                        val responseStr = response.body()?.string() ?: ""
                        Log.d("INCENTIVE_API", "Response: $responseStr")
                        parseIncentives(responseStr)
                    } else {
                        Log.e("INCENTIVE_API", "Error Code: ${response.code()}")
                        Toast.makeText(this@IncentiveActivity, "Server Error: ${response.code()}", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    Log.e("INCENTIVE", "Error: ${e.message}")
                    Toast.makeText(this@IncentiveActivity, "Connection error", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun parseIncentives(jsonStr: String) {
        try {
            val jsonObject = JSONObject(jsonStr)
            
            // New structure: data array contains all incentives
            val dataArray = jsonObject.optJSONArray("data")
            val activeObj = jsonObject.optJSONObject("active_incentive")

            val incentiveList = mutableListOf<IncentiveModel>()

            if (dataArray != null && dataArray.length() > 0) {
                for (i in 0 until dataArray.length()) {
                    val obj = dataArray.getJSONObject(i)
                    
                    incentiveList.add(IncentiveModel(
                        id = obj.optInt("id"),
                        vehicle_type_id = obj.optInt("vehicle_type_id", 1),
                        name = obj.optString("name", "Offer"),
                        amount = obj.optString("amount", "0"),
                        start_date = obj.optString("start_day", obj.optString("start_date", "")),
                        end_date = obj.optString("end_date", ""),
                        number = obj.optString("number_trip", "0"),
                        desc = obj.optString("desc", ""),
                        status = obj.optString("status", ""),
                        complete_trip = obj.optString("complete_trip", "0"),
                        number_trip = obj.optString("number_trip", "0"),
                        remain_trip = obj.optString("remain_trip", "0"),
                        can_claim = obj.optBoolean("can_claim", false)
                    ))
                }
            }

            // Update Header with the "active_incentive" from API
            if (activeObj != null) {
                binding.textView43.text = activeObj.optString("name")
                
                val startDay = activeObj.optString("start_day")
                val endDate = activeObj.optString("end_date")
                binding.timeLimit.visibility = View.VISIBLE
                binding.timeLimit.text = "$startDay - $endDate"

                val target = activeObj.optInt("number_trip", 0)
                val completed = activeObj.optInt("complete_trip", 0)
                val remaining = activeObj.optInt("remain_trip", 0)
                val amount = activeObj.optString("amount", "0")
                
                if (remaining > 0) {
                    binding.tripsNotification.text = "Complete $remaining more trips to earn ₹$amount and unlock another offer"
                } else if (activeObj.optBoolean("can_claim", false)) {
                    binding.tripsNotification.text = "Congratulations! Target achieved. Claim ₹$amount now!"
                } else if (activeObj.optString("status") == "Claimed") {
                    binding.tripsNotification.text = "You have already claimed ₹$amount for this offer."
                } else {
                    binding.tripsNotification.text = "Congratulations! You completed $completed trips. Earn ₹$amount now!"
                }
                
                binding.textView50.visibility = View.VISIBLE
                binding.detailsLayout.visibility = View.VISIBLE
            } else if (incentiveList.isNotEmpty()) {
                // Fallback to first item if no active_incentive object
                val first = incentiveList[0]
                binding.textView43.text = first.name
                binding.timeLimit.text = "${first.start_date} - ${first.end_date}"
                binding.timeLimit.visibility = View.VISIBLE
            } else {
                binding.textView43.text = "Incentives"
                binding.timeLimit.text = "No active quest"
                binding.tripsNotification.text = "No active incentive offers at the moment."
                binding.textView50.visibility = View.GONE
                binding.detailsLayout.visibility = View.GONE
            }

            // Show recycler
            if (incentiveList.isNotEmpty()) {
                binding.recycler.visibility = View.VISIBLE
                binding.recycler.adapter = IncentiveAdapter(incentiveList, currentCompletedRides) { item ->
                    claimIncentive(item)
                }
            } else {
                binding.recycler.visibility = View.GONE
            }

        } catch (e: Exception) {
            Log.e("INCENTIVE", "Parse error: ${e.message}")
        }
    }

    private fun claimIncentive(item: IncentiveModel) {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        
        progressDialog?.apply {
            setMessage("Claiming incentive...")
            show()
        }
        
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val params = mapOf("driver_id" to driverId, "incentive_id" to item.id.toString())
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.claimDriverIncentive, params)
                
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    if (response.isSuccessful) {
                        val responseStr = response.body()?.string() ?: ""
                        val json = JSONObject(responseStr)
                        if (json.optString("status") == "200") {
                            Toast.makeText(this@IncentiveActivity, json.optString("message", "Success!"), Toast.LENGTH_LONG).show()
                            fetchData() // Refresh list
                        } else {
                            Toast.makeText(this@IncentiveActivity, json.optString("message", "Failed to claim"), Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Toast.makeText(this@IncentiveActivity, "Server Error", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    Toast.makeText(this@IncentiveActivity, "Network error", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
