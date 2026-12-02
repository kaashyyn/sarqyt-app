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
import com.sarqyt.web.i18n.L
import com.sarqyt.web.i18n.t
import com.sarqyt.web.net.WebApi
import com.sarqyt.web.partner.PS
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import kotlinx.browser.sessionStorage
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

private enum class Tab {
    OVERVIEW,
    TRACTION,
    PAYMENTS,
    PAYOUTS,
    ORDERS,
    USERS,
    MERCHANTS,
    APPLICATIONS,
    REVIEWS,
    SUPPORT,
    REFERRALS,
    SECURITY,
    COMING_SOON,
    NEWS,
    NOTIFICATIONS,
}

/**
 * Название вкладки — функция, а не поле enum: поле вычислилось бы один раз
 * при загрузке класса и осталось бы на языке, который был выбран тогда.
 */
@Composable
private fun Tab.title(): String = when (this) {
    Tab.OVERVIEW -> t("Обзор", "Шолу", "Overview")
    Tab.TRACTION -> t("Трекшн", "Трекшн", "Traction")
    Tab.PAYMENTS -> t("Оплаты", "Төлемдер", "Payments")
    // «Оплаты» — деньги к нам от гостя, «Выплаты» — от нас заведению.
    // Слова похожи, поэтому вкладки стоят рядом: перепутать их, глядя
    // на суммы, труднее, чем вспоминая, где какая лежит.
    Tab.PAYOUTS -> t("Выплаты", "Аударымдар", "Payouts")
    Tab.ORDERS -> t("Заказы", "Тапсырыстар", "Orders")
    Tab.USERS -> t("Покупатели", "Сатып алушылар", "Customers")
    Tab.MERCHANTS -> t("Заведения", "Мекемелер", "Venues")
    Tab.APPLICATIONS -> t("Заявки", "Өтінімдер", "Applications")
    Tab.REVIEWS -> t("Отзывы", "Пікірлер", "Reviews")
    Tab.SUPPORT -> t("Поддержка", "Қолдау", "Support")
    Tab.REFERRALS -> t("Блогеры", "Блогерлер", "Creators")
    Tab.SECURITY -> t("Безопасность", "Қауіпсіздік", "Security")
    Tab.NOTIFICATIONS -> t("Уведомления", "Хабарламалар", "Notifications")
    Tab.COMING_SOON -> t("Скоро", "Жақында", "Coming soon")
    Tab.NEWS -> t("Новости", "Жаңалықтар", "News")
}

