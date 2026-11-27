package com.sarqyt.server.service

import com.sarqyt.api.*
import com.sarqyt.server.ApiException
import com.sarqyt.server.db.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executors

/** Preview never sends. A confirmed campaign is claimed once, even after a lost HTTP response. */
class PushCampaignService(private val sender: PushSender?, private val clock: () -> Instant = Instant::now) {
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "push-campaigns").apply { isDaemon = true } }
    @Serializable private data class Recipient(val owner: String, val token: String, val partner: Boolean)

    fun start() {
        // An interrupted send has an unknown outcome: never automatically duplicate it.
        val queued = transaction {
            PushCampaigns.update({ PushCampaigns.status eq PushCampaignStatus.RUNNING }) { it[status] = PushCampaignStatus.INTERRUPTED }
            PushCampaigns.selectAll().where { PushCampaigns.status eq PushCampaignStatus.QUEUED }.map { it[PushCampaigns.id] }
        }
        queued.forEach { id -> executor.execute { deliver(id) } }
    }
    fun close() { executor.shutdown() }
    fun list() = transaction {
        PushCampaignsResponse(sender != null, PushCampaigns.selectAll().orderBy(PushCampaigns.createdAt, SortOrder.DESC).limit(50).map(::dto))
    }
    fun preview(request: PushCampaignRequest): PushCampaignDto = transaction {
        val title = request.title.trim(); val body = request.body.trim()
        if (title.isBlank() || title.length > 100 || body.isBlank() || body.length > 1000)
            throw ApiException(400, ErrorCode.VALIDATION, "Заголовок: 1–100 символов, сообщение: 1–1000 символов")
        val recipients = buildList {
            if (request.audience != PushAudience.PARTNERS) {
                PushTokens.join(Users, JoinType.INNER, PushTokens.userId, Users.id).selectAll()
                    .where { Users.deletedAt.isNull() and Users.marketingPushAt.isNotNull() }.forEach { add(Recipient(it[PushTokens.userId], it[PushTokens.token], false)) }
            }
            if (request.audience != PushAudience.CUSTOMERS) {
                MerchantPushTokens.join(Merchants, JoinType.INNER, MerchantPushTokens.merchantId, Merchants.id).selectAll()
                    .where { Merchants.active eq true }.forEach { add(Recipient(it[MerchantPushTokens.merchantId], it[MerchantPushTokens.token], true)) }
            }
        }.distinctBy { it.token }
        val id = UUID.randomUUID().toString()
        PushCampaigns.insert {
            it[PushCampaigns.id] = id; it[PushCampaigns.title] = title; it[PushCampaigns.body] = body
            it[audience] = request.audience; it[status] = PushCampaignStatus.DRAFT; it[createdAt] = clock()
            it[PushCampaigns.recipients] = Json.encodeToString(recipients); it[devices] = recipients.size
        }
        get(id)
    }
    fun enqueue(id: String): PushCampaignDto {
        if (sender == null) throw ApiException(503, ErrorCode.VALIDATION, "Firebase не настроен")
        val changed = transaction {
            val row = PushCampaigns.selectAll().where { PushCampaigns.id eq id }.singleOrNull()
                ?: throw ApiException(404, ErrorCode.NOT_FOUND, "Рассылка не найдена")
            if (row[PushCampaigns.status] == PushCampaignStatus.DRAFT && row[PushCampaigns.createdAt].isBefore(clock().minusSeconds(86400)))
                throw ApiException(400, ErrorCode.VALIDATION, "Предпросмотр устарел. Создайте новый")
            PushCampaigns.update({ (PushCampaigns.id eq id) and (PushCampaigns.status eq PushCampaignStatus.DRAFT) }) {
                it[status] = PushCampaignStatus.QUEUED
            } > 0
        }
        if (changed) executor.execute { deliver(id) }
        return transaction { get(id) }
    }
    internal fun deliver(id: String) {
        val push = sender ?: return
        val row = transaction {
            if (PushCampaigns.update({ (PushCampaigns.id eq id) and (PushCampaigns.status eq PushCampaignStatus.QUEUED) }) {
                it[status] = PushCampaignStatus.RUNNING
            } == 0) return@transaction null
            PushCampaigns.selectAll().where { PushCampaigns.id eq id }.single()
        } ?: return
        try {
            val recipients = Json.decodeFromString<List<Recipient>>(row[PushCampaigns.recipients])
            for (r in recipients) {
                val current = transaction {
                    if (r.partner) MerchantPushTokens.join(Merchants, JoinType.INNER, MerchantPushTokens.merchantId, Merchants.id)
                        .selectAll().where { (MerchantPushTokens.merchantId eq r.owner) and (MerchantPushTokens.token eq r.token) and (Merchants.active eq true) }.count() > 0
                    else PushTokens.join(Users, JoinType.INNER, PushTokens.userId, Users.id).selectAll()
                        .where { (PushTokens.userId eq r.owner) and (PushTokens.token eq r.token) and Users.deletedAt.isNull() and Users.marketingPushAt.isNotNull() }.count() > 0
                }
                val result = if (current) runCatching {
                    push.send(r.token, row[PushCampaigns.title], row[PushCampaigns.body], mapOf("type" to "announcement", "campaignId" to id))
                }.getOrDefault(SendResult.FAILED) else null
                transaction {
                    if (result == SendResult.INVALID_TOKEN) {
                        if (r.partner) MerchantPushTokens.deleteWhere { (merchantId eq r.owner) and (token eq r.token) }
                        else PushTokens.deleteWhere { (userId eq r.owner) and (token eq r.token) }
                    }
                    PushCampaigns.update({ PushCampaigns.id eq id }) {
                        with(SqlExpressionBuilder) {
                            when (result) {
                                null -> it[skipped] = skipped + 1
                                SendResult.OK -> it[accepted] = accepted + 1
                                else -> it[failed] = failed + 1
                            }
                        }
                    }
                }
            }
            transaction { PushCampaigns.update({ PushCampaigns.id eq id }) { it[status] = PushCampaignStatus.COMPLETED; it[PushCampaigns.recipients] = "[]" } }
        } catch (_: Exception) {
            transaction { PushCampaigns.update({ PushCampaigns.id eq id }) { it[status] = PushCampaignStatus.INTERRUPTED; it[recipients] = "[]" } }
        }
    }
    private fun get(id: String) = dto(PushCampaigns.selectAll().where { PushCampaigns.id eq id }.single())
    private fun dto(r: ResultRow) = PushCampaignDto(r[PushCampaigns.id], r[PushCampaigns.title], r[PushCampaigns.body], r[PushCampaigns.audience], r[PushCampaigns.status], r[PushCampaigns.createdAt].toString(), r[PushCampaigns.devices], r[PushCampaigns.accepted], r[PushCampaigns.failed], r[PushCampaigns.skipped])
}
