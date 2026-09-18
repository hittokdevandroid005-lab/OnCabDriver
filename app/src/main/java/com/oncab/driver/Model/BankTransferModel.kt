package com.oncab.driver.Model

data class BankTransferModel(
    val id: String? = null,
    val amount: String? = null,
    val date: String? = null,
    val time: String? = null,
    val status: String? = null, // Success, Pending, Failed
    val method: String? = null, // Bank, UPI
    val holderName: String? = null,
    val transactionId: String? = null
)
