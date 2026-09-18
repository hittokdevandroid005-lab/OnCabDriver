package com.oncab.driver.ui.booking

import com.oncab.driver.Activity.BaseActivity
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.main.*
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*
import com.oncab.driver.Classes.ReqNotification

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.ProgressDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.oncab.driver.Network.Urls
import com.oncab.driver.R
import com.oncab.driver.databinding.NewOrderViewHolderBinding
import org.json.JSONException
import org.json.JSONObject
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class NewReqNotification : AppCompatActivity(), View.OnClickListener {

    companion object {
        private const val TAG = "ACCEPT_ORDER"
    }

    private lateinit var binding: NewOrderViewHolderBinding
    private var sLat: String? = null
    private var sLong: String? = null
    private var dLat: String? = null
    private var dLong: String? = null
    private var name: String? = null
    private var mobile: String? = null
    private var amount: String? = null
    private var originalAmount: String? = null
    private var discountAmount: String? = null
    private var stoppage: String? = null
    private var source: String? = null
    private var destination: String? = null
    private var stoppageDistance: String? = null
    private var stoppageTime: String? = null
    private var destinationDistance: String? = null
    private var destinationTime: String? = null
    private var orderId: String? = null
    private var driverStackId: String? = null
    private var typeId: String? = null
    private var rideType: String? = null
    private var vehicleType: String? = null
    private var paymentType: String? = null
    private var multiplier: String? = null
    private var offerId: String? = null
    private var offerType: String? = null
    private var offerValue: Double = 0.0
    private var maxDiscountLimit: Double = 0.0
    private var minAmount: Int = 0
    private var maxAmount: Int = Int.MAX_VALUE
    private var progressDialog: ProgressDialog? = null
    private lateinit var sharedPreferences: SharedPreferences
    private var countDownTimer: android.os.CountDownTimer? = null

    private val cancelReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val cancelledOrderId = intent?.getStringExtra("order_id")?.replace("#", "")?.replace("/", "")?.trim() ?: ""
            val currentOrderId = (orderId ?: intent?.getStringExtra("order_id") ?: "").replace("#", "").replace("/", "").trim()

            Log.e(TAG, "Broadcast received: Ride Cancelled. CancelledID='$cancelledOrderId', ActiveID='$currentOrderId'")

            if (cancelledOrderId.isNotEmpty() && currentOrderId.isNotEmpty() && cancelledOrderId != currentOrderId) {
                Log.w(TAG, "Ignoring cancellation broadcast for a DIFFERENT Order ID: $cancelledOrderId")
                return
            }

            Log.e(TAG, "Cleaning up and exiting notification screen.")
            clearNotifications()
            val dashboardIntent = Intent(this@NewReqNotification, Dashboard::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("from_cancel", true)
                putExtra("cancel_reason", intent?.getStringExtra("cancel_reason"))
            }
            startActivity(dashboardIntent)
            finish()
        }
    }

    private val acceptReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            Log.e(TAG, "Broadcast received: Custom Offer ACCEPTED by user")
            clearNotifications()
            // Data is already saved in sendCustomBid(), so AcceptActivity will load it
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.e(TAG, "NewReqNotification: Activity Created (onCreate)")
        
        binding = NewOrderViewHolderBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or 
                           WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }

        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)

        progressDialog = ProgressDialog(this)

        binding.closeBtn.setOnClickListener(this)
        binding.accept.setOnClickListener(this)
        binding.decline.setOnClickListener(this)

        sLat = intent.getStringExtra("source_lat")
        sLong = intent.getStringExtra("source_long")
        dLat = intent.getStringExtra("destination_lat")
        dLong = intent.getStringExtra("destination_long")
        name = intent.getStringExtra("user_name")
        mobile = intent.getStringExtra("user_mobile")
        amount = intent.getStringExtra("amount")
        originalAmount = intent.getStringExtra("original_amount")
        discountAmount = intent.getStringExtra("discount_amount")
        stoppage = intent.getStringExtra("stoppage")
        source = intent.getStringExtra("source")
        destination = intent.getStringExtra("destination")
        stoppageDistance = intent.getStringExtra("stoppage_distance")
        stoppageTime = intent.getStringExtra("stoppage_time")
        destinationDistance = intent.getStringExtra("destination_distance")
        destinationTime = intent.getStringExtra("destination_time")
        val rawOrderId = intent.getStringExtra("order_id") ?: intent.getStringExtra("booking_id") ?: ""
        orderId = rawOrderId.replace("#", "").replace("/", "").trim()

        typeId = intent.getStringExtra("type_id") ?: intent.extras?.get("type_id")?.toString()
        rideType = intent.getStringExtra("type") ?: intent.getStringExtra("ride_type") ?: intent.extras?.get("ride_type")?.toString() ?: intent.extras?.get("type")?.toString()
        vehicleType = intent.getStringExtra("vehicle_type") ?: intent.getStringExtra("car_type") ?: intent.getStringExtra("category_name") ?: intent.getStringExtra("vehicle") ?: intent.getStringExtra("car_name") ?: ""
        paymentType = intent.getStringExtra("payment_type") ?: intent.extras?.get("pay_mode")?.toString() ?: "Cash"
        multiplier = intent.getStringExtra("multiplier") ?: intent.getStringExtra("multiplier_value")
        
        // Extract Min/Max amounts for Custom Booking (Robust parsing for decimals)
        minAmount = intent.getStringExtra("min_amount")?.toDoubleOrNull()?.toInt() ?: 0
        maxAmount = intent.getStringExtra("max_amount")?.toDoubleOrNull()?.toInt() ?: Int.MAX_VALUE
        offerId = intent.getStringExtra("offer_id")
        offerType = intent.getStringExtra("offer_type")
        offerValue = intent.getStringExtra("offer_value")?.toDoubleOrNull() ?: 0.0
        maxDiscountLimit = intent.getStringExtra("max_discount")?.toDoubleOrNull() ?: 0.0

        Log.e(TAG, "EXTRACTED from intent onCreate: typeId=$typeId, rideType=$rideType, offerId=$offerId, offerType=$offerType, offerValue=$offerValue, maxDiscountLimit=$maxDiscountLimit")

        // Try multiple possible keys for driver_stack_id
        driverStackId = intent.getStringExtra("driver_stack_id")
            ?: intent.getStringExtra("stack_id")
                    ?: intent.getStringExtra("id")
                    ?: ""

        sharedPreferences = getSharedPreferences("loginPref", MODE_PRIVATE)

        updateUI()
        setupNegotiationListeners()
        startTimer()

        // Log ALL intent extras for debugging
        Log.e(TAG, "=== NewReqNotification onCreate ===")
        Log.e(TAG, "order_id=$orderId, driver_stack_id=$driverStackId")
        Log.e(TAG, "amount=$amount, source=$source")
    }

    private fun startTimer() {
        val timerStr = intent.getStringExtra("timer") ?: intent.getStringExtra("ttl") ?: "20"
        val sanitizedValue = timerStr.filter { it.isDigit() }.toLongOrNull() ?: 20L
        
        // Final Fix: Force the timer to stay within a professional 15s to 20s range
        val totalSeconds = when {
            sanitizedValue > 1000000000000L -> { // Millisecond Timestamp
                ((sanitizedValue - System.currentTimeMillis()) / 1000).coerceIn(15, 20)
            }
            sanitizedValue > 1000000000L -> { // Second Timestamp
                (sanitizedValue - (System.currentTimeMillis() / 1000)).coerceIn(15, 20)
            }
            sanitizedValue >= 1000 -> { // Milliseconds Duration
                (sanitizedValue / 1000).coerceIn(15, 20)
            }
            else -> { // Seconds Duration
                sanitizedValue.coerceIn(15, 20)
            }
        }

        val receivedAt = intent.getLongExtra("received_at", System.currentTimeMillis())
        val currentTime = System.currentTimeMillis()
        val elapsedTimeMs = (currentTime - receivedAt).coerceAtLeast(0L)
        
        // Calculate remaining time, capped strictly at the desired range
        val remainingTimeMs = (totalSeconds * 1000) - elapsedTimeMs

        if (remainingTimeMs <= 1500) { // If less than 1.5s remains, auto-close
            Log.e(TAG, "Order already expired or too close to timeout. Closing.")
            ReqNotification.stopEmergencyAlert()
            clearNotifications()
            finish()
            return
        }

        binding.progressTimer.pivotX = 0f
        binding.progressTimer.scaleX = 1f

        countDownTimer?.cancel()
        countDownTimer = object : android.os.CountDownTimer(remainingTimeMs, 100) {
            override fun onTick(millisUntilFinished: Long) {
                val secondsLeft = (millisUntilFinished / 1000).toInt().coerceAtLeast(0)
                binding.timerPill.text = "${secondsLeft}s"
                
                val progress = millisUntilFinished.toFloat() / (totalSeconds * 1000).toFloat()
                binding.progressTimer.scaleX = progress.coerceIn(0f, 1f)
            }

            override fun onFinish() {
                binding.timerPill.text = "0s"
                binding.progressTimer.scaleX = 0f
                ReqNotification.stopEmergencyAlert()
                clearNotifications()
                finish()
            }
        }.start()
    }

    private fun updateUI() {
        lifecycleScope.launch(Dispatchers.Default) {
            // Fallback for missing pickup distance/time
            val pickupDistRaw = stoppageDistance ?: intent.getStringExtra("arrival_distance") ?: intent.getStringExtra("pickup_distance") ?: ""
            val pickupTimeRaw = stoppageTime ?: intent.getStringExtra("arrival_time") ?: intent.getStringExtra("pickup_time") ?: ""

            val tripDist = destinationDistance ?: "0"
            val formattedTripDist = if (tripDist.contains("km", true)) tripDist else "$tripDist km"
            val tripTime = destinationTime ?: "0 mins"

            val pickupDist = if (pickupDistRaw.trim().isEmpty()) "0" else pickupDistRaw
            val formattedPickupDist = if (pickupDist.contains("km", true)) pickupDist else "$pickupDist km"
            val pickupTime = if (pickupTimeRaw.trim().isEmpty()) "0 mins" else pickupTimeRaw

            val customerName = name ?: "Customer"

            var finalSource = source ?: "Unknown"
            var finalDest = destination ?: "Unknown"

            // Move Geocoding to background thread to prevent "Davey" lag
            if (stoppage != null && stoppage!!.contains("|||SRC:")) {
                try {
                    val parts = stoppage!!.split("|||")
                    for (part in parts) {
                        if (part.startsWith("SRC:")) finalSource = part.substring(4)
                        if (part.startsWith("DST:")) finalDest = part.substring(4)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error parsing stoppage hidden addresses: ${e.message}")
                }
            } else {
                try {
                    val geocoder = android.location.Geocoder(this@NewReqNotification, java.util.Locale.getDefault())
                    if (sLat != null && sLong != null) {
                        val sAddrs = geocoder.getFromLocation(sLat!!.toDouble(), sLong!!.toDouble(), 1)
                        if (!sAddrs.isNullOrEmpty()) finalSource = stripPlusCode(sAddrs[0].getAddressLine(0))
                    }
                    if (dLat != null && dLong != null) {
                        val dAddrs = geocoder.getFromLocation(dLat!!.toDouble(), dLong!!.toDouble(), 1)
                        if (!dAddrs.isNullOrEmpty()) finalDest = stripPlusCode(dAddrs[0].getAddressLine(0))
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Geocoder error: ${e.message}")
                }
            }

            finalSource = stripGenericNames(finalSource)
            finalDest = stripGenericNames(finalDest)
            source = finalSource
            destination = finalDest

            withContext(Dispatchers.Main) {
                // Only use binding.time for the customer name to avoid showing it twice
                binding.time.text = customerName
                binding.userName.visibility = View.GONE 
                
                // Highlighted Metadata: Compact strings for aesthetic badges
                binding.carType.text = "$pickupTime • $formattedPickupDist"
                binding.distance.text = "$tripTime • $formattedTripDist"
                
                // amount: the final price (discounted)
                // originalAmount: the full price (what driver sees per User App developer's update)
                val finalPrice = (amount ?: "0").filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 0.0
                val fullFare = (originalAmount ?: "0").filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: finalPrice
                
                android.util.Log.e("PRICE_SYNC", "Driver UI Debug -> intentAmount=$amount, intentOriginal=$originalAmount")
                android.util.Log.e("PRICE_SYNC", "Driver UI Calculated -> fullFare=$fullFare, finalPrice=$finalPrice")

                // Always prioritize showing the larger (Original) price to the driver
                val displayPrice = if (fullFare > 0.1) fullFare else finalPrice
                binding.price.text = "₹${Math.round(displayPrice)}"
                
                // Show Earn multiplier or Offer tag
                val multiplierVal = multiplier ?: ""
                val hasOffer = fullFare > finalPrice + 1.0
                
                if (hasOffer) {
                    binding.speed.visibility = View.VISIBLE
                    binding.speed.text = "OFFER APPLIED"
                    binding.speed.setBackgroundColor(android.graphics.Color.parseColor("#EAB20B"))
                } else if (multiplierVal.isNotEmpty() && multiplierVal != "1" && multiplierVal != "1.0") {
                    binding.speed.visibility = View.VISIBLE
                    binding.speed.text = if (multiplierVal.endsWith("x")) multiplierVal else "${multiplierVal}x"
                    binding.speed.setBackgroundColor(android.graphics.Color.parseColor("#22C55E"))
                } else {
                    binding.speed.visibility = View.VISIBLE
                    binding.speed.text = "EARN"
                    binding.speed.setBackgroundColor(android.graphics.Color.parseColor("#22C55E"))
                }

                // --- CUSTOM NEGOTIATION LOGIC ---
                if (rideType.equals("Custom", ignoreCase = true)) {
                    binding.customOfferPanel.visibility = View.VISIBLE
                    binding.accept.text = "➜ Send Offer"
                    
                    // Safety Fallback (Updated to be more conservative: 80% to 125% of fare)
                    if (minAmount <= 0 && displayPrice > 0) {
                        minAmount = (displayPrice * 0.8).toInt() 
                    }
                    if (maxAmount <= 0 || maxAmount == Int.MAX_VALUE) {
                        maxAmount = (displayPrice * 1.25).toInt() 
                    }

                    // Enable manual typing as requested: "driver can manually type or edit"
                    binding.etCustomAmount.isFocusable = true
                    binding.etCustomAmount.isFocusableInTouchMode = true
                    binding.etCustomAmount.isClickable = true
                    binding.etCustomAmount.isCursorVisible = true
                    binding.etCustomAmount.isEnabled = true
                    binding.etCustomAmount.isCursorVisible = true

                    // Initialize the input field with the user's initial offer (Full Fare)
                    // IMPORTANT: Coerce within API limits (min_amount/max_amount)
                    val initialBid = displayPrice.toInt().coerceIn(minAmount, maxAmount)
                    binding.etCustomAmount.setText(initialBid.toString())
                    binding.etCustomAmount.setSelection(binding.etCustomAmount.text.length)
                    
                    // Show initial "User Pays" info and range
                    updateUserPaysInfo(initialBid)
                } else {
                    binding.customOfferPanel.visibility = View.GONE
                    binding.accept.text = "✓ Accept ride"
                }

                binding.source.text = finalSource
                binding.destination.text = finalDest

                // Calculate Pickup Distance if missing
                if (pickupDist == "0" && sLat != null && sLong != null) {
                    calculatePickupDistance(sLat!!.toDouble(), sLong!!.toDouble())
                }
                
                // Calculate Trip Distance if missing
                if ((tripDist == "0" || tripDist == "0 km") && sLat != null && sLong != null && dLat != null && dLong != null) {
                    calculateTripDistance(sLat!!.toDouble(), sLong!!.toDouble(), dLat!!.toDouble(), dLong!!.toDouble())
                }

                if (!multiplier.isNullOrEmpty() && multiplier != "1" && multiplier != "1.0") {
                    binding.speed.visibility = View.VISIBLE
                    binding.speed.text = if (multiplier!!.endsWith("x")) multiplier else "${multiplier}x"
                } else {
                    binding.speed.visibility = View.GONE
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun calculateTripDistance(sLat: Double, sLong: Double, dLat: Double, dLong: Double) {
        val results = FloatArray(1)
        android.location.Location.distanceBetween(sLat, sLong, dLat, dLong, results)
        val distanceInKm = results[0] / 1000
        val timeInMins = (distanceInKm / 0.4).toInt().coerceAtLeast(2) // Est 24km/h for trip

        binding.distance.text = "$timeInMins mins • ${String.format("%.1f", distanceInKm)} km"
    }

    @SuppressLint("MissingPermission")
    private fun calculatePickupDistance(pickupLat: Double, pickupLong: Double) {
        val fusedLocationClient = com.google.android.gms.location.LocationServices.getFusedLocationProviderClient(this)
        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            if (location != null) {
                val results = FloatArray(1)
                android.location.Location.distanceBetween(
                    location.latitude, location.longitude,
                    pickupLat, pickupLong, results
                )
                val distanceInKm = results[0] / 1000
                val timeInMins = (distanceInKm / 0.5).toInt().coerceAtLeast(1) // Rough estimate: 30km/h

                binding.carType.text = "$timeInMins mins | ${String.format("%.1f", distanceInKm)} km"
            }
        }
    }

    private fun stripGenericNames(address: String): String {
        var result = address.replace(", India", "").replace(", West Bengal", "")

        val parts = result.split(",").map { it.trim() }.toMutableList()
        // Remove Plus Codes
        if (parts.isNotEmpty() && parts[0].contains("+") && parts[0].length <= 11) {
            parts.removeAt(0)
        }

        result = parts.joinToString(", ")

        // Remove PIN Codes (6 digits)
        result = result.replace(Regex("\\b\\d{6}\\b"), "")

        // Remove redundant "Mauza" patterns
        if (result.contains("Mauza", ignoreCase = true)) {
            result = result.replace(Regex("(?i)[0-9]*,?\\s*Mauza,?\\s*.*Mauza,?\\s*"), "")
        }

        // Final cleanup for commas
        result = result.replace(Regex(",\\s*,"), ",").trim().removeSuffix(",").trim()

        return if (result.isEmpty()) address else result
    }

    private fun stripPlusCode(address: String): String {
        val parts = address.split(",").map { it.trim() }
        if (parts.isNotEmpty()) {
            val firstPart = parts[0]
            if (firstPart.contains("+") && firstPart.length <= 11) {
                return parts.drop(1).joinToString(", ")
            }
        }
        return address
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        sLat = intent.getStringExtra("source_lat")
        sLong = intent.getStringExtra("source_long")
        dLat = intent.getStringExtra("destination_lat")
        dLong = intent.getStringExtra("destination_long")
        name = intent.getStringExtra("user_name")
        mobile = intent.getStringExtra("user_mobile")
        amount = intent.getStringExtra("amount")
        originalAmount = intent.getStringExtra("original_amount")
        discountAmount = intent.getStringExtra("discount_amount")
        stoppage = intent.getStringExtra("stoppage")
        source = intent.getStringExtra("source")
        destination = intent.getStringExtra("destination")
        stoppageDistance = intent.getStringExtra("stoppage_distance")
        stoppageTime = intent.getStringExtra("stoppage_time")
        destinationDistance = intent.getStringExtra("destination_distance")
        destinationTime = intent.getStringExtra("destination_time")
        val rawOrderId = intent.getStringExtra("order_id") ?: intent.getStringExtra("booking_id") ?: ""
        orderId = rawOrderId.replace("#", "").replace("/", "").trim()

        typeId = intent.getStringExtra("type_id") ?: intent.extras?.get("type_id")?.toString()
        rideType = intent.getStringExtra("type") ?: intent.getStringExtra("ride_type") ?: intent.extras?.get("ride_type")?.toString() ?: intent.extras?.get("type")?.toString()
        vehicleType = intent.getStringExtra("vehicle_type") ?: intent.getStringExtra("car_type") ?: intent.getStringExtra("category_name") ?: intent.getStringExtra("vehicle") ?: intent.getStringExtra("car_name") ?: ""
        paymentType = intent.getStringExtra("payment_type") ?: intent.getStringExtra("pay_mode") ?: "Cash"
        multiplier = intent.getStringExtra("multiplier") ?: intent.getStringExtra("multiplier_value")

        // Extract Min/Max amounts for Custom Booking
        minAmount = intent.getStringExtra("min_amount")?.toDoubleOrNull()?.toInt() ?: 0
        maxAmount = intent.getStringExtra("max_amount")?.toDoubleOrNull()?.toInt() ?: Int.MAX_VALUE

        Log.e(TAG, "EXTRACTED from intent onNewIntent: typeId=$typeId, rideType=$rideType, minAmount=$minAmount, maxAmount=$maxAmount")

        driverStackId = intent.getStringExtra("driver_stack_id")
            ?: intent.getStringExtra("stack_id")
                    ?: intent.getStringExtra("id")
                    ?: ""

        // Reset UI state for the new ride
        binding.accept.isEnabled = true
        binding.accept.alpha = 1.0f
        
        updateUI()
        setupNegotiationListeners()
        startTimer()
        Log.e(TAG, "=== NewReqNotification onNewIntent === order_id=$orderId")
    }

    override fun onClick(view: View) {
        // Stop the emergency sound as soon as any action is taken
        ReqNotification.stopEmergencyAlert()
        countDownTimer?.cancel()

        when (view.id) {
            R.id.closeBtn -> {
                clearNotifications()
                finish()
            }
            R.id.accept -> {
                progressDialog?.apply {
                    setTitle("onCab Driver")
                    setMessage("Please wait")
                    show()
                }
                
                if (rideType.equals("Custom", ignoreCase = true)) {
                    sendCustomBid()
                } else {
                    getAcceptOrder()
                }
            }
            R.id.decline -> {
                progressDialog?.apply {
                    setTitle("onCab Driver")
                    setMessage("Please wait")
                    show()
                }
                getDeclineOrder()
            }
        }
    }

    private fun clearNotifications() {
        try {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.cancel(53) // Booking notification ID from ReqNotification
            notificationManager.cancel(1002) // Simple notification ID
        } catch (e: Exception) {
            Log.e(TAG, "Error clearing notifications: ${e.message}")
        }
    }

    private fun getAcceptOrder() {
        val stackId = driverStackId ?: ""
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        val orderIdVal = orderId ?: ""
        val passengerId = intent.getStringExtra("user_id") ?: ""

        Log.e(TAG, "=== ACCEPT ORDER ===")
        Log.e(TAG, "driver_stack_id='$stackId', order_id='$orderIdVal', driver_id='$driverId', passenger_id='$passengerId'")

        val params = mutableMapOf<String, String>()
        params["status"] = "Accept"
        
        // Driver Identification
        if (driverId.isNotEmpty()) {
            params["driver_id"] = driverId
        }
        
        // Ride Identification
        if (stackId.isNotEmpty()) {
            params["driver_stack_id"] = stackId
            params["id"] = stackId
        }
        
        if (orderIdVal.isNotEmpty()) {
            val cleanOrderId = orderIdVal.replace("#", "").replace("/", "").trim()
            params["order_id"] = cleanOrderId
            params["booking_id"] = cleanOrderId
        }

        // Passenger Identification (CRITICAL for synchronization)
        if (passengerId.isNotEmpty()) {
            params["user_id"] = passengerId
            params["passenger_id"] = passengerId
            params["customer_id"] = passengerId
            params["customer_user_id"] = passengerId
        }
        
        // Send driver's current location to backend so user can track arrival
        val currentLat = sharedPreferences.getString("latitude", "") ?: ""
        val currentLng = sharedPreferences.getString("longitude", "") ?: ""
        if (currentLat.isNotEmpty() && currentLng.isNotEmpty()) {
            params["driver_lat"] = currentLat
            params["driver_long"] = currentLng
            params["lat"] = currentLat 
            params["long"] = currentLng
        }

        // Fetch ride type and mode from the extracted variables
        val extTypeId = typeId ?: ""
        val extRideType = rideType ?: ""

        // According to documentation: type_id is recommended for this endpoint
        if (extTypeId.isNotEmpty()) {
            params["type_id"] = extTypeId
            params["ride_type_id"] = extTypeId
            params["vehicle_type_id"] = extTypeId
        }

        // Send the ride mode (Instant, Custom, etc.)
        if (extRideType.isNotEmpty()) {
            params["type"] = extRideType
        }

        // If ride_type was specifically passed (Daily, Rental, etc.), send it
        val specificRideType = intent.getStringExtra("ride_type") ?: ""
        if (specificRideType.isNotEmpty()) {
            params["ride_type"] = specificRideType
        } else if (extRideType == "Instant" || extRideType == "Custom") {
            params["ride_type"] = "Daily"
        }

        Log.e(TAG, "Accept params being sent: $params")

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driveracceptdecline, params)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        val responseStr = response.body()?.string() ?: ""
                        Log.e(TAG, "Server Response: $responseStr")
                        try {
                            val jsonObject = JSONObject(responseStr)
                            val status = jsonObject.optString("status")
                            val message = jsonObject.optString("message")

                            // Cleanly check for success
                            val isActuallyAccepted = status == "200" || status == "success" ||
                                                     message.contains("Success", ignoreCase = true)

                            if (isActuallyAccepted) {
                                Log.e(TAG, "Accept Success - saving trip data and starting AcceptActivity")
                                sharedPreferences.edit().apply {
                                    putString("s_lat", sLat)
                                    putString("s_long", sLong)
                                    putString("d_lat", dLat)
                                    putString("d_long", dLong)
                                    
                                    // CRITICAL SYNC: Save Original Fare for driver display
                                    val fullFare = if (originalAmount != null && originalAmount != "0" && originalAmount != "null") originalAmount else amount
                                    putString("amount", fullFare)
                                    putString("original_amount", fullFare)
                                    putString("discount_amount", discountAmount)
                                    putString("payable_amount", amount)

                                    putString("name", name)
                                    putString("user_mobile", mobile)
                                    // Robust customer ID check
                                    val userIdForPrefs = intent.getStringExtra("user_id") ?: ""
                                    putString("customer_user_id", userIdForPrefs)
                                    putString("source", source)
                                    putString("destination", destination)
                                    putString("current_order_id", orderIdVal)
                                    putString("driver_stack_id", stackId)
                                    putString("vehicle_type", vehicleType)
                                    putString("payment_type", paymentType)
                                    putInt("current_trip_status", 0)
                                    apply()
                                }
                                
                                val finalCustomerId = intent.getStringExtra("user_id") ?: ""
                                Log.d(TAG, "Trip accepted and saved locally. Order: $orderIdVal, Customer: $finalCustomerId")

                                val nextIntent = Intent(this@NewReqNotification, AcceptActivity::class.java).apply {
                                    putExtra("order_id", orderIdVal)
                                    putExtra("driver_stack_id", stackId)
                                    putExtra("source_lat", sLat)
                                    putExtra("source_long", sLong)
                                    putExtra("destination_lat", dLat)
                                    putExtra("destination_long", dLong)
                                    putExtra("customer_user_id", finalCustomerId)
                                }
                                startActivity(nextIntent)
                                progressDialog?.dismiss()
                                clearNotifications()

                                val displayMsg = if (status == "500") "Order Accepted (Server sync)" else message.ifEmpty { "Order Accepted" }
                                Toast.makeText(this@NewReqNotification, displayMsg, Toast.LENGTH_SHORT).show()
                                finish()
                            } else {
                                Log.e(TAG, "Accept FAILED: status=$status, message=$message")
                                progressDialog?.dismiss()
                                clearNotifications()
                                Toast.makeText(this@NewReqNotification, message.ifEmpty { "Failed to accept order" }, Toast.LENGTH_LONG).show()
                                finish()
                            }
                        } catch (e: JSONException) {
                            Log.e(TAG, "JSON Parse Error: ${e.message}")
                            progressDialog?.dismiss()
                            clearNotifications()
                            Toast.makeText(this@NewReqNotification, "Response Error: ${e.message}", Toast.LENGTH_SHORT).show()
                            finish()
                        }
                    } else {
                        val code = response.code()
                        val errorBody = response.errorBody()?.string() ?: ""
                        Log.e(TAG, "Network Error details: $code, $errorBody")

                        progressDialog?.dismiss()

                        if (code == 429) {
                            Toast.makeText(this@NewReqNotification, "Server busy. Please try again in 5 seconds.", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(this@NewReqNotification, "Network Error: $code", Toast.LENGTH_SHORT).show()
                            clearNotifications()
                            finish()
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Log.e(TAG, "Network Error: ${e.message}")
                    Toast.makeText(this@NewReqNotification, "Network Error: ${e.message}", Toast.LENGTH_SHORT).show()
                    progressDialog?.dismiss()
                    clearNotifications()
                    finish()
                }
            }
        }
    }

    private fun getDeclineOrder() {
        val stackId = driverStackId ?: ""
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        val orderIdVal = orderId ?: ""
        val passengerId = intent.getStringExtra("user_id") ?: ""

        Log.e(TAG, "=== DECLINE ORDER === stackId=$stackId, orderId=$orderIdVal")

        val params = mutableMapOf<String, String>()
        params["status"] = "Decline"
        params["user_id"] = driverId 
        params["driver_id"] = driverId
        params["cancelled_by"] = "Driver"
        
        // Target Passenger (Ensure they see request as 'Declined')
        if (passengerId.isNotEmpty()) {
            params["customer_user_id"] = passengerId
            params["passenger_id"] = passengerId
        }
        
        if (stackId.isNotEmpty()) {
            params["driver_stack_id"] = stackId
            params["id"] = stackId
        }
        if (orderIdVal.isNotEmpty()) {
            val cleanOrderId = orderIdVal.replace("#", "").replace("/", "").trim()
            params["order_id"] = cleanOrderId
            params["booking_id"] = cleanOrderId
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driveracceptdecline, params)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        val responseStr = response.body()?.string() ?: ""
                        Log.e(TAG, "Decline Response: $responseStr")
                        try {
                            val jsonObject = JSONObject(responseStr)
                            val status = jsonObject.optString("status")
                            val message = jsonObject.optString("message")

                            if (status == "200" || status == "success" || message.contains("success", true)) {
                                progressDialog?.dismiss()
                                clearNotifications()
                                Toast.makeText(this@NewReqNotification, "Order Declined", Toast.LENGTH_SHORT).show()
                                finish()
                            } else {
                                progressDialog?.dismiss()
                                clearNotifications()
                                Toast.makeText(this@NewReqNotification, message.ifEmpty { "Decline Failed" }, Toast.LENGTH_SHORT).show()
                                finish()
                            }
                        } catch (e: JSONException) {
                            progressDialog?.dismiss()
                            clearNotifications()
                            finish()
                        }
                    } else {
                        progressDialog?.dismiss()
                        clearNotifications()
                        Toast.makeText(this@NewReqNotification, "Error: ${response.code()}", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    clearNotifications()
                    Toast.makeText(this@NewReqNotification, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        }
    }

    private fun setupNegotiationListeners() {
        binding.btnMinus20.setOnClickListener {
            val input = binding.etCustomAmount.text.toString().filter { it.isDigit() }
            val current = input.toIntOrNull() ?: 0
            if (current <= minAmount) {
                Toast.makeText(this, "Minimum fare limit: ₹$minAmount", Toast.LENGTH_SHORT).show()
            } else {
                val next = (current - 20).coerceAtLeast(minAmount)
                binding.etCustomAmount.setText(next.toString())
                binding.etCustomAmount.setSelection(binding.etCustomAmount.text.length)
                updateUserPaysInfo(next)
            }
        }

        binding.btnMinus10.setOnClickListener {
            val input = binding.etCustomAmount.text.toString().filter { it.isDigit() }
            val current = input.toIntOrNull() ?: 0
            if (current <= minAmount) {
                Toast.makeText(this, "Minimum fare limit: ₹$minAmount", Toast.LENGTH_SHORT).show()
            } else {
                val next = (current - 10).coerceAtLeast(minAmount)
                binding.etCustomAmount.setText(next.toString())
                binding.etCustomAmount.setSelection(binding.etCustomAmount.text.length)
                updateUserPaysInfo(next)
            }
        }

        binding.btnPlus10.setOnClickListener {
            val input = binding.etCustomAmount.text.toString().filter { it.isDigit() }
            val current = input.toIntOrNull() ?: 0
            if (current >= maxAmount) {
                Toast.makeText(this, "Maximum fare limit: ₹$maxAmount", Toast.LENGTH_SHORT).show()
            } else {
                val next = (current + 10).coerceAtMost(maxAmount)
                binding.etCustomAmount.setText(next.toString())
                binding.etCustomAmount.setSelection(binding.etCustomAmount.text.length)
                updateUserPaysInfo(next)
            }
        }

        binding.btnPlus20.setOnClickListener {
            val input = binding.etCustomAmount.text.toString().filter { it.isDigit() }
            val current = input.toIntOrNull() ?: 0
            if (current >= maxAmount) {
                Toast.makeText(this, "Maximum fare limit: ₹$maxAmount", Toast.LENGTH_SHORT).show()
            } else {
                val next = (current + 20).coerceAtMost(maxAmount)
                binding.etCustomAmount.setText(next.toString())
                binding.etCustomAmount.setSelection(binding.etCustomAmount.text.length)
                updateUserPaysInfo(next)
            }
        }
        
        // Add manual entry validation
        binding.etCustomAmount.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                val inputStr = s.toString()
                if (inputStr.isEmpty()) return
                
                val input = inputStr.toIntOrNull() ?: 0
                if (input > maxAmount) {
                    binding.etCustomAmount.setText(maxAmount.toString())
                    binding.etCustomAmount.setSelection(binding.etCustomAmount.text.length)
                    Toast.makeText(this@NewReqNotification, "Maximum fare limit: ₹$maxAmount", Toast.LENGTH_SHORT).show()
                    updateUserPaysInfo(maxAmount)
                } else if (input < minAmount && inputStr.length >= minAmount.toString().length) {
                    // Only show warning if they've typed enough digits to possibly match minAmount
                    // but don't force auto-correct immediately while typing as it's disruptive
                    updateUserPaysInfo(input)
                } else {
                    updateUserPaysInfo(input)
                }
            }
        })
    }

    private fun updateUserPaysInfo(driverBid: Int) {
        var newDiscountAmount = 0.0
        if (!offerId.isNullOrEmpty()) {
            if (offerType.equals("PERCENTAGE", ignoreCase = true)) {
                newDiscountAmount = (driverBid * offerValue) / 100.0
                if (maxDiscountLimit > 0 && newDiscountAmount > maxDiscountLimit) {
                    newDiscountAmount = maxDiscountLimit
                }
            } else {
                newDiscountAmount = offerValue
            }
        }
        
        val finalUserPrice = (driverBid - newDiscountAmount).coerceAtLeast(1.0)
        
        // Dynamic Label: Show User Payment + API Limits
        binding.tvUserFinalAmount.visibility = View.VISIBLE
        binding.tvUserFinalAmount.text = "User pays ₹${finalUserPrice.toInt()} | Range: ₹$minAmount - ₹$maxAmount"
    }

    private fun sendCustomBid() {
        val proposedAmountStr = binding.etCustomAmount.text.toString().trim()
        val proposedAmount = proposedAmountStr.toIntOrNull() ?: 0

        if (proposedAmountStr.isEmpty() || proposedAmount <= 0) {
            progressDialog?.dismiss()
            Toast.makeText(this, "Please enter a valid fare amount", Toast.LENGTH_SHORT).show()
            return
        }

        if (proposedAmount < minAmount) {
            progressDialog?.dismiss()
            Toast.makeText(this, "Amount cannot be lower than ₹$minAmount", Toast.LENGTH_SHORT).show()
            return
        }

        if (proposedAmount > maxAmount) {
            progressDialog?.dismiss()
            Toast.makeText(this, "Amount cannot be higher than ₹$maxAmount", Toast.LENGTH_SHORT).show()
            return
        }

        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        val orderIdVal = (orderId ?: intent.getStringExtra("order_id") ?: "").replace("#", "").replace("/", "").trim()

        if (driverId.isEmpty() || orderIdVal.isEmpty()) {
            progressDialog?.dismiss()
            Toast.makeText(this, "Session or Order information missing", Toast.LENGTH_SHORT).show()
            return
        }

        // Calculate Recalculated Final Amount for the Backend/User
        var newFinalAmount = proposedAmount.toDouble()
        var newDiscountAmount = 0.0

        if (!offerId.isNullOrEmpty()) {
            if (offerType.equals("PERCENTAGE", ignoreCase = true)) {
                newDiscountAmount = (proposedAmount * offerValue) / 100.0
                if (maxDiscountLimit > 0 && newDiscountAmount > maxDiscountLimit) {
                    newDiscountAmount = maxDiscountLimit
                }
            } else {
                // FLAT discount
                newDiscountAmount = offerValue
            }
            newFinalAmount = (proposedAmount - newDiscountAmount).coerceAtLeast(1.0)
        }

        val params = mutableMapOf<String, String>()
        
        // DRIVER IDENTIFICATION
        params["driver_id"] = driverId
        
        // RIDE IDENTIFICATION
        params["order_id"] = orderIdVal
        params["booking_id"] = orderIdVal
        if (!driverStackId.isNullOrEmpty()) {
            params["driver_stack_id"] = driverStackId!!
            params["stack_id"] = driverStackId!!
        }

        // BID DETAILS
        params["custom_amount"] = proposedAmountStr
        params["amount"] = proposedAmountStr 
        params["price"] = proposedAmountStr
        
        // OFFER DATA (CRITICAL: Recalculated for User Sight)
        if (!offerId.isNullOrEmpty()) {
            params["offer_id"] = offerId!!
            params["original_amount"] = proposedAmountStr
            params["offer_discount_amount"] = newDiscountAmount.toInt().toString()
            params["final_amount"] = newFinalAmount.toInt().toString()
            params["payable_amount"] = newFinalAmount.toInt().toString()
            Log.e(TAG, "SENDING BID WITH OFFER: Bid=$proposedAmount, RecalcUserPrice=$newFinalAmount")
        }
        
        // PASSENGER IDENTIFICATION (Target for FCM)
        // Using multiple keys to ensure the backend identifies the recipient correctly
        val passengerId = intent.getStringExtra("user_id") ?: ""
        if (passengerId.isNotEmpty()) {
            params["user_id"] = passengerId
            params["passenger_id"] = passengerId
            params["customer_id"] = passengerId
            params["customer_user_id"] = passengerId
            params["id"] = passengerId 
        }
        
        // DRIVER IDENTIFICATION (Sender)
        params["driver_id"] = driverId
        params["driverId"] = driverId
        
        // RIDE IDENTIFICATION
        params["order_id"] = orderIdVal
        params["booking_id"] = orderIdVal
        if (!driverStackId.isNullOrEmpty()) {
            params["driver_stack_id"] = driverStackId!!
            params["stack_id"] = driverStackId!!
        }
        
        // DRIVER LOCATION (For 'User Sight' map update)
        val currentLat = sharedPreferences.getString("latitude", "") ?: ""
        val currentLng = sharedPreferences.getString("longitude", "") ?: ""
        if (currentLat.isNotEmpty() && currentLng.isNotEmpty()) {
            params["lat"] = currentLat
            params["long"] = currentLng
            params["latitude"] = currentLat
            params["longitude"] = currentLng
            params["driver_lat"] = currentLat
            params["driver_long"] = currentLng
        }

        // RIDE TYPE METADATA
        val extTypeId = typeId ?: ""
        val extRideType = rideType ?: ""
        
        Log.d(TAG, "Syncing Bid Metadata -> typeId: '$extTypeId', rideType: '$extRideType'")

        if (extTypeId.isNotEmpty()) {
            params["type_id"] = extTypeId
            params["ride_type_id"] = extTypeId
            params["vehicle_type_id"] = extTypeId
        }

        if (extRideType.isNotEmpty()) {
            params["type"] = extRideType
            params["ride_type"] = extRideType
        }

        Log.e(TAG, ">>> FINAL DEBUG: CUSTOM BID PAYLOAD <<<")
        Log.e(TAG, "URL: ${Urls.driver_custom_rate}")
        params.forEach { (k, v) -> Log.e(TAG, "  Param: $k = $v") }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driver_custom_rate, params)
                val responseStr = if (response.isSuccessful) {
                    response.body()?.string() ?: ""
                } else {
                    response.errorBody()?.string() ?: ""
                }
                
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    Log.e(TAG, ">>> FINAL DEBUG: SERVER RESPONSE <<<")
                    Log.e(TAG, "Code: ${response.code()}")
                    Log.e(TAG, "Body: $responseStr")

                    try {
                        val jsonObject = JSONObject(responseStr)
                        val status = jsonObject.optString("status").trim()
                        val message = jsonObject.optString("message", jsonObject.optString("msg", ""))
                        
                        // EXTENDED SUCCESS DETECTION: 
                        // Your server sometimes returns a JSON with 'app_type_id' and 'sql_result' on success
                        // without an explicit 'status: 200' field.
                        val hasSqlResult = jsonObject.has("sql_result")
                        val hasAppTypeId = jsonObject.has("app_type_id")

                        val isActuallySuccess = response.isSuccessful && 
                                               (status == "200" || status == "success" || 
                                                hasSqlResult || hasAppTypeId ||
                                                message.contains("success", ignoreCase = true) ||
                                                message.contains("sent to user", ignoreCase = true))

                        if (isActuallySuccess) {
                            Log.e(TAG, ">>> CUSTOM BID SUCCESS <<<")
                            Toast.makeText(this@NewReqNotification, "Offer sent! Waiting for customer...", Toast.LENGTH_LONG).show()
                            
                            // Save complete trip context so AcceptActivity is ready
                            sharedPreferences.edit().apply {
                                putString("s_lat", sLat); putString("s_long", sLong)
                                putString("d_lat", dLat); putString("d_long", dLong)
                                putString("amount", proposedAmountStr) // The bid amount
                                putString("original_amount", proposedAmountStr)
                                putString("payable_amount", newFinalAmount.toInt().toString())
                                putString("name", name)
                                putString("user_mobile", mobile)
                                val finalCustomerId = intent.getStringExtra("user_id") ?: ""
                                putString("customer_user_id", finalCustomerId)
                                putString("source", source); putString("destination", destination)
                                putString("current_order_id", orderIdVal)
                                putString("driver_stack_id", driverStackId)
                                putString("vehicle_type", vehicleType)
                                putString("payment_type", paymentType)
                                putInt("current_trip_status", 0)
                                apply()
                            }

                            binding.accept.isEnabled = false
                            binding.accept.alpha = 0.5f
                            binding.accept.text = "Sent..."
                        } else {
                            Log.e(TAG, "CUSTOM BID FAILED - Message: $message")
                            val finalError = if (message.isNotEmpty() && message != "Error") message else "Offer could not be sent (Status: $status)"
                            Toast.makeText(this@NewReqNotification, finalError, Toast.LENGTH_LONG).show()
                        }
                    } catch (e: JSONException) {
                        Log.e(TAG, "JSON error: ${e.message}")
                        if (response.isSuccessful && (responseStr.contains("success", true) || responseStr.contains("sql_result", true))) {
                            Toast.makeText(this@NewReqNotification, "Offer sent successfully", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(this@NewReqNotification, "Server format error", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog?.dismiss()
                    Log.e(TAG, "Network Exception in sendCustomBid: ${e.message}")
                    Toast.makeText(this@NewReqNotification, "Network error. Please try again.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        androidx.localbroadcastmanager.content.LocalBroadcastManager.getInstance(this).registerReceiver(
            cancelReceiver,
            IntentFilter("com.oncab.driver.RIDE_CANCELLED")
        )
        androidx.localbroadcastmanager.content.LocalBroadcastManager.getInstance(this).registerReceiver(
            acceptReceiver,
            IntentFilter("com.oncab.driver.CUSTOM_ORDER_ACCEPTED")
        )
    }

    override fun onStop() {
        super.onStop()
        ReqNotification.stopEmergencyAlert()

        try {
            androidx.localbroadcastmanager.content.LocalBroadcastManager.getInstance(this).unregisterReceiver(cancelReceiver)
            androidx.localbroadcastmanager.content.LocalBroadcastManager.getInstance(this).unregisterReceiver(acceptReceiver)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        countDownTimer?.cancel()
        ReqNotification.stopEmergencyAlert()
    }
}
