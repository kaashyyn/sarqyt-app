package com.sarqyt.server.service

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.sarqyt.model.ListingKind
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.PushDeliveries
import com.sarqyt.server.db.PushTokens
import com.sarqyt.server.db.Users
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.transactions.transaction
import org.slf4j.LoggerFactory
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.KeyFactory
import java.security.interfaces.RSAPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Date
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

private val log = LoggerFactory.getLogger("Push")

/** Чем закончилась отправка на одно устройство. */
enum class SendResult { OK, INVALID_TOKEN, FAILED }

/** Канал доставки. В проде — FCM, в тестах — запись в список. */
fun interface PushSender {
    fun send(token: String, title: String, body: String, data: Map<String, String>): SendResult
}

/**
 * Рассылка о новых боксах.
 *
 * Кому: вошедшим пользователям из города заведения, у которых есть
 * push-токен и которые сами включили «Новые боксы» ([Users.marketingPushAt]):
 * это реклама, и без предварительного согласия её слать нельзя. Ограничения держат уведомления полезными, а не шумом:
 * тихие часы, не больше [DAILY_LIMIT] в день и одно заведение не чаще
 * раза в [MERCHANT_COOLDOWN].
 *
 * @param sender `null` — ключ Firebase не настроен, рассылки нет вовсе
 */
