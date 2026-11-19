package com.oncab.driver.Fragment

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.card.MaterialCardView
import com.oncab.driver.Network.BusApiClient
import com.oncab.driver.R
import com.oncab.driver.databinding.FragmentBusHomeBinding
import com.oncab.driver.ui.main.BusActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Response

class BusHomeFragment : Fragment() {
    private var _binding: FragmentBusHomeBinding? = null
    private val binding get() = _binding!!

    private var homePollHandler: android.os.Handler? = null
    private var homePollRunnable: Runnable? = null

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fine = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarse = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false
        if (fine || coarse) {
            toggleDriverOnlineState(true)
        } else {
            Toast.makeText(context, "Location permission is required to go Online.", Toast.LENGTH_LONG).show()
            setupDiagnosticsPills()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentBusHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
        val driverName = prefs.getString("bus_driver_name", "ASHISH MISTRY") ?: "ASHISH MISTRY"
        
        binding.tvDriverGreeting.text = if (driverName.isNotBlank() && !driverName.equals("null", ignoreCase = true)) {
            driverName.uppercase()
        } else {
            "ASHISH MISTRY"
        }
        binding.tvAvatarInitial.text = driverName.firstOrNull()?.toString()?.uppercase() ?: "A"

        // Refresh handlers
        binding.btnRefreshAssignments.setOnClickListener {
            binding.pbRefreshAssignments.visibility = View.VISIBLE
            syncProfileDutyStatusFromServer()
            loadShuttleData()
        }

        binding.swipeRefreshHome.setOnRefreshListener {
            syncProfileDutyStatusFromServer()
            loadShuttleData()
        }

        syncProfileDutyStatusFromServer()
        loadShuttleData()
        startHomePolling()
        setupDiagnosticsPills()

        // Show onboarding guide modal if driver is currently Offline
        showDriverOnboardingGuideModal()
    }

    override fun onResume() {
        super.onResume()
        syncProfileDutyStatusFromServer()
        setupDiagnosticsPills()
    }

