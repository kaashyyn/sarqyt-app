package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.PendingPaymentDto
import com.sarqyt.web.i18n.t
import com.sarqyt.web.partner.PS
import com.sarqyt.web.tenge
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * Очередь на выставление счёта.
 *
 * Экран ручного режима: бокс уже отложен за покупателем, счёт в Kaspi Pay
 * выставляет человек, и он же отмечает, что деньги пришли. До этого
 * эндпоинты в API были, а страницы не было — подтверждать приходилось
 * запросом из терминала, то есть с ноутбука, а не от кассы.
 *
 * Здесь ровно то, что нужно, чтобы выставить счёт и не ошибиться: кому,
 * сколько и за что. Телефон — целиком, без маски: по нему и выставляют.
 */
@Composable
fun AdminPaymentsScreen(store: AdminStore) {
    Section {
        H1({ classes(PS.h1) }) { Text(t("Оплаты", "Төлемдер", "Payments")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Выставьте счёт в Kaspi Pay на указанный номер и отметьте оплату. " +
                        "Пока платёж не подтверждён, бокс отложен и не виден на витрине.",
                    "Kaspi Pay-де көрсетілген нөмірге шот шығарып, төлемді белгілеңіз. " +
                        "Төлем расталмайынша, бокс бөлек тұрады және витринада көрінбейді.",
                    "Issue a Kaspi Pay invoice to the phone below and mark it paid. " +
                        "Until then the box is reserved and hidden from the storefront.",
                ),
            )
        }

        Div({ classes(AS.toolbar) }) {
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { store.loadPayments() }
            }) { Text(t("Обновить", "Жаңарту", "Refresh")) }
        }

        Div({ classes(AS.rows); style { property("margin-top", "10px") } }) {
            if (store.payments.isEmpty()) {
                Div({ classes(PS.emptyState) }) {
                    Text(
                        t(
                            "Незакрытых оплат нет.",
                            "Жабылмаған төлем жоқ.",
                            "No payments are waiting.",
                        ),
                    )
                }
            } else {
                store.payments.forEach { PaymentCard(store, it) }
            }
        }
    }
}

@Composable
private fun PaymentCard(store: AdminStore, payment: PendingPaymentDto) {
    var cancelling by remember { mutableStateOf(false) }

    Div({ classes(AS.rowCard) }) {
        Div({ classes(PS.grow) }) {
            // Номер — первым и крупно: с него начинается выставление счёта.
            Div({ classes(PS.rowTitle) }) {
                Span({ classes(AS.mono) }) { Text(payment.customerPhone) }
            }
            Div({ classes(PS.rowSub) }) {
                Text("${payment.customerName} · ${payment.merchant} · ${payment.listingTitle}")
            }
            Div({ classes(PS.rowSub) }) {
                if (payment.expiresInMinutes > 0) {
                    Text(
                        t(
                            "осталось ${payment.expiresInMinutes} мин до возврата бокса",
                            "бокс қайтарылғанға дейін ${payment.expiresInMinutes} мин қалды",
                            "${payment.expiresInMinutes} min before the box returns",
                        ),
                    )
                } else {
                    // Срок вышел — платёж вот-вот снимется фоновой задачей.
                    // Подтверждать такой уже поздно, и это надо видеть.
                    Span({ classes(AS.warn) }) {
                        Text(t("срок вышел", "мерзімі бітті", "expired"))
                    }
                }
            }
        }

        Span({ style { property("font-weight", "800") } }) { Text(payment.amount.tenge()) }

        if (cancelling) {
            Button({
                classes(PS.btn, PS.btnDanger)
                onClick {
                    cancelling = false
                    store.cancelPayment(payment.paymentId)
                }
            }) { Text(t("Точно отменить", "Иә, жою", "Yes, cancel it")) }
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { cancelling = false }
            }) { Text(t("Нет", "Жоқ", "No")) }
        } else {
            // Подтверждение — в одно касание: человек уже видит деньги
            // в Kaspi Pay, и второй вопрос здесь только мешает очереди.
            // Отмена — в два: она забирает у покупателя отложенный бокс.
            Button({
                classes(PS.btn)
                onClick { store.confirmPayment(payment.paymentId) }
            }) { Text(t("Оплата пришла", "Төлем келді", "Payment received")) }
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { cancelling = true }
            }) { Text(t("Не дождались", "Күтпедік", "Not paid")) }
        }
    }
}
