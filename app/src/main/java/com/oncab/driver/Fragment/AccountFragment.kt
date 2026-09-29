package com.oncab.driver.Fragment

import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Context.MODE_PRIVATE
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.widget.AppCompatButton
import androidx.fragment.app.Fragment
import com.bumptech.glide.Glide
import com.facebook.shimmer.ShimmerFrameLayout
import com.oncab.driver.Activity.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.R
import com.oncab.driver.Classes.PrefsManager
import com.oncab.driver.databinding.DriverProfileBinding
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

import com.oncab.driver.Classes.NetworkUtils
import com.oncab.driver.Network.Urls

class AccountFragment : Fragment(), View.OnClickListener {

    private var _binding: DriverProfileBinding? = null
    private val binding get() = _binding!!
    private lateinit var prefsManager: PrefsManager
    private var progressDialog: ProgressDialog? = null
    private var alertDialog: AlertDialog? = null
    
    private val vehicleTypeMap = mutableMapOf<String, String>()
    private val carTypeMap = mutableMapOf<String, String>()
    private var cachedCarNumber: String? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = DriverProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefsManager = PrefsManager(requireContext())
        progressDialog = ProgressDialog(context)

        binding.terms.setOnClickListener {
            startActivity(Intent(context, TermsActivity::class.java))
        }

        binding.privacyPolicy.setOnClickListener {
            startActivity(Intent(context, PrivacyActivity::class.java))
        }

        binding.logout.setOnClickListener {
            progressDialog?.apply {
                setTitle("OnCab Driver")
                setMessage("Please wait..")
                show()
            }
            logoutDialog(R.layout.logout_popup)
        }

        binding.editDetails.setOnClickListener {
            val id = binding.driverId.text.toString().replace("ONC", "")
            val phone = binding.driverMobile.text.toString()
            startActivity(Intent(context, Updateprofile::class.java).apply {
                putExtra("id", id)
                putExtra("phone", phone)
            })
        }

        binding.material01.setOnClickListener(this)
        binding.material02.setOnClickListener(this)
        binding.material03.setOnClickListener(this)
        
