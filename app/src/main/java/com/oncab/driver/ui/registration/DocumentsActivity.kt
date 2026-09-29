package com.oncab.driver.ui.registration

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*

import android.content.SharedPreferences
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.DocumentsDetailsActivityBinding
import org.json.JSONArray
import org.json.JSONObject
import java.util.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DocumentsActivity : BaseActivity() {

    private lateinit var binding: DocumentsDetailsActivityBinding
    private lateinit var sharedPreferences: SharedPreferences
    private val allValues = mutableMapOf<String, String>()

    data class DocItem(
        val label: String,
        val value: String,
        val isImage: Boolean,
        val status: String // "Verified", "Pending", "Submitted"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = DocumentsDetailsActivityBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)
        
        binding.backBtn.setOnClickListener { finish() }

        binding.recyclerVerified.layoutManager = LinearLayoutManager(this)
        binding.recyclerPending.layoutManager = LinearLayoutManager(this)
        binding.recyclerSubmitted.layoutManager = LinearLayoutManager(this)

        fetchDocuments()
    }

    private fun fetchDocuments() {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isEmpty()) return

        // 1. Fetch from driver-profile (POST)
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverprofile, mapOf("driver_id" to driverId))
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val responseStr = response.body()?.string() ?: ""
                            Log.d("DocumentsActivity", "Profile Response: $responseStr")
                            val jsonObject = JSONObject(responseStr)
                            extractAll(jsonObject)
                            
                            // If we found a numeric 'id', use it for secondary API calls
                            val numericId = allValues["id"] ?: ""
                            fetchAccountStatus(numericId.ifEmpty { driverId })
                        } catch (e: Exception) {
                            e.printStackTrace()
                            fetchAccountStatus(driverId)
                        }
                    } else {
                        fetchAccountStatus(driverId)
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    fetchAccountStatus(driverId)
                }
            }
        }
    }

    private fun fetchAccountStatus(idToUse: String) {
        // Use accountStatus to fetch deep registration details
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.accountStatus, mapOf("driver_id" to idToUse))
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val responseStr = response.body()?.string() ?: ""
                            Log.d("DocumentsActivity", "AccountStatus Response: $responseStr")
                            val jsonObject = JSONObject(responseStr)
                            extractAll(jsonObject)
                            updateUi()
                        } catch (e: Exception) {
                            e.printStackTrace()
                            updateUi()
                        }
                    } else {
                        updateUi()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    updateUi()
                }
            }
        }
    }

    private fun extractAll(obj: JSONObject) {
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = obj.opt(key)
            if (value is JSONObject) {
                extractAll(value)
            } else if (value is JSONArray) {
                for (i in 0 until value.length()) {
                    val item = value.opt(i)
                    if (item is JSONObject) extractAll(item)
                }
            } else {
                val vStr = value.toString().trim()
                if (vStr.isNotEmpty() && vStr != "null") {
                    // Always prefer actual data over placeholders like "0" or "PENDING"
                    if (vStr == "0" || vStr.equals("PENDING", true)) {
                        if (!allValues.containsKey(key)) allValues[key] = vStr
                    } else {
                        allValues[key] = vStr
                    }
                }
            }
        }
    }

    private fun updateUi() {
        val driverStatusFromServer = allValues["driver_status"] ?: ""
        val apiApprovalStatus = allValues["approval_status"] ?: ""
        val isApprovedStr = allValues["is_approved"] ?: ""
        val savedStatus = sharedPreferences.getString("approval_status", "") ?: ""
        
        val isApproved = driverStatusFromServer.equals("Approve", ignoreCase = true) || 
                         driverStatusFromServer.equals("Approved", ignoreCase = true) ||
                         apiApprovalStatus.equals("Approve", ignoreCase = true) ||
                         apiApprovalStatus.equals("Approved", ignoreCase = true) ||
                         savedStatus.equals("Approve", ignoreCase = true) ||
                         savedStatus.equals("Approved", ignoreCase = true) ||
                         isApprovedStr.equals("Yes", ignoreCase = true) ||
                         isApprovedStr.equals("Approve", ignoreCase = true)

        fun findVal(keys: List<String>): String {
            for (key in keys) {
                val v = allValues[key] ?: ""
                if (v.isNotEmpty() && v != "null" && v != "0" && !v.equals("PENDING", true)) return v
            }
            return ""
        }

        val docMapping = mutableListOf<Triple<String, List<String>, Boolean>>()
        
        // Exact mappings based on User/Driver/Car/Owner table parameters provided
        docMapping.add(Triple("Profile Photo", listOf("photo", "profile_image"), true))
        docMapping.add(Triple("Full Name", listOf("name"), false))
        docMapping.add(Triple("Email", listOf("email"), false))
        docMapping.add(Triple("Mobile", listOf("mobile"), false))
        docMapping.add(Triple("Gender", listOf("sex"), false))
        
        docMapping.add(Triple("Aadhaar Number", listOf("aadhar_number"), false))
        docMapping.add(Triple("Aadhaar Card Front", listOf("aadhar_img"), true))
        docMapping.add(Triple("Aadhaar Card Back", listOf("aadhar_back_img"), true))
        
        docMapping.add(Triple("Driving Licence Number", listOf("driving_licence"), false))
        docMapping.add(Triple("Driving Licence Front", listOf("driving_licence_img"), true))
        docMapping.add(Triple("Driving Licence Back", listOf("driving_licence_back_img"), true))

        docMapping.add(Triple("Engine Type", listOf("engine_type"), false))
        docMapping.add(Triple("Vehicle Model", listOf("company_model"), false))
        docMapping.add(Triple("Registration Front (Blue Book)", listOf("blue_book_img"), true))
        docMapping.add(Triple("Registration Back (Blue Book)", listOf("blue_book_back_img"), true))
        docMapping.add(Triple("Vehicle Registration Number", listOf("car_number"), false))
        docMapping.add(Triple("Vehicle Front Photo", listOf("car_img"), true))
        docMapping.add(Triple("Vehicle Number Plate Photo", listOf("plate_img", "number_plate_img"), true))
        docMapping.add(Triple("Vehicle Color", listOf("car_color"), false))
        docMapping.add(Triple("Engine Number", listOf("car_engine_number"), false))
        docMapping.add(Triple("Chassis Number", listOf("car_chassis_number"), false))
        docMapping.add(Triple("Garage Address", listOf("garage_address"), false))
        
        docMapping.add(Triple("Insurance Number", listOf("insurance_number"), false))
        docMapping.add(Triple("Insurance Document", listOf("insurance_img"), true))
        docMapping.add(Triple("Insurance Expiry Date", listOf("car_expired_date"), false))
        
        docMapping.add(Triple("Pollution Certificate", listOf("pollution_certificate", "pollution_certificate_img"), true))
        docMapping.add(Triple("Pollution Expiry Date", listOf("pollution_expired_date"), false))
        
        docMapping.add(Triple("Fitness Certificate", listOf("car_fitness_img"), true))
        docMapping.add(Triple("Fitness Expiry Date", listOf("car_fitness_expired"), false))
        
        docMapping.add(Triple("Road Tax Document", listOf("tax_img"), true))
        docMapping.add(Triple("Purchase Date", listOf("car_purchase_date"), false))

        docMapping.add(Triple("Owner Name", listOf("owner_name"), false))
        docMapping.add(Triple("Owner Email", listOf("owner_email"), false))
        docMapping.add(Triple("Owner Mobile", listOf("owner_mobile"), false))

        val verifiedList = mutableListOf<DocItem>()
        val submittedList = mutableListOf<DocItem>()
        val pendingList = mutableListOf<DocItem>()

        for ((label, keys, isImage) in docMapping) {
            val foundValue = findVal(keys)

            if (isApproved) {
                // RULE: If approved, everything is Verified. 
                // Show data if found, otherwise show "Verified by Admin".
                val displayValue = if (foundValue.isNotEmpty()) foundValue else "Verified by Admin"
                verifiedList.add(DocItem(label, displayValue, isImage, "Verified"))
            } else {
                if (foundValue.isNotEmpty()) {
                    submittedList.add(DocItem(label, foundValue, isImage, "Submitted"))
                } else {
                    pendingList.add(DocItem(label, "Pending", isImage, "Pending"))
                }
            }
        }

        binding.vDocCount.text = String.format(Locale.US, "%02d", verifiedList.size)
        binding.pDocCount.text = String.format(Locale.US, "%02d", pendingList.size)
        binding.sDocCount.text = String.format(Locale.US, "%02d", submittedList.size)

        binding.verifiedLayout.visibility = if (verifiedList.isNotEmpty()) View.VISIBLE else View.GONE
        binding.pendingLayout.visibility = if (pendingList.isNotEmpty()) View.VISIBLE else View.GONE
        binding.submittedLayout.visibility = if (submittedList.isNotEmpty()) View.VISIBLE else View.GONE

        binding.recyclerVerified.adapter = DocumentAdapter(verifiedList)
        binding.recyclerPending.adapter = DocumentAdapter(pendingList)
        binding.recyclerSubmitted.adapter = DocumentAdapter(submittedList)
    }

    class DocumentAdapter(private val items: List<DocItem>) : RecyclerView.Adapter<DocumentAdapter.ViewHolder>() {
        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val label: TextView = view.findViewById(R.id.docLabel)
            val value: TextView = view.findViewById(R.id.docValue)
            val image: ImageView = view.findViewById(R.id.docImage)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_document, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            holder.label.text = item.label
            
            val vStr = item.value.lowercase()
            val isUrl = vStr.startsWith("http")
            val isLikelyFilename = vStr.contains(".") && (vStr.endsWith(".png") || vStr.endsWith(".jpg") || vStr.endsWith(".jpeg"))

            if (item.isImage && (isUrl || isLikelyFilename)) {
                holder.value.text = "Document Submitted"
                holder.image.visibility = View.VISIBLE
                
                val finalUrl = if (isUrl) item.value else {
                    // Correct folder guessing based on label
                    val folder = if (item.label.contains("Vehicle") || item.label.contains("Car") || item.label.contains("Blue Book") || item.label.contains("Insurance") || item.label.contains("Pollution") || item.label.contains("Fitness") || item.label.contains("Tax")) "car" else "driver"
                    "${Urls.IMAGE_URL}/$folder/${item.value}"
                }

                Glide.with(holder.itemView.context)
                    .load(finalUrl)
                    .placeholder(R.drawable.docs)
                    .error(R.drawable.docs)
                    .into(holder.image)
            } else {
                holder.value.text = item.value
                holder.image.visibility = View.GONE
            }

            when (item.status) {
                "Verified" -> holder.value.setTextColor(Color.parseColor("#3FA543"))
                "Pending" -> holder.value.setTextColor(Color.RED)
                "Submitted" -> holder.value.setTextColor(Color.BLACK)
            }
        }

        override fun getItemCount() = items.size
    }
}







