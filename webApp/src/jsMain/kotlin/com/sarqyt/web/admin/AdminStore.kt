package com.sarqyt.web.admin

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sarqyt.api.AdminApplicationDto
import com.sarqyt.api.CreateMerchantRequest
import com.sarqyt.api.AdminComingSoonItem
import com.sarqyt.api.AdminNewsItem
import com.sarqyt.api.NewsUpsertRequest
import com.sarqyt.api.ComingSoonUpsertRequest
import com.sarqyt.api.GeocodeResponse
import com.sarqyt.api.AdminMerchantDto
import com.sarqyt.api.AdminUserDto
import com.sarqyt.api.AdminOrderDto
import com.sarqyt.api.AdminOverview
import com.sarqyt.api.SocialNetwork
import com.sarqyt.api.SocialSnapshotRequest
import com.sarqyt.api.TractionResponse
import com.sarqyt.api.AdminPayoutsResponse
import com.sarqyt.api.ApproveApplicationRequest
import com.sarqyt.api.AdminMfaMethod
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.PayoutAccountDto
import com.sarqyt.api.PayoutStatus
import com.sarqyt.api.CreateReferralRequest
import com.sarqyt.api.PendingPaymentDto
import com.sarqyt.api.ReferralDto
import com.sarqyt.web.tenge
import com.sarqyt.api.AdminSupportTicketDto
import com.sarqyt.api.SecuritySnapshot
import com.sarqyt.api.SupportThreadResponse
import com.sarqyt.api.SupportTicketStatus
import com.sarqyt.model.OrderStatus
import com.sarqyt.model.Review
import com.sarqyt.web.i18n.apiErrorText
import com.sarqyt.web.i18n.t
import com.sarqyt.web.net.WebApi
import com.sarqyt.web.net.WebApiException
import com.sarqyt.web.partner.downloadBytes
import kotlinx.browser.sessionStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.js.Date
import org.w3c.dom.get
import org.w3c.dom.set

private const val K_TOKEN = "sq.admin.token"

/**
 * Состояние админ-панели.
 *
 * Токен живёт в sessionStorage: панель открывают с личного ноутбука и
 * с телефона, и сессия должна умирать вместе со вкладкой, а не оставаться
 * в браузере до следующего года.
 *
 * Обзор и безопасность подтягиваются по таймеру, заказы и заведения —
 * по запросу: первое отвечает на вопрос «всё ли живо», второе смотрят
 * осознанно, и дёргать базу каждые пятнадцать секунд ради этого незачем.
 */
class AdminStore(private val api: WebApi, private val scope: CoroutineScope) {

    var pushes by mutableStateOf<com.sarqyt.api.PushCampaignsResponse?>(null)
        private set
    var pushPreview by mutableStateOf<com.sarqyt.api.PushCampaignDto?>(null)
        private set
    var pushBusy by mutableStateOf(false)
        private set
    fun loadPushes() { scope.launch { runCatching { api.adminPushes() }.onSuccess { pushes = it }.onFailure { failed(it) } } }
    fun clearPushPreview() { pushPreview = null }
    fun previewPush(request: com.sarqyt.api.PushCampaignRequest) {
        if (pushBusy) return
        pushBusy = true
        scope.launch {
            runCatching { api.adminPreviewPush(request) }.onSuccess { pushPreview = it; loadPushes() }.onFailure { failed(it) }
            pushBusy = false
        }
    }
    fun sendPush(id: String) {
        if (pushBusy) return
        pushBusy = true
        scope.launch {
            runCatching { api.adminSendPush(id) }.onSuccess { pushPreview = null; loadPushes() }.onFailure { failed(it) }
            pushBusy = false
        }
    }

    var overview by mutableStateOf<AdminOverview?>(null)
        private set
    var security by mutableStateOf<SecuritySnapshot?>(null)
        private set

    /**
     * Трекшн: рост за всё время плюс цифры соцсетей.
     *
     * По запросу, а не по таймеру: считается по всей истории заказов
     * и людей, а меняется на глазах разве что в день запуска.
     */
    var traction by mutableStateOf<TractionResponse?>(null)
        private set
    var socialSaving by mutableStateOf(false)
        private set
    var orders by mutableStateOf<List<AdminOrderDto>>(emptyList())
        private set
    var ordersTotal by mutableStateOf(0)
        private set
    var merchants by mutableStateOf<List<AdminMerchantDto>>(emptyList())
        private set
    var reviews by mutableStateOf<List<Review>>(emptyList())
        private set

