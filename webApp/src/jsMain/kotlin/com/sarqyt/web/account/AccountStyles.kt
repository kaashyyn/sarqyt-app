package com.sarqyt.web.account

import com.sarqyt.web.Tok
import org.jetbrains.compose.web.css.*

/** Стили аккаунта покупателя: кнопка в шапке, меню, диалоги. */
object ACS : StyleSheet() {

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

    // ── Кнопка и меню в шапке ────────────────────────────────

    val wrap by style { property("position", "relative"); property("flex", "none") }

    /** Кружок с инициалом вместо фотографии: аватарки мы не собираем. */
    val avatar by style {
        property("width", "40px")
        property("height", "40px")
        property("border-radius", "50%")
        property("border", "1px solid ${Tok.line}")
        property("background", "linear-gradient(140deg,${Tok.green500},${Tok.green600})")
        property("color", "#04140F")
        property("font-family", Tok.fontDisplay)
        property("font-size", "16px")
        property("font-weight", "900")
        property("display", "inline-flex")
        selector("img") style {
            property("width", "100%")
            property("height", "100%")
            property("object-fit", "cover")
            property("border-radius", "50%")
        }
        property("align-items", "center")
        property("justify-content", "center")
        property("cursor", "pointer")
        property("transition", "transform .16s ${Tok.ease}")
    }

