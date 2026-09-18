package com.oncab.driver.ui.wallet

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.app.ProgressDialog
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import com.oncab.driver.Adapter.RechargePlanAdapter
import com.oncab.driver.Model.RechargePlanModel
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityRechargePlanBinding
import org.json.JSONException
import org.json.JSONObject
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RechargePlanActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRechargePlanBinding
    private var adapter: RechargePlanAdapter? = null
    private var categoryLists: MutableList<RechargePlanModel> = ArrayList()
    private var progressDialog: ProgressDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRechargePlanBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.backBtn.setOnClickListener { finish() }

        progressDialog = ProgressDialog(this).apply {
            setTitle("onCab Driver")
            setMessage("Please wait")
            show()
        }

        binding.rechargePlanRecycler.layoutManager = LinearLayoutManager(applicationContext)
        val dividerItemDecoration = DividerItemDecoration(applicationContext, DividerItemDecoration.VERTICAL)
        getDrawable(R.drawable.recycler_divider)?.let { dividerItemDecoration.setDrawable(it) }
        binding.rechargePlanRecycler.addItemDecoration(dividerItemDecoration)
        getPlan()
    }
    private fun getPlan() {
        val preferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        val driverId = preferences.getString("driver_id", "") ?: ""

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.rechargePlan, mapOf("driver_id" to driverId))
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val jsonObject = JSONObject(response.body()?.string() ?: "")
                            val status = jsonObject.getString("status")
                            categoryLists.clear()
                            Log.e("Data", jsonObject.toString())

                            if (status.equals("200", ignoreCase = true)) {
                                progressDialog?.dismiss()
                                // LAST RECHARGE
                                val lastRecharge = jsonObject.getJSONObject("last_recharge")
                                binding.todayEarning.text = "₹ ${lastRecharge.getString("amount")}"
                                binding.planDetails.text = "${lastRecharge.getString("name")} "
                                binding.textViewA.text = "${lastRecharge.getString("validity_day")} days • "
                                binding.textViewB.text=  "${lastRecharge.getString("remaining_hours")} hrs left"

                                // PLAN LIST
                                val jsonArray = jsonObject.getJSONArray("data")
                                for (i in 0 until jsonArray.length()) {
                                    val obj = jsonArray.getJSONObject(i)
                                    categoryLists.add(
                                        RechargePlanModel(
                                            obj.optString("id", ""),
                                            obj.optString("name", ""),
                                            obj.optString("amount", "0"),
                                            obj.optString("net_amount", "0"),
                                            obj.optString("gst", "0"),
                                            obj.optString("gst_amount", "0"),
                                            obj.optString("gst_type", ""),
                                            obj.optString("description", ""),
                                            obj.optString("validity_day", "0"),
                                            obj.optString("validity_hours", "0"),
                                            obj.optString("offer_available", "")
                                        )
                                    )
                                }

                                val friendId = intent.getStringExtra("friend_id")
                                adapter = RechargePlanAdapter(categoryLists, friendId)
                                binding.rechargePlanRecycler.adapter = adapter
                            } else {
                                val msg = jsonObject.optString("message", "No recharge plans found")
                                Toast.makeText(this@RechargePlanActivity, msg, Toast.LENGTH_SHORT).show()
                                progressDialog?.dismiss()
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                        }
                    } else {
                        Toast.makeText(this@RechargePlanActivity, "Error: ${response.code()}", Toast.LENGTH_SHORT).show()
                        progressDialog?.dismiss()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@RechargePlanActivity, e.toString(), Toast.LENGTH_SHORT).show()
                    progressDialog?.dismiss()
                }
            }
        }
    }
}







