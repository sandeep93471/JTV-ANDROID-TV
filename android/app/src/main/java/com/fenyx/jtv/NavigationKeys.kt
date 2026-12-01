package com.fenyx.jtv

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable data object Main : NavKey
@Serializable data object Settings : NavKey
@Serializable data object Login : NavKey
@Serializable data object Search : NavKey
/** [catchup]: replay that programme instead of live (null = live; older saved stacks have none). */
@Serializable data class Player(
    val channelIndex: Int,
    val group: String? = null,
    val catchup: com.fenyx.jtv.data.CatchupRequest? = null,
) : NavKey
@Serializable data object Guide : NavKey

// ── On Demand (premium providers) ──
@Serializable data object Ott : NavKey
@Serializable data class OttCatalog(val providerId: String, val providerName: String) : NavKey
@Serializable data class OttItem(val providerId: String, val contentId: String, val title: String) : NavKey
/** VOD play args — VodParams flattened (NavKey must be @Serializable). */
@Serializable data class OttPlayer(
    val playableId: String,
    val streamType: String = "provider",
    val providerId: String = "",
    val contentId: String = "",
    val subCategoryId: String = "",
    val title: String = "",
) : NavKey
