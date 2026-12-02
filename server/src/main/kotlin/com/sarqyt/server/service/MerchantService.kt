package com.sarqyt.server.service

import com.sarqyt.api.SavedPosition
import com.sarqyt.api.PublishPositionRequest
import com.sarqyt.api.PublicationHistoryEntry
import com.sarqyt.api.PublicationHistoryResponse
import com.sarqyt.server.db.SavedPositions
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.MerchantDto
import com.sarqyt.api.MerchantOrderDto
import com.sarqyt.api.MerchantPickupQrResponse
import com.sarqyt.api.PayoutAccountDto
import com.sarqyt.api.PayoutDto
import com.sarqyt.api.PayoutStatus
import com.sarqyt.api.PayoutsResponse
import com.sarqyt.model.Listing
import com.sarqyt.model.ListingKind
import com.sarqyt.model.OrderStatus
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config
import com.sarqyt.server.security.hmacSha256
import com.sarqyt.server.security.qrSvg
import com.sarqyt.server.security.randomToken
import com.sarqyt.server.db.KZ_ZONE
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.PartnerApplications
import com.sarqyt.server.db.Payments
import com.sarqyt.server.db.Payouts
import com.sarqyt.api.PaymentStatus
import com.sarqyt.server.db.Sessions
import com.sarqyt.server.db.Users
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import org.jetbrains.exposed.sql.SqlExpressionBuilder.lessEq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.minus
import org.jetbrains.exposed.sql.SqlExpressionBuilder.neq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.plus
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm").withZone(KZ_ZONE)

/**
 * Полночь сегодняшнего дня по времени Казахстана.
 *
 * Сутки считаются местные, а не UTC: в пять утра по UTC в Алматы уже
 * одиннадцать, и вчерашним по гринвичу боксом здесь всё ещё торгуют.
 */
private fun startOfToday(): java.time.Instant =
    LocalDate.now(KZ_ZONE).atStartOfDay(KZ_ZONE).toInstant()
private val ISO: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT

/** Кабинет заведения (BACKEND_TZ.md §4.7). */
class MerchantService(private val config: Config) {

    /**
     * Вход по коду. Код хранится хэшем, поэтому ищем по хэшу — совпадение
     * или его отсутствие занимает одинаковое время, и по базе коды не утекают.
     */
    fun loginByCode(code: String): MerchantDto = transaction {
        val hash = hmacSha256(config.codeHmacKey, code.trim().uppercase())
        Merchants.selectAll()
            .where { (Merchants.loginCodeHash eq hash) and (Merchants.active eq true) }
            .limit(1)
            .map { it.toMerchantDto() }
            .firstOrNull()
            ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Код заведения не найден")
    }

    /** id активного заведения с этим кодом входа либо null. */
    fun idByLoginCode(code: String): String? = transaction {
        val hash = hmacSha256(config.codeHmacKey, code.trim().uppercase())
        Merchants.selectAll()
            .where { (Merchants.loginCodeHash eq hash) and (Merchants.active eq true) }
            .limit(1)
            .map { it[Merchants.id] }
            .firstOrNull()
    }

    fun merchant(id: String): MerchantDto? = transaction {
        Merchants.selectAll().where { Merchants.id eq id }.limit(1).map { it.toMerchantDto() }.firstOrNull()
    }

    /**
     * Удаление кабинета самим владельцем, из приложения.
     *
     * App Store 5.1.1(v): раз в кабинет можно войти и из него попасть
     * на анкету подключения, удалить его должно быть можно там же, а не
     * письмом в поддержку.
     *
     * Строку заведения не удаляем: на неё ссылаются заказы покупателей,
     * отзывы, договор и выплаты — договор и первичку по выплатам мы
     * обязаны хранить, а деньги по уже закрытым заказам должны дойти до
     * заведения вечерним переводом, поэтому реквизиты остаются. Стираем
     * всё, чем в кабинет входят и по чему находят владельца: почту,
     * телефон, код входа и QR у кассы; заведение уходит с витрины.
     *
     * Живые заказы — те, что оплачены и ещё могут быть выданы, — не дают
     * удалить кабинет: иначе покупатель приходит с оплаченным кодом,
     * а закрыть его заказ уже нечем.
     */
    fun closeAccount(merchantId: String) = transaction {
        val now = Instant.now()
        val pending = Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .selectAll().where {
                (Listings.merchantId eq merchantId) and
                    (Orders.status eq OrderStatus.ACTIVE) and
                    (Listings.pickupTo greater now)
            }
            .count()
        if (pending > 0) {
            throw ApiException(
                409,
                ErrorCode.VALIDATION,
                "Остались оплаченные заказы ($pending): выдайте их или отметьте неявку, затем удалите кабинет",
            )
        }

        val owner = Merchants.selectAll()
            .where { (Merchants.id eq merchantId) and (Merchants.active eq true) }
            .limit(1)
            .firstOrNull()
            ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Кабинет уже удалён")
        val email = owner[Merchants.ownerEmail]

        Merchants.update({ Merchants.id eq merchantId }) {
            it[active] = false
            it[ownerEmail] = null
            it[ownerPhone] = null
            it[loginCodeHash] = null
            it[loginCode] = null
            it[pickupQrToken] = null
            it[sessionsRevokedAt] = now
        }
        Listings.update({ (Listings.merchantId eq merchantId) and (Listings.active eq true) }) {
            it[active] = false
        }
        // Анкета подключения — те же контакты владельца, записанные раньше.
        if (!email.isNullOrBlank()) {
            PartnerApplications.update({ PartnerApplications.email eq email }) {
                it[contactName] = ""
                it[PartnerApplications.email] = ""
                it[phone] = ""
            }
        }
        // В строках сессий названия устройств: после удаления им незачем оставаться.
        Sessions.deleteWhere { (Sessions.subjectType eq "merchant") and (Sessions.subjectId eq merchantId) }
    }

