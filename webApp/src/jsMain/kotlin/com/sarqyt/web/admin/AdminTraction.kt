package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.ProductTraction
import com.sarqyt.api.SocialNetwork
import com.sarqyt.api.SocialSnapshotDto
import com.sarqyt.api.SocialSnapshotRequest
import com.sarqyt.api.SocialTraction
import com.sarqyt.api.TractionDay
import com.sarqyt.api.TractionFunnel
import com.sarqyt.web.grouped
import com.sarqyt.web.i18n.t
import com.sarqyt.web.partner.PS
import com.sarqyt.web.tenge
import kotlin.js.Date
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * Трекшн: один экран, который показывают инвестору.
 *
 * Отдельно от обзора намеренно. Обзор отвечает на вопрос «всё ли живо
 * прямо сейчас» — там сервер, ошибки и сегодняшние деньги. Здесь ответ
 * на другой вопрос, «растём ли мы», и потому всё считается за месяцы,
 * а не за сутки: люди, заказы, заведения, воронка и соцсети рядом,
 * чтобы рост одного было видно на фоне остального.
 *
 * Цифры соцсетей вводятся руками — см. [SocialBlock].
 */
@Composable
fun AdminTractionScreen(store: AdminStore) {
    val data = store.traction

    Section {
        H1({ classes(PS.h1) }) { Text(t("Трекшн", "Трекшн", "Traction")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Рост за всё время: люди, деньги, заведения и соцсети на одном экране. Считается по всей истории, поэтому обновляется по кнопке, а не само.",
                    "Бүкіл уақыттағы өсу: адамдар, ақша, мекемелер және әлеуметтік желілер бір экранда. Бүкіл тарих бойынша есептеледі, сондықтан өзі емес, түйме арқылы жаңарады.",
                    "Growth over all time: people, money, venues and social media on one screen. Computed over the whole history, so it refreshes on demand rather than by itself.",
                ),
            )
        }

        if (data == null) {
            Div({ classes(PS.emptyState); style { property("margin-top", "22px") } }) {
                Text(t("Считаем показатели…", "Көрсеткіштер есептелуде…", "Crunching the numbers…"))
            }
            return@Section
        }

        PeopleBlock(data.product)
        GrowthChart(data.daily)
        MoneyBlock(data.product)
        VenuesBlock(data.product)
        FunnelBlock(data.funnel)
        SocialBlock(store, data.social)

        Div({ style { property("margin-top", "18px") } }) {
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { store.loadTraction() }
            }) { Text(t("Пересчитать", "Қайта есептеу", "Recalculate")) }
        }
    }
}

// ── Люди ─────────────────────────────────────────────────────

@Composable
private fun PeopleBlock(p: ProductTraction) {
    Div({ classes(PS.sectionGap) }) {
        H2({ classes(PS.h2) }) { Text(t("Люди", "Адамдар", "People")) }
        Div({ classes(AS.grid); style { property("margin-top", "12px") } }) {
            StatTile(
                p.usersTotal.grouped(),
                t("покупателей всего", "барлық сатып алушы", "customers in total"),
                t("без удалённых аккаунтов", "жойылған аккаунттарсыз", "deleted accounts excluded"),
            )
            StatTile(
                "+${p.usersMonth.grouped()}",
                t("за 30 дней", "30 күнде", "over 30 days"),
                t(
                    "за неделю +${p.usersWeek}, сегодня +${p.usersToday}",
                    "аптасына +${p.usersWeek}, бүгін +${p.usersToday}",
                    "+${p.usersWeek} this week, +${p.usersToday} today",
                ),
                accent = if (p.usersMonth > 0) AS.ok else null,
            )
            StatTile(
                p.mau.grouped(),
                "MAU",
                t("заходили за 30 дней", "30 күнде кірді", "opened the app within 30 days"),
            )
            StatTile(
                p.wau.grouped(),
                "WAU",
                t("заходили за неделю", "апта ішінде кірді", "opened the app this week"),
            )
            StatTile(
                p.dau.grouped(),
                "DAU",
                t("заходили за сутки", "тәулік ішінде кірді", "opened the app today"),
            )
            // Отношение дневной аудитории к месячной — то, насколько
            // приложением пользуются, а не сколько раз его поставили.
            StatTile(
                pct(p.dau, p.mau),
                t("липкость", "жабысқақтық", "stickiness"),
                "DAU / MAU",
            )
        }
    }
}

