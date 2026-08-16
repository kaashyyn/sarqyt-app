package com.sarqyt.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.browser.document
import kotlinx.coroutines.delay
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Article
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.H3
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import com.sarqyt.model.Category
import com.sarqyt.web.i18n.cityTitle
import com.sarqyt.web.i18n.count
import com.sarqyt.web.i18n.t
import com.sarqyt.web.i18n.title
import com.sarqyt.web.i18n.word
import com.sarqyt.model.Listing
import org.w3c.dom.HTMLElement
import kotlin.math.roundToInt

// ─────────────────────────────────────────────────────────────
// Горизонтальная лента со стрелками
// ─────────────────────────────────────────────────────────────

@Composable
fun RailHeader(
    title: String,
    subtitle: String,
    showAllLink: Boolean = false,
    rail: HTMLElement?,
    atStart: Boolean = true,
    atEnd: Boolean = false,
) {
    Div({ classes(S.railHead) }) {
        Div {
            H2({ classes(S.h2) }) { Text(title) }
            P({ classes(S.sub) }) { Text(subtitle) }
        }
        Div({
            style {
                property("display", "flex")
                property("align-items", "center")
                property("gap", "16px")
            }
        }) {
            if (showAllLink) A("#all", { classes(S.linkAll) }) { Text(t("Все", "Барлығы", "All")) }
            Div({ classes(S.railNav) }) {
                Button({
                    classes(S.navBtn)
                    attr("aria-label", t("Назад", "Артқа", "Back"))
                    if (atStart) attr("disabled", "")
                    onClick { rail?.scrollByPage(-1) }
                }) { Icon(Ic.chevronLeft()) }
                Button({
                    classes(S.navBtn)
                    attr("aria-label", t("Вперёд", "Алға", "Forward"))
                    if (atEnd) attr("disabled", "")
                    onClick { rail?.scrollByPage(1) }
                }) { Icon(Ic.chevronRight()) }
            }
        }
    }
}

/**
 * Лента + шапка со стрелками. Состояние прокрутки хранится здесь,
 * чтобы гасить стрелку, когда дальше ехать некуда.
 */
@Composable
fun Rail(
    title: String,
    subtitle: String,
    showAllLink: Boolean = false,
    content: @Composable () -> Unit,
) {
    var el by remember { mutableStateOf<HTMLElement?>(null) }
    var atStart by remember { mutableStateOf(true) }
    var atEnd by remember { mutableStateOf(false) }

    fun sync(node: HTMLElement) {
        atStart = node.scrollLeft <= 2
        atEnd = node.scrollLeft >= node.scrollWidth - node.clientWidth - 2
    }

    Section {
        RailHeader(title, subtitle, showAllLink, el, atStart, atEnd)
        Div({
            classes(S.rail, S.noBar)
            onScroll { ev -> (ev.target as? HTMLElement)?.let(::sync) }
            ref { node ->
                el = node
                sync(node)
                onDispose { el = null }
            }
        }) { content() }
    }
}

// ─────────────────────────────────────────────────────────────
// Категории
// ─────────────────────────────────────────────────────────────

/**
 * Баннер, когда каталог не загрузился.
 *
 * Без него страница просто оказывалась пустой, и было непонятно, то ли
 * предложений нет, то ли сломался сайт. Это же состояние видно, когда
 * сайт выложен, а бэкенд ещё не поднят.
 */
@Composable
fun LoadErrorBanner(state: AppState) {
    if (!state.loadFailed) return
    Div({
        classes(S.emptyBox)
        style {
            property("margin-bottom", "28px")
            property("border-color", "rgba(248,113,113,.45)")
        }
    }) {
        Div({ style { property("font-weight", "800"); property("margin-bottom", "6px") } }) {
            Text(t("Каталог сейчас недоступен", "Каталог қазір қолжетімсіз", "The catalogue is unavailable"))
        }
        Text(
            t(
                "Не удалось загрузить предложения. Сервер недоступен.",
                "Ұсыныстарды жүктеу мүмкін болмады. Сервер қолжетімсіз.",
                "Could not load the offers. The server is unreachable.",
            ),
        )
        Div({ style { property("margin-top", "10px"); property("font-size", "13px") } }) {
            Text(
                t(
                    "Витрина работает от бэкенда Sarqyt App. Приложение можно скачать и сейчас.",
                    "Витрина Sarqyt App серверінен жұмыс істейді. Қосымшаны қазір де жүктеп алуға болады.",
                    "The storefront runs on the Sarqyt App backend. The app is available to download meanwhile.",
                ),
            )
        }
    }
}

