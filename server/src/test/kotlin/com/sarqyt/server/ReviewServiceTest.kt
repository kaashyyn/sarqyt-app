package com.sarqyt.server

import com.sarqyt.api.ErrorCode
import com.sarqyt.model.Category
import com.sarqyt.model.OrderStatus
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.Users
import com.sarqyt.server.service.CatalogService
import com.sarqyt.server.service.OrderService
import com.sarqyt.server.service.ReviewService
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Правила отзывов: право написать даёт закрытый заказ, оценка одна на
 * заказ, а средняя оценка заведения складывается только из настоящих
 * отзывов, а не из числа, с которым карточку завели.
 */
class ReviewServiceTest {

    private val mediaDir = java.nio.file.Files.createTempDirectory("review-security")

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:reviews-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "SEED_ON_START" -> "false"
            "MEDIA_DIR" -> mediaDir.toString()
            else -> null
        }
    }

    private lateinit var orders: OrderService
    private lateinit var reviews: ReviewService
    private lateinit var catalog: CatalogService
    private var listingId = 0L
    private val userId = "user-1"
    private val otherUserId = "user-2"
    private val shopId = "merchant-1"

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*com.sarqyt.server.db.ALL_TABLES)

            Users.insert {
                it[id] = userId
                it[phone] = "+77001234567"
                it[firstName] = "Асан"
                it[createdAt] = Instant.now()
            }
            Users.insert {
                it[id] = otherUserId
                it[phone] = "+77007654321"
                it[firstName] = "Мария"
                it[createdAt] = Instant.now()
            }
            Merchants.insert {
                it[id] = shopId
                it[name] = "Тестовая пекарня"
                it[category] = Category.BAKERY
                it[city] = "almaty"
                it[lat] = 43.25
                it[lng] = 76.94
                it[address] = "Абая, 1"
                it[imageUrl] = "https://example.invalid/x.jpg"
                it[loginCode] = "TEST-1"
                it[createdAt] = Instant.now()
            }
            listingId = Listings.insertAndGetId {
                it[Listings.merchantId] = shopId
                it[description] = "Бокс"
                it[price] = 1000
                it[oldPrice] = 3000
                it[bagsTotal] = 5
                it[bagsLeft] = 5
                it[pickupFrom] = Instant.now()
                it[pickupTo] = Instant.now().plus(2, ChronoUnit.HOURS)
                it[createdAt] = Instant.now()
            }.value
        }
        orders = OrderService(config)
        reviews = ReviewService(config)
        catalog = CatalogService()
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*com.sarqyt.server.db.ALL_TABLES) }

    /** Заказ, доведённый до состояния «выдан»: только такой даёт право на отзыв. */
    private fun pickedUpOrder(user: String = userId): String {
        val intent = orders.initPayment(user, listingId)
        val order = orders.confirmPayment(intent.paymentId, "kaspi-${intent.paymentId}")
        transaction {
            Orders.update({ Orders.id eq order.id }) { it[status] = OrderStatus.PICKED_UP }
        }
        return order.id
    }

    @Test
    fun `отзыв за выданный заказ публикуется и подписан именем автора`() {
        val orderId = pickedUpOrder()

        val review = reviews.create(userId, orderId, 5, "  Всё свежее, придём ещё  ")

        assertEquals(5, review.rating)
        assertEquals(shopId, review.merchantId)
        assertEquals("Асан", review.authorName)
        // Текст сохраняется обрезанным по краям: лишние пробелы — не отзыв.
        assertEquals("Всё свежее, придём ещё", review.text)
    }

    @Test
    fun `за активный заказ оценку не поставить — еды на руках ещё нет`() {
        val intent = orders.initPayment(userId, listingId)
        val order = orders.confirmPayment(intent.paymentId, "kaspi-${intent.paymentId}")

        val e = assertFailsWith<ApiException> { reviews.create(userId, order.id, 5, "") }
        assertEquals(ErrorCode.REVIEW_NOT_ALLOWED, e.code)
    }

    @Test
    fun `за отменённый заказ оценку не поставить — оценивать нечего`() {
        val intent = orders.initPayment(userId, listingId)
        val order = orders.confirmPayment(intent.paymentId, "kaspi-${intent.paymentId}")
        orders.cancel(userId, order.id)

        val e = assertFailsWith<ApiException> { reviews.create(userId, order.id, 1, "") }
        assertEquals(ErrorCode.REVIEW_NOT_ALLOWED, e.code)
    }

    @Test
    fun `один заказ — один отзыв, иначе рейтинг накручивается с одной покупки`() {
        val orderId = pickedUpOrder()
        reviews.create(userId, orderId, 5, "")

        val e = assertFailsWith<ApiException> { reviews.create(userId, orderId, 5, "ещё раз") }
        assertEquals(ErrorCode.ALREADY_REVIEWED, e.code)
    }

    @Test
    fun `чужой заказ оценить нельзя`() {
        val orderId = pickedUpOrder(userId)

        val e = assertFailsWith<ApiException> { reviews.create(otherUserId, orderId, 1, "") }
        assertEquals(ErrorCode.ORDER_NOT_FOUND, e.code)
    }

    @Test
    fun `оценка вне диапазона отклоняется`() {
        val orderId = pickedUpOrder()

        assertFailsWith<ApiException> { reviews.create(userId, orderId, 0, "") }
        assertFailsWith<ApiException> { reviews.create(userId, orderId, 6, "") }
    }

    @Test
    fun `средняя оценка складывается только из отзывов, а не из начальных 4_8`() {
        reviews.create(userId, pickedUpOrder(userId), 5, "")
        reviews.create(otherUserId, pickedUpOrder(otherUserId), 4, "")

        val view = reviews.forMerchant(shopId)
        // Ровно (5 + 4) / 2. Если бы начальные 4.8 подмешивались в
        // среднее, здесь было бы 4.6.
        assertEquals(4.5f, view.rating)
        assertEquals(2, view.count)
        assertEquals(2, view.reviews.size)

        // То же число уходит на витрину: карточка бокса показывает
        // оценку из заведения, а не своё представление о ней.
        val listing = catalog.listing(listingId)!!
        assertEquals(4.5f, listing.rating)
        assertEquals(2, listing.reviewCount)
    }

    @Test
    fun `свои отзывы возвращаются автору — по ним клиент прячет «Оценить»`() {
        val orderId = pickedUpOrder()
        reviews.create(userId, orderId, 5, "")

        val mine = reviews.mine(userId)
        assertEquals(1, mine.size)
        assertEquals(orderId, mine.first().orderId)
        assertTrue(reviews.mine(otherUserId).isEmpty(), "чужие отзывы в свой список не попадают")
    }

    @Test
    fun `кабинет видит отзывы о себе — те же, что и витрина`() {
        reviews.create(userId, pickedUpOrder(userId), 5, "Спасибо, всё вкусно")

        // Кабинет ходит без идентификатора в адресе: сервер берёт его
        // из токена и зовёт ровно этот метод.
        val own = reviews.forMerchant(shopId)

        assertEquals(1, own.count)
        assertEquals(5f, own.rating)
        assertEquals("Спасибо, всё вкусно", own.reviews.single().text)
        assertEquals("Асан", own.reviews.single().authorName)
    }

    @Test
    fun `фото сохраняется в отзыве а заведение публикует ответ`() {
        val photo = uploadPhoto(userId)
        val created = reviews.create(userId, pickedUpOrder(), 5, "Красивый набор", photo)
        val replied = reviews.reply(shopId, created.id, "Спасибо, ждём снова!")

        assertEquals(photo, replied.imageUrl)
        assertEquals("Спасибо, ждём снова!", replied.merchantReply)
        assertTrue(replied.repliedAt > 0)
    }

    @Test
    fun `чужая ссылка с нашим путём внутри не проходит за фотографию`() {
        // Проверка была на вхождение подстроки, и адрес вида
        // `https://чужой.example/x.gif#/api/v1/media/` её проходил. Такую
        // ссылку показывают всем, кто открыл карточку заведения, — то есть
        // чужой хост получает IP каждого читателя отзывов.
        for (bad in listOf(
            "https://attacker.example/track.gif#/api/v1/media/",
            "https://attacker.example/api/v1/media/x.jpg",
            "javascript:alert(1)//api/v1/media/",
        )) {
            assertFailsWith<ApiException>(bad) {
                reviews.create(userId, pickedUpOrder(), 5, "Отзыв", bad)
            }
        }
    }

    @Test
    fun `повторная жалоба одного пользователя не накручивает модерацию`() {
        val created = reviews.create(userId, pickedUpOrder(), 1, "Плохое обслуживание")

        reviews.report(otherUserId, created.id)
        reviews.report(otherUserId, created.id)

        assertEquals(1, reviews.forMerchant(shopId).reviews.size)
    }

    @Test
    fun `удаление аккаунта стирает текст и фотографию отзыва, но не оценку`() {
        val photo = uploadPhoto(userId)
        val file = mediaDir.resolve(photo.substringAfterLast('/'))
        val service = ReviewService(config, com.sarqyt.server.service.MediaService(config))

        val created = service.create(userId, pickedUpOrder(), 5, "Свежая выпечка", photo)

        assertEquals(1, service.eraseUserContent(userId))

        val left = service.forMerchant(shopId).reviews.single()
        assertEquals(5, left.rating, "оценка остаётся: заведение не теряет рейтинг")
        assertEquals("", left.text)
        assertEquals("", left.imageUrl)
        assertTrue(!java.nio.file.Files.exists(file), "файл фотографии удалён с диска")
        assertEquals(created.id, left.id)
    }

    private fun uploadPhoto(owner: String? = null): String {
        val bytes = java.io.ByteArrayOutputStream().also {
            javax.imageio.ImageIO.write(java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", it)
        }.toByteArray()
        return com.sarqyt.server.service.MediaService(config).save(bytes, reviewOwner = owner)
    }

    @Test
    fun `нельзя прикрепить чужое фото или фото заведения к своему отзыву`() {
        val order = pickedUpOrder()
        for (photo in listOf(uploadPhoto(otherUserId), uploadPhoto(), config.publicSiteUrl + "/api/v1/media/../auth/me")) {
            val error = assertFailsWith<ApiException> { reviews.create(userId, order, 5, "", photo) }
            assertEquals(400, error.status)
        }
    }

    @Test
    fun `старый отзыв с чужим фото не позволяет удалить чужой файл`() {
        val photo = uploadPhoto(otherUserId)
        val created = reviews.create(userId, pickedUpOrder(), 5, "")
        transaction {
            com.sarqyt.server.db.Reviews.update({ com.sarqyt.server.db.Reviews.id eq created.id }) {
                it[imageUrl] = photo
            }
        }
        ReviewService(config, com.sarqyt.server.service.MediaService(config)).eraseUserContent(userId)
        assertTrue(java.nio.file.Files.exists(mediaDir.resolve(photo.substringAfterLast('/'))))
        assertEquals("", reviews.mine(userId).single().imageUrl)
    }

    @Test
    fun `у нового заведения ноль отзывов, а оценка остаётся начальной`() {
        val view = reviews.forMerchant(shopId)

        assertEquals(0, view.count)
        assertTrue(view.reviews.isEmpty())
        assertEquals(
            4.8f,
            transaction { Merchants.selectAll().where { Merchants.id eq shopId }.first()[Merchants.rating] },
            "без отзывов оценку никто не трогает",
        )
    }
}
