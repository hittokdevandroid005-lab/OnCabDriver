package com.oncab.driver.ui.registration

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.app.DatePickerDialog
import android.content.SharedPreferences
import android.os.Bundle
import android.text.format.DateFormat
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.oncab.driver.Adapter.UsageAdapter
import com.oncab.driver.Model.UsageModel
import com.oncab.driver.Network.Urls
import com.oncab.driver.databinding.ActivityUsageDetailsBinding
import org.json.JSONException
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*
import kotlin.collections.ArrayList
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class UsesDetalsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityUsageDetailsBinding
    private lateinit var adapter: UsageAdapter
    private val usageList = ArrayList<UsageModel>()
    private lateinit var sharedPreferences: SharedPreferences

    private val apiDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val displayDateFormat = SimpleDateFormat("d MMM yyyy", Locale.US)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityUsageDetailsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)

        binding.backBtn.setOnClickListener { onBackPressed() }
        binding.fromDateBtn.setOnClickListener { fromDatePicker() }
        binding.toDateBtn.setOnClickListener { toDatePicker() }
        binding.search.setOnClickListener { fetchUsageData() }

        // Set default dates: from 7 days ago to today
        val calendar = Calendar.getInstance()
        val today = calendar.time
        calendar.add(Calendar.DAY_OF_YEAR, -7)
        val sevenDaysAgo = calendar.time

        binding.fromDateText.text = displayDateFormat.format(sevenDaysAgo)
        binding.toDateText.text = displayDateFormat.format(today)

        setupRecyclerView()
        
        // Load initial data
        fetchUsageData()
    }

    private fun setupRecyclerView() {
        binding.recycler.layoutManager = LinearLayoutManager(this)
        adapter = UsageAdapter(usageList)
        binding.recycler.adapter = adapter
    }

    private fun fetchUsageData() {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isEmpty()) {
            Toast.makeText(this, "Driver ID not found", Toast.LENGTH_SHORT).show()
            return
        }

        val fromDateStr = binding.fromDateText.text.toString()
        val toDateStr = binding.toDateText.text.toString()

        // Convert display dates to API format (yyyy-MM-dd)
        var apiFromDate = fromDateStr
        var apiToDate = toDateStr
        try {
            val fromDate = displayDateFormat.parse(fromDateStr)
            val toDate = displayDateFormat.parse(toDateStr)
            if (fromDate != null) apiFromDate = apiDateFormat.format(fromDate)
            if (toDate != null) apiToDate = apiDateFormat.format(toDate)
        } catch (e: Exception) {
            Log.e("UsageDetails", "Date parse error: ${e.message}")
        }

        val params = mapOf(
            "driver_id" to driverId,
            "from_date" to apiFromDate,
            "to_date" to apiToDate
        )
        
        Log.e("UsageDetails", "Fetching usage with params: $params")

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.weekly_earning, params)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val responseBody = response.body()?.string() ?: ""
                            Log.e("UsageDetails", "Response: $responseBody")
                            val jsonObject = JSONObject(responseBody)
                            val status = jsonObject.optString("status")
                            if (status.equals("200", ignoreCase = true)) {
                                usageList.clear()
                                
                                val jsonArray = jsonObject.optJSONArray("data")
                                if (jsonArray != null && jsonArray.length() > 0) {
                                    binding.recycler.visibility = View.VISIBLE
                                    binding.noDataText.visibility = View.GONE
                                    for (i in 0 until jsonArray.length()) {
                                        val obj = jsonArray.getJSONObject(i)
                                        usageList.add(UsageModel(
                                            obj.optString("date"),
                                            obj.optString("online_time"),
                                            obj.optString("offline_time"),
                                            obj.optString("service_time"),
                                            obj.optString("total_trips"),
                                            obj.optString("earning")
                                        ))
                                    }
                                } else {
                                    binding.recycler.visibility = View.GONE
                                    binding.noDataText.visibility = View.VISIBLE
                                }
                                adapter.notifyDataSetChanged()
                            } else {
                                usageList.clear()
                                adapter.notifyDataSetChanged()
                                binding.recycler.visibility = View.GONE
                                binding.noDataText.visibility = View.VISIBLE
                                val message = jsonObject.optString("message", "No data found")
                                
                                // Handle "Object Not Found" gracefully as "No data"
                                if (message.contains("not found", ignoreCase = true) || message.contains("no data", ignoreCase = true)) {
                                    binding.noDataText.text = "No usage data found for this period"
                                } else {
                                    Toast.makeText(this@UsesDetalsActivity, message, Toast.LENGTH_SHORT).show()
                                }
                            }
                        } catch (e: JSONException) {
                            Log.e("UsageDetails", "Parsing error", e)
                            Toast.makeText(this@UsesDetalsActivity, "Data format error", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Log.e("UsageDetails", "HTTP Error: ${response.code()}")
                        Toast.makeText(this@UsesDetalsActivity, "Server Error: ${response.code()}", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Log.e("UsageDetails", "Network error", e)
                    Toast.makeText(this@UsesDetalsActivity, "Network error", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun toDatePicker() {
        val calendar = Calendar.getInstance()
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH)
        val date = calendar.get(Calendar.DATE)

        DatePickerDialog(this, { _, y, m, d ->
            val cal = Calendar.getInstance().apply {
                set(Calendar.YEAR, y)
                set(Calendar.MONTH, m)
                set(Calendar.DATE, d)
            }
            binding.toDateText.text = displayDateFormat.format(cal.time)
        }, year, month, date).show()
    }

    private fun fromDatePicker() {
        val calendar = Calendar.getInstance()
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH)
        val date = calendar.get(Calendar.DATE)

        DatePickerDialog(this, { _, y, m, d ->
            val cal = Calendar.getInstance().apply {
                set(Calendar.YEAR, y)
                set(Calendar.MONTH, m)
                set(Calendar.DATE, d)
            }
            binding.fromDateText.text = displayDateFormat.format(cal.time)
        }, year, month, date).show()
    }
}







