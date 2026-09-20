package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.MerchantPayoutDto
import com.sarqyt.api.OwedOrderDto
import com.sarqyt.api.PayoutAccountDto
import com.sarqyt.api.PayoutDto
import com.sarqyt.api.PayoutStatus
import com.sarqyt.web.i18n.t
import com.sarqyt.web.i18n.title
import com.sarqyt.api.PAYOUT_KNP
import com.sarqyt.api.payoutKbe
import com.sarqyt.api.payoutPurpose
import com.sarqyt.web.partner.PS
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
 * Вечерний перевод заведениям.
 *
 * Покупатель платит один раз и целиком нам: и цену бокса, и цену за сервис.
 * Значит, доля заведения лежит на нашем счету до тех пор, пока мы её не
 * отправим, — и значит, где-то должен быть список «кому сколько сегодня».
 * Это он.
 *
 * Сервер денег не двигает: платёжка отправляется в банк руками, а кнопка
 * здесь — отметка, что перевод сделан. Автоматический перевод потребовал
 * бы доступа к счёту у веб-сервиса, выставленного в интернет, и одна дыра
 * в нём стоила бы всей кассы разом.
 */
@Composable
fun AdminPayoutsScreen(store: AdminStore) {
    val queue = store.payoutQueue
    var batching by remember { mutableStateOf(false) }

    Section {
        H1({ classes(PS.h1) }) { Text(t("Выплаты", "Төлемдер", "Payouts")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Деньги гостей приходят нам целиком, долг перед заведением — с момента оплаты. " +
                        "Проще всего переводить по каждому заказу кнопкой «Перевёл» в Telegram; «Выплатить всем» соберёт реестр на всех сразу.",
                    "Қонақтардың ақшасы бізге толық түседі, мекемеге қарыз — төлем сәтінен бастап. " +
                        "Әр тапсырысты Telegram-дағы «Аудардым» батырмасымен аудару оңай; «Барлығына төлеу» бәріне тізілім жинайды.",
                    "Guests pay us in full; we owe the venue from the moment of payment. " +
                        "Easiest is to pay per order with the “Paid” button in Telegram; “Pay everyone” builds one registry.",
                ),
            )
        }

        Div({ classes(AS.grid); style { property("margin-top", "16px") } }) {
            Tile(
                (queue?.pendingTotal ?: 0).tenge(),
                t("к переводу заведениям", "мекемелерге аударуға", "to transfer to venues"),
            )
            Tile(
                (queue?.commissionTotal ?: 0).tenge(),
                t("наш сбор по этим заказам", "осы тапсырыстар бойынша біздің алым", "our fee on these orders"),
            )
            Tile(
                (queue?.merchants?.size ?: 0).toString(),
                t("заведений ждут перевода", "мекеме аударымды күтуде", "venues awaiting transfer"),
            )
        }

        Div({ classes(AS.toolbar) }) {
            val payable = queue?.merchants.orEmpty().filter { it.payoutAccount.filled }
            val total = payable.sumOf { it.pending }

            // Кнопка в два касания, как и поштучная: реестр закрепляет за
            // собой заказы всех заведений разом, и промахнуться по ней
            // дороже, чем по одной строке.
            when {
                payable.isEmpty() -> Span({ classes(PS.sub) }) {
                    Text(t("Переводить некому", "Аударатын ешкім жоқ", "No one to pay"))
                }

                batching -> {
                    Button({
                        classes(PS.btn)
                        onClick {
                            batching = false
                            store.payAll()
                        }
                    }) {
                        Text(
                            t(
                                "Да, собрать реестр на ${total.tenge()}",
                                "Иә, ${total.tenge()} тізілімін жинау",
                                "Yes, build a registry for ${total.tenge()}",
                            ),
                        )
                    }
                    Button({
                        classes(PS.btn, PS.btnGhost)
                        onClick { batching = false }
                    }) { Text(t("Нет", "Жоқ", "No")) }
                }

                else -> Button({
                    classes(PS.btn)
                    onClick { batching = true }
                }) {
                    Text(
                        t(
                            "Выплатить всем · ${payable.size} · ${total.tenge()}",
                            "Барлығына төлеу · ${payable.size} · ${total.tenge()}",
                            "Pay everyone · ${payable.size} · ${total.tenge()}",
                        ),
                    )
                }
            }

            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { store.loadPayouts() }
            }) { Text(t("Обновить", "Жаңарту", "Refresh")) }
        }

        Div({ classes(AS.rows); style { property("margin-top", "10px") } }) {
            val queued = queue?.merchants.orEmpty()
            if (queued.isEmpty()) {
                Div({ classes(PS.emptyState) }) {
                    Text(
                        t(
                            "Никому ничего не должны: все закрытые заказы перечислены.",
                            "Ешкімге қарыз жоқ: барлық жабылған тапсырыс аударылған.",
                            "Nothing owed: every closed order has been transferred.",
                        ),
                    )
                }
            } else {
                queued.forEach { PayoutCard(store, it) }
            }
        }

        val owed = queue?.owedOrders.orEmpty()
        if (owed.isNotEmpty()) {
            Div({ classes(PS.sectionGap) }) {
                H2({ classes(PS.h2) }) { Text(t("Долг по заказам", "Тапсырыстар бойынша қарыз", "Owed by order")) }
                P({ classes(PS.sub) }) {
                    Text(
                        t(
                            "Каждый заказ отдельно, старые первыми. «Перевёл» — и заказ уходит из долга; так же закрывают заказ, за который заведению уже заплатили раньше.",
                            "Әр тапсырыс бөлек, ескілері алдымен. «Аудардым» — тапсырыс қарыздан шығады; бұрын төленген тапсырыс та осылай жабылады.",
                            "Each order separately, oldest first. “Paid” removes it from the debt — also for orders the venue was already paid for earlier.",
                        ),
                    )
                }
                Div({ classes(AS.rows); style { property("margin-top", "10px") } }) {
                    owed.forEach { OwedOrderRow(store, it) }
                }
            }
        }

        Div({ classes(PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text(t("Последние переводы", "Соңғы аударымдар", "Recent transfers")) }
            P({ classes(PS.sub) }) {
                Text(
                    t(
                        "По ним сверяются с выпиской по счёту",
                        "Шот бойынша үзіндімен осылар бойынша салыстырылады",
                        "Reconcile these against the bank statement",
                    ),
                )
            }

            Div({ classes(AS.rows); style { property("margin-top", "10px") } }) {
                val recent = queue?.recent.orEmpty()
                if (recent.isEmpty()) {
                    Div({ classes(PS.emptyState) }) {
                        Text(t("Переводов ещё не было.", "Әзірге аударым болған жоқ.", "No transfers yet."))
                    }
                } else {
                    recent.forEach { PayoutRow(store, it) }
                }
            }
        }
    }
}

