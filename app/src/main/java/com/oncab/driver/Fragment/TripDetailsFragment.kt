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
import java.util.Locale

class TripDetailsFragment : Fragment(), OnMapReadyCallback, TaskLoadedCallback {

    private var _binding: FragmentTripDetailsBinding? = null
    private val binding get() = _binding!!

    private var googleMap: GoogleMap? = null
    private var busMarker: Marker? = null
    private var busGeofenceCircle: Circle? = null

    // Current drawn route polyline from Directions API (so straight fallback can be removed when present)
    private var currentRoutePolyline: Polyline? = null
    private var fusedLocationClient: FusedLocationProviderClient? = null

    private var tts: TextToSpeech? = null
    private var ttsManager: com.oncab.driver.TTSManager? = null
    private var tripId: String = ""
    private var assignmentId: String = ""
    private var currentStatus: String = "Scheduled"
    private var activeBookingId: String = ""

    private var stopList = ArrayList<JSONObject>()
    private var currentStopIndex = 0
    private var isScanningActive = false
    private var isUsingFrontCamera = false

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
        // init central TTS manager for multilingual messages
        ttsManager = com.oncab.driver.TTSManager(requireContext())
        try {
            val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
            val lang = prefs.getString("tts_lang", "en") ?: "en"
            ttsManager?.setLanguage(lang)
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

        // Tap current stop title to open stop actions (Arrive / Show Passengers / Complete Stop)
        binding.tvNavStopName.setOnClickListener {
            showStopActions()
        }

        binding.btnStartTrip.setOnClickListener {
            if (currentStatus.equals("Active", ignoreCase = true) || currentStatus.equals("Started", ignoreCase = true)) {
                completeTrip()
            } else {
                startTrip()
            }
        }

        loadTripDetails()
        startLiveBusLocationTracking()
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

    private fun speak(text: String) {
        try {
            // prefer central multilingual TTSManager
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
        // Check camera permission before attempting to open camera
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            // Request permission; scanner will be shown once permission result is granted
            requestPermissions(arrayOf(Manifest.permission.CAMERA), CAMERA_REQ_CODE)
            return
        }

        binding.btnToggleEmbeddedScanner.visibility = View.INVISIBLE
        // Ensure scanner is stopped before changing settings
        binding.embeddedBarcodeScanner.pause()
        val cameraSettings = CameraSettings()
        cameraSettings.requestedCameraId = resolveEmbeddedScannerCameraId()
        binding.embeddedBarcodeScanner.cameraSettings = cameraSettings

        binding.cardEmbeddedScannerWindow.visibility = View.VISIBLE
        binding.embeddedBarcodeScanner.decodeContinuous(object : BarcodeCallback {
            override fun barcodeResult(result: BarcodeResult?) {
                val code = result?.text ?: return
                // debounce: ignore if already processing a scan
                if (isScanningActive) {
                    android.util.Log.d("EmbeddedScanner", "Ignored duplicate scan: $code")
                    return
                }

                // mark active and pause preview to avoid duplicate callbacks
                isScanningActive = true
                try { Toast.makeText(requireContext(), "Scanned: $code", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
                android.util.Log.d("EmbeddedScanner", "Accepted scan: $code")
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
                // Permission granted — open scanner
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
                    // send both keys to backend (some deployments expect 'code')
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
                        speak("Boarding confirmed for $passengerName")
                    } else {
                        val msg = try { JSONObject(bodyStr).optString("message", "Invalid Ticket") } catch (_: Exception) { "Invalid Ticket" }
                        Toast.makeText(requireContext(), "❌ $msg", Toast.LENGTH_LONG).show()
                        speak(msg)
                    }

                    // allow next scan and resume camera preview if scanner UI still open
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
            busMarker?.rotation = location.bearing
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
                            val rName = r.optString("route_name", "")
                            val tripRouteName = tripJson.optJSONObject("route")?.optString("route_name", tripJson.optString("route_name", "")) ?: ""

                            if ((rId.isNotEmpty() && rId == targetRouteId) || (rName.isNotEmpty() && rName.equals(tripRouteName, ignoreCase = true))) {
                                val stops = r.optJSONArray("stops")
                                if (stops != null && stops.length() > 0) {
                                    if (!tripJson.has("route")) {
                                        tripJson.put("route", r)
                                    } else {
                                        tripJson.optJSONObject("route")?.put("stops", stops)
                                    }
                                }
                                break
                            }
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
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

        val bookings = trip.optJSONArray("bookings")
        if (bookings != null && bookings.length() > 0) {
            total = bookings.length()
            val firstB = bookings.optJSONObject(0)
            if (firstB != null) {
                activeBookingId = firstB.optString("id", firstB.optString("booking_id", ""))
            }
            for (i in 0 until bookings.length()) {
                val b = bookings.optJSONObject(i) ?: continue
                if (b.optString("boarding_status", "").equals("boarded", ignoreCase = true)) {
                    boarded++
                }
            }
        } else {
            val stats = manifest.optJSONObject("stats") ?: trip.optJSONObject("summary")
            boarded = stats?.optInt("boarded_passengers", 0) ?: 0
            total = stats?.optInt("total_passengers", stats?.optInt("total_bookings", 0) ?: 0) ?: 0
        }

        val capacity = trip.optInt("seat_capacity", 40)
        binding.tvPassengerStats.text = "$boarded / $capacity Seats Filled"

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

        currentStopIndex = 0
        updateNavStopUI()
        plotMapRoute()
    }

    private fun updateNavStopUI() {
        if (stopList.isEmpty()) return
        val currentStop = stopList[currentStopIndex]
        val stopName = currentStop.optString("stop_name", "Stop #${currentStopIndex + 1}")

        binding.tvCurrentStopName.text = "$stopName #${currentStopIndex + 1}"
        binding.tvNavStopName.text = "$stopName 📍"
        binding.tvNavStopPickups.text = "1 Pickups | 0 Drops"

        if (currentStopIndex + 1 < stopList.size) {
            val nextStop = stopList[currentStopIndex + 1]
            val nextName = nextStop.optString("stop_name", "Next Stop")
            binding.tvNextStopName.text = nextName
            speak("Next stop: $nextName")
        } else {
            binding.tvNextStopName.text = "Final Destination"
        }
    }

    private fun createStopCircleMarkerBitmap(colorHex: String, numberText: String = ""): BitmapDescriptor {
        return try {
            val size = dpToPx(28f).toInt()
            val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

            // Outer Colored Ring
            paint.color = Color.parseColor(colorHex)
            paint.style = android.graphics.Paint.Style.FILL
            canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)

            // Inner White Circle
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

        // 1. Always draw sequential stop-to-stop polyline immediately so a clear blue route line is visible at all times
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
            val name = stop.optString("stop_name", "Stop ${i + 1}")

            preliminaryPolylineOptions.add(pos)
            builder.include(pos)

            val markerIcon = when (i) {
                0 -> createStopCircleMarkerBitmap("#F97316", "S")
                stopList.size - 1 -> createStopCircleMarkerBitmap("#EF4444", "E")
                else -> createStopCircleMarkerBitmap("#10B981", "${i + 1}")
            }

            map.addMarker(
                MarkerOptions()
                    .position(pos)
                    .title("${i + 1}. $name")
                    .icon(markerIcon)
                    .anchor(0.5f, 0.5f)
            )
        }

        // Draw initial connected polyline
        currentRoutePolyline = map.addPolyline(preliminaryPolylineOptions)

        // 2. Fetch Directions API if API key is present and we have multiple stops
        val apiKey = try { getString(R.string.google_maps_key) } catch (_: Exception) { "" }
        val useDirections = stopList.size >= 2 && apiKey.isNotBlank() && apiKey != "YOUR_KEY"

        if (useDirections) {
            try {
                val origin = stopList[0]
                val dest = stopList[stopList.size - 1]
                val originPos = LatLng(origin.optDouble("latitude", 22.5726), origin.optDouble("longitude", 88.4331))
                val destPos = LatLng(dest.optDouble("latitude", 22.5726), dest.optDouble("longitude", 88.4331))

                // Waypoint sampling: sample up to 18 waypoints if there are many stops to avoid MAX_WAYPOINTS_EXCEEDED (API limit 23)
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
        val strOrigin = "origin=" + origin.latitude + "," + origin.longitude
        val strDest = "destination=" + dest.latitude + "," + dest.longitude
        val mode = "mode=driving"

        var strWaypoints = ""
        if (waypoints.isNotEmpty()) {
            val sb = StringBuilder("&waypoints=via:")
            for (i in waypoints.indices) {
                val wp = waypoints[i]
                sb.append(wp.latitude).append(",").append(wp.longitude)
                if (i < waypoints.size - 1) {
                    sb.append("|via:")
                }
            }
            strWaypoints = sb.toString()
        }

        val parameters = "$strOrigin&$strDest$strWaypoints&$mode&key=$apiKey"
        return "https://maps.googleapis.com/maps/api/directions/json?$parameters"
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
                    // Remove initial preliminary polyline and replace with smooth road polyline
                    try { currentRoutePolyline?.remove() } catch (_: Exception) {}

                    lineOptions.width(14f)
                    lineOptions.color(Color.parseColor("#3B82F6"))
                    lineOptions.jointType(JointType.ROUND)
                    lineOptions.startCap(RoundCap())
                    lineOptions.endCap(RoundCap())
                    lineOptions.geodesic(true)
                    currentRoutePolyline = map.addPolyline(lineOptions)

                    // Rebuild camera bounds to include route and stops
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
            binding.btnStartTrip.text = "MARK COMPLETE"
            binding.btnStartTrip.setBackgroundColor(Color.parseColor("#10B981"))
            binding.tvBusBadge.text = "TRIP STARTED"
            binding.tvBusBadge.setTextColor(Color.parseColor("#10B981"))
            binding.tvDistanceSubtitle.text = "24.5 km from final stop"
        } else {
            binding.btnStartTrip.text = "START TRIP"
            binding.btnStartTrip.setBackgroundColor(Color.parseColor("#EF4444"))
            binding.tvBusBadge.text = "SCHEDULED"
            binding.tvBusBadge.setTextColor(Color.parseColor("#F59E0B"))
            binding.tvDistanceSubtitle.text = "Tap to begin route navigation"
        }
    }

    private fun confirmRiderPin(pin: String) {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val params = mutableMapOf<String, String>(
                    "boarding_pin" to pin
                )
                if (activeBookingId.isNotEmpty()) {
                    params["booking_id"] = activeBookingId
                } else {
                    params["trip_id"] = tripId
                }

                val response = BusApiClient.apiService.confirmBoarding(params = params)
                val bodyStr = response.body()?.string() ?: response.errorBody()?.string() ?: "{}"

                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        val msg = try { JSONObject(bodyStr).optString("message", "Boarding Confirmed!") } catch (_: Exception) { "Boarding Confirmed!" }
                    // try to extract passenger name from response data for personalized announcement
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
                        speak(ann)
                    } else {
                        speak("Boarding confirmed")
                    }
                    binding.etRiderPinInput.text?.clear()
                    loadTripDetails()
                    } else {
                    val msg = try { JSONObject(bodyStr).optString("message", "Invalid PIN") } catch (_: Exception) { "Invalid PIN" }
                    Toast.makeText(requireContext(), "❌ $msg", Toast.LENGTH_LONG).show()
                    speak(msg)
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
                        updateActionButtonUI(currentStatus)
                        speak("Trip started. Follow map route.")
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
                        updateActionButtonUI(currentStatus)
                        speak("Trip completed. Thank you.")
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

    private fun showStopActions() {
        if (stopList.isEmpty()) return
        val currentStop = stopList[currentStopIndex]
        val stopName = currentStop.optString("stop_name", "Stop ${currentStopIndex + 1}")

        val options = arrayOf("Arrive at $stopName", "Show stop passengers", "Complete stop")
        android.app.AlertDialog.Builder(requireContext())
            .setTitle("Stop actions")
            .setItems(options) { dialog, which ->
                when (which) {
                    0 -> arriveAtCurrentStop()
                    1 -> showStopPassengers()
                    2 -> completeCurrentStop()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun arriveAtCurrentStop() {
        if (tripId.isEmpty() || stopList.isEmpty()) return
        val currentStop = stopList[currentStopIndex]
        val sId = currentStop.optString("id", "")
        if (sId.isBlank()) {
            Toast.makeText(requireContext(), "Stop id not available", Toast.LENGTH_SHORT).show()
            return
        }

        val lat = busMarker?.position?.latitude ?: currentStop.optDouble("latitude", 0.0)
        val lng = busMarker?.position?.longitude ?: currentStop.optDouble("longitude", 0.0)

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val params = mapOf("latitude" to lat.toString(), "longitude" to lng.toString())
                val response = BusApiClient.apiService.arriveAtStop(tripId = tripId, stopId = sId, params = params)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                                            val stopName = currentStop.optString("stop_name")
                                            Toast.makeText(requireContext(), "Arrived at stop: $stopName", Toast.LENGTH_SHORT).show()
                                            // announce arrival
                                            val prefs = requireContext().getSharedPreferences("loginPref", Context.MODE_PRIVATE)
                                            val lang = prefs.getString("tts_lang", "en") ?: "en"
                                            val ann = when (lang.lowercase()) {
                                                "hi" -> "हम ${stopName} पर पहुँच गए हैं।"
                                                "bn" -> "আমরা ${stopName} পৌঁছেছি।"
                                                else -> "Arrived at $stopName"
                                            }
                                            speak(ann)
                                            // refresh manifest for this stop
                                            val fragment = PassengerListFragment.newInstance(tripId, sId)
                                            (activity as? BusActivity)?.replaceFragment(fragment)
                                        } else {
                                            Toast.makeText(requireContext(), "Failed to mark arrival", Toast.LENGTH_SHORT).show()
                                        }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Network error", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showStopPassengers() {
        if (stopList.isEmpty()) return
        val currentStop = stopList[currentStopIndex]
        val sId = currentStop.optString("id", "")
        val fragment = PassengerListFragment.newInstance(tripId, sId)
        (activity as? BusActivity)?.replaceFragment(fragment)
    }

    private fun completeCurrentStop() {
        if (tripId.isEmpty() || stopList.isEmpty()) return
        val currentStop = stopList[currentStopIndex]
        val sId = currentStop.optString("id", "")
        if (sId.isBlank()) {
            Toast.makeText(requireContext(), "Stop id not available", Toast.LENGTH_SHORT).show()
            return
        }

        val lat = busMarker?.position?.latitude ?: currentStop.optDouble("latitude", 0.0)
        val lng = busMarker?.position?.longitude ?: currentStop.optDouble("longitude", 0.0)

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val params = mapOf("latitude" to lat.toString(), "longitude" to lng.toString())
                val response = BusApiClient.apiService.completeStop(tripId = tripId, stopId = sId, params = params)
                withContext(Dispatchers.Main) {
                    if (response.isSuccessful) {
                        Toast.makeText(requireContext(), "Stop completed", Toast.LENGTH_SHORT).show()
                        // advance to next stop in UI
                        if (stopList.isNotEmpty()) {
                            currentStopIndex = (currentStopIndex + 1) % stopList.size
                            updateNavStopUI()
                        }
                        // refresh trip details and manifest
                        loadTripDetails()
                    } else {
                        Toast.makeText(requireContext(), "Failed to complete stop", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Network error", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun formatTime12Hr(timeStr: String?): String {
        if (timeStr.isNullOrBlank() || timeStr.equals("null", ignoreCase = true)) return "06:30 AM"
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

    override fun onDestroy() {
        try { tts?.shutdown() } catch (_: Exception) {}
        super.onDestroy()
    }
}
