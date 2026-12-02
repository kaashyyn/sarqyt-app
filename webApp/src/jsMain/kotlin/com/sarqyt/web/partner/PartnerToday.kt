package com.sarqyt.web.partner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.web.Ic
import com.sarqyt.web.Icon
import com.sarqyt.api.MerchantOrderDto
import com.sarqyt.model.OrderStatus
import com.sarqyt.web.i18n.count
import com.sarqyt.web.i18n.t
import com.sarqyt.web.i18n.title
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
 * «Сегодня» — рабочий экран смены.
 *
 * Первым делом приём кода: за день его вводят десятки раз, а бокс выставляют
 * один раз, поэтому наверху именно он, а не публикация.
 */
@Composable
fun TodayScreen(store: PartnerStore, onGoToBoxes: () -> Unit) {
    val today = store.todayOrders
    val waiting = store.waitingPickup

    Section {
        H1({ classes(PS.h1) }) { Text(t("Смена ${humanDate(todayIso())}", "${humanDate(todayIso())} ауысымы", "${humanDate(todayIso())}’s shift")) }
        P({ classes(PS.sub) }) {
            Text(
                if (waiting.isEmpty()) {
                    t(
                        "Все заказы закрыты. Можно выставить боксы на завтра.",
                        "Барлық тапсырыс жабылды. Ертеңге бокс қоюға болады.",
                        "All orders are closed. You can publish boxes for tomorrow.",
                    )
                } else {
                    val n = count(waiting.size, "заказ", "заказа", "заказов", "тапсырыс", "order", "orders")
                    t("$n ждёт выдачи", "$n беруді күтуде", "$n waiting to be collected")
                },
            )
        }

        Div({ classes(PS.sectionGap) }) { PickupBox(store) }

        Div({ classes(PS.sectionGap) }) { PickupQrCard(store) }

        Div({ classes(PS.sectionGap, PS.stats) }) {
            Stat(today.count { it.status == OrderStatus.PICKED_UP }.toString(), t("выдано за сегодня", "бүгін берілді", "handed over today"))
            Stat(waiting.size.toString(), t("ждут выдачи", "беруді күтуде", "waiting for pickup"))
            // Без нашего сбора — как в строках заказов и в выплатах.
            Stat(store.payout(today).tenge(), t("продано на сумму", "сатылған сома", "sold for"))
            Stat(store.payout(today).tenge(), t("к выплате вам", "сізге төленеді", "your payout"))
        }

        Div({ classes(PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text(t("Ждут выдачи", "Беруді күтуде", "Waiting for pickup")) }
            P({ classes(PS.sub) }) {
                Text(
                    t(
                        "Отсортированы по времени окна — кто раньше придёт, тот выше",
                        "Беру уақыты бойынша сұрыпталған — ерте келетіні жоғарыда",
                        "Sorted by pickup window — whoever comes first is on top",
                    ),
                )
            }

            Div({ classes(PS.list); style { property("margin-top", "14px") } }) {
                if (waiting.isEmpty()) {
                    Div({ classes(PS.emptyState) }) {
                        Text(
                            t(
                                "Сейчас никто не ждёт выдачи. Как только гость оплатит бокс, заказ появится здесь.",
                                "Қазір ешкім күтіп тұрған жоқ. Қонақ боксты төлегенде тапсырыс осында пайда болады.",
                                "Nobody is waiting right now. As soon as a guest pays for a box the order appears here.",
                            ),
                        )
                    }
                } else {
                    waiting.forEach { OrderRow(store, it) }
                }
            }
        }

        Div({ classes(PS.sectionGap) }) {
            Button({ classes(PS.btn, PS.btnPrimary); onClick { onGoToBoxes() } }) {
                Text(t("Выставить бокс", "Бокс қою", "Publish a box"))
            }
        }
    }
}

/** Поле ввода кода выдачи. */
@Composable
private fun PickupBox(store: PartnerStore) {
    var code by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<PartnerStore.PickupResult?>(null) }

    fun submit() {
        if (code.length != 6 || store.pickupSubmitting) return
        store.confirmPickup(code) { r ->
            result = r
            if (r is PartnerStore.PickupResult.Ok) code = ""
        }
    }

    Div({ classes(PS.pickup) }) {
        Div({ classes(PS.label); style { property("color", "rgba(234,251,244,.6)") } }) {
            Text(t("Выдача заказа", "Тапсырысты беру", "Hand over an order"))
        }
        P({ classes(PS.sub); style { property("color", "rgba(234,251,244,.75)") } }) {
            Text(
                t(
                    "Введите 6 цифр с экрана гостя — или дайте ему отсканировать ваш QR ниже",
                    "Қонақтың экранындағы 6 санды енгізіңіз — немесе төмендегі QR-ды сканерлетіңіз",
                    "Type the 6 digits from the guest’s screen — or let them scan your QR below",
                ),
            )
        }

        Div({ classes(PS.pickupRow) }) {
            Input(InputType.Text) {
                classes(PS.codeInput)
                attr("placeholder", "000000")
                attr("inputmode", "numeric")
                attr("maxlength", "6")
                attr("aria-label", t("Код выдачи", "Беру коды", "Pickup code"))
                value(code)
                onInput { ev ->
                    code = ev.value.filter { it.isDigit() }.take(6)
                    result = null
                }
                onKeyDown { if (it.key == "Enter") submit() }
            }
            Button({
                classes(PS.btnBig)
                if (code.length != 6 || store.pickupSubmitting) attr("disabled", "")
                onClick { submit() }
            }) {
                Icon(Ic.check(17))
                Text(t("Выдать", "Беру", "Hand over"))
            }
        }

        when (val r = result) {
            is PartnerStore.PickupResult.Ok ->
                Div({ classes(PS.note, PS.noteOk) }) {
                    Text(
                        t(
                            "Выдано: ${r.order.id}, ${r.order.customer}. Заказ закрыт.",
                            "Берілді: ${r.order.id}, ${r.order.customer}. Тапсырыс жабылды.",
                            "Handed over: ${r.order.id}, ${r.order.customer}. Order closed.",
                        ),
                    )
                }

            is PartnerStore.PickupResult.Failed ->
                Div({ classes(PS.note, PS.noteErr) }) { Text(r.message) }

            null -> Unit
        }
    }
}

