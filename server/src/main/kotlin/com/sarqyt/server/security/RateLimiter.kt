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
        if (!tryAcquire(key)) throw ApiException(429, ErrorCode.TOO_MANY_REQUESTS, message)
    }

    /**
     * То же, но без исключения.
     *
     * Нужно там, где превышение лимита не должно отказывать в ответе:
     * переход по ссылке блогера ведёт человека в стор в любом случае,
     * а лимит решает лишь, засчитывать ли клик в статистику. Показать
     * там 429 значило бы сломать ссылку из-за накрутки, которую эта же
     * проверка и ловит.
     */
    fun tryAcquire(key: String): Boolean {
        val now = Instant.now()
        val from = now.minus(window)
        val list = hits.computeIfAbsent(key) { mutableListOf() }
        val allowed = synchronized(list) {
            list.removeAll { it.isBefore(from) }
            if (list.size >= limit) false else { list.add(now); true }
        }
        if (hits.size > CLEANUP_THRESHOLD) cleanup(from)
        return allowed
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
 * IP клиента.
 *
 * X-Forwarded-For читается, только если запрос пришёл от нашего же прокси:
 * хостового nginx (loopback) или контейнера витрины (внутренняя сеть докера).
 * От постороннего адреса заголовок игнорируется целиком.
 *
 * Раньше заголовку верили всегда. Это работало, потому что снаружи 8080
 * не слушает, а хостовый nginx перезаписывает X-Forwarded-For значением
 * $remote_addr, а не дописывает к присланному. Но вся защита лимитов
 * и блок-листа держалась на трёх строках nginx в двух файлах: замена
 * `$remote_addr` на `$proxy_add_x_forwarded_for` — правка, которую делают
 * «чтобы видеть реальные IP за Cloudflare», — мгновенно делала и лимиты,
 * и баны обходимыми одним заголовком.
 *
 * Цепочку читаем справа налево, а не берём первый элемент. Слева в ней
 * лежит то, что мог прислать сам клиент, справа — то, что дописали наши
 * прокси; настоящий адрес — крайний справа из тех, что нашим прокси не
 * принадлежат. При первом элементе достаточно было одного
 * `proxy_add_x_forwarded_for` где-нибудь по пути (а в
 * `webApp/nginx.conf` он и стоит), чтобы присланное клиентом значение
 * стало ответом этой функции.
 */
fun ApplicationCall.clientIp(): String =
    clientIpFrom(request.origin.remoteHost, request.header("X-Forwarded-For"))

/** Та же логика без вызова — чтобы её можно было проверить тестом. */
internal fun clientIpFrom(direct: String, forwarded: String?): String {
    if (!isTrustedProxy(direct)) return direct
    val chain = forwarded
        ?.split(',')
        ?.map { it.trim() }
        ?.filter { it.isNotBlank() }
        .orEmpty()
    // Ни одного чужого адреса в цепочке — так бывает в разработке и при
    // запросе изнутри сети; тогда честнее прямой адрес, чем чужой хоп.
    return chain.lastOrNull { !isTrustedProxy(it) } ?: direct
}

/**
 * Свой ли это прокси.
 *
 * Loopback — хостовый nginx, приватные диапазоны — сеть докера, откуда
 * ходит контейнер витрины. Наружу порт не опубликован, поэтому никто,
 * кроме них, сюда подключиться не может; проверка нужна как страховка
 * на случай, если однажды опубликуют.
 */
internal fun isTrustedProxy(address: String): Boolean {
    val ip = address.substringBefore('%')            // fe80::1%lo0
    if (ip == "localhost" || ip == "::1" || ip == "0:0:0:0:0:0:0:1") return true
    if (ip.startsWith("127.")) return true
    // IPv4-mapped IPv6: ::ffff:172.18.0.5
    val v4 = ip.substringAfterLast(':')
    if (ip.startsWith("10.") || v4.startsWith("10.")) return true
    if (ip.startsWith("192.168.") || v4.startsWith("192.168.")) return true
    // 172.16.0.0/12 — это 172.16…172.31, а не весь 172.
    val second = (if (v4.startsWith("172.")) v4 else ip).removePrefix("172.")
        .substringBefore('.').toIntOrNull()
    return (ip.startsWith("172.") || v4.startsWith("172.")) && second != null && second in 16..31
}
