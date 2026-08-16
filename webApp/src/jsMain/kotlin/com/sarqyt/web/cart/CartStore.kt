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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.w3c.dom.get
import org.w3c.dom.set

private const val K_CART = "sq.cart"

/** Строка корзины: бокс и сколько штук берут. */
data class CartLine(val listing: Listing, val qty: Int) {
    /** Цена боксов без сервисного сбора — она уходит заведению. */
    val sum: Int get() = listing.price * qty

    /** Сервисный сбор Sarqyt App по этой строке. */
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
class CartStore(private val api: WebApi, private val scope: CoroutineScope) {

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

    val count: Int get() = lines.sumOf { it.qty }

    /** Стоимость самих боксов. */
    val total: Int get() = lines.sumOf { it.sum }

    /** Сервисный сбор по всей корзине. */
    val fees: Int get() = lines.sumOf { it.fee }

    /** Итог к оплате: боксы плюс сбор. */
    val payTotal: Int get() = total + fees

    val saved: Int get() = lines.sumOf { it.saved }
    val isEmpty: Boolean get() = lines.isEmpty()

    init {
        restore()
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

                    // Боевой Kaspi: уводим на оплату и ждём подтверждения
                    // от банка. Заказ появится только после него.
                    is CheckoutResult.NeedsPayment -> {
                        if (result.intent.kaspiUrl.isNotBlank()) {
                            window.open(result.intent.kaspiUrl, "_blank")
                        }
                        awaitPayment(result.intent.paymentId)
                    }

                    is CheckoutResult.NeedsPolling -> awaitPayment(result.paymentId)
                }

                if (order == null) {
                    error = t(
                        "Оплата не подтвердилась. Этот бокс не оформлен, деньги за него не списаны.",
                        "Төлем расталмады. Бұл бокс рәсімделмеді, ақша алынбады.",
                        "Payment was not confirmed. This box was not ordered and no money was taken.",
                    )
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
            placed = created
            checkingOut = false
        }
    }

    /** Ждём подтверждения платежа — до трёх минут, дальше сдаёмся. */
    private suspend fun awaitPayment(paymentId: String): Order? {
        repeat(60) {
            delay(3000)
            val status = runCatching { api.paymentStatus(paymentId) }.getOrNull() ?: return@repeat
            status.order?.let { return it }
            if (status.status.name == "FAILED") return null
        }
        return null
    }

    fun dismissPlaced() {
        placed = emptyList()
    }
}
