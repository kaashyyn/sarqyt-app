package com.sarqyt.server

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.sarqyt.server.db.Users
import com.sarqyt.server.service.AuthService
import com.sarqyt.server.service.JwksSocialTokenVerifier
import com.sarqyt.server.service.SocialIdentity
import com.sarqyt.server.service.SocialProvider
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Вход через Google и Apple: кого находим, кого заводим, кого не пускаем. */
class SocialAuthTest {

    private fun auth(vararg env: Pair<String, String>): AuthService {
        val map = env.toMap()
        val config = Config.fromEnv { key ->
            map[key] ?: when (key) {
                "DATABASE_URL" -> "jdbc:h2:mem:social-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
                "SMS_CODE_IN_RESPONSE" -> "true"
                else -> null
            }
        }
        Database.connect(config.databaseUrl, user = "sa", password = "")
        transaction { SchemaUtils.create(*com.sarqyt.server.db.ALL_TABLES) }
        return AuthService(config, null)
    }

    private fun google(sub: String, email: String?, first: String = "") =
        SocialIdentity(SocialProvider.GOOGLE, sub, email, firstName = first)

    @Test
    fun `первый вход заводит аккаунт с почтой и именем от провайдера`() {
        val service = auth()
        val (id, profile, isNew) = service.socialSignIn(google("g-1", "Anna@Gmail.com", first = "Анна"))

        assertTrue(isNew)
        assertEquals("anna@gmail.com", profile.email)
        assertEquals("Анна", profile.firstName)
        val row = transaction { Users.selectAll().where { Users.id eq id }.single() }
        assertEquals("g-1", row[Users.googleSub])
    }

    @Test
    fun `повторный вход находит тот же аккаунт по sub, даже если почта сменилась`() {
        val service = auth()
        val (first) = service.socialSignIn(google("g-1", "anna@gmail.com"))
        val (second, _, isNew) = service.socialSignIn(google("g-1", "new@gmail.com"))

        assertEquals(first, second)
        assertFalse(isNew)
    }

    @Test
    fun `аккаунт, заведённый кодом на почту, привязывается, а не дублируется`() {
        val service = auth()
        val code = service.requestCode("anna@gmail.com")!!
        val (emailProfile) = service.verify("anna@gmail.com", code)
        val emailUserId = service.userIdByEmail(emailProfile.email)

        val (socialId, _, isNew) = service.socialSignIn(google("g-1", "anna@gmail.com"))

        assertEquals(emailUserId, socialId)
        assertFalse(isNew)
    }

    @Test
    fun `чужой sub на ту же почту не перепривязывает аккаунт`() {
        val service = auth()
        service.socialSignIn(google("g-1", "anna@gmail.com"))

        val error = assertFailsWith<ApiException> { service.socialSignIn(google("g-2", "anna@gmail.com")) }
        assertEquals(409, error.status)
    }

    @Test
    fun `без подтверждённой почты новый аккаунт не заводится`() {
        val service = auth()
        assertFailsWith<ApiException> { service.socialSignIn(google("g-1", null)) }
    }

    @Test
    fun `Google и Apple на одной почте — один аккаунт`() {
        val service = auth()
        val (googleId) = service.socialSignIn(google("g-1", "anna@gmail.com"))
        val (appleId) = service.socialSignIn(SocialIdentity(SocialProvider.APPLE, "a-1", "anna@gmail.com"))
        assertEquals(googleId, appleId)
    }

    @Test
    fun `после удаления аккаунта вход через Google заводит новый, пустой`() {
        val service = auth()
        val (oldId) = service.socialSignIn(google("g-1", "anna@gmail.com"))
        service.deleteAccount(oldId)

        val (newId, _, isNew) = service.socialSignIn(google("g-1", "anna@gmail.com"))
        assertNotEquals(oldId, newId)
        assertTrue(isNew)
        val old = transaction { Users.selectAll().where { Users.id eq oldId }.single() }
        assertNull(old[Users.googleSub])
    }

    @Test
    fun `неподтверждённая почта из токена не используется`() {
        val token = JWT.create()
            .withSubject("g-1")
            .withClaim("email", "victim@example.com")
            .withClaim("email_verified", false)
            .sign(Algorithm.HMAC256("x"))
        val identity = JwksSocialTokenVerifier.identity(SocialProvider.GOOGLE, JWT.decode(token))
        assertNull(identity.email)

        val apple = JWT.create()
            .withSubject("a-1")
            .withClaim("email", "x@privaterelay.appleid.com")
            .withClaim("email_verified", "true")
            .sign(Algorithm.HMAC256("x"))
        assertEquals(
            "x@privaterelay.appleid.com",
            JwksSocialTokenVerifier.identity(SocialProvider.APPLE, JWT.decode(apple)).email,
        )
    }

    @Test
    fun `без client id в окружении вход через Google выключен`() {
        val config = Config.fromEnv { null }
        assertTrue(config.googleClientIds.isEmpty())
        val error = assertFailsWith<ApiException> {
            JwksSocialTokenVerifier(config).verify(SocialProvider.GOOGLE, "whatever")
        }
        assertEquals(400, error.status)
    }
}
