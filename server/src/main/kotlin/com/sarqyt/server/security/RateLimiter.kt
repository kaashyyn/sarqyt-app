package com.sarqyt.server.security

import com.sarqyt.api.ErrorCode
import com.sarqyt.server.ApiException
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.origin
import io.ktor.server.request.header
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * Ограничитель частоты в памяти процесса.
 *
 * На nginx лимит уже стоит, но он покрывал только `api.sarqytapp.com/api/v1/auth/`:
 * те же эндпоинты доступны с домена витрины (там свой прокси на api:8080),
 * и перебор кода шёл в обход. Лимит на стороне приложения не зависит от того,
 * каким путём пришёл запрос.
 *
 * Хранилище — в памяти: инстанс один. Если появится второй, лимиты
 * придётся переносить в Redis, иначе они делятся на число инстансов.
 */
class RateLimiter(
    private val limit: Int,
    private val window: Duration,
    private val message: String,
) {
    private val hits = ConcurrentHashMap<String, MutableList<Instant>>()

    /** Бросает 429, если ключ исчерпал лимит за окно. */
    fun check(key: String) {
        val now = Instant.now()
        val from = now.minus(window)
        val list = hits.computeIfAbsent(key) { mutableListOf() }
        val allowed = synchronized(list) {
            list.removeAll { it.isBefore(from) }
            if (list.size >= limit) false else { list.add(now); true }
        }
        if (!allowed) throw ApiException(429, ErrorCode.TOO_MANY_REQUESTS, message)
        if (hits.size > CLEANUP_THRESHOLD) cleanup(from)
    }

    /** Успешный вход обнуляет счётчик — лимит наказывает перебор, а не людей. */
    fun reset(key: String) {
        hits.remove(key)
    }

    private fun cleanup(from: Instant) {
        hits.entries.removeIf { (_, list) ->
            synchronized(list) {
                list.removeAll { it.isBefore(from) }
                list.isEmpty()
            }
        }
    }

    private companion object {
        const val CLEANUP_THRESHOLD = 10_000
    }
}

/**
 * IP клиента. За nginx всегда приходит X-Forwarded-For; берём первый адрес
 * в цепочке — его подставляет наш собственный прокси.
 *
 * Заголовку можно верить ровно потому, что снаружи 8080 не слушает
 * (deploy/docker-compose.prod.yml), а хостовый nginx перезаписывает
 * X-Forwarded-For значением $remote_addr, а не дописывает к присланному
 * клиентом. С `$proxy_add_x_forwarded_for` первый адрес подделывался бы
 * одним заголовком, и лимиты обходились бы тривиально.
 */
fun ApplicationCall.clientIp(): String =
    request.header("X-Forwarded-For")?.split(',')?.firstOrNull()?.trim()?.takeIf { it.isNotBlank() }
        ?: request.origin.remoteHost
