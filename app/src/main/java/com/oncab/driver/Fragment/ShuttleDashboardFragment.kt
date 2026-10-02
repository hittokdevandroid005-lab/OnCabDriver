package com.oncab.driver.Fragment

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.card.MaterialCardView
import com.oncab.driver.Network.BusApiClient
import com.oncab.driver.databinding.FragmentShuttleDashboardBinding
import com.oncab.driver.ui.main.BusActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Response

class ShuttleDashboardFragment : Fragment() {
    private var _binding: FragmentShuttleDashboardBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentShuttleDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.swipeRefresh.setOnRefreshListener {
            loadDashboardData()
        }

        loadDashboardData()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun getBusToken(): String {
        val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
        return prefs.getString("bus_token", "") ?: ""
    }

    private fun dateToday(): String {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        return sdf.format(java.util.Date())
    }

    private fun loadDashboardData() {
        val token = getBusToken()
        if (token.isEmpty()) {
            binding.swipeRefresh.isRefreshing = false
            binding.tvNoAssignedTrips.visibility = View.VISIBLE
            binding.tvNoAssignedTrips.text = "Please log in to view shuttle assignments."
            binding.tvNoSchedules.visibility = View.VISIBLE
            binding.tvNoSchedules.text = "Please log in to view available schedules."
            return
        }

        binding.swipeRefresh.isRefreshing = true

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            var assignedTrips = JSONArray()
            var myAssignments = JSONArray()
            var availableSchedules = JSONArray()
            var scheduleErrorMessage = ""

            // 1. Assigned Trips
            try {
                val assignedTripsRes = BusApiClient.apiService.getAssignedTrips()
                assignedTrips = parseArrayResponse(assignedTripsRes)
            } catch (e: Exception) {
                e.printStackTrace()
            }

            // 2. My Assignments
            try {
                val myAssignmentsRes = BusApiClient.apiService.getMyAssignments(
                    params = mapOf("assignment_date" to dateToday())
                )
                myAssignments = parseArrayResponse(myAssignmentsRes)
            } catch (e: Exception) {
                e.printStackTrace()
            }

            // 3. Available Schedules
            try {
                val availableSchedulesRes = BusApiClient.apiService.getAvailableSchedules(
                    params = mapOf("assignment_date" to dateToday())
                )
                if (availableSchedulesRes.isSuccessful) {
                    availableSchedules = parseArrayResponse(availableSchedulesRes)
                } else {
                    val errBody = availableSchedulesRes.errorBody()?.string() ?: ""
                    scheduleErrorMessage = try {
                        JSONObject(errBody).optString("message", "No available schedules.")
                    } catch (_: Exception) {
                        "No available schedules."
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            val combinedTrips = mergeTripData(assignedTrips, myAssignments)

            withContext(Dispatchers.Main) {
                binding.swipeRefresh.isRefreshing = false
                renderAssignedTrips(combinedTrips)
                renderAvailableSchedules(availableSchedules, scheduleErrorMessage)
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

    private fun mergeTripData(assignedTrips: JSONArray, myAssignments: JSONArray): JSONArray {
        val result = JSONArray()
        val seen = mutableSetOf<String>()

        for (i in 0 until assignedTrips.length()) {
            val item = assignedTrips.optJSONObject(i) ?: continue
            val id = item.optString("trip_id", item.optString("id", ""))
            if (id.isNotEmpty()) seen.add(id)
            result.put(item)
        }

        for (i in 0 until myAssignments.length()) {
            val item = myAssignments.optJSONObject(i) ?: continue
            val id = item.optString("trip_id", item.optString("id", ""))
            if (id.isEmpty() || !seen.contains(id)) {
                result.put(item)
            }
        }

        return result
    }

    private fun renderAssignedTrips(trips: JSONArray) {
        binding.layoutAssignedTrips.removeAllViews()
        if (trips.length() == 0) {
            binding.tvNoAssignedTrips.visibility = View.VISIBLE
            return
        }

        binding.tvNoAssignedTrips.visibility = View.GONE
        for (i in 0 until trips.length()) {
            val item = trips.optJSONObject(i) ?: continue
            binding.layoutAssignedTrips.addView(createTripCard(item))
        }
    }

    private fun renderAvailableSchedules(schedules: JSONArray, errorMessage: String = "") {
        binding.layoutSchedules.removeAllViews()
        if (schedules.length() == 0) {
            binding.tvNoSchedules.visibility = View.VISIBLE
            if (errorMessage.isNotBlank()) {
                binding.tvNoSchedules.text = errorMessage
            }
            return
        }

        binding.tvNoSchedules.visibility = View.GONE
        for (i in 0 until schedules.length()) {
            val item = schedules.optJSONObject(i) ?: continue
            binding.layoutSchedules.addView(createScheduleCard(item))
        }
    }

    private fun createTripCard(item: JSONObject): MaterialCardView {
        val tripId = item.optString("trip_id", item.optString("id", ""))
        val assignmentId = item.optString("assignment_id", item.optString("id", ""))
        val routeName = extractRouteName(item)
        val scheduleCode = item.optString("schedule_code", "Trip #$tripId")
        val departureTime = item.optString("departure_time", item.optString("reporting_time", "08:00 AM"))
        val status = item.optString("status", "Scheduled").trim()
        val summary = item.optJSONObject("summary")
        val capacity = summary?.optInt("total_capacity", 40) ?: 40
        val booked = summary?.optInt("total_bookings", summary.optInt("total_booked_seats", 0)) ?: 0
        val boarded = summary?.optInt("boarded_passengers", 0) ?: 0
        val vehicleObj = item.optJSONObject("vehicle")
        val vehicle = vehicleObj?.optString("vehicle_number", vehicleObj.optString("registration_number", "Bus")) ?: "Bus"

        val statusColor = when (status.lowercase()) {
            "active", "started", "in_progress" -> Color.parseColor("#10B981")
            "completed" -> Color.parseColor("#6B7280")
            else -> Color.parseColor("#F59E0B")
        }

        return MaterialCardView(requireContext()).apply {
            radius = dpToPx(18f)
            cardElevation = dpToPx(3f)
            setCardBackgroundColor(Color.WHITE)
            strokeColor = Color.parseColor("#E2E8F0")
            strokeWidth = 1
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpToPx(12f).toInt() }

            val layout = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dpToPx(18f).toInt(), dpToPx(18f).toInt(), dpToPx(18f).toInt(), dpToPx(18f).toInt())

                // Title row
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL

                    addView(TextView(context).apply {
                        text = routeName
                        setTextColor(Color.parseColor("#0F172A"))
                        textSize = 16f
                        typeface = Typeface.DEFAULT_BOLD
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })

                    addView(TextView(context).apply {
                        text = status.uppercase()
                        setTextColor(statusColor)
                        setBackgroundColor(lightenColor(statusColor, 0.88f))
                        setPadding(dpToPx(10f).toInt(), dpToPx(4f).toInt(), dpToPx(10f).toInt(), dpToPx(4f).toInt())
                        textSize = 11f
                        typeface = Typeface.DEFAULT_BOLD
                    })
                })

                // Subtitle
                addView(TextView(context).apply {
                    text = "$scheduleCode • Vehicle: $vehicle"
                    setTextColor(Color.parseColor("#64748B"))
                    textSize = 12f
                    setPadding(0, dpToPx(4f).toInt(), 0, 0)
                })

                // Trip Metrics
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dpToPx(14f).toInt(), 0, 0)

                    addView(createMetricBox("Departure", departureTime, 1f))
                    addView(createMetricBox("Boarded / Booked", "$boarded / $booked", 1f))
                    addView(createMetricBox("Capacity", "$capacity seats", 1f))
                })

