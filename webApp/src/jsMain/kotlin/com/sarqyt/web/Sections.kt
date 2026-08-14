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
            if (showAllLink) A("#all", { classes(S.linkAll) }) { Text("Все") }
            Div({ classes(S.railNav) }) {
                Button({
                    classes(S.navBtn)
                    attr("aria-label", "Назад")
                    if (atStart) attr("disabled", "")
                    onClick { rail?.scrollByPage(-1) }
                }) { Icon(Ic.chevronLeft()) }
                Button({
                    classes(S.navBtn)
                    attr("aria-label", "Вперёд")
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
    val message = state.loadError ?: return
    Div({
        classes(S.emptyBox)
        style {
            property("margin-bottom", "28px")
            property("border-color", "rgba(248,113,113,.45)")
        }
    }) {
        Div({ style { property("font-weight", "800"); property("margin-bottom", "6px") } }) {
            Text("Каталог сейчас недоступен")
        }
        Text(message)
        Div({ style { property("margin-top", "10px"); property("font-size", "13px") } }) {
            Text("Витрина работает от бэкенда Sarqyt App. Приложение можно скачать и сейчас.")
        }
    }
}

@Composable
fun CategoryRail(state: AppState) {
    Rail("Что спасаем сегодня?", "Сюрприз-боксы из заведений рядом — со скидкой до 70%") {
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
                Span({ classes(S.catName) }) { Text(category.displayName) }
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
            index = (index + 1) % BANNERS.size
        }
    }

    Section({ classes(S.banners) }) {
        Div({ classes(S.bannerTrack) }) {
            // Показываем два баннера подряд — как в discovery Wolt.
            listOf(index, (index + 1) % BANNERS.size).forEach { i ->
                BannerCard(BANNERS[i])
            }
        }
        Div({ classes(S.bannerCtrl) }) {
            Button({
                classes(S.iconBtn, S.iconBtnSm)
                attr("aria-label", "Предыдущий баннер")
                onClick { index = (index - 1 + BANNERS.size) % BANNERS.size }
            }) { Icon(Ic.chevronLeft(15)) }

            Span({ style { property("display", "flex"); property("gap", "7px"); property("align-items", "center") } }) {
                BANNERS.indices.forEach { i ->
                    Span({ if (i == index) classes(S.dot, S.dotOn) else classes(S.dot) })
                }
            }

            Button({
                classes(S.iconBtn, S.iconBtnSm)
                attr("aria-label", if (playing) "Пауза" else "Продолжить")
                onClick { playing = !playing }
            }) { Icon(if (playing) Ic.pause() else Ic.play()) }

            Button({
                classes(S.iconBtn, S.iconBtnSm)
                attr("aria-label", "Следующий баннер")
                onClick { index = (index + 1) % BANNERS.size }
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
            Text("Промокод")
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

    RowSection(state, "Ужин неподалёку", "Забрать сегодня вечером") { list ->
        list.filter { it.category in dinner }
    }
    RowSection(state, "Успей забрать", "Осталось меньше трёх боксов") { list ->
        list.sortedBy { it.bagsLeft }.take(8)
    }
    RowSection(state, "Пекарни и десерты", "Выпечка, которую испекли сегодня утром") { list ->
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
                Div({ classes(S.emptyBox) }) { Text("В этом городе пока нет предложений в этой подборке") }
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
                    Text("Все предложения ")
                    Span({ style { property("color", Tok.textMuted); property("font-weight", "700") } }) {
                        Text("· ${state.currentCityName}")
                    }
                }
                P({ classes(S.sub) }) {
                    Text(
                        if (list.isEmpty()) "Ничего не нашлось"
                        else "${list.size} ${plural(list.size, "заведение", "заведения", "заведений")} " +
                            "${plural(list.size, "ждёт", "ждут", "ждут")}, когда их еду спасут",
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
                    Text(c.displayName)
                }
            }
        }

        Div({ classes(S.grid) }) {
            if (list.isEmpty()) {
                Div({ classes(S.emptyBox) }) {
                    Div({ classes(S.emptyMark) }) { Icon(Ic.emptyResult()) }
                    Text("Ничего не нашли по запросу «${state.query}». Попробуйте другой район или категорию.")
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
        Counter(merchants, plural(merchants, "заведение-партнёр", "заведения-партнёра", "заведений-партнёров"))
        Counter(boxes, "боксов ждут прямо сейчас")
        Counter(state.listings.size, plural(state.listings.size, "предложение", "предложения", "предложений"))
        Counter(cities, plural(cities, "город", "города", "городов"))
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
