package com.oncab.driver.Classes

object DLValidator {
    @JvmStatic
    fun isValidDrivingLicence(dlNumber: String?): Boolean {
        if (dlNumber == null) return false

        // 1. Clean the input: Users often type spaces or hyphens (e.g., "MH-04 2010...").
        // This removes all spaces and hyphens, and forces it to UPPERCASE.
        val cleanedDL = dlNumber.replace("[\\s-]".toRegex(), "").uppercase()

        // 2. The Regex rule for exactly 15 characters
        // ^[A-Z]{2}      -> Starts with 2 letters (State)
        // [0-9]{2}       -> Followed by 2 digits (RTO)
        // (19|20)[0-9]{2}-> Followed by a valid year starting with 19 or 20 (e.g., 1999, 2024)
        // [0-9]{7}$      -> Ends with exactly 7 digits (Sequence)
        val dlRegex = "^[A-Z]{2}[0-9]{2}(19|20)[0-9]{2}[0-9]{7}$"

        // 3. Test the cleaned string against the regex
        return cleanedDL.matches(dlRegex.toRegex())
    }
}
