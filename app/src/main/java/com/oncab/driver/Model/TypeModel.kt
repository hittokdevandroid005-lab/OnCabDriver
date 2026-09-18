package com.oncab.driver.Model

data class TypeModel(
    var id: String? = null,
    var name: String? = null
) {
    override fun toString(): String {
        return name ?: ""
    }
}
