package com.oncab.driver.ui.wallet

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
import androidx.core.content.res.ResourcesCompat
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import com.oncab.driver.Adapter.HistoryAdapter
import com.oncab.driver.Model.HistoryModel
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityRechargeHistoryBinding
import org.json.JSONException
import org.json.JSONObject
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RechargeHistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRechargeHistoryBinding
    private var adapter: HistoryAdapter? = null
    private var categoryLists: MutableList<HistoryModel> = ArrayList()
    private lateinit var sharedPreferences: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRechargeHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        binding.backBtn.setOnClickListener { finish() }

        binding.rechargeHistoryRecycler.layoutManager = LinearLayoutManager(applicationContext)
        val dividerItemDecoration = DividerItemDecoration(applicationContext, DividerItemDecoration.VERTICAL)
        ResourcesCompat.getDrawable(resources, R.drawable.recycler_divider, null)?.let {
            dividerItemDecoration.setDrawable(it)
        }
        binding.rechargeHistoryRecycler.addItemDecoration(dividerItemDecoration)
        getPlan()
    }

    private fun getPlan() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverhistory, mapOf("driver_id" to (sharedPreferences.getString("driver_id", "") ?: "")))
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val jsonObject = JSONObject(response.body()?.string() ?: "")
                            val status = jsonObject.getString("status")
                            categoryLists.clear()
                            Log.e("Data", jsonObject.toString())

                            if (status.equals("200", ignoreCase = true)) {
                                val jsonArray = jsonObject.getJSONArray("data")
                                for (i in 0 until jsonArray.length()) {
                                    val obj = jsonArray.getJSONObject(i)
                                    categoryLists.add(HistoryModel(
                                        obj.optString("id"),
                                        obj.optString("recharge_name"),
                                        obj.optString("amount"),
                                        obj.optString("method").takeIf { it != "null" } ?: "N/A",
                                        obj.optString("generate_recharge_id", obj.optString("transaction_id")),
                                        obj.optString("order_date"),
                                        obj.optString("date"),
                                        obj.optString("status")
                                    ))
                                }
                                adapter = HistoryAdapter(categoryLists)
                                binding.rechargeHistoryRecycler.adapter = adapter
                            } else {
                                val msg = jsonObject.optString("message", "No recharge history found")
                                Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                        }
                    } else {
                        Toast.makeText(applicationContext, "Error: ${response.code()}", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(applicationContext, e.toString(), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}