    fun positions(merchantId: String): List<SavedPosition> = transaction {
        SavedPositions.selectAll().where { SavedPositions.merchantId eq merchantId }
            .map { Json.decodeFromString<SavedPosition>(it[SavedPositions.payload]) }
            .sortedBy { it.title.lowercase() }
    }

    fun savePosition(merchantId: String, position: SavedPosition): SavedPosition = transaction {
        if (!Regex("[a-zA-Z0-9-]{1,80}").matches(position.id) || position.title.trim().length !in 2..120 ||
            position.description.length > 500 || position.price <= 0 || position.oldPrice <= position.price ||
            position.photoUrl.isBlank() || position.photoUrl.length > 500) {
            throw ApiException(400, ErrorCode.VALIDATION, "Укажите название, фото и цену ниже обычной")
        }
        val time = Regex("(?:[01]\\d|2[0-3]):[0-5]\\d")
        if (!time.matches(position.from) || !time.matches(position.to) || position.from >= position.to) {
            throw ApiException(400, ErrorCode.VALIDATION, "Проверьте время выдачи")
        }
        val saved = position.copy(title = position.title.trim(), description = position.description.trim(), photoUrl = cleanPhotoUrl(position.photoUrl))
        // Venue lock makes retrying the first save safe on all supported databases.
        Merchants.selectAll().where { Merchants.id eq merchantId }.forUpdate().firstOrNull()
            ?: throw ApiException(404, ErrorCode.VALIDATION, "Заведение не найдено")
        val updated = SavedPositions.update({ (SavedPositions.merchantId eq merchantId) and (SavedPositions.positionId eq saved.id) }) {
            it[payload] = Json.encodeToString(saved)
        }
        if (updated == 0) SavedPositions.insert {
            it[SavedPositions.merchantId] = merchantId
            it[positionId] = saved.id
            it[payload] = Json.encodeToString(saved)
        }
        saved
    }

    fun deletePosition(merchantId: String, id: String) = transaction {
        SavedPositions.deleteWhere { (SavedPositions.merchantId eq merchantId) and (positionId eq id) }
        Unit
    }

    fun publishPosition(merchantId: String, id: String, request: PublishPositionRequest): Listing {
        if (request.requestId.isBlank()) throw ApiException(400, ErrorCode.VALIDATION, "Нужен ключ публикации")
        val position = positions(merchantId).firstOrNull { it.id == id }
            ?: throw ApiException(404, ErrorCode.VALIDATION, "Сохранённая позиция не найдена")
        return createListing(merchantId, position.description, position.price, position.oldPrice,
            request.bags, request.date, position.from, position.to, position.kind, position.title,
            position.photoUrl, request.requestId, position.morningFrom, position.morningTo)
    }

    /** Includes withdrawn and expired publications; deleting a template never deletes these rows. */
    fun publicationHistory(merchantId: String, before: Int? = null): PublicationHistoryResponse = transaction {
        val rows = Listings.join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
            .selectAll().where {
                (Listings.merchantId eq merchantId) and (before?.let { Listings.id less it.toLong() } ?: Op.TRUE)
            }.orderBy(Listings.id to SortOrder.DESC).limit(51).toList()
        PublicationHistoryResponse(rows.take(50).map {
            PublicationHistoryEntry(it.toListing(), it[Listings.pickupFrom].atZone(KZ_ZONE).toLocalDate().toString(), it[Listings.active])
        }, if (rows.size > 50) rows[49][Listings.id].value.toInt() else null)
    }

    /**
     * Боксы заведения в кабинете.
     *
     * Срок службы бокса — сутки его выдачи. Вчерашнее и всё, что старше,
     * из кабинета уходит: раньше срока не было вовсе, и боксы копились
     * в списке «Опубликованные» с начала работы заведения — каждое утро
     * приходилось глазами искать сегодняшние среди позавчерашних, а
     * подпись «гости видят их прямо сейчас» была неправдой: витрина
     * фильтрует по окну выдачи и вчерашнее не показывает.
     *
     * Сегодняшнее остаётся до конца суток, даже когда окно уже закрылось.
     * Кабинет считает по этому списку выручку дня, и бокс, исчезнувший
     * в 21:00, обнулял бы заведению всю сегодняшнюю статистику.
     *
     * История выдачи от этого не страдает: заказы живут в своей вкладке
     * и на бокс не смотрят.
     */
    fun listings(merchantId: String): List<Listing> = transaction {
        val dayStart = startOfToday()
        Listings
            .join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
            .selectAll().where {
                (Listings.merchantId eq merchantId) and
                    (Listings.active eq true) and
                    (Listings.pickupTo greater dayStart)
            }
            .orderBy(Listings.pickupFrom to SortOrder.ASC)
            .map { it.toListing() }
            .withReserved()
    }