private fun Tab.icon(): String = when (this) {
    Tab.OVERVIEW -> Ic.trend(19)
    Tab.TRACTION -> Ic.bolt(19)
    Tab.PAYMENTS -> Ic.wallet(19)
    Tab.PAYOUTS -> Ic.arrowRight(19)
    Tab.ORDERS -> Ic.bag(19)
    Tab.USERS -> Ic.users(19)
    Tab.MERCHANTS -> Ic.store(19)
    Tab.APPLICATIONS -> Ic.check(19)
    Tab.REVIEWS -> Ic.starOutline(19)
    Tab.SUPPORT -> Ic.phone(19)
    Tab.REFERRALS -> Ic.person(19)
    Tab.SECURITY -> Ic.shield(19)
    Tab.NOTIFICATIONS -> Ic.bolt(19)
    Tab.COMING_SOON -> Ic.clock(19)
    Tab.NEWS -> Ic.bolt(19)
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
    var tab by remember {
        mutableStateOf(Tab.entries.firstOrNull { it.name == sessionStorage["sq.admin.section"] } ?: Tab.OVERVIEW)
    }
    var menuOpen by remember { mutableStateOf(false) }
    var theme by remember { mutableStateOf(localStorage["sq.theme"] ?: "dark") }

    LaunchedEffect(theme) {
        document.documentElement?.setAttribute("data-theme", theme)
        localStorage["sq.theme"] = theme
    }

    LaunchedEffect(L.current) {
        L.apply()
        document.title = t("Админка", "Әкімші панелі", "Admin") + " · Sarqyt App"
    }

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
        sessionStorage["sq.admin.section"] = tab.name
        when (tab) {
            Tab.TRACTION -> store.loadTraction()
            Tab.PAYMENTS -> store.loadPayments()
            Tab.PAYOUTS -> store.loadPayouts()
            Tab.ORDERS -> store.loadOrders()
            Tab.USERS -> store.loadUsers()
            Tab.MERCHANTS -> store.loadMerchants()
            Tab.APPLICATIONS -> store.loadApplications()
            Tab.NOTIFICATIONS -> store.loadPushes()
            Tab.COMING_SOON -> store.loadComingSoon()
            Tab.NEWS -> store.loadNews()
            Tab.REVIEWS -> store.loadReviews()
            Tab.SUPPORT -> store.loadSupport()
            Tab.REFERRALS -> store.loadReferrals()
            else -> Unit
        }
    }

    Div({ classes(PS.page) }) {

        org.jetbrains.compose.web.dom.Header({ classes(PS.bar) }) {
            Div({ classes(PS.barIn, AS.headerInner) }) {
                A(WebConfig.BASE_PATH, {
                    attr(
                        "aria-label",
                        t(
                            "Sarqyt App — на витрину",
                            "Sarqyt App — витринаға",
                            "Sarqyt App — to the storefront",
                        ),
                    )
                }) {
                    Logo(withSubtitle = false)
                }
                Span({ classes(PS.badge) }) { Text(t("Админка", "Әкімші панелі", "Admin")) }
                Span({ classes(PS.spacer) })

                if (store.authorized) {
                    store.updatedAt?.let { at ->
                        Span({ classes(AS.pulse) }) {
                            Span({ classes(AS.pulseDot) })
                            Text(t("обновлено $at", "$at жаңартылды", "updated $at"))
                        }
                    }
                }

                Button({
                    classes(S.iconBtn)
                    attr("aria-label", t("Сменить тему", "Тақырыпты ауыстыру", "Switch theme"))
                    onClick { theme = if (theme == "dark") "light" else "dark" }
                }) { Icon(if (theme == "dark") Ic.moon() else Ic.sun()) }

                Button({
                    classes(PS.btn, PS.btnGhost)
                    attr("aria-label", t("Сменить язык", "Тілді ауыстыру", "Change language"))
                    onClick { L.next() }
                }) { Text(L.current.label) }

                if (store.authorized) {
                    Button({
                        classes(PS.btn, PS.btnGhost)
                        onClick { store.logout() }
                    }) { Text(t("Выйти", "Шығу", "Sign out")) }
                }
            }
        }

        Div({ classes(if (store.authorized) AS.layout else PS.shell) }) {
            if (store.authorized) {
                Button({
                    classes(AS.menuToggle)
                    attr("aria-expanded", menuOpen.toString())
                    attr("aria-controls", "admin-sections")
                    onClick { menuOpen = !menuOpen }
                }) {
                    Text(t("Разделы", "Бөлімдер", "Sections") + " · " + tab.title())
                    Icon(if (menuOpen) Ic.close() else Ic.chevronDown())
                }
            org.jetbrains.compose.web.dom.Nav({
                id("admin-sections")
                classes(AS.sidebar)
                if (menuOpen) classes(AS.sidebarOpen)
                attr("aria-label", t("Разделы панели", "Панель бөлімдері", "Admin sections"))
            }) {
                Div({ classes(AS.navHeading) }) { Text(t("Рабочее пространство", "Жұмыс кеңістігі", "Workspace")) }
                Tab.entries.forEach { entry ->
                    Button({
                        if (entry == tab) classes(AS.navItem, AS.navItemActive) else classes(AS.navItem)
                        if (entry == tab) attr("aria-current", "page")
                        onClick {
                            tab = entry
                            menuOpen = false
                            window.scrollTo(0.0, 0.0)
                        }
                    }) {
                        Span({ classes(AS.navIcon); attr("aria-hidden", "true") }) { Icon(entry.icon()) }
                        Span({ classes(AS.navLabel) }) { Text(entry.title()) }
                        // Счётчик тревог виден с любой вкладки: ради него
                        // панель и открывают.
                        if (entry == Tab.OVERVIEW) {
                            val serious = store.overview?.alerts?.count { it.level != "info" } ?: 0
                            if (serious > 0) Span({ classes(AS.navBadge) }) { Text(serious.toString()) }
                        }
                        // Сколько человек ждёт счёта — видно с любой вкладки:
                        // у каждого из них бокс снимется с витрины, если
                        // очередь не разобрать вовремя.
                        if (entry == Tab.PAYMENTS && store.payments.isNotEmpty()) {
                            Span({ classes(AS.navBadge) }) { Text(store.payments.size.toString()) }
                        }
                        // Сколько человек ждёт ответа поддержки — по той же
                        // причине, что и очередь оплат: каждый из них сидит
                        // в открытом чате и смотрит на тишину.
                        if (entry == Tab.SUPPORT && store.supportAwaiting > 0) {
                            Span({ classes(AS.navBadge) }) { Text(store.supportAwaiting.toString()) }
                        }
                    }
                }
            }

            }
        Main({ classes(AS.content) }) {
            if (!store.authorized) {
                LoginScreen(store)
                return@Main
            }

            if (store.offline) {
                Div({ classes(AS.alert, AS.alertCrit); style { property("margin-top", "18px") } }) {
                    Div({ classes(AS.alertDot) })
                    Div {
                        Div({ classes(AS.alertTitle) }) {
                            Text(t("Нет связи с сервером", "Сервермен байланыс жоқ", "No connection to the server"))
                        }
                        Div({ classes(AS.alertText) }) {
                            val at = store.updatedAt
                            Text(
                                if (at != null) t(
                                    "Показаны последние полученные данные (на $at). " +
                                        "Панель продолжает пробовать переподключиться.",
                                    "Соңғы алынған деректер көрсетілген ($at). " +
                                        "Панель қайта қосылуды жалғастыруда.",
                                    "Showing the last data received (as of $at). " +
                                        "The panel keeps trying to reconnect.",
                                ) else t(
                                    "Показаны последние полученные данные. " +
                                        "Панель продолжает пробовать переподключиться.",
                                    "Соңғы алынған деректер көрсетілген. " +
                                        "Панель қайта қосылуды жалғастыруда.",
                                    "Showing the last data received. " +
                                        "The panel keeps trying to reconnect.",
                                ),
                            )
                        }
                    }
                }
            }


            when (tab) {
                Tab.OVERVIEW -> OverviewScreen(store)
                Tab.TRACTION -> AdminTractionScreen(store)
                Tab.PAYMENTS -> AdminPaymentsScreen(store)
                Tab.PAYOUTS -> AdminPayoutsScreen(store)
                Tab.ORDERS -> AdminOrdersScreen(store)
                Tab.USERS -> AdminUsersScreen(store)
                Tab.MERCHANTS -> MerchantsScreen(store)
                Tab.APPLICATIONS -> ApplicationsScreen(store)
                Tab.REVIEWS -> AdminReviewsScreen(store)
                Tab.SUPPORT -> AdminSupportScreen(store)
                Tab.NOTIFICATIONS -> AdminPushScreen(store)
                Tab.COMING_SOON -> AdminComingSoonScreen(store)
                Tab.NEWS -> AdminNewsScreen(store)
                Tab.REFERRALS -> AdminReferralsScreen(store)
                Tab.SECURITY -> SecurityScreen(store)
            }
        }

        }

        store.toast?.let { message ->
            Div({ classes(PS.toast) }) { Text(message) }
            LaunchedEffect(message) {
                // Код кабинета показывается один раз — его надо успеть списать,
                // поэтому такой тост висит дольше обычного.
                delay(if (store.codeToast) 15_000 else 3_600)
                if (store.toast == message) store.toast = null
            }
        }
    }
}

