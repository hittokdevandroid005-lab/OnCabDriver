package com.oncab.driver.Classes

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/**
 * PROFESSIONAL PREFS MANAGER
 * Centralized file for all SharedPreferences data access across the project.
 */
class PrefsManager(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    private val permanentPrefs: SharedPreferences = context.getSharedPreferences(PERMANENT_PREF_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREF_NAME = "loginPref"
        private const val PERMANENT_PREF_NAME = "permanentPref"

        // AUTH KEYS
        private const val KEY_DRIVER_ID = "driver_id"
        private const val KEY_ID = "id"
        private const val KEY_DRIVER_NAME = "driver_name"
        private const val KEY_DRIVER_EMAIL = "driver_email"
        private const val KEY_PHONE = "Phone"
        private const val KEY_IS_LOGIN = "isLogin"
        private const val KEY_FCM_TOKEN = "fcm_token"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DRIVER_USER_ID = "driver_user_id"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_IS_CUSTOMER = "is_customer"
        private const val KEY_IS_DRIVER = "is_driver"
        private const val KEY_REFERRAL_ID = "referralId"
        private const val KEY_DRIVER_ADDRESS = "driver_address"
        private const val KEY_DRIVER_TYPE_ID = "driver_type_id"

        // STATUS KEYS
        private const val KEY_ONLINE_STATUS = "online_status"
        private const val KEY_APPROVAL_STATUS = "approval_status"
        private const val KEY_IS_APPROVED = "is_approved"
        private const val KEY_HAS_CLAIMED_OFFER = "has_claimed_signup_offer"
        private const val KEY_VALIDITY_EXPIRY = "validity_expiry_timestamp"
        private const val KEY_HAS_SEEN_ROM_WARNING = "has_seen_rom_warning"
        private const val KEY_GARAGE_ADDRESS = "garage_address"

        // VEHICLE KEYS
        private const val KEY_VEHICLE_TYPE_ID = "vehicle_type_id"
        private const val KEY_CAR_TYPE_ID = "car_type_id"
        private const val KEY_CAR_ID = "car_id"
        private const val KEY_VEHICLE_ID = "vehicle_id"

        // ACTIVE TRIP KEYS
        private const val KEY_CURRENT_ORDER_ID = "current_order_id"
        private const val KEY_TRIP_STATUS = "current_trip_status"
        private const val KEY_CUSTOMER_ID = "customer_user_id"
        private const val KEY_SOURCE = "source"
        private const val KEY_DESTINATION = "destination"
        private const val KEY_DRIVER_STACK_ID = "driver_stack_id"
        private const val KEY_USER_MOBILE = "user_mobile"
        private const val KEY_NAME = "name"
        
        // TRIP COORDINATES
        private const val KEY_S_LAT = "s_lat"
        private const val KEY_S_LONG = "s_long"
        private const val KEY_D_LAT = "d_lat"
        private const val KEY_D_LONG = "d_long"
        
        // TRIP PRICING
        private const val KEY_AMOUNT = "amount"
        private const val KEY_PAYABLE_AMOUNT = "payable_amount"
        private const val KEY_ORIGINAL_AMOUNT = "original_amount"
        private const val KEY_DISCOUNT_AMOUNT = "discount_amount"
        private const val KEY_PAYMENT_TYPE = "payment_type"

        // REGISTRATION KEYS
        private const val KEY_PENDING_REG_ACTIVITY = "pending_registration_activity"
        private const val KEY_BLUEBOOK_SKIPPED = "erickshaw_bluebook_skipped"

        // LOCATION KEYS
        private const val KEY_LAT = "latitude"
        private const val KEY_LNG = "longitude"
    }

    // --- DRIVER AUTH DATA ---
    var driverId: String
        get() {
            val id = prefs.getString(KEY_DRIVER_ID, "")?.takeIf { it.isNotEmpty() }
                ?: prefs.getString(KEY_ID, "") ?: ""
            return if (id == "null") "" else id
        }
        set(value) {
            prefs.edit().apply {
                putString(KEY_DRIVER_ID, value)
                putString(KEY_ID, value)
            }.commit() // Use commit for critical auth data
        }

    var driverName: String
        get() = prefs.getString(KEY_DRIVER_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DRIVER_NAME, value).apply()

    var driverEmail: String
        get() = prefs.getString(KEY_DRIVER_EMAIL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DRIVER_EMAIL, value).apply()

    var phone: String
        get() = prefs.getString(KEY_PHONE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PHONE, value).apply()

    var isLogin: Boolean
        get() {
            val storedValue = prefs.all[KEY_IS_LOGIN]
            return when (storedValue) {
                is Boolean -> storedValue
                is String -> storedValue.equals("Yes", true) || storedValue == "1" || storedValue.equals("true", true)
                is Int -> storedValue == 1
                else -> false
            }
        }
        set(value) {
            prefs.edit().putString(KEY_IS_LOGIN, if (value) "Yes" else "No").commit()
        }

    var fcmToken: String
        get() = prefs.getString(KEY_FCM_TOKEN, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_FCM_TOKEN, value).apply()
            prefs.edit().putString(KEY_DEVICE_ID, value).apply()
        }
        
    var driverUserId: String
        get() = prefs.getString(KEY_DRIVER_USER_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DRIVER_USER_ID, value).apply()

    var userId: String
        get() = prefs.getString(KEY_USER_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_USER_ID, value).apply()
        
    var isCustomer: String
        get() = prefs.getString(KEY_IS_CUSTOMER, "") ?: ""
        set(value) = prefs.edit().putString(KEY_IS_CUSTOMER, value).apply()
        
    var isDriver: String
        get() = prefs.getString(KEY_IS_DRIVER, "") ?: ""
        set(value) = prefs.edit().putString(KEY_IS_DRIVER, value).apply()

    var referralId: String
        get() = prefs.getString(KEY_REFERRAL_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_REFERRAL_ID, value).apply()

    var driverAddress: String
        get() = prefs.getString(KEY_DRIVER_ADDRESS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DRIVER_ADDRESS, value).apply()

    var driverTypeId: String
        get() = prefs.getString(KEY_DRIVER_TYPE_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DRIVER_TYPE_ID, value).apply()

    // --- STATUS ---
    var isOnline: Boolean
        get() = prefs.getString(KEY_ONLINE_STATUS, "") == "You are Online"
        set(value) = prefs.edit().putString(KEY_ONLINE_STATUS, if (value) "You are Online" else "You are Offline").apply()

    var approvalStatus: String
        get() = prefs.getString(KEY_APPROVAL_STATUS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_APPROVAL_STATUS, value).apply()

    var isApproved: Boolean
        get() = prefs.getBoolean(KEY_IS_APPROVED, false)
        set(value) = prefs.edit().putBoolean(KEY_IS_APPROVED, value).apply()

    var hasClaimedOffer: Boolean
        get() = prefs.getBoolean(KEY_HAS_CLAIMED_OFFER, false)
        set(value) = prefs.edit().putBoolean(KEY_HAS_CLAIMED_OFFER, value).apply()

    var validityExpiry: Long
        get() = prefs.getLong(KEY_VALIDITY_EXPIRY, 0L)
        set(value) = prefs.edit().putLong(KEY_VALIDITY_EXPIRY, value).apply()

    var hasSeenRomWarning: Boolean
        get() = prefs.getBoolean(KEY_HAS_SEEN_ROM_WARNING, false)
        set(value) = prefs.edit().putBoolean(KEY_HAS_SEEN_ROM_WARNING, value).apply()

    var garageAddress: String
        get() = prefs.getString(KEY_GARAGE_ADDRESS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_GARAGE_ADDRESS, value).apply()

    // --- VEHICLE ---
    var vehicleTypeId: String
        get() = prefs.getString(KEY_VEHICLE_TYPE_ID, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_VEHICLE_TYPE_ID, value).apply()
            permanentPrefs.edit().putString(KEY_VEHICLE_TYPE_ID, value).apply()
        }

    var carTypeId: String
        get() = prefs.getString(KEY_CAR_TYPE_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CAR_TYPE_ID, value).apply()

    var carId: String
        get() = prefs.getString(KEY_CAR_ID, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_CAR_ID, value).apply()
            prefs.edit().putString(KEY_VEHICLE_ID, value).apply()
        }

    // --- TRIP DATA ---
    var currentOrderId: String
        get() = prefs.getString(KEY_CURRENT_ORDER_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CURRENT_ORDER_ID, value).apply()

    var tripStatus: Int
        get() = prefs.getInt(KEY_TRIP_STATUS, 0)
        set(value) = prefs.edit().putInt(KEY_TRIP_STATUS, value).apply()

    var customerId: String
        get() = prefs.getString(KEY_CUSTOMER_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CUSTOMER_ID, value).apply()

    var source: String
        get() = prefs.getString(KEY_SOURCE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SOURCE, value).apply()

    var destination: String
        get() = prefs.getString(KEY_DESTINATION, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DESTINATION, value).apply()

    var driverStackId: String
        get() = prefs.getString(KEY_DRIVER_STACK_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DRIVER_STACK_ID, value).apply()

    var userMobile: String
        get() = prefs.getString(KEY_USER_MOBILE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_USER_MOBILE, value).apply()

    var customerName: String
        get() = prefs.getString(KEY_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_NAME, value).apply()

    var sLat: String
        get() = prefs.getString(KEY_S_LAT, "0.0") ?: "0.0"
        set(value) = prefs.edit().putString(KEY_S_LAT, value).apply()

    var sLong: String
        get() = prefs.getString(KEY_S_LONG, "0.0") ?: "0.0"
        set(value) = prefs.edit().putString(KEY_S_LONG, value).apply()

    var dLat: String
        get() = prefs.getString(KEY_D_LAT, "0.0") ?: "0.0"
        set(value) = prefs.edit().putString(KEY_D_LAT, value).apply()

    var dLong: String
        get() = prefs.getString(KEY_D_LONG, "0.0") ?: "0.0"
        set(value) = prefs.edit().putString(KEY_D_LONG, value).apply()

    var amount: String
        get() = prefs.getString(KEY_AMOUNT, "0") ?: "0"
        set(value) = prefs.edit().putString(KEY_AMOUNT, value).apply()

    var payableAmount: String
        get() = prefs.getString(KEY_PAYABLE_AMOUNT, "0") ?: "0"
        set(value) = prefs.edit().putString(KEY_PAYABLE_AMOUNT, value).apply()

    var originalAmount: String
        get() = prefs.getString(KEY_ORIGINAL_AMOUNT, "0") ?: "0"
        set(value) = prefs.edit().putString(KEY_ORIGINAL_AMOUNT, value).apply()

    var discountAmount: String
        get() = prefs.getString(KEY_DISCOUNT_AMOUNT, "0") ?: "0"
        set(value) = prefs.edit().putString(KEY_DISCOUNT_AMOUNT, value).apply()

    var paymentType: String
        get() = prefs.getString(KEY_PAYMENT_TYPE, "CASH") ?: "CASH"
        set(value) = prefs.edit().putString(KEY_PAYMENT_TYPE, value).apply()

    // --- REGISTRATION ---
    var pendingRegActivity: String
        get() = prefs.getString(KEY_PENDING_REG_ACTIVITY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PENDING_REG_ACTIVITY, value).apply()

    var erickshawBluebookSkipped: Boolean
        get() = prefs.getBoolean(KEY_BLUEBOOK_SKIPPED, false)
        set(value) = prefs.edit().putBoolean(KEY_BLUEBOOK_SKIPPED, value).apply()

    // --- LOCATION ---
    var lastLat: String
        get() = prefs.getString(KEY_LAT, "0.0") ?: "0.0"
        set(value) = prefs.edit().putString(KEY_LAT, value).apply()

    var lastLng: String
        get() = prefs.getString(KEY_LNG, "0.0") ?: "0.0"
        set(value) = prefs.edit().putString(KEY_LNG, value).apply()

    // --- HELPER METHODS ---
    fun extractOrderData(json: JSONObject): JSONObject? {
        val dataElement = json.opt("data") ?: return null
        val innerObj = when (dataElement) {
            is JSONObject -> dataElement
            is org.json.JSONArray -> if (dataElement.length() > 0) dataElement.optJSONObject(0) else null
            else -> null
        } ?: return null
        return innerObj.optJSONObject("order_details") ?: innerObj
    }

    fun restoreActiveOrderFromData(data: JSONObject): String {
        val orderId = (data.optString("order_id").takeIf { it.isNotEmpty() && it != "null" }
            ?: data.optString("id").takeIf { it.isNotEmpty() && it != "null" }
            ?: data.optString("booking_order_id").takeIf { it.isNotEmpty() && it != "null" }
            ?: data.optString("generate_order_id").takeIf { it.isNotEmpty() && it != "null" }
            ?: "").replace("#", "").replace("/", "").trim()

        if (orderId.isNotEmpty() && orderId != "null" && orderId != "0") {
            val nameStr = (data.optString("name").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("user_name").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("customer_name").takeIf { it.isNotEmpty() && it != "null" }
                ?: "Customer")

            val mobileStr = (data.optString("user_mobile").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("mobile").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("phone").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("driver_phone").takeIf { it.isNotEmpty() && it != "null" }
                ?: "")

            val sourceStr = (data.optString("source").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("pickup_address").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("s_address").takeIf { it.isNotEmpty() && it != "null" }
                ?: "")

            val destStr = (data.optString("destination").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("drop_address").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("d_address").takeIf { it.isNotEmpty() && it != "null" }
                ?: "")

            val amountStr = (data.optString("amount").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("total_amount").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("price").takeIf { it.isNotEmpty() && it != "null" }
                ?: "0")

            val sLatStr = (data.optString("source_lat").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("s_lat").takeIf { it.isNotEmpty() && it != "null" }
                ?: "0.0")

            val sLongStr = (data.optString("source_long").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("s_long").takeIf { it.isNotEmpty() && it != "null" }
                ?: "0.0")

            val dLatStr = (data.optString("destination_lat").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("d_lat").takeIf { it.isNotEmpty() && it != "null" }
                ?: "0.0")

            val dLongStr = (data.optString("destination_long").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("d_long").takeIf { it.isNotEmpty() && it != "null" }
                ?: "0.0")

            val stackId = (data.optString("driver_stack_id").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("stack_id").takeIf { it.isNotEmpty() && it != "null" }
                ?: "")

            val custId = (data.optString("user_id").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("customer_id").takeIf { it.isNotEmpty() && it != "null" }
                ?: "")

            val paymentTypeStr = (data.optString("payment_type").takeIf { it.isNotEmpty() && it != "null" }
                ?: data.optString("payment_mode").takeIf { it.isNotEmpty() && it != "null" }
                ?: "CASH")

            val statusStr = data.optString("status", "")
            var step = 0
            when {
                statusStr.contains("Start", ignoreCase = true) || statusStr == "2" -> step = 2
                statusStr.contains("Arriv", ignoreCase = true) || statusStr == "1" -> step = 1
                statusStr.contains("Accept", ignoreCase = true) || statusStr.contains("Receive", ignoreCase = true) || statusStr == "0" -> step = 0
            }

            prefs.edit().apply {
                putString(KEY_CURRENT_ORDER_ID, orderId)
                putString(KEY_NAME, nameStr)
                putString(KEY_USER_MOBILE, mobileStr)
                putString(KEY_SOURCE, sourceStr)
                putString(KEY_DESTINATION, destStr)
                putString(KEY_AMOUNT, amountStr)
                putString(KEY_S_LAT, sLatStr)
                putString(KEY_S_LONG, sLongStr)
                putString(KEY_D_LAT, dLatStr)
                putString(KEY_D_LONG, dLongStr)
                putString(KEY_PAYMENT_TYPE, paymentTypeStr)
                putInt(KEY_TRIP_STATUS, step)
                if (stackId.isNotEmpty()) putString(KEY_DRIVER_STACK_ID, stackId)
                if (custId.isNotEmpty()) putString(KEY_CUSTOMER_ID, custId)
            }.commit()
        }
        return orderId
    }

    fun clearAll() {
        prefs.edit().clear().apply()
        permanentPrefs.edit().clear().apply()
    }

    fun clearLoginState() {
       prefs.edit().apply {
           remove(KEY_DRIVER_ID)
           remove(KEY_ID)
           remove(KEY_DRIVER_NAME)
           remove(KEY_PHONE)
           remove(KEY_IS_LOGIN)
           remove(KEY_FCM_TOKEN)
           remove(KEY_DEVICE_ID)
           remove(KEY_DRIVER_USER_ID)
           remove(KEY_USER_ID)
           remove(KEY_IS_CUSTOMER)
           remove(KEY_IS_DRIVER)
           remove(KEY_REFERRAL_ID)
           remove(KEY_DRIVER_ADDRESS)
           remove(KEY_DRIVER_TYPE_ID)
           remove(KEY_ONLINE_STATUS)
           remove(KEY_APPROVAL_STATUS)
           remove(KEY_IS_APPROVED)
           remove(KEY_HAS_CLAIMED_OFFER)
           remove(KEY_VALIDITY_EXPIRY)
           remove(KEY_HAS_SEEN_ROM_WARNING)
           remove(KEY_GARAGE_ADDRESS)
           remove(KEY_VEHICLE_TYPE_ID)
           remove(KEY_CAR_TYPE_ID)
           remove(KEY_CAR_ID)
           remove(KEY_VEHICLE_ID)
           remove(KEY_CURRENT_ORDER_ID)
           remove(KEY_TRIP_STATUS)
           remove(KEY_CUSTOMER_ID)
           remove(KEY_SOURCE)
           remove(KEY_DESTINATION)
           remove(KEY_DRIVER_STACK_ID)
           remove(KEY_USER_MOBILE)
           remove(KEY_NAME)
           remove(KEY_S_LAT)
           remove(KEY_S_LONG)
           remove(KEY_D_LAT)
           remove(KEY_D_LONG)
           remove(KEY_AMOUNT)
           remove(KEY_PAYABLE_AMOUNT)
           remove(KEY_ORIGINAL_AMOUNT)
           remove(KEY_DISCOUNT_AMOUNT)
           remove(KEY_PAYMENT_TYPE)
           remove(KEY_PENDING_REG_ACTIVITY)
           remove(KEY_BLUEBOOK_SKIPPED)
           remove(KEY_LAT)
           remove(KEY_LNG)
       }.apply()
       permanentPrefs.edit().clear().apply()
    }

    /**
     * Use this method for custom fields not yet added to the manager
     */
    fun getString(key: String, def: String = ""): String = prefs.getString(key, def) ?: def
    fun putString(key: String, value: String) = prefs.edit().putString(key, value).apply()
    
    fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }
}
