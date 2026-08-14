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
import com.sarqyt.web.partner.PS
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/** Человеческие названия видов событий. */
private val KIND_TITLES = mapOf(
    SecurityKind.RATE_LIMIT to "лимитер",
    SecurityKind.BAD_CODE to "неверный код",
    SecurityKind.UNAUTHORIZED to "без доступа",
    SecurityKind.MERCHANT_LOGIN to "кабинет",
    SecurityKind.ADMIN_LOGIN to "админка",
    SecurityKind.BANNED to "забанен",
    SecurityKind.SERVER_ERROR to "ошибка сервера",
)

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
        H1({ classes(PS.h1) }) { Text("Безопасность") }
        P({ classes(PS.sub) }) {
            Text("События за последний час: перебор кодов, отказы лимитера, попытки войти в кабинет и админку.")
        }

        if (data == null) {
            Div({ classes(PS.emptyState); style { property("margin-top", "22px") } }) { Text("Загружаем журнал…") }
            return@Section
        }

        if (data.bans.isNotEmpty()) {
            Div({ classes(PS.sectionGap) }) {
                H2({ classes(PS.h2) }) { Text("В блок-листе") }
                Div({ classes(AS.rows); style { property("margin-top", "12px") } }) {
                    data.bans.forEach { BanRow(store, it) }
                }
            }
        }

        Div({ classes(PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text("Кто шумит") }
            Div({ classes(AS.rows); style { property("margin-top", "12px") } }) {
                if (data.offenders.isEmpty()) {
                    Div({ classes(PS.emptyState) }) { Text("За последний час — тишина.") }
                } else {
                    data.offenders.forEach { OffenderRow(store, it) }
                }
            }
        }

        Div({ classes(PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text("Журнал") }
            Div({ classes(AS.rows); style { property("margin-top", "12px") } }) {
                if (data.events.isEmpty()) {
                    Div({ classes(PS.emptyState) }) { Text("Событий нет.") }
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
                        append(ban.reason.ifBlank { "без причины" })
                        append(" · с ").append(humanTime(ban.bannedAt))
                        append(ban.until?.let { " до ${humanTime(it)}" } ?: " · бессрочно")
                    },
                )
            }
        }
        Button({
            classes(PS.btn, PS.btnGhost)
            onClick { store.unban(ban.ip) }
        }) { Text("Разбанить") }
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
                    Span({ classes(PS.tag, PS.tagDead); style { property("margin-left", "8px") } }) { Text("в бане") }
                }
            }
            Div({ classes(PS.rowSub) }) {
                Text("${offender.events} событий · последнее ${humanTime(offender.lastAt)}")
            }
            Div({ classes(PS.rowSub) }) { Text(offender.kinds) }
        }

        if (offender.banned) {
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { store.unban(offender.ip) }
            }) { Text("Разбанить") }
        } else if (expanded) {
            // Срок выбирается сразу: бан «навсегда» по горячим следам —
            // это то, о чём жалеют через неделю, когда за адресом
            // оказывается офис партнёра.
            Button({ classes(PS.btn); onClick { expanded = false; store.ban(offender.ip, 1) } }) { Text("1 ч") }
            Button({ classes(PS.btn); onClick { expanded = false; store.ban(offender.ip, 24) } }) { Text("24 ч") }
            Button({
                classes(PS.btn, PS.btnDanger)
                onClick { expanded = false; store.ban(offender.ip, 0) }
            }) { Text("Навсегда") }
            Button({ classes(PS.btn, PS.btnGhost); onClick { expanded = false } }) { Text("Отмена") }
        } else {
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { store.resetLimits(offender.ip) }
            }) { Text("Снять лимит") }
            Button({
                classes(PS.btn, PS.btnDanger)
                onClick { expanded = true }
            }) { Text("Забанить") }
        }
    }
}

@Composable
private fun EventRow(event: SecurityEventDto) {
    Div({ classes(AS.rowCard) }) {
        Span({ classes(PS.tag, tagFor(event.kind)) }) {
            Text(KIND_TITLES[event.kind] ?: event.kind.lowercase())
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