@Composable
fun CategoryRail(state: AppState) {
    Rail(
        t("Что спасаем сегодня?", "Бүгін нені құтқарамыз?", "What are we saving today?"),
        t(
            "Сюрприз-боксы из заведений рядом — со скидкой до 70%",
            "Жақын жердегі мекемелердің сюрприз-бокстары — 70%-ға дейін жеңілдікпен",
            "Surprise boxes from venues nearby — up to 70% off",
        ),
    ) {
        CATEGORY_STYLE.forEach { (category, style) ->
            Button({
                classes(S.cat)
                onClick {
                    state.category = category
                    document.getElementById("all")?.scrollIntoView()
                }
            }) {
                Span({ classes(S.catTile); style { property("background", style.bg) } }) {
                    Icon(style.icon(46), S.catIcon)
                }
                Span({ classes(S.catName) }) { Text(category.title()) }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
// Баннеры
// ─────────────────────────────────────────────────────────────

@Composable
fun BannerCarousel() {
    var index by remember { mutableStateOf(0) }
    var playing by remember { mutableStateOf(true) }

    LaunchedEffect(playing, index) {
        if (playing) {
            delay(6000)
            index = (index + 1) % banners().size
        }
    }

    Section({ classes(S.banners) }) {
        Div({ classes(S.bannerTrack) }) {
            // Показываем два баннера подряд — как в discovery Wolt.
            listOf(index, (index + 1) % banners().size).forEach { i ->
                BannerCard(banners()[i])
            }
        }
        Div({ classes(S.bannerCtrl) }) {
            Button({
                classes(S.iconBtn, S.iconBtnSm)
                attr("aria-label", t("Предыдущий баннер", "Алдыңғы баннер", "Previous banner"))
                onClick { index = (index - 1 + banners().size) % banners().size }
            }) { Icon(Ic.chevronLeft(15)) }

            Span({ style { property("display", "flex"); property("gap", "7px"); property("align-items", "center") } }) {
                banners().indices.forEach { i ->
                    Span({ if (i == index) classes(S.dot, S.dotOn) else classes(S.dot) })
                }
            }

            Button({
                classes(S.iconBtn, S.iconBtnSm)
                attr("aria-label", if (playing) t("Пауза", "Кідірту", "Pause") else t("Продолжить", "Жалғастыру", "Resume"))
                onClick { playing = !playing }
            }) { Icon(if (playing) Ic.pause() else Ic.play()) }

            Button({
                classes(S.iconBtn, S.iconBtnSm)
                attr("aria-label", t("Следующий баннер", "Келесі баннер", "Next banner"))
                onClick { index = (index + 1) % banners().size }
            }) { Icon(Ic.chevronRight(15)) }
        }
    }
}

@Composable
private fun BannerCard(b: Banner) {
    Article({ classes(S.banner); style { property("background", b.gradient) } }) {
        Div({ classes(S.bannerImg); style { property("background-image", "url('${b.img}')") } })
        Span({ classes(S.bannerTag) }) { Text(b.tag) }
        H3({ classes(S.bannerTitle) }) { Text(b.title) }
        P({ classes(S.bannerText) }) { Text(b.text) }
        Span({ classes(S.bannerPromo) }) {
            Text(t("Промокод", "Промокод", "Promo code"))
            Span({ style { property("font-family", Tok.fontDisplay); property("letter-spacing", ".06em") } }) { Text(b.promo) }
        }
    }
}

// ─────────────────────────────────────────────────────────────
// Подборки заведений
// ─────────────────────────────────────────────────────────────

@Composable
fun VenueRows(state: AppState) {
    val dinner = setOf(
        Category.CAFE, Category.FASTFOOD, Category.NATIONAL,
        Category.PIZZA, Category.SUSHI, Category.HEALTHY,
    )
    val bakery = setOf(Category.BAKERY, Category.DESSERT, Category.COFFEE)

    RowSection(
        state,
        t("Ужин неподалёку", "Жақын жердегі кешкі ас", "Dinner nearby"),
        t("Забрать сегодня вечером", "Бүгін кешке алып кетіңіз", "Pick up this evening"),
    ) { list ->
        list.filter { it.category in dinner }
    }
    RowSection(
        state,
        t("Успей забрать", "Үлгеріп алыңыз", "Almost gone"),
        t("Осталось меньше трёх боксов", "Үш бокстан аз қалды", "Fewer than three boxes left"),
    ) { list ->
        list.sortedBy { it.bagsLeft }.take(8)
    }
    RowSection(
        state,
        t("Пекарни и десерты", "Наубайханалар мен десерттер", "Bakeries & desserts"),
        t(
            "Выпечка, которую испекли сегодня утром",
            "Бүгін таңертең пісірілген нан-тоқаш",
            "Baked this morning",
        ),
    ) { list ->
        list.filter { it.category in bakery }
    }
}

@Composable
private fun RowSection(
    state: AppState,
    title: String,
    subtitle: String,
    select: (List<Listing>) -> List<Listing>,
) {
    val venues = select(state.listings)
    Div({ classes(S.section) }) {
        Rail(title, subtitle, showAllLink = true) {
            if (venues.isEmpty()) {
                Div({ classes(S.emptyBox) }) {
                    Text(
                        t(
                            "В этом городе пока нет предложений в этой подборке",
                            "Бұл қалада мұндай ұсыныстар әзірге жоқ",
                            "Nothing in this selection in your city yet",
                        ),
                    )
                }
            } else {
                venues.forEach { VenueCard(it, state) }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
// Все предложения: фильтры + сетка
// ─────────────────────────────────────────────────────────────

@Composable
fun AllVenues(state: AppState) {
    val list = state.filtered()
    val present = state.presentCategories

    Section({ classes(S.section); id("all") }) {
        Div({ classes(S.railHead) }) {
            Div {
                H2({ classes(S.h2) }) {
                    Text(t("Все предложения ", "Барлық ұсыныстар ", "All offers "))
                    Span({ style { property("color", Tok.textMuted); property("font-weight", "700") } }) {
                        Text("· ${cityTitle(state.city)}")
                    }
                }
                P({ classes(S.sub) }) {
                    Text(
                        if (list.isEmpty()) {
                            t("Ничего не нашлось", "Ештеңе табылмады", "Nothing found")
                        } else {
                            t(
                                "${count(list.size, "бокс", "бокса", "боксов", "бокс", "box", "boxes")} " +
                                    "${word(list.size, "ждёт", "ждут", "ждут", "күтіп тұр", "is waiting", "are waiting")}, " +
                                    "когда их спасут",
                                "${count(list.size, "бокс", "бокса", "боксов", "бокс", "box", "boxes")} құтқаруды күтіп тұр",
                                "${count(list.size, "бокс", "бокса", "боксов", "бокс", "box", "boxes")} " +
                                    "${word(list.size, "ждёт", "ждут", "ждут", "күтіп тұр", "is", "are")} waiting to be saved",
                            )
                        },
                    )
                }
            }
        }

        Div({ classes(S.filters) }) {
            present.forEach { c ->
                Button({
                    if (c == state.category) classes(S.filter, S.filterOn) else classes(S.filter)
                    onClick { state.category = c }
                }) {
                    Icon(c.style().icon(16))
                    Text(c.title())
                }
            }
        }

        Div({ classes(S.grid) }) {
            if (list.isEmpty()) {
                Div({ classes(S.emptyBox) }) {
                    Div({ classes(S.emptyMark) }) { Icon(Ic.emptyResult()) }
                    Text(
                        t(
                            "Ничего не нашли по запросу «${state.query}». Попробуйте другой район или категорию.",
                            "«${state.query}» бойынша ештеңе табылмады. Басқа аудан немесе санатты байқап көріңіз.",
                            "Nothing matched “${state.query}”. Try another area or category.",
                        ),
                    )
                }
            } else {
                list.forEach { VenueCard(it, state, fullWidth = true) }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
// Наш вклад
// ─────────────────────────────────────────────────────────────

/**
 * Полоса «наш вклад».
 *
 * Раньше здесь стояли четыре выдуманных числа (18 420 боксов, 180 партнёров),
 * поданных как факт. Теперь показываем то, что сервер знает наверняка:
 * заведения, живые предложения и города. Накопительную статистику вернём,
 * когда её будет откуда взять.
 */
@Composable
fun ImpactStrip(state: AppState) {
    val merchants = state.listings.map { it.merchantId }.distinct().size
    val boxes = state.listings.sumOf { it.bagsLeft }
    val cities = state.cities.count { it.activeListings > 0 }

    Section({ classes(S.impact) }) {
        Counter(
            merchants,
            word(
                merchants,
                "заведение-партнёр", "заведения-партнёра", "заведений-партнёров",
                "серіктес мекеме", "partner venue", "partner venues",
            ),
        )
        Counter(boxes, t("боксов ждут прямо сейчас", "бокс дәл қазір күтіп тұр", "boxes waiting right now"))
        Counter(
            state.listings.size,
            word(
                state.listings.size,
                "предложение", "предложения", "предложений",
                "ұсыныс", "offer", "offers",
            ),
        )
        Counter(cities, word(cities, "город", "города", "городов", "қала", "city", "cities"))
    }
}

@Composable
private fun Counter(target: Int, label: String) {
    var value by remember { mutableStateOf(0) }

    // Простой ease-out по кадрам: 40 шагов за ~1.2 c.
    LaunchedEffect(target) {
        val steps = 40
        repeat(steps) { i ->
            delay(30)
            val p = (i + 1).toDouble() / steps
            val eased = 1 - (1 - p) * (1 - p) * (1 - p)
            value = (target * eased).roundToInt()
        }
        value = target
    }

    Div {
        Div({ classes(S.impactNum) }) { Text(value.grouped()) }
        Div({ classes(S.impactLabel) }) { Text(label) }
    }
}

// ─────────────────────────────────────────────────────────────
// Поиск
// ─────────────────────────────────────────────────────────────

/**
 * Выдача поиска.
 *
 * Заменяет собой баннеры и подборки, а не дописывается под ними: раньше
 * поиск молча фильтровал только нижнюю сетку, и человек, набравший запрос,
 * видел ровно ту же страницу — карусели, акции, «Ужин неподалёку». Понять,
 * что поиск вообще сработал, можно было, только докрутив до конца.
 */
@Composable
fun SearchResults(state: AppState) {
    val found = state.searchResults()
    val categories = state.searchCategories()

    // Сменился запрос — прошлая выдача по другим городам больше не про него.
    LaunchedEffect(state.query) { state.resetElsewhere() }

    Section({ classes(S.section); style { property("margin-top", "26px") } }) {
        Div({ classes(S.railHead) }) {
            Div {
                H2({ classes(S.h2) }) {
                    Text(t("Поиск: ", "Іздеу: ", "Search: "))
                    Span({ style { property("color", Tok.accent) } }) { Text("«${state.query.trim()}»") }
                }
                P({ classes(S.sub) }) {
                    Text(
                        if (found.isEmpty()) {
                            t(
                                "В городе ${cityTitle(state.city)} ничего не нашлось",
                                "${cityTitle(state.city)} қаласында ештеңе табылмады",
                                "Nothing found in ${cityTitle(state.city)}",
                            )
                        } else {
                            t(
                                "${count(found.size, "предложение", "предложения", "предложений", "ұсыныс", "offer", "offers")} " +
                                    "в городе ${cityTitle(state.city)}",
                                "${cityTitle(state.city)} қаласында " +
                                    count(found.size, "предложение", "предложения", "предложений", "ұсыныс", "offer", "offers"),
                                "${count(found.size, "предложение", "предложения", "предложений", "ұсыныс", "offer", "offers")} " +
                                    "in ${cityTitle(state.city)}",
                            )
                        },
                    )
                }
            }
            Button({
                classes(S.filter)
                onClick { state.query = "" }
            }) {
                Icon(Ic.close(14))
                Text(t("Сбросить", "Тазалау", "Clear"))
            }
        }

        // Категории показываем только когда есть из чего выбирать:
        // одна кнопка «Все» рядом с двумя результатами — это шум.
        if (categories.size > 2) {
            Div({ classes(S.filters) }) {
                categories.forEach { c ->
                    Button({
                        if (c == state.category) classes(S.filter, S.filterOn) else classes(S.filter)
                        onClick { state.category = c }
                    }) {
                        Icon(c.style().icon(16))
                        Text(c.title())
                    }
                }
            }
        }

        if (found.isEmpty()) {
            NothingFound(state)
        } else {
            Div({ classes(S.grid) }) {
                found.forEach { VenueCard(it, state, fullWidth = true) }
            }
        }

        // Найденное в других городах — отдельным блоком, чтобы не путать
        // с тем, что можно забрать сегодня рядом.
        if (state.elsewhere.isNotEmpty()) {
            Div({ style { property("margin-top", "44px") } }) {
                H2({ classes(S.h2) }) { Text(t("В других городах", "Басқа қалаларда", "In other cities")) }
                P({ classes(S.sub) }) {
                    val n = state.elsewhere.size
                    val offers = count(n, "предложение", "предложения", "предложений", "ұсыныс", "offer", "offers")
                    Text(
                        t(
                            "$offers — переключите город, чтобы забрать",
                            "$offers — алу үшін қаланы ауыстырыңыз",
                            "$offers — switch city to pick them up",
                        ),
                    )
                }
                Div({ classes(S.grid); style { property("margin-top", "18px") } }) {
                    state.elsewhere.forEach { VenueCard(it, state, fullWidth = true, elsewhere = true) }
                }
            }
        }
    }
}

@Composable
private fun NothingFound(state: AppState) {
    Div({ classes(S.emptyBox) }) {
        Div({ classes(S.emptyMark) }) { Icon(Ic.emptyResult()) }

        P({ classes(S.sub); style { property("margin", "0 auto"); property("max-width", "46ch") } }) {
            Text(
                t(
                    "Возможно, это заведение ещё не выставило боксы на сегодня — " +
                        "их публикуют ближе к вечеру. Попробуйте другое слово или загляните позже.",
                    "Бәлкім, бұл мекеме бүгінге бокс әлі қоймаған — оларды кешке жақын жариялайды. " +
                        "Басқа сөзді байқап көріңіз немесе кейінірек кіріңіз.",
                    "This venue may not have published today’s boxes yet — they usually appear in the evening. " +
                        "Try another word or come back later.",
                ),
            )
        }

        if (!state.searchedElsewhere) {
            Button({
                classes(S.filter)
                style { property("margin-top", "18px") }
                if (state.searchingElsewhere) attr("disabled", "")
                onClick { state.searchElsewhere() }
            }) {
                Icon(Ic.search(15))
                Text(
                    if (state.searchingElsewhere) {
                        t("Ищем…", "Іздеп жатырмыз…", "Searching…")
                    } else {
                        t("Искать во всех городах", "Барлық қалалардан іздеу", "Search all cities")
                    },
                )
            }
        } else if (state.elsewhere.isEmpty()) {
            P({ classes(S.sub); style { property("margin-top", "14px") } }) {
                Text(t("В других городах тоже ничего.", "Басқа қалаларда да ештеңе жоқ.", "Nothing in other cities either."))
            }
        }
    }
}
