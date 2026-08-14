package com.sarqyt.web.partner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.web.Ic
import com.sarqyt.web.Icon
import com.sarqyt.api.MerchantOrderDto
import com.sarqyt.model.OrderStatus
import com.sarqyt.web.tenge
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * «Сегодня» — рабочий экран смены.
 *
 * Первым делом приём кода: за день его вводят десятки раз, а бокс выставляют
 * один раз, поэтому наверху именно он, а не публикация.
 */
@Composable
fun TodayScreen(store: PartnerStore, onGoToBoxes: () -> Unit) {
    val today = store.todayOrders
    val waiting = store.waitingPickup

    Section {
        H1({ classes(PS.h1) }) { Text("Смена ${humanDate(todayIso())}") }
        P({ classes(PS.sub) }) {
            Text(
                if (waiting.isEmpty()) "Все заказы закрыты. Можно выставить боксы на завтра."
                else "${waiting.size} ${plural(waiting.size, "заказ ждёт", "заказа ждут", "заказов ждут")} выдачи",
            )
        }

        Div({ classes(PS.sectionGap) }) { PickupBox(store) }

        Div({ classes(PS.sectionGap, PS.stats) }) {
            Stat(today.count { it.status == OrderStatus.PICKED_UP }.toString(), "выдано за сегодня")
            Stat(waiting.size.toString(), "ждут выдачи")
            Stat(store.gross(today).tenge(), "продано на сумму")
            Stat(store.payout(today).tenge(), "к выплате вам")
        }

        Div({ classes(PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text("Ждут выдачи") }
            P({ classes(PS.sub) }) { Text("Отсортированы по времени окна — кто раньше придёт, тот выше") }

            Div({ classes(PS.list); style { property("margin-top", "14px") } }) {
                if (waiting.isEmpty()) {
                    Div({ classes(PS.emptyState) }) {
                        Text("Сейчас никто не ждёт выдачи. Как только гость оплатит бокс, заказ появится здесь.")
                    }
                } else {
                    waiting.forEach { OrderRow(store, it) }
                }
            }
        }

        Div({ classes(PS.sectionGap) }) {
            Button({ classes(PS.btn, PS.btnPrimary); onClick { onGoToBoxes() } }) {
                Text("Выставить бокс")
            }
        }
    }
}

/** Поле ввода кода выдачи. */
@Composable
private fun PickupBox(store: PartnerStore) {
    var code by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<PartnerStore.PickupResult?>(null) }

    fun submit() {
        if (code.length < 4) return
        store.confirmPickup(code) { r ->
            result = r
            if (r is PartnerStore.PickupResult.Ok) code = ""
        }
    }

    Div({ classes(PS.pickup) }) {
        Div({ classes(PS.label); style { property("color", "rgba(234,251,244,.6)") } }) {
            Text("Выдача заказа")
        }
        P({ classes(PS.sub); style { property("color", "rgba(234,251,244,.75)") } }) {
            Text("Отсканируйте QR у гостя или введите 6 цифр с его экрана")
        }

        Div({ classes(PS.pickupRow) }) {
            Input(InputType.Text) {
                classes(PS.codeInput)
                attr("placeholder", "0000")
                attr("inputmode", "numeric")
                attr("maxlength", "6")
                attr("aria-label", "Код выдачи")
                value(code)
                onInput { ev ->
                    code = ev.value.filter { it.isDigit() }.take(4)
                    result = null
                }
                onKeyDown { if (it.key == "Enter") submit() }
            }
            Button({
                classes(PS.btnBig)
                if (code.length < 4) attr("disabled", "")
                onClick { submit() }
            }) {
                Icon(Ic.check(17))
                Text("Выдать")
            }
        }

        when (val r = result) {
            is PartnerStore.PickupResult.Ok ->
                Div({ classes(PS.note, PS.noteOk) }) {
                    Text("Выдано: ${r.order.id}, ${r.order.customer}. Заказ закрыт.")
                }

            is PartnerStore.PickupResult.Failed ->
                Div({ classes(PS.note, PS.noteErr) }) { Text(r.message) }

            null -> Unit
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Div({ classes(PS.card, PS.cardTight) }) {
        Div({ classes(PS.statNum) }) { Text(value) }
        Div({ classes(PS.statLabel) }) { Text(label) }
    }
}

/** Строка заказа с действиями. */
@Composable
fun OrderRow(store: PartnerStore, order: MerchantOrderDto, showCode: Boolean = true) {
    Div({ classes(PS.row) }) {
        if (showCode) Span({ classes(PS.code) }) { Text(order.pickupCode) }

        Div({ classes(PS.grow) }) {
            Div({ classes(PS.rowTitle) }) { Text(order.customer) }
            Div({ classes(PS.rowSub) }) {
                Text(listOf(order.id, order.window, order.pricePaid.tenge()).joinToString(" · "))
            }
        }

        when (order.status) {
            OrderStatus.ACTIVE -> {
                Button({
                    classes(PS.btn, PS.btnPrimary)
                    onClick { store.confirmPickup(order.pickupCode) {} }
                }) { Text("Выдать") }
                Button({
                    classes(PS.btn, PS.btnGhost)
                    attr("title", "Гость не пришёл до конца окна")
                    onClick { store.markNoShow(order.id) }
                }) { Text("Не пришёл") }
            }

            OrderStatus.PICKED_UP -> Span({ classes(PS.tag, PS.tagDone) }) { Text(order.status.label) }
            OrderStatus.NO_SHOW -> Span({ classes(PS.tag, PS.tagActive) }) { Text(order.status.label) }
            OrderStatus.CANCELLED -> Span({ classes(PS.tag, PS.tagDead) }) { Text(order.status.label) }
        }
    }
}
