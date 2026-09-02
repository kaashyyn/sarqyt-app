package com.sarqyt.server.service

import com.sarqyt.api.CityDto
import com.sarqyt.model.Category
import com.sarqyt.model.City
import com.sarqyt.model.Listing
import com.sarqyt.server.db.KZ_ZONE
import com.sarqyt.api.serviceFeeFor
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import org.jetbrains.exposed.sql.SqlExpressionBuilder.minus
import org.jetbrains.exposed.sql.SqlExpressionBuilder.plus
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm").withZone(KZ_ZONE)

/**
 * «20:00 – 21:00» для сегодняшнего окна и «Завтра, 20:00 – 21:00» для
 * остальных. Без дня две карточки одного заведения на сегодня и на завтра
 * выглядят как дубль.
 */
internal fun formatWindow(from: java.time.Instant, to: java.time.Instant): String {
    val day = from.atZone(KZ_ZONE).toLocalDate()
    val today = java.time.LocalDate.now(KZ_ZONE)
    val prefix = when (day) {
        today -> ""
        today.plusDays(1) -> "Завтра, "
        else -> "${day.dayOfMonth}.${"%02d".format(day.monthValue)}, "
    }
    return "$prefix${HHMM.format(from)} – ${HHMM.format(to)}"
}

/** Каталог витрины: только живые боксы, отфильтрованные в SQL, а не в приложении. */
class CatalogService {

    /**
     * @param city идентификатор города из [City.ALL]; null — все города
     * @param lat,lng точка пользователя; если задана, выдача сортируется по расстоянию
     */
    fun listings(
        city: String? = null,
        category: Category = Category.ALL,
        lat: Double? = null,
        lng: Double? = null,
        radiusKm: Double? = null,
        includeSoldOut: Boolean = false,
    ): List<Listing> = transaction {
        val now = Instant.now()

        var condition = (Listings.active eq true) and
            (Merchants.active eq true) and
            // Окно ещё не закрылось: бокс с прошедшим временем выдачи
            // не должен висеть на витрине.
            (Listings.pickupTo greater now)

        if (!includeSoldOut) condition = condition and (Listings.bagsLeft greater 0)
        if (city != null) condition = condition and (Merchants.city eq city)
        if (category != Category.ALL) condition = condition and (Merchants.category eq category)

        val rows = Listings
            .join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
            .selectAll().where { condition }
            .orderBy(Listings.pickupFrom to SortOrder.ASC)
            .map { it.toListing() }

        if (lat == null || lng == null) return@transaction rows

        rows
            .map { it to haversineKm(lat, lng, it.lat, it.lng) }
            .filter { (_, km) -> radiusKm == null || km <= radiusKm }
            .sortedBy { (_, km) -> km }
            .map { (listing, _) -> listing }
    }

    /**
     * Один бокс по идентификатору.
     *
     * Условия те же, что у витрины: снятый с публикации и просроченный
     * бокс отсюда не отдаётся. Иначе корзина, пролежавшая в браузере ночь,
     * восстанавливала по этой ручке вчерашний бокс — на витрине его уже
     * не было, а в корзине он лежал и предлагался к оплате.
     */
    fun listing(id: Long): Listing? = transaction {
        val now = Instant.now()
        Listings
            .join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
            .selectAll().where {
                (Listings.id eq id) and
                    (Listings.active eq true) and
                    (Merchants.active eq true) and
                    (Listings.pickupTo greater now)
            }
            .limit(1)
            .map { it.toListing() }
            .firstOrNull()
    }

    /** Города со счётчиком активных предложений — сайту нужен для подписи. */
    fun cities(): List<CityDto> {
        val counts = listings().groupingBy { it.city }.eachCount()
        return City.ALL.map { c ->
            CityDto(
                id = c.id,
                name = c.name,
                subtitle = c.subtitle,
                lat = c.lat,
                lng = c.lng,
                activeListings = counts[c.id] ?: 0,
            )
        }
    }
}

internal fun ResultRow.toListing(): Listing = Listing(
    id = this[Listings.id].value.toInt(),
    merchantId = this[Listings.merchantId],
    name = this[Merchants.name],
    category = this[Merchants.category],
    kind = this[Listings.kind],
    title = this[Listings.title],
    city = this[Merchants.city],
    lat = this[Merchants.lat],
    lng = this[Merchants.lng],
    bagsLeft = this[Listings.bagsLeft],
    bagsTotal = this[Listings.bagsTotal],
    price = this[Listings.price],
    oldPrice = this[Listings.oldPrice],
    pickupTime = formatWindow(this[Listings.pickupFrom], this[Listings.pickupTo]),
    address = this[Merchants.address],
    description = this[Listings.description],
    // Фото позиции перекрывает фото заведения: карточка блюда с общим
    // фасадом кафе выглядит как бокс и так же плохо продаётся.
    imageUrl = this[Listings.photoUrl].ifBlank { this[Merchants.imageUrl] },
    rating = this[Merchants.rating],
    // Сколько человек эту оценку поставили. Ноль — оценка начальная,
    // и витрина покажет её иначе, чем заслуженную.
    reviewCount = this[Merchants.reviewCount],
    // Цена за сервис зависит от цены бокса, поэтому считается на каждый
    // бокс, а не берётся у заведения как есть: у заведения лежит только
    // её постоянная часть.
    serviceFee = serviceFeeFor(this[Listings.price], this[Merchants.serviceFee]),
    // Срок службы карточки у клиента: по нему приложение и сайт убирают
    // вчерашние боксы сами, не дожидаясь ответа каталога.
    expiresAt = this[Listings.pickupTo].epochSecond,
)

/** Расстояние по большому кругу, км. */
internal fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
    return r * 2 * atan2(sqrt(a), sqrt(1 - a))
}
