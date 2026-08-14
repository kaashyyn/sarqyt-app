package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.AdminOrderDto
import com.sarqyt.api.PaymentStatus
import com.sarqyt.model.OrderStatus
import com.sarqyt.web.partner.PS
import com.sarqyt.web.tenge
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

private val FILTERS = listOf<Pair<String, OrderStatus?>>(
    "Все" to null,
    OrderStatus.ACTIVE.label to OrderStatus.ACTIVE,
    OrderStatus.PICKED_UP.label to OrderStatus.PICKED_UP,
    OrderStatus.NO_SHOW.label to OrderStatus.NO_SHOW,
    OrderStatus.CANCELLED.label to OrderStatus.CANCELLED,
)

/**
 * Заказы по всей платформе.
 *
 * В отличие от кабинета заведения здесь видны заказы всех партнёров сразу
 * и есть отмена: покупатель звонит в поддержку, а не отменяет сам, когда
 * заведение внезапно закрылось.
 *
 * Фильтрация и поиск идут на сервере — список может быть длинным, и тянуть
 * его целиком в браузер телефона незачем.
 */
@Composable
fun AdminOrdersScreen(store: AdminStore) {
    Section {
        H1({ classes(PS.h1) }) { Text("Заказы") }
        P({ classes(PS.sub) }) {
            Text("Поиск по номеру заказа, коду выдачи, заведению и телефону покупателя.")
        }

        Div({ classes(AS.toolbar) }) {
            Input(InputType.Search) {
                classes(AS.search)
                attr("placeholder", "SQ-… , 4821, «Каф…», +7700…")
                attr("aria-label", "Поиск по заказам")
                value(store.orderQuery)
                onInput { store.setOrderQuery(it.value) }
            }
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { store.loadOrders() }
            }) { Text("Обновить") }
        }

        Div({ classes(PS.chips) }) {
            FILTERS.forEach { (title, status) ->
                Button({
                    if (status == store.orderStatus) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                    style { property("height", "40px"); property("font-size", "13.5px") }
                    onClick { store.setOrderStatus(status) }
                }) { Text(title) }
            }
        }

        P({ classes(PS.sub); style { property("margin-top", "14px") } }) {
            val shown = store.orders.size
            Text(
                if (shown < store.ordersTotal) "Показано $shown из ${store.ordersTotal} — уточните поиск"
                else "Найдено: ${store.ordersTotal}",
            )
        }

        Div({ classes(AS.rows); style { property("margin-top", "10px") } }) {
            if (store.orders.isEmpty()) {
                Div({ classes(PS.emptyState) }) { Text("Заказов по этому фильтру нет.") }
            } else {
                store.orders.forEach { OrderCard(store, it) }
            }
        }
    }
}

@Composable
private fun OrderCard(store: AdminStore, order: AdminOrderDto) {
    var confirming by remember { mutableStateOf(false) }

    Div({ classes(AS.rowCard) }) {
        Div({ classes(PS.grow) }) {
            Div({ classes(PS.rowTitle) }) {
                Text(order.id)
                Span({ classes(AS.mono); style { property("margin-left", "10px"); property("opacity", ".7") } }) {
                    Text("код ${order.pickupCode}")
                }
            }
            Div({ classes(PS.rowSub) }) {
                Text("${order.merchant} · ${order.city} · ${order.window}")
            }
            Div({ classes(PS.rowSub) }) {
                Text("${order.customer} · ${humanTime(order.createdAt)}")
                // Статус платежа появляется, только когда он расходится
                // с ожиданием: у нормального заказа это всегда SUCCESS,
                // и повторять это в каждой строке — только шум.
                if (order.paymentStatus != null && order.paymentStatus != PaymentStatus.SUCCESS) {
                    Span({ classes(AS.warn) }) { Text(" · платёж: ${order.paymentStatus}") }
                }
            }
        }

        Span({ classes(PS.tag, statusClass(order.status)) }) { Text(order.status.label) }
        Span({ style { property("font-weight", "800") } }) { Text(order.pricePaid.tenge()) }

        if (order.status == OrderStatus.ACTIVE) {
            if (confirming) {
                Button({
                    classes(PS.btn, PS.btnDanger)
                    onClick {
                        confirming = false
                        store.cancelOrder(order.id)
                    }
                }) { Text("Точно отменить") }
                Button({
                    classes(PS.btn, PS.btnGhost)
                    onClick { confirming = false }
                }) { Text("Нет") }
            } else {
                // Отмена возвращает бокс на витрину и помечает платёж
                // к возврату — действие с деньгами, поэтому в два касания.
                Button({
                    classes(PS.btn)
                    onClick { confirming = true }
                }) { Text("Отменить") }
            }
        }
    }
}

private fun statusClass(status: OrderStatus): String = when (status) {
    OrderStatus.ACTIVE -> PS.tagActive
    OrderStatus.PICKED_UP -> PS.tagDone
    else -> PS.tagDead
}

/**
 * ISO-время с сервера — в местное «14 авг, 18:40».
 *
 * Сервер отдаёт UTC, а смотрят панель из Астаны и из отпуска: перевод
 * в часовой пояс браузера делает сам движок, ему виднее.
 */
internal fun humanTime(iso: String): String = runCatching {
    js("new Date(iso).toLocaleString('ru-RU',{day:'numeric',month:'short',hour:'2-digit',minute:'2-digit'})")
        as String
}.getOrDefault(iso)