    /**
     * Проставить [Listing.bagsReserved] — сколько боксов держат живые платежи.
     *
     * Без этого кабинет считал брошенную оплату продажей: 3 выставлено,
     * один купили, второй покупатель открыл оплату — и «осталось 1»
     * выглядело как ошибка остатка, хотя через несколько минут бокс
     * возвращался на витрину сам.
     */
    private fun List<Listing>.withReserved(): List<Listing> {
        if (isEmpty()) return this
        val count = Payments.listingId.count()
        val reserved = Payments.select(Payments.listingId, count)
            .where { (Payments.listingId inList map { it.id.toLong() }) and (Payments.status eq PaymentStatus.PENDING) }
            .groupBy(Payments.listingId)
            .associate { it[Payments.listingId] to it[count].toInt() }
        return map { listing ->
            val held = reserved[listing.id.toLong()] ?: 0
            // Не больше, чем реально снято с витрины: старые PENDING без
            // резерва не должны уводить «продано» в минус.
            listing.copy(bagsReserved = held.coerceAtMost((listing.bagsTotal - listing.bagsLeft).coerceAtLeast(0)))
        }
    }

    /**
     * Снять с публикации всё, чьи сутки выдачи прошли.
     *
     * Выборки и так фильтруют по времени, но флаг в базе нужен: без него
     * `active = true` навсегда остаётся у боксов позапрошлого года, и
     * каждый запрос витрины перебирает их заново. Граница та же, что
     * у кабинета, — начало сегодняшнего дня: снять бокс раньше значило бы
     * убрать его из кабинета в тот же вечер. Заказы на такие боксы
     * не трогаются: их выдают по коду, а не по публикации.
     *
     * @return сколько боксов сняли
     */
    fun expireStaleListings(): Int = transaction {
        Listings.update({ (Listings.active eq true) and (Listings.pickupTo lessEq startOfToday()) }) {
            it[active] = false
        }
    }

    /**
     * Публикация товара: сюрприз-бокса или конкретной позиции.
     *
     * Разница только в описании — цена, окно и остаток считаются одинаково,
     * и заказ по позиции ничем не отличается от заказа по боксу.
     */
    /** Бокс опубликован: сюда подключается рассылка пушей (см. PushService). */
    var onListingPublished: (Long) -> Unit = {}

