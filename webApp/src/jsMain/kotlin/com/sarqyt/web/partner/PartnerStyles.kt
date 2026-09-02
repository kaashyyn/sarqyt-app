package com.sarqyt.web.partner

import com.sarqyt.web.Tok
import org.jetbrains.compose.web.css.*

/**
 * Стили кабинета партнёра. Отдельный стайлшит поверх тех же CSS-переменных,
 * что и витрина (Tok), — тема переключается тем же атрибутом data-theme.
 *
 * Кабинетом пользуются с телефона за прилавком, часто одной рукой и второпях,
 * поэтому цели крупнее, чем на витрине: минимум 48px по высоте, крупные цифры,
 * ключевое действие — всегда первым экраном.
 */
object PS : StyleSheet() {

    val page by style {
        property("min-height", "100vh")
        property("background", Tok.bg)
        property("color", Tok.text)
    }

    val shell by style {
        property("max-width", "1080px")
        property("margin", "0 auto")
        property("padding", "0 clamp(16px,4vw,32px) 64px")
    }

    // ── Шапка ────────────────────────────────────────────────

    val bar by style {
        property("position", "sticky")
        property("top", "0")
        property("z-index", "40")
        property("background", Tok.headerBg)
        property("backdrop-filter", "blur(18px) saturate(160%)")
        property("-webkit-backdrop-filter", "blur(18px) saturate(160%)")
        property("border-bottom", "1px solid ${Tok.line}")
    }

    val barIn by style {
        property("max-width", "1080px")
        property("margin", "0 auto")
        property("padding", "0 clamp(16px,4vw,32px)")
        property("height", "68px")
        property("display", "flex")
        property("align-items", "center")
        property("gap", "14px")
    }