    private fun syncProfileDutyStatusFromServer() {
        val token = getBusToken()
        if (token.isEmpty()) return

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = BusApiClient.apiService.getProfile()
                if (response.isSuccessful) {
                    val bodyStr = response.body()?.string() ?: "{}"
                    val root = JSONObject(bodyStr)
                    val data = root.optJSONObject("data") ?: JSONObject()
                    val serverStatus = data.optString("duty_status", data.optString("online_status", "Offline"))

                    val isServerOnline = serverStatus.equals("Online", ignoreCase = true) || serverStatus.equals("on_duty", ignoreCase = true)
                    withContext(Dispatchers.Main) {
                        if (_binding != null && context != null) {
                            val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
                            val statusText = if (isServerOnline) "You are Online" else "You are Offline"
                            prefs.edit().putString("online_status", statusText).apply()

                            if (isServerOnline) {
                                ensureShuttleLocationService()
                                activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                            } else {
                                activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                                try {
                                    val serviceIntent = android.content.Intent(requireContext(), com.oncab.driver.Classes.LocationService::class.java).apply {
                                        action = com.oncab.driver.Classes.AppData.ACTION_STOP_LOCATION_SERVICE
                                    }
                                    requireContext().startService(serviceIntent)
                                } catch (_: Exception) {}
                            }
                            setupDiagnosticsPills()
                        }
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun showDriverOnboardingGuideModal() {
        val ctx = context ?: return
        val prefs = ctx.getSharedPreferences("loginPref", Context.MODE_PRIVATE)
        val isOnline = prefs.getString("online_status", "") == "You are Online"

        if (!isOnline) {
            try {
                val dialogView = LayoutInflater.from(ctx).inflate(R.layout.dialog_shuttle_onboarding_guide, null)
                val dialog = android.app.AlertDialog.Builder(ctx)
                    .setView(dialogView)
                    .setCancelable(true)
                    .create()

                dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))

                dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnGoOnlineModal)?.setOnClickListener {
                    dialog.dismiss()
                    toggleDriverOnlineState(true)
                }

                dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnRemainOfflineModal)?.setOnClickListener {
                    dialog.dismiss()
                }

                dialog.show()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun toggleDriverOnlineState(goOnline: Boolean) {
        val ctx = context ?: return
        val prefs = ctx.getSharedPreferences("loginPref", Context.MODE_PRIVATE)

        if (goOnline) {
            // Check GPS hardware state
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
            val isGpsOn = lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)

            if (!isGpsOn) {
                Toast.makeText(ctx, "GPS is OFF. Please turn ON GPS to go Online.", Toast.LENGTH_LONG).show()
                try {
                    startActivity(android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                } catch (_: Exception) {}
                setupDiagnosticsPills()
                return
            }

            // Check location permissions
            if (!hasForegroundLocationPermission()) {
                val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    perms.add(Manifest.permission.POST_NOTIFICATIONS)
                }
                locationPermissionLauncher.launch(perms.toTypedArray())
                return
            }

            prefs.edit().putString("online_status", "You are Online").apply()
            ensureShuttleLocationService()
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val response = BusApiClient.apiService.updateDutyStatus(mapOf("online_status" to "Online"))
                    withContext(Dispatchers.Main) {
                        if (response.isSuccessful) {
                            Toast.makeText(context, "🟢 Duty Status: ONLINE", Toast.LENGTH_SHORT).show()
                        }
                        setupDiagnosticsPills()
                        loadShuttleData()
                    }
                } catch (_: Exception) {
                    withContext(Dispatchers.Main) {
                        setupDiagnosticsPills()
                    }
                }
            }
        } else {
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val response = BusApiClient.apiService.updateDutyStatus(mapOf("online_status" to "Offline"))
                    withContext(Dispatchers.Main) {
                        prefs.edit().putString("online_status", "You are Offline").apply()
                        activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        try {
                            val serviceIntent = android.content.Intent(requireContext(), com.oncab.driver.Classes.LocationService::class.java).apply {
                                action = com.oncab.driver.Classes.AppData.ACTION_STOP_LOCATION_SERVICE
                            }
                            requireContext().startService(serviceIntent)
                        } catch (_: Exception) {}
                        Toast.makeText(context, "🔴 Duty Status: OFFLINE", Toast.LENGTH_SHORT).show()
                        setupDiagnosticsPills()
                        loadShuttleData()
                    }
                } catch (_: Exception) {
                    withContext(Dispatchers.Main) {
                        setupDiagnosticsPills()
                    }
                }
            }
        }
    }

    private fun hasForegroundLocationPermission(): Boolean {
        val ctx = context ?: return false
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun ensureShuttleLocationService() {
        try {
            val context = context ?: return
            val prefs = context.getSharedPreferences("loginPref", Context.MODE_PRIVATE)
            val isOnline = prefs.getString("online_status", "") == "You are Online"

            if (isOnline && hasForegroundLocationPermission()) {
                val serviceIntent = android.content.Intent(context, com.oncab.driver.Classes.LocationService::class.java).apply {
                    action = com.oncab.driver.Classes.AppData.ACTION_START_LOCATION_SERVICE
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun setupDiagnosticsPills() {
        if (_binding == null || context == null) return

        // 1. GPS Status
        val lm = requireContext().getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
        val isGpsOn = lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)
        val tvGps = binding.llGpsStatus.getChildAt(0) as? TextView
        if (isGpsOn) {
            binding.llGpsStatus.setBackgroundColor(Color.parseColor("#062C1B"))
            tvGps?.text = "🎯  GPS is on"
            tvGps?.setTextColor(Color.parseColor("#10B981"))
        } else {
            binding.llGpsStatus.setBackgroundColor(Color.parseColor("#2C0606"))
            tvGps?.text = "🎯  GPS is off (Tap to enable)"
            tvGps?.setTextColor(Color.parseColor("#EF4444"))
        }
        binding.llGpsStatus.setOnClickListener {
            try {
                startActivity(android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            } catch (_: Exception) {}
        }

        // 2. Background Tracking / Battery Optimization Status
        val pm = requireContext().getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        val isIgnoringBattery = pm.isIgnoringBatteryOptimizations(requireContext().packageName)
        val tvBg = binding.llBackgroundTracking.getChildAt(0) as? TextView
        if (isIgnoringBattery) {
            binding.llBackgroundTracking.setBackgroundColor(Color.parseColor("#062C1B"))
            tvBg?.text = "🔋  Background tracking Unrestricted — safe"
            tvBg?.setTextColor(Color.parseColor("#10B981"))
        } else {
            binding.llBackgroundTracking.setBackgroundColor(Color.parseColor("#2D1500"))
            tvBg?.text = "🔋  Background tracking Restricted (Tap to fix)"
            tvBg?.setTextColor(Color.parseColor("#F59E0B"))
        }
        binding.llBackgroundTracking.setOnClickListener {
            try {
                val intent = android.content.Intent().apply {
                    action = android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
                    data = android.net.Uri.parse("package:${requireContext().packageName}")
                }
                startActivity(intent)
            } catch (e: Exception) {
                try {
                    startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = android.net.Uri.parse("package:${requireContext().packageName}")
                    })
                } catch (_: Exception) {}
            }
        }

        // 3a. Floating Bubble Status (overlay permission)
        val canOverlay = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M || android.provider.Settings.canDrawOverlays(requireContext())
        val tvFloating = binding.btnFloatingFix.getChildAt(0) as? TextView
        if (canOverlay) {
            binding.btnFloatingFix.setBackgroundColor(Color.parseColor("#062C1B"))
            tvFloating?.text = "💬  Floating bubble status — Active"
            tvFloating?.setTextColor(Color.parseColor("#10B981"))
        } else {
            binding.btnFloatingFix.setBackgroundColor(Color.parseColor("#2D1500"))
            tvFloating?.text = "💬  Floating bubble status — Inactive (Tap to grant)"
            tvFloating?.setTextColor(Color.parseColor("#F59E0B"))
        }
        binding.btnFloatingFix.setOnClickListener {
            val prefsLocal = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
            val isOnlineNow = prefsLocal.getString("online_status", "") == "You are Online"

            if (!isOnlineNow) {
                Toast.makeText(context, "Floating bubble is available only while Online. Please go Online to enable it.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }

            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M && !android.provider.Settings.canDrawOverlays(requireContext())) {
                try {
                    val intent = android.content.Intent(
                        android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:${requireContext().packageName}")
                    )
                    startActivity(intent)
                } catch (_: Exception) {}
            } else {
                try {
                    val svcIntent = android.content.Intent(requireContext(), com.oncab.driver.Classes.LocationService::class.java).apply {
                        action = com.oncab.driver.Classes.AppData.ACTION_TOGGLE_FLOATING_LOGO
                        setPackage(requireContext().packageName)
                    }
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        requireContext().startForegroundService(svcIntent)
                    } else {
                        requireContext().startService(svcIntent)
                    }
                    Toast.makeText(context, "Toggling floating bubble", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(context, "Failed to toggle floating bubble: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

        // 3b. Driver Availability Toggle (Active / Offline)
        val tvAvailability = binding.btnAvailabilityToggle.getChildAt(0) as? TextView
        val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
        val isOnline = prefs.getString("online_status", "") == "You are Online"
        val currentOrderId = prefs.getString("current_order_id", "") ?: ""
        val onTrip = currentOrderId.isNotEmpty()

        if (isOnline) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        fun updateAvailabilityUi(isOnlineLocal: Boolean, onTripLocal: Boolean) {
            if (onTripLocal) {
                binding.btnAvailabilityToggle.isEnabled = false
                binding.btnAvailabilityToggle.setBackgroundColor(Color.parseColor("#2D1500"))
                tvAvailability?.text = "🚌  On Trip — Availability locked"
                tvAvailability?.setTextColor(Color.parseColor("#F59E0B"))
            } else {
                binding.btnAvailabilityToggle.isEnabled = true
                if (isOnlineLocal) {
                    binding.btnAvailabilityToggle.setBackgroundColor(Color.parseColor("#062C1B"))
                    tvAvailability?.text = "🟢  You are Online"
                    tvAvailability?.setTextColor(Color.parseColor("#10B981"))
                } else {
                    binding.btnAvailabilityToggle.setBackgroundColor(Color.parseColor("#2D1500"))
                    tvAvailability?.text = "🔴  You are Offline (Tap to go Online)"
                    tvAvailability?.setTextColor(Color.parseColor("#F59E0B"))
                }
            }
        }

        updateAvailabilityUi(isOnline, onTrip)

        binding.btnAvailabilityToggle.setOnClickListener {
            val nowOnTrip = prefs.getString("current_order_id", "")?.isNotEmpty() == true
            if (nowOnTrip) {
                Toast.makeText(context, "Cannot change availability while on a trip", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val currentlyOnline = prefs.getString("online_status", "") == "You are Online"
            val goingOnline = !currentlyOnline
            toggleDriverOnlineState(goingOnline)
        }
    }

    private fun getBusToken(): String {
        val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
        return prefs.getString("bus_token", "") ?: ""
    }

    private fun startHomePolling() {
        if (homePollHandler != null) return
        homePollHandler = android.os.Handler(requireActivity().mainLooper)
        homePollRunnable = Runnable {
            loadHomeDashboard()
            homePollHandler?.postDelayed(homePollRunnable!!, 15000)
        }
        homePollHandler?.post(homePollRunnable!!)
    }

    private fun stopHomePolling() {
        homePollHandler?.removeCallbacksAndMessages(null)
        homePollHandler = null
        homePollRunnable = null
    }

    override fun onDestroyView() {
        super.onDestroyView()
        stopHomePolling()
        _binding = null
    }

    private fun loadShuttleData() {
        val token = getBusToken()
        if (token.isEmpty()) {
            binding.swipeRefreshHome.isRefreshing = false
            binding.pbRefreshAssignments.visibility = View.GONE
            binding.assignmentContainer.removeAllViews()
            binding.tvAssignmentsEmpty.visibility = View.VISIBLE
            binding.tvAssignmentsEmpty.text = "Please log in to view shuttle assignments."
            return
        }

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            var tripItems = JSONArray()
            var assignmentItems = JSONArray()
            var scheduleItems = JSONArray()

            val todayDate = dateToday()

            try {
                val tripResponse = BusApiClient.apiService.getAssignedTrips(date = todayDate)
                tripItems = parseArrayResponse(tripResponse)
            } catch (e: Exception) {
                e.printStackTrace()
            }

            try {
                val assignmentResponse = BusApiClient.apiService.getMyAssignments(mapOf("assignment_date" to todayDate))
                assignmentItems = parseArrayResponse(assignmentResponse)
            } catch (e: Exception) {
                e.printStackTrace()
            }

            try {
                val scheduleParams = mapOf(
                    "assignment_date" to todayDate,
                    "is_driver" to "true"
                )
                val scheduleResponse = BusApiClient.apiService.getAvailableSchedules(scheduleParams)
                scheduleItems = parseArrayResponse(scheduleResponse)
            } catch (e: Exception) {
                e.printStackTrace()
            }

            val combinedTrips = mergeTripsAssignmentsAndSchedules(tripItems, assignmentItems, scheduleItems)

            val upcoming = JSONArray()
            for (i in 0 until combinedTrips.length()) {
                val it = combinedTrips.optJSONObject(i) ?: continue
                val st = it.optString("status", "").lowercase()
                if (st.contains("completed") || st.contains("cancel")) continue

                val itemDate = it.optString("trip_date", it.optString("assignment_date", "")).trim()
                if (itemDate.isNotEmpty() && itemDate != todayDate) {
                    continue
                }

                upcoming.put(it)
            }

            withContext(Dispatchers.Main) {
                if (_binding != null) {
                    binding.swipeRefreshHome.isRefreshing = false
                    binding.pbRefreshAssignments.visibility = View.GONE
                    binding.tvUpcomingCountPill.text = upcoming.length().toString()
                    renderAssignments(upcoming)
                }
            }
        }
    }

    private fun parseArrayResponse(response: Response<ResponseBody>): JSONArray {
        if (!response.isSuccessful) return JSONArray()
        val json = response.body()?.string() ?: return JSONArray()
        return try {
            val root = JSONObject(json)
            when (val data = root.opt("data")) {
                is JSONArray -> data
                is JSONObject -> {
                    data.optJSONArray("data")
                        ?: data.optJSONArray("items")
                        ?: data.optJSONArray("results")
                        ?: JSONArray().apply { put(data) }
                }
                else -> root.optJSONArray("items") ?: root.optJSONArray("results") ?: JSONArray()
            }
        } catch (_: Exception) {
            JSONArray()
        }
    }

    private fun mergeTripsAssignmentsAndSchedules(tripItems: JSONArray, assignmentItems: JSONArray, scheduleItems: JSONArray): JSONArray {
        val result = JSONArray()
        val seenIds = mutableSetOf<String>()

        for (i in 0 until tripItems.length()) {
            val item = tripItems.optJSONObject(i) ?: continue
            val id = item.optString("trip_id", item.optString("id", ""))
            if (id.isNotEmpty()) seenIds.add(id)
            result.put(item)
        }

        for (i in 0 until assignmentItems.length()) {
            val item = assignmentItems.optJSONObject(i) ?: continue
            val id = item.optString("trip_id", item.optString("id", ""))
            if (id.isEmpty() || !seenIds.contains(id)) {
                if (id.isNotEmpty()) seenIds.add(id)
                result.put(item)
            }
        }

        for (i in 0 until scheduleItems.length()) {
            val item = scheduleItems.optJSONObject(i) ?: continue
            val id = item.optString("trip_id", item.optString("id", ""))
            if (id.isEmpty() || !seenIds.contains(id)) {
                if (id.isNotEmpty()) seenIds.add(id)
                result.put(item)
            }
        }

        return result
    }

    private fun loadHomeDashboard() {
        val token = getBusToken()
        if (token.isEmpty()) return

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = BusApiClient.apiService.getDriverHome()
                if (response.isSuccessful) {
                    val bodyStr = response.body()?.string() ?: "{}"
                    val root = JSONObject(bodyStr)
                    val data = root.optJSONObject("data") ?: JSONObject()

                    withContext(Dispatchers.Main) {
                        if (_binding != null) {
                            val tripObj = data.optJSONObject("current_trip")
                            val stopObj = data.optJSONObject("current_stop")
                            val nextObj = data.optJSONObject("next_stop")
                            val boarding = data.optJSONObject("boarding")

                            if (tripObj != null) {
                                binding.cardCurrentTrip.visibility = View.VISIBLE
                                binding.tvCurrentTripRoute.text = tripObj.optString("route_name", "Active Trip")
                                binding.tvCurrentStopNameHome.text = "Current: ${stopObj?.optString("name", "-") ?: "-"}"
                                binding.tvNextStopHome.text = "Next: ${nextObj?.optString("name", "-") ?: "-"}"
                                binding.tvBoardingTotal.text = "Total: ${boarding?.optInt("total", 0) ?: 0}"
                                binding.tvBoardedCount.text = "Boarded: ${boarding?.optInt("boarded", 0) ?: 0}"
                                binding.tvPendingCount.text = "Pending: ${boarding?.optInt("pending", 0) ?: 0}"
                            } else {
                                binding.cardCurrentTrip.visibility = View.GONE
                            }
                        }
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun renderAssignments(items: JSONArray) {
        if (_binding == null) return
        binding.assignmentContainer.removeAllViews()
        binding.tvAssignmentsEmpty.visibility = if (items.length() == 0) View.VISIBLE else View.GONE

        if (items.length() == 0) {
            binding.tvAssignmentsEmpty.text = "No assigned trips found."
            return
        }

        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            binding.assignmentContainer.addView(createSpeedShuttleCard(item))
        }
    }

    private fun createSpeedShuttleCard(item: JSONObject): MaterialCardView {
        val tripId = item.optString("trip_id", item.optString("id", ""))
        val assignmentId = item.optString("assignment_id", item.optString("id", ""))
        val routeObj = item.optJSONObject("route")
        val routeName = routeObj?.optString("route_name", "")
            ?: item.optString("route_name", "")
            .ifEmpty { extractRouteName(item) }

        val date = item.optString("trip_date", item.optString("assignment_date", dateToday()))
        val departureTime = formatTime12Hr(item.optString("departure_time", item.optString("reporting_time", "--:--")))
        val scheduleCode = item.optString("schedule_code", "TXDJP$tripId")

        val origin = routeObj?.optString("origin_city", "")
            ?: item.optString("origin_city", item.optString("source_city", "Source"))

        val dest = routeObj?.optString("destination_city", "")
            ?: item.optString("destination_city", "Destination")

        val busTypeObj = item.optJSONObject("bus_type")
        val vehicleObj = item.optJSONObject("vehicle")
        val rawReg = vehicleObj?.optString("vehicle_number", vehicleObj.optString("registration_number", "")) ?: ""
        val busTypeName = busTypeObj?.optString("name", "") ?: ""
        val vehicleNumber = if (rawReg.isNotBlank()) rawReg else if (busTypeName.isNotBlank()) busTypeName else "WB18M2545"

        return MaterialCardView(requireContext()).apply {
            radius = dpToPx(20f)
            cardElevation = dpToPx(4f)
            setCardBackgroundColor(Color.parseColor("#1E293B"))
            strokeColor = Color.parseColor("#334155")
            strokeWidth = 1
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpToPx(12f).toInt() }

            val cardLayout = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dpToPx(18f).toInt(), dpToPx(18f).toInt(), dpToPx(18f).toInt(), dpToPx(18f).toInt())

                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL

                    addView(TextView(context).apply {
                        text = "ROUTE"
                        setTextColor(Color.parseColor("#94A3B8"))
                        textSize = 11f
                        typeface = Typeface.DEFAULT_BOLD
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })

                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.END

                        addView(TextView(context).apply {
                            text = "REPORTING"
                            setTextColor(Color.parseColor("#94A3B8"))
                            textSize = 10f
                        })

                        addView(TextView(context).apply {
                            text = departureTime
                            setTextColor(Color.parseColor("#F97316"))
                            textSize = 15f
                            typeface = Typeface.DEFAULT_BOLD
                        })
                    })
                })

                addView(TextView(context).apply {
                    text = routeName
                    setTextColor(Color.WHITE)
                    textSize = 18f
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(0, dpToPx(2f).toInt(), 0, 0)
                })

                addView(TextView(context).apply {
                    text = "ID: $scheduleCode"
                    setTextColor(Color.parseColor("#64748B"))
                    textSize = 12f
                })

                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dpToPx(16f).toInt(), 0, 0)

                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL

                        addView(TextView(context).apply {
                            text = "🟢 "
                            textSize = 12f
                        })

                        addView(TextView(context).apply {
                            text = if (origin.isNotBlank() && !origin.equals("null", ignoreCase = true)) origin else "Source Stop"
                            setTextColor(Color.WHITE)
                            textSize = 14f
                            typeface = Typeface.DEFAULT_BOLD
                        })
                    })

                    addView(View(context).apply {
                        layoutParams = LinearLayout.LayoutParams(dpToPx(2f).toInt(), dpToPx(16f).toInt()).apply {
                            marginStart = dpToPx(6f).toInt()
                            topMargin = dpToPx(2f).toInt()
                            bottomMargin = dpToPx(2f).toInt()
                        }
                        setBackgroundColor(Color.parseColor("#475569"))
                    })

                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL

                        addView(TextView(context).apply {
                            text = "🔴 "
                            textSize = 12f
                        })

                        addView(TextView(context).apply {
                            text = if (dest.isNotBlank() && !dest.equals("null", ignoreCase = true)) dest else "Destination Stop"
                            setTextColor(Color.WHITE)
                            textSize = 14f
                            typeface = Typeface.DEFAULT_BOLD
                        })
                    })
                })

                addView(View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dpToPx(1f).toInt()
                    ).apply { topMargin = dpToPx(16f).toInt(); bottomMargin = dpToPx(14f).toInt() }
                    setBackgroundColor(Color.parseColor("#334155"))
                })

                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL

                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

                        addView(TextView(context).apply {
                            text = "Vehicle"
                            setTextColor(Color.parseColor("#94A3B8"))
                            textSize = 11f
                        })
                        addView(TextView(context).apply {
                            text = vehicleNumber
                            setTextColor(Color.WHITE)
                            textSize = 13f
                            typeface = Typeface.DEFAULT_BOLD
                        })
                    })

                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

                        addView(TextView(context).apply {
                            text = "Stops"
                            setTextColor(Color.parseColor("#94A3B8"))
                            textSize = 11f
                        })
                        addView(TextView(context).apply {
                            text = "Stops Enroute"
                            setTextColor(Color.WHITE)
                            textSize = 13f
                            typeface = Typeface.DEFAULT_BOLD
                        })
                    })

                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

                        addView(TextView(context).apply {
                            text = "Date"
                            setTextColor(Color.parseColor("#94A3B8"))
                            textSize = 11f
                        })
                        addView(TextView(context).apply {
                            text = date
                            setTextColor(Color.WHITE)
                            textSize = 13f
                            typeface = Typeface.DEFAULT_BOLD
                        })
                    })
                })

                addView(Button(context).apply {
                    text = "Start Onboarding ➔"
                    setTextColor(Color.WHITE)
                    setBackgroundColor(Color.parseColor("#EF4444"))
                    isAllCaps = false
                    textSize = 15f
                    typeface = Typeface.DEFAULT_BOLD
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dpToPx(52f).toInt()
                    ).apply { topMargin = dpToPx(18f).toInt() }
                    setOnClickListener {
                        val prefsLocal = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
                        val isOnlineNow = prefsLocal.getString("online_status", "") == "You are Online"

                        if (!isOnlineNow) {
                            showDriverOnboardingGuideModal()
                        } else {
                            saveActiveTripPref(tripId, assignmentId, routeName)
                            val fragment = TripDetailsFragment.newInstance(tripId, assignmentId)
                            (activity as? BusActivity)?.replaceFragment(fragment)
                        }
                    }
                })
            }

            addView(cardLayout)
        }
    }

    private fun saveActiveTripPref(tripId: String, assignmentId: String, routeName: String) {
        requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE).edit()
            .putString("active_trip_id", tripId)
            .putString("assignment_id", assignmentId)
            .putString("active_route_name", routeName)
            .apply()
    }

    private fun extractRouteName(item: JSONObject): String {
        val directRoute = item.optString("route_name", "")
        if (directRoute.isNotBlank() && !directRoute.equals("null", ignoreCase = true)) return directRoute

        val destination = item.optString("destination_city", "")
        val origin = item.optString("origin_city", item.optString("source_city", ""))
        if (origin.isNotBlank() && destination.isNotBlank() && !origin.equals("null", ignoreCase = true) && !destination.equals("null", ignoreCase = true)) {
            return "$origin ➔ $destination"
        }
        if (destination.isNotBlank() && !destination.equals("null", ignoreCase = true)) return destination

        val route = item.optJSONObject("route")
        if (route != null) {
            val routeName = route.optString("route_name", route.optString("name", ""))
            if (routeName.isNotBlank() && !routeName.equals("null", ignoreCase = true)) return routeName
        }

        return "Greenfield-Ecospace"
    }

    private fun formatTime12Hr(timeStr: String?): String {
        if (timeStr.isNullOrBlank() || timeStr.equals("null", ignoreCase = true)) return "09:10 AM"
        return try {
            val inputFormat = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
            val outputFormat = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.US)
            val date = inputFormat.parse(timeStr)
            if (date != null) outputFormat.format(date) else timeStr
        } catch (_: Exception) {
            timeStr
        }
    }

    private fun dpToPx(value: Float): Float {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)
    }

    private fun dateToday(): String {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        return sdf.format(java.util.Date())
    }
}
