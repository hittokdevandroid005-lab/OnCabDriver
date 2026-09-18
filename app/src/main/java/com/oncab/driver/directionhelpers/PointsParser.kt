package com.oncab.driver.directionhelpers

import android.content.Context
import android.graphics.Color
import android.os.AsyncTask
import android.util.Log
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.PolylineOptions
import org.json.JSONObject
import java.util.*

class PointsParser(mContext: Context, private val directionMode: String) : AsyncTask<String?, Int?, PointsParser.ParserResult?>() {
    private val taskCallback: TaskLoadedCallback = mContext as TaskLoadedCallback

    class ParserResult(
        val routes: List<List<HashMap<String, String>>>?,
        val distance: String?,
        val duration: String?
    )

    // Parsing the data in non-ui thread
    @Deprecated("Deprecated in Java")
    override fun doInBackground(vararg jsonData: String?): ParserResult? {
        val jObject: JSONObject
        var routes: List<List<HashMap<String, String>>>? = null
        var distance: String? = null
        var duration: String? = null
        try {
            jObject = JSONObject(jsonData[0]!!)
            
            // Extract distance and duration from the first route and first leg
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

            val parser = DataParser()
            routes = parser.parse(jObject)
        } catch (e: Exception) {
            Log.e("PointsParser", "Error in doInBackground: ${e.message}")
            e.printStackTrace()
        }
        return ParserResult(routes, distance, duration)
    }

    // Executes in UI thread, after the parsing process
    @Deprecated("Deprecated in Java")
    override fun onPostExecute(result: ParserResult?) {
        var points: ArrayList<LatLng>
        var lineOptions: PolylineOptions? = null
        
        val routes = result?.routes
        
        // Traversing through all the routes
        if (routes != null) {
            for (i in routes.indices) {
                points = ArrayList()
                lineOptions = PolylineOptions()
                // Fetching i-th route
                val path = routes[i]
                // Fetching all the points in i-th route
                for (j in path.indices) {
                    val point = path[j]
                    val lat = point["lat"]!!.toDouble()
                    val lng = point["lng"]!!.toDouble()
                    val position = LatLng(lat, lng)
                    points.add(position)
                }
                // Adding all the points in the route to LineOptions
                lineOptions.addAll(points)
                
                // Using a thick Black color for the path as requested
                lineOptions.width(18f)
                lineOptions.color(Color.BLACK)
                lineOptions.geodesic(true)
                lineOptions.zIndex(100f)
            }
        }

        // Drawing polyline in the Google Map for the i-th route
        if (lineOptions != null) {
            taskCallback.onTaskDone(lineOptions, result?.distance, result?.duration)
        } else {
            Log.d("mylog", "without Polylines drawn")
            taskCallback.onTaskDone(null, result?.distance, result?.duration)
        }
    }
}
