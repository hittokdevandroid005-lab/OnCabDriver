package com.oncab.driver.Classes

object VehicleNumberValidator {
    private val REG_NO_REGEX =
        Regex("^[A-Z]{2}[0-9]{1,2}[A-Z]{1,2}[0-9]{4}$")

    fun isValid(number: String): Boolean {
        val clean = number
            .replace("\\s".toRegex(), "")
            .uppercase()

        return REG_NO_REGEX.matches(clean)
    }
}