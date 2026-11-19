package com.oncab.driver.directionhelpers

import com.google.android.gms.maps.model.LatLng
import org.json.JSONArray
import org.json.JSONObject
import java.util.*

class DataParser {
    fun parse(jObject: JSONObject): List<List<HashMap<String, String>>> {
        val routes: MutableList<List<HashMap<String, String>>> = ArrayList()
        
        try {
            // 1. Check if response is from OSRM Free Routing API
            val osrmCode = jObject.optString("code", "")
            if (osrmCode.equals("Ok", ignoreCase = true) || jObject.has("routes")) {
                val jRoutes = jObject.optJSONArray("routes") ?: JSONArray()
                if (jRoutes.length() > 0) {
                    val firstRoute = jRoutes.getJSONObject(0)
                    val geomOpt = firstRoute.opt("geometry")
                    val path: MutableList<HashMap<String, String>> = ArrayList()

                    if (geomOpt is JSONObject) {
                        val coords = geomOpt.optJSONArray("coordinates") ?: JSONArray()
                        for (i in 0 until coords.length()) {
                            val coordArray = coords.optJSONArray(i) ?: continue
                            if (coordArray.length() >= 2) {
                                val lng = coordArray.optDouble(0, 0.0)
                                val lat = coordArray.optDouble(1, 0.0)
                                val hm = HashMap<String, String>()
                                hm["lat"] = lat.toString()
                                hm["lng"] = lng.toString()
                                path.add(hm)
                            }
                        }
                    } else if (geomOpt is String) {
                        val decoded = decodePoly(geomOpt)
                        for (p in decoded) {
                            val hm = HashMap<String, String>()
                            hm["lat"] = p.latitude.toString()
                            hm["lng"] = p.longitude.toString()
                            path.add(hm)
                        }
                    }

                    if (path.isNotEmpty()) {
                        routes.add(path)
                        return routes
                    }
                }
            }

            // 2. Google Directions API Parsing (Fallback)
            val status = jObject.optString("status")
            if (status == "OK") {
                val jRoutes = jObject.getJSONArray("routes")
                for (i in 0 until jRoutes.length()) {
                    val jLegs = (jRoutes[i] as JSONObject).getJSONArray("legs")
                    val path: MutableList<HashMap<String, String>> = ArrayList()
                    for (j in 0 until jLegs.length()) {
                        val jSteps = (jLegs[j] as JSONObject).getJSONArray("steps")
                        for (k in 0 until jSteps.length()) {
                            val polyline = (jSteps[k] as JSONObject).getJSONObject("polyline").getString("points")
                            val list = decodePoly(polyline)
                            for (l in list.indices) {
                                val hm = HashMap<String, String>()
                                hm["lat"] = list[l].latitude.toString()
                                hm["lng"] = list[l].longitude.toString()
                                path.add(hm)
                            }
                        }
                        routes.add(path)
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return routes
    }

    private fun decodePoly(encoded: String): List<LatLng> {
        val poly: MutableList<LatLng> = ArrayList()
        var index = 0
        val len = encoded.length
        var lat = 0
        var lng = 0
        while (index < len) {
            var b: Int
            var shift = 0
            var result = 0
            do {
                b = encoded[index++].code - 63
                result = result or (b and 0x1f shl shift)
                shift += 5
            } while (b >= 0x20)
            val dlat = if (result and 1 != 0) (result shr 1).inv() else result shr 1
            lat += dlat
            shift = 0
            result = 0
            do {
                b = encoded[index++].code - 63
                result = result or (b and 0x1f shl shift)
                shift += 5
            } while (b >= 0x20)
            val dlng = if (result and 1 != 0) (result shr 1).inv() else result shr 1
            lng += dlng
            val p = LatLng(lat.toDouble() / 1E5, lng.toDouble() / 1E5)
            poly.add(p)
        }
        return poly
    }
}
