package com.sarqyt.web

import org.jetbrains.compose.web.css.*

/**
 * Стили главной страницы — лендинга приложения.
 *
 * Своё здесь только то, чего нет у партнёрского лендинга ([com.sarqyt.web.partner.PSS]):
 * макет телефона, значки сторов и широкие плашки. Заголовки, секции,
 * карточки и вопросы берутся оттуда, чтобы обе половины сайта не
 * расходились в отступах.
 */
object LS : StyleSheet() {

    // ── Шапка ────────────────────────────────────────────────

    val nav by style {
        property("display", "flex")
        property("gap", "2px")
        property("margin-left", "18px")
    }

    // ── Первый экран ─────────────────────────────────────────

    val hero by style {
        property("max-width", "1280px")
        property("margin", "0 auto")
        property("padding", "clamp(28px,5vw,72px) clamp(16px,4vw,40px) 0")
        property("display", "grid")
        property("grid-template-columns", "minmax(0,1.1fr) minmax(0,.9fr)")
        property("gap", "clamp(32px,5vw,72px)")
        property("align-items", "center")
    }

    val heroText by style {
        property("min-width", "0")
    }

    val badges by style {
        property("display", "flex")
        property("flex-wrap", "wrap")
        property("gap", "12px")
        property("margin-top", "32px")
    }

    val badgeNote by style {
        property("margin-top", "14px")
        property("font-size", "13px")
        property("color", Tok.textDim)
    }

    // ── Значки сторов ────────────────────────────────────────

