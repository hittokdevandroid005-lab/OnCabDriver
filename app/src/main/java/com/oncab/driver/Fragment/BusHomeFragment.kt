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

        binding.btnRefreshAssignments.setOnClickListener { loadShuttleData() }
        loadShuttleData()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun getBusToken(): String {
        val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
        return prefs.getString("bus_token", "") ?: ""
    }

    private fun loadShuttleData() {
        val token = getBusToken()
        if (token.isEmpty()) {
            binding.assignmentContainer.removeAllViews()
            binding.scheduleContainer.removeAllViews()
            binding.tvAssignmentsEmpty.visibility = View.VISIBLE
            binding.tvAssignmentsEmpty.text = "Please log in to view shuttle assignments."
            return
        }

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            var tripItems = JSONArray()
            var assignmentItems = JSONArray()
            var scheduleItems = JSONArray()
            var scheduleErrorMessage = ""

            try {
                val tripResponse = BusApiClient.apiService.getAssignedTrips()
                tripItems = parseArrayResponse(tripResponse)
            } catch (e: Exception) {
                e.printStackTrace()
            }

            try {
                val assignmentResponse = BusApiClient.apiService.getMyAssignments(
                    params = mapOf("assignment_date" to dateToday())
                )
                assignmentItems = parseArrayResponse(assignmentResponse)
            } catch (e: Exception) {
                e.printStackTrace()
            }

            try {
                val scheduleResponse = BusApiClient.apiService.getAvailableSchedules(
                    params = mapOf("assignment_date" to dateToday())
                )
                if (scheduleResponse.isSuccessful) {
                    scheduleItems = parseArrayResponse(scheduleResponse)
                } else {
                    val errBody = scheduleResponse.errorBody()?.string() ?: ""
                    scheduleErrorMessage = try {
                        JSONObject(errBody).optString("message", "Unable to load available schedules.")
                    } catch (_: Exception) {
                        "Unable to load available schedules."
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            val combinedTrips = mergeTripsAndAssignments(tripItems, assignmentItems)

            withContext(Dispatchers.Main) {
                binding.tvUpcomingCountPill.text = combinedTrips.length().toString()
                renderAssignments(combinedTrips)
                renderSchedules(scheduleItems, scheduleErrorMessage)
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

    private fun mergeTripsAndAssignments(tripItems: JSONArray, assignmentItems: JSONArray): JSONArray {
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
                result.put(item)
            }
        }

        return result
    }

    private fun renderAssignments(items: JSONArray) {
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

    private fun renderSchedules(items: JSONArray, errorMessage: String = "") {
        binding.scheduleContainer.removeAllViews()

        if (items.length() == 0) {
            val empty = TextView(requireContext()).apply {
                text = if (errorMessage.isNotBlank()) errorMessage else "No available schedules for pickup."
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 14f
                setPadding(dpToPx(16f).toInt(), dpToPx(16f).toInt(), dpToPx(16f).toInt(), dpToPx(16f).toInt())
            }
            binding.scheduleContainer.addView(empty)
            return
        }

        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            binding.scheduleContainer.addView(createScheduleCard(item))
        }
    }

    private fun createSpeedShuttleCard(item: JSONObject): MaterialCardView {
        val tripId = item.optString("trip_id", item.optString("id", ""))
        val assignmentId = item.optString("assignment_id", item.optString("id", ""))
        val routeName = extractRouteName(item)
        val status = item.optString("status", "Scheduled").trim()
        val date = item.optString("trip_date", item.optString("assignment_date", dateToday()))
        val departureTime = formatTime12Hr(item.optString("departure_time", item.optString("reporting_time", "--:--")))
        val scheduleCode = item.optString("schedule_code", "TXDJP$tripId")

        val vehicleObj = item.optJSONObject("vehicle")
        val vehicleNumber = vehicleObj?.optString("vehicle_number", vehicleObj.optString("registration_number", "WB18M2545")) ?: "WB18M2545"

        val origin = item.optString("origin_city", item.optString("source_city", "Source"))
        val dest = item.optString("destination_city", "Destination")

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

                // Route Label & Reporting Header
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

                // Route Title & ID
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

                // Origin -> Destination Timeline
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dpToPx(16f).toInt(), 0, 0)

                    // Origin Row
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

                    // Vertical Connector line
                    addView(View(context).apply {
                        layoutParams = LinearLayout.LayoutParams(dpToPx(2f).toInt(), dpToPx(16f).toInt()).apply {
                            marginStart = dpToPx(6f).toInt()
                            topMargin = dpToPx(2f).toInt()
                            bottomMargin = dpToPx(2f).toInt()
                        }
                        setBackgroundColor(Color.parseColor("#475569"))
                    })

                    // Destination Row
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

                // Divider Line
                addView(View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dpToPx(1f).toInt()
                    ).apply { topMargin = dpToPx(16f).toInt(); bottomMargin = dpToPx(14f).toInt() }
                    setBackgroundColor(Color.parseColor("#334155"))
                })

                // Metrics Row
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL

                    // Vehicle Box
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

                    // Stops Box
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

                    // Date Box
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

                // Large Coral CTA Button: "Start Onboarding ➔"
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
                        showStartTripDialog(tripId, assignmentId, routeName)
                    }
                })
            }

            addView(cardLayout)
        }
    }

    private fun createScheduleCard(item: JSONObject): MaterialCardView {
        val scheduleCode = item.optString("schedule_code", item.optString("code", "Schedule"))
        val routeName = extractRouteName(item)
        val departureTime = formatTime12Hr(item.optString("departure_time", item.optString("start_time", "--:--")))
        val vehicleNumber = item.optJSONObject("vehicle")?.optString("vehicle_number", "Bus") ?: "Bus"

        return MaterialCardView(requireContext()).apply {
            radius = dpToPx(18f)
            cardElevation = dpToPx(2f)
            setCardBackgroundColor(Color.parseColor("#1E293B"))
            strokeColor = Color.parseColor("#334155")
            strokeWidth = 1
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpToPx(10f).toInt() }

            val layout = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dpToPx(16f).toInt(), dpToPx(16f).toInt(), dpToPx(16f).toInt(), dpToPx(16f).toInt())

                addView(TextView(context).apply {
                    text = routeName
                    setTextColor(Color.WHITE)
                    textSize = 15f
                    typeface = Typeface.DEFAULT_BOLD
                })

                addView(TextView(context).apply {
                    text = "$scheduleCode • Bus: $vehicleNumber • Dep: $departureTime"
                    setTextColor(Color.parseColor("#94A3B8"))
                    textSize = 12f
                    setPadding(0, dpToPx(4f).toInt(), 0, 0)
                })

                addView(Button(context).apply {
                    text = "ACCEPT ASSIGNMENT"
                    setTextColor(Color.WHITE)
                    setBackgroundColor(Color.parseColor("#10B981"))
                    isAllCaps = true
                    typeface = Typeface.DEFAULT_BOLD
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dpToPx(10f).toInt() }
                    setOnClickListener { acceptSchedule(item) }
                })
            }
            addView(layout)
        }
    }

    private fun acceptSchedule(item: JSONObject) {
        val scheduleId = item.optString("id", item.optString("schedule_id", ""))
        if (scheduleId.isEmpty()) return

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = BusApiClient.apiService.acceptAssignment(
                    params = mapOf(
                        "schedule_id" to scheduleId,
                        "assignment_date" to item.optString("assignment_date", dateToday())
                    )
                )
                val msg = parseResponseMessage(response)
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                    loadShuttleData()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Unable to accept schedule.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showStartTripDialog(tripId: String, assignmentId: String, routeName: String) {
        android.app.AlertDialog.Builder(requireContext()).apply {
            setTitle("Start Trip?")
            setMessage("Are you ready to depart? This will mark the trip as started.")
            setNegativeButton("CANCEL") { dialog, _ ->
                dialog.dismiss()
            }
            setPositiveButton("CONFIRM") { dialog, _ ->
                dialog.dismiss()
                startTripAndNavigate(tripId, assignmentId, routeName)
            }
        }.show()
    }

    private fun startTripAndNavigate(tripId: String, assignmentId: String, routeName: String) {
        saveActiveTripPref(tripId, assignmentId, routeName)
        if (tripId.isNotEmpty()) {
            viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                try {
                    BusApiClient.apiService.startTripById(tripId = tripId)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                withContext(Dispatchers.Main) {
                    val fragment = TripDetailsFragment.newInstance(tripId, assignmentId)
                    (activity as? BusActivity)?.replaceFragment(fragment)
                }
            }
        } else {
            val fragment = TripDetailsFragment.newInstance(tripId, assignmentId)
            (activity as? BusActivity)?.replaceFragment(fragment)
        }
    }

    private fun saveActiveTripPref(tripId: String, assignmentId: String, routeName: String) {
        requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE).edit()
            .putString("active_trip_id", tripId)
            .putString("assignment_id", assignmentId)
            .putString("active_route_name", routeName)
            .apply()
    }

    private fun parseResponseMessage(response: Response<ResponseBody>): String {
        if (!response.isSuccessful) {
            val body = response.errorBody()?.string() ?: ""
            return try {
                JSONObject(body).optString("message", "Request failed")
            } catch (_: Exception) {
                "Request failed"
            }
        }

        val body = response.body()?.string() ?: ""
        return try {
            JSONObject(body).optString("message", "Success")
        } catch (_: Exception) {
            "Success"
        }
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
