package com.sarqyt.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.browser.document
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event

private val LANGS = listOf("RU", "KZ", "EN")

const val PLAY_URL = "https://play.google.com/store/apps/details?id=com.sarqytapp"

@Composable
fun Logo(withSubtitle: Boolean = true, gradientId: String = "sqLogo") {
    Div({ classes(S.brandBlock) }) {
        Span({ classes(S.logo) }) {
            Span({ classes(S.logoMark) }) {
                DisposableEffect(gradientId) {
                    scopeElement.innerHTML = Ic.logoMark(gradientId)
                    onDispose { }
                }
            }
            Span({ classes(S.logoWord) }) {
                Text("sarqyt app")
                Span({ classes(S.logoDot) })
            }
        }
        if (withSubtitle) {
            Span({ classes(S.logoSub) }) { Text("спаси еду · Qazaqstan") }
        }
    }
}

@Composable
fun Header(state: AppState) {
    var cityOpen by remember { mutableStateOf(false) }
    var lang by remember { mutableStateOf(LANGS.first()) }

    // Клик вне меню и Escape закрывают выпадашку.
    DisposableEffect(Unit) {
        val close: (Event) -> Unit = { cityOpen = false }
        document.addEventListener("click", close)
        onDispose { document.removeEventListener("click", close) }
    }

    org.jetbrains.compose.web.dom.Header({ classes(S.header) }) {
        Div({ classes(S.shell, S.headerIn) }) {

            A("#", { attr("aria-label", "Sarqyt App — на главную") }) { Logo() }

            // ── Город ────────────────────────────────────────
            Div({
                classes(S.dropdown, S.hideMd)
                onClick { it.stopPropagation() }
            }) {
                Button({
                    classes(S.pill)
                    attr("aria-expanded", cityOpen.toString())
                    onClick { cityOpen = !cityOpen }
                }) {
                    Icon(Ic.pin())
                    Text(state.currentCityName)
                    Icon(Ic.chevronDown(), S.chev)
                }
                Div({ if (cityOpen) classes(S.menu, S.menuOpen) else classes(S.menu) }) {
                    Div({ classes(S.menuTitle) }) { Text("Выберите город") }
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
                                Div({ style { property("font-weight", "600"); property("font-size", "14px") } }) { Text(c.name) }
                                Div({ style { property("font-size", "12px"); property("color", Tok.textMuted) } }) {
                                    Text(
                                        if (c.activeListings > 0) {
                                            "${c.activeListings} ${plural(c.activeListings, "предложение", "предложения", "предложений")}"
                                        } else {
                                            c.subtitle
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
                    attr("placeholder", "Поиск в Sarqyt App…")
                    attr("aria-label", "Поиск заведений")
                    value(state.query)
                    onInput { state.query = it.value }
                }
            }

            // ── Тема / язык / корзина ────────────────────────
            Button({
                classes(S.iconBtn, S.hideMd)
                attr("title", "Сменить тему")
                attr("aria-label", "Сменить тему")
                onClick { state.toggleTheme() }
            }) {
                Icon(if (state.theme == "dark") Ic.moon() else Ic.sun())
            }

            Button({
                classes(S.pill, S.hideMd)
                onClick { lang = LANGS[(LANGS.indexOf(lang) + 1) % LANGS.size] }
            }) {
                Text(lang)
                Icon(Ic.chevronDown())
            }

            Div({ classes(S.cartWrap) }) {
                Button({ classes(S.iconBtn); attr("aria-label", "Корзина") }) { Icon(Ic.bag()) }
                Span({ classes(S.cartBadge) }) { Text(state.cart.toString()) }
            }

            A(PLAY_URL, { classes(S.btnPrimary) }) { Text("Открыть приложение") }
        }
    }
}

/** Прокручивает элемент на ~85% ширины — как стрелки в каруселях Wolt. */
fun HTMLElement.scrollByPage(direction: Int) {
    scrollBy(x = (direction * clientWidth * 0.85), y = 0.0)
}
