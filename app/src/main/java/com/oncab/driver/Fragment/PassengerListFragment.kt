package com.oncab.driver.Fragment

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.util.Log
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
import com.oncab.driver.R
import com.oncab.driver.databinding.FragmentPassengerListBinding
import com.oncab.driver.ui.main.BusActivity
import com.oncab.driver.TTSManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class PassengerListFragment : Fragment() {

    private var _binding: FragmentPassengerListBinding? = null
    private val binding get() = _binding!!
    private var tripId: String = ""
    private var stopId: String = ""
    private var lastPassengerCount: Int = 0
    private var ttsManager: TTSManager? = null

    companion object {
        fun newInstance(tripId: String, stopId: String = ""): PassengerListFragment {
            val fragment = PassengerListFragment()
            val args = Bundle().apply {
                putString("trip_id", tripId)
                putString("stop_id", stopId)
            }
            fragment.arguments = args
            return fragment
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tripId = arguments?.getString("trip_id") ?: ""
        val sId = arguments?.getString("stop_id") ?: ""
        if (!sId.isNullOrBlank()) {
            stopId = sId
        }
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

        ttsManager = TTSManager(requireContext())
        val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
        val langPref = prefs.getString("tts_lang", "en") ?: "en"
        ttsManager?.setLanguage(langPref)

        if (tripId.isEmpty()) {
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

        loadPassengerManifest()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
        try { ttsManager?.stop() } catch (_: Exception) {}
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
                if (!stopId.isNullOrBlank()) {
                    val response = BusApiClient.apiService.getStopPassengers(tripId = tripId, stopId = stopId)
                    if (response.isSuccessful) {
                        val bodyStr = response.body()?.string() ?: "{}"
                        val root = JSONObject(bodyStr)
                        val data = root.optJSONObject("data") ?: root

                        val summary = data.optJSONObject("summary") ?: data.optJSONObject("stats")
                        total = summary?.optInt("total", summary?.optInt("total_passengers", 0) ?: 0) ?: 0
                        boarded = summary?.optInt("boarded", summary?.optInt("boarded_passengers", 0) ?: 0) ?: 0
                        pending = summary?.optInt("pending", 0) ?: (total - boarded)

                        passengers = data.optJSONArray("passengers") ?: JSONArray()
                    }
                } else {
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

            // Cross-reference with getTripById to merge exact unmasked mobile numbers
            try {
                val tripRes = BusApiClient.apiService.getTripById(tripId = tripId)
                if (tripRes.isSuccessful) {
                    val tripBody = tripRes.body()?.string() ?: "{}"
                    val tripData = JSONObject(tripBody).optJSONObject("data") ?: JSONObject(tripBody)
                    val bookings = tripData.optJSONArray("bookings") ?: JSONArray()

                    val unmaskedMap = HashMap<String, String>()
                    for (i in 0 until bookings.length()) {
                        val b = bookings.optJSONObject(i) ?: continue
                        val bRef = b.optString("booking_reference", b.optString("id", ""))
                        val mobileNum = extractUnmaskedMobile(b)
                        if (bRef.isNotBlank() && mobileNum.isNotBlank() && !mobileNum.contains("X", ignoreCase = true)) {
                            unmaskedMap[bRef] = mobileNum
                        }
                    }

                    for (i in 0 until passengers.length()) {
                        val p = passengers.optJSONObject(i) ?: continue
                        val pRef = p.optString("booking_reference", p.optString("id", ""))
                        if (unmaskedMap.containsKey(pRef)) {
                            p.put("passenger_mobile", unmaskedMap[pRef])
                            p.put("unmasked_mobile", unmaskedMap[pRef])
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            val finalTotal = total
            val finalBoarded = boarded
            val finalPending = pending
            val finalPassengers = passengers

            withContext(Dispatchers.Main) {
                binding.tvTotalCount.text = finalTotal.toString()
                binding.tvBoardedCount.text = finalBoarded.toString()
                binding.tvPendingCount.text = finalPending.toString()

                if (finalPassengers.length() > lastPassengerCount && lastPassengerCount != 0) {
                    val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
                    val lang = prefs.getString("tts_lang", "en") ?: "en"
                    ttsManager?.setLanguage(lang)
                    val msg = when (lang.lowercase()) {
                        "hi", "hi-in" -> "नया बुकिंग आया।"
                        "bn", "bn-in", "bn-bd" -> "নতুন বুকিং এসেছে।"
                        else -> "New booking received."
                    }
                    ttsManager?.speak(msg)
                }

                lastPassengerCount = finalPassengers.length()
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

        Log.d("MANIFEST", "Rendering ${passengers.length()} passengers: $passengers")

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
            Log.d("MANIFEST_ITEM", item.toString())
            binding.layoutPassengerContainer.addView(createPassengerCard(item))
        }
    }

    private fun createPassengerCard(item: JSONObject): MaterialCardView {
        var name = item.optString("passenger_name", "").ifEmpty {
            item.optString("name", "")
        }.ifEmpty {
            item.optString("passenger_full_name", "")
        }.ifEmpty {
            item.optString("customer_name", "")
        }.ifEmpty {
            item.optString("booking_reference", "Passenger")
        }

        val unmaskedMobile = extractUnmaskedMobile(item)
        val mobileToDisplay = if (unmaskedMobile.isNotBlank() && !unmaskedMobile.contains("X", ignoreCase = true)) {
            unmaskedMobile
        } else {
            val raw = item.optString("passenger_mobile", item.optString("mobile", item.optString("contact_number", "")))
            if (raw.isNotBlank() && !raw.contains("X", ignoreCase = true)) raw else raw.replace("X", "").replace("x", "")
        }

        val rawSeats = when {
            item.has("seat_numbers") -> {
                val arr = item.optJSONArray("seat_numbers")
                if (arr != null) {
                    (0 until arr.length()).joinToString(", ") { arr.optString(it) }
                } else {
                    val s = item.optString("seat_numbers", "")
                    if (s.trim().startsWith("[")) {
                        try {
                            val parsed = org.json.JSONArray(s)
                            (0 until parsed.length()).joinToString(", ") { parsed.optString(it) }
                        } catch (e: Exception) {
                            s
                        }
                    } else s.ifEmpty { item.optString("seats", "1A") }
                }
            }
            else -> item.optString("seats", "1A")
        }
        val seats = formatSeats(rawSeats)

        val boardingStatus = item.optString("boarding_status", "not_boarded")
        val isBoarded = boardingStatus.equals("boarded", ignoreCase = true)

        val bookingRef = item.optString("booking_reference", "")
        val originStop = item.optString("origin_stop", "")
        val destinationStop = item.optString("destination_stop", "")

        return MaterialCardView(requireContext()).apply {
            radius = dpToPx(12f)
            cardElevation = dpToPx(6f)
            setCardBackgroundColor(Color.parseColor("#0B1220"))
            strokeColor = Color.parseColor("#264153")
            strokeWidth = dpToPx(1f).toInt()
            minimumHeight = dpToPx(80f).toInt()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpToPx(12f).toInt() }

            val layout = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dpToPx(16f).toInt(), dpToPx(12f).toInt(), dpToPx(16f).toInt(), dpToPx(12f).toInt())

                val originStopName = parseStopName(item, "origin_stop").ifEmpty {
                    item.optString("pickup_stop", item.optString("source_stop", ""))
                }
                val destinationStopName = parseStopName(item, "destination_stop").ifEmpty {
                    item.optString("drop_stop", "")
                }

                // 1. TOP HIGHLIGHTED PICKUP ROUTE HEADER (Above Passenger Name)
                if (originStopName.isNotBlank()) {
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, 0, 0, dpToPx(4f).toInt())

                        addView(TextView(context).apply {
                            text = "🟢 PICKUP: "
                            setTextColor(Color.parseColor("#94A3B8"))
                            textSize = 11f
                            typeface = Typeface.DEFAULT_BOLD
                        })

                        addView(TextView(context).apply {
                            text = originStopName
                            setTextColor(Color.parseColor("#FFFAFA"))
                            textSize = 16f
                            typeface = Typeface.DEFAULT_BOLD
                        })
                    })
                }

                // 2. PASSENGER NAME & BOARDING STATUS ROW
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL

                    addView(TextView(context).apply {
                        text = name
                        setTextColor(Color.WHITE)
                        textSize = 18f
                        typeface = Typeface.DEFAULT_BOLD
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        maxLines = 2
                    })

                    addView(TextView(context).apply {
                        val statusText = when (boardingStatus.lowercase()) {
                            "boarded" -> "BOARDED"
                            "no_show", "no-show" -> "NO-SHOW"
                            else -> "PENDING"
                        }
                        text = statusText
                        val statusColor = when (boardingStatus.lowercase()) {
                            "boarded" -> Color.parseColor("#10B981")
                            "no_show", "no-show" -> Color.parseColor("#EF4444")
                            else -> Color.parseColor("#F59E0B")
                        }
                        setTextColor(statusColor)
                        setBackgroundColor(Color.TRANSPARENT)
                        setPadding(dpToPx(8f).toInt(), dpToPx(4f).toInt(), dpToPx(8f).toInt(), dpToPx(4f).toInt())
                        textSize = 11f
                        typeface = Typeface.DEFAULT_BOLD
                    })
                })

                // Seat and mobile row with dynamic call icon
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dpToPx(6f).toInt(), 0, 0)

                    addView(TextView(context).apply {
                        text = "Seat: $seats"
                        setTextColor(Color.parseColor("#94A3B8"))
                        textSize = 13f
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })

                    addView(TextView(context).apply {
                        text = mobileToDisplay
                        setTextColor(Color.parseColor("#94A3B8"))
                        textSize = 13f
                        setPadding(dpToPx(8f).toInt(), 0, 0, 0)
                    })

                    // Red Circle Call FAB: visible when passenger mobile number is available
                    val callContainer = android.widget.FrameLayout(context).apply {
                        val s = dpToPx(34f).toInt()
                        layoutParams = LinearLayout.LayoutParams(s, s).apply {
                            leftMargin = dpToPx(10f).toInt()
                        }
                        background = android.graphics.drawable.GradientDrawable().apply {
                            shape = android.graphics.drawable.GradientDrawable.OVAL
                            setColor(Color.parseColor("#EF4444"))
                        }
                        setOnClickListener {
                            val numberToDial = unmaskedMobile.ifEmpty { extractUnmaskedMobile(item) }
                            val cleanNum = numberToDial.replace("[^0-9+]".toRegex(), "")
                            if (cleanNum.isNotBlank()) {
                                try {
                                    val uri = android.net.Uri.parse("tel:$cleanNum")
                                    val intent = android.content.Intent(android.content.Intent.ACTION_DIAL, uri)
                                    context.startActivity(intent)
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Cannot start call", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                Toast.makeText(context, "No phone number available to call", Toast.LENGTH_SHORT).show()
                            }
                        }

                        val iconView = android.widget.ImageView(context).apply {
                            setImageResource(R.drawable.call)
                            setColorFilter(Color.WHITE)
                            val iconSize = dpToPx(18f).toInt()
                            layoutParams = android.widget.FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)
                        }
                        addView(iconView)
                    }
                    addView(callContainer)
                })

                // Show From (Pickup) and To (Drop) with "From" highlighted in bright green (#10B981)
                if (originStopName.isNotBlank() || destinationStopName.isNotBlank()) {
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dpToPx(6f).toInt(), 0, 0)

                        addView(TextView(context).apply {
                            text = "From: "
                            setTextColor(Color.parseColor("#94A3B8"))
                            textSize = 12f
                        })

                        addView(TextView(context).apply {
                            text = originStopName.ifEmpty { "Source Stoppage" }
                            setTextColor(Color.parseColor("#10B981"))
                            textSize = 10f
                            typeface = Typeface.DEFAULT_BOLD
                        })

                        if (destinationStopName.isNotBlank()) {
                            addView(TextView(context).apply {
                                text = "  •  To: "
                                setTextColor(Color.parseColor("#94A3B8"))
                                textSize = 12f
                            })

                            addView(TextView(context).apply {
                                text = destinationStopName
                                setTextColor(Color.parseColor("#EF4444"))
                                textSize = 10f
                                typeface = Typeface.DEFAULT_BOLD
                            })
                        }
                    })
                }

                // show booking reference for easier support
                if (bookingRef.isNotBlank()) {
                    addView(TextView(context).apply {
                        text = "Ref: ${bookingRef}"
                        setTextColor(Color.parseColor("#64748B"))
                        textSize = 11f
                        setPadding(0, dpToPx(4f).toInt(), 0, 0)
                    })
                }

                // Add quick action: Mark No-Show for pending passengers
                if (!isBoarded) {
                    val bookingIdVal = item.optString("booking_id", item.optString("id", ""))
                    val noShowBtn = com.google.android.material.button.MaterialButton(context).apply {
                        text = "MARK NO-SHOW"
                        setTextColor(Color.WHITE)
                        setBackgroundColor(Color.parseColor("#EF4444"))
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                            topMargin = dpToPx(10f).toInt()
                        }
                        setOnClickListener {
                            if (bookingIdVal.isNotBlank()) {
                                markNoShowForBooking(bookingIdVal, item.optString("booking_reference", ""))
                            } else {
                                Toast.makeText(requireContext(), "Booking id not available", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    addView(noShowBtn)
                }
            }

            addView(layout)
        }
    }

    private fun markNoShowForBooking(bookingId: String, bookingRef: String = "") {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val params = mutableMapOf<String, String>()
                params["booking_id"] = bookingId
                if (!stopId.isNullOrBlank()) params["stop_id"] = stopId
                params["reason"] = "Passenger did not arrive at stop"

                val response = try {
                    val sId = if (stopId.isNullOrBlank()) "0" else stopId
                    BusApiClient.apiService.markNoShow(tripId = tripId, stopId = sId, params = params)
                } catch (e: Exception) {
                    null
                }

                withContext(Dispatchers.Main) {
                    if (response != null && response.isSuccessful) {
                        Toast.makeText(requireContext(), "Passenger marked as no-show", Toast.LENGTH_SHORT).show()
                        val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
                        val lang = prefs.getString("tts_lang", "en") ?: "en"
                        ttsManager?.setLanguage(lang)
                        val msg = when (lang.lowercase()) {
                            "hi", "hi-in" -> "यात्री को नॉन-शो के रूप में चिह्नित कर दिया गया।"
                            "bn", "bn-in", "bn-bd" -> "যাত্রীকে অনুপস্থিত হিসেবে চিহ্নিত করা হয়েছে।"
                            else -> "Passenger marked as no-show."
                        }
                        ttsManager?.speak(msg)
                        loadPassengerManifest()
                    } else {
                        Toast.makeText(requireContext(), "Failed to mark no-show", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Network error", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun extractUnmaskedMobile(item: JSONObject): String {
        val keys = listOf(
            "passenger_mobile", "customer_mobile", "mobile", "contact_number",
            "phone", "customer_phone", "user_mobile", "booking_mobile"
        )
        for (k in keys) {
            val valStr = item.optString(k, "").trim()
            if (valStr.isNotBlank() && !valStr.contains("X", ignoreCase = true) && valStr.replace("[^0-9]".toRegex(), "").length >= 10) {
                return valStr
            }
        }

        val nestedKeys = listOf("user", "customer", "passenger", "booking")
        for (nk in nestedKeys) {
            val obj = item.optJSONObject(nk) ?: continue
            for (k in listOf("mobile", "phone", "contact_number", "customer_mobile")) {
                val valStr = obj.optString(k, "").trim()
                if (valStr.isNotBlank() && !valStr.contains("X", ignoreCase = true) && valStr.replace("[^0-9]".toRegex(), "").length >= 10) {
                    return valStr
                }
            }
        }

        val raw = item.optString("passenger_mobile", "").ifEmpty {
            item.optString("mobile", "").ifEmpty {
                item.optString("contact_number", "")
            }
        }
        return if (raw.isNotBlank()) raw else item.optString("passenger_mobile_masked", "")
    }

    private fun parseStopName(item: JSONObject, key: String): String {
        val opt = item.opt(key) ?: return ""
        if (opt is JSONObject) {
            return opt.optString("stop_name", opt.optString("name", ""))
        }
        val str = opt.toString().trim()
        if (str.startsWith("{")) {
            try {
                val json = JSONObject(str)
                return json.optString("stop_name", json.optString("name", ""))
            } catch (_: Exception) {}
        }
        return str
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