    /**
     * Покупатели. Отдельно от [overview]: там два числа для сводки,
     * здесь конкретные люди, которых ищет поддержка.
     */
    var users by mutableStateOf<List<AdminUserDto>>(emptyList())
        private set
    var usersTotal by mutableStateOf(0)
        private set
    var usersOnline by mutableStateOf(0)
        private set
    var userQuery by mutableStateOf("")
        private set
    /**
     * Оплаты, ждущие подтверждения. Обновляются по таймеру вместе с обзором:
     * человек держит эту вкладку открытой, пока выставляет счета, и новый
     * заказ должен появляться сам, а не по кнопке «обновить».
     */
    var payments by mutableStateOf<List<PendingPaymentDto>>(emptyList())
        private set
    var applications by mutableStateOf<List<AdminApplicationDto>>(emptyList())
        private set
    /** «Скоро в Sarqyt»: обещания, включая скрытые от покупателей. */
    var comingSoon by mutableStateOf<List<AdminComingSoonItem>>(emptyList())
    var news by mutableStateOf<List<AdminNewsItem>>(emptyList())
        private set

    /**
     * Очередь поддержки. Обновляется вместе с обзором: человек держит
     * панель открытой, и новое сообщение должно появляться само —
     * ждать ответа в чате тяжелее, чем в почте.
     */
    var supportTickets by mutableStateOf<List<AdminSupportTicketDto>>(emptyList())
        private set
    var supportAwaiting by mutableStateOf(0)
        private set

    /** Открытая переписка. null — список ещё ни разу не открывали. */
    var supportThread by mutableStateOf<SupportThreadResponse?>(null)
        private set
    var supportTicketId by mutableStateOf<String?>(null)
        private set
    var supportSending by mutableStateOf(false)
        private set

    /**
     * Ссылки блогеров вместе с тем, что они принесли.
     *
     * По запросу, а не по таймеру: цифры здесь меняются по нескольку раз
     * в день, а не в минуту, и держать их в общем цикле обновления
     * означало бы гонять три выборки каждые пятнадцать секунд впустую.
     */
    var referrals by mutableStateOf<List<ReferralDto>>(emptyList())
        private set

    /**
     * Кому и сколько мы должны прямо сейчас. Отдельно от [payments]:
     * там деньги идут к нам от покупателя, здесь — от нас заведению,
     * и путать эти два экрана нельзя ни на копейку.
     */
    var payoutQueue by mutableStateOf<AdminPayoutsResponse?>(null)
        private set

    var authorized by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var loginError by mutableStateOf<String?>(null)
        private set
    var mfaRequired by mutableStateOf(false)
        private set
    /** Код из аутентификатора, а не из письма: другая подпись и нечего «отправлять снова». */
    var mfaTotp by mutableStateOf(false)
        private set
    /** Связь с сервером потеряна — показывается полосой, панель не очищается. */
    var offline by mutableStateOf(false)
        private set
    var updatedAt by mutableStateOf<String?>(null)
        private set
    var toast by mutableStateOf<String?>(null)

    /**
     * Тост с новым кодом кабинета висит дольше остальных — его надо успеть
     * списать. Раньше это опознавалось по подстроке «Код для» в самом тексте;
     * с переводом такая проверка тихо перестала бы срабатывать на двух
     * языках из трёх, поэтому теперь это отдельный признак.
     */
    var codeToast by mutableStateOf(false)
        private set

    /** Фильтры вкладки «Заказы»: в сторе, чтобы переживать переключение вкладок. */
    var orderStatus by mutableStateOf<OrderStatus?>(null)
        private set
    var orderQuery by mutableStateOf("")
        private set

    init {
        sessionStorage[K_TOKEN]?.takeIf { it.isNotBlank() }?.let { saved ->
            api.setToken(saved)
            authorized = true
            refresh()
        }
    }

    // ── Вход ─────────────────────────────────────────────────

    fun login(password: String, code: String = "") {
        if (password.isBlank() || loading) return
        scope.launch {
            loading = true
            loginError = null
            runCatching { api.adminLogin(password, code) }
                .onSuccess { auth ->
                    if (auth.mfaRequired) {
                        mfaRequired = true
                        mfaTotp = auth.mfaMethod == AdminMfaMethod.TOTP
                        return@onSuccess
                    }
                    if (auth.token.isBlank()) {
                        loginError = t("Вход не подтверждён", "Кіру расталмады", "Sign-in was not verified")
                        return@onSuccess
                    }
                    mfaRequired = false
                    api.setToken(auth.token)
                    sessionStorage[K_TOKEN] = auth.token
                    authorized = true
                    refresh()
                }
                .onFailure { e ->
                    loginError = when (e) {
                        is WebApiException -> apiErrorText(e.code, e.message)
                        else -> t(
                            "Сервер недоступен. Проверьте, что бэкенд запущен.",
                            "Сервер қолжетімсіз. Бэкенд іске қосылғанын тексеріңіз.",
                            "The server is unreachable. Check that the backend is running.",
                        )
                    }
                }
            loading = false
        }
    }

