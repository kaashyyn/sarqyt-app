package com.sarqyt.web.partner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.model.Listing
import com.sarqyt.model.ListingKind
import com.sarqyt.web.i18n.count
import com.sarqyt.web.i18n.t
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
    Window("18:30", "19:30", t("Ранний вечер", "Ерте кеш", "Early evening")),
    Window("19:00", "20:00", t("Вечер", "Кеш", "Evening")),
    Window("20:00", "21:00", t("Перед закрытием", "Жабылар алдында", "Before closing")),
    Window("20:30", "21:30", t("Позднее закрытие", "Кеш жабылу", "Late closing")),
    Window("21:00", "22:30", t("Ночное", "Түнгі", "Night")),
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
        H1({ classes(PS.h1) }) { Text(t("Боксы", "Бокстар", "Boxes")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Выставьте то, что иначе уйдёт в мусор к концу смены",
                    "Ауысым соңында қоқысқа кетер нәрсені қойыңыз",
                    "Publish what would otherwise hit the bin by the end of the shift",
                ),
            )
        }

        Div({ classes(PS.sectionGap) }) { NewBoxForm(store) }

        Div({ classes(PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text(t("Опубликованные", "Жарияланғандар", "Published")) }
            P({ classes(PS.sub) }) {
                Text(t("Гости видят их в приложении прямо сейчас", "Қонақтар оларды қосымшада дәл қазір көреді", "Guests see them in the app right now"))
            }

            Div({ classes(PS.list); style { property("margin-top", "14px") } }) {
                val active = store.listings
                if (active.isEmpty()) {
                    Div({ classes(PS.emptyState) }) {
                        Text(
                            t(
                                "Ничего не опубликовано. Пока боксов нет, заведение не показывается в приложении.",
                                "Ештеңе жарияланбаған. Бокс болмаса, мекеме қосымшада көрінбейді.",
                                "Nothing published. With no boxes your venue does not appear in the app.",
                            ),
                        )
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
    var kind by remember { mutableStateOf(ListingKind.SURPRISE_BOX) }
    var price by remember { mutableStateOf(1200) }
    var bags by remember { mutableStateOf(4) }
    var window by remember { mutableStateOf(WINDOWS[2]) }
    var date by remember { mutableStateOf(todayIso()) }
    var description by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var photoUrl by remember { mutableStateOf("") }

    val isItem = kind == ListingKind.ITEM

    // Старая цена нужна и покупателю (видит скидку), и нам (считаем спасённое).
    // У бокса это тройка — типичное соотношение сюрприз-боксов; у позиции
    // двойка: её обычную цену покупатель знает и втрое завышенной не поверит.
    val oldPrice = if (isItem) price * 2 else price * 3
    // Сервисный сбор платит покупатель сверх цены, поэтому заведению
    // достаётся цена бокса целиком — вычитать нечего.
    val fee = store.serviceFee

    Div({ classes(PS.card) }) {
        H2({ classes(PS.h2) }) {
            Text(
                if (isItem) t("Выставить позицию", "Позиция қою", "Publish an item")
                else t("Выставить бокс", "Бокс қою", "Publish a box"),
            )
        }
        P({ classes(PS.sub) }) {
            Text(
                if (isItem) {
                    t(
                        "Конкретное блюдо: гость видит название и знает, за чем идёт",
                        "Нақты тағам: қонақ атауын көреді және не үшін келетінін біледі",
                        "A specific dish: the guest sees the name and knows what they are coming for",
                    )
                } else {
                    t("Три касания: цена, количество, окно выдачи", "Үш түрту: баға, саны, беру уақыты", "Three taps: price, quantity, pickup window")
                },
            )
        }

        // Тип решает всё остальное в форме, поэтому стоит первым:
        // выбрать его после цены и описания значит переписать их заново.
        Div({ style { property("margin-top", "22px") } }) {
            Div({ classes(PS.label) }) { Text(t("Что выставляем", "Нені қоямыз", "What are we publishing")) }
            Div({ classes(PS.chips) }) {
                Button({
                    if (!isItem) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                    onClick { kind = ListingKind.SURPRISE_BOX }
                }) { Text(t("Сюрприз-бокс", "Сюрприз-бокс", "Surprise box")) }
                Button({
                    if (isItem) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                    onClick { kind = ListingKind.ITEM }
                }) { Text(t("Конкретная позиция", "Нақты позиция", "Specific item")) }
            }
        }

        if (isItem) {
            Div({ style { property("margin-top", "20px") } }) {
                Div({ classes(PS.label) }) { Text(t("Название позиции", "Позиция атауы", "Item name")) }
                Input(InputType.Text) {
                    classes(PS.field)
                    attr(
                        "placeholder",
                        t("Например: круассан с миндалём", "Мысалы: бадаммен круассан", "For example: almond croissant"),
                    )
                    attr("maxlength", "120")
                    value(title)
                    onInput { title = it.value }
                }
            }

            Div({ style { property("margin-top", "20px") } }) {
                Div({ classes(PS.label) }) {
                    Text(t("Ссылка на фото (необязательно)", "Фото сілтемесі (міндетті емес)", "Photo link (optional)"))
                }
                Input(InputType.Text) {
                    classes(PS.field)
                    attr("placeholder", "https://…")
                    attr("maxlength", "500")
                    value(photoUrl)
                    onInput { photoUrl = it.value }
                }
                P({ classes(PS.sub) }) {
                    Text(
                        t(
                            "Без ссылки в карточке будет фото заведения",
                            "Сілтемесіз карточкада мекеменің фотосы тұрады",
                            "Without a link the card shows the venue photo",
                        ),
                    )
                }
            }
        }

        Div({ style { property("margin-top", "22px") } }) {
            Div({ classes(PS.label) }) { Text(t("Цена для гостя", "Қонаққа баға", "Price for the guest")) }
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
            Div({ classes(PS.label) }) {
                Text(
                    if (isItem) t("Сколько порций", "Қанша порция", "How many portions")
                    else t("Сколько боксов", "Қанша бокс", "How many boxes"),
                )
            }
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
            Div({ classes(PS.label) }) { Text(t("Окно выдачи", "Беру уақыты", "Pickup window")) }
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
            Div({ classes(PS.label) }) { Text(t("Когда", "Қашан", "When")) }
            Div({ classes(PS.chips) }) {
                listOf(todayIso() to t("Сегодня", "Бүгін", "Today"), tomorrowIso() to t("Завтра", "Ертең", "Tomorrow")).forEach { (iso, title) ->
                    Button({
                        if (iso == date) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                        onClick { date = iso }
                    }) { Text(title) }
                }
            }
        }

        Div({ style { property("margin-top", "20px") } }) {
            Div({ classes(PS.label) }) {
                Text(
                    if (isItem) t("Состав (необязательно)", "Құрамы (міндетті емес)", "Details (optional)")
                    else t("Что внутри (необязательно)", "Ішінде не бар (міндетті емес)", "What’s inside (optional)"),
                )
            }
            Input(InputType.Text) {
                classes(PS.field)
                attr(
                    "placeholder",
                    if (isItem) {
                        t(
                            "Например: миндальный крем, испечён утром",
                            "Мысалы: бадам кремі, таңертең пісірілген",
                            "For example: almond cream, baked this morning",
                        )
                    } else {
                        t(
                            "Например: ассорти выпечки — круассаны, слойки, булочки",
                            "Мысалы: нан-тоқаш жиынтығы — круассан, қатпарлы нан, тоқаш",
                            "For example: assorted pastry — croissants, puffs, buns",
                        )
                    },
                )
                attr("maxlength", "120")
                value(description)
                onInput { description = it.value }
            }
        }

        Div({ classes(PS.summary) }) {
            Text(t("Гость заплатит ", "Қонақ төлейді: ", "The guest pays "))
            Span({ classes(PS.accent) }) { Text(price.tenge()) }
            Text(t(" вместо ", " орнына ", " instead of "))
            Span({ style { property("text-decoration", "line-through") } }) { Text(oldPrice.tenge()) }
            Text(
                t(
                    " (из них ${fee.tenge()} — сервисный сбор Sarqyt App). Вам придёт ",
                    " (оның ${fee.tenge()} — Sarqyt App сервистік алымы). Сізге түседі ",
                    " (of which ${fee.tenge()} is the Sarqyt App service fee). You receive ",
                ),
            )
            Span({ classes(PS.accent) }) { Text(price.tenge()) }
            Text(t(" с бокса, ", " бокстан, ", " per box, "))
            Span({ classes(PS.accent) }) {
                Text((bags * price).tenge())
            }
Text(t(" если разберут все $bags.", " егер барлық $bags бокс сатылса.", " if all $bags are taken."))
        }

        // Позиция без названия — это бокс, который в приложении выглядит
        // сломанным: сервер её всё равно отклонит, но лучше не дать нажать.
        val ready = !isItem || title.trim().length >= 2

        Button({
            classes(PS.btn, PS.btnPrimary)
            style { property("margin-top", "18px"); property("height", "52px"); property("padding", "0 24px") }
            if (!ready) attr("disabled", "")
            onClick {
                store.addListing(
                    description = description.trim().ifBlank {
                        if (isItem) title.trim()
                        else defaultDescription(store.merchant?.category?.name?.lowercase() ?: "")
                    },
                    price = price,
                    oldPrice = oldPrice,
                    bags = bags,
                    date = date,
                    from = window.from,
                    to = window.to,
                    kind = kind,
                    title = title.trim(),
                    photoUrl = photoUrl.trim(),
                )
                description = ""
                title = ""
                photoUrl = ""
            }
        }) { Text(t("Опубликовать", "Жариялау", "Publish")) }
    }
}

@Composable
private fun ListingRow(store: PartnerStore, l: Listing) {
    Div({ classes(PS.row) }) {
        Div({ classes(PS.grow) }) {
            // В своём кабинете название заведения бесполезно, поэтому
            // не headline: у позиции показываем её имя, у бокса — состав.
            Div({ classes(PS.rowTitle) }) { Text(l.title.ifBlank { l.description }) }
            Div({ classes(PS.rowSub) }) {
                Text("${l.pickupTime} · ${l.price.tenge()} · −${l.discountPercent}%")
            }
        }

        Span({ classes(PS.tag, if (l.bagsLeft > 0) PS.tagDone else PS.tagDead) }) {
            Text(
                if (l.bagsLeft > 0) {
                    t(
                        "${l.bagsLeft} из ${l.bagsTotal} осталось",
                        "${l.bagsTotal}-тен ${l.bagsLeft} қалды",
                        "${l.bagsLeft} of ${l.bagsTotal} left",
                    )
                } else {
                    t("Разобрали все ${l.bagsTotal}", "Барлық ${l.bagsTotal} бокс сатылды", "All ${l.bagsTotal} taken")
                },
            )
        }

        Button({
            classes(PS.btn, PS.btnGhost, PS.btnDanger)
            onClick { store.withdraw(l.id) }
        }) { Text(t("Снять", "Алып тастау", "Withdraw")) }
    }
}

/** Подстановка, если партнёр не стал описывать содержимое. */
private fun defaultDescription(category: String): String = when (category) {
    "bakery" -> t("Сюрприз-бокс: выпечка дня", "Сюрприз-бокс: күн наны", "Surprise box: today’s bakes")
    "coffee" -> t("Сюрприз-бокс: кофейня", "Сюрприз-бокс: кофехана", "Surprise box: coffee shop")
    "grocery" -> t("Сюрприз-бокс: продукты дня", "Сюрприз-бокс: күн азығы", "Surprise box: today’s groceries")
    else -> t("Сюрприз-бокс от заведения", "Мекеменің сюрприз-боксы", "Surprise box from the venue")
}