@Composable
private fun OwedOrderRow(store: AdminStore, order: OwedOrderDto) {
    Div({ classes(AS.rowCard) }) {
        Div({ classes(PS.grow) }) {
            Div({ classes(PS.rowTitle) }) { Text("${order.orderId} · ${order.merchant}") }
            Div({ classes(PS.rowSub) }) {
                Text(
                    t(
                        "оплачен ${humanTime(order.createdAt)} · ${order.status.title()} · заплатили ${order.paid.tenge()}",
                        "төленді ${humanTime(order.createdAt)} · ${order.status.title()} · төледі ${order.paid.tenge()}",
                        "paid ${humanTime(order.createdAt)} · ${order.status.title()} · customer paid ${order.paid.tenge()}",
                    ),
                )
            }
        }
        Span({ style { property("font-weight", "800") } }) { Text(order.amount.tenge()) }
        Button({
            classes(PS.btn)
            onClick { store.payOrder(order.orderId) }
        }) { Text(t("Перевёл", "Аудардым", "Paid")) }
    }
}

@Composable
private fun Tile(value: String, label: String) {
    Div({ classes(AS.tile) }) {
        Div({ classes(AS.tileNum) }) { Text(value) }
        Div({ classes(AS.tileLabel) }) { Text(label) }
    }
}

/**
 * Одно заведение в очереди перевода.
 *
 * Реквизиты правятся прямо здесь, а не в карточке заведения на соседней
 * вкладке: без них перевод не сделать, и узнаётся это ровно в тот момент,
 * когда деньги собрались отправить. Уходить за ними на другой экран —
 * верный способ забыть, на ком остановился.
 */