    fun logout() {
        scope.launch { runCatching { api.adminLogout() } }
        api.setToken(null)
        sessionStorage.removeItem(K_TOKEN)
        authorized = false
        overview = null
        security = null
        orders = emptyList()
        merchants = emptyList()
        reviews = emptyList()
        payments = emptyList()
        applications = emptyList()
        supportTickets = emptyList()
        supportThread = null
        supportTicketId = null
    }

    // ── Данные ───────────────────────────────────────────────

    /** Обзор и безопасность — то, что обновляется само. */
    fun refresh(silent: Boolean = false) {
        scope.launch {
            if (!silent) loading = true
            val ok = runCatching { api.adminOverview() }
                .onSuccess { overview = it }
                .onFailure { failed(it) }
                .isSuccess

            if (ok) {
                offline = false
                updatedAt = Date().toLocaleTimeString()
                runCatching { api.adminSecurity() }.onSuccess { security = it }
                // Очередь оплат тянем вместе с обзором, а не только при
                // заходе на вкладку: счётчик ожидающих виден с любой
                // страницы, и человек не должен узнавать о новом заказе,
                // случайно заглянув в раздел.
                runCatching { api.adminPendingPayments() }.onSuccess { payments = it.payments }
                // Очередь поддержки — по той же причине, что и оплаты:
                // счётчик ждущих ответа виден с любой вкладки.
                runCatching { api.adminSupportQueue() }
                    .onSuccess { supportTickets = it.tickets; supportAwaiting = it.awaiting }
                // Открытая переписка — тоже: ответ покупателя должен
                // появиться на экране сам, пока разговор идёт.
                supportTicketId?.let { id ->
                    runCatching { api.adminSupportTicket(id) }.onSuccess { supportThread = it }
                }
            }
            loading = false
        }
    }

    fun loadOrders() {
        scope.launch {
            runCatching { api.adminOrders(orderStatus, orderQuery) }
                .onSuccess {
                    orders = it.orders
                    ordersTotal = it.total
                }
                .onFailure { failed(it) }
        }
    }

    // ── «Скоро в Sarqyt» ─────────────────────────────────────

    fun loadTraction() {
        scope.launch {
            runCatching { api.adminTraction() }.onSuccess { traction = it }.onFailure { failed(it) }
        }
    }

    /**
     * Замер соцсети. Перечитываем трекшн целиком, а не подменяем строку:
     * от нового замера меняются и стрелка роста, и график, и подпись
     * «замер за вчера» — собрать это на клиенте значило бы повторить
     * половину сервера.
     */
    fun saveSocial(request: SocialSnapshotRequest, onDone: () -> Unit = {}) {
        if (socialSaving) return
        socialSaving = true
        scope.launch {
            runCatching { api.adminSaveSocial(request) }
                .onSuccess {
                    loadTraction()
                    toast = t("Замер сохранён", "Өлшем сақталды", "Snapshot saved")
                    onDone()
                }
                .onFailure { failed(it) }
            socialSaving = false
        }
    }

    fun deleteSocial(network: SocialNetwork, date: String) {
        scope.launch {
            runCatching { api.adminDeleteSocial(network, date) }
                .onSuccess { loadTraction() }
                .onFailure { failed(it) }
        }
    }

    fun loadComingSoon() {
        scope.launch {
            runCatching { api.adminComingSoon() }.onSuccess { comingSoon = it.items }.onFailure { failed(it) }
        }
    }

    var comingSoonSaving by mutableStateOf(false)
        private set

    fun saveComingSoon(request: ComingSoonUpsertRequest, onDone: () -> Unit = {}) {
        if (comingSoonSaving) return
        comingSoonSaving = true
        scope.launch {
            runCatching { api.adminSaveComingSoon(request) }
                .onSuccess {
                    loadComingSoon()
                    toast = t("Сохранено", "Сақталды", "Saved")
                    onDone()
                }
                .onFailure { failed(it) }
            comingSoonSaving = false
        }
    }

    fun deleteComingSoon(id: String) {
        scope.launch {
            runCatching { api.adminDeleteComingSoon(id) }.onSuccess { loadComingSoon() }.onFailure { failed(it) }
        }
    }

    fun loadNews() {
        scope.launch {
            runCatching { api.adminNews() }.onSuccess { news = it.items }.onFailure { failed(it) }
        }
    }

    var newsSaving by mutableStateOf(false)
        private set

