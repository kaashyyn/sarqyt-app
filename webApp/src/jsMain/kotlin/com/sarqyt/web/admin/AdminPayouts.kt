package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.MerchantPayoutDto
import com.sarqyt.api.PayoutAccountDto
import com.sarqyt.api.PayoutDto
import com.sarqyt.web.i18n.t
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

    Section {
        H1({ classes(PS.h1) }) { Text(t("Выплаты", "Төлемдер", "Payouts")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Деньги гостей приходят нам целиком. Вечером переведите заведению его долю в Kaspi " +
                        "и отметьте перевод здесь — заказы закроются, а цена за сервис останется у нас.",
                    "Қонақтардың ақшасы бізге толық түседі. Кешке мекемеге оның үлесін Kaspi арқылы аударып, " +
                        "мұнда белгілеңіз — тапсырыстар жабылады, сервис бағасы бізде қалады.",
                    "Guests pay us in full. In the evening transfer the venue’s share in Kaspi and record it " +
                        "here — the orders close and the service price stays with us.",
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
                t("наша доля по этим заказам", "осы тапсырыстар бойынша біздің үлес", "our share on these orders"),
            )
            Tile(
                (queue?.merchants?.size ?: 0).toString(),
                t("заведений ждут перевода", "мекеме аударымды күтуде", "venues awaiting transfer"),
            )
        }

        Div({ classes(AS.toolbar) }) {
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
                    recent.forEach { PayoutRow(it) }
                }
            }
        }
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
                        "${row.city} · ${row.orders} закрытых заказов · наша доля ${row.commission.tenge()}",
                        "${row.city} · ${row.orders} жабылған тапсырыс · біздің үлес ${row.commission.tenge()}",
                        "${row.city} · ${row.orders} closed orders · our share ${row.commission.tenge()}",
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

@Composable
private fun PayoutRow(payout: PayoutDto) {
    Div({ classes(AS.rowCard) }) {
        Div({ classes(PS.grow) }) {
            Div({ classes(PS.rowTitle) }) { Text(payout.merchant) }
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
    }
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
