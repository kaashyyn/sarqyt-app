package com.sarqyt.web.partner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.model.OrderStatus
import com.sarqyt.web.tenge
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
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

@Composable
fun OrdersScreen(store: PartnerStore) {
    var filter by remember { mutableStateOf<OrderStatus?>(null) }
    val list = store.orders.filter { filter == null || it.status == filter }

    Section {
        H1({ classes(PS.h1) }) { Text("Заказы") }
        P({ classes(PS.sub) }) { Text("Вся история по вашему заведению") }

        Div({ classes(PS.chips); style { property("margin-top", "20px") } }) {
            FILTERS.forEach { (title, status) ->
                Button({
                    if (status == filter) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                    style { property("height", "40px"); property("font-size", "13.5px") }
                    onClick { filter = status }
                }) {
                    val n = store.orders.count { status == null || it.status == status }
                    Text("$title · $n")
                }
            }
        }

        Div({ classes(PS.list, PS.sectionGap) }) {
            if (list.isEmpty()) {
                Div({ classes(PS.emptyState) }) { Text("В этой выборке заказов нет.") }
            } else {
                list.forEach { OrderRow(store, it) }
            }
        }
    }
}

/**
 * Выплаты. Считаются от выданных боксов и неявок: неявка для заведения —
 * такая же выручка, еда всё равно была собрана и списана.
 */
@Composable
fun PayoutsScreen(store: PartnerStore) {
    val closed = store.orders.filter {
        it.status == OrderStatus.PICKED_UP || it.status == OrderStatus.NO_SHOW
    }
    // Суммы считает сервер — клиенту нельзя доверять расчёт денег.
    val summary = store.payouts
    val commissionPct = store.merchant?.commissionPct ?: 25
    val gross = summary?.gross ?: 0
    val commission = summary?.commission ?: 0

    Section {
        H1({ classes(PS.h1) }) { Text("Выплаты") }
        P({ classes(PS.sub) }) { Text("Раз в неделю, по понедельникам, на счёт заведения") }

        Div({ classes(PS.sectionGap, PS.stats) }) {
            StatCard(gross.tenge(), "продано всего")
            StatCard("−${commission.tenge()}", "комиссия Sarqyt App $commissionPct%")
            StatCard((summary?.net ?: 0).tenge(), "к перечислению")
            StatCard((summary?.closedOrders ?: closed.size).toString(), "закрытых боксов")
        }

        Div({ classes(PS.card, PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text("Как считается") }
            P({ classes(PS.sub) }) {
                Text(
                    "В сумму попадают выданные боксы и неявки — если гость оплатил и не пришёл, " +
                        "деньги остаются у заведения: еда была собрана и всё равно списана. " +
                        "Отменённые заказы возвращаются гостю и в выплату не входят.",
                )
            }
        }

        Div({ classes(PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text("Закрытые боксы") }
            Div({ classes(PS.list); style { property("margin-top", "14px") } }) {
                if (closed.isEmpty()) {
                    Div({ classes(PS.emptyState) }) { Text("Пока ни одного закрытого бокса.") }
                } else {
                    closed.forEach { o ->
                        Div({ classes(PS.row) }) {
                            Div({ classes(PS.grow) }) {
                                Div({ classes(PS.rowTitle) }) { Text(o.id) }
                                Div({ classes(PS.rowSub) }) {
                                    Text("${o.customer} · ${o.window}")
                                }
                            }
                            Span({ classes(PS.tag, if (o.status == OrderStatus.PICKED_UP) PS.tagDone else PS.tagActive) }) {
                                Text(o.status.label)
                            }
                            Span({ style { property("font-weight", "800") } }) {
                                Text((o.pricePaid - o.pricePaid * commissionPct / 100).tenge())
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(value: String, label: String) {
    Div({ classes(PS.card, PS.cardTight) }) {
        Div({ classes(PS.statNum) }) { Text(value) }
        Div({ classes(PS.statLabel) }) { Text(label) }
    }
}
