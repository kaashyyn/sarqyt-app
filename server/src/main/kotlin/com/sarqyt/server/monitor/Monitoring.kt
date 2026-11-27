package com.sarqyt.server.monitor

import com.sarqyt.api.Api
import com.sarqyt.api.ApiError
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.SecurityKind
import com.sarqyt.server.security.RateLimiter
import com.sarqyt.server.security.clientIp
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.hooks.ResponseSent
import io.ktor.server.application.install
import io.ktor.server.request.path
import io.ktor.server.request.httpMethod
import io.ktor.server.auth.principal
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.response.respond
import io.ktor.util.AttributeKey
import io.ktor.util.cio.ChannelWriteException
import java.io.IOException
import java.nio.channels.ClosedChannelException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Всё, что нужно панели для наблюдения за сервером. Один объект на процесс,
 * создаётся в `Application.module` и раздаётся сервисам.
 */
class Monitoring(
    /** Секретный сегмент адреса админки; прячется в путях журнала и метрик. */
    val secretSegment: String = "",
    val metrics: Metrics = Metrics(),
    val security: SecurityLog = SecurityLog(secretSegment),
    val blocklist: IpBlocklist = IpBlocklist(),
) {
    private val limiters = java.util.concurrent.CopyOnWriteArrayList<RateLimiter>()

    /**
     * Регистрация лимитера, который панель умеет сбрасывать.
     *
     * Кнопка «снять лимит» нужна ровно для одного случая: человек пять раз
     * ошибся кодом, заперт на десять минут и звонит в поддержку. Без реестра
     * пришлось бы тащить ссылки на лимитеры через четыре слоя.
     */
    fun register(limiter: RateLimiter): RateLimiter {
        limiters += limiter
        return limiter
    }

    fun resetLimits(key: String) = limiters.forEach { it.reset(key) }
}

private val START_TIME = AttributeKey<Long>("sq.request.start")
private val RECORDED = AttributeKey<AtomicBoolean>("sq.request.recorded")
private val DISCONNECTED = AttributeKey<Boolean>("sq.request.disconnected")

/** 499 is a local observation, never an HTTP response sent to a closed socket. */
internal val ApplicationCall.monitoringStatus: Int
    get() = if (attributes.getOrNull(DISCONNECTED) == true) 499 else response.status()?.value ?: 200

/**
 * Only a failed response write with evidence of a closed connection is expected.
 * File/database IO failures and other write failures must still raise a server alert.
 */
internal fun Throwable.isClientDisconnect(): Boolean =
    this is ChannelWriteException && generateSequence(cause) { it.cause }.take(10).any {
        it is ClosedChannelException ||
            (it is IOException && it.message?.substringAfterLast(": ")?.lowercase() in
                setOf("broken pipe", "connection reset", "connection reset by peer"))
    }

internal fun Monitoring.recordClientDisconnect(call: ApplicationCall) {
    call.attributes.put(DISCONNECTED, true)
    recordRequest(call)
}

private fun Monitoring.recordRequest(call: ApplicationCall) {
    val path = call.request.path()
    if (path == Api.HEALTH) return
    val started = call.attributes.getOrNull(START_TIME) ?: return
    // A failed write may reach both StatusPages and ResponseSent.
    if (call.attributes.getOrNull(RECORDED)?.compareAndSet(false, true) != true) return
    metrics.record(
        path = normalizePath(path, secretSegment),
        status = call.monitoringStatus,
        durationMs = (System.nanoTime() - started) / 1_000_000,
    )
}

/**
 * Подключает учёт запросов и блок-лист.
 *
 * Порядок важен: блок-лист стоит в фазе `Plugins`, то есть до роутинга и до
 * разбора тела. Забаненный адрес не должен доходить ни до базы, ни до JSON —
 * иначе бан экономит только логи, но не ресурсы.
 */
fun Application.installMonitoring(monitor: Monitoring) {

    intercept(ApplicationCallPipeline.Plugins) {
        val ip = call.clientIp()
        if (!monitor.blocklist.isBanned(ip)) return@intercept

        monitor.metrics.recordBlocked()
        monitor.security.record(SecurityKind.BANNED, ip, call.request.path(), "Запрос отбит блок-листом")
        call.respond(HttpStatusCode.Forbidden, ApiError(ErrorCode.FORBIDDEN, "Доступ закрыт"))
        finish()
    }

    install(
        createApplicationPlugin("RequestMetrics") {
            onCall { call ->
                call.attributes.put(START_TIME, System.nanoTime())
                call.attributes.put(RECORDED, AtomicBoolean(false))
            }

            on(ResponseSent) { call ->
                val path = call.request.path()
                // Проверка живости от докера ходит каждые несколько секунд
                // и в графике трафика перебивает собой всё остальное.
                if (path == Api.HEALTH) return@on

                val status = call.monitoringStatus
                val principal = call.principal<JWTPrincipal>()?.payload
                if (principal?.getClaim("typ")?.asString() == "admin" &&
                    call.request.httpMethod.value in setOf("POST", "PUT", "PATCH", "DELETE")) {
                    monitor.security.record(
                        "ADMIN_ACTION", call.clientIp(), path,
                        "actor=${principal.getClaim("admin_email").asString() ?: principal.subject} " +
                            "method=${call.request.httpMethod.value} status=$status",
                    )
                }
                monitor.recordRequest(call)
            }
        },
    )
}