/**
 * QR заведения: его печатают и держат у кассы.
 *
 * Второй путь выдачи. Ввод кода требует, чтобы у кассира было под рукой
 * устройство с открытым кабинетом; наклейке не нужно ничего — гость
 * наводит камеру и закрывает свой заказ сам.
 */
@Composable
private fun PickupQrCard(store: PartnerStore) {
    var open by remember { mutableStateOf(false) }
    val qr = store.pickupQr

    Div({ classes(PS.card) }) {
        H2({ classes(PS.h2) }) { Text(t("QR для гостей", "Қонақтарға арналған QR", "QR for guests")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Распечатайте и положите у кассы. Гость наводит камеру — заказ закрывается сам.",
                    "Басып шығарып, кассаға қойыңыз. Қонақ камераны бағыттайды — тапсырыс өзі жабылады.",
                    "Print it and keep it by the till. The guest points a camera and the order closes itself.",
                ),
            )
        }

        if (!open) {
            Button({
                classes(PS.btn, PS.btnGhost)
                style { property("margin-top", "16px") }
                onClick {
                    open = true
                    store.loadPickupQr()
                }
            }) { Text(t("Показать QR", "QR көрсету", "Show QR")) }
            return@Div
        }

        if (qr == null) {
            P({ classes(PS.sub); style { property("margin-top", "16px") } }) {
                Text(t("Загружаем…", "Жүктелуде…", "Loading…"))
            }
            return@Div
        }

        // Картинку отдаёт сервер готовым SVG, поэтому вставляем разметкой:
        // рисовать QR второй раз в браузере ради того же результата незачем.
        Div({
            classes(PS.qrBox)
            ref { el ->
                el.innerHTML = qr.svg
                onDispose { }
            }
        })

        Div({ classes(PS.qrLink) }) { Text(qr.url) }

        Div({ classes(PS.pickupRow); style { property("margin-top", "14px") } }) {
            Button({
                classes(PS.btn, PS.btnPrimary)
                onClick { kotlinx.browser.window.print() }
            }) { Text(t("Распечатать", "Басып шығару", "Print")) }

            Button({
                classes(PS.btn, PS.btnGhost, PS.btnDanger)
                attr(
                    "title",
                    t(
                        "Старая наклейка перестанет работать",
                        "Ескі жапсырма жұмысын тоқтатады",
                        "The old sticker will stop working",
                    ),
                )
                onClick { store.rotatePickupQr() }
            }) { Text(t("Перевыпустить", "Қайта шығару", "Reissue")) }
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Div({ classes(PS.card, PS.cardTight) }) {
        Div({ classes(PS.statNum) }) { Text(value) }
        Div({ classes(PS.statLabel) }) { Text(label) }
    }
}

/** Строка заказа с действиями. */
@Composable
fun OrderRow(store: PartnerStore, order: MerchantOrderDto, showCode: Boolean = true) {
    Div({ classes(PS.row) }) {
        if (showCode) Span({ classes(PS.code) }) { Text(order.pickupCode) }

        Div({ classes(PS.grow) }) {
            Div({ classes(PS.rowTitle) }) { Text(order.customer) }
            // Что выдавать и сколько это стоит для заведения — без нашего сбора.
            val item = order.itemTitle
                .ifBlank { store.listings.firstOrNull { it.id == order.listingId }?.title.orEmpty() }
                .ifBlank { t("Сюрприз-бокс", "Сюрприз-бокс", "Surprise box") }
            Div({ classes(PS.rowSub) }) { Text(item) }
            Div({ classes(PS.rowSub) }) {
                Text(listOf(order.id, order.window, order.itemPrice.coerceAtLeast(0).tenge()).joinToString(" · "))
            }
        }

        when (order.status) {
            OrderStatus.ACTIVE -> {
                Button({
                    classes(PS.btn, PS.btnPrimary)
                    onClick { store.confirmPickup(order.pickupCode) {} }
                }) { Text(t("Выдать", "Беру", "Hand over")) }
                Button({
                    classes(PS.btn, PS.btnGhost)
                    attr("title", t("Гость не пришёл до конца окна", "Қонақ уақыт біткенше келмеді", "The guest never came before the window closed"))
                    onClick { store.markNoShow(order.id) }
                }) { Text(t("Не пришёл", "Келмеді", "No-show")) }
            }

            OrderStatus.PICKED_UP -> Span({ classes(PS.tag, PS.tagDone) }) { Text(order.status.title()) }
            OrderStatus.NO_SHOW -> Span({ classes(PS.tag, PS.tagActive) }) { Text(order.status.title()) }
            OrderStatus.CANCELLED -> Span({ classes(PS.tag, PS.tagDead) }) { Text(order.status.title()) }
        }
    }
}
