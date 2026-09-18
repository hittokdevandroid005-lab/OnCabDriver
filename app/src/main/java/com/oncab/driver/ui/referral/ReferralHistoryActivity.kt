package com.oncab.driver.ui.referral

import android.app.ProgressDialog
import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.oncab.driver.Adapter.ReferralHistoryAdapter
import com.oncab.driver.Model.ReferralHistoryModel
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityReferralHistoryBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

class ReferralHistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityReferralHistoryBinding
    private lateinit var sharedPreferences: SharedPreferences
    private var progressDialog: ProgressDialog? = null
    private val referralList = mutableListOf<ReferralHistoryModel>()
    private var adapter: ReferralHistoryAdapter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReferralHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        progressDialog = ProgressDialog(this)

        binding.backBtn.setOnClickListener { finish() }

        binding.recycler.layoutManager = LinearLayoutManager(this)
        adapter = ReferralHistoryAdapter(referralList)
        binding.recycler.adapter = adapter

        fetchReferralHistory()
    }

    private fun fetchReferralHistory() {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isEmpty()) return

        progressDialog?.apply {
            setTitle("OnCab Driver")
            setMessage("Loading referral history...")
            setCancelable(false)
            show()
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(
                    Urls.referralHistory,
                    mapOf("driver_id" to driverId)
                )

                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    if (response.isSuccessful) {
                        val responseStr = response.body()?.string() ?: ""
                        Log.d("REFERRAL_HISTORY", "Response: $responseStr")
                        
                        try {
                            val jsonObject = JSONObject(responseStr)
                            val status = jsonObject.optString("status")
                            
                            if (status == "200") {
                                // Update summary cards with robust fallbacks
                                val totalReferrals = jsonObject.optString("total_referral", 
                                                    jsonObject.optString("referral_count", "0"))
                                val totalEarnings = jsonObject.optString("total_earning", 
                                                    jsonObject.optString("referral_total_amount", "0"))
                                
                                binding.totalReferralCount.text = totalReferrals
                                binding.totalReferralEarnings.text = "₹ $totalEarnings"
                                
                                // Parse list with fallbacks for common backend keys
                                val dataArray = jsonObject.optJSONArray("data") ?: jsonObject.optJSONArray("records")
                                referralList.clear()
                                
                                if (dataArray != null && dataArray.length() > 0) {
                                    for (i in 0 until dataArray.length()) {
                                        val obj = dataArray.getJSONObject(i)
                                        referralList.add(
                                            ReferralHistoryModel(
                                                name = obj.optString("name", obj.optString("user_name")),
                                                phone = obj.optString("phone", obj.optString("mobile")),
                                                status = obj.optString("status"),
                                                amount = obj.optString("amount"),
                                                date = obj.optString("date", obj.optString("created_at"))
                                            )
                                        )
                                    }
                                    binding.recycler.visibility = View.VISIBLE
                                    binding.tvEmpty.visibility = View.GONE
                                    adapter?.notifyDataSetChanged()
                                } else {
                                    binding.recycler.visibility = View.GONE
                                    binding.tvEmpty.visibility = View.VISIBLE
                                }
                            } else {
                                // Removed Toast as requested
                                binding.recycler.visibility = View.GONE
                                binding.tvEmpty.visibility = View.VISIBLE
                            }
                        } catch (e: JSONException) {
                            Log.e("REFERRAL_HISTORY", "Parse error: ${e.message}")
                            binding.recycler.visibility = View.GONE
                            binding.tvEmpty.visibility = View.VISIBLE
                        }
                    } else {
                        Toast.makeText(this@ReferralHistoryActivity, "Server Error: ${response.code()}", Toast.LENGTH_SHORT).show()
                        binding.recycler.visibility = View.GONE
                        binding.tvEmpty.visibility = View.VISIBLE
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    Log.e("REFERRAL_HISTORY", "Network error: ${e.message}")
                    Toast.makeText(this@ReferralHistoryActivity, "Network Error", Toast.LENGTH_SHORT).show()
                    binding.recycler.visibility = View.GONE
                    binding.tvEmpty.visibility = View.VISIBLE
                }
            }
        }
    }
}