// ── График за месяц ──────────────────────────────────────────

private enum class Metric { USERS, ORDERS, GMV }

/**
 * Месяц по дням.
 *
 * Одно и то же место под три величины, а не три графика подряд: ищут
 * здесь не форму кривой, а ответ «стало больше или нет», и переключать
 * величину в одной рамке легче, чем сравнивать три картинки глазами.
 */
@Composable
private fun GrowthChart(daily: List<TractionDay>) {
    var metric by remember { mutableStateOf(Metric.USERS) }
    if (daily.isEmpty()) return

    val values = daily.map {
        when (metric) {
            Metric.USERS -> it.users
            Metric.ORDERS -> it.orders
            Metric.GMV -> it.gmv
        }
    }
    val peak = values.max()
    val total = values.sum()

    Div({ classes(PS.sectionGap) }) {
        H2({ classes(PS.h2) }) { Text(t("Месяц по дням", "Ай күндер бойынша", "The month, day by day")) }

        Div({ classes(PS.card); style { property("margin-top", "12px") } }) {
            Div({ classes(PS.chips) }) {
                MetricChip(t("Регистрации", "Тіркелулер", "Sign-ups"), metric == Metric.USERS) { metric = Metric.USERS }
                MetricChip(t("Заказы", "Тапсырыстар", "Orders"), metric == Metric.ORDERS) { metric = Metric.ORDERS }
                MetricChip(t("Деньги", "Ақша", "Money"), metric == Metric.GMV) { metric = Metric.GMV }
            }

            Div({ classes(AS.spark) }) {
                daily.forEachIndexed { i, day ->
                    val value = values[i]
                    val height = if (peak == 0) 0 else value * 100 / peak
                    Div({
                        classes(AS.sparkBar)
                        // Пустые дни тоже занимают место: месяц без
                        // единой регистрации должен быть виден как
                        // ровная линия, а не как дырка в графике.
                        style { property("height", "${maxOf(height, 2)}%") }
                        attr("title", "${day.date} · ${format(value, metric)}")
                    })
                }
            }
            Div({ classes(AS.sparkAxis) }) {
                Span { Text(daily.first().date) }
                Span {
                    Text(
                        t("всего ", "барлығы ", "total ") + format(total, metric) +
                            t(" · пик ", " · шыңы ", " · peak ") + format(peak, metric),
                    )
                }
                Span { Text(t("сегодня", "бүгін", "today")) }
            }
        }
    }
}

@Composable
private fun MetricChip(label: String, on: Boolean, onSelect: () -> Unit) {
    Button({
        if (on) classes(PS.chip, PS.chipOn) else classes(PS.chip)
        onClick { onSelect() }
    }) { Text(label) }
}

private fun format(value: Int, metric: Metric): String =
    if (metric == Metric.GMV) value.tenge() else value.grouped()

// ── Деньги ───────────────────────────────────────────────────

