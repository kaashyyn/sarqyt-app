package com.sarqyt.web.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.model.Order
import com.sarqyt.model.OrderStatus
import com.sarqyt.web.Ic
import com.sarqyt.web.RS
import com.sarqyt.web.ReviewForm
import com.sarqyt.web.Icon
import com.sarqyt.web.cart.CS
import com.sarqyt.web.oneDecimal
import com.sarqyt.web.Stars
import com.sarqyt.web.i18n.count
import com.sarqyt.web.i18n.t
import com.sarqyt.web.i18n.title
import com.sarqyt.web.tenge
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.Img
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * Заказы покупателя: активные сверху, история ниже.
 *
 * Отдельная страница, а не окно поверх витрины. Заказ открывают на кассе
 * с телефона в руке, к нему возвращаются через день и присылают ссылку
 * себе же — всё это невозможно с модалкой, которая живёт только пока
 * открыта вкладка.
 */
@Composable
fun OrdersPage(store: AccountStore, onBack: () -> Unit, onLogin: () -> Unit) {
    // Заходя на страницу, обновляем список: заказ мог закрыться в заведении,
    // пока вкладка висела открытой.
    LaunchedEffect(Unit) { store.refresh() }

    Div({ classes(OS.page) }) {
        Div({ classes(CS.back); onClick { onBack() } }) {
            Icon(Ic.chevronLeft(16))
            Text(t("К витрине", "Витринаға", "Back to storefront"))
        }

        if (!store.isAuthorized) {
            NotLoggedIn(onLogin)
            return@Div
        }

        val active = store.orders.filter { it.status == OrderStatus.ACTIVE }
        val past = store.orders.filter { it.status != OrderStatus.ACTIVE }

        Div({ classes(CS.head) }) {
            H1({ classes(CS.h1) }) { Text(t("Мои заказы", "Менің тапсырыстарым", "My orders")) }
            if (store.orders.isNotEmpty()) {
                Span({ classes(CS.count) }) {
                    Text(count(store.orders.size, "заказ", "заказа", "заказов", "тапсырыс", "order", "orders"))
                }
            }
        }

        if (store.orders.isEmpty()) {
            Div({ classes(CS.emptyBox) }) {
                Icon(Ic.bag(46))
                Div({ classes(CS.emptyTitle) }) { Text(t("Заказов пока нет", "Әзірге тапсырыс жоқ", "No orders yet")) }
                P({ classes(CS.emptyText) }) {
                    Text(
                        t(
                            "Как только заберёте первый бокс, он появится здесь вместе с кодом выдачи.",
                            "Алғашқы боксты алғаннан кейін ол осында коды­мен бірге пайда болады.",
                            "As soon as you take your first box it shows up here with its pickup code.",
                        ),
                    )
                }
                Button({
                    classes(CS.cta)
                    style { property("max-width", "260px"); property("margin", "0 auto") }
                    onClick { onBack() }
                }) { Text(t("Смотреть боксы", "Бокстарды қарау", "Browse boxes")) }
            }
            return@Div
        }

        // Итог по спасённому — то, ради чего в историю и заходят.
        Savings(store)

        if (active.isNotEmpty()) {
            H2({ classes(OS.section) }) {
                Text(t("Ждут вас", "Сізді күтуде", "Waiting for you"))
                Span({ classes(OS.sectionCount) }) { Text(active.size.toString()) }
            }
            Div({ classes(OS.list) }) {
                active.forEach { OrderCard(store, it, showCode = true) }
            }
        }

        if (past.isNotEmpty()) {
            H2({ classes(OS.section) }) { Text(t("История", "Тарих", "History")) }
            Div({ classes(OS.list) }) {
                // Свежее сверху: id заказов монотонны по времени создания.
                past.sortedByDescending { it.date }.forEach { OrderCard(store, it, showCode = false) }
            }
        }
    }
}

@Composable
private fun Savings(store: AccountStore) {
    if (store.savedMoney <= 0) return

    Div({ classes(OS.savings) }) {
        Div {
            Div({ classes(OS.savingsNum) }) { Text(store.savedMoney.tenge()) }
            Div({ classes(OS.savingsCap) }) { Text(t("сэкономлено на боксах", "бокстарда үнемделді", "saved on boxes")) }
        }
        Div {
            Div({ classes(OS.savingsNum) }) { Text("${store.savedCo2.toDouble().oneDecimal()} ${t("кг", "кг", "kg")}") }
            Div({ classes(OS.savingsCap) }) { Text(t("CO₂ не улетело в воздух", "CO₂ ауаға шықпады", "of CO₂ kept out of the air")) }
        }
    }
}

