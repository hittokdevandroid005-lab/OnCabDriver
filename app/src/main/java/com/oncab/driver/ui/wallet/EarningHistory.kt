package com.oncab.driver.ui.wallet

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*
import android.app.AlertDialog

import android.app.ProgressDialog
import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import com.oncab.driver.Adapter.EarningAdapter
import com.oncab.driver.Model.EarningModel
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityEarningHistoryBinding
import org.json.JSONException
import org.json.JSONObject
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import android.app.DatePickerDialog
import java.util.Calendar
import java.util.Locale

class EarningHistory : AppCompatActivity() {

    private lateinit var binding: ActivityEarningHistoryBinding
    private var adapter: EarningAdapter? = null
    private var categoryLists: MutableList<EarningModel> = ArrayList()
    private lateinit var sharedPreferences: SharedPreferences
    private var progressDialog: ProgressDialog? = null

    private var currentStatusFilter: String? = null
    private var currentDateFilter: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityEarningHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        progressDialog = ProgressDialog(this)

        binding.recEarningHis.layoutManager = LinearLayoutManager(applicationContext)
        val dividerItemDecoration = DividerItemDecoration(applicationContext, DividerItemDecoration.VERTICAL)
        ResourcesCompat.getDrawable(resources, R.drawable.recycler_divider, null)?.let {
            dividerItemDecoration.setDrawable(it)
        }
        binding.recEarningHis.addItemDecoration(dividerItemDecoration)
        
        binding.backBtn.setOnClickListener { finish() }
        
        binding.filterBtn.setOnClickListener {
            showDatePicker()
        }

        binding.tabLayout.addOnTabSelectedListener(object : com.google.android.material.tabs.TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: com.google.android.material.tabs.TabLayout.Tab?) {
                currentStatusFilter = when(tab?.position) {
                    0 -> null
                    1 -> "Completed"
                    2 -> "Cancel"
                    else -> null
                }
                adapter?.filter(currentDateFilter, currentStatusFilter)
            }
            override fun onTabUnselected(tab: com.google.android.material.tabs.TabLayout.Tab?) {}
            override fun onTabReselected(tab: com.google.android.material.tabs.TabLayout.Tab?) {}
        })

        getPlan()
    }

    private fun showDatePicker() {
        val calendar = Calendar.getInstance()
        val datePickerDialog = DatePickerDialog(this, { _, year, month, dayOfMonth ->
            val selectedCalendar = Calendar.getInstance()
            selectedCalendar.set(year, month, dayOfMonth)
            // Match the format "20 Jul 2026" or similar used in your API/UI
            val simpleDateFormat = java.text.SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
            val formattedDate = simpleDateFormat.format(selectedCalendar.time)
            
            Log.d("FILTER", "Filtering by date: $formattedDate")
            currentDateFilter = formattedDate
            adapter?.filter(currentDateFilter, currentStatusFilter)
            
            Toast.makeText(this, "Showing: $formattedDate", Toast.LENGTH_SHORT).show()
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH))
        
        datePickerDialog.setButton(DatePickerDialog.BUTTON_NEUTRAL, "Clear Filter") { _, _ ->
            currentDateFilter = null
            adapter?.filter(currentDateFilter, currentStatusFilter)
            Toast.makeText(this, "Filter cleared", Toast.LENGTH_SHORT).show()
        }
        
        datePickerDialog.show()
    }

    private fun getPlan() {
        progressDialog?.apply {
            setTitle("onCab Driver")
            setMessage("Please wait")
            show()
        }

        val driverId = sharedPreferences.getString("driver_id", "") ?: ""

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverorderlist, mapOf("driver_id" to driverId))
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val jsonObject = JSONObject(response.body()?.string() ?: "")
                            val status = jsonObject.getString("status")
                            val message = jsonObject.getString("message")
                            categoryLists.clear()
                            Log.e("Data", jsonObject.toString())

                            if (status.equals("200", ignoreCase = true)) {
                                val jsonArray = jsonObject.getJSONArray("data")
                                for (i in 0 until jsonArray.length()) {
                                    val obj = jsonArray.getJSONObject(i)
                                    val userName = obj.optString("user_name")
                                    val bookingOrderId = obj.optString("booking_order_id")
                                    val amount = obj.optString("amount")
                                    val source = obj.optString("source")
                                    val destination = obj.optString("destination")
                                    val status1 = obj.optString("status")
                                    val date = obj.optString("date")
                                    val sLat = obj.optString("source_lat")
                                    val sLong = obj.optString("source_long")
                                    val dLat = obj.optString("destination_lat")
                                    val dLong = obj.optString("destination_long")

                                    categoryLists.add(EarningModel(userName, bookingOrderId, amount, source, destination, status1, date, sLat, sLong, dLat, dLong))
                                }
                                progressDialog?.dismiss()
                                adapter = EarningAdapter(categoryLists)
                                binding.recEarningHis.adapter = adapter
                                
                                // Re-apply current filters if any
                                if (currentDateFilter != null || currentStatusFilter != null) {
                                    adapter?.filter(currentDateFilter, currentStatusFilter)
                                }

                                // Apply intent filters if present
                                val filterStatus = intent.getStringExtra("filter_status")
                                val filterToday = intent.getBooleanExtra("filter_today", false)
                                
                                if (filterStatus != null || filterToday) {
                                    var todayDate: String? = null
                                    if (filterToday) {
                                        todayDate = java.text.SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(java.util.Date())
                                    }
                                    
                                    currentDateFilter = todayDate
                                    currentStatusFilter = filterStatus
                                    adapter?.filter(currentDateFilter, currentStatusFilter)
                                    
                                    if (filterToday && filterStatus == "Completed") {
                                        binding.textView3.text = "Today's Completed Rides"
                                        binding.tabLayout.getTabAt(1)?.select()
                                    }

                                    if (adapter?.itemCount == 0) {
                                        binding.textView3.text = "Earnings History"
                                        currentDateFilter = null
                                        currentStatusFilter = null
                                        binding.tabLayout.getTabAt(0)?.select()
                                        adapter?.filter(null, null) 
                                        Toast.makeText(this@EarningHistory, "Showing all history", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            } else {
                                progressDialog?.dismiss()
                                Log.d("EarningHistory", "No data: $message")
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                            progressDialog?.dismiss()
                        }
                    } else {
                        progressDialog?.dismiss()
                        Log.e("EarningHistory", "HTTP Error: ${response.code()}")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    Log.e("EarningHistory", "Exception: ${e.message}")
                }
            }
        }
    }
}