    fun createListing(
        merchantId: String,
        description: String,
        price: Int,
        oldPrice: Int,
        bags: Int,
        date: String,
        from: String,
        to: String,
        kind: ListingKind = ListingKind.SURPRISE_BOX,
        title: String = "",
        photoUrl: String = "",
        requestId: String = "",
        morningFrom: String = "",
        morningTo: String = "",
    ): Listing {
        var newlyCreated = false
        val result = transaction {
            if (requestId.length > 80) throw ApiException(400, ErrorCode.VALIDATION, "Слишком длинный ключ публикации")
            newlyCreated = false
            // Serialize publications for this venue, including requests from older clients.
            Merchants.selectAll().where { Merchants.id eq merchantId }.forUpdate().firstOrNull()
                ?: throw ApiException(404, ErrorCode.VALIDATION, "Заведение не найдено")
            val fingerprint = java.security.MessageDigest.getInstance("SHA-256").digest(
                listOf(description.trim().take(500), price, oldPrice, bags, date, from, to, kind,
                    if (kind == ListingKind.ITEM) title.trim().take(120) else "", photoUrl.trim())
                    // Утреннее окно — только если есть: у обычных публикаций
                    // отпечаток остаётся прежним, и защита от дублей не сбивается.
                    .plus(if (morningFrom.isBlank() && morningTo.isBlank()) emptyList() else listOf(morningFrom, morningTo))
                    .joinToString("") { value -> value.toString().let { "${it.length}:$it" } }.toByteArray(),
            ).joinToString("") { "%02x".format(it) }
            val byKey = if (requestId.isNotBlank()) {
                Listings.selectAll().where {
                    (Listings.merchantId eq merchantId) and (Listings.publicationKey eq requestId)
                }.firstOrNull()
            } else null
            if (byKey != null && byKey[Listings.publicationFingerprint] != fingerprint) {
                throw ApiException(409, ErrorCode.VALIDATION, "Этот запрос уже использован для другой публикации")
            }
            // Та же позиция (цена, время, фото, количество — всё в отпечатке),
            // выставленная этим заведением за последние две минуты, — повторное
            // нажатие, а не новая публикация, даже с новым ключом. Клиент
            // меняет ключ после каждой успешной публикации, и 29.11 Luma coffee
            // так выставила «булочки с маком» четыре раза за 10 секунд, а
            // лишние потом снимала руками.
            val previous = byKey ?: Listings.selectAll().where {
                (Listings.merchantId eq merchantId) and
                    (Listings.publicationFingerprint eq fingerprint) and
                    (Listings.createdAt greater Instant.now().minusSeconds(120)) and
                    (Listings.active eq true)
            }.firstOrNull()
            if (previous != null) {
                return@transaction Listings.join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
                    .selectAll().where { Listings.id eq previous[Listings.id] }.first().toListing()
            }
            if (price <= 0 || oldPrice < price) {
                throw ApiException(400, ErrorCode.VALIDATION, "Цена должна быть больше нуля и меньше старой")
            }
            if (bags !in 1..99) {
                throw ApiException(400, ErrorCode.VALIDATION, "Количество — от 1 до 99")
            }

            val cleanTitle = title.trim().take(120)
            if (kind == ListingKind.ITEM && cleanTitle.length < 2) {
                throw ApiException(400, ErrorCode.VALIDATION, "У позиции должно быть название")
            }

            val cleanPhoto = cleanPhotoUrl(photoUrl)

            val day = runCatching { LocalDate.parse(date) }.getOrElse {
                throw ApiException(400, ErrorCode.VALIDATION, "Дата должна быть в формате ГГГГ-ММ-ДД")
            }
            val window = publicationWindow(day, from, to, morningFrom, morningTo)

            val id = Listings.insertAndGetId {
                it[publicationKey] = requestId.takeIf { key -> key.isNotBlank() }
                it[publicationFingerprint] = fingerprint
                it[Listings.merchantId] = merchantId
                it[Listings.kind] = kind
                // Название хранится только у позиции: у бокса оно бы всплыло
                // в карточке заголовком, которого заведение не писало.
                it[Listings.title] = if (kind == ListingKind.ITEM) cleanTitle else ""
                it[Listings.photoUrl] = cleanPhoto
                it[Listings.description] = description.trim().take(500)
                it[Listings.price] = price
                it[Listings.oldPrice] = oldPrice
                it[bagsTotal] = bags
                it[bagsLeft] = bags
                it[pickupFrom] = window.start
                it[pickupTo] = window.end
                it[pauseFrom] = window.pauseFrom
                it[pauseTo] = window.pauseTo
                it[createdAt] = Instant.now()
            }

            val published = Listings
                .join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
                .selectAll().where { Listings.id eq id }
                .limit(1)
                .map { it.toListing() }
                .first()
            queueTelegramAlert(config, "listing:${id.value}", buildString {
                appendLine("📦 Заведение опубликовало ${if (kind == ListingKind.ITEM) "позицию" else "бокс"}")
                appendLine("Заведение: ${published.name}")
                appendLine("Адрес: ${published.address}")
                if (kind == ListingKind.ITEM) appendLine("Название: $cleanTitle")
                appendLine("Количество: $bags")
                appendLine("Цена заведения: $price ₸")
                append("Выдача: $date, $from–$to")
                if (window.pauseTo != null) append(" и утром $morningFrom–$morningTo")
            })
            newlyCreated = true
            published
        }
        if (newlyCreated) onListingPublished(result.id.toLong())
        return result
    }

