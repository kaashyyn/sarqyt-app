package com.sarqyt.web.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.sarqyt.web.Ic
import com.sarqyt.web.Icon
import com.sarqyt.web.cart.CS
import com.sarqyt.web.i18n.t
import com.sarqyt.web.tenge
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Text

/**
 * Страница по ссылке из QR заведения: `/q/<токен>`.
 *
 * Сюда попадают с камеры телефона, стоя у кассы. Значит, здесь не должно
 * быть ничего, кроме одного действия: подтвердить, что заказ получен.
 * Заказ выбирает сервер по токену заведения — спрашивать «какой именно»
 * у человека с пакетом в руках бессмысленно.
 *
 * Подтверждение не делается автоматически при открытии: ссылку могут
 * открыть по дороге, из истории браузера или случайно, а закрытый заказ
 * обратно не открывается.
 */
@Composable
fun PickupPage(store: AccountStore, token: String, onBack: () -> Unit, onLogin: () -> Unit) {
    // Токен свой у каждой наклейки: уходя со страницы и возвращаясь
    // на другую, человек не должен видеть чужой результат.
    LaunchedEffect(token) { store.resetPickup() }

    Div({ classes(OS.page) }) {
        Div({ classes(CS.back); onClick { onBack() } }) {
            Icon(Ic.chevronLeft(16))
            Text(t("К витрине", "Витринаға", "Back to storefront"))
        }

        if (!store.isAuthorized) {
            Div({ classes(CS.emptyBox) }) {
                Icon(Ic.person(46))
                Div({ classes(CS.emptyTitle) }) {
                    Text(t("Войдите, чтобы подтвердить", "Растау үшін кіріңіз", "Sign in to confirm"))
                }
                P({ classes(CS.emptyText) }) {
                    Text(
                        t(
                            "Заказ привязан к вашему номеру — тому же, с которого вы его оформляли.",
                            "Тапсырыс сіздің нөміріңізге байланған — оны рәсімдеген нөмірге.",
                            "The order is tied to your phone number — the same one you ordered with.",
                        ),
                    )
                }
                Button({
                    classes(CS.cta)
                    style { property("max-width", "260px"); property("margin", "0 auto") }
                    onClick { onLogin() }
                }) { Text(t("Войти", "Кіру", "Sign in")) }
            }
            return@Div
        }

        when (val state = store.pickup) {
            is AccountStore.PickupState.Done -> {
                Div({ classes(CS.head) }) {
                    H1({ classes(CS.h1) }) { Text(t("Получено", "Алынды", "Collected")) }
                }
                Div({ classes(CS.emptyBox) }) {
                    Icon(Ic.check(46))
                    Div({ classes(CS.emptyTitle) }) { Text(state.merchantName) }
                    P({ classes(CS.emptyText) }) {
                        Text(
                            t(
                                "Заказ № ${state.order.id} закрыт. Вы сэкономили ${state.order.savedMoney.tenge()}.",
                                "№ ${state.order.id} тапсырыс жабылды. Сіз ${state.order.savedMoney.tenge()} үнемдедіңіз.",
                                "Order no. ${state.order.id} is closed. You saved ${state.order.savedMoney.tenge()}.",
                            ),
                        )
                    }
                    Button({
                        classes(CS.cta)
                        style { property("max-width", "260px"); property("margin", "0 auto") }
                        onClick { onBack() }
                    }) { Text(t("Смотреть боксы", "Бокстарды қарау", "Browse boxes")) }
                }
            }

            else -> {
                Div({ classes(CS.head) }) {
                    H1({ classes(CS.h1) }) { Text(t("Забираете заказ?", "Тапсырысты аласыз ба?", "Collecting your order?")) }
                }
                Div({ classes(CS.emptyBox) }) {
                    Icon(Ic.bag(46))
                    P({ classes(CS.emptyText) }) {
                        Text(
                            t(
                                "Нажмите, когда пакет уже у вас в руках: после подтверждения заказ закрывается и отменить его нельзя.",
                                "Пакет қолыңызға тигенде басыңыз: растағаннан кейін тапсырыс жабылады және оны жоюға болмайды.",
                                "Tap once the bag is in your hands: after confirming, the order closes and cannot be cancelled.",
                            ),
                        )
                    }

                    if (state is AccountStore.PickupState.Failed) {
                        P({ classes(CS.emptyText) }) { Text(state.message) }
                    }

                    Button({
                        classes(CS.cta)
                        style { property("max-width", "260px"); property("margin", "0 auto") }
                        if (state is AccountStore.PickupState.Sending) attr("disabled", "")
                        onClick { store.confirmPickup(token) }
                    }) {
                        Text(
                            if (state is AccountStore.PickupState.Sending) {
                                t("Подтверждаем…", "Расталуда…", "Confirming…")
                            } else {
                                t("Я забрал заказ", "Тапсырысты алдым", "I have my order")
                            },
                        )
                    }
                }
            }
        }
    }
}