@Composable
private fun MoneyBlock(p: ProductTraction) {
    Div({ classes(PS.sectionGap) }) {
        H2({ classes(PS.h2) }) { Text(t("Деньги", "Ақша", "Money")) }
        Div({ classes(AS.grid); style { property("margin-top", "12px") } }) {
            StatTile(
                p.gmvTotal.tenge(),
                "GMV",
                t("оплачено за всё время", "бүкіл уақытта төленді", "paid over all time"),
            )
            StatTile(
                p.feeTotal.tenge(),
                t("наш сбор", "біздің алым", "our fee"),
                t(
                    "заведениям — ${(p.gmvTotal - p.feeTotal).tenge()}",
                    "мекемелерге — ${(p.gmvTotal - p.feeTotal).tenge()}",
                    "to venues — ${(p.gmvTotal - p.feeTotal).tenge()}",
                ),
            )
            StatTile(
                p.gmvMonth.tenge(),
                t("GMV за 30 дней", "30 күндегі GMV", "GMV over 30 days"),
                t(
                    "наш сбор — ${p.feeMonth.tenge()}",
                    "біздің алым — ${p.feeMonth.tenge()}",
                    "our fee — ${p.feeMonth.tenge()}",
                ),
            )
            StatTile(
                p.ordersTotal.grouped(),
                t("заказов всего", "барлық тапсырыс", "orders in total"),
                t(
                    "за 30 дней ${p.ordersMonth}, за неделю ${p.ordersWeek}",
                    "30 күнде ${p.ordersMonth}, аптасына ${p.ordersWeek}",
                    "${p.ordersMonth} in 30 days, ${p.ordersWeek} this week",
                ),
            )
            StatTile(
                p.avgCheck.tenge(),
                t("средний чек", "орташа чек", "average order"),
                t("вместе со сбором", "алыммен бірге", "fee included"),
            )
            // Повторная покупка — единственное здесь, что нельзя купить
            // рекламой: человек вернулся, потому что в первый раз
            // получилось хорошо.
            StatTile(
                value = pct(p.repeatBuyers, p.buyers),
                label = t("возвращаются", "қайта оралады", "come back"),
                hint = t(
                    "${p.repeatBuyers} из ${p.buyers} покупателей заказали второй раз",
                    "${p.buyers} сатып алушының ${p.repeatBuyers}-і екінші рет тапсырыс берді",
                    "${p.repeatBuyers} of ${p.buyers} customers ordered twice",
                ),
                accent = if (p.repeatBuyers > 0) AS.ok else null,
            )
            StatTile(
                p.savedMoney.tenge(),
                t("сэкономили людям", "адамдарға үнемдеді", "saved for people"),
                t("разница с обычной ценой", "әдеттегі бағадан айырма", "against the regular price"),
            )
            StatTile(
                "${p.savedCo2Kg.grouped()} " + t("кг", "кг", "kg"),
                t("CO₂ не выброшено", "CO₂ шығарылмады", "CO₂ avoided"),
                t("по весу спасённой еды", "құтқарылған тамақ салмағы бойынша", "by weight of rescued food"),
            )
        }
    }
}

// ── Заведения ────────────────────────────────────────────────

@Composable
private fun VenuesBlock(p: ProductTraction) {
    Div({ classes(PS.sectionGap) }) {
        H2({ classes(PS.h2) }) { Text(t("Заведения", "Мекемелер", "Venues")) }
        Div({ classes(AS.grid); style { property("margin-top", "12px") } }) {
            StatTile(
                "${p.merchantsActive}/${p.merchantsTotal}",
                t("подключено", "қосылған", "connected"),
                t("включено из всех заведённых", "барлығының ішінде қосулы", "enabled out of all"),
            )
            StatTile(
                p.merchantsSelling.toString(),
                t("что-то продали", "бірдеңе сатты", "made a sale"),
                t(
                    "у остальных заказов не было ни разу",
                    "қалғандарында тапсырыс мүлде болмады",
                    "the rest have had no orders at all",
                ),
            )
            StatTile(
                value = p.applicationsPending.toString(),
                label = t("заявок ждут", "өтінім күтуде", "applications waiting"),
                hint = t("их рассматривает человек", "оларды адам қарайды", "a human reviews them"),
                accent = if (p.applicationsPending > 0) AS.warn else null,
            )
            StatTile(
                p.bagsLeft.toString(),
                t("боксов на витрине", "витринадағы бокстар", "boxes on the storefront"),
                t(
                    "в ${p.listingsActive} активных предложениях",
                    "${p.listingsActive} белсенді ұсыныста",
                    "across ${p.listingsActive} active offers",
                ),
            )
        }
    }
}

