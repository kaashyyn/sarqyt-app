package com.sarqyt.model

import kotlinx.serialization.Serializable

/**
 * Отзыв покупателя о заведении.
 *
 * Привязан к заказу, а не к боксу: бокс живёт один вечер, и отзыв,
 * привязанный к нему, назавтра оказался бы про несуществующую карточку.
 * Заказ же доказывает, что человек действительно приходил и забрал еду —
 * без него оценку мог бы поставить кто угодно и сколько угодно раз.
 *
 * [authorName] приходит с сервера уже готовым к показу: у удалённого
 * аккаунта имя стёрто, и вместо него подставляется «Гость».
 */
@Serializable
data class Review(
    val id: String,
    val merchantId: String,
    /** Заказ, за который поставлена оценка. Пусто — отзыв из старой строки. */
    val orderId: String = "",
    val authorName: String = "",
    /** Оценка 1..5. Значения вне диапазона сервер не принимает. */
    val rating: Int,
    val text: String = "",
    /** Фотография содержимого бокса, загруженная через защищённый media API. */
    val imageUrl: String = "",
    /** Публичный ответ заведения. */
    val merchantReply: String = "",
    val repliedAt: Long = 0,
    /** Пользователь уже пожаловался на отзыв (для авторизованной выдачи). */
    val reported: Boolean = false,
    val reportCount: Int = 0,
    val hidden: Boolean = false,
    /** Момент публикации, секунды эпохи UTC. */
    val createdAt: Long = 0,
    /** Что именно человек забирал — «Круассан с миндалём» или пусто у бокса. */
    val listingTitle: String = "",
)

/**
 * Отзывы одного заведения вместе с тем, что из них следует.
 *
 * [rating] и [count] считает сервер: клиенту нельзя доверять среднее по
 * той странице отзывов, которую он успел загрузить.
 */
@Serializable
data class MerchantReviews(
    val merchantId: String,
    val rating: Float = 0f,
    val count: Int = 0,
    val reviews: List<Review> = emptyList(),
)

/** Сколько символов помещается в отзыв. Больше — сервер обрежет запрос ошибкой. */
const val REVIEW_TEXT_MAX = 600
const val REVIEW_REPLY_MAX = 600

/** Допустимые оценки. */
val REVIEW_RATINGS = 1..5