    /**
     * Снятие бокса с публикации. Уже оплаченные заказы не трогаем —
     * их всё равно придётся выдать, иначе человек придёт к закрытой двери.
     */
    /**
     * Правка уже выставленной позиции.
     *
     * Нужна потому, что до сих пор ошибку можно было исправить только
     * одним способом — снять бокс с витрины и выставить заново. Вместе
     * с боксом при этом пропадали и оплаченные заказы на него: снятая
     * позиция исчезает из кабинета, а гость приходит за ней к кассе.
     *
     * Дата выдачи не меняется намеренно. Перенести бокс на другой день
     * значит перенести его и для тех, кто уже заплатил, а сказать им об
     * этом нам пока нечем: пуш о переносе не отправляется. Ошиблись днём —
     * это снять и выставить заново, пока никто не купил.
     */
    fun updateListing(
        merchantId: String,
        listingId: Long,
        description: String,
        price: Int,
        oldPrice: Int,
        bags: Int,
        from: String,
        to: String,
        title: String = "",
        photoUrl: String = "",
    ): Listing = transaction {
        val row = Listings.selectAll()
            .where { (Listings.id eq listingId) and (Listings.merchantId eq merchantId) and (Listings.active eq true) }
            .forUpdate()
            .limit(1)
            .firstOrNull()
            ?: throw ApiException(404, ErrorCode.LISTING_NOT_FOUND, "Бокс не найден")

        if (price <= 0 || oldPrice < price) {
            throw ApiException(400, ErrorCode.VALIDATION, "Цена должна быть больше нуля и меньше старой")
        }
        if (bags !in 1..99) {
            throw ApiException(400, ErrorCode.VALIDATION, "Количество — от 1 до 99")
        }

        val kind = row[Listings.kind]
        val cleanTitle = title.trim().take(120)
        if (kind == ListingKind.ITEM && cleanTitle.length < 2) {
            throw ApiException(400, ErrorCode.VALIDATION, "У позиции должно быть название")
        }

        val cleanPhoto = cleanPhotoUrl(photoUrl)

        // День берём у самой позиции: меняются только часы внутри него.
        // У публикации с утренним окном время не правится: вечер мог уже
        // пройти, и «новые часы» сдвинули бы весь срок заказов. Такие окна
        // меняются новой публикацией.
        val day = row[Listings.pickupFrom].atZone(KZ_ZONE).toLocalDate()
        val (start, end) = if (row[Listings.pauseFrom] != null) row[Listings.pickupFrom] to row[Listings.pickupTo]
            else pickupWindow(day, from, to)

        /*
         * Проданное вычитается из нового количества, а не затирается им.
         *
         * bagsLeft — это остаток, и присвоить ему новое «сколько всего»
         * значило бы вернуть на витрину боксы, за которые уже заплатили:
         * из пяти выставленных три купили, заведение исправляет пятёрку
         * на шестёрку — свободных должно стать четыре, а не шесть.
         *
         * Занятые оплатой боксы считаются проданными наравне с купленными:
         * пока платёж жив, бокс закреплён за покупателем.
         */
        val taken = row[Listings.bagsTotal] - row[Listings.bagsLeft]
        if (bags < taken) {
            throw ApiException(
                400,
                ErrorCode.VALIDATION,
                "Уже разобрано боксов: $taken. Меньше этого числа выставить нельзя.",
            )
        }

        Listings.update({ Listings.id eq listingId }) {
            it[Listings.title] = if (kind == ListingKind.ITEM) cleanTitle else ""
            it[Listings.photoUrl] = cleanPhoto
            it[Listings.description] = description.trim().take(500)
            it[Listings.price] = price
            it[Listings.oldPrice] = oldPrice
            it[bagsTotal] = bags
            it[bagsLeft] = bags - taken
            it[pickupFrom] = start
            it[pickupTo] = end
        }

        Listings
            .join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
            .selectAll().where { Listings.id eq listingId }
            .limit(1)
            .map { it.toListing() }
            .withReserved()
            .first()
    }

    fun withdrawListing(merchantId: String, listingId: Long) = transaction {
        val updated = Listings.update({
            (Listings.id eq listingId) and (Listings.merchantId eq merchantId)
        }) {
            it[active] = false
        }
        if (updated == 0) throw ApiException(404, ErrorCode.LISTING_NOT_FOUND, "Бокс не найден")
    }

    /** Close uncollected paid orders, including orders for withdrawn listings. */
    fun expireStaleOrders(merchantId: String? = null, now: Instant = Instant.now()): Int = transaction {
        val expiredListings = Listings.select(Listings.id).where { Listings.pickupTo lessEq now }
        if (merchantId != null) expiredListings.andWhere { Listings.merchantId eq merchantId }
        Orders.update({
            (Orders.status eq OrderStatus.ACTIVE) and (Orders.listingId inSubQuery expiredListings)
        }) {
            it[status] = OrderStatus.NO_SHOW
            it[closedAt] = now
        }
    }

    fun orders(merchantId: String): List<MerchantOrderDto> = transaction {
        // Refresh the stored status before building the dashboard, even between worker runs.
        expireStaleOrders(merchantId)
        Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .join(Users, JoinType.INNER, Orders.userId, Users.id)
            .selectAll().where { Listings.merchantId eq merchantId }
            .orderBy(Orders.createdAt to SortOrder.DESC)
            .map { it.toMerchantOrder() }
    }

    /**
     * Подтверждение выдачи по коду. Единственный способ закрыть заказ —
     * со стороны заведения: раньше статус менял сам покупатель, то есть
     * любой мог отметить бокс полученным, не приходя.
     */
    fun confirmPickup(merchantId: String, rawCode: String): MerchantOrderDto = transaction {
        val code = rawCode.trim().filter(Char::isDigit)
        // Ищем среди активных, а не среди всех: раньше брался просто самый
        // свежий заказ с таким кодом, и закрытый заказ перекрывал живой —
        // человек с валидным кодом получал «код уже использован».
        val active = Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .join(Users, JoinType.INNER, Orders.userId, Users.id)
            .selectAll().where {
                (Orders.pickupCode eq code) and
                    (Listings.merchantId eq merchantId) and
                    (Orders.status eq OrderStatus.ACTIVE)
            }
            .orderBy(Orders.createdAt to SortOrder.DESC)
            .toList()

        if (active.size > 1) {
            // Коды уникальны среди активных заказов заведения (см. OrderService),
            // так что сюда попасть можно только из данных, созданных старой версией.
            throw ApiException(
                409,
                ErrorCode.VALIDATION,
                "Код неоднозначен: два активных заказа с ним. Закройте заказ по номеру.",
            )
        }

        val row = active.firstOrNull() ?: run {
            val closed = Orders
                .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
                .selectAll().where { (Orders.pickupCode eq code) and (Listings.merchantId eq merchantId) }
                .orderBy(Orders.createdAt to SortOrder.DESC)
                .limit(1)
                .firstOrNull()
            if (closed != null) {
                throw ApiException(
                    409,
                    ErrorCode.ORDER_ALREADY_CLOSED,
                    "Код уже использован — заказ ${closed[Orders.id]} " +
                        "со статусом «${closed[Orders.status].label}»",
                )
            }
            throw ApiException(404, ErrorCode.ORDER_NOT_FOUND, "Код не найден")
        }

        // Условие по статусу внутри UPDATE: между выборкой выше и этой
        // строкой покупатель мог нажать «отменить» со своего телефона,
        // и тогда он получал и бокс, и возврат денег.
        val picked = Orders.update({
            (Orders.id eq row[Orders.id]) and (Orders.status eq OrderStatus.ACTIVE)
        }) {
            it[status] = OrderStatus.PICKED_UP
            it[closedAt] = Instant.now()
        }
        if (picked == 0) {
            throw ApiException(
                409,
                ErrorCode.ORDER_ALREADY_CLOSED,
                "Заказ только что закрыли — покупатель отменил его или его выдали с другого устройства",
            )
        }
        row.toMerchantOrder().copy(status = OrderStatus.PICKED_UP)
    }

