package com.oncab.driver.Classes

import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import com.oncab.driver.ui.wallet.*
import com.oncab.driver.ui.registration.*
import com.oncab.driver.ui.referral.*
import com.oncab.driver.ui.misc.*
import com.oncab.driver.ui.booking.*
import com.oncab.driver.ui.main.*

object RegistrationFlowManager {

    fun getNextActivity(activity: AppCompatActivity): Intent? {
        val sharedPrefs = activity.getSharedPreferences("loginPref", Context.MODE_PRIVATE)
        val vehicleTypeId = sharedPrefs.getString("vehicle_type_id", "4") ?: "4"

        val flow = getFlowForVehicleType(vehicleTypeId)

        val currentIndex = flow.indexOf(activity::class.java)
        if (currentIndex == -1 || currentIndex == flow.size - 1) {
            return null
        }

        // For E-Rickshaw (vehicle type 2), check if we need to skip certain activities
        if (vehicleTypeId == "2") {
            val nextActivityClass = findNextNonSkippedActivity(activity, flow, currentIndex, sharedPrefs)
            if (nextActivityClass == null) return null

            val intent = Intent(activity, nextActivityClass)
            passExtras(activity, intent)
            sharedPrefs.edit().putString("pending_registration_activity", nextActivityClass.name).commit()
            return intent
        }
        
        val nextActivityClass = flow[currentIndex + 1]
        val intent = Intent(activity, nextActivityClass)
        passExtras(activity, intent)
        sharedPrefs.edit().putString("pending_registration_activity", nextActivityClass.name).commit()
        return intent
    }

    /**
     * For E-Rickshaw (vehicle type 2), find the next activity that should not be skipped.
     * If BlueBook was skipped, also skip InsuranceNumberPhoto and PurchaseExpiry.
     */
    private fun findNextNonSkippedActivity(
        activity: AppCompatActivity,
        flow: List<Class<out AppCompatActivity>>,
        currentIndex: Int,
        sharedPrefs: android.content.SharedPreferences
    ): Class<out AppCompatActivity>? {
        var nextIndex = currentIndex + 1
        if (nextIndex < flow.size) {
            return flow[nextIndex]
        }
        return null // End of flow
    }

    fun isActivityRequiredForVehicleType(activityClassName: String, vehicleTypeId: String): Boolean {
        val flow = getFlowForVehicleType(vehicleTypeId)
        return flow.any { it.name == activityClassName }
    }

    /**
     * Check if a specific activity is optional for the given vehicle type.
     * Optional steps (like in E-Rickshaw ID 2) will show a "Skip" button.
     */
    fun isActivityOptional(activityClass: Class<out AppCompatActivity>, vehicleTypeId: String): Boolean {
        if (vehicleTypeId != "2") return false

        // Per chart: ID 2 has Optional (Skip) for BlueBook
        return activityClass == BlueBookActivity::class.java
    }

    /**
     * Called when the user skips an activity in the E-Rickshaw flow.
     * Handles skip navigation and sets appropriate flags.
     */
    fun skipActivity(activity: AppCompatActivity): Intent? {
        val sharedPrefs = activity.getSharedPreferences("loginPref", Context.MODE_PRIVATE)
        val vehicleTypeId = sharedPrefs.getString("vehicle_type_id", "4") ?: "4"

        if (vehicleTypeId != "2") return null

        // If BlueBook is being skipped, set the flag so Insurance & PurchaseExpiry are also skipped
        if (activity is BlueBookActivity) {
            sharedPrefs.edit().putBoolean("erickshaw_bluebook_skipped", true).apply()
        }

        val flow = getFlowForVehicleType(vehicleTypeId)
        val currentIndex = flow.indexOf(activity::class.java)
        if (currentIndex == -1 || currentIndex == flow.size - 1) return null

        val nextActivityClass = findNextNonSkippedActivity(activity, flow, currentIndex, sharedPrefs)
            ?: return null

        val intent = Intent(activity, nextActivityClass)
        passExtras(activity, intent)
        sharedPrefs.edit().putString("pending_registration_activity", nextActivityClass.name).apply()
        return intent
    }

    /**
     * Reset E-Rickshaw skip flags. Call this when starting a fresh registration.
     */
    fun resetSkipFlags(context: Context) {
        context.getSharedPreferences("loginPref", Context.MODE_PRIVATE)
            .edit()
            .remove("erickshaw_bluebook_skipped")
            .apply()
    }

    private fun passExtras(activity: AppCompatActivity, intent: Intent) {
        val prefsManager = PrefsManager(activity)
        
        val carId = activity.intent.getStringExtra("car_id")
            ?.takeIf { it.isNotEmpty() && it != "null" }
            ?: prefsManager.carId
            
        val driverId = activity.intent.getStringExtra("driver_id")
            ?.takeIf { it.isNotEmpty() && it != "null" }
            ?: prefsManager.driverId
            
        val phone = activity.intent.getStringExtra("phone")
            ?: activity.intent.getStringExtra("mobile")
            ?: prefsManager.phone

        if (carId.isNotEmpty()) intent.putExtra("car_id", carId)
        if (driverId.isNotEmpty()) intent.putExtra("driver_id", driverId)
        if (phone.isNotEmpty()) {
            intent.putExtra("phone", phone)
            intent.putExtra("mobile", phone)
        }
    }

    private fun getFlowForVehicleType(vehicleTypeId: String): List<Class<out AppCompatActivity>> {
        return when (vehicleTypeId) {
            "1" -> getTwoWheelerFlow()   // Bike is 1
            "2" -> getERikshawFlow()     // E-Rickshaw is 2
            "3" -> getAutoFlow()         // Auto is 3
            "5" -> getRikshawFlow()      // Rickshaw is 5
            "6" -> getUnifiedFlow()      // Bus is 6
            "4" -> getFourWheelerFlow()  // Car (Sedan/Mini/SUV) is 4
            else -> getFourWheelerFlow()
        }
    }

    private fun getUnifiedFlow(): List<Class<out AppCompatActivity>> {
        return listOf(
            DriverDetailsActivity::class.java,
            AadharCardActivity::class.java,
            ModelDetailsActivity::class.java,
            CarPictureActivity::class.java,
            BlueBookActivity::class.java,
            OwnerDetailsActivity::class.java
        )
    }

    private fun getERikshawFlow(): List<Class<out AppCompatActivity>> {
        // ID 2 (E-Rickshaw) Flow: Includes steps but some are Optional as per request
        return listOf(
            DriverDetailsActivity::class.java,
            AadharCardActivity::class.java,
            ModelDetailsActivity::class.java,
            CarPictureActivity::class.java,
            BlueBookActivity::class.java,            // Optional
            OwnerDetailsActivity::class.java
        )
    }

    private fun getFourWheelerFlow(): List<Class<out AppCompatActivity>> = getUnifiedFlow()
    private fun getTwoWheelerFlow(): List<Class<out AppCompatActivity>> = getUnifiedFlow()
    private fun getAutoFlow(): List<Class<out AppCompatActivity>> = getUnifiedFlow()

    private fun getRikshawFlow(): List<Class<out AppCompatActivity>> {
        // ID 5 (Rickshaw) Flow: Minimal steps as per chart (DriverDetails -> AadharCard -> OwnerDetails)
        return listOf(
            DriverDetailsActivity::class.java,
            AadharCardActivity::class.java,
            OwnerDetailsActivity::class.java
        )
    }
}


