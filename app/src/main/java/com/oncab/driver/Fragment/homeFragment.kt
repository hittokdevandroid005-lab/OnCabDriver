package com.oncab.driver.Fragment

import android.Manifest
import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Context.MODE_PRIVATE
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.location.Geocoder
import android.location.Location
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.widget.AppCompatButton
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.facebook.shimmer.ShimmerFrameLayout
import com.google.android.gms.location.*
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.*
import com.google.android.material.snackbar.Snackbar
import com.oncab.driver.R
import com.oncab.driver.databinding.FragmentHomeBinding
import com.oncab.driver.directionhelpers.TaskLoadedCallback
import com.oncab.driver.Classes.FacebookAnalyticsHelper
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.*

import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresPermission
import androidx.core.content.ContentProviderCompat.requireContext
import com.oncab.driver.Activity.BaseActivity

import com.oncab.driver.Classes.NetworkUtils
import com.oncab.driver.Network.ApiClient
import com.oncab.driver.Network.Urls
import com.oncab.driver.ui.main.Dashboard
import com.oncab.driver.ui.wallet.EarningHistory
import com.oncab.driver.ui.wallet.RechargeDetails

class HomeFragment : Fragment(), OnMapReadyCallback, GoogleMap.OnMapLongClickListener, GoogleMap.OnMarkerDragListener, TaskLoadedCallback {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private lateinit var sharedPreferences: SharedPreferences
    private var checkingStatus = ""
    private var alertDialog: AlertDialog? = null
    private var approvalDialog: AlertDialog? = null
    private var builder: AlertDialog.Builder? = null

