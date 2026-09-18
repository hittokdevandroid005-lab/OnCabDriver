package com.oncab.driver.Model

import com.google.firebase.database.IgnoreExtraProperties

@IgnoreExtraProperties
data class CommunityChatMessage(
    var messageId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    var message: String = "",
    val imageUrl: String = "",
    val timestamp: Long = 0
)
