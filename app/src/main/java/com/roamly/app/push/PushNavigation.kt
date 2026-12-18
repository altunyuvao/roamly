package com.roamly.app.push

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A chat the user asked to open by tapping a notification; the navigation host opens it once signed in. */
data class PendingChat(val partnerId: String, val partnerName: String)

object PushNavigation {
    const val EXTRA_PARTNER_ID = "push_partner_id"
    const val EXTRA_PARTNER_NAME = "push_partner_name"

    private val _pendingChat = MutableStateFlow<PendingChat?>(null)
    val pendingChat: StateFlow<PendingChat?> = _pendingChat.asStateFlow()

    fun open(partnerId: String, partnerName: String) {
        _pendingChat.value = PendingChat(partnerId, partnerName)
    }

    fun consumed() {
        _pendingChat.value = null
    }
}
