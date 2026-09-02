package com.sarqyt.web

import org.jetbrains.compose.web.css.*

/**
 * Стили отзывов: окно с отзывами заведения на витрине и форма оценки
 * на странице заказов.
 *
 * Отдельный лист, а не строчки в общем [S]: отзывы — самостоятельный
 * кусок интерфейса, который живёт сразу в двух местах сайта.
 */
object RS : StyleSheet() {

    private val fadeIn by keyframes {
        from { property("opacity", "0") }
        to { property("opacity", "1") }
    }

    private val sheetIn by keyframes {
        from {
            property("opacity", "0")
            property("transform", "translateY(16px) scale(.98)")
        }
        to {
            property("opacity", "1")
            property("transform", "translateY(0) scale(1)")
        }
    }

    // ── Окно с отзывами заведения ────────────────────────────

    val overlay by style {
        property("position", "fixed")
        property("inset", "0")
        property("z-index", "95")
        property("background", "rgba(4,12,9,.72)")
        property("backdrop-filter", "blur(6px)")
        property("-webkit-backdrop-filter", "blur(6px)")
        property("display", "flex")
        property("align-items", "center")
        property("justify-content", "center")
        property("padding", "20px")
        property("animation", "${fadeIn.name} .18s ${Tok.ease} both")
    }

    val sheet by style {
        property("width", "min(560px,100%)")
        property("max-height", "calc(100vh - 40px)")
        property("overflow-y", "auto")
        property("background", Tok.bgElev)
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "26px")
        property("padding", "24px")
        property("box-shadow", "0 40px 90px -40px rgba(0,0,0,.85)")
        property("animation", "${sheetIn.name} .22s ${Tok.ease} both")
    }

    val head by style {
        property("display", "flex")
        property("align-items", "flex-start")
        property("gap", "14px")
        property("margin-bottom", "6px")
    }

    val title by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "22px")
        property("font-weight", "900")
        property("letter-spacing", "-.02em")
        property("margin", "0")
    }

    val close by style {
        property("margin-left", "auto")
        property("flex", "none")
        property("width", "38px")
        property("height", "38px")
        property("border-radius", "50%")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.surface)
        property("color", Tok.textMuted)
        property("display", "inline-flex")
        property("align-items", "center")
        property("justify-content", "center")
        property("cursor", "pointer")
    }

    /** Крупная средняя оценка над списком. */
    val summary by style {
        property("display", "flex")
        property("align-items", "center")
        property("gap", "12px")
        property("margin", "14px 0 20px")
    }

    val summaryNum by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "38px")
        property("font-weight", "900")
        property("line-height", "1")
    }

    val summaryCap by style {
        property("font-size", "13px")
        property("color", Tok.textMuted)
        property("line-height", "1.5")
    }

    val list by style {
        property("display", "grid")
        property("gap", "12px")
    }

    val item by style {
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "18px")
        property("background", Tok.surface)
        property("padding", "14px 16px")
    }

    val itemHead by style {
        property("display", "flex")
        property("align-items", "center")
        property("gap", "10px")
    }

    val author by style {
        property("font-weight", "800")
        property("font-size", "14px")
    }

    val itemText by style {
        property("margin", "8px 0 0")
        property("font-size", "14px")
        property("line-height", "1.6")
        property("color", Tok.textMuted)
    }

    val itemMeta by style {
        property("margin", "8px 0 0")
        property("font-size", "12px")
        property("color", Tok.textDim)
    }

    val note by style {
        property("margin", "0")
        property("font-size", "14px")
        property("line-height", "1.6")
        property("color", Tok.textMuted)
    }

    // ── Звёзды ───────────────────────────────────────────────

    val stars by style {
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "2px")
        property("color", Tok.accent)
    }

    /** Непоставленный балл: та же звезда, но приглушённая. */
    val starOff by style { property("color", Tok.textDim) }

    /** Звёзды, по которым нажимают: крупнее и с курсором. */
    val starsInput by style {
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "8px")
    }

    val starBtn by style {
        property("border", "0")
        property("background", "transparent")
        property("padding", "2px")
        property("cursor", "pointer")
        property("color", Tok.textDim)
        property("display", "inline-flex")
        property("line-height", "0")
        property("transition", "transform .12s ${Tok.ease}, color .12s ${Tok.ease}")
    }

    val starBtnOn by style { property("color", Tok.accent) }

    // ── Форма отзыва на странице заказов ─────────────────────

    /** Кнопка «Оценить заведение» на карточке прошлого заказа. */
    val rateBtn by style {
        property("height", "40px")
        property("padding", "0 16px")
        property("border-radius", "12px")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.surface2)
        property("color", Tok.accent)
        property("font-size", "13px")
        property("font-weight", "800")
        property("cursor", "pointer")
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "8px")
    }

    val form by style {
        property("margin-top", "14px")
        property("padding-top", "14px")
        property("border-top", "1px solid ${Tok.line}")
        property("display", "grid")
        property("gap", "12px")
    }

    val formTitle by style {
        property("font-size", "14px")
        property("font-weight", "800")
    }

    val area by style {
        property("width", "100%")
        property("min-height", "90px")
        property("resize", "vertical")
        property("padding", "12px 14px")
        property("border-radius", "14px")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.surface)
        property("color", Tok.text)
        property("font-family", "inherit")
        property("font-size", "14px")
        property("line-height", "1.6")
    }

    val counter by style {
        property("font-size", "11px")
        property("color", Tok.textDim)
        property("text-align", "right")
    }

    val formActions by style {
        property("display", "flex")
        property("gap", "10px")
        property("align-items", "center")
    }

    val send by style {
        property("height", "44px")
        property("padding", "0 20px")
        property("border-radius", "13px")
        property("border", "1px solid transparent")
        property("background", "linear-gradient(120deg,${Tok.green500},${Tok.green400} 60%,${Tok.green300})")
        property("color", "#04140F")
        property("font-size", "14px")
        property("font-weight", "800")
        property("cursor", "pointer")
    }

    val cancel by style {
        property("height", "44px")
        property("padding", "0 16px")
        property("border-radius", "13px")
        property("border", "1px solid ${Tok.line}")
        property("background", "transparent")
        property("color", Tok.textMuted)
        property("font-size", "13px")
        property("font-weight", "700")
        property("cursor", "pointer")
    }

    // Составные правила: псевдоклассы задаются отдельно, как и в [S].
    init {
        selector(".$starBtn:hover") style { property("transform", "scale(1.14)") }
        selector(".$send:disabled") style {
            property("opacity", ".5")
            property("cursor", "not-allowed")
        }
        selector(".$rateBtn:hover") style { property("border-color", Tok.lineStrong) }
        selector(".$area:focus") style {
            property("outline", "none")
            property("border-color", Tok.accent)
        }
    }
}
