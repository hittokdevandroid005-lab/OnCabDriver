package com.oncab.driver.ui.booking

import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.model.*
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.database.*
import com.oncab.driver.Adapter.ChatAdapter
import com.oncab.driver.Adapter.QuickMessageAdapter
import com.oncab.driver.Adapter.CancelReasonAdapter
import com.oncab.driver.Model.CommunityChatMessage
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.ui.main.Dashboard
import com.oncab.driver.ui.wallet.EarningPaymentView
import com.oncab.driver.directionhelpers.FetchURL
import com.oncab.driver.directionhelpers.TaskLoadedCallback
import org.json.JSONException
import org.json.JSONObject
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AcceptActivity : AppCompatActivity(), OnMapReadyCallback, TaskLoadedCallback {

    private var sLat = 0.0
    private var sLong = 0.0
    private var dLat = 0.0
    private var dLong = 0.0
    private lateinit var sharedPreferences: SharedPreferences
    private var localTripStep = 0 // 0: Accepted, 1: Arrived, 2: Started
    private var otp: String? = null
    private var driverStackId: String? = null
    private var customerId: String? = null

    private var mMap: GoogleMap? = null
    private var pickupMarker: Marker? = null
    private var dropoffMarker: Marker? = null
    private var driverMarker: Marker? = null
    private var currentPolyline: Polyline? = null
    private val handler = Handler(Looper.getMainLooper())
    private var noStatusCount = 0
    private var activeOtpDialog: BottomSheetDialog? = null

    private var isRecentlyAccepted = true

    private val statusPoller = object : Runnable {
        override fun run() {
            // Once the trip has STARTED (localTripStep 2), the driver is in control.
            // Some backends stop showing the ride in 'active' pool once it's started.
            // We stop polling to prevent false "No ride" cancellations during the trip.
            if (localTripStep >= 2) {
                Log.d("AcceptActivity", "Poller: Trip started, stopping background sync checks.")
                return 
            }

            if (isRecentlyAccepted) {
                Log.d("AcceptActivity", "Poller starting: Applying 15s grace period for server sync")
                isRecentlyAccepted = false
                handler.postDelayed(this, 15000)
                return
            }
            checkOrderSyncStatus()
            handler.postDelayed(this, 8000)
        }
    }

    private val cancelReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val cancelledOrderId = intent?.getStringExtra("order_id")?.replace("#", "")?.replace("/", "")?.trim() ?: ""
            
            // Recover local clean order ID
            val rawId = orderId?.takeIf { it.isNotEmpty() && it != "null" }
                ?: sharedPreferences.getString("current_order_id", "") ?: ""
            val currentOrderId = rawId.replace("#", "").replace("/", "").trim()

            Log.e("AcceptActivity", "Broadcast received: Ride Cancelled. IncomingID='$cancelledOrderId', LocalID='$currentOrderId'")

            if (cancelledOrderId.isEmpty()) {
                Log.w("AcceptActivity", "Received cancellation broadcast with EMPTY Order ID. Ignoring to be safe.")
                return
            }

            // STRICT MATCH: Only exit if the cancelled order is the one we are currently viewing
            if (currentOrderId.isNotEmpty() && cancelledOrderId != currentOrderId) {
                Log.w("AcceptActivity", "Ignoring cancellation broadcast for a DIFFERENT Order ID: $cancelledOrderId")
                return
            }

            Log.e("AcceptActivity", "MATCHED Cancellation. Exiting trip screen.")
            activeOtpDialog?.dismiss()
            clearTripData()
            val dashboardIntent = Intent(this@AcceptActivity, Dashboard::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("from_cancel", true)
                putExtra("cancel_reason", intent?.getStringExtra("cancel_reason"))
            }
            startActivity(dashboardIntent)
            finish()
        }
    }

    private var orderId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_accept)
        
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)

        // Robust Order ID recovery: Ignore literal "null" strings
        val rawId = intent.getStringExtra("order_id")?.takeIf { it != "null" }
            ?: sharedPreferences.getString("current_order_id", "")?.takeIf { it != "null" }
            ?: ""
            
        orderId = rawId.replace("#", "").replace("/", "").trim()
        
        if (orderId.isNullOrEmpty()) {
            Log.e("AcceptActivity", "CRITICAL: order_id is missing from both intent and preferences!")
        } else {
            // Ensure it's persisted cleaned
            sharedPreferences.edit().putString("current_order_id", orderId).apply()
            Log.d("AcceptActivity", "Active Order ID recovered: $orderId")
        }

        sLat = (sharedPreferences.getString("s_lat", "0.0") ?: "0.0").toDouble()
        sLong = (sharedPreferences.getString("s_long", "0.0") ?: "0.0").toDouble()
        dLat = (sharedPreferences.getString("d_lat", "0.0") ?: "0.0").toDouble()
        dLong = (sharedPreferences.getString("d_long", "0.0") ?: "0.0").toDouble()

        if (sLat == 0.0 || sLong == 0.0) {
            val intentSLat = intent.getStringExtra("source_lat")?.toDoubleOrNull() ?: 0.0
            val intentSLong = intent.getStringExtra("source_long")?.toDoubleOrNull() ?: 0.0
            if (intentSLat != 0.0) { sLat = intentSLat; sLong = intentSLong }
        }
        if (dLat == 0.0 || dLong == 0.0) {
            val intentDLat = intent.getStringExtra("destination_lat")?.toDoubleOrNull() ?: 0.0
            val intentDLong = intent.getStringExtra("destination_long")?.toDoubleOrNull() ?: 0.0
            if (intentDLat != 0.0) { dLat = intentDLat; dLong = intentDLong }
        }

        // Load saved status
        localTripStep = sharedPreferences.getInt("current_trip_status", 0)
        Log.d("AcceptActivity", "Initial localTripStep loaded: $localTripStep")

        driverStackId = intent.getStringExtra("driver_stack_id")
            ?: intent.getStringExtra("stack_id")
            ?: intent.getStringExtra("id")
            ?: sharedPreferences.getString("driver_stack_id", "")

        if (!driverStackId.isNullOrEmpty()) {
            sharedPreferences.edit().putString("driver_stack_id", driverStackId).apply()
        }

        customerId = intent.getStringExtra("customer_user_id") ?: sharedPreferences.getString("customer_user_id", "")

        setupUI()

        val mapFragment = supportFragmentManager.findFragmentById(R.id.mapNearBy) as SupportMapFragment
        mapFragment.getMapAsync(this)
    }

    private fun setupUI() {
        findViewById<TextView>(R.id.userName).text = sharedPreferences.getString("name", "Customer")
        findViewById<TextView>(R.id.source).text = sharedPreferences.getString("source", "Pickup Location")
        findViewById<TextView>(R.id.destination).text = sharedPreferences.getString("destination", "Dropoff Location")

        val amount = sharedPreferences.getString("amount", "0")
        findViewById<TextView>(R.id.price).text = "₹$amount"

        val payment = sharedPreferences.getString("payment_type", "CASH") ?: "CASH"
        findViewById<TextView>(R.id.paymentMode).text = payment.uppercase()

        val userMobile = sharedPreferences.getString("user_mobile", "") ?: ""

        findViewById<View>(R.id.call).setOnClickListener {
            if (userMobile.isNotEmpty()) {
                startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$userMobile")))
            } else {
                Toast.makeText(this, "Phone number not available", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<View>(R.id.chat).setOnClickListener { showChatDialog() }
        findViewById<View>(R.id.cancelRide).setOnClickListener { fetchCancelReasonsAndShow() }
        findViewById<View>(R.id.ivNavMain).setOnClickListener { goToMap() }

        updateStatusUI()
    }

    private fun updateStatusUI() {
        val btnMain = findViewById<AppCompatButton>(R.id.btnMainAction)
        val callBtn = findViewById<View>(R.id.call)
        val chatBtn = findViewById<View>(R.id.chat)
        val tvStatus = findViewById<TextView>(R.id.tvStepTrip)
        val tvNavLabel = findViewById<TextView>(R.id.tvNavLabel)
        val tvGuidance = findViewById<TextView>(R.id.tvGuidance)
        val cancelBtn = findViewById<View>(R.id.cancelRide)
        
        sharedPreferences.edit().putInt("current_trip_status", localTripStep).apply()

        when (localTripStep) {
            0 -> {
                tvStatus.text = "PICKUP"
                tvNavLabel.text = "GO TO PICKUP"
                tvGuidance.text = "Drive to passenger's pickup location"
                
                btnMain.text = "I HAVE ARRIVED"
                btnMain.setBackgroundColor(Color.parseColor("#10B981")) // Green
                btnMain.setOnClickListener { 
                    showArrivalConfirmationDialog()
                }
                callBtn.visibility = View.VISIBLE
                chatBtn.visibility = View.VISIBLE
                cancelBtn.visibility = View.VISIBLE
            }
            1 -> {
                tvStatus.text = "ARRIVED"
                tvNavLabel.text = "RE-CENTER"
                tvGuidance.text = "Ask passenger for the 4-digit PIN"
                
                btnMain.text = "START TRIP (ASK OTP)"
                btnMain.setBackgroundColor(Color.parseColor("#FF9800")) // Orange
                btnMain.setOnClickListener { showOtpDialog() }
                callBtn.visibility = View.VISIBLE
                chatBtn.visibility = View.VISIBLE
                cancelBtn.visibility = View.VISIBLE
            }
            2 -> {
                tvStatus.text = "ON TRIP"
                tvNavLabel.text = "GO TO DROPOFF"
                tvGuidance.text = "Driving to passenger's destination"
                
                btnMain.text = "COMPLETE TRIP"
                btnMain.setBackgroundColor(Color.parseColor("#10B981"))
                btnMain.setOnClickListener { getCompleteDialog() }
                cancelBtn.visibility = View.GONE
                callBtn.visibility = View.VISIBLE
                chatBtn.visibility = View.GONE
            }
        }

        if (mMap != null) {
            updateMarkers()
            updateRoute()
        }
    }

    private fun updateRoute() {
        val driverLat = (sharedPreferences.getString("latitude", "0.0") ?: "0.0").toDouble()
        val driverLng = (sharedPreferences.getString("longitude", "0.0") ?: "0.0").toDouble()

        val origin: LatLng
        val destination: LatLng

        if (localTripStep < 2) {
            origin = if (driverLat != 0.0) LatLng(driverLat, driverLng) else LatLng(sLat, sLong)
            destination = LatLng(sLat, sLong)
        } else {
            origin = if (driverLat != 0.0) LatLng(driverLat, driverLng) else LatLng(sLat, sLong)
            destination = LatLng(dLat, dLong)
        }

        if (origin.latitude != 0.0 && destination.latitude != 0.0) {
            val url = getUrl(origin, destination, "driving")
            FetchURL(this).execute(url, "driving")
        } else {
            findViewById<TextView>(R.id.tvDistanceTime).text = "Near | 1 min"
        }
    }

    private fun showChatDialog() {
        val orderId = intent.getStringExtra("order_id") ?: sharedPreferences.getString("current_order_id", "") ?: ""
        val passengerId = sharedPreferences.getString("customer_user_id", "") ?: ""
        val passengerName = sharedPreferences.getString("name", "Passenger") ?: "Passenger"
        val passengerMobile = sharedPreferences.getString("user_mobile", "") ?: ""

        if (orderId.isEmpty()) {
            Toast.makeText(this, "Order details missing", Toast.LENGTH_SHORT).show()
            return
        }

        val intent = Intent(this, ChatActivity::class.java).apply {
            putExtra("order_id", orderId)
            putExtra("passenger_id", passengerId)
            putExtra("passenger_name", passengerName)
            putExtra("passenger_mobile", passengerMobile)
        }
        startActivity(intent)
    }

    private fun showEditDeleteDialog(message: CommunityChatMessage, orderId: String) {
        val options = arrayOf("Edit", "Delete")
        AlertDialog.Builder(this)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showEditMessageDialog(message, orderId)
                    1 -> FirebaseDatabase.getInstance().getReference("order_chats")
                        .child(orderId).child(message.messageId).removeValue()
                }
            }.show()
    }

    private fun showEditMessageDialog(message: CommunityChatMessage, orderId: String) {
        val editText = EditText(this)
        editText.setText(message.message)
        AlertDialog.Builder(this)
            .setTitle("Edit Message")
            .setView(editText)
            .setPositiveButton("Update") { _, _ ->
                val newText = editText.text.toString().trim()
                if (newText.isNotEmpty()) {
                    FirebaseDatabase.getInstance().getReference("order_chats")
                        .child(orderId).child(message.messageId).child("message").setValue(newText)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun goToMap() {
        var destLat = 0.0
        var destLng = 0.0
        if (localTripStep < 2) {
            destLat = sLat; destLng = sLong
        } else {
            destLat = dLat; destLng = dLong
        }
        if (destLat != 0.0) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("http://maps.google.com/maps?daddr=$destLat,$destLng"))
            startActivity(intent)
        }
    }

    private fun showOtpDialog() {
        if (isFinishing || isDestroyed) return

        // CRITICAL: Stop the poller immediately when showing the dialog 
        handler.removeCallbacks(statusPoller)

        activeOtpDialog?.dismiss()
        val bottomSheetDialog = BottomSheetDialog(this)
        activeOtpDialog = bottomSheetDialog
        
        bottomSheetDialog.setContentView(R.layout.otp_normal_booking)
        bottomSheetDialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        val etOtp = bottomSheetDialog.findViewById<EditText>(R.id.etOtpView)
        bottomSheetDialog.findViewById<AppCompatButton>(R.id.startTrip1)?.setOnClickListener {
            otp = etOtp?.text.toString().trim()
            if (otp.isNullOrEmpty()) {
                Toast.makeText(this, "Please enter OTP", Toast.LENGTH_SHORT).show()
            } else if (otp!!.length < 4) {
                Toast.makeText(this, "Please enter exactly 4 digits", Toast.LENGTH_SHORT).show()
            } else {
                verifyOtpOnServer(otp!!, bottomSheetDialog)
            }
        }
        
        // Resume poller if dialog is dismissed without success
        bottomSheetDialog.setOnDismissListener {
            if (localTripStep < 2 && !isFinishing) {
                handler.postDelayed(statusPoller, 5000)
            }
            if (activeOtpDialog == bottomSheetDialog) activeOtpDialog = null
        }

        try {
            bottomSheetDialog.show()
        } catch (e: Exception) {
            Log.e("AcceptActivity", "Failed to show OTP dialog: ${e.message}")
        }
    }

    private fun verifyOtpOnServer(otp: String, dialog: BottomSheetDialog) {
        // High-reliability ID retrieval
        val rawId = orderId?.takeIf { it.isNotEmpty() && it != "null" }
            ?: intent.getStringExtra("order_id")?.takeIf { it != "null" }
            ?: sharedPreferences.getString("current_order_id", "")?.takeIf { it != "null" }
            ?: ""

        val cleanOrderId = rawId.replace("#", "").replace("/", "").trim()

        if (cleanOrderId.isEmpty() || cleanOrderId == "null") {
            Log.e("AcceptActivity", "verifyOtpOnServer: cleanOrderId is empty or 'null'")
            Toast.makeText(this, "Order ID missing. Please restart the app.", Toast.LENGTH_LONG).show()
            return
        }

        // CRITICAL SYNC: Stop the poller before verifying OTP
        handler.removeCallbacks(statusPoller)

        Log.d("AcceptActivity", "Verifying OTP for Order: $cleanOrderId, PIN: $otp")

        // STRICT SYNC: Only use fields confirmed in your Postman test
        val params = mapOf(
            "order_id" to cleanOrderId,
            "pin" to otp
        )

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverpickupuserverify, params)
                val responseStr = if (response.isSuccessful) response.body()?.string() ?: "" else response.errorBody()?.string() ?: ""
                
                withContext(Dispatchers.Main) {
                    Log.d("AcceptActivity", "OTP Verify Response: $responseStr")
                    if (response.isSuccessful) {
                        try {
                            val jsonObject = JSONObject(responseStr)
                            val apiStatus = jsonObject.optString("status")
                            val message = jsonObject.optString("message", "")

                            if (apiStatus == "200" || message.contains("success", true) || message.contains("way", true)) {
                                localTripStep = 2
                                dialog.dismiss()
                                updateStatusUI()
                                Toast.makeText(this@AcceptActivity, "Trip Started", Toast.LENGTH_SHORT).show()
                                
                                // DO NOT restart the poller here. Once trip starts, we stay on this screen.
                                goToMap()
                            } else {
                                // On business failure (wrong OTP), resume poller
                                handler.postDelayed(statusPoller, 5000)
                                Toast.makeText(this@AcceptActivity, message.ifEmpty { "Invalid OTP" }, Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: Exception) { 
                            Log.e("AcceptActivity", "Verification parse error: ${e.message}")
                            handler.postDelayed(statusPoller, 5000)
                            Toast.makeText(this@AcceptActivity, "Verification response format error", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        // On network failure, resume poller
                        handler.postDelayed(statusPoller, 5000)
                        Log.e("AcceptActivity", "HTTP Error: ${response.code()}")
                        Toast.makeText(this@AcceptActivity, "Verification failed", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    handler.postDelayed(statusPoller, 5000)
                    Log.e("AcceptActivity", "Verify Exception: ${e.message}")
                    Toast.makeText(this@AcceptActivity, "Network error during verification", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun fetchCancelReasonsAndShow() {
        val progressDialog = android.app.ProgressDialog(this).apply { setMessage("Fetching situational reasons..."); show() }
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Fetch high-quality situational reasons directly from your server API
                // Using 'Driver' type as it contains reasons like 'Customer not reachable'
                val params = mapOf("user_id" to driverId, "type" to "Driver")
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(
                    Urls.driverOrderCancelReason,
                    params
                )
                
                withContext(Dispatchers.Main) {
                    progressDialog.dismiss()
                    if (response.isSuccessful) {
                        val responseStr = response.body()?.string() ?: ""
                        Log.d("CANCEL_REASONS", "Server Response: $responseStr")
                        val json = JSONObject(responseStr)
                        val dataArray = json.optJSONArray("data")
                        
                        if (dataArray != null && dataArray.length() > 0) {
                            val reasons = mutableListOf<String>()
                            val ids = mutableListOf<String>()
                            for (i in 0 until dataArray.length()) {
                                val obj = dataArray.getJSONObject(i)
                                reasons.add(obj.optString("reason"))
                                ids.add(obj.optString("id"))
                            }
                            showCancelBottomSheet(reasons, ids)
                        } else {
                            useDefaultReasons()
                        }
                    } else {
                        useDefaultReasons()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog.dismiss()
                    useDefaultReasons()
                }
            }
        }
    }

    private fun useDefaultReasons() {
        val defaultReasons = listOf(
            "Heavy Traffic / Road Block",
            "Vehicle Breakdown / Flat Tire",
            "Customer not reachable",
            "Pickup location too far",
            "Customer requested cancellation",
            "Too many passengers / Heavy luggage",
            "Incorrect pickup address",
            "Safety concerns"
        )
        val defaultIds = listOf("1", "2", "3", "4", "5", "6", "7", "8")
        showCancelBottomSheet(defaultReasons, defaultIds)
    }

    private fun showCancelBottomSheet(reasons: List<String>, reasonIds: List<String>) {
        val bottomSheetDialog = BottomSheetDialog(this, R.style.FullScreenDialog)
        val view = layoutInflater.inflate(R.layout.dialog_cancel_reasons, null)
        bottomSheetDialog.setContentView(view)

        val rvReasons = view.findViewById<RecyclerView>(R.id.rvReasons)
        val btnBack = view.findViewById<View>(R.id.btnBack)

        rvReasons.layoutManager = LinearLayoutManager(this)
        rvReasons.adapter = CancelReasonAdapter(reasons) { position ->
            bottomSheetDialog.dismiss()
            cancelOrder(reasonIds[position], reasons[position])
        }

        btnBack.setOnClickListener { bottomSheetDialog.dismiss() }
        bottomSheetDialog.show()
    }

    private fun cancelOrder(reasonId: String, reasonText: String) {
        val orderId = intent.getStringExtra("order_id") ?: sharedPreferences.getString("current_order_id", "") ?: ""
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        val passId = customerId?.takeIf { it.isNotEmpty() && it != "null" }
            ?: sharedPreferences.getString("customer_user_id", "") ?: ""

        val cleanOrderId = orderId.replace("#", "").replace("/", "").trim()
        handler.removeCallbacks(statusPoller)

        if (cleanOrderId.isEmpty()) {
            clearTripData(); finish(); return
        }

        val progressDialog = android.app.ProgressDialog(this).apply { setMessage("Processing cancellation..."); setCancelable(false); show() }
        
        val params = mutableMapOf<String, String>()
        // Strictly following documentation: { "order_id": 200, "reason": 2, "user_id": 2002 }
        params["order_id"] = cleanOrderId
        params["reason"] = reasonId // Integer ID from the reasons API
        params["user_id"] = driverId // Authorization: Driver's ID

        // CRITICAL: Send ride type so server knows it's a Custom booking and sends proper notifications
        val rideType = intent.getStringExtra("type") 
            ?: intent.getStringExtra("ride_type") 
            ?: sharedPreferences.getString("ride_type", "")
            ?: sharedPreferences.getString("type", "")
            ?: "Custom"
        params["type"] = rideType
        params["ride_type"] = rideType

        // REDUNDANCY: Ensure "User Sight" (Passenger App) is updated immediately
        if (passId.isNotEmpty()) {
            params["customer_id"] = passId
            params["passenger_id"] = passId
            params["customer_user_id"] = passId
        }

        // Additional information for database logs
        params["reason_text"] = reasonText
        params["cancelled_by"] = "Driver"
        params["sender_type"] = "Driver"
        params["status"] = "Cancelled"

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.orderCancelDriver, params)
                val respStr = response.body()?.string() ?: response.errorBody()?.string() ?: ""

                withContext(Dispatchers.Main) {
                    progressDialog.dismiss()
                    val json = try { JSONObject(respStr) } catch(e: Exception) { null }
                    val statusCode = json?.optString("status") ?: response.code().toString()
                    
                    if (response.isSuccessful || statusCode == "200" || statusCode == "201" || statusCode == "success") {
                        clearTripData()
                        Toast.makeText(this@AcceptActivity, "Ride Cancelled", Toast.LENGTH_SHORT).show()
                        startActivity(Intent(this@AcceptActivity, Dashboard::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        })
                        finish()
                    } else {
                        val msg = json?.optString("message", "Cancellation failed")
                        if (msg!!.contains("not found", true) || msg.contains("invalid", true) || msg.contains("already", true)) {
                            clearTripData(); finish()
                        } else {
                            Toast.makeText(this@AcceptActivity, "Error: $msg", Toast.LENGTH_LONG).show()
                            handler.post(statusPoller)
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog.dismiss()
                    Toast.makeText(this@AcceptActivity, "Network error", Toast.LENGTH_SHORT).show()
                    handler.post(statusPoller)
                }
            }
        }
    }

    private fun checkOrderSyncStatus() {
        // SAFETY: If trip started or we are finalizing, stop checking for cancellations
        if (localTripStep >= 2 || isCompleting) {
            Log.d("AcceptActivity", "checkOrderSyncStatus: Safety bypass active (Step=$localTripStep, Completing=$isCompleting).")
            return
        }

        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isEmpty()) {
            Log.e("AcceptActivity", "Poller: driver_id is empty, skipping check.")
            return
        }
        
        // Recover the clean Order ID for verification
        val rawId = orderId?.takeIf { it.isNotEmpty() && it != "null" }
            ?: sharedPreferences.getString("current_order_id", "") ?: ""
        val currentOrderId = rawId.replace("#", "").replace("/", "").trim()
        
        Log.d("AcceptActivity", "Poller: Starting sync check for Driver: $driverId, Target Order: '$currentOrderId'")
        
        val params = mapOf("driver_id" to driverId)

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.drivercurrentorderstatus, params)
                val respStr = if (response.isSuccessful) response.body()?.string() ?: "" else response.errorBody()?.string() ?: ""
                
                withContext(Dispatchers.Main) {
                    // Double-check guard on Main thread to prevent race condition with OTP success
                    if (localTripStep >= 2 || isCompleting) return@withContext

                    Log.d("AcceptActivity", "Poller Raw Response: $respStr")

                    if (response.isSuccessful) {
                        val json = JSONObject(respStr)
                        val status = json.optString("status")
                        
                        if (status == "200") {
                            val data = json.optJSONObject("data")
                            if (data == null) {
                                Log.w("AcceptActivity", "Poller: 'data' object is NULL in 200 response. Raw: $respStr")
                                handleNoRideResponse()
                                return@withContext
                            }

                            val serverStatus = data.optString("status", "")
                            val serverOrderId = data.optString("order_id", "").replace("#", "").replace("/", "").trim()
                            
                            Log.d("AcceptActivity", "Poller Full Data: $data")
                            Log.d("AcceptActivity", "Poller Comparison: ServerID='$serverOrderId', LocalID='$currentOrderId', Status='$serverStatus'")

                            // REFINEMENT 1: Order ID Mismatch Shield
                            // If the server returns a ride, but it's NOT our current ride, ignore the status.
                            if (serverOrderId.isNotEmpty() && currentOrderId.isNotEmpty() && serverOrderId != currentOrderId) {
                                Log.w("AcceptActivity", "Poller: CRITICAL MISMATCH! Server reports ride '$serverOrderId' but we are on '$currentOrderId'. Ignoring status check to prevent accidental exit.")
                                noStatusCount = 0 // Reset counter as we trust local state over a mismatched server response
                                return@withContext
                            }
                            
                            // REFINEMENT 2: Explicit Status Detection
                            if (serverStatus.contains("Cancel", ignoreCase = true) || 
                                serverStatus.contains("Decline", ignoreCase = true)) {
                                
                                Log.e("AcceptActivity", "Poller: Server reports cancellation status: '$serverStatus' for OrderID: '$serverOrderId'")

                                // SAFETY: If server returns cancellation but NO order ID, or ID mismatch, DO NOT cancel yet.
                                // We trust local state until we have a confirmed ID match for cancellation.
                                if (serverOrderId.isEmpty()) {
                                    Log.w("AcceptActivity", "Poller: Cancellation status received but server provided NO Order ID. Treating as ambiguous; ignoring.")
                                    return@withContext
                                }

                                if (currentOrderId.isNotEmpty() && serverOrderId != currentOrderId) {
                                    Log.w("AcceptActivity", "Poller: Cancellation for DIFFERENT order ($serverOrderId). Local is $currentOrderId. Ignoring.")
                                    return@withContext
                                }

                                Log.e("AcceptActivity", "Poller: Verified CANCELLATION for order $serverOrderId. Exiting.")
                                triggerAutoCancellation("User has cancelled the ride")
                                
                            } else if (serverStatus.equals("No", ignoreCase = true)) {
                                Log.w("AcceptActivity", "Poller: Server returned status 'No'. Potential sync lag. currentOrderId='$currentOrderId'")
                                // If we have an active ride locally, be VERY hesitant to cancel on "No"
                                // This is likely a server-side sync delay where the ride exists but isn't in the poller's query yet.
                                handleNoRideResponse()
                            } else {
                                Log.d("AcceptActivity", "Poller: Ride confirmed active by server ($serverOrderId). Resetting noStatusCount.")
                                noStatusCount = 0
                            }
                            
                            val fetchedCustId = data.optString("user_id", data.optString("customer_id", "")) ?: ""
                            if (fetchedCustId.isNotEmpty() && (customerId.isNullOrEmpty() || customerId == "null")) {
                                customerId = fetchedCustId
                                Log.d("AcceptActivity", "Poller: Recovered customerId: $customerId")
                            }
                        } else {
                            Log.w("AcceptActivity", "Poller: Server returned business status $status. Ignoring.")
                        }
                    } else {
                        Log.e("AcceptActivity", "Poller: HTTP Error ${response.code()}. Body: $respStr")
                        if (response.code() == 404) {
                            handleNoRideResponse()
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("AcceptActivity", "Poller Exception: ${e.message}", e)
            }
        }
    }

    private fun handleNoRideResponse() {
        noStatusCount++
        Log.w("AcceptActivity", "Server returned NO ride active. Attempt $noStatusCount of 15.")
        
        if (noStatusCount >= 15) {
            triggerAutoCancellation("Ride is no longer active on server")
        }
    }

    private fun triggerAutoCancellation(reason: String) {
        Log.e("AcceptActivity", "CRITICAL: triggerAutoCancellation triggered with reason: '$reason'")
        lifecycleScope.launch(Dispatchers.Main) {
            // Dismiss OTP dialog if it exists to prevent WindowLeaked
            if (activeOtpDialog?.isShowing == true) {
                activeOtpDialog?.dismiss()
            }
            activeOtpDialog = null

            Toast.makeText(this@AcceptActivity, reason, Toast.LENGTH_LONG).show()
            clearTripData()
            val dashboardIntent = Intent(this@AcceptActivity, Dashboard::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("from_cancel", true)
                putExtra("cancel_reason", reason)
            }
            startActivity(dashboardIntent)
            finish()
        }
    }

    private fun notifyServerArrived() {
        val oId = (orderId ?: sharedPreferences.getString("current_order_id", "") ?: "").replace("#", "").replace("/", "").trim()
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        
        if (oId.isEmpty()) return
        
        val params = mutableMapOf<String, String>()
        params["order_id"] = oId
        params["driver_id"] = driverId
        params["status"] = "Arrived"
        
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driveracceptdecline, params)
            } catch (e: Exception) {}
        }
    }

    private fun clearTripData() {
        sharedPreferences.edit().apply {
            remove("current_trip_status"); remove("current_order_id"); remove("driver_stack_id")
            remove("s_lat"); remove("s_long"); remove("d_lat"); remove("d_long")
            remove("amount"); remove("name"); remove("user_mobile"); remove("source"); remove("destination")
            remove("customer_user_id")
            apply()
        }
    }

    private fun showArrivalConfirmationDialog() {
        val layoutView = layoutInflater.inflate(R.layout.dialog_confirm_arrival, null)
        val dialog = AlertDialog.Builder(this)
            .setView(layoutView)
            .setCancelable(true)
            .create()

        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        layoutView.findViewById<View>(R.id.btnYesArrival)?.setOnClickListener {
            dialog.dismiss()
            localTripStep = 1 
            updateStatusUI() 
            notifyServerArrived()
        }

        layoutView.findViewById<View>(R.id.btnNoOpenMaps)?.setOnClickListener {
            dialog.dismiss()
            goToMap()
        }

        dialog.show()
    }

    private fun getCompleteDialog() {
        val layoutView = layoutInflater.inflate(R.layout.ride_complete_confirmation, null)
        val dialog = AlertDialog.Builder(this).setView(layoutView).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        layoutView.findViewById<View>(R.id.noBtn)?.setOnClickListener { dialog.dismiss() }
        layoutView.findViewById<View>(R.id.yesBtn)?.setOnClickListener {
            dialog.dismiss()
            fetchFinalBillAndComplete()
        }
        dialog.show()
    }

    private var isCompleting = false

    private fun fetchFinalBillAndComplete() {
        if (isCompleting) return
        isCompleting = true
        
        // Stop the poller immediately to prevent concurrent status checks from interfering
        handler.removeCallbacks(statusPoller)

        val progressDialog = android.app.ProgressDialog(this).apply { setMessage("Completing trip..."); setCancelable(false); show() }
        
        // Use class member orderId if available, otherwise recover safely
        val finalOId = orderId?.takeIf { it.isNotEmpty() && it != "null" }
            ?: intent.getStringExtra("order_id")?.takeIf { it != "null" }
            ?: sharedPreferences.getString("current_order_id", "")?.takeIf { it != "null" }
            ?: ""
            
        val cleanOId = finalOId.replace("/", "").replace("#", "").trim()
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""

        if (cleanOId.isEmpty() || cleanOId == "null") {
            progressDialog.dismiss()
            isCompleting = false
            Toast.makeText(this, "Order ID missing. Cannot complete trip.", Toast.LENGTH_LONG).show()
            return
        }

        // Fetch real-time GPS location from SharedPreferences (synced via background service)
        val currentLat = sharedPreferences.getString("latitude", "0.0") ?: "0.0"
        val currentLng = sharedPreferences.getString("longitude", "0.0") ?: "0.0"
        val fareAmount = sharedPreferences.getString("amount", "0") ?: "0"

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // STRICT SYNC: Include amount to ensure server records the fare for the User App
                val completeParams = mapOf(
                    "order_id" to cleanOId,
                    "latitude" to currentLat,
                    "longitude" to currentLng,
                    "amount" to fareAmount,
                    "payable_amount" to (sharedPreferences.getString("payable_amount", fareAmount) ?: fareAmount)
                )
                
                val completeResponse = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.drivertripcomplete, completeParams)
                val completeRespStr = if (completeResponse.isSuccessful) completeResponse.body()?.string() ?: "" else completeResponse.errorBody()?.string() ?: ""
                Log.d("AcceptActivity", "Trip Complete Response: $completeRespStr")

                withContext(Dispatchers.Main) {
                    progressDialog.dismiss()
                    
                    var successParsed = false
                    try {
                        val completeJson = JSONObject(completeRespStr)
                        if (completeJson.optString("status") == "200") {
                            val data = completeJson.optJSONObject("data")
                            if (data != null) {
                                val intent = Intent(this@AcceptActivity, EarningPaymentView::class.java).apply {
                                    // Use the internal DB ID for routing
                                    putExtra("order_id", cleanOId)
                                    
                                    // Pass the human-readable ID if the server returned it
                                    val readableId = data.optString("booking_order_id")
                                    if (readableId.isNotEmpty() && readableId != "null") {
                                        putExtra("display_order_id", readableId)
                                    }
                                    
                                    // Map fields from the trip-complete specific response
                                    val breakdown = data.optJSONObject("payment_breakdown")
                                    
                                    // Robust extraction: Check breakdown first, then data root
                                    fun extract(key: String, fallbackKey: String = ""): String {
                                        val v1 = breakdown?.opt(key)
                                        if (v1 != null && v1.toString().isNotEmpty() && v1.toString() != "null") return v1.toString()
                                        
                                        val v2 = data.opt(key)
                                        if (v2 != null && v2.toString().isNotEmpty() && v2.toString() != "null") return v2.toString()
                                        
                                        if (fallbackKey.isNotEmpty()) {
                                            val v3 = data.opt(fallbackKey)
                                            if (v3 != null && v3.toString().isNotEmpty() && v3.toString() != "null") return v3.toString()
                                        }
                                        return "0"
                                    }

                                    val cashToCollect = extract("cash_payment", "user_paid_amount")
                                    val offerDiscount = extract("offer_discount")
                                    val userWalletUsed = extract("user_wallet_used")
                                    val originalFare = extract("original_fare")
                                    val totalPaid = extract("total_paid", "user_paid_amount")
                                    val driverCredit = extract("driver_wallet_credit", "wallet_credited")

                                    putExtra("amount", cashToCollect)
                                    putExtra("cash_payment", cashToCollect)
                                    putExtra("original_fare", originalFare)
                                    putExtra("offer_discount", offerDiscount)
                                    putExtra("user_wallet_used", userWalletUsed)
                                    putExtra("total_paid", totalPaid)
                                    putExtra("driver_wallet_credit", driverCredit)
                                    
                                    // Alert info
                                    val showAlert = data.optBoolean("show_alert", false)
                                    val alertType = data.optString("alert_type")
                                    
                                    putExtra("show_alert", showAlert)
                                    putExtra("alert_title", data.optString("alert_title"))
                                    putExtra("alert_message", data.optString("alert_message"))
                                    putExtra("alert_type", alertType)
                                    
                                    putExtra("source", sharedPreferences.getString("source", ""))
                                    putExtra("destination", sharedPreferences.getString("destination", ""))
                                    putExtra("payment_type", sharedPreferences.getString("payment_type", "CASH"))
                                    putExtra("customer_user_id", customerId)

                                    // If alert is warning and server says credit not available, 
                                    // we still proceed to Earning screen as trip IS completed on server,
                                    // but Earning screen will show the alert.
                                }
                                successParsed = true
                                startActivity(intent); finish()
                                return@withContext
                            }
                        }
                    } catch (e: Exception) { Log.e("AcceptActivity", "Parse error: ${e.message}") }

                    if (!successParsed) {
                        openSummaryWithLocalData(cleanOId)
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { progressDialog.dismiss(); openSummaryWithLocalData(cleanOId) }
            }
        }
    }

    private fun openSummaryWithLocalData(orderId: String) {
        val intent = Intent(this@AcceptActivity, EarningPaymentView::class.java).apply {
            putExtra("order_id", orderId)
            
            // Priority: payable_amount (discounted) > amount (original/bid)
            val fullFare = sharedPreferences.getString("amount", "0") ?: "0"
            val payable = sharedPreferences.getString("payable_amount", fullFare) ?: fullFare
            val discount = try {
                val f = (sharedPreferences.getString("original_amount", fullFare) ?: fullFare).toDouble()
                val p = payable.toDouble()
                if (f > p) (f - p).toInt().toString() else "0"
            } catch(e: Exception) { "0" }
            
            putExtra("amount", payable)
            putExtra("total_paid", payable)
            putExtra("original_fare", fullFare)
            putExtra("offer_discount", discount)
            putExtra("source", sharedPreferences.getString("source", ""))
            putExtra("destination", sharedPreferences.getString("destination", ""))
            putExtra("payment_type", sharedPreferences.getString("payment_type", "CASH"))
            putExtra("customer_user_id", customerId)
        }
        startActivity(intent); finish()
    }

    override fun onMapReady(googleMap: GoogleMap) {
        mMap = googleMap
        mMap?.uiSettings?.isMyLocationButtonEnabled = true
        
        // Custom Info Window for illiterate drivers
        mMap?.setInfoWindowAdapter(object : GoogleMap.InfoWindowAdapter {
            override fun getInfoWindow(marker: Marker): View? = null
            override fun getInfoContents(marker: Marker): View {
                val infoView = layoutInflater.inflate(R.layout.custom_info_window, null)
                val tvTitle = infoView.findViewById<TextView>(R.id.tvTitle)
                val tvSnippet = infoView.findViewById<TextView>(R.id.tvSnippet)
                
                val title = marker.title ?: ""
                if (title.contains(":")) {
                    val parts = title.split(":", limit = 2)
                    tvTitle.text = parts[0].trim()
                    tvSnippet.text = parts[1].trim()
                    tvSnippet.visibility = View.VISIBLE
                } else {
                    tvTitle.text = title
                    tvSnippet.visibility = View.GONE
                }
                return infoView
            }
        })

        mMap?.setOnMapClickListener { goToMap() }
        updateMarkers()
        updateRoute()
    }

    private fun updateMarkers() {
        if (mMap == null) return
        
        val pickupAddr = sharedPreferences.getString("source", "Pickup Location") ?: "Pickup Location"
        val dropoffAddr = sharedPreferences.getString("destination", "Dropoff Location") ?: "Dropoff Location"

        if (pickupMarker == null && sLat != 0.0) {
            pickupMarker = mMap?.addMarker(MarkerOptions()
                .position(LatLng(sLat, sLong))
                .title("PICKUP: $pickupAddr")
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE)))
        }
        
        if (dropoffMarker == null && dLat != 0.0) {
            dropoffMarker = mMap?.addMarker(MarkerOptions()
                .position(LatLng(dLat, dLong))
                .title("DROP: $dropoffAddr")
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED)))
        }

        // Show info window for current target
        if (localTripStep < 2) {
            pickupMarker?.showInfoWindow()
        } else {
            dropoffMarker?.showInfoWindow()
        }

        val dLt = (sharedPreferences.getString("latitude", "0.0") ?: "0.0").toDouble()
        val dLn = (sharedPreferences.getString("longitude", "0.0") ?: "0.0").toDouble()
        if (dLt != 0.0) {
            driverMarker?.remove()
            // Driver is ALWAYS GREEN for better recognition
            driverMarker = mMap?.addMarker(MarkerOptions()
                .position(LatLng(dLt, dLn))
                .title("YOU")
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN)))
        }
        
        focusCamera()
    }

    private fun focusCamera() {
        val builder = LatLngBounds.Builder()
        var count = 0
        pickupMarker?.let { builder.include(it.position); count++ }
        dropoffMarker?.let { if (localTripStep >= 2) { builder.include(it.position); count++ } }
        driverMarker?.let { builder.include(it.position); count++ }
        if (count > 0) { mMap?.animateCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 200)) }
    }

    private fun getUrl(origin: LatLng, dest: LatLng, directionMode: String): String {
        val apiKey = getString(R.string.api_key)
        return "https://maps.googleapis.com/maps/api/directions/json?origin=${origin.latitude},${origin.longitude}&destination=${dest.latitude},${dest.longitude}&mode=$directionMode&key=$apiKey"
    }

    override fun onTaskDone(vararg values: Any?) {
        if (values.isNotEmpty() && values[0] is PolylineOptions) {
            currentPolyline?.remove()
            currentPolyline = mMap?.addPolyline(values[0] as PolylineOptions)
        }
        val dist = values.getOrNull(1) as? String
        val dur = values.getOrNull(2) as? String
        runOnUiThread { if (dist != null && dur != null) findViewById<TextView>(R.id.tvDistanceTime).text = "$dist | $dur" }
    }

    override fun onRestart() {
        super.onRestart()
        updateMarkers(); updateRoute(); focusCamera()
    }

    override fun onStart() {
        super.onStart()
        androidx.localbroadcastmanager.content.LocalBroadcastManager.getInstance(this).registerReceiver(cancelReceiver, IntentFilter("com.oncab.driver.RIDE_CANCELLED"))
        handler.post(statusPoller) 
    }

    override fun onStop() {
        super.onStop()
        handler.removeCallbacks(statusPoller)
        activeOtpDialog?.dismiss()
        try { androidx.localbroadcastmanager.content.LocalBroadcastManager.getInstance(this).unregisterReceiver(cancelReceiver) } catch (e: Exception) {}
    }
}
