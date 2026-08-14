package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import com.sarqyt.api.AdminAlert
import com.sarqyt.api.AdminOverview
import com.sarqyt.api.TrafficMinute
import com.sarqyt.web.tenge
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import com.sarqyt.web.partner.PS

@Composable
fun OverviewScreen(store: AdminStore) {
    val data = store.overview

    Section {
        H1({ classes(PS.h1) }) { Text("Обзор") }
        P({ classes(PS.sub) }) { Text("Сервер, трафик и деньги за сегодня. Обновляется само каждые 15 секунд.") }

        if (data == null) {
            Div({ classes(PS.emptyState); style { property("margin-top", "22px") } }) {
                Text("Загружаем показатели…")
            }
            return@Section
        }

        Alerts(data.alerts)
        ServerBlock(data)
        TrafficBlock(data)
        BusinessBlock(data)
    }
}

@Composable
private fun Alerts(alerts: List<AdminAlert>) {
    if (alerts.isEmpty()) {
        Div({ classes(AS.alert); style { property("margin-top", "20px") } }) {
            Div({ classes(AS.alertDot, AS.ok) })
            Div {
                Div({ classes(AS.alertTitle) }) { Text("Всё спокойно") }
                Div({ classes(AS.alertText) }) {
                    Text("Ошибок сервера нет, база отвечает, подозрительной активности за час не замечено.")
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
                    Div({ classes(AS.alertTitle) }) { Text(a.title) }
                    Div({ classes(AS.alertText) }) { Text(a.detail) }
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
        H2({ classes(PS.h2) }) { Text("Сервер") }
        Div({ classes(AS.grid); style { property("margin-top", "12px") } }) {
            Tile(
                value = if (s.dbOk) "${s.dbLatencyMs} мс" else "нет",
                label = "база",
                hint = if (s.dbOk) "ответ на проверочный запрос" else "запрос не прошёл",
                accent = if (!s.dbOk) AS.crit else if (s.dbLatencyMs >= 500) AS.warn else AS.ok,
            )
            Tile(uptime(s.uptimeSeconds), "аптайм", "с последнего перезапуска")
            Tile(
                value = "$heapPct%",
                label = "память",
                hint = "${s.heapUsedMb} из ${s.heapMaxMb} МБ",
                accent = if (heapPct >= 90) AS.crit else if (heapPct >= 75) AS.warn else null,
            )
            Tile(
                value = if (s.cpuLoadPct < 0) "—" else "${s.cpuLoadPct}%",
                label = "CPU",
                hint = if (s.cpuLoadPct < 0) "JVM не измерила" else "нагрузка процесса",
                accent = if (s.cpuLoadPct >= 85) AS.warn else null,
            )
            Tile(
                value = if (s.production) "боевой" else "демо",
                label = "режим",
                hint = buildString {
                    append(if (s.paymentsSimulated) "оплата симулируется" else "оплата боевая")
                    append(" · ")
                    append(if (s.smsSimulated) "SMS в лог" else "SMS боевые")
                },
                accent = if (s.production) null else AS.warn,
            )
        }
    }
}

@Composable
private fun TrafficBlock(data: AdminOverview) {
    val t = data.traffic

    Div({ classes(PS.sectionGap) }) {
        H2({ classes(PS.h2) }) { Text("Трафик за час") }

        Div({ classes(PS.card); style { property("margin-top", "12px") } }) {
            Sparkline(data.minutes)
            Div({ classes(AS.sparkAxis) }) {
                Span { Text("час назад") }
                Span {
                    val peak = data.minutes.maxOfOrNull { it.total } ?: 0
                    Text("пик $peak запр./мин")
                }
                Span { Text("сейчас") }
            }
        }

        Div({ classes(AS.grid); style { property("margin-top", "12px") } }) {
            Tile(t.rpm.toString(), "запросов/мин", "за прошлую минуту")
            Tile(t.requestsHour.toString(), "за час", "всего запросов")
            Tile(
                value = t.errors5xxHour.toString(),
                label = "ошибок 5xx",
                hint = "сбои на нашей стороне",
                accent = if (t.errors5xxHour > 0) AS.crit else null,
            )
            Tile(
                value = t.rejected429Hour.toString(),
                label = "отбито лимитером",
                hint = "429 за час",
                accent = if (t.rejected429Hour >= 50) AS.warn else null,
            )
            Tile(
                value = t.unauthorizedHour.toString(),
                label = "отказов 401/403",
                hint = "чужие и протухшие токены",
                accent = if (t.unauthorizedHour >= 50) AS.warn else null,
            )
            Tile("${t.p95Ms} мс", "p95", "медленнее только 5% запросов")
        }

        if (t.topEndpoints.isNotEmpty()) {
            Div({ classes(PS.card, PS.sectionGap) }) {
                H2({ classes(PS.h2) }) { Text("Куда идут запросы") }
                Div({ style { property("margin-top", "8px") } }) {
                    t.topEndpoints.forEach { e ->
                        Div({ classes(AS.kv) }) {
                            Span({ classes(AS.kvKey, AS.mono) }) { Text(e.path) }
                            Span({ classes(AS.kvVal) }) {
                                Text("${e.count} · ${e.avgMs} мс")
                                if (e.errors > 0) {
                                    Span({ classes(AS.crit) }) { Text(" · ${e.errors} с ошибкой") }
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
        H2({ classes(PS.h2) }) { Text("Дела") }
        Div({ classes(AS.grid); style { property("margin-top", "12px") } }) {
            Tile(b.ordersToday.toString(), "заказов сегодня", "с полуночи по Астане")
            Tile(b.revenueToday.tenge(), "оборот сегодня", "до вычета комиссии")
            Tile(b.ordersActive.toString(), "ждут выдачи", "оплачены, ещё не забраны")
            Tile(b.bagsLeft.toString(), "боксов на витрине", "${b.listingsActive} активных предложений")
            Tile("${b.merchantsActive}/${b.merchantsTotal}", "заведений", "включено из всех")
            Tile(b.usersTotal.toString(), "покупателей", "+${b.usersToday} сегодня")
            if (b.paymentsStuck > 0) {
                Tile(
                    value = b.paymentsStuck.toString(),
                    label = "зависших платежей",
                    hint = "боксы заняты, оплата не пришла",
                    accent = AS.warn,
                )
            }
            Tile(b.ordersTotal.toString(), "заказов всего", "за всё время")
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
                attr("title", "${m.minute} UTC · ${m.total} запр." + if (m.errors > 0) ", ${m.errors} с ошибкой" else "")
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
    return when {
        days > 0 -> "$days д $hours ч"
        hours > 0 -> "$hours ч $minutes мин"
        else -> "$minutes мин"
    }
}
