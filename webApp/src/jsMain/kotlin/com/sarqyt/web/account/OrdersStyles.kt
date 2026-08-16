package com.sarqyt.web.account

import com.sarqyt.web.Tok
import org.jetbrains.compose.web.css.*

/** Стили страницы заказов. */
object OS : StyleSheet() {

    val page by style {
        property("max-width", "900px")
        property("margin", "0 auto")
        property("padding", "clamp(20px,4vw,44px) clamp(16px,4vw,40px) 80px")
    }

    /** Итог по спасённому — две крупные цифры над списком. */
    val savings by style {
        property("display", "grid")
        property("grid-template-columns", "repeat(auto-fit,minmax(180px,1fr))")
        property("gap", "14px")
        property("padding", "20px 22px")
        property("margin-bottom", "30px")
        property("border-radius", "20px")
        property("background", "linear-gradient(150deg,rgba(16,185,129,.14),transparent)")
        property("border", "1px solid rgba(16,185,129,.24)")
    }

    val savingsNum by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "clamp(24px,3vw,32px)")
        property("font-weight", "900")
        property("letter-spacing", "-.02em")
        property("color", Tok.accent)
        property("font-variant-numeric", "tabular-nums")
    }

    val savingsCap by style {
        property("margin-top", "4px")
        property("font-size", "13px")
        property("color", Tok.textMuted)
    }

    val section by style {
        property("display", "flex")
        property("align-items", "center")
        property("gap", "10px")
        property("font-family", Tok.fontDisplay)
        property("font-size", "20px")
        property("font-weight", "800")
        property("margin", "28px 0 14px")
    }

    val sectionCount by style {
        property("min-width", "24px")
        property("height", "24px")
        property("padding", "0 8px")
        property("border-radius", "999px")
        property("background", "rgba(245,158,11,.18)")
        property("color", "#FCD34D")
        property("font-family", Tok.fontUi)
        property("font-size", "12.5px")
        property("font-weight", "800")
        property("display", "inline-flex")
        property("align-items", "center")
        property("justify-content", "center")
    }

    val list by style {
        property("display", "flex")
        property("flex-direction", "column")
        property("gap", "12px")
    }

    val card by style {
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "20px")
        property("background", Tok.surface)
        property("padding", "16px")
    }

    /** Закрытые заказы приглушены: они справочные, а не рабочие. */
    val cardPast by style { property("opacity", ".72") }

    val top by style {
        property("display", "flex")
        property("align-items", "flex-start")
        property("gap", "14px")
    }

    val thumb by style {
        property("width", "72px")
        property("height", "72px")
        property("flex", "none")
        property("border-radius", "13px")
        property("object-fit", "cover")
        property("background", Tok.surface2)
    }

    val name by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "17px")
        property("font-weight", "800")
    }

    val meta by style {
        property("margin-top", "4px")
        property("font-size", "13px")
        property("line-height", "1.5")
        property("color", Tok.textMuted)
    }

    val tag by style {
        property("flex", "none")
        property("font-size", "11.5px")
        property("font-weight", "800")
        property("border-radius", "999px")
        property("padding", "5px 11px")
        property("white-space", "nowrap")
    }

    val tagActive by style { property("background", "rgba(245,158,11,.18)"); property("color", "#FCD34D") }
    val tagDone by style { property("background", "rgba(52,211,153,.16)"); property("color", "#6EE7B7") }
    val tagDead by style { property("background", Tok.surface2); property("color", Tok.textDim) }

    val pickup by style {
        property("margin-top", "14px")
        property("display", "flex")
        property("align-items", "center")
        property("gap", "14px")
        property("flex-wrap", "wrap")
        property("padding", "14px 16px")
        property("border-radius", "14px")
        property("background", "linear-gradient(140deg,${Tok.green900},#0B3B2E)")
        property("border", "1px solid rgba(110,231,183,.22)")
    }

    val code by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "30px")
        property("font-weight", "900")
        property("letter-spacing", ".22em")
        property("color", "#EAFBF4")
        property("font-variant-numeric", "tabular-nums")
    }

    val codeCap by style {
        property("font-size", "12.5px")
        property("line-height", "1.45")
        property("color", "rgba(234,251,244,.7)")
    }

    val actions by style {
        property("display", "flex")
        property("gap", "8px")
        property("margin-top", "12px")
    }

    val smallBtn by style {
        property("height", "38px")
        property("padding", "0 14px")
        property("border-radius", "11px")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.surface2)
        property("color", Tok.textMuted)
        property("font-size", "13px")
        property("font-weight", "700")
        property("cursor", "pointer")
    }

    init {
        selector(".$smallBtn:hover") style { property("border-color", Tok.lineStrong) }

        media(mediaMaxWidth(560.px)) {
            selector(".$thumb") style { property("width", "56px"); property("height", "56px") }
            selector(".$code") style { property("font-size", "26px") }
        }
    }
}
