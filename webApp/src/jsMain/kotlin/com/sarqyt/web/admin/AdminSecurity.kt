package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.BanDto
import com.sarqyt.api.OffenderDto
import com.sarqyt.api.SecurityEventDto
import com.sarqyt.api.SecurityKind
import com.sarqyt.web.i18n.count
import com.sarqyt.web.i18n.t
import com.sarqyt.web.partner.PS
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * Человеческие названия видов событий. Функция, а не `val` с картой:
 * у константы подписи застыли бы на языке, выбранном при загрузке скрипта.
 */
private fun kindTitle(kind: String): String = when (kind) {
    SecurityKind.RATE_LIMIT -> t("лимитер", "лимитер", "limiter")
    SecurityKind.BAD_CODE -> t("неверный код", "қате код", "wrong code")
    SecurityKind.UNAUTHORIZED -> t("без доступа", "рұқсатсыз", "unauthorized")
    SecurityKind.MERCHANT_LOGIN -> t("кабинет", "кабинет", "dashboard")
    SecurityKind.ADMIN_LOGIN -> t("админка", "әкімші панелі", "admin")
    SecurityKind.BANNED -> t("забанен", "бұғатталған", "banned")
    SecurityKind.SERVER_ERROR -> t("ошибка сервера", "сервер қатесі", "server error")
    else -> kind.lowercase()
}

/**
 * Безопасность: кто ломится, что происходит и кого забанить.
 *
 * Автоматического бана нет намеренно. За одним IP у мобильного оператора
 * сидит половина города, и счётчик ошибок легко отрежет живых покупателей
 * вместе с перебором. Панель показывает картину, решение принимает человек.
 */
