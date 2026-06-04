package com.sarqyt.repository

import com.sarqyt.model.Category
import com.sarqyt.model.Listing
import com.sarqyt.model.Order
import kotlinx.coroutines.delay

interface ListingRepository {
    suspend fun getListings(category: Category): List<Listing>
    suspend fun createOrder(listingId: Int, userId: String): Order
}

// Mock implementation — replace with real Ktor HTTP client calls to GCP Cloud Run
class MockListingRepository : ListingRepository {

    private val seed = listOf(
        Listing(
            id = 1, name = "Salam Bro", category = Category.FASTFOOD,
            lat = 43.2492, lng = 76.9416, bagsLeft = 4,
            price = 1200, oldPrice = 3800, pickupTime = "21:00 – 22:30",
            address = "Абылай хана, 113",
            description = "Внутри сюрприза могут быть сочные куриные или говяжьи бургеры, хрустящий фри и соусы. Идеально для плотного вечернего перекуса.",
            imageUrl = "https://images.unsplash.com/photo-1568901346375-23c9450c58cd?auto=format&fit=crop&w=600&q=80"
        ),
        Listing(
            id = 2, name = "Six Coffee & Wine", category = Category.BAKERY,
            lat = 43.2524, lng = 76.9397, bagsLeft = 2,
            price = 1500, oldPrice = 4500, pickupTime = "20:00 – 21:00",
            address = "Желтоксан, 115",
            description = "Премиальная выпечка: миндальные круассаны, краффины, тарты или сытные панини, которые не продались за день.",
            imageUrl = "https://images.unsplash.com/photo-1509440159596-0249088772ff?auto=format&fit=crop&w=600&q=80"
        ),
        Listing(
            id = 3, name = "Кафе «Неделька»", category = Category.CAFE,
            lat = 43.2435, lng = 76.9546, bagsLeft = 5,
            price = 1300, oldPrice = 4000, pickupTime = "19:00 – 21:00",
            address = "Абая, 19",
            description = "Домашняя кулинария высшего качества. В пакете могут оказаться свежие салаты, гарниры и мясные блюда сегодняшнего приготовления.",
            imageUrl = "https://images.unsplash.com/photo-1546069901-ba9599a7e63c?auto=format&fit=crop&w=600&q=80"
        ),
        Listing(
            id = 4, name = "Куликовский", category = Category.BAKERY,
            lat = 43.2612, lng = 76.9456, bagsLeft = 8,
            price = 1800, oldPrice = 5500, pickupTime = "20:30 – 21:30",
            address = "Гоголя, 87",
            description = "Любимые десерты кондитерского дома: пирожные, эклеры, кусочки фирменных тортов с истекающим (но годным!) сроком реализации.",
            imageUrl = "https://images.unsplash.com/photo-1488477181946-6428a0291777?auto=format&fit=crop&w=600&q=80"
        ),
        Listing(
            id = 5, name = "Zheka's Doner House", category = Category.FASTFOOD,
            lat = 43.2588, lng = 76.9421, bagsLeft = 3,
            price = 900, oldPrice = 2800, pickupTime = "22:00 – 23:30",
            address = "Панфилова, 102",
            description = "Сытные донеры, лепёшки, наггетсы и картофель фри. Забери вкусный стрит-фуд почти даром перед закрытием.",
            imageUrl = "https://images.unsplash.com/photo-1628840042765-356cda07504e?auto=format&fit=crop&w=600&q=80"
        )
    )

    override suspend fun getListings(category: Category): List<Listing> {
        delay(800) // simulate network
        return if (category == Category.ALL) seed else seed.filter { it.category == category }
    }

    override suspend fun createOrder(listingId: Int, userId: String): Order {
        delay(1200) // simulate payment processing
        val listing = seed.find { it.id == listingId }
            ?: error("Listing $listingId not found")
        if (listing.bagsLeft <= 0) error("LISTING_UNAVAILABLE")
        val orderId = "SQ-" + (10000..99999).random()
        return Order(id = orderId, listing = listing, date = "Сегодня")
    }
}
