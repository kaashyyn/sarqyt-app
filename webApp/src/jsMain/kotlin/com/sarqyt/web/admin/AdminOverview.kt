package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import com.sarqyt.api.AdminAlert
import com.sarqyt.api.AdminAgeStats
import com.sarqyt.api.AlertCode
import com.sarqyt.api.AdminOverview
import com.sarqyt.api.ONLINE_WINDOW_MINUTES
import com.sarqyt.api.TrafficMinute
import com.sarqyt.web.i18n.count
import com.sarqyt.web.i18n.t
import com.sarqyt.web.tenge
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import com.sarqyt.web.partner.PS
import kotlin.math.roundToInt

@Composable
fun OverviewScreen(store: AdminStore) {
    val data = store.overview

    Section {
        H1({ classes(PS.h1) }) { Text(t("Обзор", "Шолу", "Overview")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Сервер, трафик и деньги за сегодня. Обновляется само каждые 15 секунд.",
                    "Сервер, трафик және бүгінгі ақша. Әр 15 секунд сайын өзі жаңарады.",
                    "Server, traffic and today’s money. Refreshes itself every 15 seconds.",
                ),
            )
        }

        if (data == null) {
            Div({ classes(PS.emptyState); style { property("margin-top", "22px") } }) {
                Text(t("Загружаем показатели…", "Көрсеткіштер жүктелуде…", "Loading metrics…"))
            }
            return@Section
        }

        Alerts(data.alerts)
        ServerBlock(data)
        TrafficBlock(data)
        BusinessBlock(data)
        data.business.ageStats?.let { AgeBlock(it) }
    }
}

