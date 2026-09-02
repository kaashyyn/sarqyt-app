package com.sarqyt.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.web.account.AccountControl
import com.sarqyt.web.i18n.L
import com.sarqyt.web.i18n.Lang
import com.sarqyt.web.i18n.cityTitle
import com.sarqyt.web.i18n.citySubtitle
import com.sarqyt.web.i18n.count
import com.sarqyt.web.i18n.t
import kotlinx.browser.document
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import com.sarqyt.api.ReferralApi
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.KeyboardEvent

const val PLAY_URL = "https://play.google.com/store/apps/details?id=com.sarqytapp"
const val APP_STORE_URL = "https://apps.apple.com/kz/app/sarqyt-app/id6803882511"

/**
 * «Скачать приложение» одной ссылкой, без выбора платформы.
 *
 * Нужна там, где кнопка одна: посетитель с айфона, нажав её, должен
 * попасть в App Store, а не в Google Play. Раньше здесь стоял [PLAY_URL],
 * и половина людей упиралась в страницу магазина, которого у них нет.
 *
 * Сервер разбирает User-Agent и отдаёт редирект — см. `/go`
 * в `ReferralRoutes.kt` на бэкенде. Отсюда и ограничение: маршрут живёт
 * только на боевом домене, поэтому локально и на GitHub Pages ведём
 * в Play, чтобы кнопка не упиралась в 404 при разработке.
 *
 * Ссылки в подвале намеренно остаются прямыми: там их две, каждая
 * подписана своим магазином, и лишний прыжок через наш сервер только
 * замедлил бы переход.
 */
fun appDownloadUrl(): String =
    if (window.location.hostname.endsWith("sarqytapp.com")) ReferralApi.GO else PLAY_URL

@Composable
fun Logo(withSubtitle: Boolean = true) {
    Div({ classes(S.brandBlock) }) {
        Span({ classes(S.logo) }) {
            Span({ classes(S.logoMark) }) {
                DisposableEffect(Unit) {
                    scopeElement.innerHTML = Ic.logoMark()
                    onDispose { }
                }
            }
            // Знак слева — это «s» названия, поэтому слово начинается с «arqyt».
            // Для глаз этого достаточно, а вслух получилось бы «аркыт», поэтому
            // само начертание скрыто от скринридера, а рядом лежит полное имя.
            Span({ classes(S.logoWord); attr("aria-hidden", "true") }) {
                Text("arqyt App")
                Span({ classes(S.logoDot) })
            }
            Span({ classes(S.srOnly) }) { Text("Sarqyt App") }
        }
        if (withSubtitle) {
            Span({ classes(S.logoSub) }) { Text(t("спаси еду · Qazaqstan", "тағамды құтқар · Qazaqstan", "save food · Qazaqstan")) }
        }
    }
}

