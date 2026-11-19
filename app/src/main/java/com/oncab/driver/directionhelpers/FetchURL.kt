package com.oncab.driver.directionhelpers

import android.content.Context
import android.os.AsyncTask
import android.util.Log
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

class FetchURL(
    private val mContext: Context,
    private val callback: TaskLoadedCallback? = null
) : AsyncTask<String, Void, String>() {

    private var directionMode = "driving"

    @Deprecated("Deprecated in Java")
    override fun doInBackground(vararg strings: String): String {
        var data = ""
        if (strings.size > 1) {
            directionMode = strings[1]
        }
        try {
            data = downloadUrl(strings[0])
            Log.d("mylog", "Background task data length: ${data.length}")
        } catch (e: Exception) {
            Log.d("Background Task", e.toString())
        }
        return data
    }

    @Deprecated("Deprecated in Java")
    override fun onPostExecute(s: String) {
        super.onPostExecute(s)
        val parserTask = PointsParser(mContext, directionMode, callback)
        parserTask.execute(s)
    }

    @Throws(IOException::class)
    private fun downloadUrl(strUrl: String): String {
        var data = ""
        var iStream: InputStream? = null
        var urlConnection: HttpURLConnection? = null
        try {
            val url = URL(strUrl)
            urlConnection = url.openConnection() as HttpURLConnection
            urlConnection.setRequestProperty("User-Agent", "OnCabDriverApp/1.0 (Linux; Android)")
            urlConnection.connectTimeout = 10000
            urlConnection.readTimeout = 10000
            urlConnection.connect()
            iStream = urlConnection.inputStream
            val br = BufferedReader(InputStreamReader(iStream))
            val sb = StringBuilder()
            var line: String?
            while (br.readLine().also { line = it } != null) {
                sb.append(line)
            }
            data = sb.toString()
            Log.d("mylog", "Downloaded OSRM Data: ${data.take(100)}...")
            br.close()
        } catch (e: Exception) {
            Log.d("mylog", "Exception downloading URL: $e")
        } finally {
            iStream?.close()
            urlConnection?.disconnect()
        }
        return data
    }
}
