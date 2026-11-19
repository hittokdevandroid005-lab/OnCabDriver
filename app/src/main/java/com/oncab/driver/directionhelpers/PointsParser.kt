package com.oncab.driver.directionhelpers

import android.content.Context
import android.graphics.Color
import android.os.AsyncTask
import android.util.Log
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.PolylineOptions
import org.json.JSONObject
import java.util.*

class PointsParser(
    private val mContext: Context,
    private val directionMode: String,
    private val customCallback: TaskLoadedCallback? = null
) : AsyncTask<String?, Int?, PointsParser.ParserResult?>() {

    private val taskCallback: TaskLoadedCallback? = customCallback
        ?: (mContext as? TaskLoadedCallback)

    class ParserResult(
        val routes: List<List<HashMap<String, String>>>?,
        val distance: String?,
        val duration: String?
    )

    @Deprecated("Deprecated in Java")
    override fun doInBackground(vararg jsonData: String?): ParserResult? {
        val jObject: JSONObject
        var routes: List<List<HashMap<String, String>>>? = null
        var distance: String? = null
        var duration: String? = null
        try {
            if (jsonData.isNotEmpty() && !jsonData[0].isNullOrEmpty()) {
                jObject = JSONObject(jsonData[0]!!)

                // 1. OSRM Distance & Duration
                val osrmCode = jObject.optString("code", "")
                if (osrmCode.equals("Ok", true) || jObject.has("routes")) {
                    val jRoutes = jObject.optJSONArray("routes")
                    if (jRoutes != null && jRoutes.length() > 0) {
                        val routeObj = jRoutes.getJSONObject(0)
                        val distMeters = routeObj.optDouble("distance", 0.0)
                        val durSecs = routeObj.optDouble("duration", 0.0)

                        if (distMeters > 0) {
                            val km = distMeters / 1000.0
                            distance = String.format(Locale.US, "%.1f km", km)
                        }
                        if (durSecs > 0) {
                            val mins = (durSecs / 60.0).toInt()
                            duration = "$mins mins"
                        }
                    }
                }

                // 2. Google Directions Distance & Duration (Fallback)
                if (distance.isNullOrEmpty()) {
                    try {
                        val jRoutes = jObject.getJSONArray("routes")
                        if (jRoutes.length() > 0) {
                            val jLegs = jRoutes.getJSONObject(0).getJSONArray("legs")
                            if (jLegs.length() > 0) {
                                val leg = jLegs.getJSONObject(0)
                                distance = leg.getJSONObject("distance").getString("text")
                                duration = leg.getJSONObject("duration").getString("text")
                            }
                        }
                    } catch (e: Exception) {
                        Log.e("PointsParser", "Error parsing distance/duration: ${e.message}")
                    }
                }

                val parser = DataParser()
                routes = parser.parse(jObject)
            }
        } catch (e: Exception) {
            Log.e("PointsParser", "Error in doInBackground: ${e.message}")
            e.printStackTrace()
        }
        return ParserResult(routes, distance, duration)
    }

    @Deprecated("Deprecated in Java")
    override fun onPostExecute(result: ParserResult?) {
        var points: ArrayList<LatLng>
        var lineOptions: PolylineOptions? = null

        val routes = result?.routes

        if (routes != null) {
            for (i in routes.indices) {
                points = ArrayList()
                lineOptions = PolylineOptions()
                val path = routes[i]
                for (j in path.indices) {
                    val point = path[j]
                    val lat = point["lat"]?.toDoubleOrNull() ?: continue
                    val lng = point["lng"]?.toDoubleOrNull() ?: continue
                    val position = LatLng(lat, lng)
                    points.add(position)
                }
                lineOptions.addAll(points)
                lineOptions.width(14f)
                lineOptions.color(Color.parseColor("#3B82F6"))
                lineOptions.geodesic(true)
                lineOptions.zIndex(100f)
            }
        }

        if (lineOptions != null) {
            taskCallback?.onTaskDone(lineOptions, result?.distance, result?.duration)
        } else {
            Log.d("mylog", "without Polylines drawn")
            taskCallback?.onTaskDone(null, result?.distance, result?.duration)
        }
    }
}