    /**
     * QR выдачи заведения: тот, что печатают и держат у кассы.
     *
     * Токен создаётся при первом обращении, а не при заведении партнёра:
     * заведения существовали до этой возможности, и раздавать им токены
     * миграцией — значит выдать код тем, кто им никогда не воспользуется.
     *
     * @param rotate перевыпустить: старая наклейка сразу перестаёт работать
     */
    fun pickupQr(merchantId: String, rotate: Boolean = false): MerchantPickupQrResponse = transaction {
        // Сначала строка, и только потом колонка: `map { it[token] }.firstOrNull()`
        // отдаёт null и когда заведения нет, и когда токен ещё не выдан, —
        // а это первое обращение любого заведения.
        val row = Merchants.selectAll().where { Merchants.id eq merchantId }.limit(1).firstOrNull()
            ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Заведение не найдено")
        val current = row[Merchants.pickupQrToken]

        val token = if (rotate || current.isNullOrBlank()) {
            val fresh = randomToken(12)
            Merchants.update({ Merchants.id eq merchantId }) { it[pickupQrToken] = fresh }
            fresh
        } else {
            current
        }

        val url = "${config.publicSiteUrl}/q/$token"
        MerchantPickupQrResponse(token = token, url = url, svg = qrSvg(url))
    }

    /** Неявка: бокс на витрину не возвращается, деньги остаются заведению. */
    fun markNoShow(merchantId: String, orderId: String): MerchantOrderDto = transaction {
        val row = Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .join(Users, JoinType.INNER, Orders.userId, Users.id)
            .selectAll().where { (Orders.id eq orderId) and (Listings.merchantId eq merchantId) }
            .limit(1)
            .firstOrNull()
            ?: throw ApiException(404, ErrorCode.ORDER_NOT_FOUND, "Заказ не найден")

        // Как и в confirmPickup: статус проверяется самой СУБД внутри UPDATE.
        val marked = Orders.update({
            (Orders.id eq orderId) and (Orders.status eq OrderStatus.ACTIVE)
        }) {
            it[status] = OrderStatus.NO_SHOW
            it[closedAt] = Instant.now()
        }
        if (marked == 0) throw ApiException(409, ErrorCode.ORDER_ALREADY_CLOSED, "Заказ уже закрыт")

        row.toMerchantOrder().copy(status = OrderStatus.NO_SHOW)
    }

