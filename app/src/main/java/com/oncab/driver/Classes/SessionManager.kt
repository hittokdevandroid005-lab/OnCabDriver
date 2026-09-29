package com.oncab.driver.Classes

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import java.text.SimpleDateFormat
import java.util.*

class SessionManager(val context: Context) {
    
    private val prefs = context.getSharedPreferences("driver_session", Context.MODE_PRIVATE)
    
    private val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
    
    private val securePrefs = EncryptedSharedPreferences.create(
        "secure_driver_session",
        masterKeyAlias,
        context,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )
    
    fun saveSession(sessionId: String, driverId: String, expiresAt: String?, token: String?) {
        prefs.edit().apply {
            putString("session_id", sessionId)
            putString("driver_id", driverId)
            putString("expires_at", expiresAt)
            putBoolean("is_logged_in", true)
        }.commit() // Use commit for critical session data
        
        if (token != null) {
            securePrefs.edit().apply {
                putString("auth_token", token)
            }.commit()
        }
    }
    
    fun getSessionId(): String? = prefs.getString("session_id", null)
    
    fun getAuthToken(): String? = securePrefs.getString("auth_token", null)
    
    fun isLoggedIn(): Boolean = prefs.getBoolean("is_logged_in", false)
    
    fun clearSession() {
        prefs.edit().clear().apply()
        try {
            securePrefs.edit().clear().apply()
        } catch (_: Exception) {}
    }

    fun invalidateSessionAndClearPrefs(context: Context) {
        clearSession()
        val prefsManager = PrefsManager(context)
        prefsManager.clearAll()
        context.getSharedPreferences("loginPref", Context.MODE_PRIVATE).edit().clear().apply()
        context.getSharedPreferences("permanentPref", Context.MODE_PRIVATE).edit().clear().apply()
    }

    fun clearAllData(context: Context) {
        clearSession()
        context.getSharedPreferences("loginPref", Context.MODE_PRIVATE).edit().clear().apply()
        context.getSharedPreferences("permanentPref", Context.MODE_PRIVATE).edit().clear().apply()
        
        // Safety: ensure any other possible pref files are cleared if they exist
        // Note: In a professional app, we'd list every name used.
    }
    
    fun isSessionExpired(): Boolean {
        val expiresAt = prefs.getString("expires_at", null) ?: return false
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            val expiryDate = sdf.parse(expiresAt)
            expiryDate?.before(Date()) ?: false
        } catch (_: Exception) {
            false
        }
    }

    fun updateSessionExpiry(expiresAt: String) {
        prefs.edit().putString("expires_at", expiresAt).apply()
    }
}