@Composable
private fun AgeBlock(stats: AdminAgeStats) {
    fun percent(n: Int, total: Int): String =
        if (total == 0) "—" else "${(n.toDouble() * 100 / total).roundToInt()}%"

    Div({ classes(PS.sectionGap) }) {
        H2({ classes(PS.h2) }) { Text(t("Возраст покупателей", "Сатып алушылардың жасы", "Customer age")) }
        P({ classes(PS.sub) }) {
            Text(t(
                "Все покупатели, кроме удалённых аккаунтов. Возраст указан в анкете и автоматически не обновляется.",
                "Жойылған аккаунттардан басқа барлық сатып алушылар. Жас сауалнамада көрсетілген және автоматты түрде жаңартылмайды.",
                "All customers except deleted accounts. Age is self-reported and does not update automatically.",
            ))
        }
        Div({ classes(AS.grid); style { property("margin-top", "12px") } }) {
            val average = stats.averageAge?.let {
                val tenths = (it * 10).roundToInt()
                "${tenths / 10}${t(",", ",", ".")}${tenths % 10}"
            } ?: "—"
            Tile(average, t("средний возраст, лет", "орташа жас", "average age, years"),
                t("По ${stats.usersWithAge} анкетам", "${stats.usersWithAge} сауалнама бойынша", "Based on ${stats.usersWithAge} profiles"))
            Tile(percent(stats.usersWithAge, stats.usersTotal), t("указали возраст", "жасын көрсетті", "reported their age"),
                "${stats.usersWithAge} / ${stats.usersTotal}")
            Tile((stats.usersTotal - stats.usersWithAge).toString(),
                t("без данных о возрасте", "жасы туралы дерек жоқ", "without age data"),
                t("Не входят в среднее", "Орташа жасқа кірмейді", "Excluded from the average"))
        }
        Div({ classes(PS.card); style { property("margin-top", "12px") } }) {
            if (stats.usersWithAge == 0) {
                P({ classes(PS.sub) }) { Text(t("Пока нет данных о возрасте.", "Жас туралы деректер әлі жоқ.", "No age data yet.")) }
            } else {
                P({ classes(PS.sub) }) { Text(t(
                    "Доли среди покупателей, указавших возраст", "Жасын көрсеткен сатып алушылар арасындағы үлес", "Share of customers who reported their age",
                )) }
                stats.groups.forEach { group ->
                    val label = when {
                        group.minAge == 1 -> t("До 18", "18-ге дейін", "Under 18")
                        group.maxAge == null -> "${group.minAge}+"
                        else -> "${group.minAge}–${group.maxAge}"
                    }
                    Div({ classes(AS.kv) }) {
                        Span({ classes(AS.kvKey) }) { Text(label) }
                        Span({ classes(AS.kvVal) }) { Text("${group.users} · ${percent(group.users, stats.usersWithAge)}") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Alerts(alerts: List<AdminAlert>) {
    if (alerts.isEmpty()) {
        Div({ classes(AS.alert); style { property("margin-top", "20px") } }) {
            Div({ classes(AS.alertDot, AS.ok) })
            Div {
                Div({ classes(AS.alertTitle) }) { Text(t("Всё спокойно", "Бәрі тыныш", "All quiet")) }
                Div({ classes(AS.alertText) }) {
                    Text(
                        t(
                            "Ошибок сервера нет, база отвечает, подозрительной активности за час не замечено.",
                            "Сервер қатесі жоқ, база жауап беруде, соңғы сағатта күдікті әрекет байқалмады.",
                            "No server errors, the database responds, no suspicious activity in the last hour.",
                        ),
                    )
                }
            }
        }
        return
    }

    Div({ style { property("margin-top", "20px") } }) {
        alerts.forEach { a ->
            Div({
                when (a.level) {
                    "crit" -> classes(AS.alert, AS.alertCrit, AS.crit)
                    "warn" -> classes(AS.alert, AS.alertWarn, AS.warn)
                    else -> classes(AS.alert)
                }
            }) {
                Div({ classes(AS.alertDot) })
                Div {
                    Div({ classes(AS.alertTitle) }) { Text(alertTitle(a)) }
                    Div({ classes(AS.alertText) }) { Text(alertDetail(a)) }
                }
            }
        }
    }
}

@Composable
private fun ServerBlock(data: AdminOverview) {
    val s = data.server
    val heapPct = if (s.heapMaxMb == 0) 0 else s.heapUsedMb * 100 / s.heapMaxMb

    Div({ classes(PS.sectionGap) }) {
        H2({ classes(PS.h2) }) { Text(t("Сервер", "Сервер", "Server")) }
        Div({ classes(AS.grid); style { property("margin-top", "12px") } }) {
            Tile(
                value = if (s.dbOk) ms(s.dbLatencyMs) else t("нет", "жоқ", "down"),
                label = t("база", "база", "database"),
                hint = if (s.dbOk) t(
                    "ответ на проверочный запрос",
                    "тексеру сұрауына жауап",
                    "response to the health query",
                ) else t("запрос не прошёл", "сұрау өтпеді", "the query did not go through"),
                accent = if (!s.dbOk) AS.crit else if (s.dbLatencyMs >= 500) AS.warn else AS.ok,
            )
            Tile(
                uptime(s.uptimeSeconds),
                t("аптайм", "аптайм", "uptime"),
                t("с последнего перезапуска", "соңғы қайта қосудан бері", "since the last restart"),
            )
            Tile(
                value = "$heapPct%",
                label = t("память", "жады", "memory"),
                hint = t(
                    "${s.heapUsedMb} из ${s.heapMaxMb} МБ",
                    "${s.heapMaxMb} МБ ішінен ${s.heapUsedMb}",
                    "${s.heapUsedMb} of ${s.heapMaxMb} MB",
                ),
                accent = if (heapPct >= 90) AS.crit else if (heapPct >= 75) AS.warn else null,
            )
            Tile(
                value = if (s.cpuLoadPct < 0) "—" else "${s.cpuLoadPct}%",
                label = "CPU",
                hint = if (s.cpuLoadPct < 0) t(
                    "JVM не измерила",
                    "JVM өлшемеді",
                    "the JVM has not measured it",
                ) else t("нагрузка процесса", "процесс жүктемесі", "process load"),
                accent = if (s.cpuLoadPct >= 85) AS.warn else null,
            )
            Tile(
                value = if (s.production) t("боевой", "нақты", "live") else t("демо", "демо", "demo"),
                label = t("режим", "режим", "mode"),
                hint = buildString {
                    append(
                        if (s.paymentsSimulated) t("оплата симулируется", "төлем симуляцияда", "payments simulated")
                        else t("оплата боевая", "төлем нақты", "payments live"),
                    )
                    append(" · ")
                    append(
                        if (s.smsSimulated) t("код в лог", "код логқа", "code to the log")
                        else t("код письмом", "код хатпен", "code by email"),
                    )
                },
                accent = if (s.production) null else AS.warn,
            )
        }
    }
}

@Composable
private fun TrafficBlock(data: AdminOverview) {
    // Не `t`: это имя занято функцией перевода.
    val traffic = data.traffic

    Div({ classes(PS.sectionGap) }) {
        H2({ classes(PS.h2) }) { Text(t("Трафик за час", "Сағаттық трафик", "Traffic over the hour")) }

        Div({ classes(PS.card); style { property("margin-top", "12px") } }) {
            Sparkline(data.minutes)
            Div({ classes(AS.sparkAxis) }) {
                Span { Text(t("час назад", "бір сағат бұрын", "an hour ago")) }
                Span {
                    val peak = data.minutes.maxOfOrNull { it.total } ?: 0
                    Text(t("пик $peak запр./мин", "шыңы $peak сұр./мин", "peak $peak req/min"))
                }
                Span { Text(t("сейчас", "қазір", "now")) }
            }
        }

        Div({ classes(AS.grid); style { property("margin-top", "12px") } }) {
            Tile(
                traffic.rpm.toString(),
                t("запросов/мин", "сұрау/мин", "requests/min"),
                t("за прошлую минуту", "өткен минутта", "over the last minute"),
            )
            Tile(
                traffic.requestsHour.toString(),
                t("за час", "сағатына", "over the hour"),
                t("всего запросов", "барлық сұрау", "requests in total"),
            )
            Tile(
                value = traffic.errors5xxHour.toString(),
                label = t("ошибок 5xx", "5xx қатесі", "5xx errors"),
                hint = t("сбои на нашей стороне", "біздің жақтағы ақаулар", "failures on our side"),
                accent = if (traffic.errors5xxHour > 0) AS.crit else null,
            )
            Tile(
                value = traffic.rejected429Hour.toString(),
                label = t("отбито лимитером", "лимитер тойтарды", "blocked by the limiter"),
                hint = t("429 за час", "сағатына 429", "429s over the hour"),
                accent = if (traffic.rejected429Hour >= 50) AS.warn else null,
            )
            Tile(
                value = traffic.unauthorizedHour.toString(),
                label = t("отказов 401/403", "401/403 бас тарту", "401/403 rejections"),
                hint = t("чужие и протухшие токены", "бөтен және ескірген токендер", "foreign and stale tokens"),
                accent = if (traffic.unauthorizedHour >= 50) AS.warn else null,
            )
            Tile(
                ms(traffic.p95Ms),
                "p95",
                t(
                    "медленнее только 5% запросов",
                    "сұраулардың тек 5%-ы баяуырақ",
                    "only 5% of requests are slower",
                ),
            )
        }

        if (traffic.topEndpoints.isNotEmpty()) {
            Div({ classes(PS.card, PS.sectionGap) }) {
                H2({ classes(PS.h2) }) { Text(t("Запросы к API за час", "Бір сағаттағы API сұраулары", "API requests in the last hour")) }
                P({ classes(PS.sub) }) {
                    Text(t(
                        "Количество · среднее время обработки сервером. 4xx — отклонённые запросы, 5xx — ошибки сервера; 499 — обрыв соединения.",
                        "Саны · сервердегі орташа өңдеу уақыты. 4xx — қабылданбаған сұраулар, 5xx — сервер қателері; 499 — байланыс үзілді.",
                        "Count · average server processing time. 4xx — rejected requests, 5xx — server errors; 499 — connection closed.",
                    ))
                }
                Div({ style { property("margin-top", "8px") } }) {
                    traffic.topEndpoints.forEach { e ->
                        Div({ classes(AS.kv) }) {
                            Span({ classes(AS.kvKey, AS.mono) }) { Text(e.path) }
                            Span({ classes(AS.kvVal) }) {
                                Text("${e.count} · ${if (e.avgMs == 0) "<1 " + t("мс", "мс", "ms") else ms(e.avgMs)}")
                                if (e.errorStatuses.isNotEmpty()) {
                                    e.errorStatuses.entries.sortedBy { it.key }.forEach { (status, count) ->
                                        Span({ classes(if (status >= 500) AS.crit else AS.warn) }) {
                                            Text(" · $status: $count")
                                        }
                                    }
                                } else if (e.errors > 0) {
                                    Span({ classes(AS.warn) }) {
                                        Text(
                                            " · " + t(
                                                "${e.errors} ответов 4xx/5xx",
                                                "${e.errors} жауап 4xx/5xx",
                                                "${e.errors} responses 4xx/5xx",
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BusinessBlock(data: AdminOverview) {
    val b = data.business

    Div({ classes(PS.sectionGap) }) {
        H2({ classes(PS.h2) }) { Text(t("Дела", "Істер", "Business")) }
        Div({ classes(AS.grid); style { property("margin-top", "12px") } }) {
            Tile(
                b.ordersToday.toString(),
                t("заказов сегодня", "бүгінгі тапсырыс", "orders today"),
                t("с полуночи по Астане", "Астана уақытымен түн ортасынан", "since midnight, Astana time"),
            )
            Tile(
                b.revenueToday.tenge(),
                t("оплатили сегодня", "бүгін төленді", "paid today"),
                t("вместе со сбором, без отменённых", "алыммен бірге, болдырылмағандарсыз", "fee included, cancellations excluded"),
            )
            Tile(
                b.feeToday.tenge(),
                t("наш сбор сегодня", "бүгінгі біздің алым", "our fee today"),
                t(
                    "заведениям — ${(b.revenueToday - b.feeToday).tenge()}",
                    "мекемелерге — ${(b.revenueToday - b.feeToday).tenge()}",
                    "to venues — ${(b.revenueToday - b.feeToday).tenge()}",
                ),
            )
            Tile(
                b.ordersActive.toString(),
                t("ждут выдачи", "беруді күтуде", "awaiting pickup"),
                t("оплачены, ещё не забраны", "төленген, әлі алынбаған", "paid, not collected yet"),
            )
            Tile(
                b.bagsLeft.toString(),
                t("боксов на витрине", "витринадағы бокстар", "boxes on the storefront"),
                count(
                    b.listingsActive,
                    "активное предложение", "активных предложения", "активных предложений",
                    "белсенді ұсыныс",
                    "active offer", "active offers",
                ),
            )
            Tile(
                "${b.merchantsActive}/${b.merchantsTotal}",
                t("заведений", "мекемелер", "venues"),
                t("включено из всех", "барлығының ішінде қосулы", "enabled out of all"),
            )
            Tile(
                b.usersTotal.toString(),
                t("покупателей", "сатып алушылар", "customers"),
                t("+${b.usersToday} сегодня", "бүгін +${b.usersToday}", "+${b.usersToday} today"),
            )
            // Онлайн отдельной плиткой, а не подписью к общему числу:
            // это единственное здесь, что меняется на глазах, и смотрят
            // на него чаще, чем на всё остальное вместе.
            Tile(
                value = b.usersOnline.toString(),
                label = t("сейчас в приложении", "қазір қосымшада", "in the app now"),
                hint = t(
                    "активность за $ONLINE_WINDOW_MINUTES минут",
                    "$ONLINE_WINDOW_MINUTES минуттағы белсенділік",
                    "activity within $ONLINE_WINDOW_MINUTES minutes",
                ),
                accent = if (b.usersOnline > 0) AS.ok else null,
            )
            if (b.paymentsStuck > 0) {
                Tile(
                    value = b.paymentsStuck.toString(),
                    label = t("зависших платежей", "ілініп қалған төлем", "stuck payments"),
                    hint = t(
                        "боксы заняты, оплата не пришла",
                        "бокстар бос емес, төлем келмеді",
                        "boxes are held, payment never arrived",
                    ),
                    accent = AS.warn,
                )
            }
            Tile(
                b.ordersTotal.toString(),
                t("заказов всего", "барлық тапсырыс", "orders in total"),
                t("за всё время", "бүкіл уақыт бойы", "all time"),
            )
        }
    }
}

/**
 * Столбики трафика по минутам.
 *
 * Высота считается от пика часа: абсолютная шкала на тихом сервисе
 * рисовала бы шестьдесят одинаковых точек у нуля. Минуты, где были
 * ошибки или отбитые запросы, красятся целиком — на телефоне красное
 * пятно видно раньше, чем цифры.
 */
@Composable
private fun Sparkline(minutes: List<TrafficMinute>) {
    val peak = minutes.maxOfOrNull { it.total } ?: 0

    Div({ classes(AS.spark) }) {
        minutes.forEach { m ->
            val pct = if (peak == 0) 0 else m.total * 100 / peak
            Div({
                if (m.errors > 0 || m.blocked > 0) classes(AS.sparkBar, AS.sparkBad) else classes(AS.sparkBar)
                // Минимум 3% — иначе пустые минуты исчезают, и график
                // выглядит короче часа.
                style { property("height", "${maxOf(pct, 3)}%") }
                attr(
                    "title",
                    t(
                        "${m.minute} UTC · ${m.total} запр.",
                        "${m.minute} UTC · ${m.total} сұр.",
                        "${m.minute} UTC · ${m.total} req.",
                    ) + if (m.errors > 0) t(
                        ", ${m.errors} с ошибкой",
                        ", ${m.errors} қатемен",
                        ", ${m.errors} failed",
                    ) else "",
                )
            })
        }
    }
}

@Composable
private fun Tile(value: String, label: String, hint: String? = null, accent: String? = null) {
    Div({ classes(AS.tile) }) {
        Div({ if (accent != null) classes(AS.tileNum, accent) else classes(AS.tileNum) }) { Text(value) }
        Div({ classes(AS.tileLabel) }) { Text(label) }
        hint?.let { Div({ classes(AS.tileHint) }) { Text(it) } }
    }
}

/** «2 д 4 ч», «5 ч 12 мин», «40 мин» — панель читают беглым взглядом. */
private fun uptime(seconds: Long): String {
    val days = seconds / 86_400
    val hours = (seconds % 86_400) / 3_600
    val minutes = (seconds % 3_600) / 60
    val d = t("д", "к", "d")
    val h = t("ч", "сағ", "h")
    val m = t("мин", "мин", "min")
    return when {
        days > 0 -> "$days $d $hours $h"
        hours > 0 -> "$hours $h $minutes $m"
        else -> "$minutes $m"
    }
}

/** Миллисекунды: в казахском и английском сокращение своё. */
private fun ms(value: Int): String = "$value " + t("мс", "мс", "ms")

// ── Тревоги ──────────────────────────────────────────────────
//
// Сервер присылает готовый текст по-русски и код той же тревоги. Панель
// пишет своё, а серверную фразу оставляет запасной: код, которого этот
// билд не знает, лучше показать по-русски, чем не показать вовсе.

private fun alertTitle(a: AdminAlert): String = when (a.code) {
    AlertCode.DB_DOWN -> t("База не отвечает", "База жауап бермейді", "The database is down")
    AlertCode.SERVER_ERRORS -> t(
        "Ошибки сервера: ${a.value} за час",
        "Сервер қателері: сағатына ${a.value}",
        "Server errors: ${a.value} in the last hour",
    )
    AlertCode.ADMIN_BRUTEFORCE -> t(
        "Подбор пароля админки: ${a.value} попыток за час",
        "Әкімші құпиясөзін іріктеу: сағатына ${a.value} әрекет",
        "Admin password guessing: ${a.value} attempts in the last hour",
    )
    AlertCode.RATE_LIMITED -> t(
        "Лимитер отбил ${a.value} запросов за час",
        "Лимитер сағатына ${a.value} сұрауды тойтарды",
        "The limiter blocked ${a.value} requests in the last hour",
    )
    AlertCode.PAYMENTS_STUCK -> t(
        "Зависших платежей: ${a.value}",
        "Ілініп қалған төлемдер: ${a.value}",
        "Stuck payments: ${a.value}",
    )
    AlertCode.HEAP_HIGH -> t(
        "Память на пределе: ${a.value} из ${a.limit} МБ",
        "Жады шегінде: ${a.limit} МБ ішінен ${a.value}",
        "Memory near the limit: ${a.value} of ${a.limit} MB",
    )
    AlertCode.DB_SLOW -> t(
        "База отвечает медленно: ${ms(a.value)}",
        "База баяу жауап беруде: ${ms(a.value)}",
        "The database is slow: ${ms(a.value)}",
    )
    AlertCode.DEMO_MODE -> t("Демонстрационный режим", "Демо режимі", "Demo mode")
    else -> a.title
}

private fun alertDetail(a: AdminAlert): String = when (a.code) {
    AlertCode.DB_DOWN -> t(
        "Запрос к Postgres не прошёл. Витрина и заказы сейчас не работают.",
        "Postgres-ке сұрау өтпеді. Витрина мен тапсырыстар қазір жұмыс істемейді.",
        "The query to Postgres failed. The storefront and orders are down.",
    )
    AlertCode.SERVER_ERRORS -> t(
        "Сервер не смог обработать часть запросов. Проверьте пути с кодами 5xx и журнал «Безопасность»; подробности — в логах api.",
        "Сервер кейбір сұрауларды өңдей алмады. 5xx коды бар жолдарды және «Қауіпсіздік» журналын тексеріңіз; толық мәлімет api логтарында.",
        "The server could not process some requests. Check paths with 5xx codes and the Security log; details are in the api logs.",
    )
    AlertCode.ADMIN_BRUTEFORCE -> t(
        "Проверь вкладку «Безопасность» и забань адрес.",
        "«Қауіпсіздік» қойындысын қарап, мекенжайды бұғаттаңыз.",
        "Check the Security tab and ban the address.",
    )
    AlertCode.RATE_LIMITED -> t(
        "Похоже на перебор кодов. Виновника видно во вкладке «Безопасность».",
        "Кодтарды іріктеуге ұқсайды. Кінәлі «Қауіпсіздік» қойындысында көрінеді.",
        "Looks like code guessing. The culprit is visible on the Security tab.",
    )
    AlertCode.PAYMENTS_STUCK -> t(
        "Боксы зарезервированы, оплата не подтвердилась. Проверь вебхук Kaspi.",
        "Бокстар брондалған, төлем расталмады. Kaspi вебхугын тексеріңіз.",
        "Boxes are reserved but payment never confirmed. Check the Kaspi webhook.",
    )
    AlertCode.HEAP_HIGH -> t(
        "JVM близка к лимиту heap. Ещё немного — и посыплются 500-е.",
        "JVM heap шегіне жақын. Тағы сәл — 500-ші қателер басталады.",
        "The JVM is near its heap limit. A little more and 500s start.",
    )
    AlertCode.DB_SLOW -> t(
        "Обычно это единицы миллисекунд.",
        "Әдетте бұл бірнеше миллисекунд.",
        "Normally this is a few milliseconds.",
    )
    AlertCode.DEMO_MODE -> t(
        "Доставка кода и оплата симулируются: деньги не списываются, код входа пишется в лог сервера.",
        "Код жеткізу мен төлем симуляцияда: ақша алынбайды, кіру коды сервер логына жазылады.",
        "Code delivery and payments are simulated: no money moves, the sign-in code goes to the server log.",
    )
    else -> a.detail
}
