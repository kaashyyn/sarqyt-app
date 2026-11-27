package com.sarqyt.server.monitor

import com.sarqyt.api.EndpointStat
import com.sarqyt.api.TrafficMinute
import com.sarqyt.api.TrafficStats
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

/**
 * Счётчики трафика за последний час.
 *
 * Всё живёт в памяти процесса и умирает вместе с ним — так же, как лимиты
 * в [com.sarqyt.server.security.RateLimiter]. Это осознанный размен: панель
 * отвечает на вопрос «что происходит прямо сейчас», а не хранит историю.
 * Писать каждый запрос в Postgres на сервере с 4 ГБ — способ уронить его
 * ровно в тот момент, когда мониторинг нужнее всего.
 *
 * Хранилище — кольцо на 60 минутных корзин: индекс считается как остаток
 * от деления номера минуты на 60, и корзина сбрасывается, когда в неё
 * приходит запись из новой минуты. Никакой уборки по таймеру не нужно.
 *
 * Синхронизация — один мьютекс на всё. Инстанс один, нагрузка измеряется
 * десятками запросов в минуту; блокировка на инкремент нескольких int
 * дешевле, чем набор атомиков, и снапшот получается согласованным.
 */
class Metrics {

    val startedAt: Instant = Instant.now()

    private val lock = Any()

    private val minutes = Array(WINDOW) { MinuteBucket() }
    private val endpoints = ConcurrentHashMap<String, EndpointRing>()

    /**
     * Учёт запроса.
     *
     * [path] уже нормализован ([normalizePath]): иначе сканер, перебирающий
     * пути вида `wp-admin`, за минуту раздувает карту эндпоинтов до
     * размеров лога.
     */
    fun record(path: String, status: Int, durationMs: Long) {
        val minute = nowMinute()
        synchronized(lock) {
            bucket(minute).apply {
                total++
                when {
                    status >= 500 -> errors5xx++
                    status == 429 -> { errors4xx++; rejected429++ }
                    status == 401 || status == 403 -> { errors4xx++; unauthorized++ }
                    status >= 400 -> errors4xx++
                }
                latencySum += durationMs
                latency[latencyBucket(durationMs)]++
            }
        }

        val key = if (status == 404) NOT_FOUND_KEY else path
        val ring = endpoints[key]
            // Ограничение сверху: даже после нормализации остаются пути,
            // которых нет в роутинге, и каждый заводил бы свою запись.
            ?: if (endpoints.size >= MAX_ENDPOINTS) endpoints.getOrPut(OTHER_KEY) { EndpointRing() }
            else endpoints.getOrPut(key) { EndpointRing() }
        ring.record(minute, status, durationMs)
    }

    /** Запрос, отбитый блок-листом: до роутинга он не дошёл. */
    fun recordBlocked() {
        val minute = nowMinute()
        synchronized(lock) {
            bucket(minute).apply {
                total++
                errors4xx++
                blocked++
            }
        }
    }

    fun traffic(): TrafficStats {
        val minute = nowMinute()
        val live = synchronized(lock) {
            minutes.filter { it.minute > minute - WINDOW }.map { it.copy() }
        }

        val requests = live.sumOf { it.total }
        val latencyTotals = IntArray(BOUNDS.size + 1)
        live.forEach { b -> b.latency.forEachIndexed { i, v -> latencyTotals[i] += v } }

        return TrafficStats(
            // Считаем по предыдущей минуте, а не по текущей: текущая ещё
            // набирается, и её значение всегда выглядело бы провалом.
            rpm = live.firstOrNull { it.minute == minute - 1 }?.total ?: 0,
            requestsHour = requests,
            errors4xxHour = live.sumOf { it.errors4xx },
            errors5xxHour = live.sumOf { it.errors5xx },
            rejected429Hour = live.sumOf { it.rejected429 },
            unauthorizedHour = live.sumOf { it.unauthorized },
            blockedHour = live.sumOf { it.blocked },
            p95Ms = percentile(latencyTotals, 0.95),
            avgMs = if (requests == 0) 0 else (live.sumOf { it.latencySum } / requests).toInt(),
            topEndpoints = topEndpoints(minute),
        )
    }

    /** Ровно 60 точек, старое слева. Пустые минуты — нули, а не пропуски. */
    fun timeline(): List<TrafficMinute> {
        val now = nowMinute()
        val live = synchronized(lock) { minutes.map { it.copy() } }.associateBy { it.minute }

        return (now - WINDOW + 1..now).map { m ->
            val b = live[m]
            TrafficMinute(
                minute = MINUTE_FORMAT.format(Instant.ofEpochSecond(m * 60)),
                total = b?.total ?: 0,
                errors = (b?.errors4xx ?: 0) + (b?.errors5xx ?: 0),
                blocked = (b?.blocked ?: 0) + (b?.rejected429 ?: 0),
            )
        }
    }

    private fun topEndpoints(minute: Long): List<EndpointStat> =
        endpoints.entries
            .map { (path, ring) -> ring.stat(path, minute) }
            .filter { it.count > 0 }
            .sortedByDescending { it.count }
            .take(TOP_ENDPOINTS)

    /** Вызывающий обязан держать [lock]. */
    private fun bucket(minute: Long): MinuteBucket {
        val b = minutes[(minute % WINDOW).toInt()]
        if (b.minute != minute) b.reset(minute)
        return b
    }