    /**
     * Правка карточки самим заведением.
     *
     * Раньше всё это заводилось один раз при одобрении заявки и менялось
     * только через нас: заведение переезжало, меняло вывеску или счёт —
     * и писало в поддержку, если вообще вспоминало. Витрина при этом
     * продолжала звать людей по старому адресу.
     *
     * Координаты приходят готовыми: геокодер живёт в маршруте, потому что
     * ходит в сеть, а здесь транзакция. Не нашлось — оставляем прежнюю
     * точку: заведение без точки не находят вовсе, и это хуже, чем точка
     * с прошлого адреса.
     */
    fun updateProfile(
        merchantId: String,
        name: String,
        address: String,
        imageUrl: String,
        payoutAccount: PayoutAccountDto,
        lat: Double? = null,
        lng: Double? = null,
    ): MerchantDto = transaction {
        val cleanName = name.trim().take(150)
        if (cleanName.length < 2) {
            throw ApiException(400, ErrorCode.VALIDATION, "Название заведения не может быть пустым")
        }

        val cleanAddress = address.trim().take(300)
        if (cleanAddress.length < 4) {
            throw ApiException(400, ErrorCode.VALIDATION, "Укажите адрес: по нему покупатель идёт ногами")
        }

        val cleanPhoto = cleanPhotoUrl(imageUrl)

        // Реквизиты проверяются по-настоящему, вплоть до контрольной суммы
        // счёта: платёж по кривому IBAN не отбивается на месте, а уходит и
        // возвращается через два дня — всё это время заведение считает,
        // что деньги в пути.
        val account = normalizePayoutAccount(payoutAccount)

        // Реквизиты владелец заполняет один раз, дальше их меняет только
        // поддержка (панель администратора). Так кабинет не требует заново
        // входить по почте, а увести выплаты на чужой счёт из кабинета
        // нельзя, даже получив доступ к телефону владельца.
        val current = Merchants.selectAll().where { Merchants.id eq merchantId }.limit(1).firstOrNull()
            ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Заведение не найдено")
        if (!current[Merchants.payoutIban].isNullOrBlank()) {
            val same = account != null &&
                account.iban == current[Merchants.payoutIban] &&
                account.bic == current[Merchants.payoutBic] &&
                account.bin == current[Merchants.payoutBin] &&
                account.name == current[Merchants.payoutName]
            if (!same) throw ApiException(
                403, ErrorCode.FORBIDDEN,
                "Реквизиты уже заполнены. Чтобы их изменить, напишите в поддержку Sarqyt.",
            )
        }

        val updated = Merchants.update({ Merchants.id eq merchantId }) {
            it[Merchants.name] = cleanName
            it[Merchants.address] = cleanAddress
            it[Merchants.imageUrl] = cleanPhoto
            it[Merchants.payoutIban] = account?.iban
            it[Merchants.payoutBic] = account?.bic.orEmpty()
            it[Merchants.payoutBin] = account?.bin.orEmpty()
            it[Merchants.payoutName] = account?.name.orEmpty()
            if (lat != null && lng != null) {
                it[Merchants.lat] = lat
                it[Merchants.lng] = lng
            }
        }
        if (updated == 0) throw ApiException(401, ErrorCode.UNAUTHORIZED, "Заведение не найдено")

        Merchants.selectAll().where { Merchants.id eq merchantId }.limit(1).first().toMerchantDto()
    }

    /**
     * Выплаты. Считаются по выданным боксам и неявкам: неявка для заведения
     * — такая же выручка, еда была собрана и списана.
     *
     * Кроме итога за всё время экран отвечает на вопрос, который заведение
     * задаёт каждый вечер: сколько придёт сегодня. Поэтому закрытые заказы
     * делятся на два — те, что уже накрыты переводом, и те, что ждут
     * ближайшего.
     */
    fun payouts(merchantId: String): PayoutsResponse = transaction {
        val merchant = Merchants.selectAll().where { Merchants.id eq merchantId }.limit(1).firstOrNull()
            ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Заведение не найдено")

        val closed = Orders
            .join(Listings, JoinType.INNER, Orders.listingId, Listings.id)
            .selectAll().where {
                (Listings.merchantId eq merchantId) and
                    (Orders.status inList listOf(OrderStatus.PICKED_UP, OrderStatus.NO_SHOW))
            }
            .map { Triple(it[Orders.pricePaid], it[Orders.serviceFee], it[Orders.payoutId]) }

        // gross — сколько заплатили покупатели, commission — сервисный сбор
        // Sarqyt App внутри этой суммы. Заведению уходит разница, то есть
        // ровно цена боксов: из его выручки не удерживается ничего.
        val gross = closed.sumOf { it.first }
        val fees = closed.sumOf { it.second }

        val history = Payouts.selectAll()
            .where { (Payouts.merchantId eq merchantId) and (Payouts.status neq PayoutStatus.RETURNED.name) }
            .orderBy(Payouts.paidAt to SortOrder.DESC)
            .limit(PAYOUT_HISTORY)
            .map { row ->
                PayoutDto(
                    id = row[Payouts.id],
                    merchantId = merchantId,
                    merchant = merchant[Merchants.name],
                    amount = row[Payouts.amount],
                    orders = row[Payouts.orders],
                    commission = row[Payouts.commission],
                    paidAt = ISO.format(row[Payouts.paidAt]),
                    destination = row[Payouts.destination],
                    destinationName = row[Payouts.destinationName],
                    note = row[Payouts.note],
                    status = row.payoutStatus(),
                    batchId = row[Payouts.batchId],
                )
            }

        PayoutsResponse(
            gross = gross,
            commission = fees,
            net = gross - fees,
            closedOrders = closed.size,
            // «Перечислено» берётся из самих переводов, а не из заказов
            // с отметкой: перевод — это то, что ушло из Kaspi, и сходиться
            // заведение будет с ним, а не с нашим пересчётом его заказов.
            // Вернувшийся из банка перевод в «перечислено» не входит:
            // денег заведение не получило, а его заказы уже вернулись
            // в очередь и уедут следующим реестром.
            paid = Payouts.selectAll()
                .where { (Payouts.merchantId eq merchantId) and (Payouts.status neq PayoutStatus.RETURNED.name) }
                .sumOf { it[Payouts.amount] },
            pending = closed.filter { it.third == null }.sumOf { it.first - it.second },
            payouts = history,
        )
    }
}

