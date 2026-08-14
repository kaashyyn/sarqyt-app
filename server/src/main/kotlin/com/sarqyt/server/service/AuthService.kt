package com.sarqyt.server.service

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.sarqyt.api.ErrorCode
import com.sarqyt.model.Gender
import com.sarqyt.model.UserProfile
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config
import com.sarqyt.server.db.AuthCodes
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.PushTokens
import com.sarqyt.server.db.Users
import com.sarqyt.server.security.constantTimeEquals
import com.sarqyt.server.security.hmacSha256
import com.sarqyt.server.security.numericCode
import com.sarqyt.server.security.randomToken
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import org.jetbrains.exposed.sql.SqlExpressionBuilder.minus
import org.jetbrains.exposed.sql.SqlExpressionBuilder.plus
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.transactions.transaction
import org.slf4j.LoggerFactory
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.UUID

private val log = LoggerFactory.getLogger("Auth")

/** Сколько живёт код и сколько попыток даётся на ввод. */
private const val CODE_TTL_MINUTES = 5L
private const val MAX_ATTEMPTS = 5
private const val RESEND_COOLDOWN_SECONDS = 60L

/**
 * Шесть цифр вместо четырёх: при пяти попытках на код и лимите запросов
 * перебор четырёхзначного упирался в тысячи запросов — достижимо. Шесть
 * дают миллион вариантов при том же удобстве ввода.
 */
private const val CODE_LENGTH = 6

class AuthService(private val config: Config) {

    private val algorithm: Algorithm = Algorithm.HMAC256(config.jwtSecret)

    /** Момент отзыва админских сессий: субъект один, строки в базе нет. */
    @Volatile
    private var adminSessionsRevokedAt: Instant? = null

    /**
     * Проверка пароля админки.
     *
     * Сравниваем не строки, а их HMAC: длина пароля не утекает по времени
     * ответа, а сам он не лежит в памяти рядом с пришедшим значением
     * в виде, удобном для сравнения побайтово.
     */
    fun checkAdminPassword(password: String): Boolean {
        if (!config.adminEnabled) return false
        return constantTimeEquals(
            hmacSha256(config.jwtSecret, "admin:${config.adminPassword}"),
            hmacSha256(config.jwtSecret, "admin:${password.trim()}"),
        )
    }

    /**
     * Отправка кода входа.
     *
     * Возвращает код вызывающему **только** если это явно разрешено
     * (SMS_CODE_IN_RESPONSE). Иначе код уходит в лог сервера: пока нет
     * договора с SMS-провайдером, его можно достать оттуда, но нельзя
     * получить, просто спросив API за чужой номер.
     */
    fun requestCode(rawPhone: String): String? = transaction {
        val phone = normalizePhone(rawPhone)
        val now = Instant.now()

        val existing = AuthCodes.selectAll().where { AuthCodes.phone eq phone }.limit(1).firstOrNull()
        if (existing != null) {
            val issuedAt = existing[AuthCodes.createdAt]
            val since = ChronoUnit.SECONDS.between(issuedAt, now)
            // Защита от SMS-бомбинга (BACKEND_TZ.md §5).
            if (since < RESEND_COOLDOWN_SECONDS) {
                throw ApiException(
                    429,
                    ErrorCode.TOO_MANY_REQUESTS,
                    "Новый код можно запросить через ${RESEND_COOLDOWN_SECONDS - since} с",
                )
            }
        }

        val code = numericCode(CODE_LENGTH)
        AuthCodes.upsert {
            it[AuthCodes.phone] = phone
            it[codeHash] = hmacSha256(config.jwtSecret, "$phone:$code")
            it[expiresAt] = now.plus(CODE_TTL_MINUTES, ChronoUnit.MINUTES)
            it[attempts] = 0
            it[createdAt] = now
        }

        // TODO: боевая отправка через SMS-провайдера РК, когда будет договор.
        if (config.smsSimulated) {
            log.warn("SMS не подключены: код входа для {} — {}", maskPhone(phone), code)
        }
        if (config.smsCodeInResponse) code else null
    }