    private class MinuteBucket {
        var minute: Long = Long.MIN_VALUE
        var total = 0
        var errors4xx = 0
        var errors5xx = 0
        var rejected429 = 0
        var unauthorized = 0
        var blocked = 0
        var latencySum = 0L
        var latency = IntArray(BOUNDS.size + 1)

        fun reset(newMinute: Long) {
            minute = newMinute
            total = 0
            errors4xx = 0
            errors5xx = 0
            rejected429 = 0
            unauthorized = 0
            blocked = 0
            latencySum = 0L
            latency = IntArray(BOUNDS.size + 1)
        }

        fun copy() = MinuteBucket().also {
            it.minute = minute
            it.total = total
            it.errors4xx = errors4xx
            it.errors5xx = errors5xx
            it.rejected429 = rejected429
            it.unauthorized = unauthorized
            it.blocked = blocked
            it.latencySum = latencySum
            it.latency = latency.copyOf()
        }
    }

    /** То же кольцо, но по одному эндпоинту и без гистограммы. */
    private class EndpointRing {
        private val minute = LongArray(WINDOW) { Long.MIN_VALUE }
        private val count = IntArray(WINDOW)
        private val errors = IntArray(WINDOW)
        private val latency = LongArray(WINDOW)
        private val errorStatuses = Array(WINDOW) { mutableMapOf<Int, Int>() }

        @Synchronized
        fun record(m: Long, status: Int, durationMs: Long) {
            val i = (m % WINDOW).toInt()
            if (minute[i] != m) {
                minute[i] = m
                count[i] = 0
                errors[i] = 0
                latency[i] = 0
                errorStatuses[i].clear()
            }
            count[i]++
            if (status >= 400) {
                errors[i]++
                errorStatuses[i][status] = (errorStatuses[i][status] ?: 0) + 1
            }
            latency[i] += durationMs
        }

        @Synchronized
        fun stat(path: String, now: Long): EndpointStat {
            var c = 0
            var e = 0
            var l = 0L
            val statuses = mutableMapOf<Int, Int>()
            for (i in 0 until WINDOW) {
                if (minute[i] <= now - WINDOW) continue
                c += count[i]
                e += errors[i]
                l += latency[i]
                errorStatuses[i].forEach { (status, count) ->
                    statuses[status] = (statuses[status] ?: 0) + count
                }
            }
            return EndpointStat(path, c, e, if (c == 0) 0 else (l / c).toInt(), statuses.toSortedMap())
        }
    }

    private companion object {
        const val WINDOW = 60
        const val MAX_ENDPOINTS = 120
        const val TOP_ENDPOINTS = 8
        const val NOT_FOUND_KEY = "· не найдено (404)"
        const val OTHER_KEY = "· прочее"

        val MINUTE_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneOffset.UTC)

        /** Границы гистограммы задержек, мс. Последняя корзина — «всё выше». */
        val BOUNDS = intArrayOf(5, 10, 25, 50, 100, 250, 500, 1000, 2500, 5000)

        fun nowMinute(): Long = System.currentTimeMillis() / 60_000

        fun latencyBucket(ms: Long): Int {
            BOUNDS.forEachIndexed { i, bound -> if (ms <= bound) return i }
            return BOUNDS.size
        }

        /**
         * Перцентиль по гистограмме — значение верхней границы корзины,
         * в которую попал нужный запрос. Точность огрублена до границ,
         * и это честнее, чем среднее: разово подвисший запрос среднее
         * прячет, а p95 показывает.
         */
        fun percentile(histogram: IntArray, p: Double): Int {
            val total = histogram.sum()
            if (total == 0) return 0
            val target = Math.ceil(total * p).toInt()
            var seen = 0
            histogram.forEachIndexed { i, v ->
                seen += v
                if (seen >= target) return if (i < BOUNDS.size) BOUNDS[i] else BOUNDS.last() * 2
            }
            return BOUNDS.last() * 2
        }
    }
}

/**
 * Путь без идентификаторов: `/api/v1/orders/SQ-7K2M/cancel` превращается
 * в `/api/v1/orders/{id}/cancel`. Без этого каждый заказ становился бы
 * отдельной строкой в списке эндпоинтов.
 *
 * [secret] — секретный сегмент адреса админки. Он заменяется на метку:
 * панель показывают с экрана и фотографируют, а её собственный адрес
 * на этих снимках появляться не должен.
 */
fun normalizePath(raw: String, secret: String = ""): String {
    val path = raw.substringBefore('?').take(120)
    val parts = path.split('/').map { segment ->
        when {
            segment.isEmpty() -> segment
            secret.isNotEmpty() && segment == secret -> "{админка}"
            segment.all(Char::isDigit) -> "{id}"
            // Opaque signing / pickup credentials must not enter access logs.
            segment.length >= 24 -> "{id}"
            segment.startsWith("SQ-") -> "{id}"
            // UUID платежа, идентификатор пользователя, `mch-ast-2004`.
            // Ни один настоящий сегмент маршрута не содержит двух дефисов.
            segment.count { it == '-' } >= 2 -> "{id}"
            // Хвост IP в /security/bans/{ip}.
            segment.count { it == '.' } == 3 && segment.any(Char::isDigit) -> "{ip}"
            else -> segment
        }
    }
    return parts.joinToString("/")
}