    val badge by style {
        property("position", "relative")
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "12px")
        property("min-width", "182px")
        property("height", "60px")
        property("padding", "0 20px 0 16px")
        property("border-radius", "16px")
        property("border", "1px solid ${Tok.lineStrong}")
        property("background", Tok.text)
        property("color", Tok.bg)
        property("text-decoration", "none")
        property("transition", "transform .18s ${Tok.ease},box-shadow .18s ${Tok.ease}")
    }

    /** Магазин, где приложения ещё нет: виден, но не нажимается. */
    val badgeSoon by style {
        property("background", Tok.surface)
        property("color", Tok.textMuted)
        property("border-color", Tok.line)
        property("cursor", "default")
    }

    val badgeText by style {
        property("display", "flex")
        property("flex-direction", "column")
        property("line-height", "1.1")
        property("font-family", Tok.fontDisplay)
        property("font-size", "19px")
        property("font-weight", "800")
        property("letter-spacing", "-.01em")
    }

    val badgeCaption by style {
        property("font-family", Tok.fontUi)
        property("font-size", "11px")
        property("font-weight", "600")
        property("letter-spacing", ".02em")
        property("opacity", ".75")
    }

    val soonChip by style {
        property("position", "absolute")
        property("top", "-9px")
        property("right", "-6px")
        property("padding", "3px 9px")
        property("border-radius", "999px")
        property("background", "linear-gradient(120deg,${Tok.green500},${Tok.green300})")
        property("color", "#04140F")
        property("font-size", "10.5px")
        property("font-weight", "800")
        property("letter-spacing", ".06em")
        property("text-transform", "uppercase")
    }

    // ── Телефон ──────────────────────────────────────────────

    private val marquee by keyframes {
        from { property("transform", "translateX(0)") }
        to { property("transform", "translateX(-50%)") }
    }

    private val toastLoop by keyframes {
        each(0.percent) { property("opacity", "0"); property("transform", "translateY(-14px) scale(.96)") }
        each(8.percent) { property("opacity", "1"); property("transform", "translateY(0) scale(1)") }
        each(70.percent) { property("opacity", "1"); property("transform", "translateY(0) scale(1)") }
        each(80.percent) { property("opacity", "0"); property("transform", "translateY(-8px) scale(.98)") }
        each(100.percent) { property("opacity", "0"); property("transform", "translateY(-8px) scale(.98)") }
    }

    private val floatY by keyframes {
        from { property("transform", "translateY(0)") }
        to { property("transform", "translateY(-10px)") }
    }

    val phoneWrap by style {
        property("display", "flex")
        property("justify-content", "center")
    }

    /** Сцена вокруг телефона: на ней висят уведомление и плашка скидки. */
    val phoneStage by style {
        property("position", "relative")
        property("width", "min(310px,100%)")
    }

    val phone by style {
        property("position", "relative")
        property("width", "100%")
        property("aspect-ratio", "9 / 19")
        property("border-radius", "46px")
        property("padding", "11px")
        property("background", "linear-gradient(160deg,#1c2a24,#0a1411)")
        property("box-shadow", "0 40px 90px -40px rgba(16,185,129,.55),0 0 0 1px rgba(255,255,255,.08) inset")
    }

    val screen by style {
        property("position", "relative")
        property("height", "100%")
        property("border-radius", "36px")
        property("overflow", "hidden")
        property("background", "#F6F8F7")
        property("color", "#12211B")
        property("font-family", Tok.fontUi)
        property("padding", "0 0 64px")
    }

    val statusBar by style {
        property("display", "flex")
        property("align-items", "center")
        property("justify-content", "space-between")
        property("height", "40px")
        property("padding", "0 22px 0 26px")
        property("font-size", "13px")
        property("font-weight", "700")
    }

    val island by style {
        property("width", "82px")
        property("height", "23px")
        property("border-radius", "999px")
        property("background", "#000")
    }

    val statusIcons by style {
        property("display", "inline-flex")
        property("color", "#12211B")
    }

    val appHead by style {
        property("display", "flex")
        property("align-items", "center")
        property("justify-content", "space-between")
        property("padding", "4px 16px 8px")
    }

    val appCity by style {
        property("display", "flex")
        property("align-items", "center")
        property("gap", "4px")
        property("font-size", "13.5px")
        property("font-weight", "800")
        property("color", "#0F6B4F")
    }

    val appCitySub by style {
        property("margin", "1px 0 0 17px")
        property("font-size", "10px")
        property("color", "#6B7C75")
    }

    val appCart by style {
        property("position", "relative")
        property("display", "inline-flex")
        property("color", "#0F6B4F")
    }

    val appCartBadge by style {
        property("position", "absolute")
        property("top", "-6px")
        property("right", "-7px")
        property("min-width", "14px")
        property("height", "14px")
        property("border-radius", "999px")
        property("background", "#E5484D")
        property("color", "#fff")
        property("font-size", "9px")
        property("font-weight", "800")
        property("display", "flex")
        property("align-items", "center")
        property("justify-content", "center")
    }

    val appSearch by style {
        property("display", "flex")
        property("align-items", "center")
        property("gap", "8px")
        property("margin", "2px 14px 4px")
        property("height", "34px")
        property("padding", "0 12px")
        property("border-radius", "12px")
        property("border", "1px solid #D5E3DC")
        property("background", "#fff")
        property("font-size", "11.5px")
        property("color", "#7D8C86")
    }

    val appRowHead by style {
        property("display", "flex")
        property("align-items", "baseline")
        property("justify-content", "space-between")
        property("padding", "12px 16px 8px")
        property("font-family", Tok.fontDisplay)
        property("font-size", "14.5px")
        property("font-weight", "800")
    }

    val appAll by style {
        property("font-family", Tok.fontUi)
        property("font-size", "10.5px")
        property("font-weight", "700")
        property("color", "#0F6B4F")
    }

    val rail by style {
        property("overflow", "hidden")
        property("padding-left", "14px")
    }

    val track by style {
        property("display", "flex")
        property("width", "max-content")
        property("animation", "${marquee.name} 22s linear infinite")
    }

    val trackReverse by style {
        property("animation-direction", "reverse")
        property("animation-duration", "26s")
    }

    /** Отступ между карточками — внутри слота, иначе сдвиг на −50% не замкнётся. */
    val cardSlot by style {
        property("padding-right", "10px")
    }

    val card by style {
        property("width", "176px")
        property("border-radius", "16px")
        property("overflow", "hidden")
        property("background", "#fff")
        property("box-shadow", "0 6px 18px -12px rgba(15,60,45,.35)")
        property("border", "1px solid #E6EEEA")
    }

    val cardPhoto by style {
        property("position", "relative")
        property("height", "92px")
    }

    val cardImg by style {
        property("display", "block")
        property("width", "100%")
        property("height", "100%")
        property("object-fit", "cover")
    }

    val leftBadge by style {
        property("position", "absolute")
        property("top", "7px")
        property("left", "7px")
        property("padding", "3px 7px")
        property("border-radius", "999px")
        property("background", "#FFF3B0")
        property("color", "#5C4A00")
        property("font-size", "8.5px")
        property("font-weight", "800")
    }

    val heart by style {
        property("position", "absolute")
        property("top", "6px")
        property("right", "6px")
        property("width", "22px")
        property("height", "22px")
        property("border-radius", "50%")
        property("background", "rgba(255,255,255,.85)")
        property("color", "#12211B")
        property("display", "flex")
        property("align-items", "center")
        property("justify-content", "center")
    }

    val venueTag by style {
        property("position", "absolute")
        property("left", "7px")
        property("right", "7px")
        property("bottom", "6px")
        property("display", "flex")
        property("align-items", "center")
        property("gap", "6px")
        property("color", "#fff")
        property("font-size", "10px")
        property("font-weight", "800")
        property("text-shadow", "0 1px 6px rgba(0,0,0,.6)")
        property("white-space", "nowrap")
    }

    val venueLogo by style {
        property("flex", "none")
        property("width", "20px")
        property("height", "20px")
        property("border-radius", "50%")
        property("background", "#fff")
        property("object-fit", "contain")
        property("box-shadow", "0 1px 4px rgba(0,0,0,.3)")
    }

    val venueLetter by style {
        property("display", "flex")
        property("align-items", "center")
        property("justify-content", "center")
        property("color", "#0F6B4F")
        property("font-size", "10px")
        property("text-shadow", "none")
    }

    val cardBody by style {
        property("padding", "8px 10px 9px")
    }

    val cardTitle by style {
        property("font-size", "11px")
        property("font-weight", "700")
        property("white-space", "nowrap")
        property("overflow", "hidden")
        property("text-overflow", "ellipsis")
    }

    val cardMeta by style {
        property("margin-top", "2px")
        property("font-size", "9.5px")
        property("color", "#6B7C75")
    }

    val cardFoot by style {
        property("display", "flex")
        property("align-items", "baseline")
        property("justify-content", "space-between")
        property("margin-top", "6px")
        property("padding-top", "6px")
        property("border-top", "1px solid #EEF3F0")
    }

    val cardPrice by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "12.5px")
        property("font-weight", "900")
        property("color", "#0F6B4F")
        property("white-space", "nowrap")
    }

    val cardOld by style {
        property("margin-right", "5px")
        property("font-family", Tok.fontUi)
        property("font-size", "8.5px")
        property("font-weight", "500")
        property("color", "#9AA8A2")
        property("text-decoration", "line-through")
    }

    val tabBar by style {
        property("position", "absolute")
        property("left", "0")
        property("right", "0")
        property("bottom", "0")
        property("height", "60px")
        property("padding", "6px 10px 14px")
        property("display", "flex")
        property("justify-content", "space-around")
        property("background", "rgba(255,255,255,.96)")
        property("border-top", "1px solid #E6EEEA")
    }

    val tab by style {
        property("display", "flex")
        property("flex-direction", "column")
        property("align-items", "center")
        property("gap", "2px")
        property("font-size", "9px")
        property("font-weight", "700")
        property("color", "#7D8C86")
    }

    val tabOn by style {
        property("color", "#0F6B4F")
    }

    val toast by style {
        property("position", "absolute")
        property("top", "92px")
        property("left", "-54px")
        property("right", "22px")
        property("display", "flex")
        property("align-items", "center")
        property("gap", "10px")
        property("padding", "10px 12px")
        property("border-radius", "18px")
        property("background", "rgba(255,255,255,.9)")
        property("backdrop-filter", "blur(14px)")
        property("-webkit-backdrop-filter", "blur(14px)")
        property("color", "#12211B")
        property("box-shadow", "0 18px 40px -18px rgba(0,0,0,.55)")
        property("animation", "${toastLoop.name} 6s ${Tok.ease} infinite")
        property("animation-delay", "1.2s")
        property("opacity", "0")
    }

    val toastLogo by style {
        property("flex", "none")
        property("width", "34px")
        property("height", "34px")
        property("border-radius", "10px")
        property("background", "#fff")
        property("object-fit", "contain")
        property("border", "1px solid #E6EEEA")
    }

    val toastTitle by style {
        property("font-size", "12.5px")
        property("font-weight", "800")
    }

    val toastText by style {
        property("margin-top", "1px")
        property("font-size", "11px")
        property("color", "#5B6B65")
    }

    val saveChip by style {
        property("position", "absolute")
        property("right", "-44px")
        property("bottom", "30px")
        property("display", "flex")
        property("flex-direction", "column")
        property("padding", "12px 16px")
        property("border-radius", "18px")
        property("background", "linear-gradient(135deg,${Tok.green500},${Tok.green300})")
        property("color", "#04140F")
        property("font-size", "11px")
        property("font-weight", "700")
        property("box-shadow", "0 18px 36px -16px rgba(16,185,129,.9)")
        property("animation", "${floatY.name} 3.2s ease-in-out infinite alternate")
    }

    val saveChipNum by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "24px")
        property("font-weight", "900")
        property("line-height", "1")
    }

    // ── Широкие плашки: бизнес и скачивание ──────────────────

    val band by style {
        property("display", "grid")
        property("grid-template-columns", "minmax(0,1fr) auto")
        property("gap", "clamp(20px,3vw,40px)")
        property("align-items", "center")
        property("padding", "clamp(26px,4vw,52px)")
        property("border-radius", "32px")
        property("border", "1px solid rgba(16,185,129,.26)")
        property("background", "linear-gradient(135deg,rgba(16,185,129,.18),rgba(16,185,129,.03) 70%)")
    }

    val bandActions by style {
        property("display", "flex")
        property("flex-wrap", "wrap")
        property("gap", "12px")
    }

    val bandLink by style {
        property("flex", "none")
        property("padding", "0 30px")
        property("text-decoration", "none")
    }

    val footerSpace by style {
        property("height", "clamp(56px,8vw,110px)")
    }

    init {
        selector(".$rail:hover .$track") style { property("animation-play-state", "paused") }

        selector(".$badge:not(.$badgeSoon):hover") style {
            property("transform", "translateY(-2px)")
            property("box-shadow", "0 14px 30px -16px rgba(16,185,129,.8)")
        }

        media(mediaMaxWidth(980.px)) {
            selector(".$hero") style {
                property("grid-template-columns", "minmax(0,1fr)")
            }
            selector(".$nav") style { property("display", "none") }
            selector(".$band") style { property("grid-template-columns", "minmax(0,1fr)") }
        }

        media(mediaMaxWidth(620.px)) {
            selector(".$badge") style {
                property("flex", "1 1 160px")
                property("min-width", "0")
            }
            selector(".$phoneStage") style { property("width", "min(290px,100%)") }
            selector(".$toast") style { property("left", "-8px"); property("right", "-8px") }
            selector(".$saveChip") style { property("right", "-6px") }
        }
    }
}