    /** Проверка кода. Возвращает пользователя и признак «создан только что». */
    fun verify(rawPhone: String, code: String): Pair<UserProfile, Boolean> = transaction {
        val phone = normalizePhone(rawPhone)
        val row = AuthCodes.selectAll().where { AuthCodes.phone eq phone }.limit(1).firstOrNull()
            ?: throw ApiException(400, ErrorCode.INVALID_CODE, "Код не запрашивали или он уже использован")

        if (row[AuthCodes.expiresAt] < Instant.now()) {
            AuthCodes.deleteWhere { AuthCodes.phone eq phone }
            throw ApiException(400, ErrorCode.CODE_EXPIRED, "Код истёк, запросите новый")
        }
        if (row[AuthCodes.attempts] >= MAX_ATTEMPTS) {
            AuthCodes.deleteWhere { AuthCodes.phone eq phone }
            throw ApiException(429, ErrorCode.TOO_MANY_REQUESTS, "Слишком много попыток, запросите новый код")
        }
        val expected = hmacSha256(config.jwtSecret, "$phone:${code.trim()}")
        if (!constantTimeEquals(row[AuthCodes.codeHash], expected)) {
            AuthCodes.update({ AuthCodes.phone eq phone }) {
                it[attempts] = AuthCodes.attempts + 1
            }
            throw ApiException(400, ErrorCode.INVALID_CODE, "Неверный код")
        }

        AuthCodes.deleteWhere { AuthCodes.phone eq phone }

        val existing = Users.selectAll().where { Users.phone eq phone }.limit(1).firstOrNull()
        if (existing != null) {
            Users.update({ Users.phone eq phone }) { it[lastSeenAt] = Instant.now() }
            existing.toProfile() to false
        } else {
            val id = UUID.randomUUID().toString()
            Users.insert {
                it[Users.id] = id
                it[Users.phone] = phone
                it[createdAt] = Instant.now()
                it[lastSeenAt] = Instant.now()
            }
            UserProfile(phone = phone) to true
        }
    }

    fun completeOnboarding(
        userId: String,
        firstName: String,
        lastName: String,
        gender: Gender?,
        age: Int?,
        city: String?,
    ): UserProfile = transaction {
        Users.update({ Users.id eq userId }) {
            it[Users.firstName] = firstName.take(100)
            it[Users.lastName] = lastName.take(100)
            it[Users.gender] = gender
            it[Users.age] = age
            if (city != null) it[Users.city] = city
        }
        user(userId) ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Сессия недействительна")
    }

    fun user(userId: String): UserProfile? = transaction {
        Users.selectAll()
            .where { (Users.id eq userId) and Users.deletedAt.isNull() }
            .limit(1)
            .map { it.toProfile() }
            .firstOrNull()
    }

    fun userIdByPhone(phone: String): String? = transaction {
        Users.selectAll().where { Users.phone eq normalizePhone(phone) }.limit(1)
            .map { it[Users.id] }
            .firstOrNull()
    }

    // ── Сессии ───────────────────────────────────────────────

    fun issueToken(userId: String, subjectType: String = "user"): String {
        val now = Instant.now()
        val expires = when (subjectType) {
            "merchant" -> now.plus(config.jwtMerchantTtlHours, ChronoUnit.HOURS)
            "admin" -> now.plus(config.jwtAdminTtlHours, ChronoUnit.HOURS)
            else -> now.plus(config.jwtTtlDays, ChronoUnit.DAYS)
        }
        return JWT.create()
            .withIssuer(config.jwtIssuer)
            .withClaim("sub", userId)
            .withClaim("typ", subjectType)
            // Момент выдачи нужен для отзыва: всё, что старше sessions_revoked_at,
            // сервер перестаёт принимать.
            .withIssuedAt(Date.from(now))
            .withJWTId(UUID.randomUUID().toString())
            .withExpiresAt(Date.from(expires))
            .sign(algorithm)
    }