@Composable
private fun LoginScreen(store: AdminStore) {
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    Div({
        classes(PS.card)
        style {
            property("max-width", "420px")
            property("margin", "60px auto")
        }
    }) {
        H1({ classes(PS.h1) }) { Text(t("Вход в админку", "Әкімші панеліне кіру", "Admin sign-in")) }
        P({ classes(PS.sub) }) {
            Text(if (store.mfaRequired && store.mfaTotp) {
                t(
                    "Введите шестизначный код из Google Authenticator.",
                    "Google Authenticator қолданбасындағы алты таңбалы кодты енгізіңіз.",
                    "Enter the six-digit code from Google Authenticator.",
                )
            } else {
                t(
                    "Введите пароль, затем подтвердите вход одноразовым кодом.",
                    "Құпиясөзді енгізіп, кіруді бір реттік кодпен растаңыз.",
                    "Enter your password, then verify your sign-in with a one-time code.",
                )
            })
        }

        Div({ style { property("margin-top", "24px") } }) {
            Div({ classes(PS.label) }) { Text(t("Пароль", "Құпиясөз", "Password")) }
            Input(InputType.Password) {
                classes(PS.field)
                attr("autocomplete", "current-password")
                attr("aria-label", t("Пароль администратора", "Әкімші құпиясөзі", "Administrator password"))
                value(password)
                onInput { password = it.value }
                onKeyDown { if (it.key == "Enter") store.login(password, code) }
            }
        }

        if (store.mfaRequired) {
            val codeLabel = if (store.mfaTotp) {
                t("Код из Google Authenticator", "Google Authenticator коды", "Google Authenticator code")
            } else {
                t("Код из письма", "Поштадағы код", "Email code")
            }
            Div({ style { property("margin-top", "16px") } }) {
                Div({ classes(PS.label) }) { Text(codeLabel) }
                Input(InputType.Text) {
                    classes(PS.field)
                    attr("autocomplete", "one-time-code")
                    attr("inputmode", "numeric")
                    attr("maxlength", "6")
                    attr("aria-label", codeLabel)
                    value(code)
                    onInput { code = it.value.filter(Char::isDigit).take(6) }
                    onKeyDown { if (it.key == "Enter" && code.length == 6) store.login(password, code) }
                }
                if (!store.mfaTotp) {
                    Button({
                        classes(PS.btn)
                        if (store.loading) attr("disabled", "")
                        onClick { code = ""; store.login(password) }
                    }) { Text(t("Отправить код снова", "Кодты қайта жіберу", "Resend code")) }
                }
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
            if (store.loading || password.isBlank() || (store.mfaRequired && code.length != 6)) attr("disabled", "")
            onClick { store.login(password, code) }
        }) {
            Text(
                if (store.loading) t("Проверяем…", "Тексерудеміз…", "Checking…")
                else t("Войти", "Кіру", "Sign in"),
            )
        }

        P({ classes(PS.sub); style { property("margin-top", "18px") } }) {
            Text(
                t(
                    "Пять неудачных попыток в час с одного адреса — и вход закрывается до конца часа.",
                    "Бір мекенжайдан сағатына бес сәтсіз әрекет — кіру сағат соңына дейін жабылады.",
                    "Five failed attempts an hour from one address and sign-in closes until the hour is out.",
                ),
            )
        }
    }
}
