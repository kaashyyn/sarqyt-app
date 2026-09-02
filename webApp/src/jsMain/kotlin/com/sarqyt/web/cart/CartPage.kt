package com.sarqyt.web.cart

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.model.Order
import com.sarqyt.web.Ic
import com.sarqyt.web.Icon
import com.sarqyt.web.account.AccountStore
import com.sarqyt.web.i18n.count
import com.sarqyt.web.i18n.t
import com.sarqyt.web.tenge
import org.jetbrains.compose.web.attributes.ATarget
import org.jetbrains.compose.web.attributes.target
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.Img
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * Страница корзины.
 *
 * Отдельный адрес (/cart), а не всплывающее окно: в корзину возвращаются,
 * её присылают себе ссылкой и открывают с другого устройства, а модалку
 * нельзя ни сохранить, ни открыть заново по кнопке «назад».
 */
@Composable
fun CartPage(cart: CartStore, account: AccountStore, onBack: () -> Unit) {
    Div({ classes(CS.page) }) {

        Div({ classes(CS.back); onClick { onBack() } }) {
            Icon(Ic.chevronLeft(16))
            Text(t("К витрине", "Витринаға", "Back to storefront"))
        }

        // Только что оформили — показываем коды выдачи вместо пустой корзины.
        if (cart.placed.isNotEmpty()) {
            PlacedOrders(cart, onBack)
            return@Div
        }

        Div({ classes(CS.head) }) {
            H1({ classes(CS.h1) }) { Text(t("Корзина", "Себет", "Cart")) }
            if (!cart.isEmpty) {
                Span({ classes(CS.count) }) {
                    Text(count(cart.count, "бокс", "бокса", "боксов", "бокс", "box", "boxes"))
                }
            }
        }

        cart.error?.let { message ->
            Div({
                classes(CS.alert)
                onClick { cart.dismissError() }
            }) { Text(message) }
        }

        if (cart.isEmpty) {
            EmptyCart(cart.loading, onBack)
            return@Div
        }

        Div({ classes(CS.grid) }) {
            Div({ classes(CS.list) }) {
                cart.lines.forEach { line -> CartRow(cart, line) }
            }
            Summary(cart, account)
        }
    }
}

// ── Строка ───────────────────────────────────────────────────

@Composable
private fun CartRow(cart: CartStore, line: CartLine) {
    val listing = line.listing

    Div({ classes(CS.line) }) {
        // Фотографии может не быть вовсе, а ссылка на неё — протухнуть.
        // В обоих случаях браузер рисует alt: название заведения текстом
        // поверх пустого места, и в узкой плитке оно разъезжается.
        // Заглушка честнее — сразу видно, что фото нет, а не что сайт сломан.
        var broken by remember(listing.imageUrl) { mutableStateOf(listing.imageUrl.isBlank()) }

        if (broken) {
            Div({ classes(CS.thumbEmpty) }) {
                Icon(Ic.noPhoto(22))
                Span { Text(t("Фото нет", "Фото жоқ", "No photo")) }
            }
        } else {
            Img(listing.imageUrl, listing.name) {
                classes(CS.thumb)
                attr("loading", "lazy")
                ref { el ->
                    el.addEventListener("error", { broken = true })
                    onDispose { }
                }
            }
        }

        Div({ classes(CS.body) }) {
            Div({ classes(CS.name) }) { Text(listing.name) }
            Div({ classes(CS.meta) }) {
                val pickup = t(
                    "забрать ${listing.pickupTime}",
                    "${listing.pickupTime} алу",
                    "pick up ${listing.pickupTime}",
                )
                Text("${listing.address} · $pickup")
            }

            // Остаток — не украшение: по нему видно, что тянуть не стоит.
            if (listing.bagsLeft <= 3) {
                Div({ classes(CS.lastOne) }) {
                    val left = count(listing.bagsLeft, "бокс", "бокса", "боксов", "бокс", "box", "boxes")
                    Text(t("осталось $left", "$left қалды", "$left left"))
                }
            }

            Div({ classes(CS.lineFoot) }) {
                Span {
                    Span({ classes(CS.price) }) { Text(line.sum.tenge()) }
                    Span({ classes(CS.priceOld) }) { Text((listing.oldPrice * line.qty).tenge()) }
                }

                Div({ classes(CS.stepper) }) {
                    Button({
                        classes(CS.stepBtn)
                        attr("aria-label", t("Меньше", "Азырақ", "Fewer"))
                        onClick { cart.setQty(listing.id, line.qty - 1) }
                    }) { Text("−") }

                    Span({ classes(CS.stepValue) }) { Text(line.qty.toString()) }

                    Button({
                        classes(CS.stepBtn)
                        attr("aria-label", t("Больше", "Көбірек", "More"))
                        if (line.qty >= listing.bagsLeft) attr("disabled", "")
                        onClick { cart.setQty(listing.id, line.qty + 1) }
                    }) { Text("+") }
                }

                Button({
                    classes(CS.removeBtn)
                    attr("aria-label", t("Убрать из корзины", "Себеттен алып тастау", "Remove from cart"))
                    onClick { cart.remove(listing.id) }
                }) { Icon(Ic.trash(17)) }
            }
        }
    }
}

