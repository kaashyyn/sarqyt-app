package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.AdminSupportTicketDto
import com.sarqyt.api.SUPPORT_MESSAGE_MAX
import com.sarqyt.api.SUPPORT_TEMPLATES
import com.sarqyt.api.SupportAuthor
import com.sarqyt.api.SupportTemplate
import com.sarqyt.api.SupportTicketStatus
import com.sarqyt.web.i18n.L
import com.sarqyt.web.i18n.Lang
import com.sarqyt.web.i18n.t
import com.sarqyt.web.partner.PS
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import org.jetbrains.compose.web.dom.TextArea
import kotlin.js.Date

/**
 * Поддержка: очередь переписок и ответ в чат.
 *
 * Отвечает один человек, поэтому здесь нет ни назначения исполнителя,
 * ни статусов «в работе»: вся работа — разобрать тех, кто написал
 * последним. Ждущие ответа стоят первыми и помечены полосой.
 *
 * Шаблон вставляется в поле, а не отправляется по нажатию: половина
 * ответов требует дописать номер заказа или сумму, а отправленный
 * мимо шаблон отозвать уже нельзя.
 */
@Composable
fun AdminSupportScreen(store: AdminStore) {
    var draft by remember { mutableStateOf("") }
    val openId = store.supportTicketId

    Section {
        H1({ classes(PS.h1) }) { Text(t("Поддержка", "Қолдау қызметі", "Support")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Переписки с покупателями. Ждущие ответа — сверху; ответ приходит человеку в приложение сразу.",
                    "Сатып алушылармен жазысу. Жауап күтетіндері — жоғарыда; жауап қосымшаға бірден келеді.",
                    "Chats with customers. Those waiting for a reply come first; the answer reaches the app right away.",
                ),
            )
        }

        Div({ classes(AS.supportSplit); style { property("margin-top", "14px") } }) {

            // ── Очередь ──────────────────────────────────────
            Div({ classes(AS.rows) }) {
                if (store.supportTickets.isEmpty()) {
                    Div({ classes(PS.emptyState) }) {
                        Text(
                            t(
                                "Пока никто не писал. Это нормальное состояние — не повод искать поломку.",
                                "Әзірге ешкім жазбады. Бұл қалыпты жағдай — ақаулық іздеудің қажеті жоқ.",
                                "Nobody has written yet. That's a normal state, not a sign something is broken.",
                            ),
                        )
                    }
                }
                store.supportTickets.forEach { ticket ->
                    TicketRow(
                        ticket = ticket,
                        selected = ticket.id == openId,
                        onOpen = {
                            store.openSupportTicket(ticket.id)
                            draft = ""
                        },
                    )
                }
            }

            // ── Переписка ────────────────────────────────────
            Div({ classes(PS.card) }) {
                val thread = store.supportThread
                val ticket = store.supportTickets.firstOrNull { it.id == openId }

                if (openId == null) {
                    P({ classes(PS.sub) }) {
                        Text(
                            t(
                                "Выберите переписку слева.",
                                "Сол жақтан жазысуды таңдаңыз.",
                                "Pick a chat on the left.",
                            ),
                        )
                    }
                    return@Div
                }

                Div({ classes(PS.row) }) {
                    Div({ classes(PS.grow) }) {
                        Div({ classes(PS.rowTitle) }) { Text(ticket?.userName.orEmpty().ifBlank { openId }) }
                        Div({ classes(PS.rowSub) }) {
                            Text(listOfNotNull(ticket?.userEmail?.takeIf { it.isNotBlank() }, openId).joinToString(" · "))
                        }
                    }
                    Button({
                        classes(PS.btn, PS.btnGhost)
                        onClick { store.closeSupportTicket() }
                    }) { Text(t("Закрыть", "Жабу", "Close")) }
                }

                if (thread == null) {
                    P({ classes(PS.sub) }) { Text(t("Загружаем…", "Жүктелуде…", "Loading…")) }
                    return@Div
                }

                Div({ classes(AS.chat); style { property("margin-top", "12px") } }) {
                    if (thread.messages.isEmpty()) {
                        P({ classes(PS.sub) }) {
                            Text(t("Сообщений нет", "Хабарлама жоқ", "No messages"))
                        }
                    }
                    thread.messages.forEach { message ->
                        val ours = message.author == SupportAuthor.SUPPORT
                        Div({ classes(AS.bubble, if (ours) AS.bubbleOurs else AS.bubbleTheirs) }) {
                            Text(message.text)
                        }
                        Div({
                            if (ours) classes(AS.bubbleTime, AS.bubbleTimeOurs) else classes(AS.bubbleTime)
                        }) {
                            Text(
                                (if (ours) t("мы · ", "біз · ", "us · ") else "") + clockTime(message.createdAt),
                            )
                        }
                    }
                }

                // Шаблоны. Вставляются к тому, что уже набрано: ответ часто
                // собирается из приветствия и сути.
                Div({ classes(PS.chips); style { property("margin-top", "12px") } }) {
                    SUPPORT_TEMPLATES.forEach { template ->
                        Button({
                            classes(PS.chip)
                            attr("type", "button")
                            onClick {
                                val text = template.text(L.current)
                                draft = if (draft.isBlank()) text else draft.trimEnd() + "\n\n" + text
                            }
                        }) { Text(template.title(L.current)) }
                    }
                }

                TextArea(draft) {
                    classes(PS.field)
                    style {
                        property("margin-top", "10px")
                        property("min-height", "96px")
                        property("resize", "vertical")
                    }
                    attr(
                        "placeholder",
                        t("Ответ покупателю", "Сатып алушыға жауап", "Reply to the customer"),
                    )
                    attr("maxlength", SUPPORT_MESSAGE_MAX.toString())
                    onInput { draft = it.value }
                }

                Div({ classes(PS.formActions) }) {
                    Button({
                        classes(PS.btn, PS.btnPrimary)
                        if (draft.isBlank() || store.supportSending) attr("disabled", "")
                        onClick {
                            val sentDraft = draft
                            store.replySupport(sentDraft) {
                                if (draft == sentDraft) draft = ""
                            }
                        }
                    }) {
                        Text(
                            if (store.supportSending) t("Отправляем…", "Жіберілуде…", "Sending…")
                            else t("Ответить", "Жауап беру", "Reply"),
                        )
                    }

                    // Закрытие — отметка для очереди, а не запрет: следующее
                    // сообщение покупателя открывает переписку заново.
                    val closed = thread.status == SupportTicketStatus.CLOSED
                    Button({
                        classes(PS.btn, PS.btnGhost)
                        onClick {
                            store.setSupportStatus(
                                if (closed) SupportTicketStatus.OPEN else SupportTicketStatus.CLOSED,
                            )
                        }
                    }) {
                        Text(
                            if (closed) t("Открыть заново", "Қайта ашу", "Reopen")
                            else t("Пометить решённой", "Шешілді деп белгілеу", "Mark resolved"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TicketRow(ticket: AdminSupportTicketDto, selected: Boolean, onOpen: () -> Unit) {
    Div({
        when {
            selected -> classes(AS.rowCard, AS.ticketOpen)
            ticket.awaitingReply -> classes(AS.rowCard, AS.ticketWaiting)
            else -> classes(AS.rowCard)
        }
        style { property("cursor", "pointer") }
        onClick { onOpen() }
    }) {
        Div({ classes(PS.row) }) {
            Div({ classes(PS.grow) }) {
                Div({ classes(PS.rowTitle) }) { Text(ticket.userName) }
                Div({ classes(PS.rowSub) }) {
                    // Одна строка предпросмотра: переписку открывают,
                    // чтобы прочитать, а не читают прямо в списке.
                    Text(ticket.lastMessage.replace("\n", " ").take(80))
                }
            }
            Span({ classes(PS.rowSub) }) { Text(clockTime(ticket.lastMessageAt)) }
        }
        if (ticket.awaitingReply) {
            Span({ classes(PS.tag, PS.tagActive) }) { Text(t("ждёт ответа", "жауап күтуде", "waiting")) }
        } else if (ticket.status == SupportTicketStatus.CLOSED) {
            Span({ classes(PS.tag, PS.tagDead) }) { Text(t("решено", "шешілді", "resolved")) }
        }
    }
}

/**
 * Время реплики в часовом поясе смотрящего.
 *
 * Сервер отдаёт секунды epoch, а панель открывают из Алматы — приводит
 * их браузер: у него, в отличие от сервера, есть пояс человека.
 */
private fun clockTime(epochSeconds: Long): String {
    if (epochSeconds <= 0) return ""
    val date = Date(epochSeconds * 1000.0)
    val today = Date()
    val sameDay = date.getFullYear() == today.getFullYear() &&
        date.getMonth() == today.getMonth() &&
        date.getDate() == today.getDate()
    val clock = date.getHours().toString().padStart(2, '0') + ":" +
        date.getMinutes().toString().padStart(2, '0')
    return if (sameDay) clock else "${date.getDate()}.${(date.getMonth() + 1).toString().padStart(2, '0')} $clock"
}

private fun SupportTemplate.title(lang: Lang): String = when (lang) {
    Lang.RU -> titleRu
    Lang.KZ -> titleKz
    Lang.EN -> titleEn
}

private fun SupportTemplate.text(lang: Lang): String = when (lang) {
    Lang.RU -> textRu
    Lang.KZ -> textKz
    Lang.EN -> textEn
}
