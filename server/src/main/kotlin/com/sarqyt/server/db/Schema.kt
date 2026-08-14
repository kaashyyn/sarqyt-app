package com.sarqyt.server.db

import com.sarqyt.api.PaymentStatus
import com.sarqyt.model.Category
import com.sarqyt.model.Gender
import com.sarqyt.model.OrderStatus
import org.jetbrains.exposed.dao.id.LongIdTable
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.javatime.timestamp

/**
 * Схема БД по BACKEND_TZ.md §3.
 *
 * Типы подобраны так, чтобы один и тот же DDL работал и в PostgreSQL,
 * и в H2 в режиме совместимости: UUID генерируются в коде, а не
 * через gen_random_uuid(), и нет специфичных для Postgres расширений.
 */

object Users : Table("users") {
    val id = varchar("id", 36)
    val phone = varchar("phone", 20).uniqueIndex()
    val firstName = varchar("first_name", 100).default("")
    val lastName = varchar("last_name", 100).default("")
    val gender = enumerationByName("gender", 16, Gender::class).nullable()
    val age = integer("age").nullable()
    val city = varchar("city", 50).nullable()
    val createdAt = timestamp("created_at")
    val lastSeenAt = timestamp("last_seen_at").nullable()
    /**
     * Момент отзыва сессий. Токен, выданный раньше, больше не принимается —
     * без этого «выйти» означало лишь стереть токен на своём устройстве,
     * а украденный работал ещё месяц.
     */
    val sessionsRevokedAt = timestamp("sessions_revoked_at").nullable()
    /** Аккаунт удалён пользователем: ПДн стёрты, заказы обезличены. */
    val deletedAt = timestamp("deleted_at").nullable()

    override val primaryKey = PrimaryKey(id)
}

/** Одноразовые коды входа. Хранится хэш, не сам код. */
object AuthCodes : Table("auth_codes") {
    val phone = varchar("phone", 20)
    val codeHash = varchar("code_hash", 64)
    val expiresAt = timestamp("expires_at")
    val attempts = integer("attempts").default(0)
    val createdAt = timestamp("created_at")

    override val primaryKey = PrimaryKey(phone)
}

object Merchants : Table("merchants") {
    val id = varchar("id", 36)
    val name = varchar("name", 150)
    val category = enumerationByName("category", 24, Category::class)
    val city = varchar("city", 50)
    val lat = double("lat")
    val lng = double("lng")
    val address = text("address")
    val rating = float("rating").default(4.8f)
    val imageUrl = text("image_url")
    val commissionPct = integer("commission_pct").default(25)
    /**
     * Код входа в кабинет: хранится как HMAC, а не открытым текстом —
     * дамп базы больше не даёт доступа во все кабинеты сразу.
     */
    val loginCodeHash = varchar("login_code_hash", 64).nullable().uniqueIndex()
    /**
     * Старая колонка с кодом в открытом виде. Оставлена только ради
     * миграции существующих заведений (см. [migrateLoginCodes]); после
     * первого запуска новой версии всегда null.
     */
    val loginCode = varchar("login_code", 32).nullable()
    val active = bool("active").default(true)
    val createdAt = timestamp("created_at")
    /** Отзыв токенов кабинета — см. [Users.sessionsRevokedAt]. */
    val sessionsRevokedAt = timestamp("sessions_revoked_at").nullable()

    override val primaryKey = PrimaryKey(id)
}

object Listings : LongIdTable("listings") {
    val merchantId = varchar("merchant_id", 36).references(Merchants.id)
    val description = text("description")
    val price = integer("price")
    val oldPrice = integer("old_price")
    val bagsTotal = integer("bags_total")
    val bagsLeft = integer("bags_left")
    val pickupFrom = timestamp("pickup_from")
    val pickupTo = timestamp("pickup_to")
    val active = bool("active").default(true)
    val createdAt = timestamp("created_at")

    init {
        index(false, merchantId)
        index(false, pickupFrom, pickupTo)
    }
}

object Orders : Table("orders") {
    val id = varchar("id", 24)
    val userId = varchar("user_id", 36).references(Users.id)
    val listingId = long("listing_id").references(Listings.id)
    val status = enumerationByName("status", 16, OrderStatus::class)
    val pickupCode = varchar("pickup_code", 8)
    val pricePaid = integer("price_paid")
    val savedMoney = integer("saved_money")
    val savedCo2Kg = float("saved_co2_kg").default(2.5f)
    val createdAt = timestamp("created_at")
    val closedAt = timestamp("closed_at").nullable()

    override val primaryKey = PrimaryKey(id)

    init {
        index(false, userId)
        index(false, listingId)
        // Код выдачи ищется при подтверждении в кабинете заведения.
        index(false, pickupCode)
    }
}

object Payments : Table("payments") {
    val id = varchar("id", 36)
    val userId = varchar("user_id", 36).references(Users.id)
    val listingId = long("listing_id").references(Listings.id)
    val amount = integer("amount")
    val status = enumerationByName("status", 16, PaymentStatus::class)
    /** Внешний ID от Kaspi. Уникален — защита от повторного вебхука. */
    val kaspiPaymentId = varchar("kaspi_payment_id", 100).nullable().uniqueIndex()
    val orderId = varchar("order_id", 24).nullable()
    val createdAt = timestamp("created_at")
    val confirmedAt = timestamp("confirmed_at").nullable()

    override val primaryKey = PrimaryKey(id)
}

object PushTokens : Table("push_tokens") {
    val userId = varchar("user_id", 36).references(Users.id)
    // varchar, а не text: поле входит в первичный ключ, а text в PK
    // не индексируется одинаково в PostgreSQL и H2.
    val token = varchar("token", 255)
    val platform = varchar("platform", 10).default("android")
    val createdAt = timestamp("created_at")

    override val primaryKey = PrimaryKey(userId, token)
}

/**
 * IP, отбитые из админки.
 *
 * Лежат в базе, а не только в памяти: перезапуск контейнера не должен
 * снимать бан — иначе достаточно дождаться передеплоя. Проверка идёт
 * по кэшу в памяти, база тут — хранилище, а не горячий путь.
 */
object BannedIps : Table("banned_ips") {
    val ip = varchar("ip", 45)
    val reason = varchar("reason", 200).default("")
    val bannedAt = timestamp("banned_at")
    /** null — бессрочно. */
    val until = timestamp("until").nullable()

    override val primaryKey = PrimaryKey(ip)
}

val ALL_TABLES = arrayOf(Users, AuthCodes, Merchants, Listings, Orders, Payments, PushTokens, BannedIps)
