package com.oncab.driver.Fragment

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.Location
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.*
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.*
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeResult
import com.journeyapps.barcodescanner.camera.CameraSettings
import com.oncab.driver.Network.BusApiClient
import com.oncab.driver.R
import com.oncab.driver.databinding.FragmentTripDetailsBinding
import com.oncab.driver.directionhelpers.FetchURL
import com.oncab.driver.directionhelpers.TaskLoadedCallback
import com.oncab.driver.ui.main.BusActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class TripDetailsFragment : Fragment(), OnMapReadyCallback, TaskLoadedCallback {

    private var _binding: FragmentTripDetailsBinding? = null
    private val binding get() = _binding!!

    private var googleMap: GoogleMap? = null
    private var busMarker: Marker? = null
    private var busGeofenceCircle: Circle? = null

    private var currentRoutePolyline: Polyline? = null
    private var fusedLocationClient: FusedLocationProviderClient? = null

    private var tts: TextToSpeech? = null
    private var ttsManager: com.oncab.driver.TTSManager? = null
    private var tripId: String = ""
    private var assignmentId: String = ""
    private var currentStatus: String = "Scheduled"
    private var activeBookingId: String = ""
    private var loadedTripData: JSONObject? = null
    private var isVoiceEnabled = false

    private var stopList = ArrayList<JSONObject>()
    private var passengerList = ArrayList<JSONObject>()
    private var currentStopIndex = 0
    private var isScanningActive = false
    private var isUsingFrontCamera = false
    private var stopActionsDialog: android.app.AlertDialog? = null
    private var autoArriveTriggeredStopIndex = -1
    private var lastBookedCount: Int = -1
    private var lastSpokenStopName: String = ""
    private var tripRefreshHandler: android.os.Handler? = null
    private var tripRefreshRunnable: Runnable? = null

    companion object {
        fun newInstance(tripId: String, assignmentId: String = ""): TripDetailsFragment {
            val fragment = TripDetailsFragment()
            val args = Bundle().apply {
                putString("trip_id", tripId)
                putString("assignment_id", assignmentId)
            }
            fragment.arguments = args
            return fragment
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tripId = arguments?.getString("trip_id") ?: ""
        assignmentId = arguments?.getString("assignment_id") ?: ""
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())
        initTts()
        ttsManager = com.oncab.driver.TTSManager(requireContext())
        try {
            val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
            val lang = prefs.getString("tts_lang", "en") ?: "en"
            ttsManager?.setLanguage(lang)
        } catch (_: Exception) {}
    }

    private val stopActionsReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: android.content.Intent?) {
            if (intent?.action == "com.oncab.driver.ACTION_OPEN_STOP_ACTIONS") {
                showStopActions()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        try {
            androidx.core.content.ContextCompat.registerReceiver(
                requireContext(),
                stopActionsReceiver,
                android.content.IntentFilter("com.oncab.driver.ACTION_OPEN_STOP_ACTIONS"),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (_: Exception) {}
    }

    override fun onStop() {
        super.onStop()
        try {
            requireContext().unregisterReceiver(stopActionsReceiver)
        } catch (_: Exception) {}
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentTripDetailsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (tripId.isEmpty()) {
            val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
            tripId = prefs.getString("active_trip_id", "") ?: ""
            assignmentId = prefs.getString("assignment_id", "") ?: ""
        }

        val mapFragment = childFragmentManager.findFragmentById(R.id.mapFragment) as? SupportMapFragment
        mapFragment?.getMapAsync(this)

        binding.btnBack.setOnClickListener {
            (activity as? BusActivity)?.replaceFragment(BusHomeFragment())
        }

        binding.btnManifestList.setOnClickListener {
            val fragment = PassengerListFragment.newInstance(tripId)
            (activity as? BusActivity)?.replaceFragment(fragment)
        }

        binding.btnOpenManifest.setOnClickListener {
            val fragment = PassengerListFragment.newInstance(tripId)
            (activity as? BusActivity)?.replaceFragment(fragment)
        }

        binding.btnConfirmRiderPin.setOnClickListener {
            val pin = binding.etRiderPinInput.text?.toString()?.trim() ?: ""
            if (pin.length < 4) {
                Toast.makeText(requireContext(), "Please enter a valid 4-digit PIN", Toast.LENGTH_SHORT).show()
            } else {
                confirmRiderPin(pin)
            }
        }

        binding.btnToggleEmbeddedScanner.setOnClickListener {
            toggleEmbeddedScanner()
        }

        binding.btnCloseEmbeddedScanner.setOnClickListener {
            hideEmbeddedScanner()
        }

        binding.btnSwitchEmbeddedCamera.setOnClickListener {
            isUsingFrontCamera = !isUsingFrontCamera
            showEmbeddedScanner()
            val label = if (isUsingFrontCamera) "Front Camera" else "Back Camera"
            Toast.makeText(requireContext(), "Camera switched to $label", Toast.LENGTH_SHORT).show()
        }

        binding.btnDismissConfirmed.setOnClickListener {
            binding.cardBoardingConfirmedOverlay.visibility = View.GONE
        }

        binding.btnRecenterLocation.setOnClickListener {
            recenterMapToBus()
        }

        binding.btnPrevStop.setOnClickListener {
            if (stopList.isNotEmpty()) {
                currentStopIndex = if (currentStopIndex > 0) currentStopIndex - 1 else stopList.size - 1
                updateNavStopUI()
            }
        }

        binding.btnNextStop.setOnClickListener {
            if (stopList.isNotEmpty()) {
                currentStopIndex = (currentStopIndex + 1) % stopList.size
                updateNavStopUI()
            }
        }

        binding.stoppage.setOnClickListener {
            showStopActions()
        }

        binding.tvNavStopName.setOnClickListener {
            showStopActions()
        }

        binding.tvNavStopPickups.setOnClickListener {
            showStopActions()
        }



        binding.btnStartTrip.setOnClickListener {
            if (currentStatus.equals("Active", ignoreCase = true) || currentStatus.equals("Started", ignoreCase = true)) {
                completeTrip()
            } else {
                val (isBefore, reportingTime) = isBeforeReportingTime(loadedTripData)
                if (isBefore) {
                    val displayTime = if (reportingTime.isNotBlank()) reportingTime else "reporting time"
                    val msg = "Cannot start trip before reporting time ($displayTime)"
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show()
                    speak("Cannot start trip before reporting time.", force = true)
                } else {
                    startTrip()
                }
            }
        }

        loadTripDetails()
        startLiveBusLocationTracking()
        startTripDetailsPolling()
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        googleMap?.uiSettings?.isZoomControlsEnabled = false
        googleMap?.uiSettings?.isMyLocationButtonEnabled = false
        plotMapRoute()
    }

    private fun initTts() {
        val prefs = try { requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE) } catch (_: Exception) { null }
        val langPref = prefs?.getString("tts_lang", "en") ?: "en"
        val locale = when (langPref.lowercase()) {
            "hi", "hi-in" -> Locale("hi", "IN")
            "bn", "bn-in", "bn-bd" -> Locale("bn", "IN")
            else -> Locale.US
        }

        tts = TextToSpeech(requireContext()) { status ->
            if (status == TextToSpeech.SUCCESS) {
                try { tts?.language = locale } catch (_: Exception) { tts?.language = Locale.US }
            }
        }
    }

    private fun speak(text: String, force: Boolean = false) {
        if (text.isBlank()) return
        if (!isVoiceEnabled && !force) return
        try {
            if (ttsManager != null) {
                ttsManager?.speak(text)
            } else {
                tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "tts_shuttle")
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun toggleEmbeddedScanner() {
        if (binding.cardEmbeddedScannerWindow.visibility == View.VISIBLE) {
            hideEmbeddedScanner()
        } else {
            showEmbeddedScanner()
        }
    }

    private fun resolveEmbeddedScannerCameraId(): Int {
        val manager = requireContext().getSystemService(CameraManager::class.java) ?: return 0
        val targetFacing = if (isUsingFrontCamera) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK

        try {
            for (cameraId in manager.cameraIdList) {
                val characteristics = manager.getCameraCharacteristics(cameraId)
                if (characteristics.get(CameraCharacteristics.LENS_FACING) == targetFacing) {
                    return cameraId.toIntOrNull() ?: 0
                }
            }
        } catch (_: Exception) {}

        return if (isUsingFrontCamera) 1 else 0
    }

    private val CAMERA_REQ_CODE = 789

    private fun showEmbeddedScanner() {
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), CAMERA_REQ_CODE)
            return
        }

        binding.btnToggleEmbeddedScanner.visibility = View.INVISIBLE
        binding.embeddedBarcodeScanner.pause()
        val cameraSettings = CameraSettings()
        cameraSettings.requestedCameraId = resolveEmbeddedScannerCameraId()
        binding.embeddedBarcodeScanner.cameraSettings = cameraSettings

        binding.cardEmbeddedScannerWindow.visibility = View.VISIBLE
        binding.embeddedBarcodeScanner.decodeContinuous(object : BarcodeCallback {
            override fun barcodeResult(result: BarcodeResult?) {
                val code = result?.text ?: return
                if (isScanningActive) {
                    return
                }

                isScanningActive = true
                try { Toast.makeText(requireContext(), "Scanned: $code", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
                try {
                    binding.embeddedBarcodeScanner.pause()
                } catch (_: Exception) {}

                handleScannedQrCode(code)
            }
        })
        binding.embeddedBarcodeScanner.resume()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == CAMERA_REQ_CODE) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                showEmbeddedScanner()
            } else {
                Toast.makeText(requireContext(), "Camera permission is required to scan boarding passes.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun hideEmbeddedScanner() {
        binding.embeddedBarcodeScanner.pause()
        binding.cardEmbeddedScannerWindow.visibility = View.GONE
        binding.btnToggleEmbeddedScanner.visibility = View.VISIBLE
        isScanningActive = false
    }

    private fun handleScannedQrCode(code: String) {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val params = mutableMapOf<String, String>(
                    "boarding_pass_code" to code,
                    "code" to code
                )
                if (tripId.isNotEmpty()) params["trip_id"] = tripId
                if (assignmentId.isNotEmpty()) params["assignment_id"] = assignmentId

                val response = BusApiClient.apiService.scanBoardingPass(params = params)
                val bodyStr = response.body()?.string() ?: response.errorBody()?.string() ?: "{}"

                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        val json = JSONObject(bodyStr)
                        val data = json.optJSONObject("data")
                        val passengerName = data?.optString("passenger_name", "Passenger") ?: "Passenger"
                        val seatsCount = data?.optJSONArray("seat_numbers")?.length() ?: 1

                        showBoardingConfirmedPopup(passengerName, seatsCount)
                        speak("Boarding confirmed for $passengerName", force = true)
                    } else {
                        val msg = try { JSONObject(bodyStr).optString("message", "Invalid Ticket") } catch (_: Exception) { "Invalid Ticket" }
                        Toast.makeText(requireContext(), "❌ $msg", Toast.LENGTH_LONG).show()
                        speak(msg, force = true)
                    }

                    isScanningActive = false
                    try {
                        if (binding.cardEmbeddedScannerWindow.visibility == View.VISIBLE) {
                            binding.embeddedBarcodeScanner.resume()
                        }
                    } catch (_: Exception) {}
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Network error scanning ticket", Toast.LENGTH_SHORT).show()
                    isScanningActive = false
                    try {
                        if (binding.cardEmbeddedScannerWindow.visibility == View.VISIBLE) {
                            binding.embeddedBarcodeScanner.resume()
                        }
                    } catch (_: Exception) {}
                }
            }
        }
    }

    private fun showBoardingConfirmedPopup(passengerName: String, seatsCount: Int) {
        binding.tvConfirmedRiderName.text = passengerName
        binding.tvConfirmedSeatsCount.text = seatsCount.toString()
        binding.cardBoardingConfirmedOverlay.visibility = View.VISIBLE
    }

    private fun startLiveBusLocationTracking() {
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return
        }

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 4000)
            .setMinUpdateIntervalMillis(2000)
            .build()

        fusedLocationClient?.requestLocationUpdates(request, object : LocationCallback() {
            override fun onLocationResult(res: LocationResult) {
                val loc = res.lastLocation ?: return
                updateBusLocationOnMap(loc)
            }
        }, requireActivity().mainLooper)
    }

    private fun updateBusLocationOnMap(location: Location) {
        val map = googleMap ?: return
        val pos = LatLng(location.latitude, location.longitude)

        if (busMarker == null) {
            busMarker = map.addMarker(
                MarkerOptions()
                    .position(pos)
                    .title("Shuttle Bus")
                    .icon(getSmallBusMarkerDescriptor())
                    .anchor(0.5f, 0.5f)
            )
        } else {
            busMarker?.position = pos
            if (location.hasBearing() && location.bearing != 0f) {
                busMarker?.rotation = location.bearing
            }
        }

        if (busGeofenceCircle == null) {
            busGeofenceCircle = map.addCircle(
                CircleOptions()
                    .center(pos)
                    .radius(250.0)
                    .strokeColor(Color.argb(128, 239, 68, 68))
                    .fillColor(Color.argb(32, 239, 68, 68))
                    .strokeWidth(2f)
            )
        } else {
            busGeofenceCircle?.center = pos
        }

        // Camera Follow & Navigation Zoom when Trip is Active/Started
        if (currentStatus.equals("Active", ignoreCase = true) || currentStatus.equals("Started", ignoreCase = true)) {
            val cameraPosition = CameraPosition.Builder()
                .target(pos)
                .zoom(16.5f)
                .bearing(if (location.hasBearing()) location.bearing else 0f)
                .tilt(25f)
                .build()
            map.animateCamera(CameraUpdateFactory.newCameraPosition(cameraPosition))
        }

        // Proximity Stop Actions Pop-up & Automatic GPS-based Stoppage Transition
        if (stopList.isNotEmpty()) {
            var closestStopIndex = currentStopIndex
            var minDistance = Float.MAX_VALUE

            for (i in currentStopIndex until stopList.size) {
                val s = stopList[i]
                val sLat = s.optDouble("latitude", 0.0)
                val sLng = s.optDouble("longitude", 0.0)

                if (sLat != 0.0 && sLng != 0.0) {
                    val sLoc = Location("").apply {
                        latitude = sLat
                        longitude = sLng
                    }
                    val dist = location.distanceTo(sLoc)
                    if (dist < minDistance) {
                        minDistance = dist
                        closestStopIndex = i
                    }
                }
            }

            // 1. Proximity Trigger: Arriving near an upcoming stoppage (within 200m)
            if (minDistance <= 200f) {
                if (closestStopIndex != currentStopIndex) {
                    currentStopIndex = closestStopIndex
                    updateNavStopUI() // Auto-updates tvNavStopName, tvCurrentStopName, tvNextStopName!
                }
                if (autoArriveTriggeredStopIndex != currentStopIndex) {
                    autoArriveTriggeredStopIndex = currentStopIndex
                    val stopName = stopList[currentStopIndex].optString("stop_name", "Current Stoppage")
                    speak("Arriving near $stopName", force = true)
                    showStopActions()
                }
            }

            // 2. Departure Auto-Switch: Moving past current stoppage (> 300m away after arrival)
            val currStop = stopList.getOrNull(currentStopIndex)
            val currLat = currStop?.optDouble("latitude", 0.0) ?: 0.0
            val currLng = currStop?.optDouble("longitude", 0.0) ?: 0.0
            if (currLat != 0.0 && currLng != 0.0) {
                val currLoc = Location("").apply {
                    latitude = currLat
                    longitude = currLng
                }
                val distFromCurr = location.distanceTo(currLoc)
                if (distFromCurr > 300f && autoArriveTriggeredStopIndex == currentStopIndex && currentStopIndex + 1 < stopList.size) {
                    currentStopIndex++
                    autoArriveTriggeredStopIndex = -1
                    updateNavStopUI() // Auto-updates tvNavStopName, tvCurrentStopName, tvNextStopName!
                    val nextStopName = stopList[currentStopIndex].optString("stop_name", "Next Stoppage")
                    speak("Next stoppage: $nextStopName", force = true)
                }
            }
        }
    }

    private fun recenterMapToBus() {
        val pos = busMarker?.position
        if (pos != null) {
            googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(pos, 15f))
        } else if (stopList.isNotEmpty()) {
            val first = stopList[0]
            val p = LatLng(first.optDouble("latitude", 22.5726), first.optDouble("longitude", 88.4331))
            googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(p, 14f))
        }
    }

    private fun getSmallBusMarkerDescriptor(): BitmapDescriptor {
        return try {
            val drawable = androidx.core.content.ContextCompat.getDrawable(requireContext(), R.drawable.device)
                ?: androidx.core.content.ContextCompat.getDrawable(requireContext(), R.drawable.device)
            if (drawable != null) {
                val size = dpToPx(36f).toInt()
                val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bitmap)
                drawable.setBounds(0, 0, canvas.width, canvas.height)
                drawable.draw(canvas)
                BitmapDescriptorFactory.fromBitmap(bitmap)
            } else {
                BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED)
            }
        } catch (_: Exception) {
            BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED)
        }
    }

    private fun loadTripDetails() {
        if (tripId.isEmpty()) {
            loadAssignedTripsFallback()
            return
        }

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                var tripJson = JSONObject()
                var manifestJson = JSONObject()

                try {
                    val tripRes = BusApiClient.apiService.getTripById(tripId = tripId)
                    val tripBody = tripRes.body()?.string() ?: "{}"
                    tripJson = JSONObject(tripBody).optJSONObject("data") ?: JSONObject(tripBody)
                } catch (e: Exception) {
                    e.printStackTrace()
                }

                try {
                    val manifestRes = BusApiClient.apiService.getTripManifest(tripId = tripId)
                    if (manifestRes.isSuccessful) {
                        val manifestBody = manifestRes.body()?.string() ?: "{}"
                        manifestJson = JSONObject(manifestBody).optJSONObject("data") ?: JSONObject(manifestBody)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }

                // Only fallback to getBusRoutes if trip's route object has no stops array
                val existingStops = tripJson.optJSONObject("route")?.optJSONArray("stops")
                if (existingStops == null || existingStops.length() == 0) {
                    try {
                        val routeRes = BusApiClient.apiService.getBusRoutes()
                        if (routeRes.isSuccessful) {
                            val routeBody = routeRes.body()?.string() ?: "{}"
                            val routesArray = JSONObject(routeBody).optJSONArray("data") ?: JSONArray()
                            val targetRouteId = tripJson.optJSONObject("route")?.optString("id")
                                ?: tripJson.optString("route_id", "")

                            for (i in 0 until routesArray.length()) {
                                val r = routesArray.optJSONObject(i) ?: continue
                                val rId = r.optString("id", "")
                                if (rId.isNotEmpty() && rId == targetRouteId) {
                                    val stops = r.optJSONArray("stops")
                                    if (stops != null && stops.length() > 0) {
                                        if (!tripJson.has("route")) {
                                            tripJson.put("route", r)
                                        } else {
                                            tripJson.optJSONObject("route")?.put("stops", stops)
                                        }
                                        break
                                    }
                                }
                            }
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }

                withContext(Dispatchers.Main) {
                    renderTripData(tripJson, manifestJson)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    loadAssignedTripsFallback()
                }
            }
        }
    }

    private fun loadAssignedTripsFallback() {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = BusApiClient.apiService.getAssignedTrips()
                val bodyStr = response.body()?.string() ?: "{}"
                val root = JSONObject(bodyStr)
                val array = root.optJSONArray("data") ?: JSONArray()

                if (array.length() > 0) {
                    val firstTrip = array.getJSONObject(0)
                    tripId = firstTrip.optString("trip_id", firstTrip.optString("id", ""))
                    withContext(Dispatchers.Main) {
                        renderTripData(firstTrip, JSONObject())
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        binding.tvRouteName.text = "No Active Trip Assigned"
                        binding.tvPassengerStats.text = "0 / 0 Seats Filled"
                        binding.btnStartTrip.visibility = View.GONE
                    }
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    binding.tvRouteName.text = "Unable to load trip details"
                }
            }
        }
    }

    private fun renderTripData(trip: JSONObject, manifest: JSONObject) {
        loadedTripData = trip
        val routeObj = trip.optJSONObject("route")
        val routeName = routeObj?.optString("route_name")
            ?: trip.optString("route_name", "")
            .ifEmpty {
                val origin = trip.optString("source_city", trip.optString("origin_city", ""))
                val dest = trip.optString("destination_city", "")
                if (origin.isNotBlank() && dest.isNotBlank()) "$origin ➔ $dest" else dest
            }
        binding.tvRouteName.text = if (routeName.isNotBlank() && !routeName.equals("null", ignoreCase = true)) routeName else "Garia - Sector V"

        val scheduleCode = trip.optString("schedule_code", "TXDJP$tripId")
        binding.tvTripIdPill.text = "ID: $scheduleCode"

        val vehicleObj = trip.optJSONObject("vehicle")
        val busTypeRaw = vehicleObj?.optJSONObject("bus_type")?.optString("name")
            ?: vehicleObj?.optString("bus_type")
            ?: "AC Shuttle"

        binding.tvDepartureTime.text = formatTime12Hr(trip.optString("departure_time", "06:30:00"))

        var boarded = 0
        var total = 0

        passengerList.clear()
        val bookings = trip.optJSONArray("bookings")
        if (bookings != null && bookings.length() > 0) {
            total = bookings.length()
            val firstB = bookings.optJSONObject(0)
            if (firstB != null) {
                activeBookingId = firstB.optString("id", firstB.optString("booking_id", ""))
            }
            for (i in 0 until bookings.length()) {
                val b = bookings.optJSONObject(i) ?: continue
                passengerList.add(b)
                if (b.optString("boarding_status", "").equals("boarded", ignoreCase = true)) {
                    boarded++
                }
            }
        } else {
            val manifestPassengers = manifest.optJSONArray("passengers")
            if (manifestPassengers != null && manifestPassengers.length() > 0) {
                for (i in 0 until manifestPassengers.length()) {
                    val p = manifestPassengers.optJSONObject(i) ?: continue
                    passengerList.add(p)
                }
            }
            val stats = manifest.optJSONObject("stats") ?: trip.optJSONObject("summary")
            boarded = stats?.optInt("boarded_passengers", 0) ?: 0
            total = stats?.optInt("total_passengers", stats?.optInt("total_bookings", 0) ?: 0) ?: 0
        }

        val capacity = extractSeatCapacity(trip)
        binding.tvPassengerStats.text = "$boarded / $capacity Seats Filled"

        // New Booking Audio & Dynamic Popup Trigger
        if (lastBookedCount != -1 && total > lastBookedCount) {
            val diff = total - lastBookedCount
            val latestBooking = passengerList.lastOrNull()
            showNewBookingPopup(diff, total, capacity, latestBooking)
        }
        lastBookedCount = total

        val regNum = vehicleObj?.optString("registration_number", vehicleObj.optString("vehicle_number", "WB18M2545")) ?: "WB18M2545"
        val model = vehicleObj?.optString("company_model", vehicleObj.optString("model", "Volvo AC Bus")) ?: "Volvo AC Bus"
        binding.tvVehicleNumber.text = regNum
        binding.tvVehicleModel.text = model

        currentStatus = trip.optString("status", "Scheduled")
        updateActionButtonUI(currentStatus)

        stopList.clear()
        val stopsArray = routeObj?.optJSONArray("stops")
        if (stopsArray != null && stopsArray.length() > 0) {
            for (i in 0 until stopsArray.length()) {
                val s = stopsArray.optJSONObject(i) ?: continue
                stopList.add(s)
            }
        } else {
            stopList.add(JSONObject().apply {
                put("stop_name", "Garia Stop")
                put("latitude", 22.4707)
                put("longitude", 88.3853)
            })
            stopList.add(JSONObject().apply {
                put("stop_name", "Ruby Stop")
                put("latitude", 22.5123)
                put("longitude", 88.3978)
            })
            stopList.add(JSONObject().apply {
                put("stop_name", "Sector V Stop")
                put("latitude", 22.5726)
                put("longitude", 88.4331)
            })
        }

        if (currentStopIndex >= stopList.size) {
            currentStopIndex = 0
        }
        updateNavStopUI()
        plotMapRoute()
    }

    private fun updateNavStopUI() {
        if (stopList.isEmpty()) return
        val currentStop = stopList[currentStopIndex]
        val stopName = currentStop.optString("stop_name", currentStop.optString("name", "Stop #${currentStopIndex + 1}"))

        binding.tvCurrentStopName.text = "$stopName #${currentStopIndex + 1}"
        binding.tvNavStopName.text = "$stopName 📍"

        val currentSched = currentStop.optString("scheduled_time", currentStop.optString("arrival_time", currentStop.optString("sched_time", currentStop.optString("time", ""))))
        val currentActual = currentStop.optString("actual_time", currentStop.optString("actual_arrival_time", ""))
        val currentEta = currentStop.optString("eta", currentStop.optString("estimated_time", currentStop.optString("estimated_arrival_time", "")))

        if (currentSched.isNotBlank()) {
            binding.tvCurrentStopSched.text = "SCHED ${formatTime12Hr(currentSched)}"
        } else if (loadedTripData != null) {
            val tripDep = loadedTripData?.optString("departure_time", loadedTripData?.optString("reporting_time", ""))
            if (!tripDep.isNullOrBlank()) {
                binding.tvCurrentStopSched.text = "SCHED ${formatTime12Hr(tripDep)}"
            } else {
                binding.tvCurrentStopSched.text = "SCHED --:--"
            }
        } else {
            binding.tvCurrentStopSched.text = "SCHED --:--"
        }

        if (currentActual.isNotBlank()) {
            binding.tvCurrentStopActual.text = "ACTUAL ${formatTime12Hr(currentActual)}"
            binding.tvCurrentStopActual.setTextColor(Color.parseColor("#10B981"))
        } else if (currentEta.isNotBlank()) {
            binding.tvCurrentStopActual.text = "ETA ${formatTime12Hr(currentEta)}"
            binding.tvCurrentStopActual.setTextColor(Color.parseColor("#3B82F6"))
        } else {
            binding.tvCurrentStopActual.text = "ACTUAL --:--"
            binding.tvCurrentStopActual.setTextColor(Color.parseColor("#94A3B8"))
        }

        // Dynamic Pickups & Drops calculation for currently selected stop
        var pickups = 0
        var drops = 0
        for (i in 0 until passengerList.size) {
            val p = passengerList[i]
            val originStr = parseStopNameString(p, "origin_stop")
            val destStr = parseStopNameString(p, "destination_stop")

            if (originStr.isNotBlank() && (originStr.contains(stopName, ignoreCase = true) || stopName.contains(originStr, ignoreCase = true))) {
                pickups++
            }
            if (destStr.isNotBlank() && (destStr.contains(stopName, ignoreCase = true) || stopName.contains(destStr, ignoreCase = true))) {
                drops++
            }
        }

        if (pickups == 0 && drops == 0 && passengerList.isNotEmpty()) {
            pickups = passengerList.size
        }

        binding.tvNavStopPickups.text = "$pickups Pickups | $drops Drops"

        if (currentStopIndex + 1 < stopList.size) {
            val nextStop = stopList[currentStopIndex + 1]
            val nextName = nextStop.optString("stop_name", nextStop.optString("name", "Next Stop"))
            val nextSched = nextStop.optString("scheduled_time", nextStop.optString("arrival_time", nextStop.optString("sched_time", nextStop.optString("time", ""))))
            val nextEta = nextStop.optString("eta", nextStop.optString("estimated_time", nextStop.optString("estimated_arrival_time", "")))

            binding.tvNextStopName.text = nextName
            if (nextEta.isNotBlank()) {
                binding.tvNextStopSched.text = "ETA ${formatTime12Hr(nextEta)}"
            } else if (nextSched.isNotBlank()) {
                binding.tvNextStopSched.text = "SCHED ${formatTime12Hr(nextSched)}"
            } else {
                binding.tvNextStopSched.text = "SCHED --:--"
            }
            if (isVoiceEnabled && nextName != lastSpokenStopName) {
                lastSpokenStopName = nextName
                speak("Next stop: $nextName")
            }
        } else {
            binding.tvNextStopName.text = "Final Destination"
            val finalSched = currentStop.optString("scheduled_time", currentStop.optString("arrival_time", ""))
            if (finalSched.isNotBlank()) {
                binding.tvNextStopSched.text = "SCHED ${formatTime12Hr(finalSched)}"
            } else {
                binding.tvNextStopSched.text = "SCHED --:--"
            }
        }
    }

    private fun parseStopNameString(item: JSONObject, key: String): String {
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

    private fun createStopCircleMarkerBitmap(colorHex: String, numberText: String = ""): BitmapDescriptor {
        return try {
            val size = dpToPx(28f).toInt()
            val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

            paint.color = Color.parseColor(colorHex)
            paint.style = android.graphics.Paint.Style.FILL
            canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)

            paint.color = Color.WHITE
            canvas.drawCircle(size / 2f, size / 2f, size / 2.8f, paint)

            if (numberText.isNotEmpty()) {
                paint.color = Color.parseColor(colorHex)
                paint.textSize = dpToPx(11f)
                paint.typeface = Typeface.DEFAULT_BOLD
                paint.textAlign = android.graphics.Paint.Align.CENTER
                val fontMetrics = paint.fontMetrics
                val baseline = (size / 2f) - (fontMetrics.ascent + fontMetrics.descent) / 2f
                canvas.drawText(numberText, size / 2f, baseline, paint)
            } else {
                paint.color = Color.parseColor(colorHex)
                canvas.drawCircle(size / 2f, size / 2f, size / 5f, paint)
            }

            BitmapDescriptorFactory.fromBitmap(bitmap)
        } catch (_: Exception) {
            BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN)
        }
    }

    private fun plotMapRoute() {
        val map = googleMap ?: return
        map.clear()

        if (stopList.isEmpty()) return

        val preliminaryPolylineOptions = PolylineOptions()
            .width(12f)
            .color(Color.parseColor("#3B82F6"))
            .jointType(JointType.ROUND)
            .startCap(RoundCap())
            .endCap(RoundCap())
            .geodesic(true)

        val builder = LatLngBounds.Builder()

        for (i in 0 until stopList.size) {
            val stop = stopList[i]
            val lat = stop.optDouble("latitude", 22.5726)
            val lng = stop.optDouble("longitude", 88.4331)
            val pos = LatLng(lat, lng)
            val name = stop.optString("stop_name", stop.optString("name", "Stop ${i + 1}"))
            val sched = stop.optString("scheduled_arrival_time", stop.optString("pickup_time", stop.optString("scheduled_time", stop.optString("arrival_time", ""))))
            val eta = stop.optString("eta", stop.optString("estimated_time", stop.optString("estimated_arrival_time", "")))
            val travelMins = stop.optInt("travel_time_minutes", 0)
            val travelMinsText = if (travelMins > 0) " • $travelMins min" else ""

            preliminaryPolylineOptions.add(pos)
            builder.include(pos)

            val markerIcon = when (i) {
                0 -> createStopCircleMarkerBitmap("#F97316", "S")
                stopList.size - 1 -> createStopCircleMarkerBitmap("#EF4444", "E")
                else -> createStopCircleMarkerBitmap("#10B981", "${i + 1}")
            }

            val timingText = if (eta.isNotBlank()) "ETA ${formatTime12Hr(eta)}$travelMinsText" else if (sched.isNotBlank()) "${formatTime12Hr(sched)}$travelMinsText" else ""
            val titleText = if (timingText.isNotBlank()) "${i + 1}. $name ($timingText)" else "${i + 1}. $name"
            val snippetText = if (eta.isNotBlank()) "ETA: ${formatTime12Hr(eta)}" else if (sched.isNotBlank()) "SCHED: ${formatTime12Hr(sched)}" else ""

            val marker = map.addMarker(
                MarkerOptions()
                    .position(pos)
                    .title(titleText)
                    .snippet(snippetText)
                    .icon(markerIcon)
                    .anchor(0.5f, 0.5f)
            )
            if (i == 1 || i == currentStopIndex) {
                marker?.showInfoWindow()
            }
        }

        currentRoutePolyline = map.addPolyline(preliminaryPolylineOptions)

        val apiKey = try { getString(R.string.google_maps_key) } catch (_: Exception) { "" }
        val useDirections = stopList.size >= 2 && apiKey.isNotBlank() && apiKey != "YOUR_KEY"

        if (useDirections) {
            try {
                val origin = stopList[0]
                val dest = stopList[stopList.size - 1]
                val originPos = LatLng(origin.optDouble("latitude", 22.5726), origin.optDouble("longitude", 88.4331))
                val destPos = LatLng(dest.optDouble("latitude", 22.5726), dest.optDouble("longitude", 88.4331))

                val waypoints = ArrayList<LatLng>()
                if (stopList.size > 2) {
                    val middleStops = stopList.subList(1, stopList.size - 1)
                    if (middleStops.size <= 18) {
                        for (s in middleStops) {
                            waypoints.add(LatLng(s.optDouble("latitude", 22.5726), s.optDouble("longitude", 88.4331)))
                        }
                    } else {
                        val step = middleStops.size.toDouble() / 18.0
                        for (k in 0 until 18) {
                            val idx = (k * step).toInt().coerceAtMost(middleStops.size - 1)
                            val s = middleStops[idx]
                            waypoints.add(LatLng(s.optDouble("latitude", 22.5726), s.optDouble("longitude", 88.4331)))
                        }
                    }
                }

                val url = getDirectionsUrl(originPos, destPos, waypoints, apiKey)
                val fetchURL = FetchURL(requireContext(), this)
                fetchURL.execute(url, "driving")
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        try {
            val bounds = builder.build()
            val padding = dpToPx(80f).toInt()
            map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, padding))
        } catch (_: Exception) {
            val first = stopList[0]
            val pos = LatLng(first.optDouble("latitude", 22.5726), first.optDouble("longitude", 88.4331))
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(pos, 13f))
        }
    }

    private fun getDirectionsUrl(origin: LatLng, dest: LatLng, waypoints: List<LatLng>, apiKey: String): String {
        val sb = StringBuilder("https://router.project-osrm.org/route/v1/driving/")
        sb.append(origin.longitude).append(",").append(origin.latitude)

        for (wp in waypoints) {
            sb.append(";").append(wp.longitude).append(",").append(wp.latitude)
        }

        sb.append(";").append(dest.longitude).append(",").append(dest.latitude)
        sb.append("?overview=full&geometries=geojson")

        return sb.toString()
    }

    override fun onTaskDone(vararg values: Any?) {
        try {
            if (!isAdded) return
            val lineOptions = values.getOrNull(0) as? PolylineOptions
            val distance = values.getOrNull(1) as? String
            val duration = values.getOrNull(2) as? String

            activity?.runOnUiThread {
                val map = googleMap ?: return@runOnUiThread

                if (lineOptions != null && lineOptions.points.isNotEmpty()) {
                    try { currentRoutePolyline?.remove() } catch (_: Exception) {}

                    lineOptions.width(14f)
                    lineOptions.color(Color.parseColor("#3B82F6"))
                    lineOptions.jointType(JointType.ROUND)
                    lineOptions.startCap(RoundCap())
                    lineOptions.endCap(RoundCap())
                    lineOptions.geodesic(true)
                    currentRoutePolyline = map.addPolyline(lineOptions)

                    try {
                        val boundsBuilder = LatLngBounds.Builder()
                        val pts = lineOptions.points
                        for (p in pts) boundsBuilder.include(p)
                        for (s in stopList) boundsBuilder.include(LatLng(s.optDouble("latitude", 22.5726), s.optDouble("longitude", 88.4331)))
                        val padding = dpToPx(80f).toInt()
                        map.animateCamera(CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), padding))
                    } catch (_: Exception) { }
                }

                if (!distance.isNullOrEmpty()) {
                    try {
                        binding.tvDistanceSubtitle.text = "$distance • ${duration ?: ""}"
                    } catch (_: Exception) {
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun updateActionButtonUI(status: String) {
        if (status.equals("Active", ignoreCase = true) || status.equals("Started", ignoreCase = true)) {
            isVoiceEnabled = true
            binding.btnStartTrip.text = "MARK COMPLETE"
            binding.btnStartTrip.setBackgroundColor(Color.parseColor("#10B981"))
            binding.tvBusBadge.text = "TRIP STARTED"
            binding.tvBusBadge.setTextColor(Color.parseColor("#10B981"))
            binding.tvDistanceSubtitle.text = "Navigation active • Route tracking"
        } else {
            isVoiceEnabled = false
            try { ttsManager?.stop() } catch (_: Exception) {}
            try { tts?.stop() } catch (_: Exception) {}
            binding.btnStartTrip.text = "START TRIP"
            binding.btnStartTrip.setBackgroundColor(Color.parseColor("#EF4444"))
            binding.tvBusBadge.text = "SCHEDULED"
            binding.tvBusBadge.setTextColor(Color.parseColor("#F59E0B"))
            binding.tvDistanceSubtitle.text = "Tap to begin route navigation"
        }
    }

    private fun isBeforeReportingTime(trip: JSONObject?): Pair<Boolean, String> {
        if (trip == null) return Pair(false, "")

        val departureTimeRaw = trip.optString("departure_time", trip.optString("reporting_time", "")).trim()
        if (departureTimeRaw.isEmpty() || departureTimeRaw.equals("null", ignoreCase = true)) {
            return Pair(false, "")
        }

        val tripDateRaw = trip.optString("trip_date", trip.optString("assignment_date", dateToday())).trim()

        return try {
            val now = Calendar.getInstance()
            var parsedDate: Date? = null

            val combinedStr = "$tripDateRaw $departureTimeRaw"
            val combinedFormats = arrayOf(
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd HH:mm",
                "yyyy-MM-dd hh:mm a",
                "yyyy-MM-dd h:mm a"
            )

            for (fmt in combinedFormats) {
                try {
                    val sdf = SimpleDateFormat(fmt, Locale.US)
                    parsedDate = sdf.parse(combinedStr)
                    if (parsedDate != null) break
                } catch (_: Exception) {}
            }

            if (parsedDate == null) {
                val timeFormats = arrayOf("HH:mm:ss", "HH:mm", "hh:mm a", "h:mm a")
                for (fmt in timeFormats) {
                    try {
                        val sdf = SimpleDateFormat(fmt, Locale.US)
                        val tDate = sdf.parse(departureTimeRaw)
                        if (tDate != null) {
                            val timeCal = Calendar.getInstance().apply { time = tDate }
                            val targetCal = Calendar.getInstance()

                            try {
                                val dateSdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                                val dDate = dateSdf.parse(tripDateRaw)
                                if (dDate != null) {
                                    targetCal.time = dDate
                                }
                            } catch (_: Exception) {}

                            targetCal.set(Calendar.HOUR_OF_DAY, timeCal.get(Calendar.HOUR_OF_DAY))
                            targetCal.set(Calendar.MINUTE, timeCal.get(Calendar.MINUTE))
                            targetCal.set(Calendar.SECOND, timeCal.get(Calendar.SECOND))
                            targetCal.set(Calendar.MILLISECOND, 0)

                            parsedDate = targetCal.time
                            break
                        }
                    } catch (_: Exception) {}
                }
            }

            if (parsedDate == null) return Pair(false, "")

            val reportingMillis = parsedDate.time
            val currentMillis = now.timeInMillis
            val isBefore = currentMillis < (reportingMillis - 60000)

            val formattedTime = formatTime12Hr(departureTimeRaw)
            Pair(isBefore, formattedTime)
        } catch (e: Exception) {
            Pair(false, "")
        }
    }

    private fun confirmRiderPin(pin: String) {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val currentStop = stopList.getOrNull(currentStopIndex)
                val currentStopId = currentStop?.optString("id", "") ?: currentStop?.optString("stop_id", "") ?: ""

                val params = mutableMapOf<String, String>(
                    "boarding_pin" to pin,
                    "trip_id" to tripId,
                    "stop_id" to currentStopId
                )
                if (activeBookingId.isNotEmpty()) {
                    params["booking_id"] = activeBookingId
                }

                val response = BusApiClient.apiService.confirmBoarding(params = params)
                val bodyStr = response.body()?.string() ?: response.errorBody()?.string() ?: "{}"

                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        val msg = try { JSONObject(bodyStr).optString("message", "Boarding Confirmed!") } catch (_: Exception) { "Boarding Confirmed!" }
                        val passengerName = try {
                            JSONObject(bodyStr).optJSONObject("data")?.optString("passenger_name") ?: ""
                        } catch (_: Exception) { "" }
                        showBoardingConfirmedPopup("Rider PIN Verified", 1)
                        if (passengerName.isNotBlank()) {
                            val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
                            val lang = prefs.getString("tts_lang", "en") ?: "en"
                            val ann = when (lang.lowercase()) {
                                "hi" -> "बोर्डिंग कन्फर्म हो गई: $passengerName"
                                "bn" -> "বোর্ডিং নিশ্চিত: $passengerName"
                                else -> "Boarding confirmed for $passengerName"
                            }
                            speak(ann, force = true)
                        } else {
                            speak("Boarding confirmed", force = true)
                        }
                        binding.etRiderPinInput.text?.clear()
                        loadTripDetails()
                    } else {
                        val msg = try { JSONObject(bodyStr).optString("message", "Invalid PIN") } catch (_: Exception) { "Invalid PIN" }
                        Toast.makeText(requireContext(), "❌ $msg", Toast.LENGTH_LONG).show()
                        speak(msg, force = true)
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Network error verifying PIN", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun startTrip() {
        if (tripId.isEmpty()) return

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = BusApiClient.apiService.startTripById(tripId = tripId)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        Toast.makeText(requireContext(), "Trip Started Successfully!", Toast.LENGTH_SHORT).show()
                        currentStatus = "Active"
                        isVoiceEnabled = true
                        updateActionButtonUI(currentStatus)
                        speak("Trip started. Follow map route.", force = true)
                    } else {
                        Toast.makeText(requireContext(), "Failed to start trip", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Network error starting trip", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun completeTrip() {
        if (tripId.isEmpty()) return

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = BusApiClient.apiService.completeTripById(
                    tripId = tripId,
                    params = mapOf("notes" to "Trip completed")
                )
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        Toast.makeText(requireContext(), "Trip Completed Successfully!", Toast.LENGTH_SHORT).show()
                        currentStatus = "Completed"
                        speak("Trip completed. Thank you.", force = true)
                        isVoiceEnabled = false
                        try { ttsManager?.stop() } catch (_: Exception) {}
                        try { tts?.stop() } catch (_: Exception) {}
                        updateActionButtonUI(currentStatus)
                    } else {
                        Toast.makeText(requireContext(), "Failed to complete trip", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Network error completing trip", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    private var newBookingDialog: android.app.AlertDialog? = null

    private fun playAlertSound() {
        try {
            val alertUri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
                ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
            val ringtone = android.media.RingtoneManager.getRingtone(requireContext().applicationContext, alertUri)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                ringtone.isLooping = false
            }
            ringtone.play()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun showNewBookingPopup(newSeatsCount: Int, totalBooked: Int, totalCapacity: Int, latestBooking: JSONObject? = null) {
        if (!isAdded || context == null) return
        try { newBookingDialog?.dismiss() } catch (_: Exception) {}

        playAlertSound()

        val view = layoutInflater.inflate(R.layout.dialog_new_booking_alert, null, false)
        val tvSeatsCount = view.findViewById<TextView>(R.id.tvNewSeatsCount)
        val tvTotalStats = view.findViewById<TextView>(R.id.tvTotalBookedStats)
        val tvPassengerName = view.findViewById<TextView>(R.id.tvNewPassengerName)
       /* val tvPickupStop = view.findViewById<TextView>(R.id.tvNewPickupStop)
        val tvDropStop = view.findViewById<TextView>(R.id.tvNewDropStop)*/
        val btnViewManifest = view.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnViewManifestAlert)
        val btnDismiss = view.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnDismissNewBooking)

        tvSeatsCount?.text = "+$newSeatsCount SEAT(S) BOOKED"
        tvTotalStats?.text = "$totalBooked / $totalCapacity Seats Filled"

        if (latestBooking != null) {
            val pName = latestBooking.optString("passenger_name", latestBooking.optString("name", "New Passenger"))
            val pSeat = latestBooking.optJSONArray("seat_numbers")?.optString(0, "") ?: latestBooking.optString("seat_number", "")
            val pPickup = latestBooking.optString("pickup_stop", latestBooking.optString("source_stop", latestBooking.optJSONObject("pickup_stop")?.optString("name", "Stoppage")))
            val pDrop = latestBooking.optString("drop_stop", latestBooking.optString("destination_stop", latestBooking.optJSONObject("drop_stop")?.optString("name", "Destination")))

            tvPassengerName?.text = if (pSeat.isNotEmpty()) "Passenger: $pName (Seat $pSeat)" else "Passenger: $pName"
//            tvPickupStop?.text = "🟢 Pickup: $pPickup"
//            tvDropStop?.text = "🔴 Dropoff: $pDrop"

            speak("New booking received for $pName! Pickup at $pPickup.", force = true)
        } else {
            tvPassengerName?.text = "Passenger: New Booking"
//            tvPickupStop?.text = "🟢 Pickup: Route Stoppage"
//            tvDropStop?.text = "🔴 Dropoff: Destination"

            speak("New booking received! Check passenger manifest.", force = true)
        }

        newBookingDialog = android.app.AlertDialog.Builder(requireContext())
            .setView(view)
            .setCancelable(true)
            .create()

        newBookingDialog?.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))

        btnViewManifest?.setOnClickListener {
            newBookingDialog?.dismiss()
            val fragment = PassengerListFragment.newInstance(tripId)
            (activity as? BusActivity)?.replaceFragment(fragment)
        }

        btnDismiss?.setOnClickListener {
            newBookingDialog?.dismiss()
        }

        newBookingDialog?.show()

        newBookingDialog?.window?.let { win ->
            val displayMetrics = resources.displayMetrics
            val width = (displayMetrics.widthPixels * 0.88).toInt()
            win.setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    private fun showStopActions() {
        if (!isAdded || context == null || activity?.isFinishing == true || stopList.isEmpty()) return
        if (stopActionsDialog?.isShowing == true) return

        val currentStop = stopList.getOrNull(currentStopIndex) ?: return
        val stopName = currentStop.optString("stop_name", "Stop ${currentStopIndex + 1}")

        val view = layoutInflater.inflate(R.layout.dialog_stop_actions, null, false)
        val tvTitle = view.findViewById<TextView>(R.id.tvStopActionsTitle)
        val tvSubtitle = view.findViewById<TextView>(R.id.tvStopActionsSubtitle)
        val btnArrive = view.findViewById<LinearLayout>(R.id.btnActionArrive)
        val tvArriveText = view.findViewById<TextView>(R.id.tvArriveText)
        val btnPassengers = view.findViewById<LinearLayout>(R.id.btnActionPassengers)
        val btnComplete = view.findViewById<LinearLayout>(R.id.btnActionComplete)
        val btnCancel = view.findViewById<TextView>(R.id.btnCancelStopActions)

        tvTitle?.text = "Stop Actions"
        tvSubtitle?.text = "$stopName #${currentStopIndex + 1}"
        tvArriveText?.text = "Arrive at $stopName"

        try {
            stopActionsDialog = android.app.AlertDialog.Builder(requireContext())
                .setView(view)
                .setCancelable(true)
                .create()

            stopActionsDialog?.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))

            btnArrive?.setOnClickListener {
                try { stopActionsDialog?.dismiss() } catch (_: Exception) {}
                arriveAtCurrentStop()
            }

            btnPassengers?.setOnClickListener {
                try { stopActionsDialog?.dismiss() } catch (_: Exception) {}
                showStopPassengers()
            }

            btnComplete?.setOnClickListener {
                try { stopActionsDialog?.dismiss() } catch (_: Exception) {}
                completeCurrentStop()
            }

            btnCancel?.setOnClickListener {
                try { stopActionsDialog?.dismiss() } catch (_: Exception) {}
            }

            if (isAdded && activity?.isFinishing == false) {
                stopActionsDialog?.show()

                stopActionsDialog?.window?.let { win ->
                    val displayMetrics = resources.displayMetrics
                    val width = (displayMetrics.widthPixels * 0.88).toInt()
                    win.setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("STOP_ACTIONS", "Error showing stop actions dialog: ${e.message}")
        }
    }

    private fun arriveAtCurrentStop() {
        if (!isAdded || context == null || tripId.isEmpty() || stopList.isEmpty()) return
        val currentStop = stopList.getOrNull(currentStopIndex) ?: return
        val sId = currentStop.optString("id", "")
        if (sId.isBlank()) {
            Toast.makeText(context ?: return, "Stop id not available", Toast.LENGTH_SHORT).show()
            return
        }

        val lat = busMarker?.position?.latitude ?: currentStop.optDouble("latitude", 0.0)
        val lng = busMarker?.position?.longitude ?: currentStop.optDouble("longitude", 0.0)

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val params = mapOf("latitude" to lat.toString(), "longitude" to lng.toString())
                val response = BusApiClient.apiService.arriveAtStop(tripId = tripId, stopId = sId, params = params)
                withContext(Dispatchers.Main) {
                    if (!isAdded || context == null) return@withContext
                    val safeCtx = context ?: return@withContext

                    if (response.isSuccessful) {
                        val stopName = currentStop.optString("stop_name", "Current Stoppage")
                        Toast.makeText(safeCtx, "Arrived at stop: $stopName", Toast.LENGTH_SHORT).show()
                        val prefs = safeCtx.getSharedPreferences("loginPref", Context.MODE_PRIVATE)
                        val lang = prefs.getString("tts_lang", "en") ?: "en"
                        val ann = when (lang.lowercase()) {
                            "hi" -> "हम ${stopName} पर पहुँच गए हैं।"
                            "bn" -> "আমরা ${stopName} পৌঁছেছি।"
                            else -> "Arrived at $stopName"
                        }
                        speak(ann, force = true)
                        val fragment = PassengerListFragment.newInstance(tripId, sId)
                        (activity as? BusActivity)?.replaceFragment(fragment)
                    } else {
                        Toast.makeText(safeCtx, "Failed to mark arrival", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (isAdded && context != null) {
                        Toast.makeText(context, "Network error marking arrival", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun showStopPassengers() {
        if (!isAdded || context == null || stopList.isEmpty()) return
        val currentStop = stopList.getOrNull(currentStopIndex) ?: return
        val sId = currentStop.optString("id", "")
        val fragment = PassengerListFragment.newInstance(tripId, sId)
        (activity as? BusActivity)?.replaceFragment(fragment)
    }

    private fun completeCurrentStop() {
        if (!isAdded || context == null || tripId.isEmpty() || stopList.isEmpty()) return
        val currentStop = stopList.getOrNull(currentStopIndex) ?: return
        val sId = currentStop.optString("id", "")
        if (sId.isBlank()) {
            Toast.makeText(context ?: return, "Stop id not available", Toast.LENGTH_SHORT).show()
            return
        }

        val lat = busMarker?.position?.latitude ?: currentStop.optDouble("latitude", 0.0)
        val lng = busMarker?.position?.longitude ?: currentStop.optDouble("longitude", 0.0)

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val params = mapOf("latitude" to lat.toString(), "longitude" to lng.toString())
                val response = BusApiClient.apiService.completeStop(tripId = tripId, stopId = sId, params = params)
                withContext(Dispatchers.Main) {
                    if (!isAdded || context == null) return@withContext
                    val safeCtx = context ?: return@withContext

                    if (response.isSuccessful) {
                        Toast.makeText(safeCtx, "Stop completed", Toast.LENGTH_SHORT).show()
                        if (stopList.isNotEmpty()) {
                            currentStopIndex = (currentStopIndex + 1) % stopList.size
                            updateNavStopUI()
                        }
                        loadTripDetails()
                    } else {
                        Toast.makeText(safeCtx, "Failed to complete stop", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (isAdded && context != null) {
                        Toast.makeText(context, "Network error completing stop", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun formatTime12Hr(timeStr: String?): String {
        if (timeStr.isNullOrBlank() || timeStr.equals("null", ignoreCase = true)) return "06:30 AM"
        return try {
            val inputFormat = SimpleDateFormat("HH:mm:ss", Locale.US)
            val outputFormat = SimpleDateFormat("hh:mm a", Locale.US)
            val date = inputFormat.parse(timeStr)
            if (date != null) outputFormat.format(date) else timeStr
        } catch (_: Exception) {
            timeStr
        }
    }

    private fun dateToday(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(Date())
    }

    private fun extractSeatCapacity(item: JSONObject?): Int {
        if (item == null) return 40

        val topKeys = listOf("seat_capacity", "total_capacity", "capacity", "total_seats", "seats_count", "seats")
        for (k in topKeys) {
            val v = item.optInt(k, 0)
            if (v > 0) return v
        }

        val summary = item.optJSONObject("summary")
        if (summary != null) {
            for (k in topKeys) {
                val v = summary.optInt(k, 0)
                if (v > 0) return v
            }
        }

        val vehicle = item.optJSONObject("vehicle")
        if (vehicle != null) {
            for (k in topKeys) {
                val v = vehicle.optInt(k, 0)
                if (v > 0) return v
            }
            val busType = vehicle.optJSONObject("bus_type")
            if (busType != null) {
                for (k in topKeys) {
                    val v = busType.optInt(k, 0)
                    if (v > 0) return v
                }
            }
        }

        val schedule = item.optJSONObject("schedule") ?: item.optJSONObject("route")
        if (schedule != null) {
            for (k in topKeys) {
                val v = schedule.optInt(k, 0)
                if (v > 0) return v
            }
        }

        return 40
    }

    private fun dpToPx(value: Float): Float {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)
    }

    private fun startTripDetailsPolling() {
        if (tripRefreshHandler != null) return
        tripRefreshHandler = android.os.Handler(requireActivity().mainLooper)
        tripRefreshRunnable = Runnable {
            if (isAdded && (currentStatus.equals("Active", true) || currentStatus.equals("Started", true))) {
                loadTripDetailsSilently()
            }
            tripRefreshHandler?.postDelayed(tripRefreshRunnable!!, 10000)
        }
        tripRefreshHandler?.postDelayed(tripRefreshRunnable!!, 10000)
    }

    private fun stopTripDetailsPolling() {
        tripRefreshHandler?.removeCallbacksAndMessages(null)
        tripRefreshHandler = null
        tripRefreshRunnable = null
    }

    private fun loadTripDetailsSilently() {
        if (tripId.isEmpty()) return
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val tripRes = BusApiClient.apiService.getTripById(tripId = tripId)
                val tripBody = tripRes.body()?.string() ?: "{}"
                val tripJson = JSONObject(tripBody).optJSONObject("data") ?: JSONObject(tripBody)

                val manifestRes = BusApiClient.apiService.getTripManifest(tripId = tripId)
                val manifestBody = if (manifestRes.isSuccessful) manifestRes.body()?.string() ?: "{}" else "{}"
                val manifestJson = JSONObject(manifestBody).optJSONObject("data") ?: JSONObject(manifestBody)

                withContext(Dispatchers.Main) {
                    if (_binding != null) {
                        renderTripData(tripJson, manifestJson)
                    }
                }
            } catch (_: Exception) {}
        }
    }

    override fun onDestroyView() {
        stopTripDetailsPolling()
        try { ttsManager?.stop() } catch (_: Exception) {}
        try { tts?.stop() } catch (_: Exception) {}
        _binding = null
        super.onDestroyView()
    }

    override fun onDestroy() {
        try { ttsManager?.shutdown() } catch (_: Exception) {}
        try { tts?.shutdown() } catch (_: Exception) {}
        super.onDestroy()
    }
}
