package com.sarqyt.server.service

import com.auth0.jwk.JwkProvider
import com.auth0.jwk.JwkProviderBuilder
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.auth0.jwt.exceptions.JWTVerificationException
import com.auth0.jwt.interfaces.DecodedJWT
import com.sarqyt.api.ErrorCode
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config
import org.slf4j.LoggerFactory
import java.net.URI
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.TimeUnit

/** Через кого человек входит. Значение уходит в API как есть. */
enum class SocialProvider(val wire: String) {
    GOOGLE("google"),
    APPLE("apple");

    companion object {
        fun parse(raw: String): SocialProvider =
            entries.firstOrNull { it.wire == raw.trim().lowercase() }
                ?: throw ApiException(400, ErrorCode.VALIDATION, "Неизвестный способ входа")
    }
}

/**
 * Проверенный человек у Google или Apple.
 *
 * [email] — только если провайдер сам подтвердил адрес. Неподтверждённой
 * почте верить нельзя: иначе заведённый на чужой адрес аккаунт Google
 * открывал бы чужой аккаунт Sarqyt.
 */
data class SocialIdentity(
    val provider: SocialProvider,
    val subject: String,
    val email: String?,
    val firstName: String = "",
    val lastName: String = "",
)

fun interface SocialTokenVerifier {
    fun verify(provider: SocialProvider, idToken: String): SocialIdentity
}

/**
 * Проверка ID-токена по открытым ключам провайдера.
 *
 * Токен выписан самим Google или Apple на устройстве человека: сервер
 * сверяет подпись (RS256, ключи берутся с их JWKS и кешируются),
 * издателя, срок и то, что токен выписан именно нашему приложению
 * (`aud`). Секретов не нужно ни одного.
 */
class JwksSocialTokenVerifier(private val config: Config) : SocialTokenVerifier {
    private val log = LoggerFactory.getLogger(JwksSocialTokenVerifier::class.java)

    private val google = provider("https://www.googleapis.com/oauth2/v3/certs")
    private val apple = provider("https://appleid.apple.com/auth/keys")

    private fun provider(url: String): JwkProvider =
        JwkProviderBuilder(URI(url).toURL())
            .cached(10, 12, TimeUnit.HOURS)
            .rateLimited(10, 1, TimeUnit.MINUTES)
            .build()

    override fun verify(provider: SocialProvider, idToken: String): SocialIdentity {
        val (keys, issuers, audiences) = when (provider) {
            SocialProvider.GOOGLE -> Triple(google, GOOGLE_ISSUERS, config.googleClientIds)
            SocialProvider.APPLE -> Triple(apple, APPLE_ISSUERS, config.appleClientIds)
        }
        if (audiences.isEmpty()) {
            throw ApiException(400, ErrorCode.VALIDATION, "Этот способ входа пока недоступен")
        }
        val jwt = try {
            val unverified = JWT.decode(idToken.trim())
            val key = keys.get(unverified.keyId).publicKey as RSAPublicKey
            JWT.require(Algorithm.RSA256(key, null))
                .withIssuer(*issuers)
                .withAnyOfAudience(*audiences.toTypedArray())
                .acceptLeeway(60)
                .build()
                .verify(unverified)
        } catch (e: JWTVerificationException) {
            log.info("Токен {} отклонён: {}", provider.wire, e.message)
            throw invalid()
        } catch (e: Exception) {
            // Сюда попадает и недоступность JWKS: человеку это неотличимо
            // от «не получилось», а в логе видно, что именно.
            log.warn("Не удалось проверить токен {}: {}", provider.wire, e.toString())
            throw invalid()
        }
        return identity(provider, jwt)
    }

    private fun invalid() = ApiException(401, ErrorCode.UNAUTHORIZED, "Не удалось войти. Попробуйте ещё раз")

    companion object {
        private val GOOGLE_ISSUERS = arrayOf("https://accounts.google.com", "accounts.google.com")
        private val APPLE_ISSUERS = arrayOf("https://appleid.apple.com")

        internal fun identity(provider: SocialProvider, jwt: DecodedJWT): SocialIdentity {
            val subject = jwt.subject?.takeIf { it.isNotBlank() }
                ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Не удалось войти. Попробуйте ещё раз")
            // Apple кладёт email_verified строкой "true", Google — булевым.
            val verifiedClaim = jwt.getClaim("email_verified")
            val verified = verifiedClaim.asBoolean() ?: (verifiedClaim.asString() == "true")
            val email = jwt.getClaim("email").asString()?.takeIf { verified && it.contains('@') }
            return SocialIdentity(
                provider = provider,
                subject = subject,
                email = email,
                firstName = jwt.getClaim("given_name").asString().orEmpty(),
                lastName = jwt.getClaim("family_name").asString().orEmpty(),
            )
        }
    }
}
