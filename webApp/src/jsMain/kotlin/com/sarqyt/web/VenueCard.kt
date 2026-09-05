package com.sarqyt.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.model.Listing
import com.sarqyt.model.ListingKind
import com.sarqyt.web.i18n.cityTitle
import com.sarqyt.web.i18n.t
import com.sarqyt.web.i18n.title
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
fun VenueCard(
    v: Listing,
    state: AppState,
    fullWidth: Boolean = false,
    /**
     * Карточка из другого города — в выдаче поиска. Класть такое в корзину
     * нельзя: бокс забирают самовывозом, и человек, оформивший его из
     * Алматы, поедет за ним в Астану. Вместо кнопки «Забрать» предлагаем
     * переключить город.
     */
    elsewhere: Boolean = false,
) {
    val key = v.id.toString()
    val fav = state.isFavourite(key)
    Article({
        classes(S.card)
        if (fullWidth) style { property("width", "auto"); property("flex", "initial") }
    }) {
        Div({ classes(S.cardMedia) }) {
            // Заведение может опубликовать бокс без фотографии, и до сих пор
            // карточка показывала сломанную картинку с названием поверх неё:
            // браузер рисует alt, когда src пустой или не загрузился.
            // Заглушка честнее — видно, что фото нет, а не что сайт сломан.
            var broken by remember(v.imageUrl) { mutableStateOf(v.imageUrl.isBlank()) }

            if (broken) {
                Div({ classes(S.cardNoPhoto) }) {
                    Icon(Ic.noPhoto(30))
                    Span { Text(t("Фото нет", "Фото жоқ", "No photo")) }
                }
            } else {
                Img(v.imageUrl, v.name) {
                    classes(S.cardImg)
                    attr("loading", "lazy")
                    // Битая ссылка ведёт себя как отсутствующая: партнёр мог
                    // вставить адрес, который через месяц перестал открываться.
                    ref { el ->
                        el.addEventListener("error", { broken = true })
                        onDispose { }
                    }
                }
            }
            Div({ classes(S.cardScrim) })

            Span({ classes(S.chip, S.chipOff) }) { Text("−${v.discountPercent}%") }
            Span({ if (v.bagsLeft <= 2) classes(S.chip, S.chipLast) else classes(S.chip, S.chipLeft) }) {
                Text(
                    if (v.bagsLeft <= 2) {
                        t("Последние ${v.bagsLeft}", "Соңғы ${v.bagsLeft}", "Last ${v.bagsLeft}")
                    } else {
                        t("Осталось ${v.bagsLeft}", "${v.bagsLeft} қалды", "${v.bagsLeft} left")
                    },
                )
            }
            Span({ classes(S.chip, S.chipTime) }) {
                Icon(Ic.clock())
                Text(v.pickupTime)
            }
            Button({
                if (fav) classes(S.fav, S.favOn) else classes(S.fav)
                attr("aria-label", t("В избранное", "Таңдаулыға", "Add to favourites"))
                attr("aria-pressed", fav.toString())
                onClick { state.toggleFavourite(key) }
            }) { Icon(Ic.heart()) }
        }

        Div({ classes(S.cardBody) }) {
            H3({ classes(S.cardTitle) }) { Text(v.headline) }

            Div({ classes(S.cardMeta) }) {
                // Оценка кликабельна: цифра без текста ничего не говорит,
                // а человек, выбирающий между двумя пекарнями, хочет
                // прочитать, за что её поставили.
                Button({
                    classes(S.rating, S.ratingBtn)
                    attr("type", "button")
                    attr(
                        "aria-label",
                        if (v.reviewCount > 0) {
                            t(
                                "Отзывы: ${v.reviewCount}",
                                "Пікірлер: ${v.reviewCount}",
                                "Reviews: ${v.reviewCount}",
                            )
                        } else {
                            t("Отзывы", "Пікірлер", "Reviews")
                        },
                    )
                    onClick { state.openReviews(v) }
                }) {
                    Icon(Ic.star(), S.ratingStar)
                    // Без единого отзыва цифры нет вовсе. В базе у нового
                    // заведения стоит 4.8 — это заводская настройка, а не
                    // оценка покупателей, и показывать её значило бы
                    // рисовать рейтинг, которого никто не ставил.
                    if (v.reviewCount > 0) {
                        Text(v.rating.toDouble().oneDecimal())
                        Span({ classes(S.ratingCount) }) { Text("(${v.reviewCount})") }
                    } else {
                        Text(t("Нет отзывов", "Пікір жоқ", "No reviews"))
                    }
                }
                MetaDot()
                Span { Text(v.category.title()) }
            }

            Div({ classes(S.cardMeta) }) {
                if (elsewhere) {
                    Text(cityName(v.city))
                    MetaDot()
                }
                // У позиции заголовок занят её названием — заведение
                // переезжает в строку адреса, иначе его негде увидеть.
                if (v.kind == ListingKind.ITEM) {
                    Text(v.name)
                    MetaDot()
                }
                Text(v.address)
            }

            Div({ classes(S.cardFoot) }) {
                Span({ classes(S.price) }) {
                    Span({ classes(S.priceNow) }) { Text(v.price.tenge()) }
                    Span({ classes(S.priceOld) }) { Text(v.oldPrice.tenge()) }
                }
                // Раньше кнопка вела в Google Play: заказать с сайта было
                // нельзя, и «Забрать» означало «скачайте приложение».
                // Теперь бокс кладётся в корзину и оплачивается здесь же.
                val inCart = state.cart.qtyOf(v.id)

                when {
                    // Название города со стрелкой, без предлога: «в Астана»
                    // и «в Қарағанды» правильно не просклонять, а выдумывать
                    // формы под каждый город — не наша задача.
                    elsewhere -> Button({
                        classes(S.btnTake)
                        attr("aria-label", t("Переключиться на город ${cityName(v.city)}", "${cityName(v.city)} қаласына ауысу", "Switch to ${cityName(v.city)}"))
                        onClick { state.selectCity(v.city) }
                    }) {
                        Text(cityName(v.city))
                        Icon(Ic.arrowRight(14))
                    }

                    v.soldOut -> Button({ classes(S.btnTake); attr("disabled", "") }) { Text(t("Разобрали", "Бітті", "Sold out")) }

                    // Бокс уже в корзине — вместо кнопки счётчик: добавить
                    // ещё и убрать лишнее можно не уходя с витрины.
                    inCart > 0 -> Div({ classes(S.stepper) }) {
                        Button({
                            classes(S.stepBtn)
                            attr("aria-label", t("Убрать один", "Біреуін алып тастау", "Remove one"))
                            onClick { state.cart.setQty(v.id, inCart - 1) }
                        }) { Text("−") }

                        Span({ classes(S.stepNum) }) { Text(inCart.toString()) }

                        Button({
                            classes(S.stepBtn)
                            attr("aria-label", t("Добавить ещё", "Тағы қосу", "Add one more"))
                            if (inCart >= v.bagsLeft) attr("disabled", "")
                            onClick { state.cart.add(v) }
                        }) { Text("+") }
                    }

                    else -> Button({
                        classes(S.btnTake)
                        onClick { state.cart.add(v) }
                    }) { Text(t("Забрать", "Алу", "Take it")) }
                }
            }
        }
    }
}

/** Человеческое имя города по идентификатору из каталога. */
private fun cityName(id: String): String = cityTitle(id)
