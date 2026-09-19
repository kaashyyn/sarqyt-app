package com.sarqyt.web.cart

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sarqyt.model.Listing
import com.sarqyt.model.Order
import com.sarqyt.web.i18n.apiErrorText
import com.sarqyt.web.i18n.t
import com.sarqyt.web.net.CheckoutResult
import com.sarqyt.web.net.WebApi
import com.sarqyt.web.net.WebApiException
import kotlinx.browser.localStorage
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.w3c.dom.get
import org.w3c.dom.set

private const val K_CART = "sq.cart"

/** Как часто спрашивать сервер, оплачен ли платёж. */
private const val POLL_INTERVAL_MS = 3_000

/** Сколько ждать оплату, если сервер не сообщил срок резерва. */
private const val DEFAULT_WAIT_MINUTES = 3

/**
 * Бокс отложен, счёт выставляет человек через Kaspi Pay.
 *
 * @param phone номер, на который придёт счёт
 * @param expiresInMinutes сколько ещё продержится резерв бокса
 */
data class AwaitingInvoice(
    val phone: String,
    val amount: Int,
    val expiresInMinutes: Int,
)

/** Строка корзины: бокс и сколько штук берут. */
data class CartLine(val listing: Listing, val qty: Int) {
    /** Цена боксов без сервисного сбора — она уходит заведению. */
    val sum: Int get() = listing.price * qty

    /** Цена за сервис Sarqyt App по этой строке. */
    val fee: Int get() = listing.serviceFee * qty

    /** Сколько заплатит покупатель за строку. */
    val pay: Int get() = sum + fee

    val saved: Int get() = (listing.oldPrice - listing.totalPrice) * qty
}

/**
 * Корзина покупателя.
 *
 * До этого корзина на сайте была нарисованной: иконка со счётчиком, который
 * увеличивался при нажатии «Забрать», а сама кнопка вела в Google Play.
 * Открыть корзину было нельзя, потому что открывать было нечего.
 *
 * Хранится не целиком, а идентификаторами: цена и остаток боксов меняются
 * на сервере, и корзина, пролежавшая ночь в localStorage, не должна
 * показывать вчерашнюю цену. При загрузке содержимое перезапрашивается,
 * пропавшие боксы тихо выпадают.
 */
