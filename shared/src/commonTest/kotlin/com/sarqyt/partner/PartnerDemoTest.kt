package com.sarqyt.partner

import androidx.lifecycle.ViewModelStore
import com.sarqyt.api.ContractStatus
import com.sarqyt.api.SavedPosition
import com.sarqyt.model.ListingKind
import com.sarqyt.model.OrderStatus
import com.sarqyt.ui.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.*

class PartnerDemoTest {
    private fun demo(): PartnerViewModel {
        // No usable backend: mutations must complete synchronously without any token.
        AppConfig.apiBaseUrl = "http://127.0.0.1:9"
        return PartnerViewModel(initialToken = null, preview = true)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun signedOutStartsWithIntroduction() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val vm = PartnerViewModel(initialToken = null)
            store.put("partner", vm)
            runCurrent()
            val state = vm.state.value
            assertNull(state.dashboard)
            assertFalse(state.demo)
            assertFalse(state.hasSavedSession)
            assertFalse(state.loginOpen)
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    @Test fun publicationEditingAndWithdrawalStayInDemo() {
        val vm = demo()
        val original = vm.state.value.dashboard!!
        vm.publishListing("Sample", "Only on this device", "https://example.invalid/photo.jpg", 900, 1800, 3, "2026-09-10", "20:00", "22:00", ListingKind.ITEM)
        val added = vm.state.value.dashboard!!.listings.last()
        assertEquals(original.listings.size + 1, vm.state.value.dashboard!!.listings.size)
        assertEquals("Sample", added.title)
        vm.updateListing(added, "Edited", "Contents", added.imageUrl, 800, 1600, 2, "20:00", "22:00")
        assertEquals("Edited", vm.state.value.dashboard!!.listings.last().title)
        assertEquals(2, vm.state.value.dashboard!!.listings.last().bagsLeft)
        vm.withdrawListing(added.id)
        assertEquals(original.listings, vm.state.value.dashboard!!.listings)
        assertTrue(vm.state.value.demo)
        assertFalse(vm.state.value.loginOpen)
        assertFalse(vm.state.value.hasSavedSession)
    }

    @Test fun savedPositionKeepsSelectedPublicationDayWhenEditedAndInHistory() {
        val vm = demo()
        val position = SavedPosition("tomorrow", "Box", photoUrl = "https://example.invalid/photo.jpg",
            price = 900, oldPrice = 1800, from = "09:00", to = "10:00")
        vm.savePosition(position)
        vm.publishPosition(position, 3, "2026-12-31")
        val today = vm.state.value.dashboard!!.listings.last()
        vm.publishPosition(position, 4, "2027-01-01")
        val tomorrow = vm.state.value.dashboard!!.listings.last()
        assertNotEquals(today.id, tomorrow.id)
        assertEquals("01.01.2027, 09:00 – 10:00", tomorrow.pickupTime)
        assertEquals(4, tomorrow.bagsTotal)
        vm.updateListing(tomorrow, tomorrow.title, tomorrow.description, tomorrow.imageUrl,
            tomorrow.price, tomorrow.oldPrice, 5, "09:30", "10:30")
        assertEquals("01.01.2027, 09:30 – 10:30", vm.state.value.dashboard!!.listings.last().pickupTime)
        vm.deletePosition(position.id)
        vm.loadPublicationHistory()
        val dates = vm.state.value.publicationHistory!!.entries.associate { it.listing.id to it.date }
        assertEquals("2026-12-31", dates[today.id])
        assertEquals("2027-01-01", dates[tomorrow.id])
        assertEquals(2, vm.state.value.publicationRevision)
    }

    @Test fun invalidQuantityDoesNotClosePublicationDialog() {
        val vm = demo()
        val before = vm.state.value.dashboard!!.listings
        val position = SavedPosition("box", "Box", photoUrl = "https://example.invalid/photo.jpg",
            price = 900, oldPrice = 1800, from = "09:00", to = "10:00")
        vm.publishPosition(position, 0, "2027-01-01")
        assertEquals(before, vm.state.value.dashboard!!.listings)
        assertEquals(0, vm.state.value.publicationRevision)
        assertTrue(vm.state.value.error.isNotBlank())
    }

    @Test fun pickupRequiresAnActiveSampleAndResetRestoresIt() {
        val vm = demo()
        val original = vm.state.value.dashboard!!
        vm.pickup("000000")
        assertEquals(original, vm.state.value.dashboard)
        assertTrue(vm.state.value.error.isNotBlank())
        vm.pickup("482731")
        assertEquals(OrderStatus.PICKED_UP, vm.state.value.dashboard!!.orders.first().status)
        assertEquals(1, vm.state.value.pickupRevision)
        vm.pickup("482731")
        assertEquals(1, vm.state.value.pickupRevision)
        vm.noShow("S-1047")
        assertEquals(OrderStatus.NO_SHOW, vm.state.value.dashboard!!.orders[1].status)
        vm.resetDemo()
        assertEquals(original, vm.state.value.dashboard)
        assertEquals(0, vm.state.value.pickupRevision)
    }

    @Test fun profileReviewsQrAndSigningRemainLocal() {
        val vm = demo()
        vm.replyToReview("r2", "Local reply")
        assertEquals("Local reply", vm.state.value.reviews!!.reviews[1].merchantReply)
        vm.saveProfile("Local name", "Local address", "", "DEMO", "DEMO", "000000000000", "Sample")
        assertEquals("Local name", vm.state.value.dashboard!!.merchant.name)
        vm.loadQr()
        assertTrue(vm.state.value.pickupQr!!.url.startsWith("sarqyt-demo:"))
        vm.startMobileSign()
        assertEquals(ContractStatus.SIGNED, vm.state.value.contract!!.status)
        assertFalse(vm.state.value.contract!!.chainVerified)
        assertNull(vm.state.value.mobileSign)
        assertTrue(vm.state.value.notice.contains("Демо"))
        vm.loadPayouts(); vm.loadContract(); vm.loadReviews(); vm.refresh()
        assertFalse(vm.state.value.loginOpen)
        assertFalse(vm.state.value.hasSavedSession)
        assertTrue(vm.state.value.demo)
    }
}
