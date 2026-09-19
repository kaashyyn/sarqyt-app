package com.sarqyt.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.web.i18n.L
import com.sarqyt.web.i18n.Lang
import com.sarqyt.web.i18n.t
import com.sarqyt.web.partner.PSS
import kotlinx.browser.document
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import org.w3c.dom.events.Event
import org.w3c.dom.events.KeyboardEvent

/** Google Play: приложение ещё не опубликовано, на сайте кнопка помечена «скоро». */
const val PLAY_URL = "https://play.google.com/store/apps/details?id=com.sarqytapp"
const val APP_STORE_URL = "https://apps.apple.com/kz/app/sarqyt-app/id6803882511"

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

/**
 * Шапка сайта.
 *
 * Города, поиска, корзины и входа больше нет: всё это живёт в приложении.
 * Остались навигация по лендингу, тема, язык и главная кнопка — «Скачать».
 */
@Composable
fun Header(site: SiteState) {
    var langOpen by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val close: (Event) -> Unit = { langOpen = false }
        val onKey: (Event) -> Unit = { e -> if ((e as? KeyboardEvent)?.key == "Escape") langOpen = false }
        document.addEventListener("click", close)
        document.addEventListener("keydown", onKey)
        onDispose {
            document.removeEventListener("click", close)
            document.removeEventListener("keydown", onKey)
        }
    }

    org.jetbrains.compose.web.dom.Header({ classes(S.header) }) {
        Div({ classes(S.shell, S.headerIn) }) {
            A(WebConfig.BASE_PATH, {
                attr("aria-label", t("Sarqyt App — на главную", "Sarqyt App — басты бетке", "Sarqyt App — home"))
                onClick { it.preventDefault(); Nav.goHome() }
            }) { Logo() }

            Div({ classes(LS.nav) }) {
                NavLink(t("Как это работает", "Қалай жұмыс істейді", "How it works"), Anchor.HOW)
                NavLink(t("Для бизнеса", "Бизнеске", "For business"), Anchor.BUSINESS)
                NavLink(t("Вопросы", "Сұрақтар", "FAQ"), Anchor.FAQ)
            }

            Span({ classes(PSS.spacer) })

            Button({
                classes(S.iconBtn, S.hideMd)
                attr("title", t("Сменить тему", "Тақырыпты ауыстыру", "Switch theme"))
                attr("aria-label", t("Сменить тему", "Тақырыпты ауыстыру", "Switch theme"))
                onClick { site.toggleTheme() }
            }) {
                Icon(if (site.theme == "dark") Ic.moon() else Ic.sun())
            }

            // Список, а не перещёлкивание по кругу: языка три, и вслепую до
            // нужного пришлось бы жать дважды.
            Div({
                classes(S.dropdown)
                onClick { it.stopPropagation() }
            }) {
                Button({
                    classes(S.pill, S.langBtn)
                    attr("aria-expanded", langOpen.toString())
                    attr("aria-label", t("Сменить язык", "Тілді ауыстыру", "Change language"))
                    onClick { langOpen = !langOpen }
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

            A(WebConfig.BASE_PATH + "#" + Anchor.DOWNLOAD, {
                classes(S.btnPrimary)
                onClick { it.preventDefault(); Nav.goSection(Anchor.DOWNLOAD) }
            }) {
                Text(t("Скачать приложение", "Қосымшаны жүктеу", "Get the app"))
            }
        }
    }
}

@Composable
private fun NavLink(label: String, anchor: String) {
    A(WebConfig.BASE_PATH + "#" + anchor, {
        classes(PSS.barLink)
        style { property("text-decoration", "none") }
        onClick { it.preventDefault(); Nav.goSection(anchor) }
    }) { Text(label) }
}
