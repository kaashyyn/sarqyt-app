package com.sarqyt.server

import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.PushTokens
import com.sarqyt.server.db.Users
import com.sarqyt.server.service.AuthService
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Push-токены устройств: за кем записан телефон, туда и уйдёт пуш.
 * Главное свойство — чужие уведомления не приходят на телефон, где
 * вошёл уже другой человек.
 */
class PushTokenTest {

    private val asan = "user-1"
    private val maria = "user-2"

    private fun auth(): AuthService {
        val config = Config.fromEnv { key ->
            when (key) {
                "DATABASE_URL" -> "jdbc:h2:mem:push-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
                else -> null
            }
        }
        Database.connect(config.databaseUrl, user = "sa", password = "")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            listOf(asan to "asan@example.kz", maria to "maria@example.kz").forEach { (id, mail) ->
                Users.insert {
                    it[Users.id] = id
                    it[email] = mail
                    it[createdAt] = Instant.now()
                }
            }
        }
        return AuthService(config, null)
    }

    private fun owners(token: String): List<String> = transaction {
        PushTokens.selectAll().where { PushTokens.token eq token }.map { it[PushTokens.userId] }
    }

    private fun count(): Long = transaction { PushTokens.selectAll().count() }

    private fun marketingAt(id: String) = transaction {
        Users.selectAll().where { Users.id eq id }.single()[Users.marketingPushAt]
    }

    @Test
    fun `согласие на рекламные пуши ставится и снимается тумблером`() {
        val service = auth()

        service.registerPushToken(asan, "fcm-1", "ios")
        assertEquals(null, marketingAt(asan), "Без явного согласия рекламы нет")

        service.registerPushToken(asan, "fcm-1", "ios", marketing = true)
        val given = marketingAt(asan)
        kotlin.test.assertNotNull(given)

        service.registerPushToken(asan, "fcm-1", "ios", marketing = true)
        assertEquals(given, marketingAt(asan), "Повторная синхронизация не переписывает дату согласия")

        service.registerPushToken(asan, "fcm-1", "ios", marketing = false)
        assertEquals(null, marketingAt(asan))
    }

    @Test
    fun `повторная запись того же токена не плодит строки`() {
        val service = auth()

        service.registerPushToken(asan, "fcm-1", "ios")
        service.registerPushToken(asan, " fcm-1 ", "IOS")

        assertEquals(listOf(asan), owners("fcm-1"))
        assertEquals(1, count())
    }

    @Test
    fun `вошёл другой человек — телефон переходит к нему`() {
        val service = auth()
        service.registerPushToken(asan, "fcm-phone", "ios")

        service.registerPushToken(maria, "fcm-phone", "ios")

        assertEquals(listOf(maria), owners("fcm-phone"), "Асану больше не приходят пуши на телефон Марии")
    }

    @Test
    fun `выход на устройстве снимает только его токен`() {
        val service = auth()
        service.registerPushToken(asan, "fcm-phone", "ios")
        service.registerPushToken(asan, "fcm-ipad", "ios")

        service.unregisterPushToken(asan, "fcm-phone")

        assertEquals(emptyList(), owners("fcm-phone"))
        assertEquals(listOf(asan), owners("fcm-ipad"))
    }

    @Test
    fun `чужой токен удалить нельзя`() {
        val service = auth()
        service.registerPushToken(maria, "fcm-maria", "ios")

        service.unregisterPushToken(asan, "fcm-maria")

        assertEquals(listOf(maria), owners("fcm-maria"))
    }

    @Test
    fun `выход везде стирает все токены человека`() {
        val service = auth()
        service.registerPushToken(asan, "fcm-phone", "ios")
        service.registerPushToken(asan, "fcm-ipad", "ios")
        service.registerPushToken(maria, "fcm-maria", "ios")

        service.clearPushTokens(asan)

        assertEquals(1, count())
        assertEquals(listOf(maria), owners("fcm-maria"))
    }

    @Test
    fun `пустой токен и неизвестная платформа отклоняются`() {
        val service = auth()

        assertFailsWith<ApiException> { service.registerPushToken(asan, "  ", "ios") }
        assertFailsWith<ApiException> { service.registerPushToken(asan, "x".repeat(256), "ios") }
        assertFailsWith<ApiException> { service.registerPushToken(asan, "fcm-1", "windows") }
        assertEquals(0, count())
    }
}