    /**
     * Токен ещё действителен? Проверяется отзыв: без этого «выйти»
     * означало стереть токен на своём устройстве, а украденный работал
     * до конца срока.
     */
    fun isSessionAlive(subjectType: String, subjectId: String, issuedAt: Instant?): Boolean = transaction {
        // У админки нет строки в базе: субъект один, и момент отзыва
        // держится в памяти процесса. Перезапуск сервера гасит сессию —
        // для панели, которую открывают на час, это скорее плюс.
        if (subjectType == "admin") {
            val revoked = adminSessionsRevokedAt
            return@transaction revoked == null || (issuedAt != null && issuedAt.plusSeconds(1).isAfter(revoked))
        }

        val revokedAt: Instant? = if (subjectType == "merchant") {
            val row = Merchants.selectAll().where { Merchants.id eq subjectId }.limit(1).firstOrNull()
                ?: return@transaction false
            if (!row[Merchants.active]) return@transaction false
            row[Merchants.sessionsRevokedAt]
        } else {
            val row = Users.selectAll().where { Users.id eq subjectId }.limit(1).firstOrNull()
                ?: return@transaction false
            if (row[Users.deletedAt] != null) return@transaction false
            row[Users.sessionsRevokedAt]
        }

        // Отзыва не было — токен действителен до своего exp.
        if (revokedAt == null) return@transaction true

        // Секунда допуска: iat в JWT округляется до секунд, и токен, выданный
        // в ту же секунду, что и отзыв, иначе умирал бы сразу после выдачи.
        issuedAt != null && issuedAt.plusSeconds(1).isAfter(revokedAt)
    }

    /** Выход со всех устройств. */
    fun revokeSessions(subjectType: String, subjectId: String) = transaction {
        val now = Instant.now()
        if (subjectType == "admin") {
            adminSessionsRevokedAt = now
            return@transaction
        }
        if (subjectType == "merchant") {
            Merchants.update({ Merchants.id eq subjectId }) { it[sessionsRevokedAt] = now }
        } else {
            Users.update({ Users.id eq subjectId }) { it[sessionsRevokedAt] = now }
        }
        Unit
    }

    /**
     * Удаление аккаунта — требование Google Play и здравого смысла.
     *
     * Строку не удаляем: на неё ссылаются заказы, а заведению нужно
     * закрыть уже оплаченный бокс. Стираем ПДн, обезличиваем заказы
     * и гасим все сессии.
     */
    fun deleteAccount(userId: String) = transaction {
        val now = Instant.now()
        val updated = Users.update({ (Users.id eq userId) and Users.deletedAt.isNull() }) {
            it[phone] = "deleted:" + randomToken(10)
            it[firstName] = ""
            it[lastName] = ""
            it[gender] = null
            it[age] = null
            it[city] = null
            it[deletedAt] = now
            it[sessionsRevokedAt] = now
        }
        if (updated == 0) throw ApiException(404, ErrorCode.UNAUTHORIZED, "Аккаунт уже удалён")
        PushTokens.deleteWhere { PushTokens.userId eq userId }
        log.info("Аккаунт {} удалён по запросу пользователя, заказов затронуто: {}", userId,
            Orders.selectAll().where { Orders.userId eq userId }.count())
    }

    /** +7 700 000 00 00, 8700…, 7700… — всё приводим к +7XXXXXXXXXX. */
    private fun normalizePhone(raw: String): String {
        val digits = raw.filter(Char::isDigit)
        val national = when {
            digits.length == 11 && (digits.startsWith("8") || digits.startsWith("7")) -> digits.drop(1)
            digits.length == 10 -> digits
            else -> throw ApiException(400, ErrorCode.VALIDATION, "Некорректный номер телефона")
        }
        return "+7$national"
    }

    /** В логи не должен попадать номер целиком: логи читает больше людей, чем базу. */
    private fun maskPhone(phone: String): String =
        if (phone.length < 6) "***" else phone.take(4) + "***" + phone.takeLast(2)
}

internal fun ResultRow.toProfile(): UserProfile = UserProfile(
    firstName = this[Users.firstName],
    lastName = this[Users.lastName],
    phone = this[Users.phone],
    gender = this[Users.gender],
    age = this[Users.age],
)
