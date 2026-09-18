package com.oncab.driver.Model

data class IncentiveModel(
    val id: Int,
    val vehicle_type_id: Int,
    val name: String,
    val amount: String,
    val start_date: String,
    val end_date: String,
    val number: String,
    val desc: String,
    val status: String,
    val complete_trip: String = "0",
    val number_trip: String = "0",
    val remain_trip: String = "0",
    val can_claim: Boolean = false
)
