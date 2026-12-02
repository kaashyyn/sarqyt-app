package com.sarqyt.server.service

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.SessionDto
import com.sarqyt.model.Gender
import com.sarqyt.model.UserProfile
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config
import com.sarqyt.server.db.LoginCodes
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.PushTokens
import com.sarqyt.server.db.ServerState
import com.sarqyt.server.db.Sessions
import com.sarqyt.server.db.Users
import com.sarqyt.server.security.constantTimeEquals
import com.sarqyt.server.security.hmacSha256
import com.sarqyt.server.security.numericCode
import com.sarqyt.server.security.RateLimiter
import com.sarqyt.server.security.Totp
import com.sarqyt.server.security.randomToken
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNull
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import org.jetbrains.exposed.sql.SqlExpressionBuilder.minus
import org.jetbrains.exposed.sql.SqlExpressionBuilder.neq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.plus
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.upsert
import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private val log = LoggerFactory.getLogger("Auth")

/** Сколько живёт код и сколько попыток даётся на ввод. */
/** Как часто отметка присутствия доходит до базы. */
private const val TOUCH_INTERVAL_MINUTES = 5L

private const val CODE_TTL_MINUTES = 5L
private const val MAX_ATTEMPTS = 5
private const val RESEND_COOLDOWN_SECONDS = 60L

/**
 * Попыток ввода кода на адрес, назначение и сетевой источник за сутки.
 *
 * Пять попыток на код не останавливают перебор сами по себе: код можно
 * запрашивать заново раз в минуту, и за сутки набегает семь тысяч
 * попыток — около процента шанса угадать миллион вариантов. Живому
 * человеку двадцати хватает с запасом, после успешного входа счётчик
 * обнуляется.
 */
private const val MAX_DAILY_ATTEMPTS = 20

/**
 * Шесть цифр вместо четырёх: при пяти попытках на код и лимите запросов
 * перебор четырёхзначного упирался в тысячи запросов — достижимо. Шесть
 * дают миллион вариантов при том же удобстве ввода.
 */
private const val CODE_LENGTH = 6

/**
 * Редакция условий использования и политики конфиденциальности, под которой
 * сейчас стоит сноска на экране входа. Меняется вместе с датой редакции
 * в `webApp/.../terms.html` и `privacy.html`.
 */
const val LEGAL_TERMS_VERSION = "2026-12-02"

