package com.sarqyt.server

import com.sarqyt.api.Api
import com.sarqyt.api.PhotoUploadResponse
import com.sarqyt.model.Category
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.service.AuthService
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.http.contentType
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.transactions.transaction
import java.nio.file.Files
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Загрузка фотографии заведения по HTTP — ровно тем запросом, который
 * шлёт кабинет из браузера: multipart с одним полем `file`.
 *
 * Проверять это на уровне сервиса мало: [com.sarqyt.server.service.MediaService]
 * получает уже прочитанные байты, а всё, что между браузером и им, —
 * разбор multipart, авторизация кабинета и адрес в ответе — в тестах
 * не участвовало вовсе.
 */
class MerchantPhotoRouteTest {

    private val mediaDir = Files.createTempDirectory("sarqyt-media")

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:photo-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "JWT_SECRET" -> "x".repeat(40)
            "MEDIA_DIR" -> mediaDir.toString()
            "PUBLIC_SITE_URL" -> "https://sarqytapp.com"
            "SEED_ON_START" -> "false"
            "ALLOW_DEMO_MODE" -> "true"
            else -> null
        }
    }

    private val shopId = "mch-1"
    private lateinit var token: String

    /**
     * Однопиксельный PNG. Настоящий, целиком: сервер читает заголовок
     * и перебирает блоки, и обрывок после IHDR теперь не проходит.
     */
    private val png = java.io.ByteArrayOutputStream().also {
        javax.imageio.ImageIO.write(java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB), "png", it)
    }.toByteArray()

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            Merchants.insert {
                it[id] = shopId
                it[name] = "Пекарня"
                it[loginCodeHash] = com.sarqyt.server.security.hmacSha256(config.codeHmacKey, "KNOWN-CODE")
                it[category] = Category.BAKERY
                it[city] = "almaty"
                it[lat] = 43.25
                it[lng] = 76.94
                it[address] = "Абая, 1"
                it[imageUrl] = ""
                it[serviceFee] = 350
                it[createdAt] = Instant.now()
            }
        }
        token = AuthService(config).issueToken(shopId, "merchant")
    }

    @AfterTest
    fun tearDown() {
        transaction { SchemaUtils.drop(*ALL_TABLES) }
    }

    @Test
    fun `кабинет загружает фотографию и получает адрес`() = testApplication {
        application { module(config) }

        val response = client.post(Api.Merchant.PHOTO) {
            header(HttpHeaders.Authorization, "Bearer $token")
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append(
                            "file",
                            png,
                            Headers.build {
                                append(HttpHeaders.ContentType, "image/png")
                                append(HttpHeaders.ContentDisposition, "filename=\"photo.png\"")
                            },
                        )
                    },
                ),
            )
        }

        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        val url = Json { ignoreUnknownKeys = true }
            .decodeFromString<PhotoUploadResponse>(response.bodyAsText()).url
        assertTrue(url.startsWith("https://sarqytapp.com${Api.MEDIA}/"), url)
        assertTrue(Files.exists(mediaDir.resolve(url.substringAfterLast('/'))), url)
    }

    @Test
    fun `загрузка фото отзыва записывает владельца из токена`() = testApplication {
        transaction {
            com.sarqyt.server.db.Users.insert {
                it[id] = "review-user"
                it[email] = "review@example.com"
                it[createdAt] = Instant.now()
            }
        }
        val userToken = AuthService(config).issueToken("review-user")
        application { module(config) }
        val response = client.post(Api.Reviews.PHOTO) {
            header(HttpHeaders.Authorization, "Bearer $userToken")
            setBody(MultiPartFormDataContent(formData {
                append("file", png, Headers.build {
                    append(HttpHeaders.ContentType, "image/png")
                    append(HttpHeaders.ContentDisposition, "filename=\"photo.png\"")
                })
            }))
        }
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        val url = Json.decodeFromString<PhotoUploadResponse>(response.bodyAsText()).url
        assertTrue(com.sarqyt.server.service.MediaService.ownsReviewPhoto(config, url, "review-user"))
        kotlin.test.assertFalse(com.sarqyt.server.service.MediaService.ownsReviewPhoto(config, url, "someone-else"))
    }

    @Test
    fun `знание одного кода не сбрасывает глобальный лимит перебора остальных`() = testApplication {
        application { module(config) }
        repeat(60) { attempt ->
            val valid = attempt % 2 == 1
            val response = client.post(Api.Merchant.LOGIN) {
                header("X-Forwarded-For", "203.0.113.${attempt + 1}")
                contentType(io.ktor.http.ContentType.Application.Json)
                setBody("""{"code":"${if (valid) "KNOWN-CODE" else "WRONG-CODE"}"}""")
            }
            assertEquals(if (valid) HttpStatusCode.OK else HttpStatusCode.Unauthorized, response.status, response.bodyAsText())
        }
        val blocked = client.post(Api.Merchant.LOGIN) {
            header("X-Forwarded-For", "203.0.113.200")
            contentType(io.ktor.http.ContentType.Application.Json)
            setBody("""{"code":"WRONG-CODE"}""")
        }
        assertEquals(HttpStatusCode.TooManyRequests, blocked.status, blocked.bodyAsText())
    }

    @Test
    fun `каталог без права записи объясняется, а не превращается в общую ошибку`() = testApplication {
        application { module(config) }

        // Ровно то, что случилось на проде: том Docker принадлежал root,
        // процесс — непривилегированному пользователю, и любая фотография
        // падала с «что-то пошло не так на сервере».
        mediaDir.toFile().setWritable(false, false)
        // Под root права ничего не значат — тогда проверять нечего.
        if (Files.isWritable(mediaDir)) return@testApplication

        try {
            val response = client.post(Api.Merchant.PHOTO) {
                header(HttpHeaders.Authorization, "Bearer $token")
                setBody(
                    MultiPartFormDataContent(
                        formData {
                            append(
                                "file",
                                png,
                                Headers.build {
                                    append(HttpHeaders.ContentType, "image/png")
                                    append(HttpHeaders.ContentDisposition, "filename=\"photo.png\"")
                                },
                            )
                        },
                    ),
                )
            }

            assertEquals(HttpStatusCode.InternalServerError, response.status)
            assertTrue(response.bodyAsText().contains("Не удалось сохранить фото"), response.bodyAsText())
        } finally {
            mediaDir.toFile().setWritable(true, true)
        }
    }
}
