package com.oncab.driver.ui.wallet

import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.oncab.driver.Adapter.EarningAdapter
import com.oncab.driver.Model.EarningModel
import com.oncab.driver.Network.Urls
import com.oncab.driver.databinding.ActivityEarningHistory2Binding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

class TodayCompletedRidesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEarningHistory2Binding
    private lateinit var sharedPreferences: SharedPreferences
    private var adapter: EarningAdapter? = null
    private val todayRides = mutableListOf<EarningModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEarningHistory2Binding.inflate(layoutInflater)
        setContentView(binding.root)

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)

        binding.backBtn.setOnClickListener { finish() }
        
        binding.recyclerRides.layoutManager = LinearLayoutManager(this)

        fetchTodayRides()
    }

    private fun fetchTodayRides() {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isEmpty()) return

        binding.progressBar.visibility = View.VISIBLE
        binding.noDataTv.visibility = View.GONE

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverorderlist, mapOf("driver_id" to driverId))
                withContext(Dispatchers.Main) {
                    binding.progressBar.visibility = View.GONE
                    if (response.isSuccessful) {
                        val responseStr = response.body()?.string() ?: ""
                        val jsonObject = JSONObject(responseStr)
                        if (jsonObject.optString("status") == "200") {
                            val jsonArray = jsonObject.getJSONArray("data")
                            val todayDate = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(Date())
                            
                            todayRides.clear()
                            for (i in 0 until jsonArray.length()) {
                                val obj = jsonArray.getJSONObject(i)
                                val status = obj.optString("status").lowercase()
                                val date = obj.optString("date")
                                
                                // Filter for today and completed
                                val isToday = date.contains(todayDate, ignoreCase = true)
                                val isCompleted = status.contains("complete") || status.contains("deliver") || 
                                                 status.contains("success") || status == "1" || status.contains("approve")
                                
                                if (isToday && isCompleted) {
                                    todayRides.add(EarningModel(
                                        obj.optString("user_name"),
                                        obj.optString("booking_order_id"),
                                        obj.optString("amount"),
                                        obj.optString("source"),
                                        obj.optString("destination"),
                                        obj.optString("status"),
                                        date,
                                        obj.optString("source_lat"),
                                        obj.optString("source_long"),
                                        obj.optString("destination_lat"),
                                        obj.optString("destination_long")
                                    ))
                                }
                            }
                            
                            if (todayRides.isEmpty()) {
                                binding.noDataTv.visibility = View.VISIBLE
                            } else {
                                adapter = EarningAdapter(todayRides)
                                binding.recyclerRides.adapter = adapter
                            }
                        } else {
                            binding.noDataTv.visibility = View.VISIBLE
                        }
                    } else {
                        binding.noDataTv.visibility = View.VISIBLE
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    binding.progressBar.visibility = View.GONE
                    binding.noDataTv.visibility = View.VISIBLE
                    Log.e("TodayRides", "Error: ${e.message}")
                }
            }
        }
    }
}