                // Actions
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dpToPx(16f).toInt(), 0, 0)

                    val btnManage = Button(context).apply {
                        text = "MANAGE TRIP"
                        setTextColor(Color.parseColor("#1E293B"))
                        setBackgroundColor(Color.parseColor("#F1F5F9"))
                        isAllCaps = true
                        typeface = Typeface.DEFAULT_BOLD
                        layoutParams = LinearLayout.LayoutParams(0, dpToPx(48f).toInt(), 1f)
                        setOnClickListener {
                            saveActiveTripPref(tripId, assignmentId, routeName)
                            val fragment = TripDetailsFragment.newInstance(tripId, assignmentId)
                            (activity as? BusActivity)?.replaceFragment(fragment)
                        }
                    }

                    val btnAction = Button(context).apply {
                        isAllCaps = true
                        typeface = Typeface.DEFAULT_BOLD
                        layoutParams = LinearLayout.LayoutParams(0, dpToPx(48f).toInt(), 1.2f).apply {
                            marginStart = dpToPx(10f).toInt()
                        }

                        when (status.lowercase()) {
                            "active", "started", "in_progress" -> {
                                text = "COMPLETE TRIP"
                                setTextColor(Color.WHITE)
                                setBackgroundColor(Color.parseColor("#EF4444"))
                                setOnClickListener { completeTrip(tripId) }
                            }
                            "completed" -> {
                                text = "VIEW MANIFEST"
                                setTextColor(Color.WHITE)
                                setBackgroundColor(Color.parseColor("#4F46E5"))
                                setOnClickListener {
                                    val fragment = PassengerListFragment.newInstance(tripId)
                                    (activity as? BusActivity)?.replaceFragment(fragment)
                                }
                            }
                            else -> {
                                text = "START TRIP"
                                setTextColor(Color.WHITE)
                                setBackgroundColor(Color.parseColor("#4F46E5"))
                                setOnClickListener { startTrip(tripId) }
                            }
                        }
                    }

                    addView(btnManage)
                    addView(btnAction)
                })
            }

            addView(layout)
        }
    }

    private fun createScheduleCard(item: JSONObject): MaterialCardView {
        val scheduleId = item.optString("id", item.optString("schedule_id", ""))
        val scheduleCode = item.optString("schedule_code", "Schedule #$scheduleId")
        val routeName = extractRouteName(item)
        val departureTime = item.optString("departure_time", "08:00 AM")
        val busType = item.optJSONObject("bus_type")?.optString("name", "AC Shuttle") ?: "AC Shuttle"
        val capacity = item.optInt("seat_capacity", 40)

        return MaterialCardView(requireContext()).apply {
            radius = dpToPx(18f)
            cardElevation = dpToPx(2f)
            setCardBackgroundColor(Color.WHITE)
            strokeColor = Color.parseColor("#E2E8F0")
            strokeWidth = 1
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpToPx(12f).toInt() }

            val layout = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dpToPx(18f).toInt(), dpToPx(18f).toInt(), dpToPx(18f).toInt(), dpToPx(18f).toInt())

                addView(TextView(context).apply {
                    text = routeName
                    setTextColor(Color.parseColor("#0F172A"))
                    textSize = 15f
                    typeface = Typeface.DEFAULT_BOLD
                })

                addView(TextView(context).apply {
                    text = "$scheduleCode • $busType ($capacity seats)"
                    setTextColor(Color.parseColor("#64748B"))
                    textSize = 12f
                    setPadding(0, dpToPx(4f).toInt(), 0, 0)
                })

                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dpToPx(12f).toInt(), 0, 0)

                    addView(TextView(context).apply {
                        text = "Departure: $departureTime"
                        setTextColor(Color.parseColor("#334155"))
                        textSize = 13f
                        typeface = Typeface.DEFAULT_BOLD
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })

                    addView(Button(context).apply {
                        text = "ACCEPT"
                        setTextColor(Color.WHITE)
                        setBackgroundColor(Color.parseColor("#10B981"))
                        isAllCaps = true
                        typeface = Typeface.DEFAULT_BOLD
                        setOnClickListener { acceptSchedule(scheduleId) }
                    })
                })
            }

            addView(layout)
        }
    }

    private fun createMetricBox(label: String, value: String, weight: Float): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)

            addView(TextView(context).apply {
                text = label
                setTextColor(Color.parseColor("#64748B"))
                textSize = 11f
            })

            addView(TextView(context).apply {
                text = value
                setTextColor(Color.parseColor("#0F172A"))
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, dpToPx(2f).toInt(), 0, 0)
            })
        }
    }

    private fun acceptSchedule(scheduleId: String) {
        if (scheduleId.isEmpty()) return

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = BusApiClient.apiService.acceptAssignment(
                    params = mapOf("schedule_id" to scheduleId, "assignment_date" to dateToday())
                )
                val msg = parseResponseMessage(response)
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                    loadDashboardData()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Failed to accept schedule", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun startTrip(tripId: String) {
        if (tripId.isEmpty()) return

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = BusApiClient.apiService.startTripById(tripId = tripId)
                val msg = parseResponseMessage(response)
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                    loadDashboardData()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Failed to start trip", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun completeTrip(tripId: String) {
        if (tripId.isEmpty()) return

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = BusApiClient.apiService.completeTripById(
                    tripId = tripId,
                    params = mapOf("notes" to "Completed via dashboard")
                )
                val msg = parseResponseMessage(response)
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                    loadDashboardData()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Failed to complete trip", Toast.LENGTH_SHORT).show()
                }
            }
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
        val routeName = item.optString("route_name", "")
        if (routeName.isNotBlank()) return routeName

        val destination = item.optString("destination_city", "")
        val source = item.optString("origin_city", item.optString("source_city", ""))
        if (source.isNotBlank() && destination.isNotBlank()) return "$source ➔ $destination"
        if (destination.isNotBlank()) return destination

        val routeObj = item.optJSONObject("route")
        if (routeObj != null) {
            val name = routeObj.optString("route_name", routeObj.optString("name", ""))
            if (name.isNotBlank()) return name
        }

        val scheduleObj = item.optJSONObject("schedule")?.optJSONObject("route")
        if (scheduleObj != null) {
            val name = scheduleObj.optString("route_name", scheduleObj.optString("name", ""))
            if (name.isNotBlank()) return name
        }

        return "Shuttle Route"
    }

    private fun parseResponseMessage(response: Response<ResponseBody>): String {
        val bodyStr = if (response.isSuccessful) response.body()?.string() else response.errorBody()?.string()
        if (bodyStr.isNullOrEmpty()) return if (response.isSuccessful) "Success" else "Request failed"
        return try {
            JSONObject(bodyStr).optString("message", "Success")
        } catch (_: Exception) {
            if (response.isSuccessful) "Success" else "Request failed"
        }
    }

    private fun lightenColor(color: Int, factor: Float): Int {
        val alpha = Color.alpha(color)
        val red = (Color.red(color) + (255 - Color.red(color)) * factor).toInt().coerceAtMost(255)
        val green = (Color.green(color) + (255 - Color.green(color)) * factor).toInt().coerceAtMost(255)
        val blue = (Color.blue(color) + (255 - Color.blue(color)) * factor).toInt().coerceAtMost(255)
        return Color.argb(alpha, red, green, blue)
    }

    private fun dpToPx(value: Float): Float {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)
    }
}
