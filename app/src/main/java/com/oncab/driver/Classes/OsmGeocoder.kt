package com.oncab.driver.Classes

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

object OsmGeocoder {

    private val cache = HashMap<String, String>()

    fun getAddressFromLocation(context: Context, lat: Double, lng: Double): String {
        val key = String.format(Locale.US, "%.4f,%.4f", lat, lng)
        synchronized(cache) {
            if (cache.containsKey(key)) {
                return cache[key] ?: ""
            }
        }

        return try {
            // First attempt native Android Geocoder
            val geocoder = android.location.Geocoder(context, Locale.getDefault())
            val addresses = geocoder.getFromLocation(lat, lng, 1)
            if (!addresses.isNullOrEmpty() && !addresses[0].getAddressLine(0).isNullOrBlank()) {
                val addr = addresses[0].getAddressLine(0)
                synchronized(cache) { cache[key] = addr }
                return addr
            }

            // Fallback to Free OpenStreetMap Nominatim Reverse Geocoding
            val urlStr = String.format(Locale.US, "https://nominatim.openstreetmap.org/reverse?format=json&lat=%.6f&lon=%.6f&zoom=18&addressdetails=1", lat, lng)
            val url = URL(urlStr)
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("User-Agent", "OnCabDriver/1.0")
            conn.connectTimeout = 4000
            conn.readTimeout = 4000

            if (conn.responseCode == 200) {
                val reader = BufferedReader(InputStreamReader(conn.inputStream))
                val sb = StringBuilder()
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    sb.append(line)
                }
                reader.close()

                val json = JSONObject(sb.toString())
                val displayName = json.optString("display_name", "")
                if (displayName.isNotBlank()) {
                    synchronized(cache) { cache[key] = displayName }
                    return displayName
                }
            }
            ""
        } catch (e: Exception) {
            Log.e("OsmGeocoder", "Error in reverse geocoding: ${e.message}")
            ""
        }
    }
}