// ── Воронка ──────────────────────────────────────────────────

/**
 * Путь до второго заказа.
 *
 * Установок здесь нет: их отдают только кабинеты сторов, и подставлять
 * оттуда число руками значило бы смешать измеренное с переписанным.
 * Воронка начинается с того, что видит сервер.
 */
@Composable
private fun FunnelBlock(f: TractionFunnel) {
    Div({ classes(PS.sectionGap) }) {
        H2({ classes(PS.h2) }) { Text(t("Воронка", "Шұңғыма", "Funnel")) }

        Div({ classes(PS.card); style { property("margin-top", "12px") } }) {
            Div({ classes(PS.rowTitle) }) { Text(t("Все покупатели", "Барлық сатып алушылар", "All customers")) }
            FunnelStep(t("Завели аккаунт", "Аккаунт ашты", "Created an account"), f.users, f.users)
            FunnelStep(t("Сделали первый заказ", "Бірінші тапсырыс берді", "Made a first order"), f.firstOrder, f.users)
            FunnelStep(t("Вернулись за вторым", "Екіншісіне оралды", "Came back for a second"), f.secondOrder, f.users)
        }

        Div({ classes(PS.card); style { property("margin-top", "12px") } }) {
            Div({ classes(PS.rowTitle) }) { Text(t("Пришедшие от блогеров", "Блогерлерден келгендер", "Brought by creators")) }
            FunnelStep(t("Перешли по ссылке", "Сілтеме арқылы өтті", "Followed the link"), f.referralClicks, f.referralClicks)
            FunnelStep(t("Завели аккаунт", "Аккаунт ашты", "Created an account"), f.referredUsers, f.referralClicks)
            FunnelStep(t("Сделали заказ", "Тапсырыс берді", "Placed an order"), f.referredBuyers, f.referralClicks)
            P({
                style { property("margin-top", "10px"); property("font-size", "13px"); property("opacity", "0.7") }
            }) {
                Text(
                    t(
                        "Клики считаются все, вместе с ботами, которые открывают превью ссылки: отличить их от людей надёжно нельзя.",
                        "Кликтер түгел саналады, сілтеме алдын ала қарауын ашатын боттармен бірге: оларды адамдардан сенімді ажырату мүмкін емес.",
                        "Every click counts, bots that unfurl link previews included: telling them from people reliably is not possible.",
                    ),
                )
            }
        }
    }
}

@Composable
private fun FunnelStep(label: String, value: Int, of: Int) {
    Div({ classes(AS.funnelStep) }) {
        Div({ classes(AS.funnelHead) }) {
            Span { Text(label) }
            Span { Text("${value.grouped()} · ${pct(value, of)}") }
        }
        Div({ classes(AS.funnelBar) }) {
            Div({
                classes(AS.funnelFill)
                style { property("width", if (of == 0) "0%" else "${value * 100 / of}%") }
            })
        }
    }
}

// ── Соцсети ──────────────────────────────────────────────────

/**
 * Инстаграм, ТикТок и Threads: цифры вводятся руками.
 *
 * У всех трёх есть официальные API, но каждый требует бизнес-аккаунта,
 * приложения у платформы и ревью — ради одного числа, которое меняется
 * раз в сутки. Пока сетей три, а замеры делают раз в неделю, переписать
 * подписчиков из приложения дешевле, чем держать три интеграции.
 */
