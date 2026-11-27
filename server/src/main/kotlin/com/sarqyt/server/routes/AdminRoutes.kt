package com.sarqyt.server.routes

import com.sarqyt.api.AdminApplicationsResponse
import com.sarqyt.api.AdminAuthResponse
import com.sarqyt.api.AdminLoginRequest
import com.sarqyt.api.AdminMfaMethod
import com.sarqyt.api.AdminReviewsResponse
import com.sarqyt.api.SupportReplyRequest
import com.sarqyt.api.SupportStatusRequest
import com.sarqyt.api.ReviewVisibilityRequest
import com.sarqyt.api.AdminMerchantsResponse
import com.sarqyt.api.CreateMerchantRequest
import com.sarqyt.api.ApproveApplicationRequest
import com.sarqyt.api.BanRequest
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.MerchantActiveRequest
import com.sarqyt.api.GeocodeRequest
import com.sarqyt.api.GeocodeResponse
import com.sarqyt.api.PendingPaymentsResponse
import com.sarqyt.api.MerchantOwnerEmailRequest
import com.sarqyt.api.MerchantOwnerPhoneRequest
import com.sarqyt.api.MerchantPayoutAccountRequest
import com.sarqyt.api.PayMerchantRequest
import com.sarqyt.api.PayoutBatchRequest
import com.sarqyt.api.PayoutStatusRequest
import com.sarqyt.api.MarkRefundedRequest
import com.sarqyt.api.OkResponse
import com.sarqyt.api.CreateReferralRequest
import com.sarqyt.api.ReferralActiveRequest
import com.sarqyt.api.ReferralsResponse
import com.sarqyt.api.RevokeRequest
import com.sarqyt.model.OrderStatus
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config
import com.sarqyt.server.monitor.Monitoring
import com.sarqyt.server.security.RateLimiter
import com.sarqyt.server.security.clientIp
import com.sarqyt.server.service.AdminService
import com.sarqyt.server.service.AuthService
import com.sarqyt.server.service.ContractService
import com.sarqyt.server.service.Geocoder
import com.sarqyt.server.service.OrderService
import com.sarqyt.server.service.ReferralService
import com.sarqyt.server.service.ComingSoonService
import com.sarqyt.api.ComingSoonUpsertRequest
import com.sarqyt.api.SocialNetwork
import com.sarqyt.api.SocialSnapshotRequest
import com.sarqyt.server.service.ReviewService
import com.sarqyt.server.service.SupportService
import com.sarqyt.server.service.TractionService
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.server.application.call
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.request.path
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import java.time.Duration

/**
 * Админ-панель.
 *
 * Живёт не на `/admin`, а на секретном сегменте из `ADMIN_PATH`: и сама
 * страница, и её API. По `/admin` круглосуточно ходят сканеры, по строке
 * из двенадцати случайных символов — никто. Пароль от этого не становится
 * менее нужным, просто до него почти никто не доходит.
 *
 * Пароль один на всю панель, поэтому лимит на попытки входа жёстче, чем
 * где-либо ещё: пять в час на адрес. Каждая неудача попадает в журнал
 * безопасности — и подбор виден в самой панели, на первом же экране.
 *
 * Если панель не настроена, роутов просто нет: не 401, а 404, как у
 * любого несуществующего пути.
 */
