package com.sarqyt.server.monitor

import com.sarqyt.api.OffenderDto
import com.sarqyt.api.SecurityEventDto
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.slf4j.LoggerFactory

/**
 * Журнал подозрительных событий: отказы лимитера, неверные коды входа,
 * попытки войти в кабинет и в админку, ответы 401, внутренние ошибки.
 *
 * Кольцевой буфер на несколько сотен записей в памяти. Смысл не в архиве —
 * для архива есть логи контейнера, — а в том, чтобы с телефона за минуту
 * увидеть: это один человек ошибся кодом или с одного IP идёт перебор.
 *
 * Сводка [offenders] считается за последний час: она отвечает на вопрос
 * «кого банить», и вчерашние события в нём только мешают.
 */
class SecurityLog(private val secretSegment: String = "") {

    private val lock = Any()
    private val events = ArrayDeque<Event>()

    fun record(kind: String, ip: String, path: String = "", detail: String = "") {
        val event = Event(
            at = Instant.now(),
            kind = kind,
            ip = ip.take(45),
            path = normalizePath(path, secretSegment),
            detail = detail.take(160),
        )
        // JSON escaping prevents forged lines from user-controlled messages.
        // A dedicated rolling file appender survives process/container restart.
        audit.info(buildJsonObject {
            put("at", event.at.toString())
            put("kind", event.kind.take(80))
            put("ip", event.ip)
            put("path", event.path)
            put("detail", event.detail)
        }.toString())
        synchronized(lock) {
            events.addLast(event)
            while (events.size > CAPACITY) events.removeFirst()
        }
    }

    /** Последние события, свежие сверху. */
    fun recent(limit: Int = 120): List<SecurityEventDto> =
        synchronized(lock) { events.toList() }
            .asReversed()
            .take(limit)
            .map { SecurityEventDto(ISO.format(it.at), it.kind, it.ip, it.path, it.detail) }

    /**
     * Кто шумит за последний час.
     *
     * [isBanned] передаётся снаружи, а не спрашивается у блок-листа изнутри:
     * журнал не должен знать про базу, а панели удобно видеть в одной
     * строке и число событий, и то, забанен ли уже адрес.
     */
    fun offenders(limit: Int = 20, isBanned: (String) -> Boolean): List<OffenderDto> {
        val since = Instant.now().minusSeconds(3600)
        val recent = synchronized(lock) { events.toList() }.filter { it.at.isAfter(since) }

        return recent.groupBy { it.ip }
            .map { (ip, list) ->
                OffenderDto(
                    ip = ip,
                    events = list.size,
                    lastAt = ISO.format(list.maxOf { it.at }),
                    kinds = list.groupingBy { it.kind }.eachCount()
                        .entries.sortedByDescending { it.value }
                        .joinToString(", ") { "${it.key}×${it.value}" },
                    banned = isBanned(ip),
                )
            }
            .sortedByDescending { it.events }
            .take(limit)
    }

    /** Сколько событий вида [kind] за последние [seconds] секунд. */
    fun countSince(kind: String, seconds: Long): Int {
        val since = Instant.now().minusSeconds(seconds)
        return synchronized(lock) { events.count { it.kind == kind && it.at.isAfter(since) } }
    }

    private data class Event(
        val at: Instant,
        val kind: String,
        val ip: String,
        val path: String,
        val detail: String,
    )

    private companion object {
        val audit = LoggerFactory.getLogger("SecurityAudit")
        const val CAPACITY = 400
        val ISO: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT
    }
}