    fun saveNews(request: NewsUpsertRequest, onDone: () -> Unit = {}) {
        if (newsSaving) return
        newsSaving = true
        scope.launch {
            runCatching { api.adminSaveNews(request) }
                .onSuccess {
                    loadNews()
                    toast = t("Сохранено", "Сақталды", "Saved")
                    onDone()
                }
                .onFailure { failed(it) }
            newsSaving = false
        }
    }

    fun deleteNews(id: String) {
        scope.launch {
            runCatching { api.adminDeleteNews(id) }.onSuccess { loadNews() }.onFailure { failed(it) }
        }
    }

    fun loadPayments() {
        scope.launch {
            runCatching { api.adminPendingPayments() }
                .onSuccess { payments = it.payments }
                .onFailure { failed(it) }
        }
    }

    /**
     * «Деньги пришли». Список перечитывается сразу: подтверждённый платёж
     * должен исчезнуть из очереди, иначе счёт выставят второй раз.
     */
    fun confirmPayment(paymentId: String) = act(
        t("Оплата подтверждена, заказ создан", "Төлем расталды, тапсырыс құрылды", "Payment confirmed, order created"),
    ) {
        api.adminConfirmPayment(paymentId)
        loadPayments()
    }

    fun cancelPayment(paymentId: String) = act(
        t("Платёж отменён, бокс вернулся", "Төлем жойылды, бокс қайтарылды", "Payment cancelled, box returned"),
    ) {
        api.adminCancelPayment(paymentId)
        loadPayments()
    }

    // ── Переводы заведениям ──────────────────────────────────

    fun loadPayouts() {
        scope.launch {
            runCatching { api.adminPayouts() }
                .onSuccess { payoutQueue = it }
                .onFailure { failed(it) }
        }
    }

    /**
     * «Перечислил». Нажимается после перевода в Kaspi, а не вместо него.
     *
     * В тосте — сумма из ответа сервера, а не та, что была на карточке:
     * они расходятся, когда бокс закрылся, пока экран был открыт, и
     * заведение недосчиталось бы разницы молча.
     */
    /** «Перевёл» по одному заказу — как кнопка под оплатой в Telegram. */
    fun payOrder(orderId: String) {
        scope.launch {
            runCatching { api.adminPayOrder(orderId) }
                .onSuccess { payout ->
                    codeToast = false
                    toast = t(
                        "Отмечено: ${payout.amount.tenge()} по заказу $orderId",
                        "Белгіленді: $orderId тапсырысы бойынша ${payout.amount.tenge()}",
                        "Recorded: ${payout.amount.tenge()} for order $orderId",
                    )
                    loadPayouts()
                }
                .onFailure { toast = it.userMessage() }
        }
    }

    fun payMerchant(merchantId: String, note: String = "") {
        scope.launch {
            runCatching { api.adminPayMerchant(merchantId, note) }
                .onSuccess { payout ->
                    codeToast = false
                    toast = t(
                        "Отмечено: ${payout.amount.tenge()} за ${payout.orders} заказов",
                        "Белгіленді: ${payout.orders} тапсырыс үшін ${payout.amount.tenge()}",
                        "Recorded: ${payout.amount.tenge()} for ${payout.orders} orders",
                    )
                    loadPayouts()
                }
                .onFailure { toast = it.userMessage() }
        }
    }

    /**
     * Собрать реестр на всех сразу и сразу же отдать файл.
     *
     * Два шага у сервера, один у человека: сборка и скачивание идут
     * подряд, потому что реестр, который собрали и не загрузили в банк,
     * держит чужие заказы закрытыми и никому не помогает. Если файл не
     * скачался — номер реестра остаётся в тосте, и его забирают кнопкой
     * у строки истории.
     */
    fun payAll(note: String = "") {
        scope.launch {
            runCatching { api.adminPayBatch(note) }
                .onSuccess { batch ->
                    codeToast = false
                    downloadRegistry(batch.batchId)
                    val skipped = batch.skipped
                    toast = buildString {
                        append(
                            t(
                                "Реестр ${batch.batchId}: ${batch.total.tenge()} на ${batch.payouts.size} заведений",
                                "${batch.batchId} тізілімі: ${batch.payouts.size} мекемеге ${batch.total.tenge()}",
                                "Registry ${batch.batchId}: ${batch.total.tenge()} to ${batch.payouts.size} venues",
                            ),
                        )
                        // Пропущенных называем поимённо: это не сводка,
                        // а список тех, кому сегодня не придёт.
                        if (skipped.isNotEmpty()) {
                            append(
                                t(
                                    ". Без реквизитов: ",
                                    ". Деректемелерсіз: ",
                                    ". No details: ",
                                ),
                            )
                            append(skipped.joinToString(", ") { it.name })
                        }
                    }
                    loadPayouts()
                }
                .onFailure { toast = it.userMessage() }
        }
    }

