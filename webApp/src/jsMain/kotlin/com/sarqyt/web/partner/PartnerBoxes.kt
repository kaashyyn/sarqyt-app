package com.sarqyt.web.partner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.model.Listing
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

// Пресеты. Заведение вечером не считает и не печатает — оно тыкает.
private val PRICE_PRESETS = listOf(700, 900, 1200, 1500, 1800, 2200)
private val BAG_PRESETS = listOf(2, 3, 4, 5, 6, 8, 10)

private data class Window(val from: String, val to: String, val title: String)

private val WINDOWS = listOf(
    Window("18:30", "19:30", "Ранний вечер"),
    Window("19:00", "20:00", "Вечер"),
    Window("20:00", "21:00", "Перед закрытием"),
    Window("20:30", "21:30", "Позднее закрытие"),
    Window("21:00", "22:30", "Ночное"),
)

/**
 * Экран боксов: список активных + форма публикации.
 *
 * Форма собрана на пресетах, а не на полях ввода: партнёр выставляет остаток
 * в последние минуты смены, и если это дольше минуты — он просто перестанет
 * это делать, а вместе с этим кончится и товар на витрине.
 */
@Composable
fun BoxesScreen(store: PartnerStore) {
    Section {
        H1({ classes(PS.h1) }) { Text("Боксы") }
        P({ classes(PS.sub) }) { Text("Выставьте то, что иначе уйдёт в мусор к концу смены") }

        Div({ classes(PS.sectionGap) }) { NewBoxForm(store) }

        Div({ classes(PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text("Опубликованные") }
            P({ classes(PS.sub) }) { Text("Гости видят их в приложении прямо сейчас") }

            Div({ classes(PS.list); style { property("margin-top", "14px") } }) {
                val active = store.listings
                if (active.isEmpty()) {
                    Div({ classes(PS.emptyState) }) {
                        Text("Ничего не опубликовано. Пока боксов нет, заведение не показывается в приложении.")
                    }
                } else {
                    active.forEach { ListingRow(store, it) }
                }
            }
        }
    }
}

@Composable
private fun NewBoxForm(store: PartnerStore) {
    var price by remember { mutableStateOf(1200) }
    var bags by remember { mutableStateOf(4) }
    var window by remember { mutableStateOf(WINDOWS[2]) }
    var date by remember { mutableStateOf(todayIso()) }
    var description by remember { mutableStateOf("") }

    // Старая цена нужна и покупателю (видит скидку), и нам (считаем спасённое).
    // Тройка — типичное соотношение у сюрприз-боксов, партнёр может поправить.
    val oldPrice = price * 3
    val commissionPct = store.merchant?.commissionPct ?: 25

    Div({ classes(PS.card) }) {
        H2({ classes(PS.h2) }) { Text("Выставить бокс") }
        P({ classes(PS.sub) }) { Text("Три касания: цена, количество, окно выдачи") }

        Div({ style { property("margin-top", "22px") } }) {
            Div({ classes(PS.label) }) { Text("Цена для гостя") }
            Div({ classes(PS.chips) }) {
                PRICE_PRESETS.forEach { p ->
                    Button({
                        if (p == price) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                        onClick { price = p }
                    }) { Text(p.tenge()) }
                }
            }
        }

        Div({ style { property("margin-top", "20px") } }) {
            Div({ classes(PS.label) }) { Text("Сколько боксов") }
            Div({ classes(PS.chips) }) {
                BAG_PRESETS.forEach { b ->
                    Button({
                        if (b == bags) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                        onClick { bags = b }
                    }) { Text(b.toString()) }
                }
            }
        }

        Div({ style { property("margin-top", "20px") } }) {
            Div({ classes(PS.label) }) { Text("Окно выдачи") }
            Div({ classes(PS.chips) }) {
                WINDOWS.forEach { w ->
                    Button({
                        if (w == window) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                        attr("title", w.title)
                        onClick { window = w }
                    }) { Text("${w.from}–${w.to}") }
                }
            }
        }

        Div({ style { property("margin-top", "20px") } }) {
            Div({ classes(PS.label) }) { Text("Когда") }
            Div({ classes(PS.chips) }) {
                listOf(todayIso() to "Сегодня", tomorrowIso() to "Завтра").forEach { (iso, title) ->
                    Button({
                        if (iso == date) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                        onClick { date = iso }
                    }) { Text(title) }
                }
            }
        }

        Div({ style { property("margin-top", "20px") } }) {
            Div({ classes(PS.label) }) { Text("Что внутри (необязательно)") }
            Input(InputType.Text) {
                classes(PS.field)
                attr("placeholder", "Например: ассорти выпечки — круассаны, слойки, булочки")
                attr("maxlength", "120")
                value(description)
                onInput { description = it.value }
            }
        }

        Div({ classes(PS.summary) }) {
            Text("Гость заплатит ")
            Span({ classes(PS.accent) }) { Text(price.tenge()) }
            Text(" вместо ")
            Span({ style { property("text-decoration", "line-through") } }) { Text(oldPrice.tenge()) }
            Text(". Комиссия Sarqyt App $commissionPct% — вам придёт ")
            Span({ classes(PS.accent) }) { Text((price - price * commissionPct / 100).tenge()) }
            Text(" с бокса, ")
            Span({ classes(PS.accent) }) {
                Text((bags * (price - price * commissionPct / 100)).tenge())
            }
            Text(" если разберут все $bags.")
        }

        Button({
            classes(PS.btn, PS.btnPrimary)
            style { property("margin-top", "18px"); property("height", "52px"); property("padding", "0 24px") }
            onClick {
                store.addListing(
                    description = description.trim().ifBlank {
                        defaultDescription(store.merchant?.category?.name?.lowercase() ?: "")
                    },
                    price = price,
                    oldPrice = oldPrice,
                    bags = bags,
                    date = date,
                    from = window.from,
                    to = window.to,
                )
                description = ""
            }
        }) { Text("Опубликовать") }
    }
}

@Composable
private fun ListingRow(store: PartnerStore, l: Listing) {
    Div({ classes(PS.row) }) {
        Div({ classes(PS.grow) }) {
            Div({ classes(PS.rowTitle) }) { Text(l.description) }
            Div({ classes(PS.rowSub) }) {
                Text("${l.pickupTime} · ${l.price.tenge()} · −${l.discountPercent}%")
            }
        }

        Span({ classes(PS.tag, if (l.bagsLeft > 0) PS.tagDone else PS.tagDead) }) {
            Text(
                if (l.bagsLeft > 0) "${l.bagsLeft} из ${l.bagsTotal} осталось"
                else "Разобрали все ${l.bagsTotal}",
            )
        }

        Button({
            classes(PS.btn, PS.btnGhost, PS.btnDanger)
            onClick { store.withdraw(l.id) }
        }) { Text("Снять") }
    }
}

/** Подстановка, если партнёр не стал описывать содержимое. */
private fun defaultDescription(category: String): String = when (category) {
    "bakery" -> "Сюрприз-бокс: выпечка дня"
    "coffee" -> "Сюрприз-бокс: кофейня"
    "grocery" -> "Сюрприз-бокс: продукты дня"
    else -> "Сюрприз-бокс от заведения"
}
