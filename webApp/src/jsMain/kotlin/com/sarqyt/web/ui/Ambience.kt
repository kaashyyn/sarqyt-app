package com.sarqyt.web.ui

import androidx.compose.runtime.Composable
import com.sarqyt.web.partner.PSS
import org.jetbrains.compose.web.dom.Div

/**
 * Живой фон: два пятна света и казахский орнамент.
 *
 * Один и тот же слой на витрине и на партнёрском сайте — это один
 * продукт, и переход между его половинами не должен выглядеть как
 * переход на чужой сайт. Чистая декорация: слой не ловит клики
 * и не читается скринридером.
 */
@Composable
fun Ambience() {
    Div({ classes(PSS.glow); attr("aria-hidden", "true") }) {
        Div({ classes(PSS.blob, PSS.blobA) })
        Div({ classes(PSS.blob, PSS.blobB) })
        Div({ classes(PSS.ornamentFade) }) {
            Div({ classes(PSS.ornament) })
        }
    }
}
