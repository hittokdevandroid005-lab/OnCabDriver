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
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.card.MaterialCardView
import com.oncab.driver.Network.BusApiClient
import com.oncab.driver.databinding.FragmentPassengerListBinding
import com.oncab.driver.ui.main.BusActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class PassengerListFragment : Fragment() {

    private var _binding: FragmentPassengerListBinding? = null
    private val binding get() = _binding!!
    private var tripId: String = ""

    companion object {
        fun newInstance(tripId: String): PassengerListFragment {
            val fragment = PassengerListFragment()
            val args = Bundle().apply {
                putString("trip_id", tripId)
            }
            fragment.arguments = args
            return fragment
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tripId = arguments?.getString("trip_id") ?: ""
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPassengerListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (tripId.isEmpty()) {
            val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
            tripId = prefs.getString("active_trip_id", "") ?: ""
        }

        binding.btnBackToMap.setOnClickListener {
            val fragment = TripDetailsFragment.newInstance(tripId)
            (activity as? BusActivity)?.replaceFragment(fragment)
        }

        binding.btnSearch.setOnClickListener {
            val query = binding.etSearchPassenger.text.toString().trim()
            if (query.isNotEmpty()) {
                searchOrManualVerify(query)
            } else {
                loadPassengerManifest()
            }
        }

        binding.btnScanPass.setOnClickListener {
            val fragment = VerifyPassengerFragment()
            (activity as? BusActivity)?.replaceFragment(fragment)
        }

        loadPassengerManifest()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun loadPassengerManifest() {
        if (tripId.isEmpty()) {
            Toast.makeText(requireContext(), "No active trip ID found", Toast.LENGTH_SHORT).show()
            return
        }

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            var passengers = JSONArray()
            var total = 0
            var boarded = 0
            var pending = 0

            try {
                val response = BusApiClient.apiService.getTripManifest(tripId = tripId)
                if (response.isSuccessful) {
                    val bodyStr = response.body()?.string() ?: "{}"
                    val root = JSONObject(bodyStr)
                    val data = root.optJSONObject("data") ?: root

                    val stats = data.optJSONObject("stats")
                    total = stats?.optInt("total_passengers", 0) ?: 0
                    boarded = stats?.optInt("boarded_passengers", 0) ?: 0
                    pending = stats?.optInt("pending_passengers", total - boarded) ?: 0
                    passengers = data.optJSONArray("passengers") ?: JSONArray()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            if (passengers.length() == 0) {
                try {
                    val tripRes = BusApiClient.apiService.getTripById(tripId = tripId)
                    if (tripRes.isSuccessful) {
                        val bodyStr = tripRes.body()?.string() ?: "{}"
                        val data = JSONObject(bodyStr).optJSONObject("data") ?: JSONObject()
                        val bookings = data.optJSONArray("bookings") ?: JSONArray()

                        passengers = bookings
                        total = bookings.length()
                        for (i in 0 until bookings.length()) {
                            val b = bookings.optJSONObject(i) ?: continue
                            if (b.optString("boarding_status", "").equals("boarded", ignoreCase = true)) {
                                boarded++
                            }
                        }
                        pending = total - boarded
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            val finalTotal = total
            val finalBoarded = boarded
            val finalPending = pending
            val finalPassengers = passengers

            withContext(Dispatchers.Main) {
                binding.tvTotalCount.text = finalTotal.toString()
                binding.tvBoardedCount.text = finalBoarded.toString()
                binding.tvPendingCount.text = finalPending.toString()
                renderPassengers(finalPassengers)
            }
        }
    }

    private fun searchOrManualVerify(query: String) {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = BusApiClient.apiService.manualVerifyBoarding(
                    params = mapOf("trip_id" to tripId, "query" to query)
                )
                val bodyStr = response.body()?.string() ?: response.errorBody()?.string() ?: "{}"
                val root = JSONObject(bodyStr)
                val data = root.optJSONObject("data")

                withContext(Dispatchers.Main) {
                    if (response.isSuccessful && data != null) {
                        val arr = JSONArray().apply { put(data) }
                        renderPassengers(arr)
                    } else {
                        loadPassengerManifestWithSearch(query)
                    }
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    loadPassengerManifestWithSearch(query)
                }
            }
        }
    }

    private fun loadPassengerManifestWithSearch(search: String) {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = BusApiClient.apiService.getTripManifest(tripId = tripId, search = search)
                val bodyStr = response.body()?.string() ?: "{}"
                val root = JSONObject(bodyStr)
                val data = root.optJSONObject("data") ?: root
                val passengers = data.optJSONArray("passengers") ?: JSONArray()

                withContext(Dispatchers.Main) {
                    renderPassengers(passengers)
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "No matching passenger found", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun renderPassengers(passengers: JSONArray) {
        binding.layoutPassengerContainer.removeAllViews()

        if (passengers.length() == 0) {
            val emptyTv = TextView(requireContext()).apply {
                text = "No passengers found for this trip."
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 14f
                setPadding(0, dpToPx(20f).toInt(), 0, 0)
            }
            binding.layoutPassengerContainer.addView(emptyTv)
            return
        }

        for (i in 0 until passengers.length()) {
            val item = passengers.optJSONObject(i) ?: continue
            binding.layoutPassengerContainer.addView(createPassengerCard(item))
        }
    }

    private fun createPassengerCard(item: JSONObject): MaterialCardView {
        val name = item.optString("passenger_name", "Passenger")
        val mobile = item.optString("passenger_mobile_masked", item.optString("passenger_mobile", "---"))
        val rawSeats = item.optJSONArray("seat_numbers")?.let { arr ->
            (0 until arr.length()).joinToString(", ") { arr.optString(it) }
        } ?: item.optString("seat_numbers", "1A")
        val seats = formatSeats(rawSeats)

        val boardingStatus = item.optString("boarding_status", "not_boarded")
        val isBoarded = boardingStatus.equals("boarded", ignoreCase = true)

        val passCode = item.optString("boarding_pass_code", item.optString("booking_reference", ""))
        val pin = item.optString("boarding_pin", "")

        return MaterialCardView(requireContext()).apply {
            radius = dpToPx(16f)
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

                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL

                    addView(TextView(context).apply {
                        text = name
                        setTextColor(Color.WHITE)
                        textSize = 16f
                        typeface = Typeface.DEFAULT_BOLD
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })

                    addView(TextView(context).apply {
                        text = if (isBoarded) "BOARDED" else "PENDING"
                        setTextColor(if (isBoarded) Color.parseColor("#10B981") else Color.parseColor("#F59E0B"))
                        setBackgroundColor(if (isBoarded) Color.parseColor("#062C1B") else Color.parseColor("#2D1500"))
                        setPadding(dpToPx(10f).toInt(), dpToPx(4f).toInt(), dpToPx(10f).toInt(), dpToPx(4f).toInt())
                        textSize = 10f
                        typeface = Typeface.DEFAULT_BOLD
                    })
                })

                addView(TextView(context).apply {
                    text = "Seat: $seats • Mobile: $mobile"
                    setTextColor(Color.parseColor("#94A3B8"))
                    textSize = 13f
                    setPadding(0, dpToPx(4f).toInt(), 0, 0)
                })

                if (passCode.isNotBlank() || pin.isNotBlank()) {
                    addView(TextView(context).apply {
                        text = "Pass: ${passCode.ifEmpty { "N/A" }} | PIN: ${pin.ifEmpty { "N/A" }}"
                        setTextColor(Color.parseColor("#3B82F6"))
                        textSize = 12f
                        typeface = Typeface.DEFAULT_BOLD
                        setPadding(0, dpToPx(4f).toInt(), 0, 0)
                    })
                }
            }

            addView(layout)
        }
    }

    private fun formatSeats(seatStr: String?): String {
        if (seatStr.isNullOrBlank() || seatStr.equals("null", ignoreCase = true)) return "1A"
        return seatStr.replace("[", "")
            .replace("]", "")
            .replace("\"", "")
            .replace("\\", "")
            .trim()
    }

    private fun dpToPx(value: Float): Float {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)
    }
}
