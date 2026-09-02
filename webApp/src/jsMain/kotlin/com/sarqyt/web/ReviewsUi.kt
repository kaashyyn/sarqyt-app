package com.sarqyt.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.model.Listing
import com.sarqyt.model.MerchantReviews
import com.sarqyt.model.REVIEW_RATINGS
import com.sarqyt.model.REVIEW_TEXT_MAX
import com.sarqyt.model.Review
import com.sarqyt.web.i18n.t
import org.jetbrains.compose.web.attributes.disabled
import org.jetbrains.compose.web.attributes.rows
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import org.jetbrains.compose.web.dom.TextArea

/**
 * Оценка звёздами.
 *
 * Один компонент и на показ, и на ввод: разница только в [onRate].
 * Держать две почти одинаковые полоски звёзд значило бы чинить
 * выравнивание дважды.
 */
@Composable
fun Stars(rating: Int, size: Int = 14, onRate: ((Int) -> Unit)? = null) {
    if (onRate == null) {
        Span({ classes(RS.stars) }) {
            REVIEW_RATINGS.forEach { star ->
                if (star <= rating) Icon(Ic.star(size)) else Icon(Ic.starOutline(size), RS.starOff)
            }
        }
    } else {
        Div({ classes(RS.starsInput) }) {
            REVIEW_RATINGS.forEach { star ->
                val on = star <= rating
                Button({
                    if (on) classes(RS.starBtn, RS.starBtnOn) else classes(RS.starBtn)
                    attr("type", "button")
                    attr("aria-label", t("Оценка $star из 5", "5-тен $star", "$star out of 5"))
                    onClick { onRate(star) }
                }) { if (on) Icon(Ic.star(size)) else Icon(Ic.starOutline(size)) }
            }
        }
    }
}

/**
 * Окно с отзывами заведения.
 *
 * Открывается с карточки на витрине: оценка в углу карточки — число без
 * объяснения, и человеку, который выбирает между двумя пекарнями,
 * нужен текст, а не цифра.
 */
@Composable
fun ReviewsDialog(state: AppState) {
    // Само окно вынесено в отдельный composable, как и диалоги аккаунта:
    // тело этой функции остаётся одной проверкой состояния.
    state.reviewsFor?.let { target -> VenueReviewsSheet(state, target) }
}

@Composable
private fun VenueReviewsSheet(state: AppState, target: Listing) {
    Div({
        classes(RS.overlay)
        // Клик мимо окна закрывает его — как и во всех остальных
        // диалогах сайта.
        onClick { state.closeReviews() }
    }) {
        Div({
            classes(RS.sheet)
            onClick { it.stopPropagation() }
        }) {
            Div({ classes(RS.head) }) {
                H2({ classes(RS.title) }) { Text(target.name) }
                Button({
                    classes(RS.close)
                    attr("aria-label", t("Закрыть", "Жабу", "Close"))
                    onClick { state.closeReviews() }
                }) { Icon(Ic.close()) }
            }

            val reviews = state.venueReviews

            when {
                state.venueReviewsLoading -> P({ classes(RS.note) }) {
                    Text(t("Загружаем отзывы…", "Пікірлер жүктелуде…", "Loading reviews…"))
                }

                reviews == null -> P({ classes(RS.note) }) {
                    Text(
                        t(
                            "Не удалось загрузить отзывы. Попробуйте ещё раз чуть позже.",
                            "Пікірлерді жүктеу мүмкін болмады. Сәл кейінірек қайталап көріңіз.",
                            "Could not load the reviews. Please try again a bit later.",
                        ),
                    )
                }

                else -> ReviewsBody(reviews)
            }
        }
    }
}

@Composable
private fun ReviewsBody(reviews: MerchantReviews) {
    if (reviews.count > 0) {
        Div({ classes(RS.summary) }) {
            Span({ classes(RS.summaryNum) }) { Text(reviews.rating.toDouble().oneDecimal()) }
            Div {
                Stars(reviews.rating.toInt(), size = 15)
                Div({ classes(RS.summaryCap) }) {
                    Text(
                        t(
                            "по ${reviews.count} отзывам покупателей",
                            "${reviews.count} сатып алушы пікірі бойынша",
                            "from ${reviews.count} customer reviews",
                        ),
                    )
                }
            }
        }
    }

    if (reviews.reviews.isEmpty()) {
        P({ classes(RS.note) }) {
            Text(
                t(
                    "Отзывов пока нет. Заберите здесь бокс — и станьте первым, кто расскажет о заведении.",
                    "Әзірге пікір жоқ. Осы жерден бокс алыңыз да, орын туралы бірінші болып айтыңыз.",
                    "No reviews yet. Take a box here and be the first to tell others about this place.",
                ),
            )
        }
    } else {
        Div({ classes(RS.list) }) {
            reviews.reviews.forEach { ReviewItem(it) }
        }
    }
}

@Composable
private fun ReviewItem(review: Review) {
    Div({ classes(RS.item) }) {
        Div({ classes(RS.itemHead) }) {
            Span({ classes(RS.author) }) { Text(review.authorName) }
            Stars(review.rating)
        }
        if (review.text.isNotBlank()) {
            P({ classes(RS.itemText) }) { Text(review.text) }
        }
        // Что человек забирал — контекст оценки: три звезды за круассан
        // и три звезды за бокс это разные сообщения заведению.
        if (review.listingTitle.isNotBlank()) {
            P({ classes(RS.itemMeta) }) { Text(review.listingTitle) }
        }
    }
}

/**
 * Форма отзыва на карточке прошлого заказа.
 *
 * Текст необязателен: поставить звёзды — секунда, а написать абзац
 * готов один из десяти. Требовать текст значит не получить и звёзд.
 */
@Composable
fun ReviewForm(
    sending: Boolean,
    onCancel: () -> Unit,
    onSubmit: (Int, String) -> Unit,
) {
    var rating by remember { mutableStateOf(0) }
    var text by remember { mutableStateOf("") }

    Div({ classes(RS.form) }) {
        Div({ classes(RS.formTitle) }) {
            Text(t("Как всё прошло?", "Бәрі қалай өтті?", "How did it go?"))
        }

        Stars(rating, size = 26, onRate = { rating = it })

        TextArea(text) {
            classes(RS.area)
            rows(3)
            attr(
                "placeholder",
                t(
                    "Что было в боксе, как встретили, придёте ли ещё — по желанию",
                    "Бокста не болды, қалай қарсы алды, тағы келесіз бе — қалауыңыз бойынша",
                    "What was in the box, how you were met, whether you'd come back — optional",
                ),
            )
            attr("maxlength", REVIEW_TEXT_MAX.toString())
            onInput { text = it.value }
        }

        Div({ classes(RS.counter) }) { Text("${text.length} / $REVIEW_TEXT_MAX") }

        Div({ classes(RS.formActions) }) {
            Button({
                classes(RS.send)
                attr("type", "button")
                // Без оценки отправлять нечего: отзыв — это прежде всего
                // балл, текст к нему прилагается.
                if (rating !in REVIEW_RATINGS || sending) disabled()
                onClick { onSubmit(rating, text) }
            }) {
                Text(
                    if (sending) {
                        t("Отправляем…", "Жіберілуде…", "Sending…")
                    } else {
                        t("Отправить отзыв", "Пікір жіберу", "Send review")
                    },
                )
            }
            Button({
                classes(RS.cancel)
                attr("type", "button")
                onClick { onCancel() }
            }) { Text(t("Отмена", "Болдырмау", "Cancel")) }
        }
    }
}
