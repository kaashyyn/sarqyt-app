package com.sarqyt.web.partner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.web.Ic
import com.sarqyt.web.Icon
import com.sarqyt.web.Logo
import com.sarqyt.web.S
import com.sarqyt.web.WebConfig
import com.sarqyt.web.i18n.L
import com.sarqyt.api.ContractStatus
import com.sarqyt.web.i18n.t
import kotlinx.coroutines.delay
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Main
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

private enum class Tab {
    TODAY, BOXES, ORDERS, REVIEWS, PAYOUTS, CONTRACT, PROFILE;

    val title: String
        get() = when (this) {
            TODAY -> t("Сегодня", "Бүгін", "Today")
            BOXES -> t("Боксы", "Бокстар", "Boxes")
            ORDERS -> t("Заказы", "Тапсырыстар", "Orders")
            REVIEWS -> t("Отзывы", "Пікірлер", "Reviews")
            PAYOUTS -> t("Выплаты", "Төлемдер", "Payouts")
            CONTRACT -> t("Договор", "Шарт", "Contract")
            PROFILE -> t("Профиль", "Профиль", "Profile")
        }
}

/**
 * Кабинет заведения.
 *
 * Открывается на partner.sarqytapp.com после входа и по адресу /partner
 * на витрине. Работает с тем же бэкендом, что витрина и приложение: боксы,
 * которые здесь публикуют, немедленно видны покупателям, а выдача закрывает
 * настоящий заказ.
 *
 * Тема приходит снаружи: переключатель стоит в шапке партнёрского сайта,
 * и кабинет не должен заводить второе, своё состояние темы.
 */
@Composable
fun PartnerCabinet(store: PartnerStore, theme: String, onTheme: (String) -> Unit) {
    var tab by remember { mutableStateOf(Tab.TODAY) }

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
                Span({ classes(PS.badge) }) { Text(t("Кабинет партнёра", "Серіктес кабинеті", "Partner dashboard")) }
                Span({ classes(PS.spacer) })

                store.merchant?.let { m ->
                    Div({ classes(PS.merchantBlock) }) {
                        Div({ classes(PS.merchantName) }) { Text(m.name) }
                        Div({ classes(PS.merchantSub) }) {
                            // Кто именно вошёл, важнее адреса: за одной кассой
                            // сменяются люди, и это единственное место, где видно,
                            // под кем открыт кабинет.
                            Text(store.user?.let { "${it.name} · ${it.role.label}" } ?: "${m.city}, ${m.address}")
                        }
                    }
                }

                Button({
                    classes(S.iconBtn)
                    attr("aria-label", t("Сменить тему", "Тақырыпты ауыстыру", "Switch theme"))
                    onClick { onTheme(if (theme == "dark") "light" else "dark") }
                }) { Icon(if (theme == "dark") Ic.moon() else Ic.sun()) }

                Button({
                    classes(PS.btn, PS.btnGhost)
                    attr("aria-label", t("Сменить язык", "Тілді ауыстыру", "Change language"))
                    onClick { L.next() }
                }) { Text(L.current.label) }

                Button({
                    classes(PS.btn, PS.btnGhost)
                    onClick { store.logout() }
                }) { Text(t("Выйти", "Шығу", "Sign out")) }
            }
        }

        Main({ classes(PS.shell) }) {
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
                        // Незаполненные реквизиты — единственное, из-за
                        // чего заработанное не доходит до заведения. Метка
                        // висит в навигации, потому что на экран профиля
                        // сами по себе не заходят.
                        if (t == Tab.PROFILE && store.merchant?.payoutAccount?.filled != true) {
                            Span({ classes(PS.navCount) }) { Text("!") }
                        }
                        // Неподписанный договор — вторая вещь, из-за которой
                        // работа идёт «на честном слове»: еда возится, деньги
                        // ходят, а документа между сторонами нет.
                        if (t == Tab.CONTRACT && store.contract?.status != ContractStatus.SIGNED) {
                            Span({ classes(PS.navCount) }) { Text("!") }
                        }
                    }
                }
            }

            store.refreshError?.let { message ->
                PartnerLoadError(t("Данные не обновились. ", "Деректер жаңартылмады. ", "Data was not refreshed. ") + message, store.loading) { store.refresh() }
            }
            when (tab) {
                Tab.TODAY -> TodayScreen(store) { tab = Tab.BOXES }
                Tab.BOXES -> BoxesScreen(store)
                Tab.ORDERS -> OrdersScreen(store)
                Tab.REVIEWS -> ReviewsScreen(store)
                Tab.PAYOUTS -> PayoutsScreen(store)
                Tab.CONTRACT -> ContractScreen(store)
                Tab.PROFILE -> ProfileScreen(store)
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

@Composable
fun PartnerLoadError(message: String, loading: Boolean, onRetry: () -> Unit) {
    Div({ classes(PS.card, PS.sectionGap); attr("role", "alert") }) {
        Div({ classes(PS.sub) }) { Text(message) }
        Button({
            classes(PS.btn, PS.btnGhost)
            if (loading) attr("disabled", "")
            onClick { onRetry() }
        }) { Text(t("Повторить", "Қайталау", "Retry")) }
    }
}