class CartStore(
    private val api: WebApi,
    private val scope: CoroutineScope,
    /**
     * Остатки на витрине изменились — их пора перечитать.
     *
     * Резерв и его снятие происходят на сервере, а витрина держит копию
     * в памяти вкладки. Без этого вызова человек, отказавшийся от оплаты,
     * видел «Осталось 14» ещё до конца сессии, хотя бокс вернули сразу.
     */
    private val onStockChanged: () -> Unit = {},
) {

    var lines by mutableStateOf<List<CartLine>>(emptyList())
        private set

    /** Восстанавливаем корзину — до ответа сервера показываем скелет. */
    var loading by mutableStateOf(false)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    /** Заказы, созданные последним оформлением: их коды показывает страница. */
    var placed by mutableStateOf<List<Order>>(emptyList())
        private set

    var checkingOut by mutableStateOf(false)
        private set

    /**
     * Ждём счёт из Kaspi Pay по текущему боксу.
     *
     * Отдельно от [checkingOut]: «оформляем» — это секунды до ответа
     * сервера, а здесь человек ждёт другого человека, и ему нужно видеть,
     * на какой номер придёт счёт и сколько бокс за ним держится.
     */
    var awaitingInvoice by mutableStateOf<AwaitingInvoice?>(null)
        private set

    /**
     * Ссылка на оплату, которую браузер отказался открыть сам.
     *
     * Всплывающее окно после ответа сервера — уже не жест пользователя,
     * и блокировщик его закрывает. Молча это выглядит как «нажал оплатить,
     * ничего не произошло, потом написали, что оплата не подтвердилась».
     * Поэтому заблокированную ссылку показываем кнопкой: по нажатию она
     * откроется всегда.
     */
    var paymentLink by mutableStateOf<String?>(null)
        private set

    /**
     * Платёж, под который бокс уже снят с витрины, а денег ещё нет.
     *
     * Держим отдельно от [awaitingInvoice]: тот нужен экрану, а этот —
     * отмене. Пока идентификатор здесь, у нас есть чем вернуть бокс:
     * по кнопке «Отменить», по закрытой вкладке и по истёкшему ожиданию.
     */
    var pendingPaymentId by mutableStateOf<String?>(null)
        private set

    /**
     * Отмену нажал сам покупатель.
     *
     * Нужен, чтобы не написать «оплата не прошла» человеку, который сам
     * нажал «Отменить»: для ожидания в [awaitPayment] эти два исхода
     * выглядят одинаково — заказа нет.
     */
    private var cancelledByUser = false

    /**
     * Отмена, которая уже ушла на сервер.
     *
     * Ожидание в [awaitPayment] дожидается именно её, а не своего таймера:
     * ответ на отмену — единственное место, где видно, что человек всё-таки
     * успел заплатить за секунду до нажатия. Без этого страница показывала
     * бы «оплата не прошла» поверх оплаченного бокса.
     */
    private var cancelling: Deferred<Order?>? = null

    val count: Int get() = lines.sumOf { it.qty }

    /** Стоимость самих боксов. */
    val total: Int get() = lines.sumOf { it.sum }

    /** Цена за сервис по всей корзине. */
    val fees: Int get() = lines.sumOf { it.fee }

    /** Итог к оплате: боксы плюс сбор. */
    val payTotal: Int get() = total + fees

    val saved: Int get() = lines.sumOf { it.saved }
    val isEmpty: Boolean get() = lines.isEmpty()

    init {
        restore()

        // Закрытая вкладка — это тоже отказ от оплаты. Раньше резерв в этом
        // случае доживал до таймера: страницы, которая могла бы его снять,
        // уже не было.
        window.addEventListener("pagehide", {
            pendingPaymentId?.let { api.cancelPaymentOnUnload(it) }
        })
    }

    // ── Содержимое ───────────────────────────────────────────

    fun add(listing: Listing, qty: Int = 1) {
        val existing = lines.find { it.listing.id == listing.id }
        // Больше, чем есть на витрине, положить нельзя: иначе человек
        // узнает об этом только на оплате, после ввода кода из SMS.
        val limit = listing.bagsLeft
        if (limit <= 0) return
        val next = ((existing?.qty ?: 0) + qty).coerceIn(1, limit)
        lines = if (existing == null) {
            lines + CartLine(listing, next)
        } else {
            lines.map { if (it.listing.id == listing.id) it.copy(listing = listing, qty = next) else it }
        }
        save()
    }

    fun setQty(listingId: Int, qty: Int) {
        lines = lines.mapNotNull { line ->
            if (line.listing.id != listingId) {
                line
            } else {
                val capped = qty.coerceAtMost(line.listing.bagsLeft)
                if (capped <= 0) null else line.copy(qty = capped)
            }
        }
        save()
    }

    fun remove(listingId: Int) {
        lines = lines.filterNot { it.listing.id == listingId }
        save()
    }

    fun clear() {
        lines = emptyList()
        save()
    }

    fun qtyOf(listingId: Int): Int = lines.find { it.listing.id == listingId }?.qty ?: 0

    /**
     * Подтянуть корзину к свежей витрине.
     *
     * Строка корзины — снимок карточки на момент нажатия «Забрать»: в ней
     * своя цена и свой остаток. Пока человек ходил по сайту, бокс мог
     * подорожать, разойтись или закрыться по окну выдачи, а корзина
     * продолжала обещать вчерашние условия и вела к отказу на оплате.
     *
     * Ничего не выбрасывается: бокс пропадает с витрины и когда его на
     * минуту забронировал кто-то другой, а стирать за это содержимое
     * корзины из-под рук человека нельзя — он не поймёт, что случилось.
     * Разобранное видно по остатку в самой строке, а окончательно отсеет
     * такие боксы [restore] перед оформлением, по ответу сервера.
     */
    fun sync(fresh: List<Listing>) {
        if (lines.isEmpty()) return
        val byId = fresh.associateBy { it.id }
        lines = lines.map { line ->
            val actual = byId[line.listing.id] ?: return@map line
            line.copy(listing = actual, qty = line.qty.coerceIn(1, actual.bagsLeft.coerceAtLeast(1)))
        }
        save()
    }

    // ── Хранилище ────────────────────────────────────────────

    private fun save() {
        localStorage[K_CART] = lines.joinToString(",") { "${it.listing.id}:${it.qty}" }
    }

    /**
     * Перечитывает корзину с сервера. Вызывается и при старте, и перед
     * оформлением: между «положил» и «оформляю» боксы мог разобрать
     * кто-то другой.
     */
    fun restore() {
        val saved = localStorage[K_CART]?.takeIf { it.isNotBlank() } ?: return
        val wanted = saved.split(",").mapNotNull { entry ->
            val (id, qty) = entry.split(":").let { it.getOrNull(0) to it.getOrNull(1) }
            val listingId = id?.toIntOrNull() ?: return@mapNotNull null
            listingId to (qty?.toIntOrNull() ?: 1)
        }
        if (wanted.isEmpty()) return

        scope.launch {
            loading = true
            val restored = wanted.mapNotNull { (id, qty) ->
                val listing = runCatching { api.listing(id) }.getOrNull() ?: return@mapNotNull null
                if (listing.bagsLeft <= 0) return@mapNotNull null
                CartLine(listing, qty.coerceIn(1, listing.bagsLeft))
            }
            val lost = wanted.size - restored.size

            // Пока летел запрос, человек мог успеть положить бокс — простое
            // присваивание стёрло бы это нажатие. Восстановленное добавляем
            // только к тому, чего в корзине сейчас нет.
            val alreadyIn = lines.map { it.listing.id }.toSet()
            lines = lines + restored.filterNot { it.listing.id in alreadyIn }

            if (lost > 0) {
                error = t(
                    "Часть боксов разобрали, пока корзина ждала — их убрали из списка",
                    "Себет күтіп тұрғанда кейбір бокстарды алып кетті — олар тізімнен шығарылды",
                    "Some boxes were taken while your cart waited — they have been removed",
                )
            }
            save()
            loading = false
        }
    }

    fun dismissError() {
        error = null
    }

    // ── Оформление ───────────────────────────────────────────

    /**
     * Оформляет корзину.
     *
     * Заказ на сервере — это один бокс, поэтому две штуки одного бокса
     * превращаются в два заказа с разными кодами выдачи. Так и правильно:
     * заведение выдаёт их по одному и каждый закрывает отдельно.
     *
     * Боксы оформляются по очереди, а не пачкой: если на середине что-то
     * разобрали, уже оплаченное остаётся оплаченным, а человек видит,
     * на чём остановились.
     */
    fun checkout(onNeedAuth: () -> Unit) {
        if (isEmpty || checkingOut) return

        scope.launch {
            checkingOut = true
            error = null
            cancelledByUser = false
            cancelling = null
            // Список оформленного чистим здесь, а не в конце: конец может
            // дописать в него заказ, пришедший из отмены, которую обогнала
            // оплата, и затирать такой заказ нельзя.
            placed = emptyList()
            val created = mutableListOf<Order>()

            // Разворачиваем корзину в плоский список боксов: две штуки
            // одного бокса — это два отдельных заказа с разными кодами.
            val boxes = lines.flatMap { line -> List(line.qty) { line.listing } }

            for (listing in boxes) {
                val result = runCatching { api.createOrder(listing.id) }.getOrElse { e ->
                    error = when {
                        e is WebApiException && e.code == "UNAUTHORIZED" -> {
                            onNeedAuth()
                            t("Войдите, чтобы оформить заказ", "Тапсырыс беру үшін кіріңіз", "Sign in to place the order")
                        }
                        e is WebApiException -> "${listing.name}: ${apiErrorText(e.code, e.message)}"
                        else -> t(
                            "Не удалось оформить заказ — нет связи с сервером",
                            "Тапсырысты рәсімдеу мүмкін болмады — сервермен байланыс жоқ",
                            "Could not place the order — no connection to the server",
                        )
                    }
                    null
                } ?: break

                val order = when (result) {
                    is CheckoutResult.Done -> result.order

                    is CheckoutResult.NeedsPayment -> {
                        val intent = result.intent
                        if (intent.kaspiUrl.isNotBlank()) {
                            // QR-оплата: уводим на страницу Kaspi и ждём
                            // подтверждения. Если окно заблокировано,
                            // показываем кнопку — по ней откроется точно.
                            if (window.open(intent.kaspiUrl, "_blank") == null) {
                                paymentLink = intent.kaspiUrl
                            }
                        } else if (intent.manual) {
                            // Счёт выставляет человек через Kaspi Pay.
                            // Раньше страница молча ждала и через три минуты
                            // писала «оплата не подтвердилась», хотя ни счёта,
                            // ни объяснения человек так и не видел.
                            awaitingInvoice = AwaitingInvoice(
                                phone = intent.invoicePhone,
                                amount = intent.amount,
                                expiresInMinutes = intent.expiresInMinutes,
                            )
                        }
                        awaitPayment(intent.paymentId, intent.expiresInMinutes)
                    }

                    is CheckoutResult.NeedsPolling -> awaitPayment(result.paymentId, 0)
                }
                awaitingInvoice = null
                paymentLink = null

                if (order == null) {
                    error = if (cancelledByUser) {
                        t(
                            "Оплата отменена — бокс вернулся на витрину, деньги не списаны.",
                            "Төлем тоқтатылды — бокс витринаға қайтты, ақша алынған жоқ.",
                            "Payment cancelled — the box is back on the shelf and no money was taken.",
                        )
                    } else {
                        t(
                            "Оплата не прошла — бокс вернулся на витрину, деньги не списаны.",
                            "Төлем өтпеді — бокс витринаға қайтты, ақша алынған жоқ.",
                            "Payment did not go through — the box is back on the shelf and no money was taken.",
                        )
                    }
                    break
                }
                created += order
            }

            // Оформленное убираем из корзины, недооформленное оставляем:
            // человек видит, на чём остановились, и повторяет с того места.
            if (created.isNotEmpty()) {
                val paid = created.groupingBy { it.listing.id }.eachCount()
                lines = lines.mapNotNull { line ->
                    val left = line.qty - (paid[line.listing.id] ?: 0)
                    if (left > 0) line.copy(qty = left) else null
                }
                save()
            }
            placed = placed + created
            checkingOut = false
            // Остатки на витрине изменились в любом исходе: оплаченный бокс
            // ушёл насовсем, неоплаченный только что вернулся.
            onStockChanged()
        }
    }

    /**
     * Ждём подтверждения платежа.
     *
     * Ждём столько, сколько живёт резерв бокса на сервере: раньше здесь
     * стояли жёсткие три минуты, и в режиме, где счёт выставляет человек,
     * страница объявляла оплату непрошедшей, пока платёж был жив ещё
     * час с лишним.
     *
     * @param expiresInMinutes срок с сервера; ноль — сервер не сообщил,
     *   тогда ждём столько, сколько занимает автоматическая оплата
     */
    private suspend fun awaitPayment(paymentId: String, expiresInMinutes: Int): Order? {
        pendingPaymentId = paymentId
        try {
            val minutes = if (expiresInMinutes > 0) expiresInMinutes else DEFAULT_WAIT_MINUTES
            val attempts = minutes * 60_000 / POLL_INTERVAL_MS
            repeat(attempts) {
                delay(POLL_INTERVAL_MS.toLong())
                // Отмену нажали, пока мы спали между опросами: бокс уже
                // возвращён, спрашивать провайдера больше не о чем.
                if (pendingPaymentId != paymentId) return cancelling?.await()
                val status = runCatching { api.paymentStatus(paymentId) }.getOrNull() ?: return@repeat
                status.order?.let { return it }
                if (status.status.name == "FAILED") return null
            }
            // Время вышло, а оплаты нет. Снимаем резерв сами, не дожидаясь
            // серверного таймера: до него бокс лежал бы на витрине проданным
            // ещё десяток минут, хотя за него никто не заплатил.
            return release(paymentId)
        } finally {
            if (pendingPaymentId == paymentId) pendingPaymentId = null
        }
    }

    /**
     * Отменяет платёж и возвращает заказ, если оплата всё-таки прошла.
     *
     * Ответ сервера разбираем, а не выбрасываем: между последним опросом
     * и отменой мог прийти вебхук об успехе, и тогда заказ существует —
     * показать «оплата не прошла» поверх оплаченного бокса нельзя.
     */
    private suspend fun release(paymentId: String): Order? {
        val status = runCatching { api.cancelPayment(paymentId) }.getOrNull()
        onStockChanged()
        return status?.order
    }

    /**
     * Покупатель передумал платить.
     *
     * Возвращает бокс на витрину сразу, не дожидаясь конца резерва.
     * Ожидание в [awaitPayment] завершится само: оно сверяет
     * [pendingPaymentId] на каждом круге.
     */
    fun cancelPayment() {
        val paymentId = pendingPaymentId ?: return
        cancelledByUser = true
        pendingPaymentId = null
        awaitingInvoice = null
        paymentLink = null
        // Отмену забирает ожидание в [awaitPayment]: оно ждёт её ответа и
        // само решает, чем кончилось оформление — отказом или заказом,
        // который успел оплатиться. Разбирать это в двух местах значит
        // однажды показать и заказ, и «оплата не прошла» разом.
        cancelling = scope.async {
            val order = release(paymentId)
            if (order != null) cancelledByUser = false
            order
        }
    }

    fun dismissPlaced() {
        placed = emptyList()
    }
}
