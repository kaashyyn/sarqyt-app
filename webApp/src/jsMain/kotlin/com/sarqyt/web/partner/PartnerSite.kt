package com.sarqyt.web.partner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.sarqyt.web.Ic
import com.sarqyt.web.Icon
import com.sarqyt.web.Logo
import com.sarqyt.web.S
import com.sarqyt.web.WebConfig
import com.sarqyt.web.i18n.L
import com.sarqyt.web.i18n.Lang
import com.sarqyt.web.legalPage
import com.sarqyt.web.i18n.t
import com.sarqyt.web.net.WebApi
import com.sarqyt.web.ui.Ambience
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import org.w3c.dom.get
import org.w3c.dom.set

/**
 * Партнёрский сайт: partner.sarqytapp.com.
 *
 * Отдельный адрес, а не вкладка на витрине: заведение и покупатель ищут
 * разное, и человек, который решает подключить кафе, не должен пробираться
 * к форме через каталог боксов. Бандл при этом один — маршрут выбирается
 * по имени хоста в [com.sarqyt.web.main].
 *
 * Три состояния: заявка на подключение, вход по SMS и сам кабинет.
 * Кабинет — тот же [PartnerCabinet], что открывается по коду заведения.
 */
private enum class Route { JOIN, LOGIN }

@Composable
fun PartnerSite() {
    val scope = rememberCoroutineScope()
    val api = remember { WebApi() }
    val store = remember { PartnerStore(api, scope) }
    var route by remember { mutableStateOf(if (window.location.hash == "#login") Route.LOGIN else Route.JOIN) }
    var theme by remember { mutableStateOf(localStorage["sq.theme"] ?: "dark") }

    LaunchedEffect(theme) {
        document.documentElement?.setAttribute("data-theme", theme)
        localStorage["sq.theme"] = theme
    }

    LaunchedEffect(theme, L.current) { L.apply() }

    LaunchedEffect(store.isAuthorized, route, L.current) {
        document.title = when {
            store.isAuthorized -> {
                val cabinet = t("Кабинет", "Кабинет", "Dashboard")
                store.merchant?.let { "$cabinet · ${it.name} · Sarqyt App" } ?: "$cabinet · Sarqyt App"
            }
            route == Route.LOGIN -> t(
                "Вход для партнёров · Sarqyt App",
                "Серіктестерге кіру · Sarqyt App",
                "Partner sign-in · Sarqyt App",
            )
            else -> t(
                "Sarqyt App для бизнеса — продавайте то, что списывали",
                "Sarqyt App бизнеске — есептен шығарғаныңызды сатыңыз",
                "Sarqyt App for business — sell what you used to write off",
            )
        }
    }

    // Вошли — показываем кабинет и больше ничего: экран за прилавком должен
    // быть про заказы, а не про маркетинг.
    if (store.isAuthorized) {
        PartnerCabinet(store, theme) { theme = it }
        return
    }

    Div({ classes(PSS.page) }) {
        Ambience()

        Div({ classes(PSS.content) }) {
            SiteBar(route, theme, onTheme = { theme = it }) { route = it }

            when (route) {
                Route.JOIN -> JoinScreen { route = Route.LOGIN }
                Route.LOGIN -> LoginScreen(store) { route = Route.JOIN }
            }

            SiteFooter()
        }
    }
}

@Composable
private fun SiteBar(
    route: Route,
    theme: String,
    onTheme: (String) -> Unit,
    onRoute: (Route) -> Unit,
) {
    org.jetbrains.compose.web.dom.Header({ classes(PSS.bar) }) {
        Div({ classes(PSS.barIn) }) {
            A(WebConfig.BASE_PATH, { attr("aria-label", "Sarqyt App") }) {
                Logo(withSubtitle = false)
            }
            Span({ classes(PSS.barTag) }) { Text(t("для бизнеса", "бизнеске", "for business")) }
            Span({ classes(PSS.spacer) })

            Button({
                classes(S.iconBtn)
                attr("aria-label", t("Сменить тему", "Тақырыпты ауыстыру", "Switch theme"))
                onClick { onTheme(if (theme == "dark") "light" else "dark") }
            }) { Icon(if (theme == "dark") Ic.moon() else Ic.sun()) }

            // Переключатель языка нужен и здесь: заявку оставляет владелец
            // кафе, и он может не читать по-русски.
            Button({
                classes(PSS.barLink)
                attr("aria-label", t("Сменить язык", "Тілді ауыстыру", "Change language"))
                onClick { L.next() }
            }) { Text(L.current.label) }

            if (route == Route.LOGIN) {
                Span({
                    classes(PSS.barLink)
                    onClick { onRoute(Route.JOIN) }
                }) { Text(t("Подключить заведение", "Мекемені қосу", "Add your venue")) }
            } else {
                Span({
                    classes(PSS.barLink)
                    onClick { onRoute(Route.LOGIN) }
                }) { Text(t("Войти в кабинет", "Кабинетке кіру", "Sign in")) }
            }
        }
    }
}

@Composable
private fun SiteFooter() {
    Div({ classes(PSS.footer) }) {
        Span { Text("© 2026 Sarqyt App") }
        Span({ classes(PSS.spacer) })
        A("mailto:karaulsyngys89@gmail.com", { classes(PSS.textLink) }) { Text("karaulsyngys89@gmail.com") }
        A("tel:+77074082585", { classes(PSS.textLink) }) { Text("+7 707 408 25 85") }
        A(legalPage("privacy"), { classes(PSS.textLink) }) { Text(t("Конфиденциальность", "Құпиялылық", "Privacy")) }
        A(legalPage("terms"), { classes(PSS.textLink) }) { Text(t("Условия", "Шарттар", "Terms")) }
    }
}