class AuthService(
    private val config: Config,
    /** null — почта не подключена, код остаётся в логе сервера. */
    private val email: EmailGateway? = EmailGateway.fromConfig(config),
) {
    enum class CodePurpose { USER, PARTNER, ADMIN }

    private fun codeIdentity(address: String, purpose: CodePurpose): String =
        if (purpose == CodePurpose.USER) address
        else "${purpose.name.lowercase()}:${hmacSha256(config.codeHmacKey, address)}"

    private val algorithm: Algorithm = Algorithm.HMAC256(config.jwtSecret)

    /**
     * Суточный лимит по адресу, назначению кода и IP. В памяти, как и остальные лимиты:
     * инстанс один, а перезапуск возвращает перебору не больше двадцати
     * попыток.
     */
    private val dailyAttempts = RateLimiter(
        MAX_DAILY_ATTEMPTS,
        Duration.ofDays(1),
        "Слишком много попыток входа на этот адрес. Попробуйте завтра или напишите в поддержку.",
    )

    /** Одно оповещение на адрес в сутки, а не на каждую отбитую попытку. */
    private val bruteforceAlerts = RateLimiter(1, Duration.ofDays(1), "")

    /**
     * Момент отзыва админских сессий.
     *
     * Кэш в памяти поверх строки в [ServerState]: проверка идёт на каждый
     * запрос к панели, а писателей всего один. Раньше значение жило
     * только в памяти, и перезапуск контейнера воскрешал отозванные
     * токены до конца их срока — то есть «выйти со всех устройств»
     * отменялось ближайшим деплоем.
     */
    @Volatile
    private var adminSessionsRevokedAt: Instant? = if (config.adminEnabled) loadAdminRevokedAt() else null

    /**
     * Когда мы последний раз записали присутствие каждого пользователя.
     * Ключей столько же, сколько людей заходило с перезапуска, — на
     * нашем масштабе это несколько сотен строк, а не забота о памяти.
     */
    private val lastTouch = ConcurrentHashMap<String, Instant>()

    private fun loadAdminRevokedAt(): Instant? = transaction {
            ServerState.selectAll()
                .where { ServerState.key eq ServerState.ADMIN_REVOKED_AT }
                .limit(1)
                .map { Instant.parse(it[ServerState.value]) }
                .firstOrNull()
    }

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
            hmacSha256(config.codeHmacKey, "admin:${config.adminPassword}"),
            hmacSha256(config.codeHmacKey, "admin:${password.trim()}"),
        )
    }

    /**
     * Отпечаток текущего секрета TOTP для claim токена.
     *
     * Сменил секрет (потерял телефон) — все выданные под старым токены
     * перестают приниматься сразу, без отдельного «выйти везде».
     * Сам секрет в токен не попадает: только HMAC от него.
     */
    private fun adminTotpFingerprint(): String =
        hmacSha256(config.codeHmacKey, "admin-totp:${config.adminTotpSecret}").take(32)

    /**
     * Токен админки выдан под тем вторым фактором, что настроен сейчас.
     * Без второго фактора проверять нечего.
     */
    fun isAdminMfaClaimValid(mfa: Boolean?, totp: String?, email: String?): Boolean = when {
        config.adminTotpEnabled -> mfa == true && constantTimeEquals(totp, adminTotpFingerprint())
        config.adminMfaEmail.isNotBlank() -> mfa == true && email == config.adminMfaEmail
        else -> true
    }

    /**
     * Проверка кода из приложения-аутентификатора.
     *
     * Код живёт до полутора минут (окно ±1 шаг), и без учёта уже
     * принятых его можно было бы подсмотреть через плечо и войти вторым.
     * Поэтому запоминаем последний принятый шаг в базе — переживает
     * перезапуск — и всё, что не новее его, отбиваем.
     *
     * Неверный код после верного пароля — значит, пароль у кого-то есть.
     * Об этом сразу пишем в Telegram, а не ждём, пока набежит лимит.
     */
    fun verifyAdminTotp(code: String, ip: String, now: Instant = Instant.now()) {
        check(config.adminTotpEnabled)
        val step = Totp.matchStep(config.adminTotpSecret, code, now.epochSecond)
        if (step == null) {
            log.warn("Неверный код TOTP админки после верного пароля")
            if (adminTotpAlerts.tryAcquire("admin")) {
                transaction {
                    queueTelegramAlert(
                        config,
                        "admin_totp_failed",
                        "⚠️ Вход в админку: пароль верный, код из аутентификатора — нет. " +
                            "Если это не вы — смените ADMIN_PASSWORD. Сеть: ${ip.take(45)}",
                    )
                }
            }
            throw ApiException(400, ErrorCode.INVALID_CODE, "Неверный код из приложения")
        }
        val accepted = transaction {
            // Ensure the row exists before locking: concurrent first logins
            // must serialize too. A missing row cannot be locked by SELECT.
            ServerState.insertIgnore {
                it[key] = ServerState.ADMIN_TOTP_LAST_STEP
                it[value] = "-1"
            }
            val last = ServerState.selectAll()
                .where { ServerState.key eq ServerState.ADMIN_TOTP_LAST_STEP }
                .forUpdate()
                .limit(1)
                .map { it[ServerState.value].toLongOrNull() }
                .firstOrNull()
            if (last != null && step <= last) return@transaction false
            ServerState.upsert {
                it[key] = ServerState.ADMIN_TOTP_LAST_STEP
                it[value] = step.toString()
            }
            true
        }
        if (!accepted) {
            throw ApiException(400, ErrorCode.INVALID_CODE, "Этот код уже использован — дождитесь следующего")
        }
    }

    /** Одно оповещение о неверном TOTP в 10 минут: не заваливать чат при переборе. */
    private val adminTotpAlerts = RateLimiter(1, Duration.ofMinutes(10), "")

    /**
     * Отправка кода входа. Канал — почта: Telegram Gateway требует
     * предоплаты через Fragment, который в Казахстане недоступен, а письмо
     * доходит до любого человека и ничего не стоит.
     *
     * Код придумываем и проверяем сами, провайдер только доставляет: вход
     * не зависит от того, ответит ли чужой сервис на шаге проверки.
     *
     * Возвращает код вызывающему **только** если это явно разрешено
     * (SMS_CODE_IN_RESPONSE). Иначе, когда доставка не подключена, код
     * уходит в лог сервера: достать его оттуда можно, спросив API за чужой
     * адрес — нет.
     */
    fun requestCode(rawEmail: String, purpose: CodePurpose = CodePurpose.USER): String? {
        val address = normalizeEmail(rawEmail)
        val identity = codeIdentity(address, purpose)
        val now = Instant.now()
        val isAppReview = purpose == CodePurpose.USER && address == config.appReviewEmail && config.appReviewCode.isNotBlank()
        val code = if (isAppReview) config.appReviewCode else numericCode(CODE_LENGTH)

        transaction {
            val existing = LoginCodes.selectAll()
                .where { LoginCodes.identity eq identity }
                .limit(1)
                .firstOrNull()
            if (existing != null) {
                val since = ChronoUnit.SECONDS.between(existing[LoginCodes.createdAt], now)
                // Защита от бомбинга письмами (BACKEND_TZ.md §5): без неё чужой
                // ящик заваливается кодами с нашего адреса, и домен уезжает
                // в спам-листы целиком.
                if (since < RESEND_COOLDOWN_SECONDS) {
                    throw ApiException(
                        429,
                        ErrorCode.TOO_MANY_REQUESTS,
                        "Новый код можно запросить через ${RESEND_COOLDOWN_SECONDS - since} с",
                    )
                }
            }

            LoginCodes.upsert {
                it[LoginCodes.identity] = identity
                it[codeHash] = hmacSha256(config.codeHmacKey, "$identity:$code")
                it[expiresAt] = now.plus(CODE_TTL_MINUTES, ChronoUnit.MINUTES)
                it[attempts] = 0
                it[createdAt] = now
            }
        }

        // Сеть — вне транзакции: держать соединение с базой открытым на время
        // похода в чужой API незачем, их у пула считанные штуки.
        // App Review не должен зависеть от доступа к внешнему почтовому ящику:
        // постоянный код хранится только в окружении и указан ревьюеру в ASC.
        if (!isAppReview) deliver(address, code, identity)

        return if (config.smsCodeInResponse) code else null
    }

    /**
     * Доставка. Неудача стирает выданный код: он всё равно никому не ушёл,
     * а живой человек не должен ждать минуту кулдауна из-за нашей ошибки.
     */
    private fun deliver(address: String, code: String, identity: String) {
        val gateway = email
        if (gateway == null) {
            // Код печатаем только там, где его и так отдают в ответе API, —
            // то есть на локальной машине. Раньше он уходил в лог всегда,
            // и вход под любым адресом был у каждого, кто читает
            // `docker logs`: логи живут дольше базы и читаются шире.
            if (config.smsCodeInResponse) {
                log.warn("Доставка кода не подключена: код входа для {} — {}", maskEmail(address), code)
            } else {
                log.warn(
                    "Доставка кода не подключена: код для {} не отправлен никуда. " +
                        "Задай EMAIL_API_KEY и EMAIL_FROM — иначе войти не сможет никто.",
                    maskEmail(address),
                )
            }
            return
        }

        val ttl = Duration.ofMinutes(CODE_TTL_MINUTES)
        when (val outcome = gateway.send(address, code, ttl)) {
            is EmailGateway.Outcome.Sent -> Unit

            is EmailGateway.Outcome.BadAddress -> {
                forgetCode(identity)
                log.info("Провайдер не принял адрес {}: {}", maskEmail(address), outcome.reason)
                throw ApiException(
                    400,
                    ErrorCode.VALIDATION,
                    "Проверьте адрес почты — письмо на него не уходит.",
                )
            }

            is EmailGateway.Outcome.Failed -> {
                forgetCode(identity)
                log.error("Код для {} не доставлен: {}", maskEmail(address), outcome.reason)
                throw ApiException(
                    503,
                    ErrorCode.DELIVERY_FAILED,
                    "Не удалось отправить код. Попробуйте ещё раз через минуту.",
                )
            }
        }
    }

    private fun forgetCode(address: String) = transaction {
        LoginCodes.deleteWhere { LoginCodes.identity eq address }
        Unit
    }

    /** Проверка кода. Возвращает пользователя и признак «создан только что». */
    fun verify(rawEmail: String, code: String, source: String = "service"): Pair<UserProfile, Boolean> {
        val address = normalizeEmail(rawEmail)
        consumeCode(address, code, source = source)
        return findOrCreateUser(address)
    }

    /**
     * Проверка кода без заведения аккаунта покупателя — вход владельца
     * в кабинет заведения идёт через тот же код и ту же почту.
     *
     * Попытка списывается в своей транзакции, а ошибка бросается уже
     * после её фиксации. Раньше счётчик увеличивался и тут же откатывался
     * вместе с исключением «Неверный код»: в базе всегда оставался ноль,
     * и лимит в пять попыток на код не действовал вовсе.
     */
    fun consumeCode(
        rawEmail: String,
        code: String,
        purpose: CodePurpose = CodePurpose.USER,
        source: String = "service",
        /**
         * Проверить код, но не гасить его: владельцу нескольких филиалов
         * сначала доказываем доступ к почте, а уже потом говорим о филиале.
         * Попытка всё равно засчитывается в лимит кода.
         */
        keepOnSuccess: Boolean = false,
    ) {
        val address = normalizeEmail(rawEmail)
        val identity = codeIdentity(address, purpose)
        // A caller cannot spend another person's daily budget before any code
        // exists. Budgets are also scoped to the trusted network source so an
        // attacker does not impose a day-long lock on the mailbox owner.
        val exists = transaction { LoginCodes.selectAll().where { LoginCodes.identity eq identity }.limit(1).any() }
        if (!exists) throw ApiException(400, ErrorCode.INVALID_CODE, "Код не запрашивали или он уже использован")
        val attemptKey = hmacSha256(config.codeHmacKey, "$identity:${source.take(45)}")
        if (!dailyAttempts.tryAcquire(attemptKey)) {
            if (bruteforceAlerts.tryAcquire(attemptKey)) {
                log.warn("Суточный лимит попыток ввода кода исчерпан для {}", maskEmail(address))
                transaction {
                    queueTelegramAlert(
                        config,
                        "login_bruteforce",
                        "⚠️ Похоже на перебор кода входа: $MAX_DAILY_ATTEMPTS попыток за сутки " +
                            "для ${maskEmail(address)} с одного адреса сети. Ограничен источник попыток.",
                    )
                }
            }
            throw ApiException(
                429,
                ErrorCode.TOO_MANY_REQUESTS,
                "Слишком много попыток с этой сети. Попробуйте позже или обратитесь в поддержку.",
            )
        }
        transaction { checkCode(identity, code, keepOnSuccess) }?.let { throw it }
        dailyAttempts.reset(attemptKey)
        bruteforceAlerts.reset(attemptKey)
    }

    private fun findOrCreateUser(address: String): Pair<UserProfile, Boolean> = transaction {
        val existing = Users.selectAll().where { Users.email eq address }.limit(1).firstOrNull()
        val now = Instant.now()
        if (existing != null) {
            Users.update({ Users.email eq address }) {
                it[lastSeenAt] = now
                // Вход по коду идёт под сноской об условиях — это и есть принятие
                // действующей редакции. Время пишем только при смене редакции.
                if (existing[Users.termsVersion] != LEGAL_TERMS_VERSION) {
                    it[termsVersion] = LEGAL_TERMS_VERSION
                    it[termsAcceptedAt] = now
                }
            }
            existing.toProfile() to false
        } else {
            val id = UUID.randomUUID().toString()
            Users.insert {
                it[Users.id] = id
                it[Users.email] = address
                it[createdAt] = now
                it[lastSeenAt] = now
                it[termsVersion] = LEGAL_TERMS_VERSION
                it[termsAcceptedAt] = now
            }
            UserProfile(email = address) to true
        }
    }

    /**
     * Вход через Google или Apple.
     *
     * Порядок поиска: сначала по `sub` этого провайдера, затем по почте,
     * которую провайдер подтвердил, — так человек, раньше входивший кодом
     * на ту же почту, попадает в свой аккаунт, а не во второй пустой.
     * Удалённый аккаунт не находится ни так, ни так: у него затёрта почта,
     * а `sub` стирается при удалении.
     *
     * Возвращает id пользователя, профиль и признак «создан только что».
     */
    fun socialSignIn(identity: SocialIdentity): Triple<String, UserProfile, Boolean> = transaction {
        val subColumn = when (identity.provider) {
            SocialProvider.GOOGLE -> Users.googleSub
            SocialProvider.APPLE -> Users.appleSub
        }
        val now = Instant.now()
        val bySub = Users.selectAll()
            .where { (subColumn eq identity.subject) and Users.deletedAt.isNull() }
            .limit(1).firstOrNull()
        val address = identity.email?.let(::normalizeEmail)
        val existing = bySub ?: address?.let { mail ->
            Users.selectAll()
                .where { (Users.email eq mail) and Users.deletedAt.isNull() }
                .limit(1).firstOrNull()
        }
        if (existing != null) {
            val id = existing[Users.id]
            val linkedSub = existing[subColumn]
            if (bySub == null && linkedSub != null && linkedSub != identity.subject) {
                // К этой почте уже привязан другой аккаунт того же провайдера.
                // Молча перепривязывать нельзя — это был бы захват аккаунта.
                throw ApiException(
                    409, ErrorCode.VALIDATION,
                    "Этот адрес уже связан с другим аккаунтом. Войдите по коду на почту.",
                )
            }
            Users.update({ Users.id eq id }) {
                it[subColumn] = identity.subject
                it[lastSeenAt] = now
                if (existing[Users.termsVersion] != LEGAL_TERMS_VERSION) {
                    it[termsVersion] = LEGAL_TERMS_VERSION
                    it[termsAcceptedAt] = now
                }
                // Имя из Google/Apple подставляем, только если своего ещё нет.
                if (existing[Users.firstName].isBlank() && identity.firstName.isNotBlank()) {
                    it[firstName] = identity.firstName.take(100)
                }
                if (existing[Users.lastName].isBlank() && identity.lastName.isNotBlank()) {
                    it[lastName] = identity.lastName.take(100)
                }
            }
            val profile = Users.selectAll().where { Users.id eq id }.limit(1).first().toProfile()
            Triple(id, profile, false)
        } else {
            // Без почты новый аккаунт не заводим: на неё идут чеки и коды,
            // и по ней человек сможет войти, если сменит телефон.
            if (address == null) {
                throw ApiException(
                    400, ErrorCode.VALIDATION,
                    "Не удалось получить почту. Войдите по коду на почту.",
                )
            }
            val id = UUID.randomUUID().toString()
            Users.insert {
                it[Users.id] = id
                it[Users.email] = address
                it[subColumn] = identity.subject
                it[firstName] = identity.firstName.take(100)
                it[lastName] = identity.lastName.take(100)
                it[createdAt] = now
                it[lastSeenAt] = now
                it[termsVersion] = LEGAL_TERMS_VERSION
                it[termsAcceptedAt] = now
            }
            val profile = Users.selectAll().where { Users.id eq id }.limit(1).first().toProfile()
            Triple(id, profile, true)
        }
    }

    /**
     * Разбор одной попытки: код либо подошёл и стёрт, либо потрачена
     * попытка. Ошибку возвращает, а не бросает: исключение откатило бы
     * транзакцию, а с ней и списанную попытку.
     *
     * Попытка списывается одним условным UPDATE до сравнения: две
     * параллельные попытки не прочитают один и тот же остаток.
     */
    private fun checkCode(address: String, code: String, keepOnSuccess: Boolean = false): ApiException? {
        val row = LoginCodes.selectAll().where { LoginCodes.identity eq address }.limit(1).firstOrNull()
            ?: return ApiException(400, ErrorCode.INVALID_CODE, "Код не запрашивали или он уже использован")

        if (row[LoginCodes.expiresAt] < Instant.now()) {
            LoginCodes.deleteWhere { LoginCodes.identity eq address }
            return ApiException(400, ErrorCode.CODE_EXPIRED, "Код истёк, запросите новый")
        }
        val charged = LoginCodes.update({
            (LoginCodes.identity eq address) and (LoginCodes.attempts less MAX_ATTEMPTS)
        }) {
            it[attempts] = LoginCodes.attempts + 1
        }
        if (charged == 0) {
            LoginCodes.deleteWhere { LoginCodes.identity eq address }
            return ApiException(429, ErrorCode.TOO_MANY_REQUESTS, "Слишком много попыток, запросите новый код")
        }
        val expected = hmacSha256(config.codeHmacKey, "$address:${code.trim()}")
        if (!constantTimeEquals(row[LoginCodes.codeHash], expected)) {
            return ApiException(400, ErrorCode.INVALID_CODE, "Неверный код")
        }

        if (!keepOnSuccess) LoginCodes.deleteWhere { LoginCodes.identity eq address }
        return null
    }

    fun completeOnboarding(
        userId: String,
        firstName: String,
        lastName: String,
        gender: Gender?,
        age: Int?,
        city: String?,
        phone: String?,
    ): UserProfile = transaction {
        // Номер уникален на всю базу. Занят чужим аккаунтом — это 400
        // с внятным текстом, а не 500 от нарушения индекса: с тех пор,
        // как телефон спрашивают в анкете, промахнуться цифрой стало
        // обычным делом.
        val normalized = phone?.takeIf { it.isNotBlank() }?.let(::normalizePhone)
        if (normalized != null) {
            val owner = Users.selectAll()
                .where { (Users.phone eq normalized) and Users.deletedAt.isNull() }
                .limit(1)
                .map { it[Users.id] }
                .firstOrNull()
            if (owner != null && owner != userId) {
                throw ApiException(400, ErrorCode.VALIDATION, "Этот номер уже привязан к другому аккаунту")
            }
        }
        Users.update({ Users.id eq userId }) {
            it[Users.firstName] = firstName.take(100)
            it[Users.lastName] = lastName.take(100)
            it[Users.gender] = gender
            it[Users.age] = age
            if (city != null) it[Users.city] = city
            // Телефон не подтверждается кодом. Пустую строку не пишем:
            // колонка уникальна, и второй такой аккаунт не заведётся.
            if (!phone.isNullOrBlank()) it[Users.phone] = normalized!!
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

    fun userIdByEmail(address: String): String? = transaction {
        Users.selectAll().where { Users.email eq normalizeEmail(address) }.limit(1)
            .map { it[Users.id] }
            .firstOrNull()
    }

    // ── Сессии ───────────────────────────────────────────────

    fun issueToken(
        userId: String,
        subjectType: String = "user",
        device: DeviceInfo = DeviceInfo.UNKNOWN,
        merchantOwnerEmail: String? = null,
        adminMfa: Boolean = false,
    ): String {
        val now = Instant.now()
        val expires = when (subjectType) {
            "merchant" -> now.plus(config.jwtMerchantTtlHours, ChronoUnit.HOURS)
            "admin" -> now.plus(config.jwtAdminTtlHours, ChronoUnit.HOURS)
            else -> now.plus(config.jwtTtlDays, ChronoUnit.DAYS)
        }

        // Своя строка на каждое устройство: без неё отзыв был только
        // оптовым — «выйти везде», — и потерянный телефон выкидывал
        // человека заодно из кабинета на рабочем планшете.
        //
        // Админку не заводим: субъект один, сессия живёт часы, а список
        // «устройств администратора» не нужен никому.
        val deviceId = if (subjectType == "admin") null else UUID.randomUUID().toString()
        if (deviceId != null) {
            transaction {
                Sessions.insert {
                    it[id] = deviceId
                    it[Sessions.subjectType] = subjectType
                    it[subjectId] = userId
                    it[deviceName] = device.name.take(100)
                    it[platform] = device.platform.take(16)
                    it[issuedAt] = now
                    it[lastSeenAt] = now
                    it[deviceSuspect] = device.suspect
                }
            }
        }

        return JWT.create()
            .withIssuer(config.jwtIssuer)
            .withClaim("sub", userId)
            .withClaim("typ", subjectType)
            .apply {
                if (subjectType == "merchant" && merchantOwnerEmail != null) {
                    withClaim("owner_email", normalizeEmail(merchantOwnerEmail))
                }
                if (subjectType == "admin" && adminMfa) {
                    withClaim("admin_mfa", true)
                    if (config.adminTotpEnabled) {
                        withClaim("admin_totp", adminTotpFingerprint())
                    } else {
                        withClaim("admin_email", config.adminMfaEmail)
                    }
                }
            }
            // Идентификатор устройства. У токенов, выданных до появления
            // таблицы сессий, claim нет — они остаются действительными
            // до своего exp и гасятся только оптовым отзывом. Иначе
            // выкатка выкинула бы разом всех, кто уже вошёл.
            .apply { if (deviceId != null) withClaim("did", deviceId) }
            // Момент выдачи нужен для отзыва: всё, что старше sessions_revoked_at,
            // сервер перестаёт принимать.
            .withIssuedAt(Date.from(now))
            .withClaim("iat_precise", now.toString())
            .withJWTId(UUID.randomUUID().toString())
            .withExpiresAt(Date.from(expires))
            .sign(algorithm)
    }

    /**
     * Чем человек вошёл. Всё приходит от клиента и потому непроверяемо:
     * показывается владельцу аккаунта как подсказка «это моё устройство?»
     * и попадает в журнал, но ни на какие решения сервера не влияет.
     */
    data class DeviceInfo(
        val name: String = "",
        val platform: String = "",
        /** Клиент сообщил о признаках root/jailbreak. Метка, не запрет. */
        val suspect: Boolean = false,
    ) {
        companion object {
            val UNKNOWN = DeviceInfo()
        }
    }

    /**
     * Отметить, что человек только что пользовался приложением.
     *
     * Без этого `last_seen_at` обновлялся один раз — при входе, — и
     * означал «когда он вводил код», а не «когда он был здесь». Панель
     * по такому полю показать, кто сейчас в приложении, не могла.
     *
     * Пишем не чаще раза в [TOUCH_INTERVAL_MINUTES] минут на человека:
     * запрос идёт на каждое движение по витрине, и запись в базу на
     * каждый из них стоила бы дороже всего, ради чего она делается.
     * Карта живёт в памяти процесса — после перезапуска первый запрос
     * каждого просто запишется заново, и это ровно то, что нужно.
     */
    fun touch(userId: String, deviceId: String? = null) {
        val now = Instant.now()
        val previous = lastTouch[userId]
        if (previous != null && previous.plusSeconds(TOUCH_INTERVAL_MINUTES * 60L).isAfter(now)) return
        lastTouch[userId] = now

        // Отметка присутствия не должна ронять запрос: если база
        // недоступна, человек всё равно должен увидеть витрину.
        runCatching {
            transaction {
                Users.update({ Users.id eq userId }) { it[lastSeenAt] = now }
                // «Последняя активность» в списке устройств. Тем же редким
                // тактом, что и отметка пользователя: писать на каждый
                // запрос значило бы держать базу занятой ради строки,
                // которую смотрят раз в полгода.
                if (deviceId != null) {
                    Sessions.update({ Sessions.id eq deviceId }) { it[lastSeenAt] = now }
                }
            }
        }.onFailure { lastTouch.remove(userId) }
    }

    /**
     * Устройства, на которых выполнен вход.
     *
     * Погашенные строки не показываем: список нужен, чтобы отозвать
     * лишнее, а история выходов — это уже журнал, которого человек
     * не просил.
     */
    fun sessions(subjectType: String, subjectId: String, currentDeviceId: String?): List<SessionDto> =
        transaction {
            Sessions.selectAll()
                .where {
                    (Sessions.subjectType eq subjectType) and
                        (Sessions.subjectId eq subjectId) and
                        Sessions.revokedAt.isNull()
                }
                .orderBy(Sessions.lastSeenAt, SortOrder.DESC)
                .map {
                    SessionDto(
                        id = it[Sessions.id],
                        deviceName = it[Sessions.deviceName],
                        platform = it[Sessions.platform],
                        issuedAt = it[Sessions.issuedAt].toString(),
                        lastSeenAt = it[Sessions.lastSeenAt].toString(),
                        current = it[Sessions.id] == currentDeviceId,
                        suspect = it[Sessions.deviceSuspect],
                    )
                }
        }

    /**
     * Погасить одну сессию.
     *
     * Владельца проверяем в том же запросе, а не отдельным чтением: иначе
     * между проверкой и обновлением остаётся щель, а сам факт «такая
     * сессия существует» подтверждался бы чужому. Не нашли — 404,
     * одинаковый и для несуществующей строки, и для чужой.
     */
    fun revokeSession(subjectType: String, subjectId: String, deviceId: String) = transaction {
        val updated = Sessions.update({
            (Sessions.id eq deviceId) and
                (Sessions.subjectType eq subjectType) and
                (Sessions.subjectId eq subjectId) and
                Sessions.revokedAt.isNull()
        }) {
            it[revokedAt] = Instant.now()
        }
        if (updated == 0) throw ApiException(404, ErrorCode.NOT_FOUND, "Сессия не найдена")
        Unit
    }

    /**
     * Токен ещё действителен? Проверяется отзыв: без этого «выйти»
     * означало стереть токен на своём устройстве, а украденный работал
     * до конца срока.
     */
    fun isSessionAlive(
        subjectType: String,
        subjectId: String,
        issuedAt: Instant?,
        deviceId: String? = null,
    ): Boolean = transaction {
        // Момент отзыва админских сессий хранится в ServerState и кэшируется здесь.
        if (subjectType == "admin") {
            val revoked = adminSessionsRevokedAt
            return@transaction revoked == null || (issuedAt != null && issuedAt.isAfter(revoked))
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

        // Точечный отзыв: строка этого устройства погашена или удалена.
        //
        // Токены, выданные до появления таблицы, приходят без `did` —
        // для них этой проверки нет вовсе, и их по-прежнему держит только
        // оптовый отзыв ниже. Иначе выкатка разлогинила бы всех сразу.
        if (deviceId != null) {
            val session = Sessions.selectAll()
                .where { Sessions.id eq deviceId }
                .limit(1)
                .firstOrNull()
                ?: return@transaction false
            if (session[Sessions.revokedAt] != null) return@transaction false
            // Чужой `did` в своём токене: подпись бы это не поймала, если
            // строка существует и не погашена. Сверяем владельца явно.
            if (session[Sessions.subjectId] != subjectId ||
                session[Sessions.subjectType] != subjectType
            ) {
                return@transaction false
            }
        }

        // Отзыва не было — токен действителен до своего exp.
        if (revokedAt == null) return@transaction true

        // Старые JWT имеют точность до секунды: всю секунду отзыва отклоняем.
        // Новые несут точное время под подписью, позволяя сразу войти заново.
        issuedAt != null && issuedAt.isAfter(revokedAt)
    }

    /** A delayed offline logout must never revoke a session created by a later login. */
    fun logoutSession(subjectType: String, subjectId: String, deviceId: String?, issuedAt: Instant?, pushToken: String? = null) = transaction {
        require(subjectType == "user" || subjectType == "merchant")
        if (pushToken != null && pushToken.length > 255) throw ApiException(400, ErrorCode.VALIDATION, "Некорректный push-токен")
        if (deviceId != null) {
            revokeSession(subjectType, subjectId, deviceId)
            if (subjectType == "user") {
                PushTokens.deleteWhere { (PushTokens.userId eq subjectId) and (PushTokens.sessionId eq deviceId) }
            } else {
                val pushes = com.sarqyt.server.db.MerchantPushTokens
                pushes.deleteWhere { (pushes.merchantId eq subjectId) and (pushes.sessionId eq deviceId) }
            }
        } else {
            // Legacy tokens have no per-device row. Move the cutoff only forward,
            // and only to the signed issue time, never to the time this retry arrived.
            val cutoff = issuedAt?.takeUnless { it.isAfter(Instant.now()) }
                ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Сессия недействительна")
            if (subjectType == "merchant") {
                Merchants.update({ (Merchants.id eq subjectId) and
                    (Merchants.sessionsRevokedAt.isNull() or (Merchants.sessionsRevokedAt less cutoff)) }) {
                    it[sessionsRevokedAt] = cutoff
                }
            } else {
                Users.update({ (Users.id eq subjectId) and
                    (Users.sessionsRevokedAt.isNull() or (Users.sessionsRevokedAt less cutoff)) }) {
                    it[sessionsRevokedAt] = cutoff
                }
            }
            Sessions.update({ (Sessions.subjectType eq subjectType) and (Sessions.subjectId eq subjectId) and
                (Sessions.issuedAt lessEq cutoff) and Sessions.revokedAt.isNull() }) { it[revokedAt] = Instant.now() }
        }
        if (pushToken != null) {
            if (subjectType == "user") {
                PushTokens.deleteWhere { (PushTokens.userId eq subjectId) and (PushTokens.token eq pushToken) and PushTokens.sessionId.isNull() }
            } else {
                val pushes = com.sarqyt.server.db.MerchantPushTokens
                pushes.deleteWhere { (pushes.merchantId eq subjectId) and (pushes.token eq pushToken) and pushes.sessionId.isNull() }
            }
        }
        Unit
    }

    /** Выход со всех устройств. */
    fun revokeSessions(subjectType: String, subjectId: String) = transaction {
        val now = Instant.now()
        if (subjectType == "admin") {
            adminSessionsRevokedAt = now
            // И в базу: у админки нет своей строки с сессиями, а пережить
            // перезапуск отзыв обязан — иначе деплой воскрешает утёкший токен.
            ServerState.upsert {
                it[key] = ServerState.ADMIN_REVOKED_AT
                it[value] = now.toString()
            }
            return@transaction
        }
        if (subjectType == "merchant") {
            Merchants.update({ Merchants.id eq subjectId }) { it[sessionsRevokedAt] = now }
        } else {
            Users.update({ Users.id eq subjectId }) { it[sessionsRevokedAt] = now }
        }
        // Список устройств должен опустеть вместе с сессиями: иначе после
        // «выйти везде» человек видит строки, которые уже ничего не значат,
        // и гасит их повторно, не понимая, работают они или нет.
        Sessions.update({
            (Sessions.subjectType eq subjectType) and
                (Sessions.subjectId eq subjectId) and
                Sessions.revokedAt.isNull()
        }) {
            it[revokedAt] = now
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
            // Обе колонки уникальны, поэтому не обнуляем, а затираем
            // случайным значением: null у одной строки не мешает, но
            // затёртый адрес ещё и не даёт войти в удалённый аккаунт,
            // просто запросив на него код заново.
            it[email] = "deleted:" + randomToken(10)
            it[phone] = "deleted:" + randomToken(10)
            it[googleSub] = null
            it[appleSub] = null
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
        // Строки сессий содержат название устройства — это тоже данные
        // человека, и переживать удаление аккаунта им незачем.
        Sessions.deleteWhere { (Sessions.subjectType eq "user") and (Sessions.subjectId eq userId) }
        log.info("Аккаунт {} удалён по запросу пользователя, заказов затронуто: {}", userId,
            Orders.selectAll().where { Orders.userId eq userId }.count())
    }

    /**
     * Запомнить push-токен устройства за пользователем.
     *
     * Токен принадлежит телефону, а не человеку: если на том же телефоне
     * вошёл другой аккаунт, прежний владелец рассылку на это устройство
     * теряет — иначе ему продолжали бы приходить чужие уведомления.
     */
    fun registerPushToken(
        userId: String,
        token: String,
        platform: String,
        session: String? = null,
        marketing: Boolean = false,
    ) = transaction {
        lockPushSession("user", userId, session)
        val clean = token.trim()
        if (clean.isEmpty() || clean.length > 255) {
            throw ApiException(400, ErrorCode.VALIDATION, "Некорректный push-токен")
        }
        val kind = platform.trim().lowercase().takeIf { it == "ios" || it == "android" }
            ?: throw ApiException(400, ErrorCode.VALIDATION, "Неизвестная платформа")
        PushTokens.deleteWhere { (PushTokens.token eq clean) and (PushTokens.userId neq userId) }
        PushTokens.upsert {
            it[PushTokens.userId] = userId
            it[PushTokens.token] = clean
            it[PushTokens.platform] = kind
            it[PushTokens.sessionId] = session
            it[createdAt] = Instant.now()
        }
        // Согласие на рекламные пуши — отдельный тумблер в приложении. Старые
        // версии поле не присылают: для них это «нет», рекламы они не получат.
        val consentAt = Users.selectAll().where { Users.id eq userId }.limit(1).firstOrNull()?.get(Users.marketingPushAt)
        if (marketing && consentAt == null) {
            Users.update({ Users.id eq userId }) { it[marketingPushAt] = Instant.now() }
        } else if (!marketing && consentAt != null) {
            Users.update({ Users.id eq userId }) { it[marketingPushAt] = null }
        }
        Unit
    }

    private fun lockPushSession(subjectType: String, subjectId: String, session: String?) {
        if (session == null) return
        val row = Sessions.selectAll().where { Sessions.id eq session }.forUpdate().singleOrNull()
        if (row == null || row[Sessions.subjectType] != subjectType || row[Sessions.subjectId] != subjectId || row[Sessions.revokedAt] != null) {
            throw ApiException(401, ErrorCode.UNAUTHORIZED, "Сессия недействительна")
        }
    }

    /** Выход на одном устройстве: пуши на него больше не идут. */
    fun unregisterPushToken(userId: String, token: String) = transaction {
        PushTokens.deleteWhere { (PushTokens.userId eq userId) and (PushTokens.token eq token.trim()) }
        Unit
    }

    /** Выход со всех устройств гасит и рассылку на все устройства. */
    fun clearPushTokens(userId: String) = transaction {
        PushTokens.deleteWhere { PushTokens.userId eq userId }
        Unit
    }

    fun registerMerchantPushToken(merchantId: String, token: String, platform: String, session: String? = null) = transaction {
        lockPushSession("merchant", merchantId, session)
        val clean = token.trim()
        val kind = platform.trim().lowercase()
        if (clean.isEmpty() || clean.length > 255 || kind !in setOf("ios", "android"))
            throw ApiException(400, ErrorCode.VALIDATION, "Некорректный push-токен или платформа")
        com.sarqyt.server.db.MerchantPushTokens.deleteWhere { com.sarqyt.server.db.MerchantPushTokens.token eq clean }
        com.sarqyt.server.db.MerchantPushTokens.insert {
            it[com.sarqyt.server.db.MerchantPushTokens.merchantId] = merchantId
            it[com.sarqyt.server.db.MerchantPushTokens.token] = clean
            it[com.sarqyt.server.db.MerchantPushTokens.platform] = kind
            it[com.sarqyt.server.db.MerchantPushTokens.sessionId] = session
            it[createdAt] = Instant.now()
        }
        Unit
    }

    fun unregisterMerchantPushToken(merchantId: String, token: String) = transaction {
        com.sarqyt.server.db.MerchantPushTokens.deleteWhere {
            (com.sarqyt.server.db.MerchantPushTokens.merchantId eq merchantId) and (com.sarqyt.server.db.MerchantPushTokens.token eq token.trim())
        }
        Unit
    }

    fun clearMerchantPushTokens(merchantId: String) = transaction {
        com.sarqyt.server.db.MerchantPushTokens.deleteWhere { com.sarqyt.server.db.MerchantPushTokens.merchantId eq merchantId }
        Unit
    }

    /** +7 700 000 00 00, 8700…, 7700… — всё приводим к +7XXXXXXXXXX. */
    fun normalizePhone(raw: String): String = normalizeKzPhone(raw)

    /** В логи не должен попадать номер целиком: логи читает больше людей, чем базу. */
    private fun maskPhone(phone: String): String =
        if (phone.length < 6) "***" else phone.take(4) + "***" + phone.takeLast(2)
}

/**
 * Один вид номера на весь сервер: под ним лежат коды входа, пользователи
 * и привязка телефона владельца к заведению. Разойдись эти правила —
 * человек с «8 700…» и он же с «+7 700…» стали бы разными людьми.
 */
internal fun normalizeKzPhone(raw: String): String {
    val digits = raw.filter(Char::isDigit)
    val national = when {
        digits.length == 11 && (digits.startsWith("8") || digits.startsWith("7")) -> digits.drop(1)
        digits.length == 10 -> digits
        else -> throw ApiException(400, ErrorCode.VALIDATION, "Некорректный номер телефона")
    }
    return "+7$national"
}

/**
 * Приведение адреса к одному виду.
 *
 * Регистр гасим целиком, хотя формально локальная часть регистрозависима:
 * ни один почтовый сервис, которым пользуются люди, этим не пользуется,
 * а без нормализации `Ivan@` и `ivan@` заводят два разных аккаунта на
 * один ящик — и человек не понимает, куда делись его заказы.
 */
fun normalizeEmail(raw: String): String {
    val address = raw.trim().lowercase()
    val at = address.indexOf('@')
    val dot = address.lastIndexOf('.')
    // Проверка намеренно грубая: настоящий разбор адреса по RFC отвергает
    // живые ящики чаще, чем ловит опечатки. Окончательный ответ даёт
    // провайдер — он же вернёт BadAddress, если письмо некуда слать.
    val looksLikeAddress = at > 0 &&
        dot > at + 1 &&
        dot < address.length - 1 &&
        address.length <= 200 &&
        address.none(Char::isWhitespace)
    if (!looksLikeAddress) {
        throw ApiException(400, ErrorCode.VALIDATION, "Проверьте адрес почты")
    }
    return address
}

/** В логи адрес целиком не пишем: логи читает больше людей, чем базу. */
internal fun maskEmail(address: String): String {
    val at = address.indexOf('@')
    if (at <= 0) return "***"
    val name = address.take(at)
    val visible = if (name.length <= 2) name.take(1) else name.take(2)
    return "$visible***${address.drop(at)}"
}

internal fun ResultRow.toProfile(): UserProfile = UserProfile(
    firstName = this[Users.firstName],
    lastName = this[Users.lastName],
    email = this[Users.email].orEmpty(),
    phone = this[Users.phone].orEmpty(),
    gender = this[Users.gender],
    age = this[Users.age],
)