    /** Забрать файл реестра ещё раз: банк его не принял, браузер потерял. */
    fun downloadRegistry(batchId: String) {
        scope.launch {
            runCatching { api.adminPayoutRegistry(batchId) }
                .onSuccess { downloadBytes(it, "sarqyt-$batchId.csv", "text/csv") }
                .onFailure { toast = it.userMessage() }
        }
    }

    /**
     * Перевод переехал: отдан банку, сошёлся с выпиской, вернулся.
     *
     * Возврат — единственная кнопка здесь, которая двигает деньги
     * обратно: заказы возвращаются в очередь и уедут следующим реестром.
     */
    fun setPayoutStatus(payoutId: String, status: PayoutStatus, note: String = "") {
        scope.launch {
            runCatching { api.adminSetPayoutStatus(payoutId, status, note) }
                .onSuccess {
                    codeToast = false
                    toast = when (status) {
                        PayoutStatus.SENT -> t("Реестр отдан банку", "Тізілім банкке берілді", "Registry handed to the bank")
                        PayoutStatus.SETTLED -> t("Сошлось с выпиской", "Үзіндімен сәйкес келді", "Matched the statement")
                        PayoutStatus.RETURNED -> t(
                            "Возврат: заказы вернулись в очередь",
                            "Қайтарым: тапсырыстар кезекке оралды",
                            "Returned: the orders are back in the queue",
                        )
                        PayoutStatus.PENDING -> t("Перевод в реестре", "Аударым тізілімде", "Payout is in the registry")
                    }
                    loadPayouts()
                }
                .onFailure { toast = it.userMessage() }
        }
    }

    /**
     * Собрать договор заведению руками.
     *
     * Обычно он появляется сам, как только заведение указало БИН и счёт.
     * Отказ здесь означает ровно это: реквизитов ещё нет, и договор не из
     * чего составить.
     */
    fun prepareContract(merchant: AdminMerchantDto) = act(
        t("Договор подготовлен", "Шарт дайындалды", "Contract prepared"),
    ) {
        api.adminPrepareContract(merchant.id)
        loadMerchants()
    }

    var contractDownloads by mutableStateOf<Set<String>>(emptySet())
        private set

    fun downloadContract(merchant: AdminMerchantDto, signature: Boolean = false) {
        val token = sessionStorage[K_TOKEN]?.takeIf { authorized && it.isNotBlank() } ?: return
        if (merchant.contract == null || merchant.id in contractDownloads) return
        contractDownloads = contractDownloads + merchant.id
        scope.launch {
            try {
                val (filename, bytes) = api.adminContractFile(merchant.id, signature)
                if (authorized && sessionStorage[K_TOKEN] == token) {
                    downloadBytes(bytes, filename, if (signature) "application/pkcs7-signature" else "application/pdf")
                }
            } catch (e: Exception) {
                if (authorized && sessionStorage[K_TOKEN] == token) failed(e)
            } finally { contractDownloads = contractDownloads - merchant.id }
        }
    }

    fun setPayoutAccount(merchantId: String, account: PayoutAccountDto) = act(
        t("Реквизиты сохранены", "Деректемелер сақталды", "Payout details saved"),
    ) {
        api.adminSetPayoutAccount(merchantId, account)
        // Реквизиты правятся с двух экранов, а показываются на обоих:
        // обновляем оба, иначе соседняя вкладка останется со старыми.
        loadPayouts()
        loadMerchants()
    }

    fun loadMerchants() {
        scope.launch {
            runCatching { api.adminMerchants() }
                .onSuccess { merchants = it.merchants }
                .onFailure { failed(it) }
        }
    }

    fun loadUsers() {
        scope.launch {
            runCatching { api.adminUsers(userQuery) }
                .onSuccess {
                    users = it.users
                    usersTotal = it.total
                    usersOnline = it.online
                }
                .onFailure { failed(it) }
        }
    }

    fun setUserQuery(value: String) {
        userQuery = value
        loadUsers()
    }

    fun setOrderStatus(status: OrderStatus?) {
        orderStatus = status
        loadOrders()
    }

    fun setOrderQuery(value: String) {
        orderQuery = value
        loadOrders()
    }

    fun loadReviews() = scope.launch {
        runCatching { api.adminReviews() }
            .onSuccess { reviews = it.reviews }
            .onFailure { failed(it) }
    }

