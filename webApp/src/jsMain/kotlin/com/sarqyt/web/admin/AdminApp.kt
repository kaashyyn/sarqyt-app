package com.sarqyt.web.admin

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
import com.sarqyt.web.partner.PS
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

/** Как часто панель сама перечитывает обзор. */
private const val REFRESH_MS = 15_000L

private enum class Tab(val title: String) {
    OVERVIEW("Обзор"),
    ORDERS("Заказы"),
    MERCHANTS("Заведения"),
    SECURITY("Безопасность"),
}

/**
 * Админ-панель.
 *
 * Живёт в том же бандле, что витрина и кабинет заведения, но по секретному
 * адресу из `ADMIN_PATH`: [slug] — тот самый сегмент, взятый из адресной
 * строки. Он же подставляется в пути API, поэтому в собранном JS его нет
 * и быть не может.
 *
 * Раскладка одна для телефона и ноутбука: колонки в сетках подбираются
 * под ширину, а не переключаются медиазапросами. С телефона панель нужна
 * ровно для того же, для чего с ноутбука, — понять, всё ли живо, и нажать
 * одну кнопку; прятать от узкого экрана нечего.
 */
@Composable
fun AdminApp(slug: String) {
    val scope = rememberCoroutineScope()
    val store = remember(slug) { AdminStore(WebApi(adminSlug = slug), scope) }
    var tab by remember { mutableStateOf(Tab.OVERVIEW) }
    var theme by remember { mutableStateOf(localStorage["sq.theme"] ?: "dark") }

    LaunchedEffect(theme) {
        document.documentElement?.setAttribute("data-theme", theme)
        localStorage["sq.theme"] = theme
    }

    LaunchedEffect(Unit) { document.title = "Админка · Sarqyt App" }

    // Обзор перечитывается сам, пока панель открыта: смысл её в том, чтобы
    // положить телефон рядом и видеть текущее состояние, а не жать F5.
    LaunchedEffect(store.authorized) {
        while (store.authorized) {
            delay(REFRESH_MS)
            store.refresh(silent = true)
        }
    }

    // Заказы и заведения тянем при первом заходе на вкладку.
    LaunchedEffect(tab, store.authorized) {
        if (!store.authorized) return@LaunchedEffect
        when (tab) {
            Tab.ORDERS -> store.loadOrders()
            Tab.MERCHANTS -> store.loadMerchants()
            else -> Unit
        }
    }

    Div({ classes(PS.page) }) {

        org.jetbrains.compose.web.dom.Header({ classes(PS.bar) }) {
            Div({ classes(PS.barIn) }) {
                A(WebConfig.BASE_PATH, { attr("aria-label", "Sarqyt App — на витрину") }) {
                    Logo(withSubtitle = false, gradientId = "sqAdmin")
                }
                Span({ classes(PS.badge) }) { Text("Админка") }
                Span({ classes(PS.spacer) })

                if (store.authorized) {
                    store.updatedAt?.let { at ->
                        Span({ classes(AS.pulse) }) {
                            Span({ classes(AS.pulseDot) })
                            Text("обновлено $at")
                        }
                    }
                }

                Button({
                    classes(S.iconBtn)
                    attr("aria-label", "Сменить тему")
                    onClick { theme = if (theme == "dark") "light" else "dark" }
                }) { Icon(if (theme == "dark") Ic.moon() else Ic.sun()) }

                if (store.authorized) {
                    Button({
                        classes(PS.btn, PS.btnGhost)
                        onClick { store.logout() }
                    }) { Text("Выйти") }
                }
            }
        }

        Main({ classes(PS.shell) }) {
            if (!store.authorized) {
                LoginScreen(store)
                return@Main
            }

            if (store.offline) {
                Div({ classes(AS.alert, AS.alertCrit); style { property("margin-top", "18px") } }) {
                    Div({ classes(AS.alertDot) })
                    Div {
                        Div({ classes(AS.alertTitle) }) { Text("Нет связи с сервером") }
                        Div({ classes(AS.alertText) }) {
                            Text(
                                "Показаны последние полученные данные" +
                                    (store.updatedAt?.let { " (на $it)" } ?: "") +
                                    ". Панель продолжает пробовать переподключиться.",
                            )
                        }
                    }
                }
            }

            Div({ classes(PS.nav) }) {
                Tab.entries.forEach { t ->
                    Button({
                        if (t == tab) classes(PS.navBtn, PS.navBtnOn) else classes(PS.navBtn)
                        onClick { tab = t }
                    }) {
                        Text(t.title)
                        // Счётчик тревог виден с любой вкладки: ради него
                        // панель и открывают.
                        if (t == Tab.OVERVIEW) {
                            val serious = store.overview?.alerts?.count { it.level != "info" } ?: 0
                            if (serious > 0) Span({ classes(PS.navCount) }) { Text(serious.toString()) }
                        }
                    }
                }
            }

            when (tab) {
                Tab.OVERVIEW -> OverviewScreen(store)
                Tab.ORDERS -> AdminOrdersScreen(store)
                Tab.MERCHANTS -> MerchantsScreen(store)
                Tab.SECURITY -> SecurityScreen(store)
            }
        }

        store.toast?.let { message ->
            Div({ classes(PS.toast) }) { Text(message) }
            LaunchedEffect(message) {
                // Код кабинета показывается один раз — его надо успеть списать,
                // поэтому такой тост висит дольше обычного.
                delay(if (message.contains("Код для")) 15_000 else 3_600)
                if (store.toast == message) store.toast = null
            }
        }
    }
}

@Composable
private fun LoginScreen(store: AdminStore) {
    var password by remember { mutableStateOf("") }

    Div({
        classes(PS.card)
        style {
            property("max-width", "420px")
            property("margin", "60px auto")
        }
    }) {
        H1({ classes(PS.h1) }) { Text("Вход в админку") }
        P({ classes(PS.sub) }) {
            Text("Пароль задаётся на сервере в ADMIN_PASSWORD — там же, где секретный адрес этой страницы.")
        }

        Div({ style { property("margin-top", "24px") } }) {
            Div({ classes(PS.label) }) { Text("Пароль") }
            Input(InputType.Password) {
                classes(PS.field)
                attr("autocomplete", "current-password")
                attr("aria-label", "Пароль администратора")
                value(password)
                onInput { password = it.value }
                onKeyDown { if (it.key == "Enter") store.login(password) }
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
            if (store.loading || password.isBlank()) attr("disabled", "")
            onClick { store.login(password) }
        }) { Text(if (store.loading) "Проверяем…" else "Войти") }

        P({ classes(PS.sub); style { property("margin-top", "18px") } }) {
            Text("Пять неудачных попыток в час с одного адреса — и вход закрывается до конца часа.")
        }
    }
}