class PushService(
    private val sender: PushSender?,
    private val clock: () -> Instant = Instant::now,
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "push-sender").apply { isDaemon = true }
    },
) {
    val enabled: Boolean get() = sender != null

    /** Бокс опубликован. Рассылка идёт в фоне: заведение не ждёт FCM. */
    fun listingPublished(listingId: Long) {
        if (sender == null) return
        executor.execute {
            runCatching { deliverNewListing(listingId) }
                .onFailure { log.warn("Рассылка о боксе {} не удалась: {}", listingId, it.message) }
        }
    }

    /** Синхронная рассылка — для фона и для тестов. Возвращает, скольким людям ушло. */
    fun deliverNewListing(listingId: Long): Int {
        val push = sender ?: return 0
        val now = clock()
        val local = now.atOffset(KZ_OFFSET)
        if (local.hour < QUIET_UNTIL_HOUR || local.hour >= QUIET_FROM_HOUR) return 0

        val box = transaction {
            Listings.join(Merchants, JoinType.INNER, Listings.merchantId, Merchants.id)
                .selectAll().where { Listings.id eq listingId }
                .limit(1)
                .map {
                    NewBox(
                        merchantId = it[Merchants.id],
                        merchantName = it[Merchants.name],
                        city = it[Merchants.city],
                        title = if (it[Listings.kind] == ListingKind.ITEM) it[Listings.title] else "",
                        pickupFrom = it[Listings.pickupFrom],
                        available = it[Listings.active] && it[Listings.bagsLeft] > 0 && it[Listings.pickupTo].isAfter(now),
                    )
                }
                .firstOrNull()
        } ?: return 0
        if (!box.available) return 0

        val recipients: Map<String, List<String>> = transaction {
            PushTokens.join(Users, JoinType.INNER, PushTokens.userId, Users.id)
                .selectAll().where { (Users.city eq box.city) and Users.deletedAt.isNull() and Users.marketingPushAt.isNotNull() }
                .map { it[PushTokens.userId] to it[PushTokens.token] }
                .groupBy({ it.first }, { it.second })
        }

        val dayStart = local.toLocalDate().atStartOfDay().toInstant(KZ_OFFSET)
        val title = "Новый бокс: ${box.merchantName}"
        val body = buildString {
            append(box.title.ifBlank { "Сюрприз-бокс" })
            val pickupDay = box.pickupFrom.atOffset(KZ_OFFSET).toLocalDate()
            append(" · ")
            append(if (pickupDay == local.toLocalDate()) "сегодня" else "завтра")
            append(" с ")
            append(box.pickupFrom.atOffset(KZ_OFFSET).format(HOURS))
        }
        val data = mapOf("type" to "new_listing", "listingId" to listingId.toString(), "merchantId" to box.merchantId)

        var delivered = 0
        for ((userId, tokens) in recipients) {
            val skip = transaction {
                val today = PushDeliveries.selectAll()
                    .where { (PushDeliveries.userId eq userId) and (PushDeliveries.sentAt greater dayStart) }
                    .count()
                val sameVenue = PushDeliveries.selectAll()
                    .where {
                        (PushDeliveries.userId eq userId) and
                            (PushDeliveries.merchantId eq box.merchantId) and
                            (PushDeliveries.sentAt greater now.minus(MERCHANT_COOLDOWN))
                    }
                    .count()
                today >= DAILY_LIMIT || sameVenue > 0
            }
            if (skip) continue

            var reached = false
            for (token in tokens) {
                when (runCatching { push.send(token, title, body, data) }.getOrDefault(SendResult.FAILED)) {
                    SendResult.OK -> reached = true
                    SendResult.INVALID_TOKEN -> transaction {
                        // Приложение удалили или токен сменился: слать туда больше нечего.
                        PushTokens.deleteWhere { (PushTokens.userId eq userId) and (PushTokens.token eq token) }
                    }
                    SendResult.FAILED -> Unit
                }
            }
            if (reached) {
                transaction {
                    PushDeliveries.insert {
                        it[PushDeliveries.userId] = userId
                        it[PushDeliveries.merchantId] = box.merchantId
                        it[PushDeliveries.listingId] = listingId
                        it[sentAt] = now
                    }
                }
                delivered++
            }
        }
        log.info("Бокс {}: Firebase принял пуши для {} из {}", listingId, delivered, recipients.size)
        return delivered
    }

    private data class NewBox(
        val merchantId: String,
        val merchantName: String,
        val city: String,
        val title: String,
        val pickupFrom: Instant,
        val available: Boolean,
    )

    companion object {
        const val DAILY_LIMIT = 2
        val MERCHANT_COOLDOWN: Duration = Duration.ofHours(3)
        /** С 23:00 до 9:00 по Казахстану молчим: боксу утром никто не рад в полночь. */
        const val QUIET_FROM_HOUR = 23
        const val QUIET_UNTIL_HOUR = 9
        /** Казахстан живёт по UTC+5 с марта 2024 года. */
        private val KZ_OFFSET: ZoneOffset = ZoneOffset.ofHours(5)
        private val HOURS: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}

/**
 * Отправка через FCM HTTP v1.
 *
 * Авторизация — OAuth-токен, полученный по ключу сервисного аккаунта
 * (JWT с подписью RS256). Токен живёт час; берём новый чуть заранее.
 */
class FcmSender(
    private val projectId: String,
    private val clientEmail: String,
    private val privateKey: RSAPrivateKey,
    private val tokenUri: String,
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(),
) : PushSender {

    private var accessToken: String? = null
    private var accessTokenExpiresAt: Instant = Instant.EPOCH

    override fun send(token: String, title: String, body: String, data: Map<String, String>): SendResult {
        val message = buildJsonObject {
            putJsonObject("message") {
                put("token", token)
                putJsonObject("notification") {
                    put("title", title)
                    put("body", body)
                }
                putJsonObject("data") { data.forEach { (k, v) -> put(k, v) } }
                putJsonObject("android") {
                    putJsonObject("notification") { put("channel_id", "sarqyt_messages"); put("sound", "default") }
                }
                putJsonObject("apns") {
                    putJsonObject("payload") {
                        putJsonObject("aps") { put("sound", "default") }
                    }
                }
            }
        }.toString()

        repeat(2) { attempt ->
            val request = HttpRequest.newBuilder(URI("https://fcm.googleapis.com/v1/projects/$projectId/messages:send"))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer ${runCatching { bearer(forceRefresh = attempt > 0) }.getOrElse { return SendResult.FAILED }}")
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(message))
                .build()
            val response = runCatching { http.send(request, HttpResponse.BodyHandlers.ofString()) }
                .getOrElse {
                    log.warn("FCM недоступен: {}", it.message)
                    return SendResult.FAILED
                }
            when {
                response.statusCode() in 200..299 -> return SendResult.OK
                response.statusCode() == 401 && attempt == 0 -> Unit // токен доступа протух — берём новый
                "UNREGISTERED" in response.body() ||
                    (response.statusCode() == 400 && "registration token" in response.body()) -> return SendResult.INVALID_TOKEN
                else -> {
                    log.warn("FCM ответил {}: {}", response.statusCode(), response.body().take(300))
                    return SendResult.FAILED
                }
            }
        }
        return SendResult.FAILED
    }

    @Synchronized
    private fun bearer(forceRefresh: Boolean): String {
        val cached = accessToken
        if (!forceRefresh && cached != null && Instant.now().isBefore(accessTokenExpiresAt)) return cached

        val now = Instant.now()
        val assertion = JWT.create()
            .withIssuer(clientEmail)
            .withAudience(tokenUri)
            .withClaim("scope", "https://www.googleapis.com/auth/firebase.messaging")
            .withIssuedAt(Date.from(now))
            .withExpiresAt(Date.from(now.plusSeconds(3600)))
            .sign(Algorithm.RSA256(null, privateKey))
        val form = "grant_type=" + URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer", Charsets.UTF_8) +
            "&assertion=" + URLEncoder.encode(assertion, Charsets.UTF_8)
        val response = http.send(
            HttpRequest.newBuilder(URI(tokenUri))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build(),
            HttpResponse.BodyHandlers.ofString(),
        )
        check(response.statusCode() in 200..299) { "Google OAuth ответил ${response.statusCode()}" }
        val json = Json.parseToJsonElement(response.body()).jsonObject
        val fresh = json.getValue("access_token").jsonPrimitive.content
        val ttl = json["expires_in"]?.jsonPrimitive?.int ?: 3600
        accessToken = fresh
        accessTokenExpiresAt = now.plusSeconds((ttl - 300).coerceAtLeast(60).toLong())
        return fresh
    }

    companion object {
        /**
         * Ключ сервисного аккаунта из файла. Путь задаёт FIREBASE_CREDENTIALS_FILE;
         * пусто или файла нет — `null`, и сервер работает без пушей.
         */
        fun fromFile(path: String?): FcmSender? {
            if (path.isNullOrBlank()) return null
            val file = File(path)
            if (!file.isFile) {
                log.warn("FIREBASE_CREDENTIALS_FILE={} не найден — пуши выключены", path)
                return null
            }
            return runCatching {
                val json = Json.parseToJsonElement(file.readText()).jsonObject
                val pem = json.getValue("private_key").jsonPrimitive.content
                    .replace("-----BEGIN PRIVATE KEY-----", "") // hardcode-ok: вырезаем заголовок PEM из ключа из настроек
                    .replace("-----END PRIVATE KEY-----", "")
                    .replace("\\s".toRegex(), "")
                val key = KeyFactory.getInstance("RSA")
                    .generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem))) as RSAPrivateKey
                FcmSender(
                    projectId = json.getValue("project_id").jsonPrimitive.content,
                    clientEmail = json.getValue("client_email").jsonPrimitive.content,
                    privateKey = key,
                    tokenUri = json["token_uri"]?.jsonPrimitive?.content ?: "https://oauth2.googleapis.com/token",
                )
            }.onFailure { log.warn("Ключ Firebase не прочитан: {}", it.message) }.getOrNull()
        }
    }
}