    fun setReviewHidden(review: Review, hidden: Boolean) = act(
        if (hidden) t("Отзыв скрыт", "Пікір жасырылды", "Review hidden")
        else t("Отзыв опубликован", "Пікір жарияланды", "Review published"),
    ) {
        api.adminSetReviewHidden(review.id, hidden)
        loadReviews()
    }

    // ── Действия ─────────────────────────────────────────────

    fun cancelOrder(id: String) = act(
        t(
            "Заказ $id отменён, деньги к возврату",
            "$id тапсырысы жойылды, ақша қайтарылады",
            "Order $id cancelled, refund pending",
        ),
    ) {
        api.adminCancelOrder(id)
        loadOrders()
    }

    fun setMerchantActive(merchant: AdminMerchantDto, active: Boolean) = act(
        if (active) t(
            "«${merchant.name}» снова на витрине",
            "«${merchant.name}» витринаға қайта шықты",
            "“${merchant.name}” is back on the storefront",
        ) else t(
            "«${merchant.name}» выключено, сессии кабинета сброшены",
            "«${merchant.name}» өшірілді, кабинет сеанстары тоқтатылды",
            "“${merchant.name}” is off, dashboard sessions revoked",
        ),
    ) {
        api.adminSetMerchantActive(merchant.id, active)
        loadMerchants()
    }

    /**
     * Привязка телефона владельца: по нему он входит в кабинет кодом
     * письмом. Пустая строка отвязывает номер.
     */
    /**
     * Почта владельца — это вход в кабинет, а не контакт. Пустая строка
     * его отвязывает: тогда остаётся только код кабинета на кассе.
     */
    fun setOwnerEmail(merchant: AdminMerchantDto, email: String) = act(
        if (email.isBlank()) t(
            "Почта владельца «${merchant.name}» отвязана",
            "«${merchant.name}» иесінің поштасы ажыратылды",
            "Owner email for “${merchant.name}” unlinked",
        ) else t(
            "Владелец «${merchant.name}» входит по $email",
            "«${merchant.name}» иесі $email арқылы кіреді",
            "Owner of “${merchant.name}” signs in with $email",
        ),
    ) {
        api.adminSetOwnerEmail(merchant.id, email)
        loadMerchants()
    }

    fun setOwnerPhone(merchant: AdminMerchantDto, phone: String) = act(
        if (phone.isBlank()) t(
            "Номер владельца «${merchant.name}» отвязан",
            "«${merchant.name}» иесінің нөмірі ажыратылды",
            "Owner phone for “${merchant.name}” unlinked",
        ) else t(
            "Владелец «${merchant.name}» входит по $phone",
            "«${merchant.name}» иесі $phone арқылы кіреді",
            "Owner of “${merchant.name}” signs in with $phone",
        ),
    ) {
        api.adminSetOwnerPhone(merchant.id, phone)
        loadMerchants()
    }

    fun deleteMerchant(merchant: AdminMerchantDto) = act(
        t(
            "Заведение «${merchant.name}» удалено",
            "«${merchant.name}» мекемесі жойылды",
            "Venue “${merchant.name}” deleted",
        ),
    ) {
        api.adminDeleteMerchant(merchant.id)
        loadMerchants()
    }

    /**
     * Новый код кабинета показывается тостом и больше нигде: на сервере
     * лежит только его HMAC. Не записал — перевыпусти ещё раз.
     */
    fun reissueCode(merchant: AdminMerchantDto) {
        scope.launch {
            runCatching { api.adminReissueCode(merchant.id) }
                .onSuccess {
                    codeToast = true
                    toast = t(
                        "Код для «${merchant.name}»: ${it.code} — запишите, второй раз не покажем",
                        "«${merchant.name}» коды: ${it.code} — жазып алыңыз, екінші рет көрсетілмейді",
                        "Code for “${merchant.name}”: ${it.code} — write it down, it will not be shown again",
                    )
                }
                .onFailure { codeToast = false; toast = it.userMessage() }
        }
    }

    // ── Ссылки блогеров ──────────────────────────────────────

    fun loadReferrals() {
        scope.launch {
            runCatching { api.adminReferrals() }
                .onSuccess { referrals = it.referrals }
                .onFailure { failed(it) }
        }
    }

    fun createReferral(code: String, blogger: String, reward: Int, note: String) = act(
        t(
            "Ссылка для «$blogger» готова — скопируйте и отдайте",
            "«$blogger» үшін сілтеме дайын — көшіріп беріңіз",
            "The link for “$blogger” is ready — copy it and hand it over",
        ),
    ) {
        api.adminCreateReferral(CreateReferralRequest(code, blogger, note, reward))
        loadReferrals()
    }

