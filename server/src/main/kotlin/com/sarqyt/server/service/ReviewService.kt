package com.sarqyt.server.service

import com.sarqyt.api.Api
import com.sarqyt.api.ErrorCode
import com.sarqyt.model.MerchantReviews
import com.sarqyt.model.OrderStatus
import com.sarqyt.model.REVIEW_RATINGS
import com.sarqyt.model.REVIEW_REPLY_MAX
import com.sarqyt.model.REVIEW_TEXT_MAX
import com.sarqyt.model.Review
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.Reviews
import com.sarqyt.server.db.ReviewReports
import com.sarqyt.server.db.Users
import com.sarqyt.server.security.randomToken
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.neq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import java.time.Instant
import kotlin.math.round

/** Сколько отзывов отдаём за раз: карточку листают, а не читают целиком. */
private const val PAGE_SIZE = 50

/** Как подписан отзыв автора, у которого не осталось имени. */
private const val ANONYMOUS = "Гость"

/**
 * Отзывы о заведениях.
 *
 * Право написать даёт закрытый заказ, а не факт входа: оценку ставят за
 * еду, которую забрали. Один заказ — один отзыв, поэтому накрутить
 * рейтинг можно ровно настолько, насколько человек готов покупать боксы.
 */
class ReviewService(
    config: Config,
    /**
     * null — фотографии удалять нечем (в тестах, где каталога нет).
     * В боевой сборке передаётся всегда: без него удаление аккаунта
     * оставляет снимок человека лежать по публичной ссылке.
     */
    private val media: MediaService? = null,
) {

    /**
     * Единственное начало, с которого может начинаться фотография отзыва.
     * Ровно то, что возвращает [MediaService.save]; ничего другого клиент
     * прислать не может, потому что больше картинки взять негде.
     */
    private val mediaPrefix: String = config.publicSiteUrl.trimEnd('/') + Api.MEDIA + "/"

    /**
     * Отзывы заведения со средней оценкой.
     *
     * Средняя берётся из [Merchants], а не считается по возвращённой
     * странице: страниц может быть много, и среднее по первым пятидесяти
     * отзывам — не средняя оценка заведения.
     */
    fun forMerchant(merchantId: String, limit: Int = PAGE_SIZE): MerchantReviews = transaction {
        val merchant = Merchants.selectAll()
            .where { Merchants.id eq merchantId }
            .limit(1)
            .firstOrNull()
            ?: throw ApiException(404, ErrorCode.VALIDATION, "Заведение не найдено")

        MerchantReviews(
            merchantId = merchantId,
            rating = merchant[Merchants.rating],
            count = merchant[Merchants.reviewCount],
            reviews = reviewsQuery()
                .where { (Reviews.merchantId eq merchantId) and (Reviews.hidden eq false) }
                .orderBy(Reviews.createdAt to SortOrder.DESC)
                .limit(limit.coerceIn(1, PAGE_SIZE))
                .map { it.toReview() },
        )
    }

    /** Отзывы самого пользователя — по ним клиент знает, что уже оценено. */
    fun mine(userId: String): List<Review> = transaction {
        reviewsQuery()
            .where { Reviews.userId eq userId }
            .orderBy(Reviews.createdAt to SortOrder.DESC)
            .map { it.toReview() }
    }

    fun forModeration(): List<Review> = transaction {
        reviewsQuery().orderBy(Reviews.reportCount to SortOrder.DESC, Reviews.createdAt to SortOrder.DESC)
            .limit(200).map { it.toReview() }
    }

    fun setHidden(reviewId: String, hidden: Boolean): Review = transaction {
        val row = Reviews.selectAll().where { Reviews.id eq reviewId }.limit(1).firstOrNull()
            ?: throw ApiException(404, ErrorCode.VALIDATION, "Отзыв не найден")
        val changed = Reviews.update({ Reviews.id eq reviewId }) { it[Reviews.hidden] = hidden }
        if (changed == 0) throw ApiException(404, ErrorCode.VALIDATION, "Отзыв не найден")
        recalculate(row[Reviews.merchantId])
        reviewsQuery().where { Reviews.id eq reviewId }.limit(1).map { it.toReview() }.first()
    }

    /**
     * Публикация отзыва за заказ.
     *
     * Заведение берётся из заказа, а не из запроса: иначе оценку за визит
     * в одно заведение можно было бы записать другому.
     */
    fun create(userId: String, orderId: String, rating: Int, rawText: String, rawImageUrl: String = ""): Review = transaction {
        if (rating !in REVIEW_RATINGS) {
            throw ApiException(400, ErrorCode.VALIDATION, "Оценка — от 1 до 5")
        }
        val text = rawText.trim()
        if (text.length > REVIEW_TEXT_MAX) {
            throw ApiException(400, ErrorCode.VALIDATION, "Отзыв длиннее $REVIEW_TEXT_MAX символов")
        }
        // Проверяем началом, а не вхождением: `contains` пропускал любой
        // чужой адрес, которому дописали `#/api/v1/media/` — ссылка тогда
        // ведёт куда угодно, а показываем её мы всем, кто открыл карточку.
        val imageUrl = rawImageUrl.trim()
        if (imageUrl.isNotEmpty() && !imageUrl.startsWith(mediaPrefix)) {
            throw ApiException(400, ErrorCode.VALIDATION, "Некорректная фотография отзыва")
        }

        val order = Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .selectAll()
            .where { (Orders.id eq orderId) and (Orders.userId eq userId) }
            .limit(1)
            .firstOrNull()
            ?: throw ApiException(404, ErrorCode.ORDER_NOT_FOUND, "Заказ не найден")

        // Отменённый заказ оценивать нечего, активный — ещё рано: еды на
        // руках нет, и отзыв был бы про ожидание, а не про заведение.
        // NO_SHOW тоже даёт право на отзыв: бокс собрали и списали,
        // деньги ушли, и человеку есть что об этом сказать.
        val status = order[Orders.status]
        if (status != OrderStatus.PICKED_UP && status != OrderStatus.NO_SHOW) {
            throw ApiException(
                409,
                ErrorCode.REVIEW_NOT_ALLOWED,
                "Оценить можно только заказ, который уже закрыт в заведении",
            )
        }

        val alreadyReviewed = Reviews.selectAll()
            .where { Reviews.orderId eq orderId }
            .limit(1)
            .any()
        if (alreadyReviewed) {
            throw ApiException(409, ErrorCode.ALREADY_REVIEWED, "За этот заказ отзыв уже оставлен")
        }

        val merchantId = order[Listings.merchantId]
        val id = uniqueReviewId()
        val now = Instant.now()

        Reviews.insert {
            it[Reviews.id] = id
            it[Reviews.merchantId] = merchantId
            it[Reviews.orderId] = orderId
            it[Reviews.userId] = userId
            it[Reviews.rating] = rating
            it[Reviews.text] = text
            it[Reviews.imageUrl] = imageUrl
            it[Reviews.createdAt] = now
        }

        recalculate(merchantId)

        reviewsQuery().where { Reviews.id eq id }.limit(1).map { it.toReview() }.first()
    }

    /** Заведение может ответить только на отзыв о себе. */
    fun reply(merchantId: String, reviewId: String, rawText: String): Review = transaction {
        val text = rawText.trim()
        if (text.isEmpty() || text.length > REVIEW_REPLY_MAX) {
            throw ApiException(400, ErrorCode.VALIDATION, "Ответ должен содержать от 1 до $REVIEW_REPLY_MAX символов")
        }
        val changed = Reviews.update({ (Reviews.id eq reviewId) and (Reviews.merchantId eq merchantId) }) {
            it[merchantReply] = text
            it[repliedAt] = Instant.now()
        }
        if (changed == 0) throw ApiException(404, ErrorCode.VALIDATION, "Отзыв не найден")
        reviewsQuery().where { Reviews.id eq reviewId }.limit(1).map { it.toReview() }.first()
    }

    /** Жалоба не раскрывает автора заведению и скрывает явно массово отмеченный контент. */
    fun report(userId: String, reviewId: String) = transaction {
        val row = Reviews.selectAll().where { Reviews.id eq reviewId }.limit(1).firstOrNull()
            ?: throw ApiException(404, ErrorCode.VALIDATION, "Отзыв не найден")
        if (row[Reviews.userId] == userId) {
            throw ApiException(409, ErrorCode.VALIDATION, "Нельзя пожаловаться на собственный отзыв")
        }
        if (ReviewReports.selectAll().where {
                (ReviewReports.reviewId eq reviewId) and (ReviewReports.userId eq userId)
            }.any()) return@transaction
        ReviewReports.insert {
            it[ReviewReports.reviewId] = reviewId
            it[ReviewReports.userId] = userId
            it[createdAt] = Instant.now()
        }
        val next = row[Reviews.reportCount] + 1
        Reviews.update({ Reviews.id eq reviewId }) {
            it[reportCount] = next
            if (next >= 3) it[hidden] = true
        }
        if (next >= 3) recalculate(row[Reviews.merchantId])
    }

    /**
     * Пересчёт средней оценки заведения.
     *
     * Считается по всем отзывам заново, а не «скользящим средним» от
     * предыдущего значения: начальные 4.8 в карточке — не оценка, и
     * подмешивать их в среднее значило бы выдавать заводскую настройку
     * за мнение покупателей.
     */
    private fun recalculate(merchantId: String) {
        val ratings = Reviews.selectAll()
            .where { (Reviews.merchantId eq merchantId) and (Reviews.hidden eq false) }
            .map { it[Reviews.rating] }
        if (ratings.isEmpty()) {
            Merchants.update({ Merchants.id eq merchantId }) {
                it[rating] = 4.8f
                it[reviewCount] = 0
            }
            return
        }

        val average = ratings.sum().toDouble() / ratings.size
        Merchants.update({ Merchants.id eq merchantId }) {
            // До десятых: карточка всё равно показывает один знак, и
            // хранить 4.666666 значит показывать 4.7, а в админке 4.666666.
            it[rating] = (round(average * 10) / 10).toFloat()
            it[reviewCount] = ratings.size
        }
    }

    /**
     * Стереть содержимое отзывов удалённого аккаунта.
     *
     * Оценка остаётся: заведение не должно терять рейтинг оттого, что
     * покупатель ушёл. А текст и фотография — это то, что человек о себе
     * написал и снял, и после удаления аккаунта им незачем оставаться:
     * снимок к тому же лежит в каталоге, который раздаётся по прямой
     * ссылке без авторизации.
     */
    fun eraseUserContent(userId: String): Int = transaction {
        val photos = Reviews.selectAll()
            .where { (Reviews.userId eq userId) and (Reviews.imageUrl neq "") }
            .map { it[Reviews.imageUrl] }
        val changed = Reviews.update({ Reviews.userId eq userId }) {
            it[text] = ""
            it[imageUrl] = ""
        }
        // Файлы удаляем после базы: упавшее удаление файла оставляет
        // осиротевший снимок в журнале, а упавший апдейт базы оставил бы
        // в карточке ссылку на уже удалённый файл.
        photos.forEach { media?.delete(it) }
        changed
    }

    private fun uniqueReviewId(): String {
        repeat(10) {
            val id = "RV-" + randomToken(8)
            if (!Reviews.selectAll().where { Reviews.id eq id }.limit(1).any()) return id
        }
        throw ApiException(500, ErrorCode.INTERNAL, "Не удалось сохранить отзыв, попробуйте ещё раз")
    }
}

