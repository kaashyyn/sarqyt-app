package com.sarqyt.model

import com.sarqyt.api.ServerInfo
import kotlinx.serialization.Serializable

const val SARQYT_APP_STORE_URL = "https://apps.apple.com/kz/app/sarqyt-app/id6803882511"
const val SARQYT_PARTNER_APP_STORE_URL = "https://apps.apple.com/kz/app/sarqyt-partner/id6808230695"
const val SARQYT_PARTNER_PLAY_STORE_URL = "https://play.google.com/store/apps/details?id=com.sarqytapp.partner"

/** Карточка приложения в App Store: по ней сверяем ответ Apple, чтобы чужой релиз не стал нашим. */
enum class StoreApp(val trackId: Long, val bundleId: String) {
    CUSTOMER(6803882511L, "com.sarqytapp"),
    PARTNER(6808230695L, "com.sarqytapp.partner"),
}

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
    app: StoreApp = StoreApp.CUSTOMER,
): AppUpdate? {
    val ios = platform == "ios"
    if (!ios && platform != "android") return null
    val partner = app == StoreApp.PARTNER
    val published = publishedIos?.takeIf { it.trackId == app.trackId && it.bundleId == app.bundleId }
    // Do not send older devices to a release they cannot install.
    if (ios && published != null && isOlderVersion(osVersion, published.minimumOsVersion)) return null
    // The legacy shared version can be an Android-only release: never infer an iOS release from it.
    // Кабинет партнёра живёт своими релизами: общие параметры покупательского
    // приложения к нему не относятся, иначе минимум для витрины запер бы кассу.
    val minimum = when {
        partner && ios -> info?.minPartnerIosAppVersion.orEmpty()
        partner -> info?.minPartnerAndroidAppVersion.orEmpty()
        ios -> info?.minIosAppVersion.orEmpty()
        else -> (info?.minAndroidAppVersion ?: info?.minAppVersion).orEmpty()
    }
    val configuredLatest = when {
        partner && ios -> ""
        partner -> info?.latestPartnerAndroidAppVersion.orEmpty()
        ios -> info?.latestIosAppVersion.orEmpty()
        else -> (info?.latestAndroidAppVersion ?: info?.latestAppVersion).orEmpty()
    }
    val latest = if (ios && published != null) published.version else configuredLatest
    // When Apple responds, even an accidental server setting cannot force an unpublished build.
    val required = isOlderVersion(current, minimum) &&
        (!ios || published == null || !isOlderVersion(published.version, minimum))
    val target = if (isOlderVersion(latest, minimum) && required) minimum else latest.ifBlank { minimum }
    if (!isOlderVersion(current, target)) return null
    val url = when {
        partner && ios -> SARQYT_PARTNER_APP_STORE_URL
        partner -> SARQYT_PARTNER_PLAY_STORE_URL
        ios -> SARQYT_APP_STORE_URL
        else -> info?.playStoreUrl.orEmpty()
    }
    if (!url.startsWith("https://play.google.com/store/apps/details?") && !ios) return null
    // Серверный «Что нового» написан про витрину, партнёру он не про него.
    val serverNotes = if (partner) emptyList() else when (language) {
        "kz" -> info?.appUpdateNotesKz
        "en" -> info?.appUpdateNotesEn
        else -> info?.appUpdateNotesRu
    }.orEmpty().ifEmpty { info?.appUpdateNotesRu.orEmpty() }
    val notes = if (ios && target != configuredLatest) {
        published?.releaseNotes.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }.take(6)
    } else serverNotes
    return AppUpdate(target, required, url, notes)
}
