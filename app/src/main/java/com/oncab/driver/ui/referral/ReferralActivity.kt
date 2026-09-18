package com.oncab.driver.ui.referral

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import androidx.core.widget.addTextChangedListener
import java.util.*
import kotlin.collections.ArrayList
import android.Manifest
import android.annotation.SuppressLint
import android.app.Dialog
import android.app.ProgressDialog
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.provider.ContactsContract
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import com.karumi.dexter.Dexter
import com.karumi.dexter.PermissionToken
import com.karumi.dexter.listener.PermissionDeniedResponse
import com.karumi.dexter.listener.PermissionGrantedResponse
import com.karumi.dexter.listener.PermissionRequest
import com.karumi.dexter.listener.single.PermissionListener
import com.oncab.driver.Adapter.ContactAdapter
import com.oncab.driver.Model.ContactModel
import com.oncab.driver.R
import com.oncab.driver.databinding.ActivityReferralBinding

import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import com.oncab.driver.Network.Urls

class ReferralActivity : BaseActivity() {

    private lateinit var binding: ActivityReferralBinding
    private var adapter: ContactAdapter? = null
    private var categoryLists: MutableList<ContactModel> = ArrayList()
    private lateinit var sharedPreferences: SharedPreferences
    private var progressDialog: ProgressDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReferralBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val referral = binding.btnReferralHistory
        progressDialog = ProgressDialog(this)

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)

        binding.backBtn.setOnClickListener { onBackPressed() }

        binding.recycler.layoutManager = LinearLayoutManager(applicationContext)
        val dividerItemDecoration = DividerItemDecoration(applicationContext, DividerItemDecoration.VERTICAL)
        ResourcesCompat.getDrawable(resources, R.drawable.recycler_divider, null)?.let {
            dividerItemDecoration.setDrawable(it)
        }
        binding.recycler.addItemDecoration(dividerItemDecoration)

        val savedReferralCode = sharedPreferences.getString("referral_code", "")
        if (savedReferralCode.isNullOrEmpty() || savedReferralCode == "TKG059") {
            fetchReferralCode()
        } else {
            binding.tvReferralCode.text = savedReferralCode
        }

        referral.setOnClickListener {
            startActivity(Intent(this, ReferralHistoryActivity::class.java))
        }

        binding.btnShare.setOnClickListener {
            shareReferral()
        }

        binding.btnAllow.setOnClickListener {
            openDexter()
        }

        binding.etSearch.addTextChangedListener { text ->
            filterContacts(text.toString())
        }

        openDexter()
    }

    private fun shareReferral() {
        val referralId = sharedPreferences.getString("referral_code", "") ?: ""
        val shareMessage = "🚕 Join OnCab and earn rewards!\n\nUse my referral code: $referralId\n\nDownload App:\nhttps://play.google.com/store/apps/details?id=com.oncab.driver"

        val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, shareMessage)
            type = "text/plain"
        }
        startActivity(Intent.createChooser(sendIntent, "Share Referral"))
    }

    private fun fetchReferralCode() {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isEmpty()) return

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // First try the driver-referral-qrcode endpoint as it's known to return the code object
                val response = com.oncab.driver.Network.ApiClient.apiService.getDriverReferralQr(driverId)
                if (response.isSuccessful) {
                    val responseStr = response.body()?.string() ?: ""
                    val obj = JSONObject(responseStr)
                    if (obj.optString("status") == "200") {
                        val data = obj.optJSONObject("data")
                        val code = data?.optString("code") ?: ""
                        
                        if (code.isNotEmpty()) {
                            withContext(Dispatchers.Main) {
                                sharedPreferences.edit().putString("referral_code", code).apply()
                                binding.tvReferralCode.text = code
                            }
                            return@launch
                        }
                    }
                }

                // Fallback to referral_code endpoint
                val response2 = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.referral_code, mapOf("driver_id" to driverId))
                if (response2.isSuccessful) {
                    val responseBody = response2.body()?.string() ?: ""
                    val jsonObject = JSONObject(responseBody)
                    if (jsonObject.optString("status") == "200") {
                        val data = jsonObject.opt("data")
                        val code = if (data is JSONObject) data.optString("code") else jsonObject.optString("data")
                        
                        if (!code.isNullOrEmpty()) {
                            withContext(Dispatchers.Main) {
                                sharedPreferences.edit().putString("referral_code", code).apply()
                                binding.tvReferralCode.text = code
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun filterContacts(query: String) {
        val filteredList = if (query.isEmpty()) {
            categoryLists
        } else {
            categoryLists.filter {
                (it.name?.contains(query, ignoreCase = true) == true) ||
                        (it.phone?.contains(query) == true)
            }
        }
        adapter = ContactAdapter(filteredList) { contact ->
            shareReferral()
        }
        binding.recycler.adapter = adapter
    }

    private fun openDexter() {
        Dexter.withContext(applicationContext)
            .withPermission(Manifest.permission.READ_CONTACTS)
            .withListener(object : PermissionListener {
                override fun onPermissionGranted(response: PermissionGrantedResponse) {
                    binding.llPermissionDenied.visibility = View.GONE
                    binding.recycler.visibility = View.VISIBLE
                    getContactList()
                }

                override fun onPermissionDenied(response: PermissionDeniedResponse) {
                    binding.llPermissionDenied.visibility = View.VISIBLE
                    binding.recycler.visibility = View.GONE
                    Toast.makeText(this@ReferralActivity, "Give Permission", Toast.LENGTH_SHORT).show()
                }

                override fun onPermissionRationaleShouldBeShown(request: PermissionRequest, token: PermissionToken) {
                    token.continuePermissionRequest()
                }
            }).check()
    }

    @SuppressLint("Range")
    private fun getContactList() {
        binding.progressBar.visibility = View.VISIBLE
        categoryLists.clear()

        lifecycleScope.launch(Dispatchers.IO) {
            val contactMap = mutableMapOf<String, ContactModel>()
            val cr = contentResolver
            
            // Optimized query: Query phone numbers directly instead of nested queries
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            
            try {
                val cur = cr.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    projection,
                    null,
                    null,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
                )

                cur?.use { cursor ->
                    val nameIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numberIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(nameIndex) ?: "Unknown"
                        val phoneNo = cursor.getString(numberIndex) ?: ""
                        
                        // Basic cleanup
                        val cleanPhone = phoneNo.replace(Regex("[^0-9]"), "")
                        if (cleanPhone.length >= 10) {
                            if (!contactMap.containsKey(cleanPhone)) {
                                contactMap[cleanPhone] = ContactModel(name, phoneNo)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            val resultList = contactMap.values.toList()
            
            withContext(Dispatchers.Main) {
                if (!isFinishing && !isDestroyed) {
                    categoryLists.clear()
                    categoryLists.addAll(resultList)
                    binding.progressBar.visibility = View.GONE
                    adapter = ContactAdapter(categoryLists) { contact ->
                        shareReferral()
                    }
                    binding.recycler.adapter = adapter
                }
            }
        }
    }
}