    val badge by style {
        property("font-size", "10.5px")
        property("font-weight", "800")
        property("letter-spacing", ".1em")
        property("text-transform", "uppercase")
        property("color", Tok.accent)
        property("background", Tok.surface2)
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "999px")
        property("padding", "5px 11px")
        property("white-space", "nowrap")
    }

    /** Блок с названием заведения ужимается первым — он длиннее всех в шапке. */
    val merchantBlock by style {
        property("min-width", "0")
        property("text-align", "right")
    }

    val merchantName by style {
        property("font-family", Tok.fontDisplay)
        property("font-weight", "800")
        property("font-size", "16px")
        property("line-height", "1.15")
        property("white-space", "nowrap")
        property("overflow", "hidden")
        property("text-overflow", "ellipsis")
    }

    val merchantSub by style {
        property("font-size", "12px")
        property("color", Tok.textMuted)
        property("white-space", "nowrap")
        property("overflow", "hidden")
        property("text-overflow", "ellipsis")
    }

    val spacer by style { property("flex", "1") }

    // ── Навигация ────────────────────────────────────────────

    /**
     * Кнопки под формой. При правке их две — «Сохранить» и «Отмена», —
     * и на телефоне они переносятся, а не сжимаются в нечитаемые.
     */
    val formActions by style {
        property("display", "flex")
        property("flex-wrap", "wrap")
        property("gap", "10px")
        property("margin-top", "18px")
    }

    /** Строка, которую сейчас правят: видно, какая из десяти открыта в форме. */
    val rowEditing by style {
        property("border-color", Tok.green500)
        property("background", "rgba(16,185,129,.07)")
    }

    val nav by style {
        property("display", "flex")
        property("gap", "8px")
        property("padding", "20px 0 26px")
        property("overflow-x", "auto")
        property("scrollbar-width", "none")
    }

    val navBtn by style {
        property("flex", "none")
        property("height", "42px")
        property("padding", "0 18px")
        property("border-radius", "999px")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.surface)
        property("color", Tok.textMuted)
        property("font-size", "14px")
        property("font-weight", "700")
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "8px")
        property("cursor", "pointer")
        property("transition", "all .18s ${Tok.ease}")
    }

    val navBtnOn by style {
        property("background", Tok.green500)
        property("border-color", "transparent")
        property("color", "#04140F")
    }

    val navCount by style {
        property("min-width", "20px")
        property("height", "20px")
        property("padding", "0 6px")
        property("border-radius", "999px")
        property("background", "#F59E0B")
        property("color", "#3B1D00")
        property("font-size", "11px")
        property("font-weight", "800")
        property("display", "inline-flex")
        property("align-items", "center")
        property("justify-content", "center")
    }

    // ── Карточки и типографика ───────────────────────────────

    val card by style {
        property("background", Tok.surface)
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "20px")
        property("padding", "22px")
    }

    val cardTight by style { property("padding", "16px 18px") }

    val h1 by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "clamp(22px,3vw,30px)")
        property("font-weight", "900")
        property("letter-spacing", "-.02em")
        property("margin", "0 0 6px")
    }

    val h2 by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "18px")
        property("font-weight", "800")
        property("margin", "0 0 4px")
    }

    val sub by style {
        property("font-size", "13.5px")
        property("color", Tok.textMuted)
        property("margin", "0")
        property("line-height", "1.55")
    }

    val label by style {
        property("display", "block")
        property("font-size", "11px")
        property("font-weight", "800")
        property("letter-spacing", ".08em")
        property("text-transform", "uppercase")
        property("color", Tok.textDim)
        property("margin-bottom", "10px")
    }

    val sectionGap by style { property("margin-top", "22px") }

    // ── Приём кода выдачи ────────────────────────────────────

    val pickup by style {
        property("background", "linear-gradient(140deg,${Tok.green900},#0B3B2E)")
        property("border", "1px solid rgba(110,231,183,.22)")
        property("border-radius", "24px")
        property("padding", "26px")
        property("color", "#EAFBF4")
    }

    val pickupRow by style {
        property("display", "flex")
        property("gap", "12px")
        property("margin-top", "16px")
    }

    val codeInput by style {
        property("flex", "1")
        property("height", "62px")
        property("border-radius", "16px")
        property("border", "1px solid rgba(255,255,255,.18)")
        property("background", "rgba(0,0,0,.28)")
        property("color", "#fff")
        property("font-family", Tok.fontDisplay)
        property("font-size", "30px")
        property("font-weight", "800")
        property("letter-spacing", ".24em")
        property("text-align", "center")
        property("outline", "none")
        property("width", "100%")
    }

    val btnBig by style {
        property("height", "62px")
        property("padding", "0 30px")
        property("border-radius", "16px")
        property("border", "none")
        property("background", Tok.green400)
        property("color", "#04140F")
        property("font-size", "16px")
        property("font-weight", "800")
        property("cursor", "pointer")
        property("white-space", "nowrap")
        property("display", "inline-flex")
        property("align-items", "center")
        property("justify-content", "center")
        property("gap", "8px")
        property("transition", "opacity .18s ${Tok.ease}")
    }

    /**
     * QR выдачи. Белая подложка обязательна в любой теме: тёмный фон под
     * кодом сканируется хуже, а этот код ещё и печатают.
     */
    val qrBox by style {
        property("margin-top", "18px")
        property("width", "min(260px, 70vw)")
        property("padding", "14px")
        property("background", "#fff")
        property("border-radius", "18px")
        property("border", "1px solid ${Tok.line}")
    }

    val qrLink by style {
        property("margin-top", "10px")
        property("font-size", "12px")
        property("color", Tok.textMuted)
        property("word-break", "break-all")
    }

    val note by style {
        property("margin", "14px 0 0")
        property("font-size", "13px")
        property("line-height", "1.5")
        property("border-radius", "12px")
        property("padding", "11px 14px")
    }

    val noteOk by style {
        property("background", "rgba(52,211,153,.16)")
        property("color", "#A7F3D0")
    }

    val noteErr by style {
        property("background", "rgba(248,113,113,.16)")
        property("color", "#FECACA")
    }

    // ── Плитки показателей ───────────────────────────────────

    val stats by style {
        property("display", "grid")
        property("grid-template-columns", "repeat(auto-fit,minmax(150px,1fr))")
        property("gap", "12px")
    }

    val statNum by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "30px")
        property("font-weight", "900")
        property("line-height", "1.1")
        property("letter-spacing", "-.02em")
    }

    val statLabel by style {
        property("font-size", "12.5px")
        property("color", Tok.textMuted)
        property("margin-top", "4px")
    }

    // ── Списки заказов и боксов ──────────────────────────────

    val list by style {
        property("display", "flex")
        property("flex-direction", "column")
        property("gap", "10px")
    }

    val row by style {
        property("display", "flex")
        property("align-items", "center")
        property("gap", "14px")
        property("background", Tok.surface)
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "16px")
        property("padding", "14px 16px")
    }

    val code by style {
        property("flex", "none")
        property("font-family", Tok.fontDisplay)
        property("font-size", "19px")
        property("font-weight", "900")
        property("letter-spacing", ".12em")
        property("background", Tok.surface2)
        property("border-radius", "12px")
        property("padding", "9px 13px")
    }

    val grow by style { property("flex", "1"); property("min-width", "140px") }

    val rowTitle by style { property("font-size", "14.5px"); property("font-weight", "700") }

    val rowSub by style { property("font-size", "12.5px"); property("color", Tok.textMuted); property("margin-top", "2px") }

    val btn by style {
        property("height", "40px")
        property("padding", "0 16px")
        property("border-radius", "12px")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.surface2)
        property("color", Tok.text)
        property("font-size", "13.5px")
        property("font-weight", "700")
        property("cursor", "pointer")
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "7px")
        property("white-space", "nowrap")
        property("transition", "all .18s ${Tok.ease}")
    }

    val btnPrimary by style {
        property("background", Tok.green500)
        property("border-color", "transparent")
        property("color", "#04140F")
    }

    val btnGhost by style {
        property("background", "transparent")
        property("color", Tok.textMuted)
    }

    val btnDanger by style { property("color", "#FCA5A5") }

    // ── Статусы ──────────────────────────────────────────────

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

    // ── Форма публикации бокса ───────────────────────────────

    /** Ряд «своя цена»: подпись, поле и знак тенге в одну строку. */
    val priceOwn by style {
        property("display", "flex")
        property("align-items", "center")
        property("gap", "10px")
        property("margin-top", "12px")
        property("flex-wrap", "wrap")
    }

    /** Ряд с превью фотографии и кнопками выбора. */
    val photoRow by style {
        property("display", "flex")
        property("align-items", "center")
        property("gap", "10px")
        property("flex-wrap", "wrap")
    }

    val photoThumb by style {
        property("width", "64px")
        property("height", "64px")
        property("object-fit", "cover")
        property("border-radius", "14px")
        property("border", "1px solid ${Tok.line}")
    }

    /** Ссылка не открылась — превью убираем совсем, чтобы не врать. */
    val photoThumbBroken by style {
        property("display", "none")
    }

    val chips by style {
        property("display", "flex")
        property("flex-wrap", "wrap")
        property("gap", "8px")
    }

    val chip by style {
        property("height", "46px")
        property("min-width", "62px")
        property("padding", "0 16px")
        property("border-radius", "13px")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.surface)
        property("color", Tok.text)
        property("font-size", "15px")
        property("font-weight", "700")
        property("cursor", "pointer")
        property("transition", "all .15s ${Tok.ease}")
    }

    val chipOn by style {
        property("background", Tok.green500)
        property("border-color", "transparent")
        property("color", "#04140F")
    }

    val field by style {
        property("width", "100%")
        property("height", "52px")
        property("padding", "0 16px")
        property("border-radius", "14px")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.bgElev)
        property("color", Tok.text)
        property("font-size", "15px")
        property("font-family", Tok.fontUi)
        property("outline", "none")
    }

    val summary by style {
        property("margin-top", "20px")
        property("padding", "16px 18px")
        property("border-radius", "16px")
        property("background", Tok.surface2)
        property("border", "1px solid ${Tok.line}")
        property("font-size", "14px")
        property("line-height", "1.65")
    }

    val accent by style { property("color", Tok.accent); property("font-weight", "800") }

    // ── Отзывы о заведении ───────────────────────────────────

    val reviewCard by style {
        property("margin-top", "12px")
    }

    val reviewHead by style {
        property("display", "flex")
        property("align-items", "center")
        property("gap", "12px")
    }

    val reviewAuthor by style {
        property("font-weight", "800")
        property("font-size", "15px")
    }

    /** Звёзды крупнее текста: оценку читают первой, до самого отзыва. */
    val reviewStars by style {
        property("margin-left", "auto")
        property("color", Tok.accent)
        property("font-size", "15px")
        property("letter-spacing", "1px")
        property("white-space", "nowrap")
    }

    val reviewText by style {
        property("margin", "10px 0 0")
        property("font-size", "14px")
        property("line-height", "1.65")
        property("color", Tok.textMuted)
    }

    val reviewMeta by style {
        property("margin", "8px 0 0")
        property("font-size", "12px")
        property("color", Tok.textDim)
    }

    val emptyState by style {
        property("padding", "44px 20px")
        property("text-align", "center")
        property("color", Tok.textMuted)
        property("font-size", "14px")
        property("border", "1px dashed ${Tok.lineStrong}")
        property("border-radius", "20px")
    }

    // ── Тост ─────────────────────────────────────────────────

    val toast by style {
        property("position", "fixed")
        property("left", "50%")
        property("bottom", "26px")
        property("transform", "translateX(-50%)")
        property("z-index", "80")
        property("max-width", "min(560px,calc(100vw - 32px))")
        property("background", "#0B1F18")
        property("color", "#EAFBF4")
        property("border", "1px solid rgba(110,231,183,.28)")
        property("border-radius", "14px")
        property("padding", "13px 18px")
        property("font-size", "14px")
        property("font-weight", "600")
        property("box-shadow", "0 20px 44px -20px rgba(0,0,0,.8)")
    }

    // ── Ховеры и адаптив ─────────────────────────────────────

    init {
        selector(".$navBtn:hover") style { property("border-color", Tok.lineStrong) }
        selector(".$btn:hover") style { property("border-color", Tok.lineStrong) }
        selector(".$chip:hover") style { property("border-color", Tok.lineStrong) }
        selector(".$btnBig:hover") style { property("opacity", ".9") }
        selector(".$codeInput::placeholder") style {
            property("color", "rgba(255,255,255,.28)")
            property("letter-spacing", ".24em")
        }
        selector(".$nav::-webkit-scrollbar") style { property("display", "none") }

        media(mediaMaxWidth(560.px)) {
            at(".$pickupRow") { property("flex-direction", "column") }
            at(".$row") { property("flex-wrap", "wrap"); property("gap", "10px") }
            at(".$statNum") { property("font-size", "26px") }
            at(".$pickup") { property("padding", "20px") }
            // В шапке на телефоне остаются логотип, название и переключатель темы:
            // «Кабинет партнёра» и адрес — контекст, который и так очевиден.
            at(".$badge") { property("display", "none") }
            at(".$merchantSub") { property("display", "none") }
            at(".$merchantName") { property("font-size", "14px") }
            at(".$barIn") { property("gap", "10px") }
        }

        /*
         * На узком телефоне из шапки уходит переключатель темы, а следом
         * и название заведения.
         *
         * Место кончается раньше слов: «Кафе «Неделька»» ужималось до
         * «К...» — такое название не сообщает ничего, а строку занимает.
         * Выход и язык остаются: это единственные действия в шапке.
         */
        media(mediaMaxWidth(430.px)) {
            at(".$barIn .${com.sarqyt.web.S.iconBtn}") { property("display", "none") }
        }
        media(mediaMaxWidth(380.px)) {
            at(".$merchantBlock") { property("display", "none") }
        }
    }
}

/** Селекторы внутри media-блока: там свой builder-скоуп. */
private fun GenericStyleSheetBuilder<CSSStyleRuleBuilder>.at(
    sel: String,
    build: CSSStyleRuleBuilder.() -> Unit,
) {
    selector(sel) style build
}
