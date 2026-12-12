package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object InboxRoute

@Serializable
data class ChatRoute(
    val threadId: Long,
    val address: String,
    val initialDraft: String = ""
)

@Serializable
data class ComposeRoute(
    val prefillAddress: String = "",
    val prefillBody: String = ""
)

@Serializable
data object SettingsRoute
