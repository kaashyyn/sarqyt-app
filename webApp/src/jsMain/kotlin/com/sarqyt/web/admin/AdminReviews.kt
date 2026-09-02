package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import com.sarqyt.web.partner.PS
import com.sarqyt.web.i18n.t
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

@Composable
fun AdminReviewsScreen(store: AdminStore) {
    Div {
        Div {
            H1({ classes(PS.h1) }) { Text(t("Модерация отзывов", "Пікірлерді басқару", "Review moderation")) }
            P({ classes(PS.sub) }) { Text(t("Жалобы показаны первыми", "Шағымдар алдымен көрсетіледі", "Reported reviews are shown first")) }
        }
    }
    store.reviews.forEach { review ->
        Div({ classes(PS.card); style { property("margin-bottom", "12px") } }) {
            Div({ classes(PS.row) }) {
                Span { Text("${review.authorName} · ${"★".repeat(review.rating)}") }
                Span { Text(t("Жалоб: ${review.reportCount}", "Шағым: ${review.reportCount}", "Reports: ${review.reportCount}")) }
            }
            if (review.text.isNotBlank()) P { Text(review.text) }
            if (review.merchantReply.isNotBlank()) P { Text(t("Ответ: ", "Жауап: ", "Reply: ") + review.merchantReply) }
            Button({ classes(PS.btn, if (review.hidden) PS.btnPrimary else PS.btnGhost); onClick { store.setReviewHidden(review, !review.hidden) } }) {
                Text(if (review.hidden) t("Опубликовать", "Жариялау", "Publish") else t("Скрыть", "Жасыру", "Hide"))
            }
        }
    }
}