// ── Итог ─────────────────────────────────────────────────────

@Composable
private fun Summary(cart: CartStore, account: AccountStore) {
    Div({ classes(CS.summary) }) {
        Div({ classes(CS.row) }) {
            Span { Text(count(cart.count, "бокс", "бокса", "боксов", "бокс", "box", "boxes")) }
            Span { Text(cart.total.tenge()) }
        }
        if (cart.fees > 0) {
            Div({ classes(CS.row) }) {
                Span {
                    Text(t("Цена за сервис", "Сервис бағасы", "Service price"))
                    /*
                     * Из чего складывается, видно сразу: иначе строка выглядит
                     * как случайная надбавка.
                     *
                     * Разбивку «столько × столько» показываем, только когда
                     * у всех боксов в корзине она одинаковая: цена за сервис
                     * зависит от цены бокса, и у корзины из бокса за 700 ₸
                     * и торта за 4 300 ₸ среднее не сходится ни с одним из них.
                     */
                    val perBox = cart.lines.map { it.listing.serviceFee }.distinct()
                    Div({ classes(CS.feeHint) }) {
                        if (perBox.size == 1) {
                            Text("${perBox.first().tenge()} × ${cart.count}")
                        } else {
                            val boxes = count(
                                cart.count,
                                "бокс", "бокса", "боксов",
                                "бокс",
                                "box", "boxes",
                            )
                            Text(t("за $boxes", "$boxes үшін", "for $boxes"))
                        }
                    }
                }
                Span { Text(cart.fees.tenge()) }
            }
        }
        Div({ classes(CS.row, CS.rowStrong) }) {
            Span { Text(t("К оплате", "Төлемге", "Total")) }
            Span({ classes(CS.totalNum) }) { Text(cart.payTotal.tenge()) }
        }

        if (cart.saved > 0) {
            Div({ classes(CS.savedBadge) }) {
                Text(
                    t(
                        "Экономия ${cart.saved.tenge()} — и еда, которая иначе поехала бы на полигон",
                        "${cart.saved.tenge()} үнемделді — және полигонға кетер еді деген тағам",
                        "You save ${cart.saved.tenge()} — and food that would have gone to landfill",
                    ),
                )
            }
        }

        // Счёт выставляет человек из заведения: пока он этого не сделал,
        // человеку нужно видеть номер и срок, а не крутящуюся кнопку.
        cart.awaitingInvoice?.let { invoice ->
            Div({ classes(CS.awaiting) }) {
                PaymentPulse()
                Div({ classes(CS.awaitingTitle) }) {
                    Text(t("Ждём счёт в Kaspi", "Kaspi-де шотты күтіп жатырмыз", "Waiting for the Kaspi invoice"))
                }
                P {
                    Text(
                        t(
                            "Счёт на ${invoice.amount.tenge()} придёт на номер ${invoice.phone}. " +
                                "Бокс уже отложен за вами — оплатите счёт, и код выдачи появится сам.",
                            "${invoice.amount.tenge()} шоты ${invoice.phone} нөміріне келеді. " +
                                "Бокс сізге қалдырылды — шотты төлесеңіз, беру коды өзі шығады.",
                            "An invoice for ${invoice.amount.tenge()} will arrive at ${invoice.phone}. " +
                                "Your box is reserved — pay the invoice and the pickup code will appear.",
                        ),
                    )
                }
                if (invoice.expiresInMinutes > 0) {
                    P({ classes(CS.fine) }) {
                        Text(
                            t(
                                "Если счёт не оплатить за ${invoice.expiresInMinutes} мин, бокс вернётся на витрину",
                                "Шот ${invoice.expiresInMinutes} мин ішінде төленбесе, бокс витринаға қайтады",
                                "If the invoice is not paid within ${invoice.expiresInMinutes} min, the box returns to the storefront",
                            ),
                        )
                    }
                }
            }
        }

        // Браузер не дал открыть Kaspi сам — открываем по нажатию.
        // Без этого блока человек видел бы «оформляем…», ничего бы
        // не происходило, и через несколько минут ему написали бы,
        // что оплата не подтвердилась.
        cart.paymentLink?.let { link ->
            Div({ classes(CS.awaiting) }) {
                PaymentPulse()
                Div({ classes(CS.awaitingTitle) }) {
                    Text(t("Откройте оплату", "Төлемді ашыңыз", "Open the payment page"))
                }
                P {
                    Text(
                        t(
                            "Браузер заблокировал переход в Kaspi. Бокс уже отложен за вами — " +
                                "нажмите кнопку, чтобы оплатить.",
                            "Браузер Kaspi-ге өтуді бөгеді. Бокс сізге қалдырылды — " +
                                "төлеу үшін түймені басыңыз.",
                            "Your browser blocked the jump to Kaspi. Your box is reserved — " +
                                "press the button to pay.",
                        ),
                    )
                }
                A(href = link, attrs = {
                    classes(CS.payLink)
                    target(ATarget.Blank)
                    attr("rel", "noopener")
                }) {
                    Text(t("Оплатить в Kaspi", "Kaspi-де төлеу", "Pay with Kaspi"))
                }
            }
        }

        Button({
            classes(CS.cta)
            if (cart.checkingOut) attr("disabled", "")
            onClick { cart.checkout { account.openLogin() } }
        }) {
            if (cart.awaitingInvoice != null) {
                Text(t("Ждём оплату счёта…", "Шот төлемін күтіп жатырмыз…", "Waiting for the invoice to be paid…"))
            } else if (cart.checkingOut) {
                Text(t("Оформляем…", "Рәсімдеп жатырмыз…", "Placing your order…"))
            } else {
                Text(
                    if (account.isAuthorized) {
                        t("Оформить заказ", "Тапсырысты рәсімдеу", "Place order")
                    } else {
                        t("Войти и оформить", "Кіріп, рәсімдеу", "Sign in and order")
                    },
                )
                Icon(Ic.arrowRight(16))
            }
        }

        // Пока платёж висит, бокс снят с витрины. Отказаться от него нужно
        // явной кнопкой: без неё единственным способом вернуть бокс было
        // подождать пятнадцать минут, и человек, передумавший платить,
        // держал чужую покупку заблокированной всё это время.
        if (cart.pendingPaymentId != null) {
            Button({
                classes(CS.cancelPay)
                onClick { cart.cancelPayment() }
            }) {
                Text(t("Отменить оплату", "Төлемнен бас тарту", "Cancel payment"))
            }
        }

        P({ classes(CS.fine) }) {
            Text(
                t(
                    "Оплата в Kaspi. Цена за сервис — это работа Sarqyt App: заведению уходит " +
                        "полная цена бокса. После оплаты у каждого бокса появится свой код выдачи.",
                    "Төлем Kaspi арқылы. Сервистік алым — Sarqyt App жұмысы: мекемеге бокстың толық " +
                        "бағасы түседі. Төлемнен кейін әр бокстың өз коды пайда болады.",
                    "Payment via Kaspi. The service fee is Sarqyt App’s work — the venue receives the full " +
                        "price of the box. After payment each box gets its own pickup code.",
                ),
            )
        }
    }
}