    val menu by style {
        property("position", "absolute")
        property("top", "calc(100% + 10px)")
        property("right", "0")
        /*
         * Выше строки поиска.
         *
         * На телефоне шапка складывается в две строки, и меню аккаунта
         * раскрывалось прямо на поле поиска — но пряталось под ним:
         * с z-index 60 оно проигрывало соседям по шапке, и от списка
         * было видно половину первой строки. У меню города и языка
         * здесь стоит 70 — они по этой же причине и не ломались.
         */
        property("z-index", "70")
        // Шире экрана меню быть не может: на 390px оно вылезало левым
        // краем за границу окна вместе с именем и телефоном.
        property("width", "260px")
        property("max-width", "calc(100vw - 24px)")
        property("background", Tok.bgElev)
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "18px")
        property("padding", "8px")
        property("box-shadow", Tok.shadow)
        property("animation", "${sheetIn.name} .16s ${Tok.ease} both")
    }

    val menuHead by style {
        property("padding", "12px 12px 14px")
        property("border-bottom", "1px solid ${Tok.line}")
        property("margin-bottom", "6px")
    }

    val menuName by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "17px")
        property("font-weight", "800")
        property("white-space", "nowrap")
        property("overflow", "hidden")
        property("text-overflow", "ellipsis")
    }

    val menuPhone by style {
        property("margin-top", "3px")
        property("font-size", "13px")
        property("color", Tok.textMuted)
    }

    /** Накопленная экономия — единственная цифра, ради которой сюда заходят. */
    val savings by style {
        property("margin-top", "12px")
        property("padding", "10px 12px")
        property("border-radius", "12px")
        property("background", Tok.surface2)
        property("font-size", "12.5px")
        property("line-height", "1.5")
        property("color", Tok.textMuted)
    }

    val savingsNum by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "18px")
        property("font-weight", "900")
        property("color", Tok.accent)
    }

    val item by style {
        property("width", "100%")
        property("display", "flex")
        property("align-items", "center")
        property("gap", "11px")
        property("padding", "12px")
        property("border-radius", "12px")
        property("font-size", "14.5px")
        property("font-weight", "600")
        property("text-align", "left")
        property("cursor", "pointer")
        property("color", Tok.text)
    }

    val itemDanger by style { property("color", "#FCA5A5") }

    val itemCount by style {
        property("margin-left", "auto")
        property("min-width", "22px")
        property("height", "22px")
        property("padding", "0 7px")
        property("border-radius", "999px")
        property("background", Tok.surface2)
        property("color", Tok.textMuted)
        property("font-size", "12px")
        property("font-weight", "800")
        property("display", "inline-flex")
        property("align-items", "center")
        property("justify-content", "center")
    }

    // ── Диалоги ──────────────────────────────────────────────

    val overlay by style {
        property("position", "fixed")
        property("inset", "0")
        property("z-index", "90")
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
        property("width", "min(460px,100%)")
        property("max-height", "calc(100vh - 40px)")
        property("overflow-y", "auto")
        property("background", Tok.bgElev)
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "26px")
        property("padding", "26px")
        property("box-shadow", "0 40px 90px -40px rgba(0,0,0,.85)")
        property("animation", "${sheetIn.name} .22s ${Tok.ease} both")
    }

    val sheetWide by style { property("width", "min(620px,100%)") }

    val sheetHead by style {
        property("display", "flex")
        property("align-items", "flex-start")
        property("gap", "14px")
        property("margin-bottom", "18px")
    }

    val title by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "24px")
        property("font-weight", "900")
        property("letter-spacing", "-.02em")
        property("margin", "0")
    }

    val sub by style {
        property("margin", "8px 0 0")
        property("font-size", "14px")
        property("line-height", "1.6")
        property("color", Tok.textMuted)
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

    val form by style {
        property("display", "grid")
        property("gap", "12px")
        property("margin-top", "20px")
    }

    val btn by style {
        property("width", "100%")
        property("height", "56px")
        property("border-radius", "16px")
        property("border", "1px solid transparent")
        property("background", "linear-gradient(120deg,${Tok.green500},${Tok.green400} 60%,${Tok.green300})")
        property("color", "#04140F")
        property("font-size", "15px")
        property("font-weight", "800")
        property("cursor", "pointer")
        property("display", "inline-flex")
        property("align-items", "center")
        property("justify-content", "center")
        property("gap", "9px")
        property("margin-top", "20px")
        property("box-shadow", "0 16px 34px -18px rgba(16,185,129,.9)")
    }

    val btnQuiet by style {
        property("background", "transparent")
        property("border-color", Tok.line)
        property("color", Tok.textMuted)
        property("box-shadow", "none")
        property("height", "48px")
        property("margin-top", "10px")
    }

    val alert by style {
        property("margin-top", "14px")
        property("border-radius", "14px")
        property("padding", "12px 15px")
        property("font-size", "13.5px")
        property("line-height", "1.5")
        property("background", "rgba(248,113,113,.14)")
        property("color", "#FECACA")
        property("border", "1px solid rgba(248,113,113,.25)")
    }

    val note by style {
        property("margin-top", "14px")
        property("text-align", "center")
        property("font-size", "13.5px")
        property("color", Tok.textMuted)
    }

    val textLink by style {
        property("color", Tok.accent)
        property("font-weight", "700")
        property("cursor", "pointer")
    }

    /**
     * Ссылка внутри мелкого правового текста. Без своего цвета и
     * подчёркивания она сливается с приглушённым текстом, и согласие
     * снова становится нечитаемым — а именно это и чинилось.
     */
    val legalLink by style {
        property("color", Tok.green400)
        property("text-decoration", "underline")
        property("text-underline-offset", "2px")
    }

    val legal by style {
        property("margin", "18px 0 0")
        property("font-size", "12px")
        property("line-height", "1.55")
        property("color", Tok.textDim)
        property("text-align", "center")
    }

    // ── Список заказов ───────────────────────────────────────

    val orderList by style {
        property("display", "flex")
        property("flex-direction", "column")
        property("gap", "10px")
    }

    val order by style {
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "18px")
        property("padding", "16px")
        property("background", Tok.surface)
    }

    val orderTop by style {
        property("display", "flex")
        property("align-items", "flex-start")
        property("gap", "12px")
    }

    val orderName by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "16.5px")
        property("font-weight", "800")
    }

    val orderMeta by style {
        property("margin-top", "4px")
        property("font-size", "13px")
        property("color", Tok.textMuted)
        property("line-height", "1.5")
    }

    val tag by style {
        property("flex", "none")
        property("margin-left", "auto")
        property("font-size", "11.5px")
        property("font-weight", "800")
        property("border-radius", "999px")
        property("padding", "5px 11px")
        property("white-space", "nowrap")
    }

    val tagActive by style { property("background", "rgba(245,158,11,.18)"); property("color", "#FCD34D") }
    val tagDone by style { property("background", "rgba(52,211,153,.16)"); property("color", "#6EE7B7") }
    val tagDead by style { property("background", Tok.surface2); property("color", Tok.textDim) }

    /**
     * Код выдачи. Крупно и с разрядкой: его называют или показывают
     * кассиру с расстояния вытянутой руки.
     */
    val pickup by style {
        property("margin-top", "14px")
        property("display", "flex")
        property("align-items", "center")
        property("gap", "14px")
        property("padding", "14px 16px")
        property("border-radius", "14px")
        property("background", "linear-gradient(140deg,${Tok.green900},#0B3B2E)")
        property("border", "1px solid rgba(110,231,183,.22)")
    }

    val pickupCode by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "30px")
        property("font-weight", "900")
        property("letter-spacing", ".22em")
        property("color", "#EAFBF4")
        property("font-variant-numeric", "tabular-nums")
    }

    val pickupCap by style {
        property("font-size", "12.5px")
        property("line-height", "1.45")
        property("color", "rgba(234,251,244,.7)")
    }

    val orderActions by style {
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

    val emptyState by style {
        property("padding", "40px 20px")
        property("text-align", "center")
        property("color", Tok.textMuted)
        property("font-size", "14px")
        property("border", "1px dashed ${Tok.lineStrong}")
        property("border-radius", "18px")
    }

    val toast by style {
        property("position", "fixed")
        property("left", "50%")
        property("bottom", "26px")
        property("transform", "translateX(-50%)")
        property("z-index", "95")
        property("max-width", "min(520px,calc(100vw - 32px))")
        property("background", "#0B1F18")
        property("color", "#EAFBF4")
        property("border", "1px solid rgba(110,231,183,.28)")
        property("border-radius", "14px")
        property("padding", "13px 18px")
        property("font-size", "14px")
        property("font-weight", "600")
        property("box-shadow", "0 20px 44px -20px rgba(0,0,0,.8)")
    }

    init {
        selector(".$avatar:hover") style { property("transform", "scale(1.05)") }
        selector(".$item:hover") style { property("background", Tok.surface2) }
        selector(".$close:hover") style { property("border-color", Tok.lineStrong) }
        selector(".$smallBtn:hover") style { property("border-color", Tok.lineStrong) }
        selector(".$btn:hover") style { property("filter", "brightness(1.06)") }
        selector(".$btn:disabled") style { property("opacity", ".45"); property("cursor", "not-allowed") }

        media(mediaMaxWidth(560.px)) {
            selector(".$sheet") style { property("padding", "20px 18px"); property("border-radius", "22px") }
            selector(".$menu") style { property("width", "calc(100vw - 32px)"); property("right", "-8px") }
        }
    }
}