@Composable
private fun PayoutCard(store: AdminStore, row: MerchantPayoutDto) {
    var confirming by remember(row.merchantId) { mutableStateOf(false) }
    // Поля реквизитов открыты сами, пока счёта нет: это не настройка,
    // а препятствие к сегодняшнему переводу.
    var editing by remember(row.merchantId) { mutableStateOf(!row.payoutAccount.filled) }
    var iban by remember(row.merchantId) { mutableStateOf(row.payoutAccount.iban) }
    var bic by remember(row.merchantId) { mutableStateOf(row.payoutAccount.bic) }
    var bin by remember(row.merchantId) { mutableStateOf(row.payoutAccount.bin) }
    var payee by remember(row.merchantId) { mutableStateOf(row.payoutAccount.name) }

    Div({ classes(AS.rowCard) }) {
        Div({ classes(PS.grow) }) {
            Div({ classes(PS.rowTitle) }) { Text(row.name) }
            Div({ classes(PS.rowSub) }) {
                Text(
                    t(
                        "${row.city} · ${row.orders} оплаченных заказов · наш сбор ${row.commission.tenge()}",
                        "${row.city} · ${row.orders} төленген тапсырыс · біздің алым ${row.commission.tenge()}",
                        "${row.city} · ${row.orders} paid orders · our fee ${row.commission.tenge()}",
                    ),
                )
            }
            row.since?.let { since ->
                Div({ classes(PS.rowSub) }) {
                    Text(
                        t(
                            "копится с ${humanTime(since)}",
                            "${humanTime(since)} бастап жиналуда",
                            "accruing since ${humanTime(since)}",
                        ),
                    )
                }
            }

            if (editing) {
                Div({ classes(PS.priceOwn) }) {
                    Field(t("Счёт (IBAN)", "Шот (IBAN)", "Account (IBAN)"), "KZ00 000 0000 0000 0000", "320px", iban) { iban = it }
                    Field(t("БИК", "БСК", "BIC"), "CASPKZKA", "140px", bic) { bic = it }
                    Field(t("БИН/ИИН", "БСН/ЖСН", "BIN/IIN"), "000000000000", "160px", bin) { bin = it }
                    Field(t("Получатель", "Алушы", "Recipient"), t("ИП Асанов А.", "ЖК Асанов А.", "Asanov A."), "240px", payee) { payee = it }
                    Button({
                        classes(PS.btn, PS.btnGhost)
                        onClick {
                            store.setPayoutAccount(
                                row.merchantId,
                                PayoutAccountDto(iban = iban, bic = bic, bin = bin, name = payee),
                            )
                            editing = false
                        }
                    }) { Text(t("Сохранить", "Сақтау", "Save")) }
                }
            } else {
                Div({ classes(PS.rowSub) }) {
                    // Реквизиты одной строкой и моноширинно: вечером их
                    // отсюда копируют в банк, и разглядывать их приходится
                    // знак за знаком.
                    Span({ classes(AS.mono) }) {
                        Text("${row.payoutAccount.iban} · ${row.payoutAccount.bic} · ${row.payoutAccount.bin} · ${row.payoutAccount.name}")
                    }
                    // КНП, КБе и назначение — то, что банк спросит при ручном
                    // переводе. Те же значения уходят в файл реестра.
                    Div({ classes(AS.mono) }) {
                        Text("КНП $PAYOUT_KNP · КБе ${payoutKbe(row.payoutAccount.bin)}")
                    }
                    Div({ classes(AS.mono) }) {
                        Text(t("Назначение: ", "Төлем мақсаты: ", "Purpose: ") + payoutPurpose(row.orders))
                    }
                    Text(" ")
                    Button({
                        classes(PS.btn, PS.btnGhost)
                        onClick { editing = true }
                    }) { Text(t("Изменить реквизиты", "Деректемелерді өзгерту", "Change details")) }
                }
            }
        }

        Span({ style { property("font-weight", "800") } }) { Text(row.pending.tenge()) }

        when {
            // Перевести некуда: кнопка есть, но нажимать её нельзя —
            // отметка о переводе без перевода хуже, чем его отсутствие.
            !row.payoutAccount.filled -> Span({ classes(AS.warn) }) {
                Text(t("нет реквизитов для перевода", "аудару деректемелері жоқ", "no payout details"))
            }

            confirming -> {
                Button({
                    classes(PS.btn)
                    onClick {
                        confirming = false
                        store.payMerchant(row.merchantId)
                    }
                }) {
                    Text(
                        t(
                            "Да, отправил ${row.pending.tenge()}",
                            "Иә, ${row.pending.tenge()} жібердім",
                            "Yes, sent ${row.pending.tenge()}",
                        ),
                    )
                }
                Button({
                    classes(PS.btn, PS.btnGhost)
                    onClick { confirming = false }
                }) { Text(t("Нет", "Жоқ", "No")) }
            }

            // В два касания: первое нажатие закрывает заказы деньгами,
            // и отменить его нечем — обратной кнопки «перевод не ушёл»
            // здесь нет, потому что и в банке её тоже нет.
            else -> Button({
                classes(PS.btn)
                onClick { confirming = true }
            }) { Text(t("Перечислил", "Аудардым", "Transferred")) }
        }
    }
}

/**
 * Один перевод в истории — и то, что с ним можно сделать дальше.
 *
 * Кнопки здесь идут по пути денег: реестр собран → отдан банку → нашёлся
 * в выписке. Возврат стоит рядом на каждом шаге, потому что банк может
 * вернуть платёж на любом из них, и это единственное действие, которое
 * возвращает заказы в очередь.
 */
