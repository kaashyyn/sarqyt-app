package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import com.sarqyt.api.AdminUserDto
import com.sarqyt.api.ONLINE_WINDOW_MINUTES
import com.sarqyt.web.i18n.t
import com.sarqyt.web.partner.PS
import com.sarqyt.web.tenge
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * Покупатели.
 *
 * До сих пор панель знала о них ровно два числа на обзоре — сколько всего
 * и сколько за сегодня, — а поддержке нужен конкретный человек: кто он,
 * сколько раз заказывал, забирал ли и когда был здесь в последний раз.
 *
 * Контакты маскированы, как и везде в панели: искать это не мешает —
 * поиск идёт по полному значению на сервере, — а вот показывать чужую
 * почту целиком на экране, открытом посреди зала, незачем.
 */
@Composable
fun AdminUsersScreen(store: AdminStore) {
    Section {
        H1({ classes(PS.h1) }) { Text(t("Покупатели", "Сатып алушылар", "Customers")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Поиск по почте, телефону, имени и идентификатору. " +
                        "Онлайн — заходил в приложение за последние $ONLINE_WINDOW_MINUTES минут.",
                    "Пошта, телефон, аты және идентификатор бойынша іздеу. " +
                        "Онлайн — соңғы $ONLINE_WINDOW_MINUTES минутта қосымшаға кірген.",
                    "Search by email, phone, name and id. " +
                        "Online means active in the app within the last $ONLINE_WINDOW_MINUTES minutes.",
                ),
            )
        }

        Div({ classes(AS.toolbar) }) {
            Input(InputType.Search) {
                classes(AS.search)
                attr("placeholder", t("почта, +7700…, имя", "пошта, +7700…, аты", "email, +7700…, name"))
                attr("aria-label", t("Поиск по покупателям", "Сатып алушылардан іздеу", "Search customers"))
                value(store.userQuery)
                onInput { store.setUserQuery(it.value) }
            }
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { store.loadUsers() }
            }) { Text(t("Обновить", "Жаңарту", "Refresh")) }
        }

        P({ classes(PS.sub); style { property("margin-top", "14px") } }) {
            val shown = store.users.size
            Text(
                if (shown < store.usersTotal) t(
                    "Показано $shown из ${store.usersTotal}, онлайн ${store.usersOnline} — уточните поиск",
                    "${store.usersTotal} ішінен $shown көрсетілді, онлайн ${store.usersOnline} — іздеуді нақтылаңыз",
                    "Showing $shown of ${store.usersTotal}, ${store.usersOnline} online — narrow the search",
                ) else t(
                    "Найдено: ${store.usersTotal}, онлайн ${store.usersOnline}",
                    "Табылды: ${store.usersTotal}, онлайн ${store.usersOnline}",
                    "Found: ${store.usersTotal}, ${store.usersOnline} online",
                ),
            )
        }

        Div({ classes(AS.rows); style { property("margin-top", "10px") } }) {
            if (store.users.isEmpty()) {
                Div({ classes(PS.emptyState) }) {
                    Text(
                        t(
                            "Покупателей по этому запросу нет.",
                            "Бұл сұрау бойынша сатып алушы жоқ.",
                            "No customers match this search.",
                        ),
                    )
                }
            } else {
                store.users.forEach { UserRow(it) }
            }
        }
    }
}

@Composable
private fun UserRow(user: AdminUserDto) {
    Div({ classes(AS.rowCard) }) {
        Div({ classes(PS.grow) }) {
            Div({ classes(PS.rowTitle) }) {
                if (user.online) Span({ classes(AS.onlineDot) }) {}
                Text(
                    user.name.ifBlank {
                        t("без имени", "атсыз", "no name")
                    },
                )
                Span({ classes(AS.mono); style { property("margin-left", "10px"); property("opacity", ".7") } }) {
                    Text(user.email.ifBlank { user.phone.ifBlank { user.id } })
                }
            }
            Div({ classes(PS.rowSub) }) {
                val where = user.city.ifBlank { t("город не выбран", "қала таңдалмаған", "no city") }
                Text(
                    where + " · " + t(
                        "регистрация ${humanTime(user.createdAt)}",
                        "тіркелген ${humanTime(user.createdAt)}",
                        "joined ${humanTime(user.createdAt)}",
                    ),
                )
            }
            Div({ classes(PS.rowSub) }) {
                Text(lastSeenLine(user))
                if (user.deleted) {
                    Span({ classes(AS.warn) }) {
                        Text(
                            " · " + t(
                                "аккаунт удалён",
                                "аккаунт жойылған",
                                "account deleted",
                            ),
                        )
                    }
                }
            }
        }

        // Заказы и деньги — то, ради чего строку и открывают: по ним
        // видно, живой это покупатель или зарегистрировался и пропал.
        Span({ classes(PS.tag, if (user.ordersPicked > 0) PS.tagDone else PS.tagDead) }) {
            Text(
                t(
                    "${user.ordersPicked} из ${user.ordersTotal} забрал",
                    "${user.ordersTotal} ішінен ${user.ordersPicked} алды",
                    "picked up ${user.ordersPicked} of ${user.ordersTotal}",
                ),
            )
        }
        Span({ style { property("font-weight", "800") } }) { Text(user.spent.tenge()) }
    }
}

/**
 * «Был здесь» одной строкой.
 *
 * Пустое `lastSeenAt` — это аккаунт, заведённый до того, как сервер начал
 * отмечать присутствие, а не человек, который никогда не заходил: путать
 * эти две вещи в поддержке дороже, чем написать длиннее.
 */
private fun lastSeenLine(user: AdminUserDto): String = when {
    user.online -> t("сейчас в приложении", "қазір қосымшада", "in the app right now")
    user.lastSeenAt != null -> t(
        "был здесь ${humanTime(user.lastSeenAt!!)}",
        "соңғы рет ${humanTime(user.lastSeenAt!!)}",
        "last seen ${humanTime(user.lastSeenAt!!)}",
    )
    else -> t(
        "активность не отмечалась",
        "белсенділік белгіленбеген",
        "no activity recorded",
    )
}