    fun setReferralActive(referral: ReferralDto, active: Boolean) = act(
        if (active) t(
            "Ссылка ${referral.code} снова ведёт в стор",
            "${referral.code} сілтемесі қайта дүкенге апарады",
            "Link ${referral.code} points to the store again",
        ) else t(
            "Ссылка ${referral.code} выключена — приведённые остаются в отчёте",
            "${referral.code} сілтемесі өшірілді — әкелінгендер есепте қалады",
            "Link ${referral.code} is off — the people it brought stay in the report",
        ),
    ) {
        api.adminSetReferralActive(referral.code, active)
        loadReferrals()
    }

    // ── Заявки ───────────────────────────────────────────────

    fun loadApplications() {
        scope.launch {
            runCatching { api.adminApplications() }
                .onSuccess { applications = it.applications }
                .onFailure { failed(it) }
        }
    }

    /**
     * Одобрение. Код кабинета, как и при перевыпуске, показывается тостом
     * один раз — на сервере остаётся только его HMAC.
     *
     * Владельцу его диктовать не обязательно: телефон из заявки привязан
     * при одобрении, и в кабинет он войдёт по коду, который придёт ему сам.
     */
    /**
     * Точка на карте по адресу из заявки.
     *
     * Результат не применяется молча: геокодер по неоднозначному адресу
     * («Абая 1» есть в каждом городе и не по разу) уводит в соседний
     * район, а цена промаха — поездка покупателя не туда. Поэтому сюда
     * приходит и найденный адрес, и его показывают человеку.
     */
    fun geocode(city: String, address: String, onResult: (GeocodeResponse) -> Unit) {
        scope.launch {
            runCatching { api.adminGeocode(city, address) }
                .onSuccess(onResult)
                .onFailure {
                    onResult(GeocodeResponse(found = false))
                    toast = t(
                        "Геокодер не ответил — попробуйте ещё раз",
                        "Геокодер жауап бермеді — қайта көріңіз",
                        "The geocoder did not respond — try again",
                    )
                }
        }
    }

    /**
     * Завести заведение руками.
     *
     * Код кабинета показывается один раз — в базе только хеш, — поэтому
     * тост держится до закрытия, как и при одобрении заявки.
     */
    fun createMerchant(request: CreateMerchantRequest, onDone: () -> Unit) {
        scope.launch {
            runCatching { api.adminCreateMerchant(request) }
                .onSuccess {
                    codeToast = true
                    toast = t(
                        "«${request.name}» заведено. Код кабинета: ${it.loginCode} — запишите, он показывается один раз.",
                        "«${request.name}» қосылды. Кабинет коды: ${it.loginCode} — жазып алыңыз, ол бір рет көрсетіледі.",
                        "“${request.name}” is created. Dashboard code: ${it.loginCode} — write it down, it is shown once.",
                    )
                    onDone()
                    loadMerchants()
                }
                .onFailure { codeToast = false; toast = it.userMessage() }
        }
    }

    fun approveApplication(
        app: AdminApplicationDto,
        lat: Double,
        lng: Double,
        address: String,
        imageUrl: String,
    ) {
        scope.launch {
            runCatching {
                api.adminApproveApplication(
                    app.id,
                    ApproveApplicationRequest(lat = lat, lng = lng, address = address, imageUrl = imageUrl),
                )
            }
                .onSuccess {
                    codeToast = true
                    toast = if (it.codeEmailed) {
                        t(
                            "«${app.name}» подключено. Код кабинета ${it.loginCode} отправлен владельцу на почту.",
                            "«${app.name}» қосылды. Кабинет коды ${it.loginCode} иесінің поштасына жіберілді.",
                            "“${app.name}” is connected. Dashboard code ${it.loginCode} was emailed to the owner.",
                        )
                    } else if (it.ownerCanSignInHimself) {
                        t(
                            "«${app.name}» подключено. Код кабинета: ${it.loginCode} — запишите. Владелец войдёт в кабинет по своей почте.",
                            "«${app.name}» қосылды. Кабинет коды: ${it.loginCode} — жазып алыңыз. Иесі кабинетке өз поштасымен кіреді.",
                            "“${app.name}” is connected. Dashboard code: ${it.loginCode} — write it down. The owner signs in with their own email.",
                        )
                    } else {
                        t(
                            "«${app.name}» подключено. Код кабинета: ${it.loginCode} — продиктуйте владельцу, почта не подключена.",
                            "«${app.name}» қосылды. Кабинет коды: ${it.loginCode} — иесіне айтыңыз, пошта қосылмаған.",
                            "“${app.name}” is connected. Dashboard code: ${it.loginCode} — read it to the owner, email is not configured.",
                        )
                    }
                    loadApplications()
                    loadMerchants()
                }
                .onFailure { codeToast = false; toast = it.userMessage() }
        }
    }

