package com.sarqyt.server

import com.sarqyt.api.ErrorCode
import com.sarqyt.server.db.LoginCodes
import com.sarqyt.server.service.AuthService
import com.sarqyt.server.service.EmailGateway
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Вход по адресу почты с доставкой кода письмом.
 *
 * Шлюз подменён: тесты про то, что делает сервер с ответом провайдера,
 * а не про сам провайдер.
 */
class EmailAuthTest {

    private val address = "guest@example.com"

    private fun config(vararg env: Pair<String, String>): Config {
        val map = env.toMap()
        return Config.fromEnv { key ->
            map[key] ?: when (key) {
                "DATABASE_URL" -> "jdbc:h2:mem:mail-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
                else -> null
            }
        }
    }

    /** Шлюз, который отвечает заранее заданным исходом и запоминает код. */
    private class FakeGateway(private val outcome: Outcome) : EmailGateway("test-key", "Sarqyt <no@reply>") {
        var sentCode: String? = null
        var sentTo: String? = null

        override fun send(email: String, code: String, ttl: Duration): Outcome {
            sentTo = email
            sentCode = code
            return outcome
        }
    }

    private fun auth(gateway: EmailGateway?, vararg env: Pair<String, String>): AuthService {
        val config = config(*env)
        Database.connect(config.databaseUrl, user = "sa", password = "")
        transaction { SchemaUtils.create(*com.sarqyt.server.db.ALL_TABLES) }
        return AuthService(config, gateway)
    }

    private fun codeRow() = transaction {
        LoginCodes.selectAll().where { LoginCodes.identity eq address }.limit(1).firstOrNull()
    }

    @Test
    fun `код уходит письмом на указанный адрес`() {
        val gateway = FakeGateway(EmailGateway.Outcome.Sent)
        val service = auth(gateway)

        service.requestCode(address)

        assertEquals(6, gateway.sentCode?.length, "в письмо уходит тот же шестизначный код")
        assertEquals(address, gateway.sentTo)
    }

    @Test
    fun `адрес приводится к нижнему регистру, иначе на один ящик заводится два аккаунта`() {
        val gateway = FakeGateway(EmailGateway.Outcome.Sent)
        val service = auth(gateway, "SMS_CODE_IN_RESPONSE" to "true")

        val code = service.requestCode("  Guest@Example.COM ")!!
        // Тот же ящик, записанный иначе, должен открывать тот же аккаунт.
        val (profile, isNew) = service.verify(address, code)

        assertEquals(address, profile.email)
        assertTrue(isNew)
    }

    @Test
    fun `App Review входит постоянным кодом без доступа к почтовому ящику`() {
        val gateway = FakeGateway(EmailGateway.Outcome.Sent)
        val reviewEmail = "support@sarqytapp.com"
        val service = auth(
            gateway,
            "APP_REVIEW_EMAIL" to reviewEmail,
            "APP_REVIEW_CODE" to "482731",
        )

        assertNull(service.requestCode(reviewEmail))
        assertNull(gateway.sentCode, "review-код не нужно отправлять во внешний почтовый ящик")
        val (profile, isNew) = service.verify(reviewEmail, "482731")

        assertEquals(reviewEmail, profile.email)
        assertTrue(isNew)
    }

    @Test
    fun `кривой адрес отвергаем до похода к провайдеру`() {
        val gateway = FakeGateway(EmailGateway.Outcome.Sent)
        val service = auth(gateway)

        val e = assertFailsWith<ApiException> { service.requestCode("не-адрес") }
        assertEquals(400, e.status)
        assertEquals(ErrorCode.VALIDATION, e.code)
        assertNull(gateway.sentCode, "за письмо, которое некуда слать, платить незачем")
    }

    @Test
    fun `отказ провайдера по адресу — это 400 и снятый кулдаун`() {
        val gateway = FakeGateway(EmailGateway.Outcome.BadAddress("validation_error"))
        val service = auth(gateway)

        val e = assertFailsWith<ApiException> { service.requestCode(address) }
        assertEquals(400, e.status)
        assertEquals(ErrorCode.VALIDATION, e.code)
        assertNull(codeRow(), "недоставленный код не должен занимать адрес на минуту")
    }

    @Test
    fun `сбой провайдера — это 503, а не тишина об успешной отправке`() {
        val gateway = FakeGateway(EmailGateway.Outcome.Failed("NETWORK_ERROR"))
        val service = auth(gateway)

        val e = assertFailsWith<ApiException> { service.requestCode(address) }
        assertEquals(503, e.status)
        assertEquals(ErrorCode.DELIVERY_FAILED, e.code)
        assertNull(codeRow())
    }

    @Test
    fun `ключ почты сам по себе делает режим боевым`() {
        val c = config("EMAIL_API_KEY" to "re_test", "EMAIL_FROM" to "Sarqyt <no@sarqytapp.com>")
        assertTrue(c.emailEnabled)
        assertTrue(c.isProduction, "код уходит живому человеку — секреты должны быть настоящими")
        val e = assertFailsWith<IllegalArgumentException> { c.validate() }
        assertTrue(e.message!!.contains("JWT_SECRET"))
    }

    @Test
    fun `с боевой почтой код нельзя вернуть в ответе API`() {
        val c = config(
            "EMAIL_API_KEY" to "re_test",
            "EMAIL_FROM" to "Sarqyt <no@sarqytapp.com>",
            "SMS_CODE_IN_RESPONSE" to "true",
            "JWT_SECRET" to "x".repeat(40),
            "CORS_HOSTS" to "sarqytapp.com",
        )
        val e = assertFailsWith<IllegalArgumentException> { c.validate() }
        assertTrue(e.message!!.contains("SMS_CODE_IN_RESPONSE"))
    }
}