@Composable
fun Header(state: AppState) {
    var cityOpen by remember { mutableStateOf(false) }
    var langOpen by remember { mutableStateOf(false) }

    // Клик вне меню и Escape закрывают выпадашки. Escape раньше только
    // обещался в комментарии — обработчика на него не было.
    DisposableEffect(Unit) {
        val close: (Event) -> Unit = { cityOpen = false; langOpen = false }
        val onKey: (Event) -> Unit = { e ->
            if ((e as? KeyboardEvent)?.key == "Escape") {
                cityOpen = false
                langOpen = false
            }
        }
        document.addEventListener("click", close)
        document.addEventListener("keydown", onKey)
        onDispose {
            document.removeEventListener("click", close)
            document.removeEventListener("keydown", onKey)
        }
    }

    org.jetbrains.compose.web.dom.Header({ classes(S.header) }) {
        Div({ classes(S.shell, S.headerIn) }) {

            A("#", { attr("aria-label", t("Sarqyt App — на главную", "Sarqyt App — басты бетке", "Sarqyt App — home")) }) { Logo() }

            // ── Город ────────────────────────────────────────
            Div({
                classes(S.dropdown, S.hideMd)
                onClick { it.stopPropagation() }
            }) {
                Button({
                    classes(S.pill)
                    attr("aria-expanded", cityOpen.toString())
                    // Соседнюю выпадашку закрываем: две раскрытые сразу
                    // перекрывают друг друга.
                    onClick { cityOpen = !cityOpen; langOpen = false }
                }) {
                    Icon(Ic.pin())
                    Text(cityTitle(state.city))
                    Icon(Ic.chevronDown(), S.chev)
                }
                Div({ if (cityOpen) classes(S.menu, S.menuOpen) else classes(S.menu) }) {
                    Div({ classes(S.menuTitle) }) { Text(t("Выберите город", "Қаланы таңдаңыз", "Choose a city")) }
                    // Города и счётчики активных предложений приходят с сервера.
                    state.cities.forEach { c ->
                        Button({
                            if (c.id == state.city) classes(S.menuItem, S.menuItemActive) else classes(S.menuItem)
                            onClick { state.selectCity(c.id); cityOpen = false }
                        }) {
                            Span({
                                if (c.id == state.city) classes(S.cityMark, S.cityMarkOn) else classes(S.cityMark)
                            }) { Text(c.name.take(2)) }
                            Span {
                                Div({ style { property("font-weight", "600"); property("font-size", "14px") } }) { Text(cityTitle(c.id)) }
                                Div({ style { property("font-size", "12px"); property("color", Tok.textMuted) } }) {
                                    Text(
                                        if (c.activeListings > 0) {
                                            count(
                                                c.activeListings,
                                                "предложение", "предложения", "предложений",
                                                "ұсыныс", "offer", "offers",
                                            )
                                        } else {
                                            citySubtitle(c.id)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── Поиск ────────────────────────────────────────
            Div({ classes(S.search) }) {
                Icon(Ic.search(), S.searchIcon)
                Input(InputType.Search) {
                    classes(S.searchInput)
                    attr("placeholder", t("Заведение, блюдо или улица", "Мекеме, тағам немесе көше", "Venue, dish or street"))
                    attr("aria-label", t("Поиск заведений", "Мекемелерді іздеу", "Search venues"))
                    attr("autocomplete", "off")
                    value(state.query)
                    onInput { state.query = it.value }
                    // Escape очищает поиск — первое, что пробует человек,
                    // чтобы вернуться к обычной витрине.
                    onKeyDown { if (it.key == "Escape") state.query = "" }
                }
                if (state.query.isNotEmpty()) {
                    Button({
                        classes(S.searchClear)
                        attr("aria-label", t("Очистить поиск", "Іздеуді тазалау", "Clear search"))
                        onClick { state.query = "" }
                    }) { Icon(Ic.close(15)) }
                }
            }

            // ── Тема / язык / корзина ────────────────────────
            Button({
                classes(S.iconBtn, S.hideMd)
                attr("title", t("Сменить тему", "Тақырыпты ауыстыру", "Switch theme"))
                attr("aria-label", t("Сменить тему", "Тақырыпты ауыстыру", "Switch theme"))
                onClick { state.toggleTheme() }
            }) {
                Icon(if (state.theme == "dark") Ic.moon() else Ic.sun())
            }

            // ── Язык ─────────────────────────────────────────
            //
            // Без `hideMd`, в отличие от соседей: с телефона кнопка просто
            // пропадала, и переключить язык было нечем — а именно с телефона
            // сайт и открывают.
            //
            // Список, а не перещёлкивание по кругу: языка три, и вслепую до
            // нужного пришлось бы жать дважды. Стрелка при этом означает то
            // же, что у города, — за ней действительно есть меню.
            Div({
                classes(S.dropdown)
                onClick { it.stopPropagation() }
            }) {
                Button({
                    classes(S.pill, S.langBtn)
                    attr("aria-expanded", langOpen.toString())
                    attr("aria-label", t("Сменить язык", "Тілді ауыстыру", "Change language"))
                    onClick { langOpen = !langOpen; cityOpen = false }
                }) {
                    Text(L.current.label)
                    Icon(Ic.chevronDown(), S.chev)
                }
                Div({ if (langOpen) classes(S.menu, S.menuRight, S.menuOpen) else classes(S.menu, S.menuRight) }) {
                    Div({ classes(S.menuTitle) }) { Text(t("Язык", "Тіл", "Language")) }
                    Lang.entries.forEach { lang ->
                        Button({
                            if (lang == L.current) classes(S.menuItem, S.menuItemActive) else classes(S.menuItem)
                            onClick { L.set(lang); langOpen = false }
                        }) {
                            Span({
                                if (lang == L.current) classes(S.cityMark, S.cityMarkOn) else classes(S.cityMark)
                            }) { Text(lang.label) }
                            Span({ style { property("font-weight", "600"); property("font-size", "14px") } }) {
                                Text(lang.autonym)
                            }
                        }
                    }
                }
            }

            Div({ classes(S.cartWrap) }) {
                Button({
                    classes(S.iconBtn)
                    attr("aria-label", t("Корзина", "Себет", "Cart"))
                    onClick { Nav.goCart() }
                }) { Icon(Ic.bag()) }
                // Значок показываем, только когда в корзине что-то есть:
                // ноль в кружке — это сообщение ни о чём.
                if (state.cart.count > 0) {
                    Span({ classes(S.cartBadge) }) { Text(state.cart.count.toString()) }
                }
            }

            // Вход и профиль покупателя. Стоит перед ссылкой на приложение:
            // сначала «войти сюда», потом «или установите приложение».
            AccountControl(state.account) { Nav.goOrders() }

            A(appDownloadUrl(), { classes(S.btnPrimary) }) {
                Text(t("Открыть приложение", "Қосымшаны ашу", "Open the app"))
            }
        }
    }
}

/** Прокручивает элемент на ~85% ширины — как стрелки в каруселях Wolt. */
fun HTMLElement.scrollByPage(direction: Int) {
    scrollBy(x = (direction * clientWidth * 0.85), y = 0.0)
}