    private val gpsLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (_binding == null) return@registerForActivityResult
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            Log.d("GPS_DEBUG", "User enabled GPS via direct popup from Home")
            // After enabling GPS, try checkInCheckOut again if they were trying to go online
            if (checkingStatus != "You are Online") {
                checkInCheckOut(binding.swipeOnline, "checkin")
            }
        } else {
            Log.e("GPS_DEBUG", "User declined GPS via direct popup from Home")
            updateStatusUI(checkingStatus) // Slide button back
        }
    }

    private fun checkGpsStatusAndProceed(action: () -> Unit) {
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000).build()
        val builder = LocationSettingsRequest.Builder().addLocationRequest(locationRequest).setAlwaysShow(true)
        val client = LocationServices.getSettingsClient(requireActivity())
        val task = client.checkLocationSettings(builder.build())

        task.addOnSuccessListener {
            action()
        }

        task.addOnFailureListener { exception ->
            if (exception is com.google.android.gms.common.api.ResolvableApiException) {
                try {
                    val intentSenderRequest = androidx.activity.result.IntentSenderRequest.Builder(exception.resolution).build()
                    gpsLauncher.launch(intentSenderRequest)
                } catch (e: Exception) {}
            } else {
                Toast.makeText(requireContext(), "Please enable GPS to continue", Toast.LENGTH_SHORT).show()
                updateStatusUI(checkingStatus)
            }
        }
    }

    private var mLastLocation: Location? = null
    private var lat: Double? = null
    private var lang: Double? = null
    private var mMap: GoogleMap? = null
    private var geocoder: Geocoder? = null
    private var fusedLocationProviderClient: FusedLocationProviderClient? = null
    private var locationRequest: LocationRequest? = null

    private var userLocationMarker: Marker? = null
    private var userLocationAccuracyCircle: Circle? = null
    private var approvalStatus = 0
    private var offerDialogShown = false

    // Stats data
    private var driverRating = "0.0"
    private var driverRatingCount = "0"
    private var todayRides = "0"
    private var completedRides = "0"
    private var cancelledRides = "0"
    private var todayEarnings = "0"
    private var totalEarnings = "0"
    private var totalRides = "0"
    private var remainingValidityHours = "0"

    private var isHomeRideActive = false
    private var lastCameraMoveTime = 0L
    private var validityExpiryTimeMillis: Long
        get() = sharedPreferences.getLong("validity_expiry_timestamp", 0L)
        set(value) = sharedPreferences.edit().putLong("validity_expiry_timestamp", value).apply()

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(locationResult: LocationResult) {
            super.onLocationResult(locationResult)
            if (_binding == null) return
            mMap?.let {
                locationResult.lastLocation?.let { location ->
                    mLastLocation = location
                    binding.progressBar.visibility = View.GONE
                    lat = location.latitude
                    lang = location.longitude
                    setUserLocationMarker(location)
                }
            }
        }
    }

    /**
     * Populate the offline orders area. This is a minimal implementation that adds
     * simple TextViews into the `offlineListContainer`. Replace the network
     * request below with your real API (or local DB) to populate actual offline
     * orders. Current placeholder shows a friendly message or sample items.
     */
    private fun fetchOfflineOrders() {
        // Clear previous list
        binding.offlineListContainer.removeAllViews()

        val loading = ProgressBar(requireContext())
        binding.offlineListContainer.addView(loading)

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Example: If you have an API endpoint to fetch offline orders, call it here.
                // val params = mapOf("driver_id" to (sharedPreferences.getString("driver_id", "") ?: ""))
                // val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverorderlist, params)
                // parse response and build views

                // Simulate small delay for UI
                Thread.sleep(250)

                val sample = listOf("Offline order #12345", "Offline order #12346 (needs sync)")

                withContext(Dispatchers.Main) {
                    binding.offlineListContainer.removeAllViews()
                    if (sample.isEmpty()) {
                        val tv = TextView(requireContext()).apply {
                            text = "No offline orders"
                            setTextColor(android.graphics.Color.WHITE)
                            textSize = 14f
                            setPadding(12, 12, 12, 12)
                        }
                        binding.offlineListContainer.addView(tv)
                    } else {
                        for (item in sample) {
                            val tv = TextView(requireContext()).apply {
                                text = item
                                setTextColor(android.graphics.Color.WHITE)
                                textSize = 14f
                                setPadding(12, 12, 12, 12)
                                setBackgroundResource(android.R.color.transparent)
                            }
                            // Add click listener placeholder - open detailed view / sync / API
                            tv.setOnClickListener {
                                Toast.makeText(requireContext(), "Clicked: $item", Toast.LENGTH_SHORT).show()
                            }
                            binding.offlineListContainer.addView(tv)
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    binding.offlineListContainer.removeAllViews()
                    val tv = TextView(requireContext()).apply {
                        text = "Failed to load offline orders"
                        setTextColor(android.graphics.Color.WHITE)
                        textSize = 14f
                        setPadding(12, 12, 12, 12)
                    }
                    binding.offlineListContainer.addView(tv)
                }
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sharedPreferences = requireActivity().getSharedPreferences("loginPref", MODE_PRIVATE)

        // DEBUG: Check what vehicle type we have
        val currentVType = sharedPreferences.getString("vehicle_type_id", "NOT_FOUND")
        android.util.Log.e("VEHICLE_TYPE_DEBUG", "Current vehicle_type_id in sharedPrefs: $currentVType")

        // Immediate UI setup based on local state to prevent flicker
        val savedStatus = sharedPreferences.getString("online_status", "You are Offline") ?: "You are Offline"
        checkingStatus = savedStatus
        updateStatusUI(savedStatus)

        driverStatus()
        driverApproval()
        fetchDriverStats()

        // Show offline orders header when driver is offline. Hidden when online.
        if (checkingStatus == "You are Offline") {
            binding.offlineOrdersHeader.visibility = View.VISIBLE
        } else {
            binding.offlineOrdersHeader.visibility = View.GONE
            binding.offlineExpandable.visibility = View.GONE
        }

        // Toggle expandable offline orders area when header is clicked (only when offline)
        binding.offlineOrdersHeader.setOnClickListener {
            if (checkingStatus == "You are Offline") {
                val newVis = if (binding.offlineExpandable.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                binding.offlineExpandable.visibility = newVis
                // rotate arrow (if present)
                try { binding.offlineArrow.rotation = if (newVis == View.VISIBLE) 180f else 0f } catch (_: Exception) {}
                if (newVis == View.VISIBLE) {
                    // populate list; developer can replace fetchOfflineOrders with an API call
                    fetchOfflineOrders()
                }
            } else {
                // When online, the offline header should not be clickable, keep it hidden
                binding.offlineOrdersHeader.visibility = View.GONE
            }
        }

        binding.swipeOnline.setOnStateChangeListener(object : com.oncab.driver.Classes.SwipeButton.OnStateChangeListener {
            override fun onStateChange(active: Boolean) {
                // Determine if we are actually changing state or just syncing
                val isCurrentlyOnline = checkingStatus == "You are Online"
                if (active != isCurrentlyOnline) {
                    if (active) {
                        onlineDialog(R.layout.alert_dialog_checkin)
                    } else {
                        offlineDialog(R.layout.alert_dialog_checkin)
                    }
                }
            }
        })

        binding.ratingLayout.setOnClickListener { ratingDialog(R.layout.rating_popup) }
        binding.rideLayout.setOnClickListener { rideDialog(R.layout.ride_popup_layout) }
        binding.earningLayout.setOnClickListener { earningDialog(R.layout.earning_popup) }
        binding.help.setOnClickListener { Toast.makeText(context, "Work in progress...", Toast.LENGTH_SHORT).show() }
        binding.driverLocationStatus.setOnClickListener { homeLocationDialog(R.layout.back_to_home_popup) }
        binding.changeCarType.setOnClickListener {

// later open it w           validityDialog(R.layout.validity_popup)

        }

        val mapFragment = childFragmentManager.findFragmentById(R.id.map) as SupportMapFragment?
        mapFragment?.getMapAsync(this)
        geocoder = Geocoder(requireContext())
        fusedLocationProviderClient = LocationServices.getFusedLocationProviderClient(requireActivity())

        locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1500)
            .setMinUpdateIntervalMillis(1000)
            .setWaitForAccurateLocation(true)
            .build()
    }

    override fun onMapReady(googleMap: GoogleMap) {
        if (_binding == null) return
        android.util.Log.d("MAP_DEBUG", "onMapReady called")
        mMap = googleMap
        mMap?.mapType = GoogleMap.MAP_TYPE_NORMAL
        mMap?.setOnMapLongClickListener(this)
        mMap?.setOnMarkerDragListener(this)

        // Disable standard blue dot to avoid overlap with our car icon
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            mMap?.isMyLocationEnabled = false 
            mMap?.uiSettings?.isMyLocationButtonEnabled = true
        }

        // 1. Try to get real last location from FusedLocationProvider (fast and accurate)
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            fusedLocationProviderClient?.lastLocation?.addOnSuccessListener { location ->
                if (location != null && _binding != null) {
                    android.util.Log.d("MAP_DEBUG", "Fused lastLocation found")
                    setUserLocationMarker(location)
                    binding.progressBar.visibility = View.GONE
                }
            }
        }

        // 2. Immediate load from SharedPreferences cache
        val savedLat = sharedPreferences.getString("latitude", null)?.toDoubleOrNull()
        val savedLong = sharedPreferences.getString("longitude", null)?.toDoubleOrNull()

        if (savedLat != null && savedLong != null) {
            lat = savedLat
            lang = savedLong
            val lastLatLng = LatLng(savedLat, savedLong)
            mMap?.moveCamera(CameraUpdateFactory.newLatLngZoom(lastLatLng, 17f))

            if (userLocationMarker == null) {
                val markerOptions = MarkerOptions()
                    .position(lastLatLng)
                    .icon(BitmapDescriptorFactory.fromResource(R.drawable.location_marker_new))
                    .anchor(0.5f, 0.5f)
                    .zIndex(1000f)
                userLocationMarker = mMap?.addMarker(markerOptions)
            }
            binding.progressBar.visibility = View.GONE
        } else {
            // Default view if no cache
            val defaultLoc = LatLng(23.90, 87.85)
            mMap?.moveCamera(CameraUpdateFactory.newLatLngZoom(defaultLoc, 17f))
            binding.progressBar.visibility = View.VISIBLE
        }
        
        // Failsafe: Hide progress bar after 5 seconds
        Handler(Looper.getMainLooper()).postDelayed({
            if (_binding != null && binding.progressBar.visibility == View.VISIBLE) {
                binding.progressBar.visibility = View.GONE
            }
        }, 5000)
    }

    private fun setUserLocationMarker(location: Location) {
        val latLng = LatLng(location.latitude, location.longitude)
        if (userLocationMarker == null) {
            val markerOptions = MarkerOptions()
                .position(latLng)
                .icon(BitmapDescriptorFactory.fromResource(R.drawable.location_marker_new))
                .rotation(location.bearing)
                .anchor(0.5f, 0.5f)
                .zIndex(1000f)
            userLocationMarker = mMap?.addMarker(markerOptions)
            mMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(latLng, 17f))
            lastCameraMoveTime = System.currentTimeMillis()
        } else {
            userLocationMarker?.position = latLng
            userLocationMarker?.rotation = location.bearing
            
            // Re-center every 3 seconds to keep driver in the middle
            val now = System.currentTimeMillis()
            if (now - lastCameraMoveTime >= 3000) {
                mMap?.animateCamera(CameraUpdateFactory.newLatLng(latLng))
                lastCameraMoveTime = now
            }
        }

        if (userLocationAccuracyCircle == null) {
            val circleOptions = CircleOptions()
                .center(latLng)
                .strokeWidth(2f)
                .strokeColor(Color.argb(128, 0, 150, 255))
                .fillColor(Color.argb(32, 0, 150, 255))
                .radius(location.accuracy.toDouble())
            userLocationAccuracyCircle = mMap?.addCircle(circleOptions)
        } else {
            userLocationAccuracyCircle?.center = latLng
            userLocationAccuracyCircle?.radius = location.accuracy.toDouble()
        }
    }

    private fun updateStatusUI(status: String) {
        if (_binding == null) return
        if (status == "You are Online") {
            binding.chekinStatus.setAnimation("green_pulse.json")
            binding.tvOnlineOffline.text = "Online"
            binding.tvOnlineOffline.setTextColor(Color.parseColor("#4CAF50"))
            binding.swipeOnline.setState(active = true, triggerListener = false, animate = false)
        } else {
            binding.chekinStatus.setAnimation("red_pulse.json")
            binding.tvOnlineOffline.text = "Offline"
            binding.tvOnlineOffline.setTextColor(Color.WHITE)
            binding.swipeOnline.setState(active = false, triggerListener = false, animate = false)
        }
        binding.chekinStatus.playAnimation()
    }

    private fun offlineDialog(layout: Int) {
        if (!isAdded || context == null) return
        builder = AlertDialog.Builder(requireContext())
        val layoutView = layoutInflater.inflate(layout, null)
        val okBtn = layoutView.findViewById<AppCompatButton>(R.id.okBtn)
        val cancelBtn = layoutView.findViewById<AppCompatButton>(R.id.cancelBtn)
        val tvHeader = layoutView.findViewById<TextView>(R.id.header)
        val tvDesc = layoutView.findViewById<TextView>(R.id.description)
        tvHeader.text = "Going Offline?"
        tvDesc.text = "You've done a great job! Click OK to check out and take some rest. See you soon!"

        alertDialog = builder?.setView(layoutView)?.create()
        alertDialog?.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        cancelBtn.setOnClickListener { 
            alertDialog?.dismiss() 
            // Reset swipe button if cancelled
            updateStatusUI(checkingStatus)
        }
        okBtn.setOnClickListener {
            checkInCheckOut(it, "checkout")
        }
        // Also reset swipe if dialog dismissed by clicking outside
        alertDialog?.setOnCancelListener { updateStatusUI(checkingStatus) }
        alertDialog?.show()
    }

    private fun onlineDialog(layout: Int) {
        if (!isAdded || context == null) return
        builder = AlertDialog.Builder(requireContext())
        val layoutView = layoutInflater.inflate(layout, null)
        val okBtn = layoutView.findViewById<AppCompatButton>(R.id.okBtn)
        val cancelBtn = layoutView.findViewById<AppCompatButton>(R.id.cancelBtn)
        val tvHeader = layoutView.findViewById<TextView>(R.id.header)
        val tvDesc = layoutView.findViewById<TextView>(R.id.description)
        tvHeader.text = "Going Online?"
        tvDesc.text = "Welcome back! Click OK to start receiving orders and earning. Let's get started!"

        alertDialog = builder?.setView(layoutView)?.create()
        alertDialog?.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        cancelBtn.setOnClickListener { 
            alertDialog?.dismiss() 
            updateStatusUI(checkingStatus)
        }
        okBtn.setOnClickListener { checkInCheckOut(it, "checkin") }
        alertDialog?.setOnCancelListener { updateStatusUI(checkingStatus) }
        alertDialog?.show()
    }

    private fun checkInCheckOut(view: View, forcedType: String? = null) {
        // Rapido-style direct GPS check before proceeding
        val targetType = forcedType ?: if (checkingStatus == "You are Online") "checkout" else "checkin"
        
        if (targetType == "checkin") {
            checkGpsStatusAndProceed {
                performCheckInCheckOut(view, targetType)
            }
        } else {
            performCheckInCheckOut(view, targetType)
        }
    }

    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    private fun performCheckInCheckOut(view: View, targetType: String) {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isEmpty()) return

        var currentLat = lat
        var currentLong = lang

        if (currentLat == null || currentLong == null) {
            val savedLat = sharedPreferences.getString("latitude", null)
            val savedLong = sharedPreferences.getString("longitude", null)
            if (savedLat != null && savedLong != null) {
                currentLat = savedLat.toDoubleOrNull()
                currentLong = savedLong.toDoubleOrNull()
            }
        }

        // Location fetch block is ONLY required when checking in (going ONLINE).
        // For checkout (going OFFLINE), we proceed immediately with whatever location we have or 0.0.
        if ((currentLat == null || currentLong == null) && targetType == "checkin") {
            val progressDialog = ProgressDialog(requireContext()).apply {
                setMessage("Fetching precise location...")
                setCancelable(false)
                show()
            }
            
            if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                
                fusedLocationProviderClient?.lastLocation?.addOnSuccessListener { loc ->
                    progressDialog.dismiss()
                    if (loc != null) {
                        lat = loc.latitude
                        lang = loc.longitude
                        checkInCheckOut(view, targetType) // Retry with targetType preserved
                    } else {
                        Toast.makeText(requireContext(), "GPS signal too weak. Please go to an open area.", Toast.LENGTH_LONG).show()
                        updateStatusUI(checkingStatus) // Slide button back
                    }
                }?.addOnFailureListener {
                    progressDialog.dismiss()
                    updateStatusUI(checkingStatus)
                }
            } else {
                progressDialog.dismiss()
                Toast.makeText(requireContext(), "Location permission required", Toast.LENGTH_SHORT).show()
                updateStatusUI(checkingStatus)
            }
            return
        }

        val finalLat = currentLat ?: 0.0
        val finalLong = currentLong ?: 0.0

        // Gate: Check for approval and offer claim before allowing to go online
        if (targetType == "checkin" && approvalStatus == 0) {
            updateStatusUI(checkingStatus)
            val isApproved = sharedPreferences.getBoolean("is_approved", false)
            if (isApproved) {
                if (!sharedPreferences.getBoolean("has_claimed_signup_offer", false)) {
                    approveDialog(R.layout.application_approved_popup)
                } else {
                    approvalStatus = 1
                    checkInCheckOut(view, targetType)
                }
            } else {
                underProcessDialog(R.layout.application_under_verification_popup)
            }
            return
        }

        if (targetType == "checkin") {
            val now = System.currentTimeMillis()
            val expiry = sharedPreferences.getLong("validity_expiry_timestamp", 0L)

            // Allow going online only if validity is remaining
            if (expiry <= now) {
                Log.d("HomeFragment", "Cannot go online: Validity expired. Opening popup.")
                updateStatusUI(checkingStatus)
                validityDialog(R.layout.validity_popup)
                return
            }
        }

        val vehicleTypeId = sharedPreferences.getString("vehicle_type_id", "") ?: ""
        val params = mutableMapOf<String, String>().apply {
            put("driver_id", driverId)
            put("id", driverId)
            put("driverId", driverId)
            put("type", targetType)
            put("lat", finalLat.toString())
            put("long", finalLong.toString())
            put("lng", finalLong.toString())
            put("latitude", finalLat.toString())
            put("longitude", finalLong.toString())
            put("driver_lat", finalLat.toString())
            put("driver_long", finalLong.toString())
            put("driver_lng", finalLong.toString())
            if (vehicleTypeId.isNotEmpty()) {
                put("type_id", vehicleTypeId)
                put("vehicle_type_id", vehicleTypeId)
            }
            put("car_type_id", sharedPreferences.getString("car_type_id", "") ?: "")
            val fcmToken = sharedPreferences.getString("fcm_token", "")?.takeIf { it.isNotEmpty() }
                ?: sharedPreferences.getString("device_id", "")
                ?: ""
            if (fcmToken.isNotEmpty()) {
                put("fcm_token", fcmToken)
                put("device_id", fcmToken)
            }
        }

        try { binding.swipeOnline.setLoading(true) } catch (_: Exception) {}

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = ApiClient.apiService.postForm(Urls.drivercheckingcheckout, params)
                withContext(Dispatchers.Main) {
                    if (_binding != null) {
                        try {
                            val jsonObject = JSONObject(response.body()?.string() ?: "")
                            val status = jsonObject.optString("status")
                            val message = try {
                                val msgArray = jsonObject.optJSONArray("message")
                                if (msgArray != null && msgArray.length() > 0) msgArray.getString(0) else jsonObject.optString("message")
                            } catch (e: Exception) { jsonObject.optString("message") }

                            if (status.equals("200", ignoreCase = true)) {
                                val serviceIntent = Intent(requireContext(), com.oncab.driver.Classes.LocationService::class.java)
                                if (targetType == "checkin") {
                                    checkingStatus = "You are Online"
                                    onlineSnackbar(view)
                                    // Start high-integrity background tracking
                                    serviceIntent.action = com.oncab.driver.Classes.AppData.ACTION_START_LOCATION_SERVICE
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        requireContext().startForegroundService(serviceIntent)
                                    } else {
                                        requireContext().startService(serviceIntent)
                                    }

                                    // When driver goes online hide offline-orders UI
                                    try {
                                        binding.offlineOrdersHeader.visibility = View.GONE
                                        binding.offlineExpandable.visibility = View.GONE
                                    } catch (_: Exception) {}
                                } else {
                                    checkingStatus = "You are Offline"
                                    offlineSnackbar(view)
                                    
                                    // Stop background tracking
                                    serviceIntent.action = com.oncab.driver.Classes.AppData.ACTION_STOP_LOCATION_SERVICE
                                    requireContext().startService(serviceIntent)

                                    // Show offline-orders header when driver is offline
                                    try { binding.offlineOrdersHeader.visibility = View.VISIBLE } catch (_: Exception) {}
                                }
                                updateStatusUI(checkingStatus)
                                sharedPreferences.edit().putString("online_status", checkingStatus).apply()
                                (activity as? Dashboard)?.updateScreenStayAlive()
                                alertDialog?.dismiss()
                                if (isAdded) Toast.makeText(requireContext(), if (targetType == "checkin") "Welcome! You are now Online." else "Shift ended. You are now Offline.", Toast.LENGTH_SHORT).show()
                                
                                fetchDriverStats()
                            } else {
                                // Important: Revert UI state if API fails
                                updateStatusUI(checkingStatus)
                                // Only show recharge dialog if TRYING TO GO ONLINE and offer already claimed
                                if (status == "400" && targetType == "checkin" && sharedPreferences.getBoolean("has_claimed_signup_offer", false)) {
                                    alertDialog?.dismiss()
                                    rechargeExhaustedDialog(R.layout.recharge_exhausted_popup)
                                } else {
                                    if (isAdded) {
                                        val errorMsg = when (status) {
                                            "400" -> "Unable to update status. Please try again."
                                            "401" -> "Unauthorized session. Please login again."
                                            "403" -> "Account restricted. Contact support."
                                            else -> "Connection error. Please check your internet and try again."
                                        }
                                        (activity as? BaseActivity)?.showAlert(errorMsg)
                                    }
                                }
                            }
                        } catch (e: JSONException) { e.printStackTrace() }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (_binding != null) {
                        updateStatusUI(checkingStatus)
                        Toast.makeText(context, "Network error: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun driverStatus() {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isEmpty()) {
            android.util.Log.e("DRIVER_DIAGNOSTICS", "driverStatus: driver_id is EMPTY in SharedPreferences")
            return
        }
        if (_binding == null) return
        
        android.util.Log.d("DRIVER_DIAGNOSTICS", "Checking driver status for ID: $driverId")
        
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val params = mutableMapOf<String, String>()
                params["driver_id"] = driverId
                val fcmToken = sharedPreferences.getString("fcm_token", "")?.takeIf { it.isNotEmpty() }
                    ?: sharedPreferences.getString("device_id", "")
                    ?: ""
                if (fcmToken.isNotEmpty()) {
                    params["fcm_token"] = fcmToken
                    params["device_id"] = fcmToken
                }
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverstatus, params)
                withContext(Dispatchers.Main) {
                    if (_binding != null) {
                        try {
                            val responseStr = response.body()?.string() ?: ""
                            android.util.Log.d("DRIVER_DIAGNOSTICS", "DriverStatus Response: $responseStr")
                            val jsonObject = JSONObject(responseStr)
                            val status = jsonObject.optString("status")
                            if (status == "200") {
                                val dataRaw = jsonObject.opt("data")
                                val innerObj = when (dataRaw) {
                                    is JSONObject -> dataRaw
                                    is org.json.JSONArray -> if (dataRaw.length() > 0) dataRaw.optJSONObject(0) else null
                                    else -> null
                                }

                                val isServerOnline = isStatusOnline(jsonObject, innerObj)

                                checkingStatus = if (isServerOnline) "You are Online" else "You are Offline"
                                updateStatusUI(checkingStatus)
                                sharedPreferences.edit().putString("online_status", checkingStatus).apply()
                                (activity as? Dashboard)?.updateScreenStayAlive()
                            } else {
                                android.util.Log.e("DRIVER_DIAGNOSTICS", "DriverStatus API returned non-200: $status")
                                updateStatusUI(checkingStatus)
                            }
                        } catch (e: JSONException) { 
                            android.util.Log.e("DRIVER_DIAGNOSTICS", "DriverStatus JSON Error: ${e.message}")
                            updateStatusUI(checkingStatus)
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (_binding != null) {
                        android.util.Log.e("DRIVER_DIAGNOSTICS", "DriverStatus Network Error: ${e.message}")
                        updateStatusUI(checkingStatus)
                    }
                }
            }
        }
    }

    private fun isStatusOnline(jsonObject: JSONObject, innerObj: JSONObject?): Boolean {
        if (innerObj != null) {
            val keys = arrayOf("duty_status", "checkin_status", "online_status", "driver_status", "status", "is_online", "state")
            for (k in keys) {
                if (innerObj.has(k)) {
                    val valStr = innerObj.optString(k).trim().lowercase()
                    if (valStr == "1" || valStr == "true" || valStr == "online" || valStr == "checkin" || valStr == "you are online") {
                        return true
                    }
                    if (valStr == "0" || valStr == "false" || valStr == "offline" || valStr == "checkout" || valStr == "you are offline") {
                        return false
                    }
                }
            }
        }

        val rootKeys = arrayOf("duty_status", "checkin_status", "online_status", "driver_status", "is_online")
        for (k in rootKeys) {
            if (jsonObject.has(k)) {
                val valStr = jsonObject.optString(k).trim().lowercase()
                if (valStr == "1" || valStr == "true" || valStr == "online" || valStr == "checkin" || valStr == "you are online") {
                    return true
                }
                if (valStr == "0" || valStr == "false" || valStr == "offline" || valStr == "checkout" || valStr == "you are offline") {
                    return false
                }
            }
        }

        return sharedPreferences.getString("online_status", "You are Offline") == "You are Online"
    }

    private fun driverApproval(forceRefresh: Boolean = false) {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        val savedApprovalStatus = sharedPreferences.getString("approval_status", "") ?: ""
        if (_binding == null) return
        Log.e("DRIVER_APPROVAL", "=== Checking approval: driver_id=$driverId, saved_status='$savedApprovalStatus', forceRefresh=$forceRefresh ===")

        if (!forceRefresh) {
            // Step 1: Immediately act on the approval_status saved in SharedPreferences
            if (savedApprovalStatus.equals("Approve", ignoreCase = true) ||
                savedApprovalStatus.equals("Approved", ignoreCase = true)) {

                Log.e("DRIVER_APPROVAL", ">>> APPROVED (from saved data)")

                if (sharedPreferences.getBoolean("has_claimed_signup_offer", false)) {
                    approvalStatus = 1
                } else {
                    approvalStatus = 0
                    approveDialog(R.layout.application_approved_popup)
                }
            } else {
                Log.e("DRIVER_APPROVAL", ">>> NOT APPROVED (from saved data): '$savedApprovalStatus'")
                approvalStatus = 0
                underProcessDialog(R.layout.application_under_verification_popup)
            }
        }

        // Step 2: Call the API to refresh the status (in case admin changed it)
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverapprovestatus, mapOf("driver_id" to driverId))
                withContext(Dispatchers.Main) {
                    if (isAdded && _binding != null) {
                        try {
                            val responseStr = response.body()?.string() ?: ""
                            Log.e("DRIVER_APPROVAL", "API Response: $responseStr")
                            if (responseStr.isNotBlank()) {
                                val jsonObject = JSONObject(responseStr)
                                handleApprovalResponse(jsonObject, driverId, forceRefresh)
                            } else {
                                handleApprovalResponse(JSONObject().put("status", "400"), driverId, forceRefresh)
                            }
                        } catch (e: JSONException) {
                            handleApprovalResponse(JSONObject().put("status", "400"), driverId, forceRefresh)
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Log.e("DRIVER_APPROVAL", "Network error: $e")
                    driverApprovalGet(driverId, forceRefresh)
                }
            }
        }
    }

    private fun driverApprovalGet(driverId: String, forceRefresh: Boolean) {
        val url = "${Urls.driverapprovestatus}?driver_id=$driverId"
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.getRequest(url)
                withContext(Dispatchers.Main) {
                    if (isAdded && _binding != null) {
                        try {
                            val responseStr = response.body()?.string() ?: ""
                            Log.e("DRIVER_APPROVAL", "API GET Response: $responseStr")
                            if (responseStr.isNotBlank()) {
                                val jsonObject = JSONObject(responseStr)
                                handleApprovalResponse(jsonObject, driverId, forceRefresh)
                            } else {
                                handleApprovalResponse(JSONObject().put("status", "400"), driverId, forceRefresh)
                            }
                        } catch (e: Exception) {
                            handleApprovalResponse(JSONObject().put("status", "400"), driverId, forceRefresh)
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    handleApprovalResponse(JSONObject().put("status", "400"), driverId, forceRefresh)
                }
            }
        }
    }

    private fun handleApprovalResponse(jsonObject: JSONObject, driverId: String, forceRefresh: Boolean) {
        val apiStatus = jsonObject.optString("status")
        val apiMessage = jsonObject.optString("message", "")

        val dataRaw = jsonObject.opt("data")
        val dataObj = when (dataRaw) {
            is org.json.JSONObject -> dataRaw
            is org.json.JSONArray -> if (dataRaw.length() > 0) dataRaw.optJSONObject(0) else null
            else -> null
        }

        val isApprovedStr = dataObj?.optString("is_approved")?.takeIf { it.isNotEmpty() }
            ?: jsonObject.optString("is_approved")
        val approvalStatusStr = dataObj?.optString("approval_status")?.takeIf { it.isNotEmpty() }
            ?: jsonObject.optString("approval_status")
        val driverStatusStr = jsonObject.optString("driver_status")

        val isExplicitlyDisapproved = isApprovedStr.equals("Disapprove", ignoreCase = true)
                || isApprovedStr.equals("Disapproved", ignoreCase = true)
                || approvalStatusStr.equals("Disapprove", ignoreCase = true)
                || approvalStatusStr.equals("Disapproved", ignoreCase = true)
                || driverStatusStr.equals("Disapprove", ignoreCase = true)
                || driverStatusStr.equals("Disapproved", ignoreCase = true)
                || approvalStatusStr.equals("Pending", ignoreCase = true)
                || driverStatusStr.equals("Pending", ignoreCase = true)
                || isApprovedStr.equals("Pending", ignoreCase = true)
                || isApprovedStr.equals("No", ignoreCase = true)

        var isApproved = (apiStatus == "200" || apiStatus == "201" || apiMessage.contains("Recharge Done", ignoreCase = true)) &&
                (isApprovedStr.equals("Yes", ignoreCase = true)
                || isApprovedStr.equals("Approve", ignoreCase = true)
                || approvalStatusStr.equals("Approve", ignoreCase = true)
                || approvalStatusStr.equals("Approved", ignoreCase = true)
                || driverStatusStr.equals("Approve", ignoreCase = true)
                || driverStatusStr.equals("Approved", ignoreCase = true))

        if (!isExplicitlyDisapproved && (apiStatus == "201" || apiMessage.contains("Recharge Done", ignoreCase = true))) {
            isApproved = true
        }

        if (isApproved && !isExplicitlyDisapproved) {
            var hasClaimed = sharedPreferences.getBoolean("has_claimed_signup_offer", false)
            val permanentPref = requireContext().getSharedPreferences("permanentPref", android.content.Context.MODE_PRIVATE)

            val isOfferActiveStr = jsonObject.optString("is_signup_offer_active", "1")
            val isOfferActive = isOfferActiveStr == "1" || isOfferActiveStr.equals("true", true)
            val apiHasClaimedStr = jsonObject.optString("has_claimed_signup_offer", "0")
            val apiHasClaimed = apiHasClaimedStr == "1" || apiHasClaimedStr.equals("true", true)

            if (!hasClaimed && permanentPref.getBoolean("has_claimed_$driverId", false)) {
                hasClaimed = true
                sharedPreferences.edit().putBoolean("has_claimed_signup_offer", true).apply()
            }

            if (!isOfferActive) {
                hasClaimed = true
            } else if (apiHasClaimed) {
                hasClaimed = true
                sharedPreferences.edit().putBoolean("has_claimed_signup_offer", true).apply()
                permanentPref.edit().putBoolean("has_claimed_$driverId", true).apply()
            }

            if (!hasClaimed && (apiStatus == "201" || apiMessage.contains("Recharge Done", ignoreCase = true))) {
                hasClaimed = true
                sharedPreferences.edit().putBoolean("has_claimed_signup_offer", true).apply()
                permanentPref.edit().putBoolean("has_claimed_$driverId", true).apply()
            }

            if (hasClaimed) {
                approvalStatus = 1
            } else {
                approvalStatus = 0
            }

            sharedPreferences.edit()
                .putBoolean("is_approved", true)
                .putString("approval_status", "Approve")
                .apply()

            dismissApprovalDialog()

            if (!hasClaimed) {
                Handler(Looper.getMainLooper()).post {
                    if (isAdded) approveDialog(R.layout.application_approved_popup)
                }
            }
        } else {
            approvalStatus = 0
            sharedPreferences.edit()
                .putBoolean("is_approved", false)
                .putString("approval_status", "Disapprove")
                .apply()

            dismissApprovalDialog()
            Handler(Looper.getMainLooper()).post {
                if (isAdded) underProcessDialog(R.layout.application_under_verification_popup)
            }

            if (forceRefresh) {
                Toast.makeText(requireContext(), "Application is still under verification", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun fetchDriverStats() {
        val context = context ?: return
        val prefsManager = com.oncab.driver.Classes.PrefsManager(context)
        val driverId = prefsManager.driverId
        
        if (driverId.isEmpty()) {
            android.util.Log.e("HomeFragment", "fetchDriverStats: driver_id is ABSOLUTELY empty.")
            return
        }
        if (_binding == null) return

        // Network Check
        if (!NetworkUtils.isNetworkAvailable(context)) {
            showErrorLayout()
            return
        }

        // Show Shimmer for Stats
        binding.shimmerStats.startShimmer()
        binding.shimmerStats.visibility = View.VISIBLE
        binding.statsContainer.visibility = View.GONE
        binding.networkNotFound.root.visibility = View.GONE

        // 1. Fetch Profile Data (Rating, Rides, etc.)
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val params = mapOf(
                    "driver_id" to driverId,
                    "id" to driverId,
                    "driverId" to driverId
                )
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverprofile, params)
                withContext(Dispatchers.Main) {
                    if (_binding != null) {
                        try {
                            val responseStr = response.body()?.string() ?: ""
                            Log.d("HomeFragment", "Stats Profile Response: $responseStr")
                            val jsonObject = JSONObject(responseStr)
                            if (jsonObject.optString("status") == "200") {
                                val dataElement = jsonObject.opt("data")
                                val inner = when (dataElement) {
                                    is JSONObject -> dataElement
                                    is org.json.JSONArray -> if (dataElement.length() > 0) dataElement.getJSONObject(0) else null
                                    else -> null
                                }

                                if (inner != null) {
                                    // ... existing status logic ...
                                    val driverStatusStr = jsonObject.optString("driver_status")
                                    val apiApprovalStatus = inner.optString("approval_status")
                                    val isApprovedVal = inner.optString("is_approved")
                                    val hoursLeftStr = inner.optString("remaining_validity_hours", "0")
                                    val serverHours = hoursLeftStr.toDoubleOrNull() ?: 0.0

                                    val name = inner.optString("name", inner.optString("driver_name", ""))
                                    if (name.isNotEmpty()) {
                                        sharedPreferences.edit().putString("driver_name", name).apply()
                                    }

                                    // FORCE SYNC vehicle type to avoid booking mismatches
                                    val apiVehicleTypeId = inner.optString("vehicle_type_id", jsonObject.optString("vehicle_type_id", inner.optString("type_id")))
                                    if (apiVehicleTypeId.isNotEmpty() && apiVehicleTypeId != "null") {
                                        sharedPreferences.edit().putString("vehicle_type_id", apiVehicleTypeId).apply()
                                        android.util.Log.e("BOOKING_DEBUG", "Vehicle Type synced from server: $apiVehicleTypeId")
                                    }

                                    // Ensure FCM token is linked to this driver on the server
                                    (activity as? Dashboard)?.updateFCMToken()

                                    val isExplicitlyDisapproved = apiApprovalStatus.equals("Disapprove", ignoreCase = true)
                                            || apiApprovalStatus.equals("Disapproved", ignoreCase = true)
                                            || driverStatusStr.equals("Disapprove", ignoreCase = true)
                                            || driverStatusStr.equals("Disapproved", ignoreCase = true)
                                            || apiApprovalStatus.equals("Pending", ignoreCase = true)
                                            || driverStatusStr.equals("Pending", ignoreCase = true)
                                            || isApprovedVal.equals("No", ignoreCase = true)
                                            || isApprovedVal.equals("Pending", ignoreCase = true)

                                    val hasApprovedString = isApprovedVal.equals("Yes", ignoreCase = true)
                                            || isApprovedVal.equals("Approve", ignoreCase = true)
                                            || apiApprovalStatus.equals("Approve", ignoreCase = true)
                                            || apiApprovalStatus.equals("Approved", ignoreCase = true)
                                            || driverStatusStr.equals("Approve", ignoreCase = true)
                                            || driverStatusStr.equals("Approved", ignoreCase = true)

                                    val isOfferActiveStr = jsonObject.optString("is_signup_offer_active", inner.optString("is_signup_offer_active", "1"))
                                    val isOfferActive = isOfferActiveStr == "1" || isOfferActiveStr.equals("true", true)
                                    val apiHasClaimedStr = jsonObject.optString("has_claimed_signup_offer", inner.optString("has_claimed_signup_offer", "0"))
                                    val apiHasClaimed = apiHasClaimedStr == "1" || apiHasClaimedStr.equals("true", true)

                                    var isApproved = hasApprovedString

                                    // Only use validity hours as approval proof if no status strings are present
                                    val hasAnyStatusString = isApprovedVal.isNotEmpty() || apiApprovalStatus.isNotEmpty() || driverStatusStr.isNotEmpty()
                                    if (!isApproved && !hasAnyStatusString && serverHours > 0) {
                                        isApproved = true
                                    }

                                    // Explicit block always wins
                                    if (isExplicitlyDisapproved) isApproved = false

                                    if (isApproved) {
                                        var hasClaimed = sharedPreferences.getBoolean("has_claimed_signup_offer", false)
                                        val permanentPref = requireContext().getSharedPreferences("permanentPref", android.content.Context.MODE_PRIVATE)

                                        if (!hasClaimed && permanentPref.getBoolean("has_claimed_$driverId", false)) {
                                            hasClaimed = true
                                            sharedPreferences.edit().putBoolean("has_claimed_signup_offer", true).apply()
                                        }

                                        // Dynamic backend control
                                        if (!isOfferActive) {
                                            hasClaimed = true
                                        } else if (apiHasClaimed) {
                                            hasClaimed = true
                                            sharedPreferences.edit().putBoolean("has_claimed_signup_offer", true).apply()
                                            permanentPref.edit().putBoolean("has_claimed_$driverId", true).apply()
                                        }

                                        // If they have hours on the server, they've effectively claimed an offer or recharged
                                        if (!hasClaimed && serverHours > 0) {
                                            hasClaimed = true
                                            sharedPreferences.edit().putBoolean("has_claimed_signup_offer", true).apply()
                                            permanentPref.edit().putBoolean("has_claimed_$driverId", true).apply()
                                        }

                                        sharedPreferences.edit()
                                            .putBoolean("is_approved", true)
                                            .putString("approval_status", "Approve")
                                            .apply()

                                        if (hasClaimed) {
                                            if (approvalStatus == 0) {
                                                Log.d("HomeFragment", "Syncing approval status from profile data: Approved & Active")
                                                approvalStatus = 1
                                                dismissApprovalDialog()
                                            }
                                        } else {
                                            Log.d("HomeFragment", "Syncing approval status from profile data: Approved but Pending Claim")
                                            approvalStatus = 0
                                            dismissApprovalDialog()
                                            Handler(Looper.getMainLooper()).post {
                                                if (isAdded) approveDialog(R.layout.application_approved_popup)
                                            }
                                        }
                                    } else {
                                        if (isExplicitlyDisapproved || approvalStatus == 1) {
                                            Log.d("HomeFragment", "Driver is not approved or approval revoked")
                                            val wasApproved = approvalStatus == 1
                                            approvalStatus = 0
                                            sharedPreferences.edit()
                                                .putBoolean("is_approved", false)
                                                .putString("approval_status", "Disapprove")
                                                .putBoolean("has_seen_approval", false)
                                                .apply()

                                            if (isExplicitlyDisapproved || wasApproved) {
                                                dismissApprovalDialog()
                                                Handler(Looper.getMainLooper()).post {
                                                    if (isAdded) underProcessDialog(R.layout.application_under_verification_popup)
                                                }
                                            }
                                        }
                                    }

                                    driverRating = inner.optString("starValue", inner.optString("rating", "0.0"))
                                    driverRatingCount = inner.optString("rating_count", inner.optString("total_rating", "0"))

                                    completedRides = inner.optString("totalCompletedRide", inner.optString("completed_rides", "0"))
                                    cancelledRides = inner.optString("totalCancelleddRide", inner.optString("cancelled_rides", "0"))
                                    todayRides = inner.optString("rideCompletedToday", "0")
                                    todayEarnings = inner.optString("todaysEarning", "0")
                                    totalRides = inner.optString("totalCompletedRide", "0")
                                    totalEarnings = inner.optString("totalEarning", "0")

                                    val now = System.currentTimeMillis()
                                    val currentExpiry = validityExpiryTimeMillis
                                    val localRemainingHours = if (currentExpiry > now) (currentExpiry - now) / 3600000.0 else 0.0

                                    if (currentExpiry == 0L || serverHours > (localRemainingHours + 0.1) || (localRemainingHours - serverHours) > 1.0) {
                                        validityExpiryTimeMillis = now + (serverHours * 3600 * 1000).toLong()
                                        Log.d("HomeFragment", "Timer sync: Reset to $serverHours hours (Expiry: $validityExpiryTimeMillis)")
                                    } else {
                                        Log.d("HomeFragment", "Timer sync: Kept local (Server: $serverHours, Local: $localRemainingHours)")
                                    }
                                    remainingValidityHours = hoursLeftStr

                                    if (serverHours <= 0 && localRemainingHours <= 0) {
                                        val currentOrderId = sharedPreferences.getString("current_order_id", "") ?: ""
                                        if (currentOrderId.isEmpty() && checkingStatus == "You are Online") {
                                            Log.d("HomeFragment", "Validity expired and not in ride. Forcing offline.")
                                            // Force offline locally to stop popup loop
                                            checkingStatus = "You are Offline"
                                            updateStatusUI(checkingStatus)
                                            sharedPreferences.edit().putString("online_status", checkingStatus).apply()
                                            checkInCheckOut(binding.swipeOnline, "checkout") // Force checkout type
                                        }

                                        // Only show recharge dialog if the driver has already claimed the signup offer
                                        // If offer is claimed and balance is 0, it means the balance is exhausted.
                                        if (sharedPreferences.getBoolean("has_claimed_signup_offer", false) && checkingStatus == "You are Online") {
                                            rechargeExhaustedDialog(R.layout.recharge_exhausted_popup)
                                        }
                                    } else if (serverHours < 1 && checkingStatus == "You are Online" && sharedPreferences.getBoolean("has_claimed_signup_offer", false)) {
                                        rechargeExhaustedDialog(R.layout.recharge_exhausted_popup)
                                    }

                                    isHomeRideActive = inner.optString("home_booking").isNotEmpty()
                                    if (isHomeRideActive) {
                                        binding.driverLocationStatus.setColorFilter(ContextCompat.getColor(requireContext(), R.color.yellow))
                                    } else {
                                        binding.driverLocationStatus.clearColorFilter()
                                    }

                                    binding.rating.text = driverRating
                                    binding.ride.text = completedRides
                                    binding.earnings.text = "$totalEarnings"

                                    // Success: Show content
                                    showContentLayout()
                                } else {
                                    showContentLayout() 
                                }
                            } else {
                                if (jsonObject.optString("status") == "401") {
                                    (activity as? BaseActivity)?.showAlert("Session expired. Please login again.")
                                }
                                showContentLayout() 
                            }
                        } catch (e: Exception) {
                            showContentLayout() // Avoid showing Wifi error for JSON parsing issues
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

        // 2. Fetch Earnings Data
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.total_earning, mapOf("driver_id" to driverId))
                withContext(Dispatchers.Main) {
                    if (_binding != null) {
                        try {
                            val responseStr = response.body()?.string() ?: ""
                            Log.d("HomeFragment", "Stats Earnings Response: $responseStr")
                            val jsonObject = JSONObject(responseStr)
                            if (jsonObject.optString("status") == "200") {
                                totalEarnings = jsonObject.optString("total_earning", jsonObject.optString("earnings", "0"))
                                binding.earnings.text = "$totalEarnings"
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }
            } catch (e: Exception) { /* Handle error silently */ }
        }

        binding.networkNotFound.retryBtn.setOnClickListener {
            fetchDriverStats()
        }
    }

    private fun showContentLayout() {
        binding.shimmerStats.stopShimmer()
        binding.shimmerStats.visibility = View.GONE
        binding.networkNotFound.root.visibility = View.GONE
        binding.statsContainer.visibility = View.VISIBLE
    }

    private fun showErrorLayout() {
        binding.shimmerStats.stopShimmer()
        binding.shimmerStats.visibility = View.GONE
        binding.statsContainer.visibility = View.GONE
        binding.networkNotFound.root.visibility = View.VISIBLE
    }

    private fun onlineSnackbar(view: View) {
        val snackbar = Snackbar.make(view, "", Snackbar.LENGTH_LONG)
        val customSnackView = layoutInflater.inflate(R.layout.online_snackbar, null)
        snackbar.view.setBackgroundColor(Color.TRANSPARENT)
        val snackbarLayout = snackbar.view as ViewGroup
        // Note: Snackbar.SnackbarLayout is internal, casting to ViewGroup for adding view
        snackbarLayout.setPadding(10, 10, 10, 10)
        customSnackView.findViewById<TextView>(R.id.ok).setOnClickListener {
            Toast.makeText(context, "Redirecting to Website", Toast.LENGTH_SHORT).show()
            snackbar.dismiss()
        }
        snackbarLayout.addView(customSnackView, 0)
        snackbar.show()
    }

    private fun offlineSnackbar(view: View) {
        val snackbar = Snackbar.make(view, "", Snackbar.LENGTH_LONG)
        val customSnackView = layoutInflater.inflate(R.layout.ofline_snackbar, null)
        snackbar.view.setBackgroundColor(Color.TRANSPARENT)
        val snackbarLayout = snackbar.view as ViewGroup
        snackbarLayout.setPadding(10, 10, 10, 10)
        customSnackView.findViewById<TextView>(R.id.ok).setOnClickListener {
            Toast.makeText(context, "Redirecting to Website", Toast.LENGTH_SHORT).show()
            snackbar.dismiss()
        }
        snackbarLayout.addView(customSnackView, 0)
        snackbar.show()
    }

    private fun ratingDialog(layout: Int) {
        // Log Facebook Rate Event
        val logger = com.facebook.appevents.AppEventsLogger.newLogger(requireContext())
        val params = Bundle()
        params.putString(com.facebook.appevents.AppEventsConstants.EVENT_PARAM_CONTENT_ID, "Driver_Profile_Rating")
        params.putDouble(com.facebook.appevents.AppEventsConstants.EVENT_PARAM_MAX_RATING_VALUE, 5.0)
        logger.logEvent(com.facebook.appevents.AppEventsConstants.EVENT_NAME_RATED, driverRating.toDoubleOrNull() ?: 0.0, params)

        val layoutView = layoutInflater.inflate(layout, null)
        val alertDialog = AlertDialog.Builder(requireContext()).apply {
            setView(layoutView)
        }.create()
        alertDialog.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        layoutView.findViewById<TextView>(R.id.totalStarCount).text = driverRating
        layoutView.findViewById<TextView>(R.id.totalRatingCount).text = "$driverRatingCount Rating"

        layoutView.findViewById<ImageView>(R.id.closeBtn).setOnClickListener { alertDialog.dismiss() }
        alertDialog.show()
    }

    private fun rideDialog(layout: Int) {
        val layoutView = layoutInflater.inflate(layout, null)
        val alertDialog = AlertDialog.Builder(requireContext()).apply {
            setView(layoutView)
        }.create()
        alertDialog.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        layoutView.findViewById<TextView>(R.id.textView72).text = todayRides
        layoutView.findViewById<TextView>(R.id.totalCompletedRide).text = completedRides
        layoutView.findViewById<TextView>(R.id.totalCancelledRide).text = cancelledRides

        layoutView.findViewById<TextView>(R.id.closeBtn).setOnClickListener { alertDialog.dismiss() }
        alertDialog.show()
    }

    private fun earningDialog(layout: Int) {
        val layoutView = layoutInflater.inflate(layout, null)
        val alertDialog = AlertDialog.Builder(requireContext()).apply {
            setView(layoutView)
        }.create()
        alertDialog.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        layoutView.findViewById<TextView>(R.id.totalStarCount).text = "$todayEarnings"
        layoutView.findViewById<TextView>(R.id.todayRideCount).text = "$todayRides Ride"
        layoutView.findViewById<TextView>(R.id.totalEarnings).text = "$totalEarnings"
        layoutView.findViewById<TextView>(R.id.totalRide).text = totalRides

        layoutView.findViewById<ImageView>(R.id.cancelBtn).setOnClickListener { alertDialog.dismiss() }
        layoutView.findViewById<TextView>(R.id.seeAll).setOnClickListener {
            alertDialog.dismiss()
            startActivity(Intent(context, EarningHistory::class.java))
        }
        alertDialog.show()
    }

    private fun homeLocationDialog(layout: Int) {
        val garageAddress = sharedPreferences.getString("garage_address", "") ?: ""
        if (garageAddress.isEmpty() || garageAddress == "PENDING") {
            Toast.makeText(context, "Please set your garage address in profile first", Toast.LENGTH_LONG).show()
            return
        }

        val layoutView = layoutInflater.inflate(layout, null)
        val alertDialog = AlertDialog.Builder(requireContext()).apply {
            setView(layoutView)
        }.create()
        alertDialog.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        layoutView.findViewById<LinearLayout>(R.id.okBtn).setOnClickListener {
            toggleHomeRide(alertDialog)
        }
        layoutView.findViewById<ImageView>(R.id.cancel).setOnClickListener { alertDialog.dismiss() }
        alertDialog.show()
    }

    private fun toggleHomeRide(dialog: AlertDialog) {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        // Toggle the state
        val targetStatus = if (isHomeRideActive) "0" else "1"

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverstatus, mapOf("driver_id" to driverId, "type" to "home_ride", "status" to targetStatus))
                withContext(Dispatchers.Main) {
                    try {
                        val responseStr = response.body()?.string() ?: ""
                        val jsonObject = JSONObject(responseStr)
                        val status = jsonObject.optString("status")
                        if (status.equals("200", ignoreCase = true)) {
                            isHomeRideActive = !isHomeRideActive
                            if (isHomeRideActive) {
                                binding.driverLocationStatus.setColorFilter(ContextCompat.getColor(requireContext(), R.color.yellow))
                                Toast.makeText(context, "Back to Home mode activated. You will receive orders near your garage.", Toast.LENGTH_LONG).show()
                            } else {
                                binding.driverLocationStatus.clearColorFilter()
                                Toast.makeText(context, "Back to Home mode deactivated.", Toast.LENGTH_SHORT).show()
                            }
                            dialog.dismiss()
                        } else {
                            Toast.makeText(context, jsonObject.optString("message", "Failed to update status"), Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { Toast.makeText(context, "Error: $e", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private fun validityDialog(layout: Int) {
        val layoutView = layoutInflater.inflate(layout, null)
        val alertDialog = AlertDialog.Builder(requireContext()).apply {
            setView(layoutView)
        }.create()
        alertDialog.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val remainingMillis = validityExpiryTimeMillis - System.currentTimeMillis()
        val hoursRemaining = (remainingMillis / 3600000).coerceAtLeast(0)

        val tvDays = layoutView.findViewById<TextView>(R.id.tvRemainingDays)
        val tvHours = layoutView.findViewById<TextView>(R.id.tvHours)
        val tvMinutes = layoutView.findViewById<TextView>(R.id.tvMinutes)
        val tvSeconds = layoutView.findViewById<TextView>(R.id.tvSeconds)
        val tvWarning = layoutView.findViewById<TextView>(R.id.tvRechargeWarning)

        tvDays.text = "(${hoursRemaining / 24} days remaining)"

        if (remainingMillis <= 0) {
            tvHours.text = "00"
            tvMinutes.text = "00"
            tvSeconds.text = "00"
            tvWarning.visibility = View.VISIBLE
        } else {
            val timer = object : android.os.CountDownTimer(remainingMillis, 1000) {
                override fun onTick(millisUntilFinished: Long) {
                    val h = millisUntilFinished / 3600000
                    val m = (millisUntilFinished % 3600000) / 60000
                    val s = (millisUntilFinished % 60000) / 1000

                    tvHours.text = String.format(Locale.getDefault(), "%02d", h)
                    tvMinutes.text = String.format(Locale.getDefault(), "%02d", m)
                    tvSeconds.text = String.format(Locale.getDefault(), "%02d", s)

                    if (h < 12) tvWarning.visibility = View.VISIBLE
                }
                override fun onFinish() {
                    tvHours.text = "00"
                    tvMinutes.text = "00"
                    tvSeconds.text = "00"
                    tvWarning.visibility = View.VISIBLE
                }
            }
            timer.start()
            alertDialog.setOnDismissListener { timer.cancel() }

            // Note: These listeners are now ALSO set below for the expired case
            // but we keep timer cancellation here for safety
            layoutView.findViewById<LinearLayout>(R.id.addTimeBtn).setOnClickListener {
                timer.cancel()
                alertDialog.dismiss()
                (activity as? Dashboard)?.selectTab(R.id.wallet)
            }

            layoutView.findViewById<ImageView>(R.id.closeBtn).setOnClickListener {
                timer.cancel()
                alertDialog.dismiss()
            }
        }

        // Fix: Ensure close button works even if time is expired (remainingMillis <= 0)
        layoutView.findViewById<ImageView>(R.id.closeBtn).setOnClickListener {
            alertDialog.dismiss()
        }

        // Ensure Add Time works even if expired
        layoutView.findViewById<LinearLayout>(R.id.addTimeBtn).setOnClickListener {
            alertDialog.dismiss()
            (activity as? Dashboard)?.selectTab(R.id.wallet)
        }

        alertDialog.show()
    }

    private fun approveDialog(layout: Int) {
        if (!isAdded || activity == null) return

        // Dismiss any existing approval dialog first
        dismissApprovalDialog()

        val layoutView = layoutInflater.inflate(layout, null)

        approvalDialog = AlertDialog.Builder(requireContext()).apply {
            setView(layoutView)
        }.create()
        approvalDialog?.setCanceledOnTouchOutside(false)
        approvalDialog?.setCancelable(false)
        approvalDialog?.window?.attributes?.windowAnimations = R.style.DialogAnimation
        approvalDialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        layoutView.findViewById<LinearLayout>(R.id.layoutLater).setOnClickListener {
            // "Later" dismisses the popup and lets the driver use the app.
            // Popup will reappear on next fresh app start because
            // has_claimed_signup_offer is still false.
            approvalStatus = 1 // Let them use the app for now
            dismissApprovalDialog()
        }

        layoutView.findViewById<LinearLayout>(R.id.layoutClaim).setOnClickListener {
            approvalDialog?.let { claimSignupOffer(it) }
        }

        approvalDialog?.show()
    }

    private fun claimSignupOffer(dialog: AlertDialog) {
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        val progressDialog = android.app.ProgressDialog(requireContext()).apply {
            setMessage("Claiming offer...")
            setCancelable(false)
            show()
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.claimSignupOffer, mapOf("driver_id" to driverId))
                withContext(Dispatchers.Main) {
                    progressDialog.dismiss()
                    try {
                        val responseStr = response.body()?.string() ?: ""
                        val jsonObject = JSONObject(responseStr)
                        val status = jsonObject.optString("status")
                        val msg = jsonObject.optString("message")
                        if (status == "200") {
                            Toast.makeText(context, msg.ifEmpty { "Signup Bonus Claimed Successfully!" }, Toast.LENGTH_LONG).show()
                            sharedPreferences.edit()
                                .putBoolean("has_claimed_signup_offer", true)
                                .putBoolean("has_seen_approval", true)
                                .apply()
                            requireContext().getSharedPreferences("permanentPref", android.content.Context.MODE_PRIVATE).edit()
                                .putBoolean("has_claimed_$driverId", true).apply()
                            approvalStatus = 1
                            dismissApprovalDialog()
                            fetchDriverStats() // Refresh validity timer immediately
                        } else {
                            // If server says they already claimed it or have a recharge
                            if (msg.contains("already", ignoreCase = true) || msg.contains("recharge done", ignoreCase = true)) {
                                sharedPreferences.edit()
                                    .putBoolean("has_claimed_signup_offer", true)
                                    .putBoolean("has_seen_approval", true)
                                    .apply()
                                requireContext().getSharedPreferences("permanentPref", android.content.Context.MODE_PRIVATE).edit()
                                    .putBoolean("has_claimed_$driverId", true).apply()
                                approvalStatus = 1
                                dismissApprovalDialog()
                                fetchDriverStats()
                            }
                            Toast.makeText(context, msg.ifEmpty { "Failed to claim offer" }, Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        Toast.makeText(context, "Error parsing response", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    progressDialog.dismiss()
                    Toast.makeText(context, "Network Error", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun rechargeExhaustedDialog(layout: Int) {
        if (!isAdded || activity == null) return
        val layoutView = layoutInflater.inflate(layout, null)
        val alertDialog = AlertDialog.Builder(requireContext()).apply {
            setView(layoutView)
        }.create()
        alertDialog.setCanceledOnTouchOutside(false)
        alertDialog.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        layoutView.findViewById<LinearLayout>(R.id.btnRechargeNow).setOnClickListener {
            alertDialog.dismiss()
            offerDialogShown = false
            startActivity(android.content.Intent(requireContext(), com.oncab.driver.ui.wallet.RechargePlanActivity::class.java))
        }

        layoutView.findViewById<LinearLayout>(R.id.btnCheckStatus)?.setOnClickListener {
            alertDialog.dismiss()
            offerDialogShown = false
            fetchDriverStats() // Refresh data
        }

        alertDialog.show()
    }

    private fun offerDialog(layout: Int) {
        val layoutView = layoutInflater.inflate(layout, null)
        val alertDialog = AlertDialog.Builder(requireContext()).apply {
            setView(layoutView)
        }.create()
        alertDialog.setCanceledOnTouchOutside(false)
        alertDialog.window?.attributes?.windowAnimations = R.style.DialogAnimation
        alertDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        layoutView.findViewById<ImageView>(R.id.closeBtn).setOnClickListener {
            alertDialog.dismiss()
        }

        layoutView.findViewById<LinearLayout>(R.id.bunBtn).setOnClickListener {
            alertDialog.dismiss()
            val intent = Intent(requireContext(), RechargeDetails::class.java).apply {
                putExtra("id", "signup_offer")
                putExtra("validity", "10")
                putExtra("offer", "Signup Offer")
                putExtra("amount", "240")
                putExtra("desc", "Offer will be valid for one time recharge, which is also your first recharge")
            }
            startActivity(intent)
        }
        alertDialog.show()
    }

    private fun checkRechargeStatusAndShowOffer(showExhaustedIfHasHistory: Boolean = false) {
        if (offerDialogShown) return
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isEmpty()) return

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = com.oncab.driver.Network.ApiClient.apiService.postForm(Urls.driverhistory, mapOf("driver_id" to driverId))
                withContext(Dispatchers.Main) {
                    if (isAdded && _binding != null) {
                        try {
                            var hasRecharged = false
                            val responseStr = response.body()?.string() ?: ""
                            val jsonObject = JSONObject(responseStr)
                            val status = jsonObject.optString("status")
                            if (status.equals("200", ignoreCase = true)) {
                                val jsonArray = jsonObject.optJSONArray("data")
                                if (jsonArray != null && jsonArray.length() > 0) {
                                    for (i in 0 until jsonArray.length()) {
                                        val amountStr = jsonArray.optJSONObject(i)?.optString("amount", "0") ?: "0"
                                        val amount = amountStr.toDoubleOrNull() ?: 0.0
                                        if (amount > 0) {
                                            hasRecharged = true
                                            break
                                        }
                                    }
                                }
                            }

                            if (!hasRecharged && !offerDialogShown) {
                                offerDialogShown = true
                                offerDialog(R.layout.offer_recharge_for_new_driver_popup)
                            } else if (hasRecharged && showExhaustedIfHasHistory && !offerDialogShown) {
                                offerDialogShown = true
                                rechargeExhaustedDialog(R.layout.recharge_exhausted_popup)
                            }
                        } catch (e: JSONException) {
                            e.printStackTrace()
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    // A 400/404 error typically means no history found.
                    if (isAdded && !offerDialogShown && _binding != null) {
                        offerDialogShown = true
                        offerDialog(R.layout.offer_recharge_for_new_driver_popup)
                    }
                }
            }
        }
    }

    private fun dismissApprovalDialog() {
        approvalDialog?.let {
            if (it.isShowing) it.dismiss()
        }
        approvalDialog = null
    }

    private fun underProcessDialog(layout: Int) {
        if (!isAdded || activity == null) return

        // If any approval dialog is already showing, dismiss it first
        dismissApprovalDialog()

        val layoutView = layoutInflater.inflate(layout, null)
        approvalDialog = AlertDialog.Builder(requireContext()).apply {
            setView(layoutView)
        }.create()
        approvalDialog?.setCancelable(false)
        approvalDialog?.setCanceledOnTouchOutside(false)
        approvalDialog?.window?.attributes?.windowAnimations = R.style.DialogAnimation
        approvalDialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        layoutView.findViewById<androidx.appcompat.widget.AppCompatButton>(R.id.btnRefresh)?.setOnClickListener {
            Toast.makeText(requireContext(), "Checking status...", Toast.LENGTH_SHORT).show()
            driverApproval(true)
        }

        approvalDialog?.show()
    }

    private fun startLocationUpdates() {
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Log.e("MAP_DEBUG", "Location permissions not granted")
            return
        }
        Log.d("MAP_DEBUG", "Starting location updates...")
        fusedLocationProviderClient?.requestLocationUpdates(locationRequest!!, locationCallback, Looper.getMainLooper())
    }

    override fun onStart() {
        super.onStart()
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            startLocationUpdates()
            
            // Rapido-style: Periodically ensure GPS is ON even if already logged in
            val isOnline = sharedPreferences.getString("online_status", "") == "You are Online"
            if (isOnline) {
                checkGpsStatusAndProceed {
                    Log.d("GPS_DEBUG", "GPS verified as ON in onStart")
                }
            }
        }
        fetchDriverStats()
    }

    private val preferenceChangeListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == "online_status") {
            val newStatus = prefs.getString("online_status", "You are Offline") ?: "You are Offline"
            if (checkingStatus != newStatus) {
                checkingStatus = newStatus
                activity?.runOnUiThread {
                    if (_binding != null) {
                        updateStatusUI(checkingStatus)
                    }
                }
            }
        }
    }

    private var gpsWarningDialog: AlertDialog? = null
    private var networkWarningDialog: AlertDialog? = null

    private fun checkGpsAndNetworkAlerts() {
        if (_binding == null || context == null) return
        val isOnline = checkingStatus == "You are Online" || sharedPreferences.getString("online_status", "") == "You are Online"

        if (!isOnline) {
            gpsWarningDialog?.dismiss()
            networkWarningDialog?.dismiss()
            return
        }

        val lm = requireContext().getSystemService(android.content.Context.LOCATION_SERVICE) as? android.location.LocationManager
        val isGpsOn = lm?.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) ?: false

        if (!isGpsOn) {
            showGpsOffDialog()
            return
        } else {
            gpsWarningDialog?.dismiss()
        }

        val cm = requireContext().getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        val activeNet = cm?.activeNetwork
        val caps = cm?.getNetworkCapabilities(activeNet)
        val hasInternet = caps != null && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)

        if (!hasInternet) {
            showNetworkOffDialog()
        } else {
            networkWarningDialog?.dismiss()
        }
    }

    private fun showGpsOffDialog() {
        if (!isAdded || context == null) return
        if (gpsWarningDialog?.isShowing == true) return

        val view = layoutInflater.inflate(R.layout.dialog_gps_alert, null, false)
        val btnEnable = view.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnEnableGps)

        gpsWarningDialog = AlertDialog.Builder(requireContext())
            .setView(view)
            .setCancelable(false)
            .create()

        gpsWarningDialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        btnEnable?.setOnClickListener {
            gpsWarningDialog?.dismiss()
            try {
                startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            } catch (_: Exception) {}
        }

        gpsWarningDialog?.show()
    }

    private fun showNetworkOffDialog() {
        if (!isAdded || context == null) return
        if (networkWarningDialog?.isShowing == true) return

        val view = layoutInflater.inflate(R.layout.dialog_network_alert, null, false)
        val btnCheck = view.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnCheckNetwork)

        networkWarningDialog = AlertDialog.Builder(requireContext())
            .setView(view)
            .setCancelable(true)
            .create()

        networkWarningDialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        btnCheck?.setOnClickListener {
            networkWarningDialog?.dismiss()
            try {
                startActivity(Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS))
            } catch (_: Exception) {}
        }

        networkWarningDialog?.show()
    }

    override fun onResume() {
        super.onResume()
        try {
            sharedPreferences.registerOnSharedPreferenceChangeListener(preferenceChangeListener)
            val savedStatus = sharedPreferences.getString("online_status", "You are Offline") ?: "You are Offline"
            if (checkingStatus != savedStatus) {
                checkingStatus = savedStatus
                updateStatusUI(savedStatus)
            }
            checkGpsAndNetworkAlerts()
        } catch (_: Exception) {}
    }

    override fun onPause() {
        super.onPause()
        try {
            sharedPreferences.unregisterOnSharedPreferenceChangeListener(preferenceChangeListener)
        } catch (_: Exception) {}
        fusedLocationProviderClient?.removeLocationUpdates(locationCallback)
    }

    override fun onMapLongClick(latLng: LatLng) {
        try {
            val addresses = geocoder?.getFromLocation(latLng.latitude, latLng.longitude, 1)
            if (!addresses.isNullOrEmpty()) {
                val address = addresses[0]
                mMap?.addMarker(MarkerOptions().position(latLng).title(address.getAddressLine(0)).draggable(true))
            }
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    override fun onMarkerDragEnd(marker: Marker) {
        val latLng = marker.position
        try {
            val addresses = geocoder?.getFromLocation(latLng.latitude, latLng.longitude, 1)
            if (!addresses.isNullOrEmpty()) {
                marker.title = addresses[0].getAddressLine(0)
            }
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    override fun onMarkerDrag(marker: Marker) {}
    override fun onMarkerDragStart(marker: Marker) {}
    override fun onTaskDone(vararg values: Any?) {}

    override fun onDestroyView() {
        super.onDestroyView()
        alertDialog?.dismiss()
        approvalDialog?.dismiss()
        _binding = null
    }
}



