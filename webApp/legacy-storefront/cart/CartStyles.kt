package com.sarqyt.web.cart

import com.sarqyt.web.Tok
import org.jetbrains.compose.web.css.*

/** Стили страницы корзины. */
object CS : StyleSheet() {

    private val paymentPulseAnimation by keyframes {
        from { property("box-shadow", "0 0 0 0 rgba(16,185,129,.38)") }
        to { property("box-shadow", "0 0 0 14px rgba(16,185,129,0)") }
    }

    private val paidInAnimation by keyframes {
        from { property("opacity", "0"); property("transform", "scale(.65) rotate(-8deg)") }
        to { property("opacity", "1"); property("transform", "scale(1) rotate(0)") }
    }

    val page by style {
        property("max-width", "1180px")
        property("margin", "0 auto")
        property("padding", "clamp(20px,4vw,44px) clamp(16px,4vw,40px) 80px")
    }

    val head by style {
        property("display", "flex")
        property("align-items", "baseline")
        property("gap", "14px")
        property("margin-bottom", "26px")
    }

    val h1 by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "clamp(28px,4vw,44px)")
        property("font-weight", "900")
        property("letter-spacing", "-.03em")
        property("margin", "0")
    }

    val count by style {
        property("font-size", "15px")
        property("color", Tok.textMuted)
    }

    val back by style {
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "8px")
        property("margin-bottom", "18px")
        property("font-size", "14px")
        property("font-weight", "700")
        property("color", Tok.textMuted)
        property("cursor", "pointer")
    }

    /** Слева список, справа итог. На узком экране итог уезжает вниз. */
    val grid by style {
        property("display", "grid")
        property("grid-template-columns", "minmax(0,1fr) 340px")
        property("gap", "clamp(16px,2.5vw,30px)")
        property("align-items", "start")
    }

    val list by style {
        property("display", "flex")
        property("flex-direction", "column")
        property("gap", "12px")
    }

    // ── Строка корзины ───────────────────────────────────────

    val line by style {
        property("display", "flex")
        property("gap", "16px")
        property("padding", "14px")
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "20px")
        property("background", Tok.surface)
    }

    val thumb by style {
        property("width", "104px")
        property("height", "104px")
        property("flex", "none")
        property("border-radius", "14px")
        property("object-fit", "cover")
        property("background", Tok.surface2)
    }

    /**
     * Заглушка вместо фотографии.
     *
     * Бокс можно опубликовать без фото, и до сих пор в корзине на его
     * месте браузер рисовал сломанную картинку с названием заведения
     * поверх — текст вылезал за пределы плитки и ломал строку.
     */
    val thumbEmpty by style {
        property("width", "104px")
        property("height", "104px")
        property("flex", "none")
        property("border-radius", "14px")
        property("background", Tok.surface2)
        property("border", "1px solid ${Tok.line}")
        property("display", "flex")
        property("flex-direction", "column")
        property("align-items", "center")
        property("justify-content", "center")
        property("gap", "6px")
        property("color", Tok.textDim)
        property("font-size", "11px")
        property("text-align", "center")
    }

    val body by style { property("flex", "1"); property("min-width", "0") }

    val name by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "18px")
        property("font-weight", "800")
        property("letter-spacing", "-.01em")
    }

    val meta by style {
        property("margin-top", "5px")
        property("font-size", "13px")
        property("line-height", "1.5")
        property("color", Tok.textMuted)
    }

    val lineFoot by style {
        property("display", "flex")
        property("align-items", "center")
        property("gap", "12px")
        property("flex-wrap", "wrap")
        property("margin-top", "12px")
    }

    val price by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "19px")
        property("font-weight", "900")
        property("font-variant-numeric", "tabular-nums")
    }

    val priceOld by style {
        property("margin-left", "8px")
        property("font-size", "13.5px")
        property("font-weight", "600")
        property("color", Tok.textDim)
        property("text-decoration", "line-through")
    }

    /** Счётчик штук: минус, число, плюс. */
    val stepper by style {
        property("margin-left", "auto")
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "2px")
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "12px")
        property("background", Tok.bgElev)
        property("padding", "3px")
    }

    val stepBtn by style {
        property("width", "34px")
        property("height", "34px")
        property("border-radius", "9px")
        property("display", "inline-flex")
        property("align-items", "center")
        property("justify-content", "center")
        property("color", Tok.text)
        property("cursor", "pointer")
    }

    val stepValue by style {
        property("min-width", "30px")
        property("text-align", "center")
        property("font-weight", "800")
        property("font-variant-numeric", "tabular-nums")
    }

    val removeBtn by style {
        property("width", "36px")
        property("height", "36px")
        property("border-radius", "10px")
        property("color", Tok.textDim)
        property("display", "inline-flex")
        property("align-items", "center")
        property("justify-content", "center")
        property("cursor", "pointer")
    }

    val lastOne by style {
        property("font-size", "12.5px")
        property("font-weight", "700")
        property("color", "#FCD34D")
    }

    // ── Итог ─────────────────────────────────────────────────

    val summary by style {
        property("position", "sticky")
        property("top", "96px")
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "22px")
        property("background", Tok.surface)
        property("padding", "22px")
    }

    val row by style {
        property("display", "flex")
        property("align-items", "baseline")
        property("justify-content", "space-between")
        property("gap", "12px")
        property("margin-bottom", "10px")
        property("font-size", "14.5px")
        property("color", Tok.textMuted)
    }

    val feeHint by style {
        property("margin-top", "2px")
        property("font-size", "12px")
        property("color", Tok.textDim)
    }

    val rowStrong by style {
        property("margin-top", "14px")
        property("padding-top", "14px")
        property("border-top", "1px solid ${Tok.line}")
        property("color", Tok.text)
    }

    val totalNum by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "26px")
        property("font-weight", "900")
        property("letter-spacing", "-.02em")
        property("font-variant-numeric", "tabular-nums")
    }

    val savedBadge by style {
        property("margin-top", "14px")
        property("padding", "11px 14px")
        property("border-radius", "13px")
        property("background", "rgba(16,185,129,.12)")
        property("border", "1px solid rgba(16,185,129,.25)")
        property("color", Tok.accent)
        property("font-size", "13.5px")
        property("font-weight", "700")
        property("line-height", "1.45")
    }

    val cta by style {
        property("width", "100%")
        property("height", "56px")
        property("margin-top", "18px")
        property("border-radius", "16px")
        property("border", "1px solid transparent")
        property("background", "linear-gradient(120deg,${Tok.green500},${Tok.green400} 60%,${Tok.green300})")
        property("color", "#04140F")
        property("font-size", "15.5px")
        property("font-weight", "800")
        property("cursor", "pointer")
        property("display", "inline-flex")
        property("align-items", "center")
        property("justify-content", "center")
        property("gap", "9px")
        property("box-shadow", "0 16px 34px -18px rgba(16,185,129,.9)")
    }

    /**
     * Кнопка «Оплатить в Kaspi» — на случай, когда браузер заблокировал
     * всплывающее окно. Отдельно от [cta]: это ссылка, а не кнопка формы,
     * и подчёркивание от браузера ей не нужно.
     */
    val payLink by style {
        property("width", "100%")
        property("height", "52px")
        property("margin-top", "12px")
        property("border-radius", "14px")
        property("background", "linear-gradient(120deg,${Tok.green500},${Tok.green400} 60%,${Tok.green300})")
        property("color", "#04140F")
        property("font-size", "15px")
        property("font-weight", "800")
        property("text-decoration", "none")
        property("display", "inline-flex")
        property("align-items", "center")
        property("justify-content", "center")
        property("gap", "9px")
    }

    /**
     * Отказ от оплаты. Нарочно неяркая: это выход из главного действия
     * страницы, и путать её с «оплатить» человеку не нужно.
     */
    val cancelPay by style {
        property("width", "100%")
        property("height", "46px")
        property("margin-top", "10px")
        property("border-radius", "14px")
        property("border", "1px solid ${Tok.line}")
        property("background", "transparent")
        property("color", Tok.textMuted)
        property("font-size", "14px")
        property("font-weight", "700")
        property("cursor", "pointer")
    }

    val fine by style {
        property("margin", "14px 0 0")
        property("font-size", "12.5px")
        property("line-height", "1.55")
        property("color", Tok.textDim)
    }

    val alert by style {
        property("margin-bottom", "16px")
        property("border-radius", "14px")
        property("padding", "13px 16px")
        property("font-size", "13.5px")
        property("line-height", "1.5")
        property("background", "rgba(245,158,11,.14)")
        property("border", "1px solid rgba(245,158,11,.28)")
        property("color", "#FCD34D")
    }

    /**
     * Ожидание счёта из Kaspi Pay. Не [alert]: это не предупреждение,
     * а нормальный шаг оформления — цвет брендовый, как у экономии.
     */
    val awaiting by style {
        property("margin-top", "14px")
        property("padding", "13px 16px")
        property("border-radius", "14px")
        property("background", "rgba(16,185,129,.10)")
        property("border", "1px solid rgba(16,185,129,.24)")
        property("font-size", "13.5px")
        property("line-height", "1.5")
        property("color", Tok.text)
    }

    val awaitingTitle by style {
        property("font-weight", "800")
        property("margin-bottom", "6px")
    }

    val paymentPulse by style {
        property("display", "flex")
        property("justify-content", "center")
        property("margin", "2px 0 12px")
    }

    val paymentPulseRing by style {
        property("width", "54px")
        property("height", "54px")
        property("display", "grid")
        property("place-items", "center")
        property("border-radius", "50%")
        property("color", Tok.green400)
        property("background", "rgba(16,185,129,.14)")
        property("box-shadow", "0 0 0 0 rgba(16,185,129,.38)")
        property("animation", "$paymentPulseAnimation 1.7s ease-out infinite")
    }

    // ── Пусто и успех ────────────────────────────────────────

    val emptyBox by style {
        property("padding", "70px 24px")
        property("text-align", "center")
        property("border", "1px dashed ${Tok.lineStrong}")
        property("border-radius", "24px")
    }

    val emptyTitle by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "22px")
        property("font-weight", "800")
        property("margin-top", "16px")
    }

    val emptyText by style {
        property("margin", "10px auto 22px")
        property("max-width", "44ch")
        property("font-size", "14.5px")
        property("line-height", "1.6")
        property("color", Tok.textMuted)
    }

    val done by style {
        property("border", "1px solid rgba(16,185,129,.3)")
        property("border-radius", "24px")
        property("background", "linear-gradient(150deg,rgba(16,185,129,.12),transparent)")
        property("padding", "clamp(22px,3vw,34px)")
    }

    val paidMark by style {
        property("width", "72px")
        property("height", "72px")
        property("display", "grid")
        property("place-items", "center")
        property("border-radius", "50%")
        property("margin-bottom", "18px")
        property("color", "#04140F")
        property("background", "linear-gradient(145deg,#34D399,#10B981)")
        property("box-shadow", "0 16px 38px rgba(16,185,129,.28)")
        property("animation", "$paidInAnimation .45s cubic-bezier(.2,.9,.3,1.25) both")
    }

    val codeCard by style {
        property("display", "flex")
        property("align-items", "center")
        property("gap", "16px")
        property("flex-wrap", "wrap")
        property("margin-top", "12px")
        property("padding", "16px 18px")
        property("border-radius", "16px")
        property("background", "linear-gradient(140deg,${Tok.green900},#0B3B2E)")
        property("border", "1px solid rgba(110,231,183,.22)")
        property("color", "#EAFBF4")
    }

    val code by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "30px")
        property("font-weight", "900")
        property("letter-spacing", ".22em")
        property("font-variant-numeric", "tabular-nums")
    }

    val codeMeta by style {
        property("font-size", "13px")
        property("line-height", "1.5")
        property("color", "rgba(234,251,244,.75)")
    }

    init {
        selector(".$stepBtn:hover") style { property("background", Tok.surface2) }
        selector(".$removeBtn:hover") style { property("color", "#FCA5A5") }
        selector(".$back:hover") style { property("color", Tok.text) }
        selector(".$cta:hover") style { property("filter", "brightness(1.06)") }
        selector(".$cta:disabled") style { property("opacity", ".5"); property("cursor", "not-allowed") }

        media(mediaMaxWidth(900.px)) {
            selector(".$grid") style { property("grid-template-columns", "minmax(0,1fr)") }
            selector(".$summary") style { property("position", "static") }
        }
        media(mediaMaxWidth(560.px)) {
            selector(".$thumb") style { property("width", "76px"); property("height", "76px") }
            selector(".$thumbEmpty") style {
                property("width", "76px")
                property("height", "76px")
                property("font-size", "10px")
            }
            selector(".$line") style { property("gap", "12px"); property("padding", "12px") }

            /*
             * Низ строки: цена слева, счётчик и корзина справа.
             *
             * `margin-left:auto` на счётчике прижимал его к правому краю,
             * а корзину выталкивал на третью строку — под ценой оставалась
             * пустая полоса, а иконка удаления висела сама по себе.
             * Здесь строка разводится по краям целиком, и всё умещается
             * в две строки вместо трёх.
             */
            selector(".$lineFoot") style {
                property("justify-content", "space-between")
                property("gap", "8px")
                property("margin-top", "10px")
            }
            // Цена занимает первую строку целиком, счётчик и корзина делят
            // вторую. Иначе счётчик вставал рядом с ценой, места им не
            // хватало, и кнопка удаления уезжала на третью строку одна.
            selector(".$lineFoot > span:first-child") style { property("flex", "1 0 100%") }
            selector(".$stepper") style { property("margin-left", "0") }

            selector(".$page") style { property("padding-bottom", "40px") }
            selector(".$h1") style { property("font-size", "34px") }
            selector(".$summary") style { property("padding", "18px 16px") }
            selector(".$cta") style { property("height", "52px") }
            // Код выдачи в две строки: на 390px он вылезал за карточку.
            selector(".$code") style { property("font-size", "25px"); property("letter-spacing", ".16em") }
        }
    }
}