@Composable
private fun PayoutRow(store: AdminStore, payout: PayoutDto) {
    Div({ classes(AS.rowCard) }) {
        Div({ classes(PS.grow) }) {
            Div({ classes(PS.rowTitle) }) {
                Text(payout.merchant)
                Text(" ")
                Span({ classes(if (payout.status == PayoutStatus.RETURNED) AS.warn else PS.rowSub) }) {
                    Text(statusLabel(payout.status))
                }
            }
            Div({ classes(PS.rowSub) }) {
                Text(
                    t(
                        "${humanTime(payout.paidAt)} · ${payout.orders} заказов · на ${payout.destination} (${payout.destinationName})",
                        "${humanTime(payout.paidAt)} · ${payout.orders} тапсырыс · ${payout.destination} шотына (${payout.destinationName})",
                        "${humanTime(payout.paidAt)} · ${payout.orders} orders · to ${payout.destination} (${payout.destinationName})",
                    ),
                )
            }
            if (payout.note.isNotBlank()) {
                Div({ classes(PS.rowSub) }) { Text(payout.note) }
            }
        }
        Span({ style { property("font-weight", "800") } }) { Text(payout.amount.tenge()) }

        // Файл забирают повторно чаще, чем кажется: банк не принял с
        // первого раза, браузер потерял загрузку, реестр собрали с
        // телефона, а грузят с компьютера.
        if (payout.batchId.isNotBlank()) {
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { store.downloadRegistry(payout.batchId) }
            }) { Text(t("Реестр", "Тізілім", "Registry")) }
        }

        when (payout.status) {
            PayoutStatus.PENDING -> {
                Button({
                    classes(PS.btn)
                    onClick { store.setPayoutStatus(payout.id, PayoutStatus.SENT) }
                }) { Text(t("Отдал банку", "Банкке бердім", "Handed to bank")) }
                ReturnButton(store, payout)
            }

            PayoutStatus.SENT -> {
                Button({
                    classes(PS.btn)
                    onClick { store.setPayoutStatus(payout.id, PayoutStatus.SETTLED) }
                }) { Text(t("Есть в выписке", "Үзіндіде бар", "In the statement")) }
                ReturnButton(store, payout)
            }

            // Сошедшийся перевод можно только вернуть — и то лишь потому,
            // что банк иногда возвращает деньги после того, как строка
            // уже нашлась в выписке.
            PayoutStatus.SETTLED -> ReturnButton(store, payout)

            PayoutStatus.RETURNED -> Span({ classes(PS.rowSub) }) {
                Text(
                    t(
                        "заказы вернулись в очередь",
                        "тапсырыстар кезекке оралды",
                        "orders are back in the queue",
                    ),
                )
            }
        }
    }
}

/** Возврат — в два касания: он отменяет чужую выплату, а не свою пометку. */
@Composable
private fun ReturnButton(store: AdminStore, payout: PayoutDto) {
    var confirming by remember(payout.id) { mutableStateOf(false) }

    if (confirming) {
        Button({
            classes(PS.btn, PS.btnGhost)
            onClick {
                confirming = false
                store.setPayoutStatus(payout.id, PayoutStatus.RETURNED)
            }
        }) { Text(t("Да, вернулся", "Иә, қайтты", "Yes, returned")) }
        Button({
            classes(PS.btn, PS.btnGhost)
            onClick { confirming = false }
        }) { Text(t("Нет", "Жоқ", "No")) }
    } else {
        Button({
            classes(PS.btn, PS.btnGhost)
            onClick { confirming = true }
        }) { Text(t("Вернулся", "Қайтты", "Returned")) }
    }
}

private fun statusLabel(status: PayoutStatus): String = when (status) {
    PayoutStatus.PENDING -> t("в реестре", "тізілімде", "in registry")
    PayoutStatus.SENT -> t("в банке", "банкте", "at the bank")
    PayoutStatus.SETTLED -> t("в выписке", "үзіндіде", "settled")
    PayoutStatus.RETURNED -> t("вернулся", "қайтты", "returned")
}

/** Одно поле реквизитов: подпись живёт в placeholder — строка и так тесная. */
@Composable
private fun Field(label: String, hint: String, width: String, value: String, onChange: (String) -> Unit) {
    Input(InputType.Text) {
        classes(PS.field)
        style { property("max-width", width) }
        attr("placeholder", hint)
        attr("aria-label", label)
        attr("spellcheck", "false")
        value(value)
        onInput { onChange(it.value) }
    }
}