@Composable
private fun SocialBlock(store: AdminStore, social: List<SocialTraction>) {
    Div({ classes(PS.sectionGap) }) {
        H2({ classes(PS.h2) }) { Text(t("Соцсети", "Әлеуметтік желілер", "Social media")) }
        P({ classes(PS.sub); style { property("margin-top", "6px") } }) {
            Text(
                t(
                    "Замеры вводятся руками: открыли статистику в приложении сети и перенесли числа сюда. Один замер на сеть в день, повторный за ту же дату переписывает прежний.",
                    "Өлшемдер қолмен енгізіледі: желі қосымшасындағы статистиканы ашып, сандарды осында көшіресіз. Күніне бір өлшем, сол күнге қайта енгізу алдыңғысын ауыстырады.",
                    "Snapshots are entered by hand: open the network's own stats and copy the numbers here. One snapshot per network per day; entering it again overwrites the previous one.",
                ),
            )
        }

        Div({ classes(AS.grid); style { property("margin-top", "12px") } }) {
            social.forEach { network ->
                val followers = network.latest?.followers ?: 0
                val delta = followers - (network.previous?.followers ?: followers)
                StatTile(
                    value = followers.grouped(),
                    label = network.network.title() +
                        (network.network.handle()?.let { " · $it" } ?: ""),
                    hint = when {
                        network.latest == null -> t("замеров ещё нет", "әлі өлшем жоқ", "no snapshots yet")
                        network.previous == null -> t(
                            "первый замер, ${network.latest!!.date}",
                            "алғашқы өлшем, ${network.latest!!.date}",
                            "first snapshot, ${network.latest!!.date}",
                        )
                        else -> t(
                            "${signed(delta)} с ${network.previous!!.date}",
                            "${network.previous!!.date} бері ${signed(delta)}",
                            "${signed(delta)} since ${network.previous!!.date}",
                        )
                    },
                    accent = when {
                        delta > 0 -> AS.ok
                        delta < 0 -> AS.crit
                        else -> null
                    },
                )
            }
        }

        SocialForm(store)

        social.forEach { network -> SocialCard(store, network) }
    }
}

/**
 * Сеть целиком: наш аккаунт, график подписчиков и все замеры.
 *
 * Карточка рисуется даже без единого замера — ради ссылки на аккаунт.
 * Числа переносят руками из приложения сети, и открывать её лучше
 * отсюда, чем искать в поиске: в поиске находится и чужой «sarqyt».
 */
@Composable
private fun SocialCard(store: AdminStore, data: SocialTraction) {
    val peak = data.history.maxOfOrNull { it.followers } ?: 0

    Div({ classes(PS.card, PS.cardTight); style { property("margin-top", "12px") } }) {
        Div({ classes(PS.rowTitle) }) { Text(data.network.title()) }
        Div({ classes(PS.rowSub) }) {
            val handle = data.network.handle()
            val url = data.network.url()
            if (handle != null && url != null) {
                A(href = url, attrs = {
                    attr("target", "_blank")
                    attr("rel", "noopener noreferrer")
                }) { Text(handle) }
            } else {
                Text(
                    t(
                        "Аккаунт ещё не заведён — цифры можно записывать заранее.",
                        "Аккаунт әлі ашылмаған — сандарды алдын ала жазуға болады.",
                        "No account yet — the numbers can still be recorded.",
                    ),
                )
            }
        }

        if (data.history.isEmpty()) {
            Div({ style { property("margin-top", "10px"); property("font-size", "13px"); property("opacity", "0.7") } }) {
                Text(
                    t(
                        "Замеров ещё нет. Откройте статистику аккаунта и запишите первый — график появится с третьего.",
                        "Әлі өлшем жоқ. Аккаунт статистикасын ашып, алғашқысын жазыңыз — график үшіншісінен бастап шығады.",
                        "No snapshots yet. Open the account's own stats and record the first one — the chart appears from the third.",
                    ),
                )
            }
            return@Div
        }

        Div({ classes(AS.spark) }) {
            data.history.forEach { snapshot ->
                Div({
                    classes(AS.sparkBar)
                    style { property("height", if (peak == 0) "2%" else "${maxOf(snapshot.followers * 100 / peak, 2)}%") }
                    attr("title", "${snapshot.date} · ${snapshot.followers.grouped()}")
                })
            }
        }

        data.history.reversed().forEach { snapshot -> SocialRow(store, snapshot) }
    }
}

