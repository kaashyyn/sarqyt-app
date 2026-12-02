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
internal fun formatWindow(
    from: java.time.Instant,
    to: java.time.Instant,
    pauseFrom: java.time.Instant? = null,
    pauseTo: java.time.Instant? = null,
): String {
    val today = java.time.LocalDate.now(KZ_ZONE)
    fun prefix(at: java.time.Instant): String {
        val day = at.atZone(KZ_ZONE).toLocalDate()
        return when (day) {
            today -> ""
            today.plusDays(1) -> "Завтра, "
            else -> "${day.dayOfMonth}.${"%02d".format(day.monthValue)}, "
        }
    }
    if (pauseFrom == null || pauseTo == null) return "${prefix(from)}${HHMM.format(from)} – ${HHMM.format(to)}"
    // Вечер уже прошёл — осталось только утро, его и показываем.
    if (!java.time.Instant.now().isBefore(pauseFrom)) return "${prefix(pauseTo)}${HHMM.format(pauseTo)} – ${HHMM.format(to)}"
    val morning = prefix(pauseTo).removeSuffix(", ").lowercase().ifBlank { "сегодня" }
    return "${prefix(from)}${HHMM.format(from)} – ${HHMM.format(pauseFrom)} и $morning ${HHMM.format(pauseTo)} – ${HHMM.format(to)}"
}

/** «18:00–20:00» или «18:00–20:00 и утром 08:00–10:00» — для строк заказов. */
internal fun shortWindow(from: java.time.Instant, to: java.time.Instant, pauseFrom: java.time.Instant?, pauseTo: java.time.Instant?): String =
    if (pauseFrom == null || pauseTo == null) "${HHMM.format(from)}–${HHMM.format(to)}"
    else "${HHMM.format(from)}–${HHMM.format(pauseFrom)} и утром ${HHMM.format(pauseTo)}–${HHMM.format(to)}"

/**
 * Каталог витрины: только живые боксы, отфильтрованные в SQL, а не в приложении.
 *
 * @param cacheTtlMillis сколько держать выборку из базы. Открытое приложение
 * перечитывает витрину каждые 15 секунд, и все телефоны в городе получают
 * один и тот же список: без кэша каждый такой опрос — запрос в базу, а пуш
 * «боксы появились» превращается в сотни одинаковых запросов в секунду.
 * Кэшируется только выборка; сортировка по расстоянию своя у каждого.
 * Ноль — без кэша (тесты пишут в базу и сразу читают витрину).
 */
class CatalogService(private val cacheTtlMillis: Long = 0) {

    private val venueCache = TtlCache<String?, List<com.sarqyt.model.Venue>>(cacheTtlMillis)
    private val listingCache = TtlCache<Triple<String?, Category, Boolean>, List<Listing>>(cacheTtlMillis)

    fun venues(city: String? = null, lat: Double? = null, lng: Double? = null): List<com.sarqyt.model.Venue> {
        val venues = venueCache.get(city) { loadVenues(city) }
        return if (lat == null || lng == null) venues
        else venues.sortedBy { haversineKm(lat, lng, it.lat, it.lng) }
    }

