package com.oncab.driver.Activity

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.oncab.driver.R
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

open class BaseActivity : AppCompatActivity() {

    private val logoutReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "com.oncab.driver.ACTION_LOGOUT") {
                android.util.Log.e("BASE_ACTIVITY", "Logout broadcast received. Redirecting to Login.")
                handleUnauthorizedRedirect()
            }
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupWindowInsets()

        // Register for session expiry events
        val filter = IntentFilter("com.oncab.driver.ACTION_LOGOUT")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(logoutReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(logoutReceiver, filter)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try { unregisterReceiver(logoutReceiver) } catch (e: Exception) {}
    }

    private fun handleUnauthorizedRedirect() {
        // PROFESSIONAL: Stop background tracking immediately
        val serviceIntent = Intent(this, com.oncab.driver.Classes.LocationService::class.java).apply {
            action = com.oncab.driver.Classes.AppData.ACTION_STOP_LOCATION_SERVICE
        }
        startService(serviceIntent)

        // Best effort: notify server we are logging out and checking out
        val sharedPreferences = getSharedPreferences("loginPref", Context.MODE_PRIVATE)
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isNotEmpty()) {
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val checkoutParams = mapOf("driver_id" to driverId, "id" to driverId, "type" to "checkout")
                    com.oncab.driver.Network.ApiClient.apiService.postForm(com.oncab.driver.Network.Urls.drivercheckingcheckout, checkoutParams)
                } catch (_: Exception) {}
                try {
                    com.oncab.driver.Network.ApiClient.apiService.driverLogout(driverId)
                } catch (_: Exception) {}
            }
        }

        // Invalidate session and clear preferences
        val sessionManager = com.oncab.driver.Classes.SessionManager(this)
        sessionManager.invalidateSessionAndClearPrefs(this)

        // Clear activity stack and go to Login
        val intent = Intent(this, com.oncab.driver.Auth.LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("session_expired", true)
            putExtra("session_expired_msg", "Your session has expired or was revoked from another device. Please log in again.")
        }
        startActivity(intent)
        finish()
    }

    open fun showAlert(message: String) {
        val view = layoutInflater.inflate(R.layout.dialog_message, null)

        val tvTitle = view.findViewById<TextView>(R.id.tvTitle)
        val tvMessage = view.findViewById<TextView>(R.id.tvMessage)
        val btnOk = view.findViewById<MaterialButton>(R.id.btnOk)

        tvTitle.text = "OnCab Partner"
        tvMessage.text = message

        val dialog = AlertDialog.Builder(this)
            .setView(view)
            .create()

        dialog.setCancelable(false)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        btnOk.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()

        val displayMetrics = resources.displayMetrics
        val width = (displayMetrics.widthPixels * 0.85).toInt()
        dialog.window?.setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun setupWindowInsets() {
        // Enforce a stable status bar appearance across all activities
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
            window.statusBarColor = ContextCompat.getColor(this, R.color.black)
        }

        // Ensure content doesn't drift under status bar on targetSdk 36
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
        }
    }

    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
        val original = super.getSharedPreferences(name, mode)
        return LoggingSharedPreferences(original)
    }

    class LoggingSharedPreferences(private val delegate: SharedPreferences) : SharedPreferences {

        override fun getAll(): MutableMap<String, *> {
            val result = delegate.all
            Log.d("PrefDebug", "📂 [GET ALL] -> $result")
            return result
        }

        override fun getString(key: String, defValue: String?): String? {
            val rawValue = delegate.all[key]
            val result = when (rawValue) {
                is String -> rawValue
                is Boolean -> if (rawValue) "true" else "false"
                is Int -> rawValue.toString()
                is Long -> rawValue.toString()
                is Float -> rawValue.toString()
                else -> defValue
            }
            Log.d("PrefDebug", "🔑 [GET STRING] key=\"$key\" -> \"$result\"")
            return result
        }

        override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? {
            val result = delegate.getStringSet(key, defValues)
            Log.d("PrefDebug", "🔑 [GET STRING SET] key=\"$key\" -> $result")
            return result
        }

        override fun getInt(key: String, defValue: Int): Int {
            val result = delegate.getInt(key, defValue)
            Log.d("PrefDebug", "🔑 [GET INT] key=\"$key\" -> $result")
            return result
        }

        override fun getLong(key: String, defValue: Long): Long {
            val result = delegate.getLong(key, defValue)
            Log.d("PrefDebug", "🔑 [GET LONG] key=\"$key\" -> $result")
            return result
        }

        override fun getFloat(key: String, defValue: Float): Float {
            val result = delegate.getFloat(key, defValue)
            Log.d("PrefDebug", "🔑 [GET FLOAT] key=\"$key\" -> $result")
            return result
        }

        override fun getBoolean(key: String, defValue: Boolean): Boolean {
            val result = delegate.getBoolean(key, defValue)
            Log.d("PrefDebug", "🔑 [GET BOOLEAN] key=\"$key\" -> $result")
            return result
        }

        override fun contains(key: String): Boolean {
            val result = delegate.contains(key)
            Log.d("PrefDebug", "❓ [CONTAINS] key=\"$key\" -> $result")
            return result
        }

        override fun edit(): SharedPreferences.Editor {
            return LoggingEditor(delegate.edit())
        }

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            delegate.registerOnSharedPreferenceChangeListener(listener)
        }

        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            delegate.unregisterOnSharedPreferenceChangeListener(listener)
        }

        class LoggingEditor(private val delegate: SharedPreferences.Editor) : SharedPreferences.Editor {
            override fun putString(key: String, value: String?): SharedPreferences.Editor {
                Log.d("PrefDebug", "📝 [PUT STRING] key=\"$key\", value=\"$value\"")
                delegate.putString(key, value)
                return this
            }

            override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor {
                Log.d("PrefDebug", "📝 [PUT STRING SET] key=\"$key\", values=$values")
                delegate.putStringSet(key, values)
                return this
            }

            override fun putInt(key: String, value: Int): SharedPreferences.Editor {
                Log.d("PrefDebug", "📝 [PUT INT] key=\"$key\", value=$value")
                delegate.putInt(key, value)
                return this
            }

            override fun putLong(key: String, value: Long): SharedPreferences.Editor {
                Log.d("PrefDebug", "📝 [PUT LONG] key=\"$key\", value=$value")
                delegate.putLong(key, value)
                return this
            }

            override fun putFloat(key: String, value: Float): SharedPreferences.Editor {
                Log.d("PrefDebug", "📝 [PUT FLOAT] key=\"$key\", value=$value")
                delegate.putFloat(key, value)
                return this
            }

            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor {
                Log.d("PrefDebug", "📝 [PUT BOOLEAN] key=\"$key\", value=$value")
                delegate.putBoolean(key, value)
                return this
            }

            override fun remove(key: String): SharedPreferences.Editor {
                Log.d("PrefDebug", "🗑️ [REMOVE] key=\"$key\"")
                delegate.remove(key)
                return this
            }

            override fun clear(): SharedPreferences.Editor {
                Log.d("PrefDebug", "🧹 [CLEAR]")
                delegate.clear()
                return this
            }

            override fun commit(): Boolean {
                Log.d("PrefDebug", "💾 [COMMIT] - changes saved")
                return delegate.commit()
            }

            override fun apply() {
                Log.d("PrefDebug", "💾 [APPLY] - changes scheduled")
                delegate.apply()
            }
        }
    }
}