@Composable
private fun SocialRow(store: AdminStore, snapshot: SocialSnapshotDto) {
    Div({ classes(AS.kv) }) {
        Span({ classes(AS.kvKey, AS.mono) }) { Text(snapshot.date) }
        Span({ classes(AS.kvVal) }) {
            Text(
                listOfNotNull(
                    t(
                        "${snapshot.followers.grouped()} подписчиков",
                        "${snapshot.followers.grouped()} жазылушы",
                        "${snapshot.followers.grouped()} followers",
                    ),
                    snapshot.reach.takeIf { it > 0 }?.let {
                        t("охват ${it.grouped()}", "қамту ${it.grouped()}", "reach ${it.grouped()}")
                    },
                    snapshot.views.takeIf { it > 0 }?.let {
                        t("просмотров ${it.grouped()}", "${it.grouped()} қаралым", "${it.grouped()} views")
                    },
                    snapshot.posts.takeIf { it > 0 }?.let {
                        t("постов ${it}", "${it} пост", "${it} posts")
                    },
                    snapshot.note.takeIf { it.isNotBlank() },
                ).joinToString(" · "),
            )
            Button({
                classes(PS.btn, PS.btnGhost)
                style { property("margin-left", "10px"); property("padding", "2px 10px") }
                onClick { store.deleteSocial(snapshot.network, snapshot.date) }
            }) { Text(t("Удалить", "Жою", "Delete")) }
        }
    }
}

@Composable
private fun SocialForm(store: AdminStore) {
    var network by remember { mutableStateOf(SocialNetwork.INSTAGRAM) }
    var date by remember { mutableStateOf(todayIso()) }
    var followers by remember { mutableStateOf("") }
    var reach by remember { mutableStateOf("") }
    var views by remember { mutableStateOf("") }
    var posts by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    val ready = date.isNotBlank() && followers.isNotBlank() && !store.socialSaving

    Div({ classes(PS.card, PS.cardTight); style { property("margin-top", "12px") } }) {
        Div({ classes(PS.rowTitle) }) { Text(t("Новый замер", "Жаңа өлшем", "New snapshot")) }

        FormLabel(t("Сеть", "Желі", "Network"))
        Div({ classes(PS.chips) }) {
            SocialNetwork.entries.forEach { entry ->
                MetricChip(entry.title(), entry == network) { network = entry }
            }
        }

        FormField(t("Дата замера, ГГГГ-ММ-ДД", "Өлшем күні, ЖЖЖЖ-АА-КК", "Snapshot date, YYYY-MM-DD"), date) { date = it }
        NumberField(t("Подписчиков", "Жазылушылар", "Followers"), followers) { followers = it }
        NumberField(
            t("Охват за период · необязательно", "Кезеңдегі қамту · міндетті емес", "Reach for the period · optional"),
            reach,
        ) { reach = it }
        NumberField(
            t("Просмотров · необязательно", "Қаралым · міндетті емес", "Views · optional"),
            views,
        ) { views = it }
        NumberField(
            t("Постов за период · необязательно", "Кезеңдегі пост саны · міндетті емес", "Posts for the period · optional"),
            posts,
        ) { posts = it }
        FormField(
            t("Заметка: что выложили, что выстрелило", "Жазба: не жарияланды, не атылды", "Note: what went out, what worked"),
            note,
        ) { note = it }

        Div({ style { property("margin-top", "12px") } }) {
            Button({
                classes(PS.btn, PS.btnPrimary)
                if (!ready) attr("disabled", "")
                onClick {
                    store.saveSocial(
                        SocialSnapshotRequest(
                            network = network,
                            date = date.trim(),
                            followers = followers.toIntOrNull() ?: 0,
                            reach = reach.toIntOrNull() ?: 0,
                            views = views.toIntOrNull() ?: 0,
                            posts = posts.toIntOrNull() ?: 0,
                            note = note.trim(),
                        ),
                    ) {
                        followers = ""; reach = ""; views = ""; posts = ""; note = ""
                    }
                }
            }) {
                Text(
                    if (store.socialSaving) t("Сохраняем…", "Сақталуда…", "Saving…")
                    else t("Записать замер", "Өлшемді жазу", "Record snapshot"),
                )
            }
        }
    }
}