        fetchTypeLists()
    }
    
    private fun fetchTypeLists() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Fetch Vehicle Types
                val vResponse = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.vehicle_type, emptyMap())
                if (vResponse.isSuccessful) {
                    val json = JSONObject(vResponse.body()?.string() ?: "")
                    val data = json.optJSONArray("data")
                    if (data != null) {
                        for (i in 0 until data.length()) {
                            val obj = data.getJSONObject(i)
                            vehicleTypeMap[obj.optString("id")] = obj.optString("name")
                        }
                    }
                }
                
                // Fetch Car Types (Sub-types)
                val cResponse = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.getcar_type, mapOf("vehicle_type_id" to "4"))
                if (cResponse.isSuccessful) {
                    val json = JSONObject(cResponse.body()?.string() ?: "")
                    val data = json.optJSONArray("data")
                    if (data != null) {
                        for (i in 0 until data.length()) {
                            val obj = data.getJSONObject(i)
                            carTypeMap[obj.optString("id")] = obj.optString("name")
                        }
                    }
                }
                
                withContext(Dispatchers.Main) {
                    getProfile()
                }
            } catch (e: Exception) { 
                e.printStackTrace()
                withContext(Dispatchers.Main) { getProfile() }
            }
        }
    }

    private fun logoutDialog(layout: Int) {
        val layoutView = layoutInflater.inflate(layout, null)
        val yesButton = layoutView.findViewById<AppCompatButton>(R.id.yes)
        val noButton = layoutView.findViewById<AppCompatButton>(R.id.cancel)

        alertDialog = AlertDialog.Builder(context).apply {
            setView(layoutView)
        }.create().apply {
            setCanceledOnTouchOutside(false)
            window?.attributes?.windowAnimations = R.style.DialogAnimation
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            show()
        }

        yesButton.setOnClickListener { 
            alertDialog?.dismiss()
            getLogout() 
        }
        noButton.setOnClickListener { alertDialog?.dismiss() }
    }

    private fun getLogout() {
        val driverId = prefsManager.driverId
        val params = mapOf("driver_id" to driverId)

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Ensure server database marks driver as Offline before logout
                if (driverId.isNotEmpty()) {
                    val checkoutParams = mapOf(
                        "driver_id" to driverId,
                        "id" to driverId,
                        "driverId" to driverId,
                        "type" to "checkout",
                        "lat" to prefsManager.lastLat,
                        "long" to prefsManager.lastLng,
                        "latitude" to prefsManager.lastLat,
                        "longitude" to prefsManager.lastLng
                    )
                    try {
                        com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.drivercheckingcheckout, checkoutParams)
                    } catch (e: Exception) {
                        Log.e("AccountFragment", "Checkout prior to logout failed: ${e.message}")
                    }
                }

                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.logout, params)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        try {
                            val jsonObject = JSONObject(response.body()?.string() ?: "")
                            val status = jsonObject.getString("status")
                            val message = jsonObject.getString("message")

                            if (status.equals("200", ignoreCase = true)) {
                                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                progressDialog?.dismiss()
                                
                                // PROFESSIONAL: Stop background tracking immediately on manual logout
                                val serviceIntent = Intent(requireContext(), com.oncab.driver.Classes.LocationService::class.java).apply {
                                    action = com.oncab.driver.Classes.AppData.ACTION_STOP_LOCATION_SERVICE
                                }
                                requireContext().startService(serviceIntent)

                                // PROFESSIONAL CLEANUP: Clear ALL project SharedPreferences
                                prefsManager.clearAll()
                                // Clear session as well
                                val sessionManager = com.oncab.driver.Classes.SessionManager(requireContext())
                                sessionManager.clearSession()

                                startActivity(Intent(context, LandingActivity::class.java).apply {
                                    flags = Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK
                                })
                                requireActivity().finish()
                            } else {
                                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                progressDialog?.dismiss()
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                            progressDialog?.dismiss()
                        }
                    } else {
                        Toast.makeText(context, "Error: ${response.code()}", Toast.LENGTH_SHORT).show()
                        progressDialog?.dismiss()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, e.toString(), Toast.LENGTH_SHORT).show()
                    progressDialog?.dismiss()
                }
            }
        }
    }

    private fun getProfile() {
        val dId = prefsManager.driverId
        if (dId.isEmpty()) return
        if (_binding == null) return

        // Show Shimmer, Hide Content and Error
        binding.shimmerView.startShimmer()
        binding.shimmerView.visibility = View.VISIBLE
        binding.contentLayout.visibility = View.GONE
        binding.networkNotFound.root.visibility = View.GONE

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                if (!NetworkUtils.isNetworkAvailable(requireContext())) {
                    withContext(Dispatchers.Main) {
                        showErrorLayout()
                    }
                    return@launch
                }

                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverprofile, mapOf("driver_id" to dId))
                withContext(Dispatchers.Main) {
                    if (_binding != null) {
                        if (response.isSuccessful) {
                            try {
                                val responseStr = response.body()?.string() ?: ""
                                val jsonObject = JSONObject(responseStr)
                                if (jsonObject.optString("status") == "200") {
                                    val dataElement = jsonObject.opt("data")
                                    val inner = when (dataElement) {
                                        is JSONObject -> dataElement
                                        is org.json.JSONArray -> if (dataElement.length() > 0) dataElement.getJSONObject(0) else null
                                        else -> null
                                    }
                                    if (inner != null) {
                                        updateUi(inner, jsonObject.optString("driver_status"))
                                        fetchExtraDetails(dId)
                                        showContentLayout()
                                    } else {
                                        showContentLayout()
                                    }
                                } else {
                                    if (jsonObject.optString("status") == "401") {
                                        (activity as? BaseActivity)?.showAlert("Session expired. Please log in again.")
                                    }
                                    showContentLayout()
                                }
                            } catch (e: Exception) {
                                showContentLayout()
                            }
                        } else {
                            showContentLayout()
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (_binding == null) return@withContext
                    if (e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.SocketTimeoutException) {
                        showErrorLayout()
                    } else {
                        showContentLayout()
                    }
                }
            }
        }

        binding.networkNotFound.retryBtn.setOnClickListener {
            fetchTypeLists()
        }
    }

    private fun showContentLayout() {
        binding.shimmerView.stopShimmer()
        binding.shimmerView.visibility = View.GONE
        binding.networkNotFound.root.visibility = View.GONE
        binding.contentLayout.visibility = View.VISIBLE
    }

    private fun showErrorLayout() {
        binding.shimmerView.stopShimmer()
        binding.shimmerView.visibility = View.GONE
        binding.contentLayout.visibility = View.GONE
        binding.networkNotFound.root.visibility = View.VISIBLE
    }

    private fun fetchExtraDetails(driverId: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.accountStatus, mapOf("driver_id" to driverId))
                withContext(Dispatchers.Main) {
                    if (_binding != null && response.isSuccessful) {
                        try {
                            val responseStr = response.body()?.string() ?: ""
                            val jsonObject = JSONObject(responseStr)
                            
                            val carNum = findKeyInJson(jsonObject, "car_number") 
                                ?: findKeyInJson(jsonObject, "vehicle_number")
                                ?: findKeyInJson(jsonObject, "registration_no")
                            
                            val vTypeId = findKeyInJson(jsonObject, "vehicle_type_id") ?: ""
                            val cTypeId = findKeyInJson(jsonObject, "car_type_id") ?: ""
                            
                            var vName = vehicleTypeMap[vTypeId] ?: ""
                            var cName = carTypeMap[cTypeId] ?: ""
                            
                            var info = if (cName.isNotEmpty() && !cName.equals(vName, true)) cName else vName
                            if (info.isEmpty()) info = binding.tvVehicleInfo.text.toString().split(" (")[0]
                            
                            if (!carNum.isNullOrEmpty() && carNum != "null") {
                                cachedCarNumber = carNum
                                binding.tvVehicleInfo.text = "$info ($carNum)"
                            } else if (cachedCarNumber != null) {
                                binding.tvVehicleInfo.text = "$info ($cachedCarNumber)"
                            } else {
                                binding.tvVehicleInfo.text = info
                            }
                        } catch (e: Exception) { e.printStackTrace() }
                    }
                }
            } catch (e: Exception) { e.printStackTrace() }
        }
    }

    private fun findKeyInJson(obj: JSONObject, targetKey: String): String? {
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = obj.opt(key)
            if (key == targetKey) return value.toString()
            
            if (value is JSONObject) {
                val res = findKeyInJson(value, targetKey)
                if (res != null) return res
            } else if (value is org.json.JSONArray) {
                for (i in 0 until value.length()) {
                    val item = value.opt(i)
                    if (item is JSONObject) {
                        val res = findKeyInJson(item, targetKey)
                        if (res != null) return res
                    }
                }
            }
        }
        return null
    }

    private fun updateUi(inner: JSONObject, driverStatusFromServer: String = "") {
        if (_binding == null) return

        val id = inner.optString("id", inner.optString("driver_id"))
        val fName = inner.optString("first_name", inner.optString("name", prefsManager.driverName))
        val lName = inner.optString("last_name", "")
        val name = if (lName.isNotEmpty()) "$fName $lName".trim() else fName
        val email = inner.optString("email", inner.optString("driver_email", prefsManager.driverEmail))
        val mobile = inner.optString("mobile", inner.optString("phone_number", inner.optString("phone", prefsManager.phone)))
        val photo = inner.optString("photo", inner.optString("profile_image"))
        val address = inner.optString("address", inner.optString("driver_address", prefsManager.driverAddress))

        var vehicleTypeName = inner.optString("vehicle_type_name", inner.optString("type_name", ""))
        var carTypeName = inner.optString("car_type_name", inner.optString("category_name", ""))
        val vId = inner.optString("vehicle_type_id", inner.optString("type_id", ""))
        val cId = inner.optString("car_type_id", "")
        
        if (vehicleTypeName.isEmpty() || vehicleTypeName == "null") {
            vehicleTypeName = vehicleTypeMap[vId] ?: when(vId) {
                "1" -> "Bike"
                "2" -> "E-Rikshaw"
                "3" -> "Auto"
                "4" -> "Car"
                "5" -> "Rikshaw"
                "6" -> "Bus"
                else -> ""
            }
        }

        if (vId == "4" || vId == "6" || vehicleTypeName.equals("Car", true) || vehicleTypeName.equals("Bus", true)) {
            if (carTypeName.isEmpty() || carTypeName == "null") {
                carTypeName = carTypeMap[cId] ?: when(cId) {
                    "1" -> "Mini"
                    "2" -> "Sedan"
                    "3" -> "SUV"
                    "4" -> "Premium"
                    else -> ""
                }
            }
        }
        
        var info = if (carTypeName.isNotEmpty() && carTypeName != "null") carTypeName else vehicleTypeName

        var vehicleNumber = inner.optString("car_number", 
                           inner.optString("vehicle_number", 
                           inner.optString("registration_number", 
                           inner.optString("vehicle_reg_no", ""))))
        
        if (vehicleNumber.isEmpty() || vehicleNumber == "null") {
            vehicleNumber = cachedCarNumber ?: ""
        } else {
            cachedCarNumber = vehicleNumber
        }

        val fullVehicleInfo = if (vehicleNumber.isNotEmpty() && vehicleNumber != "null") "$info ($vehicleNumber)" else info

        val rideCompleted = inner.optString("totalCompletedRide", inner.optString("completed_rides", "0"))
        val rideCancelled = inner.optString("totalCancelleddRide", inner.optString("cancelled_rides", "0"))
        val rideEarnings = inner.optString("totalEarning", inner.optString("earnings", "0"))

        val savedStatus = prefsManager.approvalStatus
        val isApprovedStr = inner.optString("is_approved")
        val approvalStatusStr = inner.optString("approval_status")
        
        val isApproved = driverStatusFromServer.equals("Approve", ignoreCase = true) || 
                         driverStatusFromServer.equals("Approved", ignoreCase = true) ||
                         savedStatus.equals("Approve", ignoreCase = true) ||
                         savedStatus.equals("Approved", ignoreCase = true) ||
                         isApprovedStr.equals("Yes", ignoreCase = true) ||
                         approvalStatusStr.equals("Approve", ignoreCase = true) ||
                         approvalStatusStr.equals("Approved", ignoreCase = true)

        val docMapping = listOf(
            listOf("photo", "profile_image"), listOf("aadhar"), listOf("aadhar_img"), listOf("aadhar_back_img"),
            listOf("driving_licence"), listOf("driving_licence_img"), listOf("driving_licence_back_img"),
            listOf("car_engine_number"), listOf("car_chassis_number"), listOf("blue_book_img"), listOf("blue_book_back_img"),
            listOf("car_img", "car_image"), listOf("number_plate_img"), listOf("car_number"), listOf("car_color"),
            listOf("insurance_number"), listOf("insurance_img"), listOf("pollution_certificate_img"),
            listOf("car_fitness_img"), listOf("tax_img"), listOf("authorized_letter_img")
        )

        var submittedCount = 0
        for (keys in docMapping) {
            for (key in keys) {
                val value = inner.optString(key)
                if (value.isNotEmpty() && value != "null" && value != "0") {
                    submittedCount++
                    break
                }
            }
        }

        val totalExpected = docMapping.size
        val finalSubmitted = if (isApproved) totalExpected else submittedCount
        val finalVerified = if (isApproved) totalExpected else 0
        val finalPending = (totalExpected - finalSubmitted).coerceAtLeast(0)

        binding.apply {
            driverName.text = name.ifEmpty { "N/A" }
            driverEmail.text = email.ifEmpty { "N/A" }
            driverMobile.text = mobile.ifEmpty { "N/A" }
            tvVehicleInfo.text = fullVehicleInfo.ifEmpty { "N/A" }
            this.driverId.text = "ONC$id"
            header.text = "Hi, ${name.ifEmpty { "Partner" }}"
            driverAddress.text = address.ifEmpty { "N/A" }
            this.rideCompleted.text = rideCompleted
            this.rideCancelled.text = rideCancelled
            this.rideEarnings.text = "₹$rideEarnings"
            this.docSubmitted.text = String.format(java.util.Locale.US, "%02d", finalSubmitted)
            this.ridePending.text = String.format(java.util.Locale.US, "%02d", finalPending)
            this.rideVerified.text = String.format(java.util.Locale.US, "%02d", finalVerified)
            
            if (isApproved) {
                desc.text = "All your documents are verified. You are now an active OnCab partner!"
                desc.setTextColor(resources.getColor(R.color.green, null))
            } else {
                desc.text = "Kindly submit all your pending documents immediately for uninterrupted service."
                desc.setTextColor(resources.getColor(R.color.grey, null))
            }
        }

        if (isAdded) {
            Glide.with(requireContext()).load(photo).placeholder(R.drawable.profile_user).error(R.drawable.profile_user).into(binding.driverProfilePic)
        }
    }

    override fun onClick(view: View) {
        when (view.id) {
            R.id.material01 -> {
                startActivity(Intent(activity, ProfileActivity::class.java).apply {
                    putExtra("name", binding.driverName.text.toString())
                    putExtra("mobile", binding.driverMobile.text.toString())
                    putExtra("email", binding.driverEmail.text.toString())
                })
            }
            R.id.material02 -> startActivity(Intent(activity, EarningHistory::class.java))
            R.id.material03 -> startActivity(Intent(activity, DocumentsActivity::class.java))
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        progressDialog?.dismiss()
        alertDialog?.dismiss()
        _binding = null
    }
}
