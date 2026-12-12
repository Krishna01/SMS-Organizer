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

@Serializable
data object ManageOtpsRoute

@Serializable
data object StarredRoute

@Serializable
data object ArchivedRoute

@Serializable
data object BackupRoute

@Serializable
data object DeletedRoute

@Serializable
data object BlockedRoute

@Serializable
data object SettingsDefaultSmsRoute

@Serializable
data object SettingsAppearanceRoute

@Serializable
data object SettingsCategoryOverridesRoute

@Serializable
data object SettingsAboutRoute