/** Поле для числа: лишние символы отсекаются при вводе, а не при отправке. */
@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit) {
    FormField(label, value) { raw -> onChange(raw.filter { it.isDigit() }.take(9)) }
}

// ── Мелочи ───────────────────────────────────────────────────

@Composable
private fun StatTile(value: String, label: String, hint: String? = null, accent: String? = null) {
    Div({ classes(AS.tile) }) {
        Div({ if (accent != null) classes(AS.tileNum, accent) else classes(AS.tileNum) }) { Text(value) }
        Div({ classes(AS.tileLabel) }) { Text(label) }
        hint?.let { Div({ classes(AS.tileHint) }) { Text(it) } }
    }
}

private fun SocialNetwork.title(): String = when (this) {
    SocialNetwork.INSTAGRAM -> "Instagram"
    SocialNetwork.TIKTOK -> "TikTok"
    SocialNetwork.TELEGRAM -> "Telegram"
    SocialNetwork.YOUTUBE -> "YouTube"
    SocialNetwork.THREADS -> "Threads"
}

/**
 * Наши аккаунты. Зашиты в код, а не заведены настройкой: меняются они
 * раз в никогда, а вот перепутать сеть при переносе цифр руками — дело
 * одной минуты, и подписанный аккаунт от этого спасает.
 *
 * null — аккаунта в этой сети ещё нет: считать её мы уже готовы,
 * но ссылка вела бы в пустоту, а выдуманное имя увело бы на чужой
 * канал с похожим названием.
 */
private fun SocialNetwork.handle(): String? = when (this) {
    SocialNetwork.INSTAGRAM -> "@sarqytapp.kz"
    SocialNetwork.TIKTOK -> "@sarqytapp"
    SocialNetwork.TELEGRAM -> "@sarqytapp"
    // Threads заводится на имени из Instagram, канала на YouTube пока нет.
    SocialNetwork.THREADS -> "@sarqytapp.kz"
    SocialNetwork.YOUTUBE -> null
}

private fun SocialNetwork.url(): String? = when (this) {
    SocialNetwork.INSTAGRAM -> "https://www.instagram.com/sarqytapp.kz/"
    SocialNetwork.TIKTOK -> "https://www.tiktok.com/@sarqytapp"
    SocialNetwork.TELEGRAM -> "https://t.me/sarqytapp"
    SocialNetwork.THREADS -> "https://www.threads.net/@sarqytapp.kz"
    SocialNetwork.YOUTUBE -> null
}

/** «0%» при пустом знаменателе, а не прочерк: ноль здесь — честный ответ. */
private fun pct(part: Int, whole: Int): String =
    if (whole == 0) "0%" else "${part * 100 / whole}%"

private fun signed(value: Int): String = if (value > 0) "+${value.grouped()}" else value.grouped()

/**
 * Сегодня по часам смотрящего, а не по UTC: Астана на пять часов
 * впереди, и утром `toISOString` показал бы вчерашний день.
 */
private fun todayIso(): String {
    val now = Date()
    val month = (now.getMonth() + 1).toString().padStart(2, '0')
    val day = now.getDate().toString().padStart(2, '0')
    return "${now.getFullYear()}-$month-$day"
}
