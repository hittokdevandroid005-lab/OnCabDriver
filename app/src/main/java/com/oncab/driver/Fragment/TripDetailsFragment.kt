package com.oncab.driver.Fragment

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.camera2.CameraCharacteristics
import android.location.Location
import android.net.Uri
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
import com.oncab.driver.ui.main.BusActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class TripDetailsFragment : Fragment(), OnMapReadyCallback {

    private var _binding: FragmentTripDetailsBinding? = null
    private val binding get() = _binding!!

    private var googleMap: GoogleMap? = null
    private var busMarker: Marker? = null
    private var busGeofenceCircle: Circle? = null
    private var routePolyline: Polyline? = null
    private var fusedLocationClient: FusedLocationProviderClient? = null

    private var tts: TextToSpeech? = null
    private var isUsingFrontCamera = false
    private var tripId: String = ""
    private var assignmentId: String = ""
    private var currentStatus: String = "Scheduled"
    private var activeBookingId: String = ""

    private var stopList = ArrayList<JSONObject>()
    private var currentStopIndex = 0
    private var isScanningActive = false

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
        tts = TextToSpeech(requireContext()) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
            }
        }
    }

    private fun speak(text: String) {
        try {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "tts_shuttle")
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

    private fun showEmbeddedScanner() {
        val screenWidth = resources.displayMetrics.widthPixels
        val preferredWidth = ((screenWidth * 0.38f).coerceAtMost(260f)).toInt().coerceAtLeast(180)
        val preferredHeight = ((resources.displayMetrics.heightPixels * 0.24f).coerceAtMost(230f)).toInt().coerceAtLeast(180)
        val params = binding.cardEmbeddedScannerWindow.layoutParams
        params.width = preferredWidth
        params.height = preferredHeight
        binding.cardEmbeddedScannerWindow.layoutParams = params

        val cameraSettings = CameraSettings()
        cameraSettings.requestedCameraId = if (isUsingFrontCamera) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        binding.embeddedBarcodeScanner.cameraSettings = cameraSettings

        binding.cardEmbeddedScannerWindow.visibility = View.VISIBLE
        binding.embeddedBarcodeScanner.decodeContinuous(object : BarcodeCallback {
            override fun barcodeResult(result: BarcodeResult?) {
                result?.text?.let { code ->
                    if (!isScanningActive) {
                        isScanningActive = true
                        handleScannedQrCode(code)
                    }
                }
            }
        })
        binding.embeddedBarcodeScanner.resume()
    }

    private fun hideEmbeddedScanner() {
        binding.embeddedBarcodeScanner.pause()
        binding.cardEmbeddedScannerWindow.visibility = View.GONE
        isScanningActive = false
    }

    private fun buildRoadRouteUrl(stops: List<LatLng>): String? {
        if (stops.size < 2) return null

        val origin = stops.first()
        val destination = stops.last()
        val waypoints = if (stops.size > 2) stops.subList(1, stops.size - 1) else emptyList()
        val apiKey = getString(R.string.google_maps_key)
        val builder = StringBuilder("https://maps.googleapis.com/maps/api/directions/json?")
            .append("origin=").append(Uri.encode("${origin.latitude},${origin.longitude}"))
            .append("&destination=").append(Uri.encode("${destination.latitude},${destination.longitude}"))
            .append("&mode=driving")
            .append("&key=").append(apiKey)

        if (waypoints.isNotEmpty()) {
            val waypointString = waypoints.joinToString("|") { "${it.latitude},${it.longitude}" }
            builder.append("&waypoints=").append(Uri.encode(waypointString))
        }

        return builder.toString()
    }

    private fun decodePolyline(encoded: String): List<LatLng> {
        val points = ArrayList<LatLng>()
        var index = 0
        val len = encoded.length
        var lat = 0
        var lng = 0

        while (index < len) {
            var shift = 0
            var result = 0
            var b: Int
            do {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)

            val dlat = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lat += dlat

            shift = 0
            result = 0
            do {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)

            val dlng = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lng += dlng
            points.add(LatLng(lat.toDouble() / 1E5, lng.toDouble() / 1E5))
        }

        return points
    }

    private fun drawRoadRoute(stops: List<LatLng>) {
        val map = googleMap ?: return
        val url = buildRoadRouteUrl(stops) ?: return

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            var routePoints = emptyList<LatLng>()
            try {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                connection.requestMethod = "GET"
                val responseCode = connection.responseCode
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    val reader = BufferedReader(InputStreamReader(connection.inputStream))
                    val content = reader.readText()
                    reader.close()
                    val json = JSONObject(content)
                    val routes = json.optJSONArray("routes") ?: JSONArray()
                    if (routes.length() > 0) {
                        val polyline = routes.getJSONObject(0).optJSONObject("overview_polyline")?.optString("points")
                        if (!polyline.isNullOrEmpty()) {
                            routePoints = decodePolyline(polyline)
                        }
                    }
                }
                connection.disconnect()
            } catch (_: Exception) {
            }

            withContext(Dispatchers.Main) {
                if (routePoints.isNotEmpty()) {
                    routePolyline?.remove()
                    routePolyline = map.addPolyline(
                        PolylineOptions()
                            .addAll(routePoints)
                            .width(12f)
                            .color(Color.parseColor("#3B82F6"))
                            .geodesic(false)
                    )
                }
            }
        }
    }

    private fun handleScannedQrCode(code: String) {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val params = mutableMapOf<String, String>(
                    "boarding_pass_code" to code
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
                    isScanningActive = false
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Network error scanning ticket", Toast.LENGTH_SHORT).show()
                    isScanningActive = false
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

                // Fetch dynamic routes from POST /api2/bus/routes to get full stop lat/lng coordinates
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

    private fun plotMapRoute() {
        val map = googleMap ?: return
        map.clear()
        routePolyline = null

        if (stopList.isEmpty()) return

        val routePoints = ArrayList<LatLng>()
        val builder = LatLngBounds.Builder()

        for (i in 0 until stopList.size) {
            val stop = stopList[i]
            val lat = stop.optDouble("latitude", 22.5726)
            val lng = stop.optDouble("longitude", 88.4331)
            val pos = LatLng(lat, lng)
            val name = stop.optString("stop_name", "Stop ${i + 1}")

            routePoints.add(pos)
            builder.include(pos)

            val markerHue = if (i == 0) BitmapDescriptorFactory.HUE_GREEN else if (i == stopList.size - 1) BitmapDescriptorFactory.HUE_RED else BitmapDescriptorFactory.HUE_AZURE
            map.addMarker(
                MarkerOptions()
                    .position(pos)
                    .title("${i + 1}. $name")
                    .icon(BitmapDescriptorFactory.defaultMarker(markerHue))
            )
        }

        if (routePoints.size >= 2) {
            drawRoadRoute(routePoints)
        } else {
            routePolyline = map.addPolyline(
                PolylineOptions()
                    .addAll(routePoints)
                    .width(12f)
                    .color(Color.parseColor("#3B82F6"))
                    .geodesic(true)
            )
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
                        showBoardingConfirmedPopup("Rider PIN Verified", 1)
                        speak("Boarding confirmed")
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