private fun ResultRow.toMerchantDto() = MerchantDto(
    id = this[Merchants.id],
    name = this[Merchants.name],
    category = this[Merchants.category],
    city = this[Merchants.city],
    address = this[Merchants.address],
    serviceFee = this[Merchants.serviceFee],
    imageUrl = this[Merchants.imageUrl],
    payoutAccount = PayoutAccountDto(
        iban = this[Merchants.payoutIban].orEmpty(),
        bic = this[Merchants.payoutBic],
        bin = this[Merchants.payoutBin],
        name = this[Merchants.payoutName],
    ),
    ownerEmail = this[Merchants.ownerEmail].orEmpty(),
)

private fun ResultRow.toMerchantOrder(): MerchantOrderDto {
    // Имя человек указывает сам и указывает не всегда. Раньше вместо него
    // подставлялся телефон, но он больше не обязателен — за ним стоит почта,
    // по которой человек и заходил.
    val name = listOf(this[Users.firstName], this[Users.lastName])
        .filter { it.isNotBlank() }
        .joinToString(" ")
        .ifBlank { this[Users.phone] ?: this[Users.email] ?: "Покупатель" }

    return MerchantOrderDto(
        id = this[Orders.id],
        listingId = this[Orders.listingId].toInt(),
        pickupCode = this[Orders.pickupCode],
        customer = name,
        pricePaid = this[Orders.pricePaid],
        status = this[Orders.status],
        window = shortWindow(this[Listings.pickupFrom], this[Listings.pickupTo], this[Listings.pauseFrom], this[Listings.pauseTo]),
        createdAt = ISO.format(this[Orders.createdAt]),
        serviceFee = this[Orders.serviceFee],
        itemTitle = this[Listings.title],
    )
}

/** Сколько переводов показывать в кабинете: месяц ежевечерних. */
private const val PAYOUT_HISTORY = 30

/**
 * Состояние перевода из строки базы: как и в панели, незнакомое значение
 * читается как «сошёлся с выпиской» — кабинет заведения должен показывать
 * историю, а не ошибку.
 */
private fun ResultRow.payoutStatus(): PayoutStatus =
    runCatching { PayoutStatus.valueOf(this[Payouts.status]) }.getOrDefault(PayoutStatus.SETTLED)

/**
 * Ссылка на фото, проверенная по схеме: в карточку она попадает как есть,
 * и javascript: оттуда в вебе отработает ровно так, как выглядит.
 * Пустая строка допустима — фото необязательно.
 */
private fun cleanPhotoUrl(raw: String): String {
    val url = raw.trim().take(500)
    if (url.isNotEmpty() && !url.startsWith("https://") && !url.startsWith("http://")) {
        throw ApiException(400, ErrorCode.VALIDATION, "Ссылка на фото должна начинаться с https://")
    }
    return url
}

/** Окно выдачи внутри дня [day]: непустое и ещё не прошедшее. */
private class PublicationWindow(val start: Instant, val end: Instant, val pauseFrom: Instant?, val pauseTo: Instant?)

/**
 * Окно публикации: вечернее [from]–[to] в [day] и, если задано, утреннее
 * [morningFrom]–[morningTo] на следующий день. Утреннее склеивается
 * с вечерним в одно окно с ночным перерывом — см. [Listings.pauseFrom].
 */
private fun publicationWindow(day: LocalDate, from: String, to: String, morningFrom: String, morningTo: String): PublicationWindow {
    if (morningFrom.isBlank() && morningTo.isBlank()) {
        val (start, end) = pickupWindow(day, from, to)
        return PublicationWindow(start, end, null, null)
    }
    // Вечер может быть уже позади — публикация тогда живёт ради утра.
    val (start, evening) = pickupWindow(day, from, to, allowPast = true)
    val (morning, end) = runCatching { pickupWindow(day.plusDays(1), morningFrom, morningTo) }.getOrElse {
        throw ApiException(400, ErrorCode.VALIDATION, "Проверьте утреннее окно выдачи: начало раньше конца, формат ЧЧ:ММ")
    }
    return PublicationWindow(start, end, evening, morning)
}

private fun pickupWindow(day: LocalDate, from: String, to: String, allowPast: Boolean = false): Pair<Instant, Instant> {
    val start = runCatching { day.atTime(LocalTime.parse(from)).atZone(KZ_ZONE).toInstant() }
        .getOrElse { throw ApiException(400, ErrorCode.VALIDATION, "Время начала окна некорректно") }
    val end = runCatching { day.atTime(LocalTime.parse(to)).atZone(KZ_ZONE).toInstant() }
        .getOrElse { throw ApiException(400, ErrorCode.VALIDATION, "Время конца окна некорректно") }

    if (!end.isAfter(start)) {
        throw ApiException(400, ErrorCode.VALIDATION, "Окно выдачи должно заканчиваться позже начала")
    }
    if (!allowPast && end.isBefore(Instant.now())) {
        throw ApiException(400, ErrorCode.VALIDATION, "Окно выдачи уже прошло")
    }
    return start to end
}
