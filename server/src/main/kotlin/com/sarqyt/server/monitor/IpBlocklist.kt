package com.sarqyt.server.monitor

import com.sarqyt.api.BanDto
import com.sarqyt.api.ErrorCode
import com.sarqyt.server.ApiException
import com.sarqyt.server.db.BannedIps
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.upsert
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

/**
 * Блок-лист IP.
 *
 * Хранится в базе, но проверяется по карте в памяти: [isBanned] дёргается
 * на каждый запрос, и ходить за этим в Postgres — верный способ сделать
 * защиту от нагрузки источником нагрузки. Карта загружается на старте
 * и обновляется при каждом бане и разбане, других писателей нет.
 *
 * Это именно ручной инструмент: автоматического бана нет специально.
 * Автобан по счётчику ошибок ловит и мобильного оператора с общим NAT,
 * за которым сидит половина города, — на нашем масштабе цена ошибки выше
 * пользы. Панель показывает, кого стоит забанить, решение принимает человек.
 */
class IpBlocklist {

    /** IP → момент окончания бана; null внутри Optional-обёртки — бессрочно. */
    private val cache = ConcurrentHashMap<String, Ban>()

    fun load() {
        val rows = transaction {
            BannedIps.selectAll().map {
                Ban(it[BannedIps.ip], it[BannedIps.reason], it[BannedIps.bannedAt], it[BannedIps.until])
            }
        }
        cache.clear()
        rows.forEach { cache[it.ip] = it }
        expire()
    }

    fun isBanned(ip: String): Boolean {
        val ban = cache[ip] ?: return false
        val until = ban.until ?: return true
        if (until.isAfter(Instant.now())) return true
        // Срок вышел — убираем и из кэша, и из базы, чтобы список не рос.
        remove(ip)
        return false
    }

    /** [hours] = 0 — бессрочно. */
    fun ban(rawIp: String, reason: String, hours: Int): BanDto {
        val ip = rawIp.trim()
        if (ip.isEmpty() || ip.length > 45) {
            throw ApiException(400, ErrorCode.VALIDATION, "Некорректный IP")
        }
        val now = Instant.now()
        val until = if (hours <= 0) null else now.plusSeconds(hours * 3600L)
        val ban = Ban(ip, reason.trim().take(200), now, until)

        transaction {
            BannedIps.upsert {
                it[BannedIps.ip] = ban.ip
                it[BannedIps.reason] = ban.reason
                it[bannedAt] = ban.bannedAt
                it[BannedIps.until] = ban.until
            }
        }
        cache[ip] = ban
        return ban.toDto()
    }

    fun remove(rawIp: String) {
        val ip = rawIp.trim()
        cache.remove(ip)
        transaction { BannedIps.deleteWhere { BannedIps.ip eq ip } }
    }

    fun list(): List<BanDto> {
        expire()
        return cache.values.sortedByDescending { it.bannedAt }.map { it.toDto() }
    }

    private fun expire() {
        val now = Instant.now()
        cache.values.filter { it.until != null && it.until.isBefore(now) }.forEach { remove(it.ip) }
    }

    private data class Ban(
        val ip: String,
        val reason: String,
        val bannedAt: Instant,
        val until: Instant?,
    ) {
        fun toDto() = BanDto(
            ip = ip,
            reason = reason,
            bannedAt = ISO.format(bannedAt),
            until = until?.let(ISO::format),
        )
    }

    private companion object {
        val ISO: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT
    }
}