// ── Пусто ────────────────────────────────────────────────────

@Composable
private fun EmptyCart(loading: Boolean, onBack: () -> Unit) {
    Div({ classes(CS.emptyBox) }) {
        Icon(Ic.bag(46))
        Div({ classes(CS.emptyTitle) }) {
            Text(
                if (loading) {
                    t("Загружаем корзину…", "Себет жүктелуде…", "Loading your cart…")
                } else {
                    t("В корзине пусто", "Себет бос", "Your cart is empty")
                },
            )
        }
        P({ classes(CS.emptyText) }) {
            Text(
                if (loading) {
                    t(
                        "Проверяем, что боксы ещё на месте.",
                        "Бокстардың орнында екенін тексеріп жатырмыз.",
                        "Checking the boxes are still there.",
                    )
                } else {
                    t(
                        "Выберите бокс на витрине — заведения выставляют их ближе к вечеру, " +
                            "и разбирают обычно за час.",
                        "Витринадан бокс таңдаңыз — мекемелер оларды кешке жақын қояды, " +
                            "әдетте бір сағатта бітеді.",
                        "Pick a box on the storefront — venues publish them towards the evening, " +
                            "and they usually go within an hour.",
                    )
                },
            )
        }
        if (!loading) {
            Button({ classes(CS.cta); style { property("max-width", "260px"); property("margin", "0 auto") }
                onClick { onBack() }
            }) { Text(t("Смотреть боксы", "Бокстарды қарау", "Browse boxes")) }
        }
    }
}