@Composable
private fun OrderCard(store: AccountStore, order: Order, showCode: Boolean) {
    var confirming by remember { mutableStateOf(false) }

    Div({ if (showCode) classes(OS.card) else classes(OS.card, OS.cardPast) }) {
        Div({ classes(OS.top) }) {
            Img(order.listing.imageUrl, order.listing.name) {
                classes(OS.thumb)
                attr("loading", "lazy")
            }

            Div({ style { property("flex", "1"); property("min-width", "0") } }) {
                Div({ classes(OS.name) }) { Text(order.listing.name) }
                Div({ classes(OS.meta) }) {
                    Text("${order.listing.address} · ${order.listing.pickupTime}")
                }
                Div({ classes(OS.meta) }) {
                    Text(
                        t(
                            "${order.pricePaid.tenge()} · экономия ${order.savedMoney.tenge()} · № ${order.id}",
                            "${order.pricePaid.tenge()} · ${order.savedMoney.tenge()} үнемделді · № ${order.id}",
                            "${order.pricePaid.tenge()} · saved ${order.savedMoney.tenge()} · no. ${order.id}",
                        ),
                    )
                }
            }

            Span({
                when (order.status) {
                    OrderStatus.ACTIVE -> classes(OS.tag, OS.tagActive)
                    OrderStatus.PICKED_UP -> classes(OS.tag, OS.tagDone)
                    else -> classes(OS.tag, OS.tagDead)
                }
            }) { Text(order.status.title()) }
        }

        // Оценить можно то, что заведение закрыло: выданный бокс и
        // несостоявшуюся выдачу. Отменённый заказ — событие, которого
        // не было, оценивать в нём нечего.
        val reviewable = order.status == OrderStatus.PICKED_UP || order.status == OrderStatus.NO_SHOW
        val myReview = store.myReviews.find { it.orderId == order.id }

        if (reviewable && myReview != null) {
            // Свой отзыв виден на месте кнопки: иначе человек не знает,
            // дошла ли оценка, и ставит её второй раз.
            Div({ classes(RS.form) }) {
                Div({ classes(RS.formTitle) }) {
                    Text(t("Ваша оценка", "Сіздің бағаңыз", "Your rating"))
                }
                Stars(myReview.rating, size = 16)
                if (myReview.text.isNotBlank()) {
                    P({ classes(RS.itemText) }) { Text(myReview.text) }
                }
            }
        } else if (reviewable) {
            if (store.reviewOrderId == order.id) {
                ReviewForm(
                    sending = store.reviewSending,
                    onCancel = { store.closeReview() },
                    onSubmit = { rating, text -> store.submitReview(order.id, rating, text) },
                )
            } else {
                Div({ classes(OS.actions) }) {
                    Button({
                        classes(RS.rateBtn)
                        onClick { store.openReview(order.id) }
                    }) {
                        Icon(Ic.starOutline(15))
                        Text(t("Оценить заведение", "Орынды бағалау", "Rate this place"))
                    }
                }
            }
        }

        if (showCode && order.pickupCode.isNotBlank()) {
            Div({ classes(OS.pickup) }) {
                Span({ classes(OS.code) }) { Text(order.pickupCode) }
                Span({ classes(OS.codeCap) }) {
                    Text(t("код выдачи · назовите на кассе", "алу коды · кассада айтыңыз", "pickup code · say it at the counter"))
                }
            }

            Div({ classes(OS.actions) }) {
                Button({
                    classes(OS.smallBtn)
                    onClick { if (confirming) store.cancel(order.id) else confirming = true }
                }) {
                    Text(
                        if (confirming) {
                            t("Точно отменить?", "Шынымен жою керек пе?", "Cancel for sure?")
                        } else {
                            t("Отменить заказ", "Тапсырысты жою", "Cancel order")
                        },
                    )
                }

                if (confirming) {
                    Button({
                        classes(OS.smallBtn)
                        onClick { confirming = false }
                    }) { Text(t("Нет", "Жоқ", "No")) }
                }
            }
        }
    }
}

@Composable
private fun NotLoggedIn(onLogin: () -> Unit) {
    Div({ classes(CS.emptyBox) }) {
        Icon(Ic.person(46))
        Div({ classes(CS.emptyTitle) }) {
            Text(t("Войдите, чтобы увидеть заказы", "Тапсырыстарды көру үшін кіріңіз", "Sign in to see your orders"))
        }
        P({ classes(CS.emptyText) }) {
            Text(
                t(
                    "История привязана к номеру телефона — тому же, с которого вы заказываете в приложении.",
                    "Тарих телефон нөміріне байланған — қосымшада тапсырыс беретін нөмірге.",
                    "Your history is tied to your phone number — the same one you order with in the app.",
                ),
            )
        }
        Button({
            classes(CS.cta)
            style { property("max-width", "260px"); property("margin", "0 auto") }
            onClick { onLogin() }
        }) { Text(t("Войти", "Кіру", "Sign in")) }
    }
}
