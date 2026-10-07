package com.oncab.driver.Classes

object AppData {
    var ownerId: String = ""

    const val LOCATION_SERVICE_ID = 175
    const val ACTION_START_LOCATION_SERVICE = "startlocationservice"
    const val ACTION_STOP_LOCATION_SERVICE = "stoplocationservice"
    const val ACTION_TOGGLE_FLOATING_LOGO = "togglefloatinglogo"

    // Maps each activity to the step number the backend expects
    private val stepMap = mapOf(
        "ModelDetailsActivity" to "1",


        "BlueBookActivity" to "3",
        "EngineChasisActivity" to "3",
        "InsuranceNumberPhotoActivity" to "4",
        "PollutionPhotoActivity" to "4",
        "CarPictureActivity" to "2",
        "CarFitnessActivity" to "5",
        "TaxActivity" to "5",
        "PurchaseExpiryActivity" to "5",
        "GarageAddressActivity" to "6"
    )

    fun getVehicleParams(context: android.content.Context, carId: String): Map<String, String> {
        val sharedPreferences = context.getSharedPreferences("loginPref", android.content.Context.MODE_PRIVATE)
        val actualCarId = carId.takeIf { it.isNotEmpty() }
            ?: sharedPreferences.getString("car_id", "")?.takeIf { it.isNotEmpty() }
            ?: sharedPreferences.getString("vehicle_id", "") ?: ""
        
        val map = mutableMapOf<String, String>()

        // Auto-detect step from the calling activity
        val activityName = context::class.java.simpleName
        val step = stepMap[activityName]
        if (step != null) {
            map["step"] = step
        }

        // Driver ID
        val driverId = sharedPreferences.getString("driver_id", "") ?: ""
        if (driverId.isNotEmpty()) {
            map["driver_id"] = driverId
        }

        if (actualCarId.isNotEmpty()) {
            map["car_id"] = actualCarId
            map["vehicle_id"] = actualCarId
        }

        // Send the vehicle type as vehicle_type_id to ensure the backend can find the type
        val vehicleTypeId = sharedPreferences.getString("vehicle_type_id", "4")?.takeIf { it.isNotEmpty() } ?: "4"
        map["vehicle_type_id"] = vehicleTypeId
        
        // Only send car_type_id for Car (vehicle_type_id 4).
        // Other vehicle types (Bike, Auto, Rickshaw, E-Rickshaw) should NOT send this.
        if (vehicleTypeId == "4") {
            val carTypeId = sharedPreferences.getString("car_type_id", "") ?: ""
            if (carTypeId.isNotEmpty()) {
                map["car_type_id"] = carTypeId
            }
        }

        // Company & model details saved from ModelDetailsActivity
        val companyId = sharedPreferences.getString("company_id", "") ?: ""
        if (companyId.isNotEmpty()) map["company_id"] = companyId

        val modelId = sharedPreferences.getString("model_id", "") ?: ""
        if (modelId.isNotEmpty()) map["company_model"] = modelId

        val engineType = sharedPreferences.getString("engine_type", "") ?: ""
        if (engineType.isNotEmpty()) map["engine_type"] = engineType

        val requiredFields = mapOf(
            "car_color" to "PENDING",
            "garage_address" to "PENDING",
            "car_engine_number" to "PENDING",
            "car_chassis_number" to "PENDING",
            "insurance_number" to "PENDING",
            "car_purchase_date" to "1 Jan 2000",
            "car_expired_date" to "1 Jan 2000",
            "pollution_expired_date" to "1 Jan 2000",
            "car_fitness_expired" to "1 Jan 2000"
        )

        for ((key, defaultVal) in requiredFields) {
            val actualValue = sharedPreferences.getString(key, "") ?: ""
            map[key] = if (actualValue.isNotEmpty()) actualValue else defaultVal
        }

        return map
    }

    fun getDummyImage(): ByteArray {
        val bitmap = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888)
        val bos = java.io.ByteArrayOutputStream()
        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bos)
        return bos.toByteArray()
    }
}
