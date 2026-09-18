package com.oncab.driver.Model

data class EarningModel(
    var username: String? = null,
    var bookingId: String? = null,
    var amount: String? = null,
    var source: String? = null,
    var destination: String? = null,
    var status: String? = null,
    var date: String? = null,
    var sourceLat: String? = null,
    var sourceLong: String? = null,
    var destLat: String? = null,
    var destLong: String? = null
)
