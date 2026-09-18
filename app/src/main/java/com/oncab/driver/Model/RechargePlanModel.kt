package com.oncab.driver.Model

data class RechargePlanModel(
//    var id: String? = null,
//    var name: String? = null,
//    var amount: String? = null,
//    var description: String? = null,
//    var validity: String? = null

    var id: String = "",
    var name: String = "",
    var amount: String = "",
    var netAmount: String = "",
    var gst: String = "",
    var gstAmount: String = "",
    var gstType: String = "",
    var description: String = "",
    var validityDay: String = "",
    var validityHours: String = "",
    var offerAvailable: String = ""
)