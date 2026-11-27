package com.sarqyt.web.partner

import androidx.compose.runtime.Composable
import com.sarqyt.model.REVIEW_RATINGS
import com.sarqyt.model.Review
import com.sarqyt.web.i18n.count
import com.sarqyt.web.i18n.t
import com.sarqyt.web.oneDecimal
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * Что о заведении говорят покупатели.
 *
 * Оценку заведение видит и на витрине — цифрой. Но цифра не говорит,
 * за что она: «4.2» одинаково значит и «долго ждали», и «бокс оказался
 * пустым». Разобраться можно только по тексту, поэтому кабинету нужен
 * не рейтинг, а сами отзывы.
 *
 * Отвечать отсюда нельзя: переписки между заведением и покупателем у нас
 * нет, и рисовать кнопку «ответить» значит обещать несуществующее.
 */
@Composable
fun ReviewsScreen(store: PartnerStore) {
    val data = store.reviews

    Section {
        H1({ classes(PS.h1) }) { Text(t("Отзывы", "Пікірлер", "Reviews")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Оценку ставит только тот, кто забрал бокс.",
                    "Бағаны тек бокс алған адам қояды.",
                    "Only guests who collected a box can rate you.",
                ),
            )
        }

        store.reviewsError?.let { message ->
            PartnerLoadError(message, store.loading) { store.refresh() }
            return@Section
        }
        when {
            data == null -> Div({ classes(PS.sectionGap) }) {
                Div({ classes(PS.emptyState) }) {
                    Text(t("Загружаем отзывы…", "Пікірлер жүктелуде…", "Loading reviews…"))
                }
            }

            data.count == 0 -> Div({ classes(PS.sectionGap) }) {
                Div({ classes(PS.emptyState) }) {
                    Text(
                        t(
                            "Отзывов пока нет. Они появятся, когда гости начнут забирать боксы.",
                            "Әзірге пікір жоқ. Қонақтар бокс ала бастағанда пайда болады.",
                            "No reviews yet. They appear once guests start collecting boxes.",
                        ),
                    )
                }
            }

            else -> {
                Div({ classes(PS.sectionGap, PS.stats) }) {
                    Div({ classes(PS.card, PS.cardTight) }) {
                        Div({ classes(PS.statNum) }) { Text(data.rating.toDouble().oneDecimal()) }
                        Div({ classes(PS.statLabel) }) {
                            Text(t("средняя оценка", "орташа баға", "average rating"))
                        }
                    }
                    Div({ classes(PS.card, PS.cardTight) }) {
                        Div({ classes(PS.statNum) }) { Text(data.count.toString()) }
                        Div({ classes(PS.statLabel) }) {
                            Text(
                                count(data.count, "отзыв", "отзыва", "отзывов", "пікір", "review", "reviews"),
                            )
                        }
                    }
                }

                Div({ classes(PS.sectionGap) }) {
                    data.reviews.forEach { review -> ReviewRow(review) }
                }
            }
        }
    }
}

@Composable
private fun ReviewRow(review: Review) {
    Div({ classes(PS.card, PS.reviewCard) }) {
        Div({ classes(PS.reviewHead) }) {
            Span({ classes(PS.reviewAuthor) }) { Text(review.authorName) }
            Span({ classes(PS.reviewStars) }) {
                Text(REVIEW_RATINGS.joinToString("") { if (it <= review.rating) "★" else "☆" })
            }
        }
        if (review.text.isNotBlank()) {
            P({ classes(PS.reviewText) }) { Text(review.text) }
        }
        // Что человек забирал: три звезды за круассан и три звезды
        // за бокс — разные сообщения заведению.
        if (review.listingTitle.isNotBlank()) {
            P({ classes(PS.reviewMeta) }) { Text(review.listingTitle) }
        }
    }
}
