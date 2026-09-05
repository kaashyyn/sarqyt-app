package com.sarqyt.server

import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Users
import com.sarqyt.server.service.AuthService
import com.auth0.jwt.JWT
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Отзыв сессии по устройству.
 *
 * До него единственным способом убить украденный токен был «выйти
 * везде»: человек, потерявший телефон, выкидывал себя и из кабинета
 * на рабочем планшете. Тесты держат именно это свойство — точечный
 * отзыв не задевает соседние устройства.
 */
class DeviceSessionTest {

    private val userId = "user-1"

    private fun auth(): AuthService {
        val config = Config.fromEnv { key ->
            when (key) {
                "DATABASE_URL" -> "jdbc:h2:mem:sess-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
                else -> null
            }
        }
        Database.connect(config.databaseUrl, user = "sa", password = "")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            Users.insert {
                it[id] = userId
                it[email] = "guest@example.com"
                it[createdAt] = Instant.now()
            }
        }
        return AuthService(config, null)
    }

    private fun deviceOf(token: String): String =
        JWT.decode(token).getClaim("did").asString()

    @Test
    fun `у каждого входа своё устройство`() {
        val service = auth()

        val phone = service.issueToken(userId, device = AuthService.DeviceInfo("iPhone 14", "ios"))
        val tablet = service.issueToken(userId, device = AuthService.DeviceInfo("iPad", "ios"))

        assertTrue(deviceOf(phone) != deviceOf(tablet), "два входа — две разные сессии")
        assertEquals(2, service.sessions("user", userId, null).size)
    }

    @Test
    fun `отзыв одного устройства не трогает остальные`() {
        val service = auth()
        val phone = service.issueToken(userId, device = AuthService.DeviceInfo("iPhone 14", "ios"))
        val tablet = service.issueToken(userId, device = AuthService.DeviceInfo("iPad", "ios"))
        val now = Instant.now()

        service.revokeSession("user", userId, deviceOf(phone))

        assertFalse(
            service.isSessionAlive("user", userId, now, deviceOf(phone)),
            "потерянный телефон отключён",
        )
        assertTrue(
            service.isSessionAlive("user", userId, now, deviceOf(tablet)),
            "планшет продолжает работать — ради этого всё и затевалось",
        )
        assertEquals(listOf("iPad"), service.sessions("user", userId, null).map { it.deviceName })
    }

    @Test
    fun `чужую сессию отозвать нельзя`() {
        val service = auth()
        val token = service.issueToken(userId, device = AuthService.DeviceInfo("iPhone 14", "ios"))

        // Ответ тот же, что и для несуществующей строки: раздельные коды
        // подтверждали бы чужому сам факт существования сессии.
        assertFailsWith<ApiException> {
            service.revokeSession("user", "someone-else", deviceOf(token))
        }
        assertTrue(service.isSessionAlive("user", userId, Instant.now(), deviceOf(token)))
    }

    @Test
    fun `подставленное чужое устройство в своём токене не проходит`() {
        val service = auth()
        val mine = service.issueToken(userId, device = AuthService.DeviceInfo("iPhone 14", "ios"))
        transaction {
            Users.insert {
                it[id] = "user-2"
                it[email] = "other@example.com"
                it[createdAt] = Instant.now()
            }
        }
        val theirs = service.issueToken("user-2", device = AuthService.DeviceInfo("Pixel", "android"))

        assertFalse(
            service.isSessionAlive("user", userId, Instant.now(), deviceOf(theirs)),
            "владелец сессии сверяется явно: подпись бы этого не поймала",
        )
        assertTrue(service.isSessionAlive("user", userId, Instant.now(), deviceOf(mine)))
    }

    @Test
    fun `выйти везде гасит все устройства разом`() {
        val service = auth()
        val phone = service.issueToken(userId, device = AuthService.DeviceInfo("iPhone 14", "ios"))
        val tablet = service.issueToken(userId, device = AuthService.DeviceInfo("iPad", "ios"))

        service.revokeSessions("user", userId)

        assertTrue(service.sessions("user", userId, null).isEmpty(), "список опустел")
        val later = Instant.now().plusSeconds(5)
        assertFalse(service.isSessionAlive("user", userId, later, deviceOf(phone)))
        assertFalse(service.isSessionAlive("user", userId, later, deviceOf(tablet)))
    }

    @Test
    fun `токен без устройства остаётся действительным`() {
        val service = auth()

        // Так выглядит токен, выданный до появления таблицы сессий.
        // Выкатка не должна разлогинивать всех, кто уже вошёл.
        assertTrue(service.isSessionAlive("user", userId, Instant.now(), null))
    }

    @Test
    fun `отметка о root доезжает до списка устройств`() {
        val service = auth()
        service.issueToken(
            userId,
            device = AuthService.DeviceInfo("Pixel 7", "android", suspect = true),
        )

        val session = service.sessions("user", userId, null).single()
        assertTrue(session.suspect, "признак виден в панели, но вход при этом состоялся")
    }

    @Test
    fun `текущая сессия помечена в списке`() {
        val service = auth()
        val phone = service.issueToken(userId, device = AuthService.DeviceInfo("iPhone 14", "ios"))
        service.issueToken(userId, device = AuthService.DeviceInfo("iPad", "ios"))

        val sessions = service.sessions("user", userId, deviceOf(phone))

        assertEquals("iPhone 14", sessions.single { it.current }.deviceName)
    }
}