@Composable
fun SecurityScreen(store: AdminStore) {
    val data = store.security

    Section {
        H1({ classes(PS.h1) }) { Text(t("Безопасность", "Қауіпсіздік", "Security")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "События за последний час: перебор кодов, отказы лимитера, попытки войти в кабинет и админку.",
                    "Соңғы сағаттағы оқиғалар: кодтарды іріктеу, лимитердің бас тартулары, кабинет пен әкімші панеліне кіру әрекеттері.",
                    "Events from the last hour: code guessing, limiter rejections, dashboard and admin sign-in attempts.",
                ),
            )
        }

        if (data == null) {
            Div({ classes(PS.emptyState); style { property("margin-top", "22px") } }) {
                Text(t("Загружаем журнал…", "Журнал жүктелуде…", "Loading the log…"))
            }
            return@Section
        }

        if (data.bans.isNotEmpty()) {
            Div({ classes(PS.sectionGap) }) {
                H2({ classes(PS.h2) }) { Text(t("В блок-листе", "Блок-тізімде", "Blocked")) }
                Div({ classes(AS.rows); style { property("margin-top", "12px") } }) {
                    data.bans.forEach { BanRow(store, it) }
                }
            }
        }

        Div({ classes(PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text(t("Кто шумит", "Кім шу шығарады", "Who is noisy")) }
            Div({ classes(AS.rows); style { property("margin-top", "12px") } }) {
                if (data.offenders.isEmpty()) {
                    Div({ classes(PS.emptyState) }) {
                        Text(t("За последний час — тишина.", "Соңғы сағатта — тыныштық.", "Quiet for the last hour."))
                    }
                } else {
                    data.offenders.forEach { OffenderRow(store, it) }
                }
            }
        }

        Div({ classes(PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text(t("Журнал", "Журнал", "Log")) }
            Div({ classes(AS.rows); style { property("margin-top", "12px") } }) {
                if (data.events.isEmpty()) {
                    Div({ classes(PS.emptyState) }) { Text(t("Событий нет.", "Оқиға жоқ.", "No events.")) }
                } else {
                    data.events.forEach { EventRow(it) }
                }
            }
        }
    }
}

@Composable
private fun BanRow(store: AdminStore, ban: BanDto) {
    Div({ classes(AS.rowCard) }) {
        Div({ classes(PS.grow) }) {
            Div({ classes(PS.rowTitle, AS.mono) }) { Text(ban.ip) }
            Div({ classes(PS.rowSub) }) {
                Text(
                    buildString {
                        // Причину пишет сервер и хранит в журнале как есть,
                        // поэтому она остаётся на языке записи.
                        append(ban.reason.ifBlank { t("без причины", "себепсіз", "no reason given") })
                        append(" · ")
                        append(
                            t(
                                "с ${humanTime(ban.bannedAt)}",
                                "${humanTime(ban.bannedAt)} бастап",
                                "from ${humanTime(ban.bannedAt)}",
                            ),
                        )
                        append(
                            ban.until?.let {
                                " " + t("до ${humanTime(it)}", "${humanTime(it)} дейін", "until ${humanTime(it)}")
                            } ?: (" · " + t("бессрочно", "мерзімсіз", "permanently")),
                        )
                    },
                )
            }
        }
        Button({
            classes(PS.btn, PS.btnGhost)
            onClick { store.unban(ban.ip) }
        }) { Text(t("Разбанить", "Бұғаттан шығару", "Unban")) }
    }
}

@Composable
private fun OffenderRow(store: AdminStore, offender: OffenderDto) {
    var expanded by remember { mutableStateOf(false) }

    Div({ classes(AS.rowCard) }) {
        Div({ classes(PS.grow) }) {
            Div({ classes(PS.rowTitle, AS.mono) }) {
                Text(offender.ip)
                if (offender.banned) {
                    Span({ classes(PS.tag, PS.tagDead); style { property("margin-left", "8px") } }) {
                        Text(t("в бане", "бұғатта", "banned"))
                    }
                }
            }
            Div({ classes(PS.rowSub) }) {
                val events = count(
                    offender.events,
                    "событие", "события", "событий",
                    "оқиға",
                    "event", "events",
                )
                Text(
                    "$events · " + t(
                        "последнее ${humanTime(offender.lastAt)}",
                        "соңғысы ${humanTime(offender.lastAt)}",
                        "last one ${humanTime(offender.lastAt)}",
                    ),
                )
            }
            Div({ classes(PS.rowSub) }) { Text(offender.kinds) }
        }

        if (offender.banned) {
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { store.unban(offender.ip) }
            }) { Text(t("Разбанить", "Бұғаттан шығару", "Unban")) }
        } else if (expanded) {
            // Срок выбирается сразу: бан «навсегда» по горячим следам —
            // это то, о чём жалеют через неделю, когда за адресом
            // оказывается офис партнёра.
            val h = t("ч", "сағ", "h")
            Button({ classes(PS.btn); onClick { expanded = false; store.ban(offender.ip, 1) } }) { Text("1 $h") }
            Button({ classes(PS.btn); onClick { expanded = false; store.ban(offender.ip, 24) } }) { Text("24 $h") }
            Button({
                classes(PS.btn, PS.btnDanger)
                onClick { expanded = false; store.ban(offender.ip, 0) }
            }) { Text(t("Навсегда", "Мәңгілікке", "Forever")) }
            Button({ classes(PS.btn, PS.btnGhost); onClick { expanded = false } }) {
                Text(t("Отмена", "Болдырмау", "Cancel"))
            }
        } else {
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { store.resetLimits(offender.ip) }
            }) { Text(t("Снять лимит", "Лимитті алу", "Reset limit")) }
            Button({
                classes(PS.btn, PS.btnDanger)
                onClick { expanded = true }
            }) { Text(t("Забанить", "Бұғаттау", "Ban")) }
        }
    }
}

@Composable
private fun EventRow(event: SecurityEventDto) {
    Div({ classes(AS.rowCard) }) {
        Span({ classes(PS.tag, tagFor(event.kind)) }) {
            Text(kindTitle(event.kind))
        }
        Span({ classes(AS.mono) }) { Text(event.ip) }
        Div({ classes(PS.grow) }) {
            Div({ classes(PS.rowSub, AS.mono) }) { Text(event.path) }
            if (event.detail.isNotBlank()) {
                Div({ classes(PS.rowSub) }) { Text(event.detail) }
            }
        }
        Span({ classes(PS.rowSub) }) { Text(humanTime(event.at)) }
    }
}

private fun tagFor(kind: String): String = when (kind) {
    SecurityKind.SERVER_ERROR, SecurityKind.ADMIN_LOGIN -> PS.tagActive
    SecurityKind.BANNED -> PS.tagDead
    else -> PS.tagDead
}
