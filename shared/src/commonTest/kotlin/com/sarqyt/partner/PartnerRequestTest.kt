package com.sarqyt.partner

import androidx.lifecycle.ViewModelStore
import com.sarqyt.api.MerchantDto
import com.sarqyt.api.MerchantOrderDto
import com.sarqyt.api.MerchantStateResponse
import com.sarqyt.model.Category
import com.sarqyt.model.Listing
import com.sarqyt.model.MerchantReviews
import com.sarqyt.model.OrderStatus
import com.sarqyt.model.Review
import com.sarqyt.network.SarqytApi
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class PartnerRequestTest {
    private val headers = headersOf(HttpHeaders.ContentType, "application/json")
    private val listing = Listing(101, "test", "Test", Category.CAFE, lat = 43.2, lng = 76.9,
        bagsLeft = 3, bagsTotal = 5, price = 900, oldPrice = 1800, pickupTime = "Завтра, 09:00 – 10:00",
        address = "Test address", description = "Box", imageUrl = "https://test/photo")
    private val dashboard = MerchantStateResponse(MerchantDto("test", "Test", Category.CAFE, "almaty", "Test address"), listOf(listing), emptyList())

    private suspend fun TestScope.withPartner(handler: MockRequestHandler, block: suspend (PartnerViewModel) -> Unit) {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val client = HttpClient(MockEngine(handler)) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; encodeDefaults = true }) }
        }
        val api = SarqytApi("https://partner.test", { "test-session" }, client)
        val store = ViewModelStore()
        try {
            val vm = PartnerViewModel(initialToken = "test-session", apiOverride = api)
            store.put("partner", vm)
            vm.state.first { !it.loading }
            block(vm)
        } finally {
            store.clear()
            api.close()
            Dispatchers.resetMain()
        }
    }

    @Test fun dashboardRestoresWhenPayoutsAreUnavailableAndPayoutsCanRetry() = runTest {
        val paths = mutableListOf<String>()
        var payoutsAvailable = false
        withPartner({ request ->
            paths += request.url.encodedPath
            when (request.url.encodedPath) {
                "/api/v1/merchant/me" -> respond(Json.encodeToString(dashboard), headers = headers)
                "/api/v1/merchant/payouts" -> if (payoutsAvailable)
                    respond("""{"gross":0,"commission":0,"net":0,"closedOrders":0}""", headers = headers)
                else respond("""{"error":"INTERNAL","message":"Unavailable"}""", HttpStatusCode.ServiceUnavailable, headers)
                else -> error("Unexpected request: ${request.url}")
            }
        }) { vm ->
            assertEquals(dashboard, vm.state.value.dashboard)
            assertEquals(listOf("/api/v1/merchant/me"), paths)
            assertTrue(vm.state.value.error.isBlank())
            vm.loadPayouts()
            vm.state.first { !it.loading }
            assertNotNull(vm.state.value.dashboard)
            assertNull(vm.state.value.payouts)
            assertTrue(vm.state.value.error.isNotBlank())
            payoutsAvailable = true
            vm.loadPayouts()
            vm.state.first { !it.loading }
            assertNotNull(vm.state.value.payouts)
            assertTrue(vm.state.value.error.isBlank())
        }
    }

    @Test fun failedEditKeepsOriginalAndOnlyAcceptedEditSignalsDialogClosure() = runTest {
        var rejectEdit = true
        var dashboardReads = 0
        val updated = listing.copy(description = "Saved", bagsTotal = 7, bagsLeft = 5)
        withPartner({ request ->
            when (request.url.encodedPath) {
                "/api/v1/merchant/me" -> {
                    dashboardReads++
                    check(dashboardReads == 1) { "Successful edit must not depend on a second dashboard request" }
                    respond(Json.encodeToString(dashboard), headers = headers)
                }
                "/api/v1/merchant/listings/101" -> if (rejectEdit)
                    respond("""{"error":"VALIDATION","message":"Проверьте количество"}""", HttpStatusCode.BadRequest, headers)
                else respond(Json.encodeToString(updated), headers = headers)
                else -> error("Unexpected request: ${request.url}")
            }
        }) { vm ->
            vm.updateListing(listing, "", "Saved", "https://test/photo", 900, 1800, 7, "09:00", "10:00")
            vm.state.first { !it.loading }
            assertEquals(0, vm.state.value.listingEditRevision)
            assertEquals(listing, vm.state.value.dashboard!!.listings.single())
            assertEquals("Проверьте количество", vm.state.value.error)
            rejectEdit = false
            vm.updateListing(listing, "", "Saved", "https://test/photo", 900, 1800, 7, "09:00", "10:00")
            vm.state.first { !it.loading }
            assertEquals(1, vm.state.value.listingEditRevision)
            assertEquals(updated, vm.state.value.dashboard!!.listings.single())
            assertTrue(vm.state.value.error.isBlank())
            assertEquals(1, dashboardReads)
        }
    }

    @Test fun acceptedReplyUsesServerResultWithoutAnotherReviewLoad() = runTest {
        val review = Review("r1", "test", rating = 5, text = "Great")
        val accepted = review.copy(merchantReply = "Спасибо!", repliedAt = 1234)
        var reviewReads = 0
        withPartner({ request ->
            when (request.url.encodedPath) {
                "/api/v1/merchant/me" -> respond(Json.encodeToString(dashboard), headers = headers)
                "/api/v1/merchant/reviews" -> {
                    reviewReads++
                    check(reviewReads == 1) { "Accepted reply must not require another review load" }
                    respond(Json.encodeToString(MerchantReviews("test", 5f, 1, listOf(review))), headers = headers)
                }
                "/api/v1/merchant/reviews/r1/reply" -> respond(Json.encodeToString(accepted), headers = headers)
                else -> error("Unexpected request: ${request.url}")
            }
        }) { vm ->
            vm.loadReviews()
            vm.state.first { !it.loading }
            vm.replyToReview("r1", "  Спасибо!  ")
            vm.state.first { !it.loading }
            assertEquals(accepted, vm.state.value.reviews!!.reviews.single())
            assertTrue(vm.state.value.error.isBlank())
            assertTrue(vm.state.value.notice.isNotBlank())
            assertEquals(1, reviewReads)
        }
    }

    @Test fun missingContractIsDifferentFromFailedContractLoad() = runTest {
        var contractStatus = HttpStatusCode.ServiceUnavailable
        withPartner({ request ->
            when (request.url.encodedPath) {
                "/api/v1/merchant/me" -> respond(Json.encodeToString(dashboard), headers = headers)
                "/api/v1/merchant/contract" -> respond("{}", contractStatus, headers)
                else -> error("Unexpected request: ${request.url}")
            }
        }) { vm ->
            vm.loadContract()
            vm.state.first { !it.loading }
            assertFalse(vm.state.value.contractLoaded)
            assertTrue(vm.state.value.error.isNotBlank())
            contractStatus = HttpStatusCode.NotFound
            vm.loadContract()
            vm.state.first { !it.loading }
            assertTrue(vm.state.value.contractLoaded)
            assertNull(vm.state.value.contract)
            assertTrue(vm.state.value.error.isBlank())
            contractStatus = HttpStatusCode.ServiceUnavailable
            vm.loadContract()
            vm.state.first { !it.loading }
            assertFalse(vm.state.value.contractLoaded)
        }
    }

    @Test fun acceptedAccountActionsDoNotDependOnFollowUpReads() = runTest {
        var dashboardReads = 0
        val pickedUp = MerchantOrderDto("o1", 101, "123456", "Guest", 900, OrderStatus.PICKED_UP, "09:00 – 10:00", "Today")
        val noShow = pickedUp.copy(id = "o2", status = OrderStatus.NO_SHOW)
        val merchant = dashboard.merchant.copy(name = "Saved name", address = "Saved address")
        withPartner({ request ->
            when (request.url.encodedPath) {
                "/api/v1/merchant/me" -> {
                    check(++dashboardReads == 1) { "Accepted actions must not depend on extra dashboard reads" }
                    respond(Json.encodeToString(dashboard), headers = headers)
                }
                "/api/v1/merchant/orders/pickup" -> respond(Json.encodeToString(pickedUp), headers = headers)
                "/api/v1/merchant/orders/o2/no-show" -> respond(Json.encodeToString(noShow), headers = headers)
                "/api/v1/merchant/listings/101" -> respond("{}", headers = headers)
                "/api/v1/merchant/profile" -> respond(Json.encodeToString(merchant), headers = headers)
                else -> error("Unexpected follow-up request: ${request.url}")
            }
        }) { vm ->
            vm.pickup("123456")
            vm.state.first { !it.loading }
            assertEquals(1, vm.state.value.pickupRevision)
            assertEquals(pickedUp, vm.state.value.dashboard!!.orders.single())
            assertTrue(vm.state.value.error.isBlank())
            vm.noShow("o2")
            vm.state.first { !it.loading }
            assertEquals(listOf(pickedUp, noShow), vm.state.value.dashboard!!.orders)
            assertTrue(vm.state.value.error.isBlank())
            vm.withdrawListing(101)
            vm.state.first { !it.loading }
            assertTrue(vm.state.value.dashboard!!.listings.isEmpty())
            assertTrue(vm.state.value.error.isBlank())
            vm.saveProfile("Saved name", "Saved address", "", "", "", "", "")
            vm.state.first { !it.loading }
            assertEquals(merchant, vm.state.value.dashboard!!.merchant)
            assertTrue(vm.state.value.error.isBlank())
            assertEquals(1, dashboardReads)
        }
    }
}
