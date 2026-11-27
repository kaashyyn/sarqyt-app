package com.sarqyt.model

import com.sarqyt.api.ServerInfo
import kotlinx.serialization.json.Json
import kotlin.test.*

class AppUpdateTest {
    private fun release(version: String = "1.2.2", os: String = "15.0") = PublishedIosRelease(
        trackId = 6803882511L, bundleId = "com.sarqytapp", version = version, minimumOsVersion = os,
    )
    private fun info() = ServerInfo(false, false, playStoreUrl = "https://play.google.com/store/apps/details?id=com.sarqyt")

    @Test fun nextPublishedIosReleaseIsFoundWithoutServerConfiguration() {
        val update = resolveAppUpdate("1.2.1", "ios", publishedIos = release(), osVersion = "18.0")!!
        assertEquals("1.2.2", update.version)
        assertEquals(SARQYT_APP_STORE_URL, update.storeUrl)
        assertFalse(update.required)
    }

    @Test fun installedAndTestFlightVersionsDoNotOfferAnOlderStoreBuild() {
        assertNull(resolveAppUpdate("1.2.2", "ios", publishedIos = release()))
        assertNull(resolveAppUpdate("1.3.0", "ios", publishedIos = release()))
    }

    @Test fun androidReleaseCannotTriggerAnIosPrompt() {
        assertNull(resolveAppUpdate("1.2.1", "ios", info().copy(latestAppVersion = "9.0", minAppVersion = "9.0")))
        assertNotNull(resolveAppUpdate("1.2.1", "android", info().copy(latestAndroidAppVersion = "1.3.0")))
    }

    @Test fun mandatoryUpdateTargetsNewestAvailableRelease() {
        val update = resolveAppUpdate("1.2.1", "ios", info().copy(minIosAppVersion = "1.2.2"), release("1.3.0"))!!
        assertTrue(update.required)
        assertEquals("1.3.0", update.version)
    }

    @Test fun unpublishedMinimumNeverBlocksUser() {
        assertNull(resolveAppUpdate("1.2.1", "ios", info().copy(minIosAppVersion = "9.0"), release("1.2.1")))
    }

    @Test fun unsupportedIosAndWrongApplicationAreIgnored() {
        assertNull(resolveAppUpdate("1.2.1", "ios", publishedIos = release(os = "19.0"), osVersion = "18.7"))
        assertNull(resolveAppUpdate("1.2.1", "ios", publishedIos = release().copy(bundleId = "com.other")))
    }

    @Test fun legacyAndEmptyResponsesRemainCompatible() {
        val old = Json.decodeFromString<ServerInfo>("""{"paymentsSimulated":false,"smsSimulated":false}""")
        assertNull(resolveAppUpdate("1.2.1", "ios", old))
        assertTrue(Json.decodeFromString<IosLookupResponse>("""{"results":[]}""").results.isEmpty())
        assertNull(resolveAppUpdate("1.2.1", "android", info().copy(latestAppVersion = "9.0", latestAndroidAppVersion = "")))
    }

    @Test fun malformedVersionsCannotBlockOrDowngrade() {
        for (bad in listOf("bad", "1..2", "999999999999.1", "-1", "1.x", "")) {
            assertFalse(isOlderVersion("1.2.1", bad))
            assertFalse(isOlderVersion(bad, "2.0"))
        }
        assertTrue(isOlderVersion("0.1", "2147483647.0"))
    }

    private fun partnerRelease(version: String) = PublishedIosRelease(
        trackId = 6808230695L, bundleId = "com.sarqytapp.partner", version = version, minimumOsVersion = "15.0",
    )

    @Test fun partnerIsForcedOnlyByItsOwnMinimum() {
        val customerOnly = info().copy(minIosAppVersion = "9.0", minAndroidAppVersion = "9.0", minAppVersion = "9.0")
        assertNull(resolveAppUpdate("1.1.0", "ios", customerOnly, partnerRelease("1.1.0"), app = StoreApp.PARTNER))
        assertNull(resolveAppUpdate("1.1.0", "android", customerOnly, app = StoreApp.PARTNER))

        val ios = resolveAppUpdate("1.1.0", "ios", info().copy(minPartnerIosAppVersion = "1.1.1"),
            partnerRelease("1.1.1"), osVersion = "18.0", app = StoreApp.PARTNER)!!
        assertTrue(ios.required)
        assertEquals(SARQYT_PARTNER_APP_STORE_URL, ios.storeUrl)

        val android = resolveAppUpdate("1.1.0", "android", info().copy(minPartnerAndroidAppVersion = "1.1.1"), app = StoreApp.PARTNER)!!
        assertTrue(android.required)
        assertEquals(SARQYT_PARTNER_PLAY_STORE_URL, android.storeUrl)
    }

    @Test fun partnerIgnoresCustomerReleaseAndUnpublishedMinimum() {
        assertNull(resolveAppUpdate("1.1.0", "ios", info(), release("1.3.0"), app = StoreApp.PARTNER))
        assertNull(resolveAppUpdate("1.1.0", "ios", info().copy(minPartnerIosAppVersion = "1.1.1"),
            partnerRelease("1.1.0"), app = StoreApp.PARTNER))
    }

    @Test fun storeLinkMustBeActionable() {
        assertNull(resolveAppUpdate("1.0", "android", info().copy(latestAppVersion = "2.0", playStoreUrl = "")))
    }
}
