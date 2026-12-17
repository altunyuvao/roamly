package com.roamly.app.model

import java.time.Instant

data class ChatMessage(val id: String, val fromMe: Boolean, val body: String, val createdAt: Instant)

/** The latest message with one travel buddy, and how many of their messages are still unread. */
data class Conversation(
    val partnerId: String,
    val partnerName: String,
    val lastBody: String,
    val lastAt: Instant,
    val lastFromMe: Boolean,
    val unread: Int,
)
