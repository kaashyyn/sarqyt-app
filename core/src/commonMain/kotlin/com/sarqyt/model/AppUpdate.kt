package com.sarqyt.model

import com.sarqyt.api.ServerInfo
import kotlinx.serialization.Serializable

const val SARQYT_APP_STORE_URL = "https://apps.apple.com/kz/app/sarqyt-app/id6803882511"

@Serializable
data class IosLookupResponse(val results: List<PublishedIosRelease> = emptyList())

@Serializable
data class PublishedIosRelease(
    val trackId: Long = 0,
    val bundleId: String = "",
    val version: String = "",
    val minimumOsVersion: String = "",
    val releaseNotes: String = "",
)

data class AppUpdate(
    val version: String,
    val required: Boolean,
    val storeUrl: String,
    val notes: List<String>,
)

/** Pure policy shared by runtime and regression tests; dismissal affects the dialog, not availability. */
fun resolveAppUpdate(
    current: String,
    platform: String,
    info: ServerInfo? = null,
    publishedIos: PublishedIosRelease? = null,
    osVersion: String = "",
    language: String = "ru",
): AppUpdate? {
    val ios = platform == "ios"
    if (!ios && platform != "android") return null
    val published = publishedIos?.takeIf { it.trackId == 6803882511L && it.bundleId == "com.sarqytapp" }
    // Do not send older devices to a release they cannot install.
    if (ios && published != null && isOlderVersion(osVersion, published.minimumOsVersion)) return null
    // The legacy shared version can be an Android-only release: never infer an iOS release from it.
    val minimum = if (ios) info?.minIosAppVersion.orEmpty()
        else (info?.minAndroidAppVersion ?: info?.minAppVersion).orEmpty()
    val configuredLatest = if (ios) info?.latestIosAppVersion.orEmpty()
        else (info?.latestAndroidAppVersion ?: info?.latestAppVersion).orEmpty()
    val latest = if (ios && published != null) published.version else configuredLatest
    // When Apple responds, even an accidental server setting cannot force an unpublished build.
    val required = isOlderVersion(current, minimum) &&
        (!ios || published == null || !isOlderVersion(published.version, minimum))
    val target = if (isOlderVersion(latest, minimum) && required) minimum else latest.ifBlank { minimum }
    if (!isOlderVersion(current, target)) return null
    val url = if (ios) SARQYT_APP_STORE_URL else info?.playStoreUrl.orEmpty()
    if (!url.startsWith("https://play.google.com/store/apps/details?") && !ios) return null
    val serverNotes = when (language) {
        "kz" -> info?.appUpdateNotesKz
        "en" -> info?.appUpdateNotesEn
        else -> info?.appUpdateNotesRu
    }.orEmpty().ifEmpty { info?.appUpdateNotesRu.orEmpty() }
    val notes = if (ios && target != configuredLatest) {
        published?.releaseNotes.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }.take(6)
    } else serverNotes
    return AppUpdate(target, required, url, notes)
}
