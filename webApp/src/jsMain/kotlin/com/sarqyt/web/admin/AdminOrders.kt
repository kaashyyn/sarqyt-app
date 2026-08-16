package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.AdminOrderDto
import com.sarqyt.api.PaymentStatus
import com.sarqyt.model.OrderStatus
import com.sarqyt.web.i18n.L
import com.sarqyt.web.i18n.t
import com.sarqyt.web.i18n.title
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

/**
 * Фильтры по статусу. Список собирается на каждую отрисовку, а не лежит
 * в top-level `val`: у константы подписи застыли бы на языке, который был
 * выбран в момент загрузки скрипта.
 */
private val FILTER_STATUSES = listOf(
    null,
    OrderStatus.ACTIVE,
    OrderStatus.PICKED_UP,
    OrderStatus.NO_SHOW,
    OrderStatus.CANCELLED,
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
        H1({ classes(PS.h1) }) { Text(t("Заказы", "Тапсырыстар", "Orders")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Поиск по номеру заказа, коду выдачи, заведению и телефону покупателя.",
                    "Тапсырыс нөмірі, беру коды, мекеме және сатып алушының телефоны бойынша іздеу.",
                    "Search by order number, pickup code, venue and customer phone.",
                ),
            )
        }

        Div({ classes(AS.toolbar) }) {
            Input(InputType.Search) {
                classes(AS.search)
                attr("placeholder", t("SQ-… , 4821, «Каф…», +7700…", "SQ-… , 4821, «Каф…», +7700…", "SQ-… , 4821, “Caf…”, +7700…"))
                attr("aria-label", t("Поиск по заказам", "Тапсырыстардан іздеу", "Search orders"))
                value(store.orderQuery)
                onInput { store.setOrderQuery(it.value) }
            }
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { store.loadOrders() }
            }) { Text(t("Обновить", "Жаңарту", "Refresh")) }
        }

        Div({ classes(PS.chips) }) {
            FILTER_STATUSES.forEach { status ->
                Button({
                    if (status == store.orderStatus) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                    style { property("height", "40px"); property("font-size", "13.5px") }
                    onClick { store.setOrderStatus(status) }
                }) { Text(status?.title() ?: t("Все", "Барлығы", "All")) }
            }
        }

        P({ classes(PS.sub); style { property("margin-top", "14px") } }) {
            val shown = store.orders.size
            Text(
                if (shown < store.ordersTotal) t(
                    "Показано $shown из ${store.ordersTotal} — уточните поиск",
                    "${store.ordersTotal} ішінен $shown көрсетілді — іздеуді нақтылаңыз",
                    "Showing $shown of ${store.ordersTotal} — narrow the search",
                ) else t(
                    "Найдено: ${store.ordersTotal}",
                    "Табылды: ${store.ordersTotal}",
                    "Found: ${store.ordersTotal}",
                ),
            )
        }

        Div({ classes(AS.rows); style { property("margin-top", "10px") } }) {
            if (store.orders.isEmpty()) {
                Div({ classes(PS.emptyState) }) {
                    Text(
                        t(
                            "Заказов по этому фильтру нет.",
                            "Бұл сүзгі бойынша тапсырыс жоқ.",
                            "No orders match this filter.",
                        ),
                    )
                }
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
                    Text(t("код ${order.pickupCode}", "коды ${order.pickupCode}", "code ${order.pickupCode}"))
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
                    Span({ classes(AS.warn) }) {
                        Text(
                            " · " + t(
                                "платёж: ${order.paymentStatus}",
                                "төлем: ${order.paymentStatus}",
                                "payment: ${order.paymentStatus}",
                            ),
                        )
                    }
                }
            }
        }

        Span({ classes(PS.tag, statusClass(order.status)) }) { Text(order.status.title()) }
        Span({ style { property("font-weight", "800") } }) { Text(order.pricePaid.tenge()) }

        if (order.status == OrderStatus.ACTIVE) {
            if (confirming) {
                Button({
                    classes(PS.btn, PS.btnDanger)
                    onClick {
                        confirming = false
                        store.cancelOrder(order.id)
                    }
                }) { Text(t("Точно отменить", "Иә, жою", "Yes, cancel it")) }
                Button({
                    classes(PS.btn, PS.btnGhost)
                    onClick { confirming = false }
                }) { Text(t("Нет", "Жоқ", "No")) }
            } else {
                // Отмена возвращает бокс на витрину и помечает платёж
                // к возврату — действие с деньгами, поэтому в два касания.
                Button({
                    classes(PS.btn)
                    onClick { confirming = true }
                }) { Text(t("Отменить", "Жою", "Cancel")) }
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
internal fun humanTime(iso: String): String = formatTime(iso, L.current.code)

/**
 * Локаль приходит параметром, а не берётся внутри из [L]: вставка `js(...)`
 * видит только имена аргументов функции, у локальных значений компилятор
 * имена не гарантирует.
 */
private fun formatTime(iso: String, locale: String): String = runCatching {
    js("new Date(iso).toLocaleString(locale,{day:'numeric',month:'short',hour:'2-digit',minute:'2-digit'})")
        as String
}.getOrDefault(iso)
