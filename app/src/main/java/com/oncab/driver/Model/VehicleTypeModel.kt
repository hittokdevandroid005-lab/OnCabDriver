package com.oncab.driver.Model

data class VehicleTypeModel(
    var id: String? = null,
    var name: String? = null
) {
    override fun toString(): String {
        return name ?: ""
    }
}
