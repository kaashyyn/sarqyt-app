package com.sarqyt.web.partner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.PayoutStatus
import com.sarqyt.model.OrderStatus
import com.sarqyt.web.i18n.t
import com.sarqyt.web.partner.SERVICE_PERCENT
import com.sarqyt.web.i18n.title
import com.sarqyt.web.tenge
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/** Фильтры собираются при отрисовке — их подписи зависят от языка. */
private fun filters(): List<Pair<String, OrderStatus?>> = listOf(
    t("Все", "Барлығы", "All") to null,
    OrderStatus.ACTIVE.title() to OrderStatus.ACTIVE,
    OrderStatus.PICKED_UP.title() to OrderStatus.PICKED_UP,
    OrderStatus.NO_SHOW.title() to OrderStatus.NO_SHOW,
    OrderStatus.CANCELLED.title() to OrderStatus.CANCELLED,
)

@Composable
fun OrdersScreen(store: PartnerStore) {
    var filter by remember { mutableStateOf<OrderStatus?>(null) }
    val list = store.orders.filter { filter == null || it.status == filter }

    Section {
        H1({ classes(PS.h1) }) { Text(t("Заказы", "Тапсырыстар", "Orders")) }
        P({ classes(PS.sub) }) { Text(t("Вся история по вашему заведению", "Мекемеңіз бойынша толық тарих", "Full history for your venue")) }

        Div({ classes(PS.chips); style { property("margin-top", "20px") } }) {
            filters().forEach { (title, status) ->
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
                Div({ classes(PS.emptyState) }) {
                    Text(t("В этой выборке заказов нет.", "Бұл сүзгіде тапсырыс жоқ.", "No orders in this filter."))
                }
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
    val fee = store.serviceFee
    val gross = summary?.gross ?: 0
    val commission = summary?.commission ?: 0

    Section {
        H1({ classes(PS.h1) }) { Text(t("Выплаты", "Төлемдер", "Payouts")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Каждый вечер переводом на счёт заведения",
                    "Күн сайын кешке мекеме шотына аударыммен",
                    "Every evening, transferred to the venue’s bank account",
                ),
            )
        }

        store.payoutsError?.let { message ->
            PartnerLoadError(message, store.loading) { store.refresh() }
            return@Section
        }
        if (summary == null) {
            P({ classes(PS.sub) }) { Text(t("Загружаем выплаты…", "Төлемдер жүктелуде…", "Loading payouts…")) }
            return@Section
        }
        // Без реквизитов перевод сделать некуда, а сумма при этом растёт:
        // на экране выплат это выглядит как «деньги есть, но не приходят».
        // Пусть причина стоит рядом с суммой, а не находится случайно.
        if (store.merchant?.payoutAccount?.filled != true) {
            Div({ classes(PS.card, PS.sectionGap) }) {
                H2({ classes(PS.h2) }) {
                    Text(t("Переводить некуда", "Аударатын жер жоқ", "Nowhere to send it"))
                }
                P({ classes(PS.sub) }) {
                    Text(
                        t(
                            "Укажите счёт ИП или ТОО во вкладке «Профиль» — заработанное копится, но без " +
                                "реквизитов вечерний перевод не уйдёт.",
                            "«Профиль» бөлімінде ЖК немесе ЖШС шотын көрсетіңіз — табыс жиналып жатыр, бірақ " +
                                "деректемелерсіз кешкі аударым жіберілмейді.",
                            "Add your business account on the Profile tab — your earnings are piling up, but " +
                                "without the details the evening transfer cannot go out.",
                        ),
                    )
                }
            }
        }

        Div({ classes(PS.sectionGap, PS.stats) }) {
            // Первым — то, ради чего экран открывают вечером: сколько
            // придёт сегодня. Итог за всё время стоит дальше: он красивее,
            // но на вопрос «пришли ли деньги» не отвечает.
            StatCard((summary?.pending ?: 0).tenge(), t("придёт ближайшим переводом", "жақын аударыммен түседі", "coming in the next transfer"))
            StatCard((summary?.paid ?: 0).tenge(), t("уже перечислено", "аударылып қойды", "already transferred"))
            StatCard(gross.tenge(), t("оплачено покупателями", "сатып алушылар төледі", "paid by buyers"))
            StatCard(
                "−${commission.tenge()}",
                t(
                    "цена за сервис, $SERVICE_PERCENT% с бокса",
                    "сервис бағасы, бокске $SERVICE_PERCENT%",
                    "service price, $SERVICE_PERCENT% per box",
                ),
            )
            StatCard((summary?.closedOrders ?: closed.size).toString(), t("закрытых боксов", "жабылған бокс", "closed boxes"))
        }

        Div({ classes(PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text(t("Переводы", "Аударымдар", "Transfers")) }
            P({ classes(PS.sub) }) {
                Text(
                    t(
                        "Что уже ушло на счёт заведения — сверяйте с выпиской Kaspi",
                        "Мекеме шотына не түскені — Kaspi үзіндісімен салыстырыңыз",
                        "What has already reached your account — check against your Kaspi statement",
                    ),
                )
            }

            Div({ classes(PS.list); style { property("margin-top", "14px") } }) {
                val transfers = summary?.payouts.orEmpty()
                if (transfers.isEmpty()) {
                    Div({ classes(PS.emptyState) }) {
                        Text(
                            t(
                                "Переводов ещё не было. Первый уйдёт вечером того дня, когда закроется первый бокс.",
                                "Әзірге аударым болған жоқ. Алғашқысы бірінші бокс жабылған күні кешке жіберіледі.",
                                "No transfers yet. The first one goes out on the evening your first box closes.",
                            ),
                        )
                    }
                } else {
                    transfers.forEach { payout ->
                        Div({ classes(PS.row) }) {
                            Div({ classes(PS.grow) }) {
                                Div({ classes(PS.rowTitle) }) { Text(payoutDay(payout.paidAt)) }
                                Div({ classes(PS.rowSub) }) {
                                    Text(
                                        t(
                                            "${payout.orders} боксов",
                                            "${payout.orders} бокс",
                                            "${payout.orders} boxes",
                                        ),
                                    )
                                    // Пока перевод не нашёлся в выписке, он
                                    // в пути: заведение сверяется со своим
                                    // банком и должно понимать, почему денег
                                    // там ещё нет.
                                    if (payout.status != PayoutStatus.SETTLED) {
                                        Text(t(" · в пути", " · жолда", " · on the way"))
                                    }
                                }
                            }
                            Span({ style { property("font-weight", "800") } }) { Text(payout.amount.tenge()) }
                        }
                    }
                }
            }
        }

        Div({ classes(PS.card, PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text(t("Как считается", "Қалай есептеледі", "How it adds up")) }
            P({ classes(PS.sub) }) {
                Text(
                    t(
                        "Перевод уходит вечером за тот же день. В сумму попадают выданные боксы и неявки — " +
                            "если гость оплатил и не пришёл, " +
                            "деньги остаются у заведения: еда была собрана и всё равно списана. " +
                            "Отменённые заказы возвращаются гостю и в выплату не входят.",
                        "Аударым сол күні кешке жіберіледі. Сомаға берілген бокстар мен келмеген жағдайлар кіреді — " +
                            "қонақ төлеп келмесе, " +
                            "ақша мекемеде қалады: тағам жиналған және бәрібір есептен шығарылған. " +
                            "Жойылған тапсырыстар қонаққа қайтарылады және төлемге кірмейді.",
                        "The transfer goes out the same evening. The total includes boxes handed over and no-shows — " +
                            "if a guest paid and never came, " +
                            "the money stays with the venue: the food was packed and written off anyway. " +
                            "Cancelled orders are refunded to the guest and are not part of the payout.",
                    ),
                )
            }
        }

        Div({ classes(PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text(t("Закрытые боксы", "Жабылған бокстар", "Closed boxes")) }
            Div({ classes(PS.list); style { property("margin-top", "14px") } }) {
                if (closed.isEmpty()) {
                    Div({ classes(PS.emptyState) }) {
                        Text(t("Пока ни одного закрытого бокса.", "Әзірге жабылған бокс жоқ.", "No closed boxes yet."))
                    }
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
                                Text(o.status.title())
                            }
                            Span({ style { property("font-weight", "800") } }) {
                                Text((o.pricePaid - fee).coerceAtLeast(0).tenge())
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

/**
 * Дата перевода в местном виде: «14 авг, 21:30».
 *
 * Сервер отдаёт UTC, а смотрит на это человек в зале: перевод в часовой
 * пояс делает сам браузер, ему виднее, где сейчас открыт кабинет.
 */
private fun payoutDay(iso: String): String = runCatching {
    formatPayoutDay(iso, com.sarqyt.web.i18n.L.current.code)
}.getOrDefault(iso)

/**
 * Локаль приходит параметром, а не берётся внутри: вставка `js(...)` видит
 * только имена аргументов функции, у локальных значений компилятор имена
 * не гарантирует.
 */
private fun formatPayoutDay(iso: String, locale: String): String =
    js("new Date(iso).toLocaleString(locale,{day:'numeric',month:'short',hour:'2-digit',minute:'2-digit'})") as String
