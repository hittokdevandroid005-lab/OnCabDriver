package com.oncab.driver

import android.app.Application
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate
import com.google.firebase.FirebaseApp
import com.facebook.FacebookSdk
import com.facebook.appevents.AppEventsLogger
import com.google.android.gms.maps.MapsInitializer
import com.google.android.gms.maps.OnMapsSdkInitializedCallback
import com.oncab.driver.Network.ApiClient
import com.oncab.driver.Network.BusApiClient
import com.oncab.driver.Classes.SessionManager
import com.oncab.driver.Network.SessionValidationRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OnCabDriverApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        
        // Initialize ApiClient and SessionManager
        ApiClient.init(this)
        BusApiClient.init(this)

        // Initialize Firebase
        FirebaseApp.initializeApp(this)

        // Initialize Facebook SDK
        FacebookSdk.sdkInitialize(applicationContext)
        AppEventsLogger.activateApp(this)

        // Force light mode
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)

        // Initialize Google Maps to avoid blocking on main thread later
        MapsInitializer.initialize(applicationContext, MapsInitializer.Renderer.LATEST) { renderer ->
            when (renderer) {
                MapsInitializer.Renderer.LATEST -> Log.d("MAP_INIT", "The latest version of the renderer is used.")
                MapsInitializer.Renderer.LEGACY -> Log.d("MAP_INIT", "The legacy version of the renderer is used.")
                else -> Log.d("MAP_INIT", "An unknown version of the renderer is used.")
            }
        }

        // Cleanup: remove any legacy "token_error" strings
        val prefs = getSharedPreferences("loginPref", MODE_PRIVATE)
        val currentToken = prefs.getString("fcm_token", "")
        if (currentToken == "token_error") {
            prefs.edit().remove("fcm_token").remove("device_id").apply()
            Log.d("APP_CLEANUP", "Removed 'token_error' from SharedPreferences")
        }

        // Validate session on app start (Disabled for persistent one-time driver login)
        // validateSessionOnStart()
    }

    private fun validateSessionOnStart() {
        // Disabled: Session validation commented out to ensure one-time persistent login.
        /*
        val sessionManager = SessionManager(this)
        val sessionId = sessionManager.getSessionId()
        if (sessionManager.isLoggedIn() && !sessionId.isNullOrEmpty() && !sessionId.startsWith("session_")) {
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val response = ApiClient.apiService.validateSession(SessionValidationRequest(sessionId))
                    if (response.code() == 401) {
                        withContext(Dispatchers.Main) { 
                            sessionManager.clearSession() 
                            Log.e("SESSION_VALIDATION", "401 Unauthorized on start.")
                        }
                    } else if (response.isSuccessful && response.body()?.valid == true) {
                        response.body()?.data?.expires_at?.let { expiry ->
                            sessionManager.updateSessionExpiry(expiry)
                        }
                    }
                } catch (e: Exception) {
                    Log.w("SESSION_VALIDATION", "Error during validation: ${e.message}. Keeping session.")
                }
            }
        }
        */
    }
}
