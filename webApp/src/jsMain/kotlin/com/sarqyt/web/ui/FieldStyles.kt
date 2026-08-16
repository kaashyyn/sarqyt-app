package com.sarqyt.web.ui

import com.sarqyt.web.Tok
import org.jetbrains.compose.web.css.StyleSheet

/**
 * Поля ввода — общие для всех форм сайта.
 *
 * Раньше жили в стилях партнёрского сайта: там появилась первая форма,
 * там же и осели. Со входом покупателя те же поля понадобились на витрине,
 * и копировать их значило заводить два набора, которые разъедутся на
 * первой же правке отступа.
 */
object FS : StyleSheet() {

    /** Обёртка поля: внутри инпут и плавающая подпись поверх него. */
    val fieldWrap by style {
        property("position", "relative")
    }

    val input by style {
        property("width", "100%")
        property("height", "62px")
        // Сверху места больше — туда уезжает подпись, когда в поле что-то есть.
        property("padding", "22px 16px 6px")
        property("border-radius", "16px")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.bgElev)
        property("color", Tok.text)
        property("font-size", "15.5px")
        property("font-family", Tok.fontUi)
        property("font-weight", "600")
        property("outline", "none")
        property("transition", "border-color .18s ${Tok.ease},box-shadow .18s ${Tok.ease}")
    }

    val inputArea by style {
        property("height", "104px")
        property("padding-top", "26px")
        property("resize", "none")
        property("line-height", "1.5")
    }

    val floatLabel by style {
        property("position", "absolute")
        property("left", "17px")
        property("top", "21px")
        property("font-size", "15px")
        property("font-weight", "500")
        property("color", Tok.textDim)
        property("pointer-events", "none")
        property("transition", "all .16s ${Tok.ease}")
    }

    val floatLabelUp by style {
        property("top", "9px")
        property("font-size", "11px")
        property("font-weight", "800")
        property("letter-spacing", ".07em")
        property("text-transform", "uppercase")
        property("color", Tok.textDim)
    }

    val inputBad by style {
        property("border-color", "rgba(248,113,113,.55)")
    }

    val hint by style {
        property("margin", "-2px 0 2px 2px")
        property("font-size", "12.5px")
        property("line-height", "1.45")
        property("color", Tok.textDim)
    }

    val hintBad by style { property("color", "#FCA5A5") }

    /** Телефон: неизменяемый префикс +7 и поле рядом. */
    val phoneRow by style {
        property("display", "flex")
        property("align-items", "stretch")
        property("gap", "10px")
    }

    val phonePrefix by style {
        property("flex", "none")
        property("width", "86px")
        property("height", "62px")
        property("border-radius", "16px")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.surface2)
        property("display", "flex")
        property("align-items", "center")
        property("justify-content", "center")
        property("gap", "7px")
        property("font-weight", "800")
        property("font-size", "15.5px")
    }

    /** Поле кода из SMS: цифры крупные и разрежены, как в приложении. */
    val codeInput by style {
        property("width", "100%")
        property("height", "72px")
        property("border-radius", "18px")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.bgElev)
        property("color", Tok.text)
        property("font-family", Tok.fontDisplay)
        property("font-size", "32px")
        property("font-weight", "900")
        property("letter-spacing", ".38em")
        // Разрядка добавляет пустоту справа от последней цифры;
        // отступ ровно на неё возвращает строку в центр.
        property("text-indent", ".38em")
        property("text-align", "center")
        property("outline", "none")
    }

    init {
        selector(".$input:focus") style {
            property("border-color", "rgba(16,185,129,.65)")
            property("box-shadow", "0 0 0 4px rgba(16,185,129,.14)")
        }
        selector(".$codeInput:focus") style {
            property("border-color", "rgba(16,185,129,.65)")
            property("box-shadow", "0 0 0 4px rgba(16,185,129,.14)")
        }
        // Плейсхолдер прячется: его роль играет плавающая подпись, а два
        // текста в одном поле читаются как ошибка вёрстки.
        selector(".$input::placeholder") style { property("color", "transparent") }
    }
}
