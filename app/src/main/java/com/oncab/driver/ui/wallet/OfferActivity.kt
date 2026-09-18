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
import com.oncab.driver.Adapter.OfferAdapter
import com.oncab.driver.Model.OfferModel
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityOfferBinding
import org.json.JSONException
import org.json.JSONObject
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OfferActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOfferBinding
    private var adapter: OfferAdapter? = null
    private var categoryLists: MutableList<OfferModel> = ArrayList()
    private lateinit var sharedPreferences: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOfferBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        binding.backBtn.setOnClickListener { finish() }

        binding.recyclerOffer.layoutManager = LinearLayoutManager(applicationContext)
        val dividerItemDecoration = DividerItemDecoration(applicationContext, DividerItemDecoration.VERTICAL)
        ResourcesCompat.getDrawable(resources, R.drawable.recycler_divider, null)?.let {
            dividerItemDecoration.setDrawable(it)
        }
        binding.recyclerOffer.addItemDecoration(dividerItemDecoration)
        getPlan()
    }

    private fun getPlan() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.rechargeoffer, mapOf("driver_id" to (sharedPreferences.getString("driver_id", "") ?: "")))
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
                                    categoryLists.add(OfferModel(
                                        obj.optString("id", ""),
                                        obj.optString("name", ""),
                                        obj.optString("amount", "0"),
                                        obj.optString("offer_type", ""),
                                        obj.optString("description", "")
                                    ))
                                }
                                adapter = OfferAdapter(categoryLists)
                                binding.recyclerOffer.adapter = adapter
                            } else {
                                val msg = jsonObject.optString("message", "No offers currently available")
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