    private fun loadVenues(city: String?): List<com.sarqyt.model.Venue> = transaction {
        var condition: Op<Boolean> = Merchants.active eq true
        if (city != null) condition = condition and (Merchants.city eq city)
        Merchants.selectAll().where { condition }
            .orderBy(Merchants.name to SortOrder.ASC)
            .map { row ->
                com.sarqyt.model.Venue(
                    id = row[Merchants.id], name = row[Merchants.name],
                    category = row[Merchants.category], city = row[Merchants.city],
                    lat = row[Merchants.lat], lng = row[Merchants.lng],
                    address = row[Merchants.address], imageUrl = MediaService.displayUrl(row[Merchants.imageUrl]),
                    rating = row[Merchants.rating], reviewCount = row[Merchants.reviewCount],
                )
            }
    }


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
    ): List<Listing> {
        // Из кэша может прийти бокс, окно которого закрылось за эти секунды.
        val nowSeconds = Instant.now().epochSecond
        val rows = listingCache.get(Triple(city, category, includeSoldOut)) {
            loadListings(city, category, includeSoldOut)
        }.filter { it.expiresAt > nowSeconds }

        if (lat == null || lng == null) return rows

        return rows
            .map { it to haversineKm(lat, lng, it.lat, it.lng) }
            .filter { (_, km) -> radiusKm == null || km <= radiusKm }
            .sortedBy { (_, km) -> km }
            .map { (listing, _) -> listing }
    }

    private fun loadListings(city: String?, category: Category, includeSoldOut: Boolean): List<Listing> = transaction {
        val now = Instant.now()

        var condition = (Listings.active eq true) and
            (Merchants.active eq true) and
            // Окно ещё не закрылось: бокс с прошедшим временем выдачи
            // не должен висеть на витрине.
            (Listings.pickupTo greater now)

        if (!includeSoldOut) condition = condition and (Listings.bagsLeft greater 0)
        if (city != null) condition = condition and (Merchants.city eq city)
        if (category != Category.ALL) condition = condition and (Merchants.category eq category)

        Listings
            .join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
            .selectAll().where { condition }
            .orderBy(Listings.pickupFrom to SortOrder.ASC)
            .map { it.toListing() }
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
    pickupTime = formatWindow(this[Listings.pickupFrom], this[Listings.pickupTo], this[Listings.pauseFrom], this[Listings.pauseTo]),
    address = this[Merchants.address],
    description = this[Listings.description],
    // Фото позиции перекрывает фото заведения: карточка блюда с общим
    // фасадом кафе выглядит как бокс и так же плохо продаётся.
    imageUrl = MediaService.displayUrl(this[Listings.photoUrl].ifBlank { this[Merchants.imageUrl] }),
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
    // Ночью, в перерыве, выдача «начинается» утром: так и старые версии
    // приложения, не знающие о перерыве, покажут «выдача ещё не началась»
    // с отсчётом до утра, а не «готов к выдаче» в закрытом заведении.
    startsAt = this[Listings.pauseTo]?.takeIf { pauseEnd ->
        val now = java.time.Instant.now()
        this[Listings.pauseFrom]?.let { !now.isBefore(it) } == true && now.isBefore(pauseEnd)
    }?.epochSecond ?: this[Listings.pickupFrom].epochSecond,
    pauseFrom = this[Listings.pauseFrom]?.epochSecond ?: 0,
    pauseTo = this[Listings.pauseTo]?.epochSecond ?: 0,
    // Кто продавец по закону: реквизиты заведения из договора.
    sellerName = this[Merchants.payoutName],
    sellerBin = this[Merchants.payoutBin],
)

/**
 * Значение на [ttlMillis] миллисекунд. Промах по ключу загружает его один
 * раз: остальные запросы с тем же ключом ждут этой загрузки, а не идут
 * в базу параллельно. Ключей немного — города на категории.
 */
private class TtlCache<K, V : Any>(private val ttlMillis: Long) {
    private class Entry<V>(val value: V, val loadedAt: Long)

    private val entries = java.util.concurrent.ConcurrentHashMap<K & Any, Entry<V>>()
    private val locks = java.util.concurrent.ConcurrentHashMap<K & Any, Any>()
    private val nullKey = Any()

    fun get(key: K, load: () -> V): V {
        if (ttlMillis <= 0) return load()
        @Suppress("UNCHECKED_CAST")
        val k = (key ?: nullKey) as (K & Any)
        fresh(k)?.let { return it }
        synchronized(locks.computeIfAbsent(k) { Any() }) {
            fresh(k)?.let { return it }
            val value = load()
            entries[k] = Entry(value, System.nanoTime() / 1_000_000)
            return value
        }
    }

    private fun fresh(k: K & Any): V? {
        val e = entries[k] ?: return null
        return e.value.takeIf { System.nanoTime() / 1_000_000 - e.loadedAt < ttlMillis }
    }
}

/** Расстояние по большому кругу, км. */
internal fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
    return r * 2 * atan2(sqrt(a), sqrt(1 - a))
}