/**
 * Общий источник строк: отзыв всегда отдаётся вместе с автором и тем,
 * что человек забирал, — без этого в списке одни звёзды без контекста.
 */
private fun reviewsQuery() = Reviews
    .join(Users, JoinType.INNER, Reviews.userId, Users.id)
    .join(Orders, JoinType.INNER, Reviews.orderId, Orders.id)
    .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
    .selectAll()

private fun ResultRow.toReview(): Review {
    val name = listOf(this[Users.firstName], this[Users.lastName])
        .filter { it.isNotBlank() }
        .joinToString(" ")
    return Review(
        id = this[Reviews.id],
        merchantId = this[Reviews.merchantId],
        orderId = this[Reviews.orderId],
        // У удалённого аккаунта имя стёрто — подписываем отзыв «Гость»,
        // а не пустой строкой: пустая читается как сломанная вёрстка.
        authorName = name.ifBlank { ANONYMOUS },
        rating = this[Reviews.rating],
        text = this[Reviews.text],
        imageUrl = this[Reviews.imageUrl],
        merchantReply = this[Reviews.merchantReply],
        repliedAt = this[Reviews.repliedAt]?.epochSecond ?: 0,
        reportCount = this[Reviews.reportCount],
        hidden = this[Reviews.hidden],
        createdAt = this[Reviews.createdAt].epochSecond,
        listingTitle = this[Listings.title],
    )
}