    fun rejectApplication(app: AdminApplicationDto) = act(
        t("Заявка «${app.name}» отклонена", "«${app.name}» өтінімі қабылданбады", "Application “${app.name}” rejected"),
    ) {
        api.adminRejectApplication(app.id)
        loadApplications()
    }

    fun ban(ip: String, hours: Int) = act(
        if (hours == 0) t(
            "$ip забанен бессрочно",
            "$ip мерзімсіз бұғатталды",
            "$ip banned permanently",
        ) else t(
            "$ip забанен на $hours ч",
            "$ip $hours сағатқа бұғатталды",
            "$ip banned for $hours h",
        ),
    ) {
        // Причина уходит на сервер и живёт в его журнале, а не на экране,
        // поэтому остаётся на одном языке — русском, как и остальной лог.
        api.adminBan(ip, reason = "Забанен из панели", hours = hours)
        runCatching { api.adminSecurity() }.onSuccess { security = it }
    }

    fun unban(ip: String) = act(t("$ip разбанен", "$ip бұғаттан шығарылды", "$ip unbanned")) {
        api.adminUnban(ip)
        runCatching { api.adminSecurity() }.onSuccess { security = it }
    }

    fun resetLimits(ip: String) = act(
        t("Лимиты для $ip сброшены", "$ip лимиттері тазартылды", "Limits reset for $ip"),
    ) {
        api.adminResetLimits(ip)
    }

    fun revoke(type: String, id: String) = act(
        t("Сессии сброшены", "Сеанстар тоқтатылды", "Sessions revoked"),
    ) {
        api.adminRevoke(type, id)
    }

    // ── Поддержка ────────────────────────────────────────────

    fun loadSupport() {
        scope.launch {
            runCatching { api.adminSupportQueue() }
                .onSuccess { supportTickets = it.tickets; supportAwaiting = it.awaiting }
                .onFailure { failed(it) }
        }
    }

    /** Открыть переписку. Сервер помечает её прочитанной самим фактом открытия. */
    fun openSupportTicket(id: String) {
        supportTicketId = id
        supportThread = null
        scope.launch {
            runCatching { api.adminSupportTicket(id) }
                .onSuccess { supportThread = it }
                .onFailure { failed(it) }
        }
    }

    fun closeSupportTicket() {
        supportTicketId = null
        supportThread = null
    }

    /**
     * Ответить.
     *
     * Очередь перечитывается сразу: отвеченная переписка должна уйти
     * из ждущих, иначе на неё ответят второй раз.
     */
    fun replySupport(text: String, onSent: () -> Unit = {}) {
        val id = supportTicketId ?: return
        val message = text.trim()
        if (message.isEmpty() || supportSending) return
        supportSending = true
        scope.launch {
            runCatching { api.adminSupportReply(id, message) }
                .onSuccess {
                    if (supportTicketId == id) { supportThread = it; onSent() }
                    loadSupport()
                }
                .onFailure { toast = it.userMessage() }
            supportSending = false
        }
    }

    fun setSupportStatus(status: SupportTicketStatus) {
        val id = supportTicketId ?: return
        act(
            if (status == SupportTicketStatus.CLOSED) {
                t("Переписка закрыта", "Жазысу жабылды", "Ticket closed")
            } else {
                t("Переписка открыта заново", "Жазысу қайта ашылды", "Ticket reopened")
            },
        ) {
            supportThread = api.adminSupportStatus(id, status)
            loadSupport()
        }
    }

    private fun act(success: String, block: suspend () -> Unit) {
        scope.launch {
            runCatching { block() }
                .onSuccess { codeToast = false; toast = success }
                .onFailure { toast = it.userMessage() }
        }
    }

    /**
     * 401 — токен протух: просим войти заново. Всё остальное — обрыв связи,
     * и панель остаётся на экране с последними данными: во время аварии
     * пустой экран хуже, чем данные минутной давности с честной пометкой.
     */
    private fun failed(error: Throwable) {
        if (error is WebApiException && error.code == ErrorCode.UNAUTHORIZED) {
            logout()
            loginError = t(
                "Сессия истекла, войдите заново",
                "Сеанс аяқталды, қайта кіріңіз",
                "The session has expired, sign in again",
            )
        } else {
            offline = true
        }
    }
}

private fun Throwable.userMessage(): String = when (this) {
    is WebApiException -> apiErrorText(code, message)
    else -> t("Нет связи с сервером", "Сервермен байланыс жоқ", "No connection to the server")
}
