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
import com.sarqyt.web.net.WebApi
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.coroutines.delay
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.Main
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import org.w3c.dom.get
import org.w3c.dom.set

private enum class Tab(val title: String) {
    TODAY("Сегодня"),
    BOXES("Боксы"),
    ORDERS("Заказы"),
    PAYOUTS("Выплаты"),
}

/**
 * Кабинет заведения: /partner.
 *
 * Работает с тем же бэкендом, что витрина и приложение: боксы, которые
 * здесь публикуют, немедленно видны покупателям, а выдача закрывает
 * настоящий заказ.
 */
@Composable
fun PartnerApp() {
    val scope = rememberCoroutineScope()
    val store = remember { PartnerStore(WebApi(), scope) }
    var tab by remember { mutableStateOf(Tab.TODAY) }
    var theme by remember { mutableStateOf(localStorage["sq.theme"] ?: "dark") }

    LaunchedEffect(theme) {
        document.documentElement?.setAttribute("data-theme", theme)
        localStorage["sq.theme"] = theme
    }

    LaunchedEffect(store.merchant?.name) {
        document.title = store.merchant?.let { "Кабинет партнёра · ${it.name} · Sarqyt App" }
            ?: "Кабинет партнёра · Sarqyt App"
    }

    // Пока кабинет открыт, подтягиваем заказы: покупатели оформляют их
    // в приложении, и кассир должен видеть новые без перезагрузки страницы.
    LaunchedEffect(store.isAuthorized) {
        while (store.isAuthorized) {
            delay(20_000)
            store.refresh(silent = true)
        }
    }

    Div({ classes(PS.page) }) {

        org.jetbrains.compose.web.dom.Header({ classes(PS.bar) }) {
            Div({ classes(PS.barIn) }) {
                A(WebConfig.BASE_PATH, { attr("aria-label", "Sarqyt App — на витрину") }) {
                    Logo(withSubtitle = false, gradientId = "sqPartner")
                }
                Span({ classes(PS.badge) }) { Text("Кабинет партнёра") }
                Span({ classes(PS.spacer) })

                store.merchant?.let { m ->
                    Div({ classes(PS.merchantBlock) }) {
                        Div({ classes(PS.merchantName) }) { Text(m.name) }
                        Div({ classes(PS.merchantSub) }) { Text("${m.city}, ${m.address}") }
                    }
                }

                Button({
                    classes(S.iconBtn)
                    attr("aria-label", "Сменить тему")
                    onClick { theme = if (theme == "dark") "light" else "dark" }
                }) { Icon(if (theme == "dark") Ic.moon() else Ic.sun()) }

                if (store.isAuthorized) {
                    Button({
                        classes(PS.btn, PS.btnGhost)
                        onClick { store.logout() }
                    }) { Text("Выйти") }
                }
            }
        }

        Main({ classes(PS.shell) }) {
            if (!store.isAuthorized) {
                LoginScreen(store)
                return@Main
            }

            Div({ classes(PS.nav) }) {
                Tab.entries.forEach { t ->
                    Button({
                        if (t == tab) classes(PS.navBtn, PS.navBtnOn) else classes(PS.navBtn)
                        onClick { tab = t }
                    }) {
                        Text(t.title)
                        // Счётчик ждущих выдачи — единственное, что требует
                        // реакции прямо сейчас, поэтому он вынесен в навигацию.
                        if (t == Tab.TODAY) {
                            val waiting = store.waitingPickup.size
                            if (waiting > 0) Span({ classes(PS.navCount) }) { Text(waiting.toString()) }
                        }
                    }
                }
            }

            when (tab) {
                Tab.TODAY -> TodayScreen(store) { tab = Tab.BOXES }
                Tab.BOXES -> BoxesScreen(store)
                Tab.ORDERS -> OrdersScreen(store)
                Tab.PAYOUTS -> PayoutsScreen(store)
            }
        }

        store.toast?.let { message ->
            Div({ classes(PS.toast) }) { Text(message) }
            LaunchedEffect(message) {
                delay(3200)
                if (store.toast == message) store.toast = null
            }
        }
    }
}

/**
 * Вход по коду заведения. Коды пока выдаёт менеджер Sarqyt App вручную —
 * как это делает Too Good To Go на старте, пока партнёров десятки.
 */
@Composable
private fun LoginScreen(store: PartnerStore) {
    var code by remember { mutableStateOf("") }

    Div({
        classes(PS.card)
        style {
            property("max-width", "440px")
            property("margin", "60px auto")
        }
    }) {
        H1({ classes(PS.h1) }) { Text("Вход для заведений") }
        P({ classes(PS.sub) }) {
            Text("Введите код, который выдал менеджер Sarqyt App при подключении.")
        }

        Div({ style { property("margin-top", "24px") } }) {
            Div({ classes(PS.label) }) { Text("Код заведения") }
            Input(InputType.Text) {
                classes(PS.field)
                attr("placeholder", "ALM-1001")
                attr("autocomplete", "off")
                attr("aria-label", "Код заведения")
                value(code)
                onInput { code = it.value.uppercase() }
                onKeyDown { if (it.key == "Enter") store.login(code) }
            }
        }

        store.loginError?.let { message ->
            Div({ classes(PS.note, PS.noteErr); style { property("color", "#FCA5A5") } }) { Text(message) }
        }

        Button({
            classes(PS.btn, PS.btnPrimary)
            style {
                property("margin-top", "20px")
                property("width", "100%")
                property("height", "52px")
            }
            if (store.loading || code.isBlank()) attr("disabled", "")
            onClick { store.login(code) }
        }) { Text(if (store.loading) "Проверяем…" else "Войти") }

        P({ classes(PS.sub); style { property("margin-top", "18px") } }) {
            Text("Ещё не партнёр? Напишите нам — подключение бесплатное, комиссия только с проданных боксов.")
        }
    }
}