fun Route.adminRoutes(
    admin: AdminService,
    auth: AuthService,
    monitor: Monitoring,
    config: Config,
    orders: OrderService,
    geocoder: Geocoder,
    contracts: ContractService,
    reviews: ReviewService,
    referrals: ReferralService,
    comingSoon: ComingSoonService,
    support: SupportService,
    traction: TractionService,
    pushes: com.sarqyt.server.service.PushCampaignService,
    news: com.sarqyt.server.service.NewsService = com.sarqyt.server.service.NewsService(),
) {
    if (!config.adminEnabled) return

    val pushPreviews = monitor.register(RateLimiter(10, Duration.ofMinutes(1), "Слишком много предпросмотров, попробуйте через минуту"))
    val paths = config.adminPaths
    val loginByIp = monitor.register(
        RateLimiter(5, Duration.ofHours(1), "Слишком много попыток входа, попробуйте позже"),
    )

    /**
     * «Этот адрес — панель?»
     *
     * Сайт открыт по неизвестному пути и должен решить, показывать вход
     * в панель или витрину. Ответ ничего не выдаёт: чтобы его получить,
     * секретный сегмент уже надо знать, а без пароля он бесполезен.
     */
    get(paths.ping) { call.respond(OkResponse()) }

    post(paths.login) {
        val body = call.receive<AdminLoginRequest>()
        val ip = call.clientIp()
        loginByIp.check(ip)

        // В журнал попытка попадает сама: StatusPages видит 401 на этом пути
        // и пишет событие ADMIN_LOGIN. Второй записи здесь быть не должно —
        // иначе один подбор выглядит в панели как два.
        if (!auth.checkAdminPassword(body.password)) {
            throw ApiException(401, ErrorCode.UNAUTHORIZED, "Неверный пароль")
        }

        if (config.adminTotpEnabled) {
            // Письма нет: код уже на телефоне. Пустой код — просто
            // «покажи поле», без побочных эффектов.
            if (body.code.isBlank()) {
                call.respond(AdminAuthResponse(mfaRequired = true, mfaMethod = AdminMfaMethod.TOTP))
                return@post
            }
            auth.verifyAdminTotp(body.code, ip)
        } else if (config.adminMfaEmail.isNotBlank()) {
            if (body.code.isBlank()) {
                auth.requestCode(config.adminMfaEmail, AuthService.CodePurpose.ADMIN)
                monitor.security.record("ADMIN_MFA_SENT", ip, call.request.path())
                call.respond(AdminAuthResponse(mfaRequired = true, mfaMethod = AdminMfaMethod.EMAIL))
                return@post
            }
            auth.consumeCode(config.adminMfaEmail, body.code, AuthService.CodePurpose.ADMIN, ip)
        }

        loginByIp.reset(ip)
        monitor.security.record("ADMIN_LOGIN_SUCCESS", ip, call.request.path())
        call.respond(AdminAuthResponse(token = auth.issueToken(
            ADMIN_SUBJECT, subjectType = "admin", adminMfa = config.adminMfaEnabled,
        )))
    }

    authenticate("admin") {

        post(paths.logout) {
            auth.revokeSessions("admin", ADMIN_SUBJECT)
            call.respond(OkResponse())
        }

        get(paths.pushes) { call.respond(pushes.list()) }
        post(paths.pushes) {
            pushPreviews.check(call.clientIp())
            call.respond(pushes.preview(call.receive<com.sarqyt.api.PushCampaignRequest>()))
        }
        post("${paths.pushes}/{id}/send") {
            call.respond(pushes.enqueue(call.parameters["id"] ?: ""))
        }

        get(paths.overview) { call.respond(admin.overview()) }

        // ── Трекшн ───────────────────────────────────────────
        //
        // Цифры соцсетей вводятся руками: у Instagram, TikTok и Threads
        // есть официальные API, но каждый требует бизнес-аккаунта,
        // приложения у платформы и ревью ради одного числа в сутки.

        get(paths.traction) { call.respond(traction.traction()) }

        post(paths.social) { call.respond(traction.saveSnapshot(call.receive<SocialSnapshotRequest>())) }

        delete(paths.socialSnapshot("{network}", "{date}")) {
            val network = socialNetwork(call.parameters["network"])
            traction.deleteSnapshot(network, call.parameters["date"].orEmpty())
            call.respond(OkResponse())
        }

        get(paths.reviews) { call.respond(AdminReviewsResponse(reviews.forModeration())) }
        // «Скоро в Sarqyt»: список правит тот, кто договаривается с заведением.
        get(paths.comingSoon) { call.respond(comingSoon.all()) }
        post(paths.comingSoon) { call.respond(comingSoon.upsert(call.receive<ComingSoonUpsertRequest>())) }
        delete("${paths.comingSoon}/{id}") {
            comingSoon.delete(call.parameters["id"].orEmpty()); call.respond(OkResponse())
        }
        // «Новости Sarqyt»: посты ленты на главной приложения.
        get(paths.news) { call.respond(news.all()) }
        post(paths.news) { call.respond(news.upsert(call.receive<com.sarqyt.api.NewsUpsertRequest>())) }
        delete("${paths.news}/{id}") {
            news.delete(call.parameters["id"].orEmpty()); call.respond(OkResponse())
        }
        patch(paths.reviewVisibility("{id}")) {
            val body = call.receive<ReviewVisibilityRequest>()
            call.respond(reviews.setHidden(call.parameters["id"].orEmpty(), body.hidden))
        }

        // ── Поддержка ────────────────────────────────────────

        // Очередь: ждущие ответа сверху. Открытая переписка сразу же
        // считается прочитанной — отдельной кнопки «прочитано» нет,
        // отвечает один человек и помечать что-то для себя ему незачем.
        get(paths.support) { call.respond(support.queue()) }

        get(paths.supportTicket("{id}")) {
            call.respond(support.ticket(call.parameters["id"].orEmpty()))
        }

        post(paths.supportReply("{id}")) {
            val body = call.receive<SupportReplyRequest>()
            call.respond(support.reply(call.parameters["id"].orEmpty(), body.text))
        }

        // Закрытие не запрещает человеку писать: следующим сообщением
        // переписка открывается снова. Это отметка для очереди, не дверь.
        patch(paths.supportStatus("{id}")) {
            val body = call.receive<SupportStatusRequest>()
            call.respond(support.setStatus(call.parameters["id"].orEmpty(), body.status))
        }

        // ── Безопасность ─────────────────────────────────────

        get(paths.security) { call.respond(admin.security()) }

        post(paths.bans) {
            val body = call.receive<BanRequest>()
            // Забанить адрес, с которого сейчас смотришь панель, — самый
            // быстрый способ потерять к ней доступ до следующего деплоя.
            if (body.ip.trim() == call.clientIp()) {
                throw ApiException(400, ErrorCode.VALIDATION, "Это адрес, с которого вы открыли панель")
            }
            call.respond(monitor.blocklist.ban(body.ip, body.reason, body.hours))
        }

        delete("${paths.bans}/{ip}") {
            val ip = call.parameters["ip"].orEmpty()
            monitor.blocklist.remove(ip)
            call.respond(OkResponse())
        }

        post(paths.limitsReset) {
            val body = call.receive<BanRequest>()
            // Сброс лимитера — обратное бану действие: человек ошибся кодом
            // пять раз и заперт на десять минут, а он звонит в поддержку.
            monitor.resetLimits(body.ip.trim())
            call.respond(OkResponse())
        }

        post(paths.revoke) {
            val body = call.receive<RevokeRequest>()
            if (body.type !in setOf("user", "merchant")) {
                throw ApiException(400, ErrorCode.VALIDATION, "type должен быть user или merchant")
            }
            auth.revokeSessions(body.type, body.id)
            call.respond(OkResponse())
        }

        // ── Заказы ───────────────────────────────────────────

        get(paths.orders) {
            val q = call.request.queryParameters
            val status = q["status"]?.takeIf { it.isNotBlank() }?.let { raw ->
                runCatching { OrderStatus.valueOf(raw.uppercase()) }.getOrElse {
                    throw ApiException(400, ErrorCode.VALIDATION, "Неизвестный статус заказа")
                }
            }
            call.respond(
                admin.orders(
                    status = status,
                    query = q["q"],
                    limit = q["limit"]?.toIntOrNull()?.coerceIn(1, MAX_ORDERS) ?: DEFAULT_ORDERS,
                ),
            )
        }

        // ── Покупатели ───────────────────────────────────────

        get(paths.users) {
            val q = call.request.queryParameters
            call.respond(
                admin.users(
                    query = q["q"],
                    limit = q["limit"]?.toIntOrNull()?.coerceIn(1, MAX_USERS) ?: DEFAULT_USERS,
                ),
            )
        }

        // ── Ссылки блогеров ──────────────────────────────────

        get(paths.referrals) { call.respond(ReferralsResponse(referrals.list())) }

        post(paths.referrals) {
            val body = call.receive<CreateReferralRequest>()
            call.respond(referrals.create(body))
        }

        /**
         * Выключить ссылку, а не удалить её.
         *
         * Удаление кода вместе с ним стёрло бы и то, что по нему уже
         * пришло: сотрудничество кончилось, а сто приведённых покупателей
         * остались, и в отчёте они должны быть видны и через год.
         */
        patch(paths.referralActive("{code}")) {
            val body = call.receive<ReferralActiveRequest>()
            call.respond(referrals.setActive(call.parameters["code"].orEmpty(), body.active))
        }

        patch("${paths.orders}/{id}/cancel") {
            val id = call.parameters["id"].orEmpty()
            call.respond(admin.cancelOrder(id))
        }

        /**
         * Точка на карте по адресу из заявки.
         *
         * Отдельным запросом, а не внутри одобрения: человек должен
         * увидеть, что нашёл геокодер, до того как заведение появится
         * на витрине. Промах здесь стоит покупателю поездки не туда.
         */
        post(paths.geocode) {
            val body = call.receive<GeocodeRequest>()
            val place = geocoder.find(body.city, body.address)
            call.respond(
                if (place == null) {
                    GeocodeResponse(found = false)
                } else {
                    GeocodeResponse(
                        found = true,
                        lat = place.lat,
                        lng = place.lng,
                        displayName = place.displayName,
                    )
                },
            )
        }

        // ── Оплаты, ждущие подтверждения ─────────────────────
        //
        // Живут только в ручном режиме: счёт выставляется из Kaspi Pay
        // руками, и о состоявшейся оплате серверу сообщает человек.

        get(paths.payments) {
            call.respond(PendingPaymentsResponse(admin.pendingPayments(orders.paymentTtlMinutes)))
        }

        post("${paths.payments}/{id}/confirm") {
            val id = call.parameters["id"].orEmpty()
            // Сумму не передаём: её никто не вводит руками, а значит
            // и ошибиться в ней нельзя — сверять сервер будет сам с собой.
            call.respond(orders.confirmPayment(id, kaspiId = "manual"))
        }

        post("${paths.payments}/{id}/cancel") {
            val id = call.parameters["id"].orEmpty()
            orders.failPayment(id)
            call.respond(OkResponse())
        }

        // ── Переводы заведениям ──────────────────────────────
        //
        // Покупатель платит нам целиком, поэтому долю заведения отправляем
        // мы. Сервер сам денег не двигает: перевод делается в Kaspi руками,
        // а здесь ставится отметка, что он сделан.

        get(paths.payouts) { call.respond(admin.payoutQueue()) }

        post("${paths.payouts}/{id}/pay") {
            val id = call.parameters["id"].orEmpty()
            val body = runCatching { call.receive<PayMerchantRequest>() }.getOrElse { PayMerchantRequest() }
            call.respond(admin.payMerchant(id, body.note))
        }

        // Перевод по одному заказу: и свежая оплата, и давний заказ,
        // за который заведению уже заплатили мимо системы.
        post("${paths.payouts}/order/{orderId}/pay") {
            call.respond(admin.payOrder(call.parameters["orderId"].orEmpty()))
        }

        // Реестр на всех сразу: переводы собираются здесь, а уходят
        // файлом ниже — двумя запросами, потому что между «посчитали»
        // и «загрузили в банк» человек может передумать, а суммы
        // передумать уже не должны.
        post(paths.payoutBatch) {
            val body = runCatching { call.receive<PayoutBatchRequest>() }.getOrElse { PayoutBatchRequest() }
            call.respond(admin.payBatch(body.note))
        }

        get("${paths.payouts}/batch/{batchId}/registry.csv") {
            val batchId = call.parameters["batchId"].orEmpty()
            val csv = admin.payoutRegistry(batchId)
            // Имя файла с номером реестра: в загрузках банка их за месяц
            // накапливается три десятка, и выбирать среди «registry.csv»
            // приходится наугад.
            call.response.header(
                HttpHeaders.ContentDisposition,
                ContentDisposition.Attachment
                    .withParameter(ContentDisposition.Parameters.FileName, "sarqyt-$batchId.csv")
                    .toString(),
            )
            call.respondText(csv, ContentType.Text.CSV)
        }

        patch("${paths.payouts}/{id}/status") {
            val id = call.parameters["id"].orEmpty()
            val body = call.receive<PayoutStatusRequest>()
            call.respond(admin.setPayoutStatus(id, body.status, body.note))
        }

        // ── Возвраты покупателям ─────────────────────────────
        //
        // Те же данные, что и в Telegram-боте: бот — пульт с телефона,
        // а не отдельный источник правды.

        get(paths.refunds) { call.respond(admin.refundQueue()) }

        post("${paths.refunds}/{id}/done") {
            val id = call.parameters["id"].orEmpty()
            val body = runCatching { call.receive<MarkRefundedRequest>() }.getOrElse { MarkRefundedRequest() }
            call.respond(admin.markRefunded(id, body.note))
        }

        // ── Заведения ────────────────────────────────────────

        get(paths.merchants) { call.respond(AdminMerchantsResponse(admin.merchants())) }

        // Заведение, заведённое руками: договорились раньше, чем оно
        // дошло до формы на сайте.
        post(paths.merchants) {
            call.respond(admin.createMerchant(call.receive<CreateMerchantRequest>()))
        }

        // Только для заведений без заказов: см. AdminService.deleteMerchant.
        delete("${paths.merchants}/{id}") {
            val id = call.parameters["id"].orEmpty()
            admin.deleteMerchant(id)
            call.respond(OkResponse())
        }

        patch("${paths.merchants}/{id}/active") {
            val id = call.parameters["id"].orEmpty()
            val body = call.receive<MerchantActiveRequest>()
            admin.setMerchantActive(id, body.active)
            call.respond(OkResponse())
        }

        patch("${paths.merchants}/{id}/owner-phone") {
            val id = call.parameters["id"].orEmpty()
            val body = call.receive<MerchantOwnerPhoneRequest>()
            admin.setMerchantOwnerPhone(id, body.phone)
            call.respond(OkResponse())
        }

        get("${paths.merchants}/{id}/contract") {
            val id = call.parameters["id"].orEmpty()
            call.respond(contracts.contract(id) ?: OkResponse(false))
        }

        get("${paths.merchants}/{id}/contract/document") {
            val (number, bytes) = contracts.document(call.parameters["id"].orEmpty())
            call.respondAdminContractFile(number, "pdf", "application/pdf", bytes)
        }

        get("${paths.merchants}/{id}/contract/signature") {
            val (number, bytes) = contracts.signature(call.parameters["id"].orEmpty())
            call.respondAdminContractFile(number, "p7s", "application/pkcs7-signature", bytes)
        }

        // Собрать договор заведению руками. Обычно он появляется сам,
        // как только у заведения есть БИН и счёт; кнопка нужна там, где
        // реквизиты правили после и договор нужно выпустить заново.
        post("${paths.merchants}/{id}/contract") {
            val id = call.parameters["id"].orEmpty()
            call.respond(contracts.prepare(id))
        }

        patch("${paths.merchants}/{id}/payout-account") {
            val id = call.parameters["id"].orEmpty()
            val body = call.receive<MerchantPayoutAccountRequest>()
            admin.setMerchantPayoutAccount(id, body.account)
            call.respond(OkResponse())
        }

        patch("${paths.merchants}/{id}/owner-email") {
            val id = call.parameters["id"].orEmpty()
            val body = call.receive<MerchantOwnerEmailRequest>()
            admin.setMerchantOwnerEmail(id, body.email)
            call.respond(OkResponse())
        }

        post("${paths.merchants}/{id}/code") {
            val id = call.parameters["id"].orEmpty()
            call.respond(admin.reissueMerchantCode(id))
        }

        // ── Заявки на подключение ────────────────────────────

        get(paths.applications) { call.respond(AdminApplicationsResponse(admin.applications())) }

        post("${paths.applications}/{id}/approve") {
            val id = call.parameters["id"].orEmpty()
            val body = call.receive<ApproveApplicationRequest>()
            call.respond(admin.approveApplication(id, body))
        }

        post("${paths.applications}/{id}/reject") {
            val id = call.parameters["id"].orEmpty()
            admin.rejectApplication(id)
            call.respond(OkResponse())
        }

        delete("${paths.listings}/{id}") {
            val id = call.parameters["id"]?.toLongOrNull()
                ?: throw ApiException(400, ErrorCode.VALIDATION, "Некорректный идентификатор")
            admin.withdrawListing(id)
            call.respond(OkResponse())
        }
    }
}

private suspend fun io.ktor.server.application.ApplicationCall.respondAdminContractFile(
    number: String, extension: String, mime: String, bytes: ByteArray,
) {
    response.header(HttpHeaders.CacheControl, "private, no-store")
    response.header(HttpHeaders.ContentDisposition, ContentDisposition.Attachment
        .withParameter(ContentDisposition.Parameters.FileName, "$number.$extension").toString())
    respondBytes(bytes, ContentType.parse(mime))
}

/**
 * Субъект админского токена. Пароль один, аккаунтов нет — но `sub` в JWT
 * должен быть заполнен, иначе токен не пройдёт собственную же проверку.
 */
const val ADMIN_SUBJECT = "admin"

private const val DEFAULT_ORDERS = 100
private const val MAX_ORDERS = 500

/** Столько же, сколько заказов: экран один и тот же по смыслу. */
private const val DEFAULT_USERS = 100
private const val MAX_USERS = 500

/** Сеть из адреса. Неизвестное имя — 400, а не 404: путь-то существует. */
private fun socialNetwork(raw: String?): SocialNetwork =
    SocialNetwork.entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
        ?: throw ApiException(400, "BAD_REQUEST", "Неизвестная соцсеть")
