package com.sarqyt.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.model.Listing
import kotlinx.coroutines.delay
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Article
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H3
import org.jetbrains.compose.web.dom.Img
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * Карточка предложения. Данные — те же [Listing], что у мобильного
 * приложения: и остаток боксов, и цена на сайте теперь настоящие.
 *
 * @param fullWidth в сетке карточка тянется по колонке, в ленте — фиксированная
 */
@Composable
fun VenueCard(v: Listing, state: AppState, fullWidth: Boolean = false) {
    val key = v.id.toString()
    val fav = state.isFavourite(key)
    var added by remember { mutableStateOf(false) }

    // Состояние «В корзине» держится полторы секунды и возвращается обратно.
    LaunchedEffect(added) {
        if (added) {
            delay(1400)
            added = false
        }
    }

    Article({
        classes(S.card)
        if (fullWidth) style { property("width", "auto"); property("flex", "initial") }
    }) {
        Div({ classes(S.cardMedia) }) {
            Img(v.imageUrl, v.name) {
                classes(S.cardImg)
                attr("loading", "lazy")
            }
            Div({ classes(S.cardScrim) })

            Span({ classes(S.chip, S.chipOff) }) { Text("−${v.discountPercent}%") }
            Span({ if (v.bagsLeft <= 2) classes(S.chip, S.chipLast) else classes(S.chip, S.chipLeft) }) {
                Text(if (v.bagsLeft <= 2) "Последние ${v.bagsLeft}" else "Осталось ${v.bagsLeft}")
            }
            Span({ classes(S.chip, S.chipTime) }) {
                Icon(Ic.clock())
                Text(v.pickupTime)
            }
            Button({
                if (fav) classes(S.fav, S.favOn) else classes(S.fav)
                attr("aria-label", "В избранное")
                attr("aria-pressed", fav.toString())
                onClick { state.toggleFavourite(key) }
            }) { Icon(Ic.heart()) }
        }

        Div({ classes(S.cardBody) }) {
            H3({ classes(S.cardTitle) }) { Text(v.name) }

            Div({ classes(S.cardMeta) }) {
                Span({ classes(S.rating) }) {
                    Icon(Ic.star(), S.ratingStar)
                    Text(v.rating.toDouble().oneDecimal())
                }
                MetaDot()
                Span { Text(categoryName(v.category)) }
            }

            Div({ classes(S.cardMeta) }) { Text(v.address) }

            Div({ classes(S.cardFoot) }) {
                Span({ classes(S.price) }) {
                    Span({ classes(S.priceNow) }) { Text(v.price.tenge()) }
                    Span({ classes(S.priceOld) }) { Text(v.oldPrice.tenge()) }
                }
                // Оформить заказ можно только в приложении: оплата и резерв
                // бокса идут через него, а сайт — витрина.
                A(PLAY_URL, {
                    classes(S.btnTake)
                    attr("target", "_blank")
                    attr("rel", "noopener")
                    onClick {
                        state.cart++
                        added = true
                    }
                }) {
                    if (added) {
                        Icon(Ic.check(14))
                        Text("В приложении")
                    } else {
                        Text("Забрать")
                    }
                }
            }
        }
    }
}
