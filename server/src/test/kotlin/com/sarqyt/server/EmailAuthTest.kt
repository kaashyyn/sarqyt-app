package com.sarqyt.server

import com.sarqyt.api.ErrorCode
import com.sarqyt.server.db.LoginCodes
import com.sarqyt.server.service.AuthService
import com.sarqyt.server.service.EmailGateway
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.deleteWhere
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
        val reviewEmail = "review@example.invalid"
        val reviewCode = com.sarqyt.server.security.numericCode(6)
        val service = auth(
            gateway,
            "APP_REVIEW_EMAIL" to reviewEmail,
            "APP_REVIEW_CODE" to reviewCode,
        )

        assertNull(service.requestCode(reviewEmail))
        assertNull(gateway.sentCode, "review-код не нужно отправлять во внешний почтовый ящик")
        val (profile, isNew) = service.verify(reviewEmail, reviewCode)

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
    @Test
    fun `неверная попытка списывается и переживает ошибку`() {
        val service = auth(null, "SMS_CODE_IN_RESPONSE" to "true")
        val code = service.requestCode(address)!!
        val wrong = if (code == "000000") "111111" else "000000"

        repeat(2) { assertFailsWith<ApiException> { service.verify(address, wrong) } }

        // Раньше UPDATE откатывался вместе с исключением «Неверный код»,
        // и здесь всегда был ноль.
        assertEquals(2, codeRow()!![LoginCodes.attempts])
    }

    @Test
    fun `после пяти ошибок код сгорает, даже верный уже не подходит`() {
        val service = auth(null, "SMS_CODE_IN_RESPONSE" to "true")
        val code = service.requestCode(address)!!
        val wrong = if (code == "000000") "111111" else "000000"

        repeat(5) {
            val e = assertFailsWith<ApiException> { service.verify(address, wrong) }
            assertEquals(ErrorCode.INVALID_CODE, e.code)
        }
        val e = assertFailsWith<ApiException> { service.verify(address, code) }

        assertEquals(ErrorCode.TOO_MANY_REQUESTS, e.code)
        assertNull(codeRow(), "сгоревший код стирается")
    }

    @Test
    fun `за сутки на адрес не больше двадцати попыток по всем кодам`() {
        val service = auth(null, "SMS_CODE_IN_RESPONSE" to "true")

        // Каждый новый код даёт пять попыток; кулдаун на запрос обходим,
        // состаривая строку, — в жизни это минута ожидания.
        repeat(4) {
            val code = service.requestCode(address)!!
            val wrong = if (code == "000000") "111111" else "000000"
            repeat(5) { assertFailsWith<ApiException> { service.verify(address, wrong) } }
            transaction {
                LoginCodes.deleteWhere { LoginCodes.identity eq address }
            }
        }
        val code = service.requestCode(address)!!
        val e = assertFailsWith<ApiException> { service.verify(address, code) }

        assertEquals(ErrorCode.TOO_MANY_REQUESTS, e.code, "даже верный код не проходит до завтра")
        assertEquals(0, codeRow()!![LoginCodes.attempts], "отбитая лимитом попытка до кода не доходит")
    }

    @Test
    fun `успешный вход обнуляет суточный счётчик`() {
        val service = auth(null, "SMS_CODE_IN_RESPONSE" to "true")
        // 5 × 5 = 25 попыток — больше суточных двадцати: без обнуления
        // последний вход упёрся бы в лимит.
        repeat(5) {
            val code = service.requestCode(address)!!
            val wrong = if (code == "000000") "111111" else "000000"
            repeat(4) { assertFailsWith<ApiException> { service.verify(address, wrong) } }
            service.verify(address, code)
            transaction { LoginCodes.deleteWhere { LoginCodes.identity eq address } }
        }
    }
}