// ── После оформления ─────────────────────────────────────────

@Composable
private fun PlacedOrders(cart: CartStore, onBack: () -> Unit) {
    Div({ classes(CS.done) }) {
        Div({ classes(CS.paidMark) }) { Icon(Ic.check(34)) }
        H2({ classes(CS.h1); style { property("font-size", "clamp(24px,3vw,34px)") } }) {
            Text(
                if (cart.placed.size == 1) {
                    t("Бокс ваш", "Бокс сіздікі", "The box is yours")
                } else {
                    val n = count(cart.placed.size, "бокс", "бокса", "боксов", "бокс", "box", "boxes")
                    t("$n ваши", "$n сіздікі", "$n are yours")
                },
            )
        }
        P({ classes(CS.emptyText); style { property("margin-left", "0"); property("text-align", "left") } }) {
            Text(
                t(
                    "Покажите или назовите код на кассе в указанное время. Коды всегда есть в «Моих заказах».",
                    "Кассада көрсетілген уақытта кодты айтыңыз немесе көрсетіңіз. Кодтар әрқашан «Менің тапсырыстарымда».",
                    "Show or say the code at the counter during the pickup window. Codes are always in “My orders”.",
                ),
            )
        }

        cart.placed.forEach { order -> PlacedRow(order) }

        Button({
            classes(CS.cta)
            style { property("max-width", "280px") }
            onClick { cart.dismissPlaced(); onBack() }
        }) { Text(t("Вернуться на витрину", "Витринаға оралу", "Back to storefront")) }
    }
}

@Composable
private fun PaymentPulse() {
    Div({ classes(CS.paymentPulse) }) {
        Div({ classes(CS.paymentPulseRing) }) { Icon(Ic.bag(24)) }
    }
}

@Composable
private fun PlacedRow(order: Order) {
    Div({ classes(CS.codeCard) }) {
        Span({ classes(CS.code) }) { Text(order.pickupCode) }
        Span({ classes(CS.codeMeta) }) {
            Text(order.listing.name)
            Div { Text("${order.listing.address} · ${order.listing.pickupTime}") }
        }
    }
}
