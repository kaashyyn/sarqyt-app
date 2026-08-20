package com.sarqyt.web.admin

import com.sarqyt.web.Tok
import org.jetbrains.compose.web.css.CSSStyleRuleBuilder
import org.jetbrains.compose.web.css.GenericStyleSheetBuilder
import org.jetbrains.compose.web.css.StyleSheet
import org.jetbrains.compose.web.css.media
import org.jetbrains.compose.web.css.mediaMaxWidth
import org.jetbrains.compose.web.css.px

/**
 * Стили админ-панели.
 *
 * Поверх тех же токенов, что витрина и кабинет: тема переключается общим
 * `data-theme`, и панель не выпадает из фирменного вида. Всё, что можно,
 * переиспользуется из `PS` — здесь только то, чего в кабинете нет:
 * сетка показателей, спарклайн трафика и плотные таблицы.
 *
 * Главное ограничение — панель открывают с телефона. Поэтому таблиц как
 * таковых нет: на широком экране это сетка, на узком — те же данные
 * карточками, без горизонтальной прокрутки.
 */
object AS : StyleSheet() {

    // ── Сетка показателей ────────────────────────────────────

    /**
     * `auto-fit` вместо фиксированного числа колонок: на телефоне выходит
     * две плитки в ряд, на ноутбуке — пять, и ни одной медиазапроса.
     */
    val grid by style {
        property("display", "grid")
        property("grid-template-columns", "repeat(auto-fit,minmax(148px,1fr))")
        property("gap", "12px")
    }

    val gridWide by style {
        property("display", "grid")
        property("grid-template-columns", "repeat(auto-fit,minmax(300px,1fr))")
        property("gap", "14px")
    }

    val tile by style {
        property("background", Tok.surface)
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "16px")
        property("padding", "14px 16px")
        property("min-width", "0")
    }

    val tileNum by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "clamp(22px,5vw,28px)")
        property("font-weight", "900")
        property("line-height", "1.05")
        property("letter-spacing", "-.02em")
        // Длинные суммы не должны распирать плитку на телефоне.
        property("overflow-wrap", "anywhere")
    }

    val tileLabel by style {
        property("font-size", "11.5px")
        property("font-weight", "700")
        property("letter-spacing", ".08em")
        property("text-transform", "uppercase")
        property("color", Tok.textDim)
        property("margin-top", "6px")
    }

    val tileHint by style {
        property("font-size", "12px")
        property("color", Tok.textMuted)
        property("margin-top", "4px")
    }

    /** Акценты плиток: спокойный, тревожный, критичный. */
    val ok by style { property("color", Tok.accent) }
    val warn by style { property("color", "#FCD34D") }
    val crit by style { property("color", "#FCA5A5") }

    // ── Оповещения ───────────────────────────────────────────

    val alert by style {
        property("display", "flex")
        property("gap", "12px")
        property("align-items", "flex-start")
        property("padding", "13px 15px")
        property("border-radius", "14px")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.surface)
        property("margin-bottom", "10px")
    }

    val alertCrit by style {
        property("border-color", "rgba(248,113,113,.45)")
        property("background", "rgba(248,113,113,.10)")
    }

    val alertWarn by style {
        property("border-color", "rgba(252,211,77,.42)")
        property("background", "rgba(252,211,77,.09)")
    }

    val alertDot by style {
        property("width", "8px")
        property("height", "8px")
        property("border-radius", "50%")
        property("flex", "none")
        property("margin-top", "6px")
        property("background", "currentColor")
    }

    val alertTitle by style {
        property("font-weight", "800")
        property("font-size", "14px")
    }

    val alertText by style {
        property("font-size", "12.5px")
        property("color", Tok.textMuted)
        property("margin-top", "3px")
    }

    // ── Спарклайн трафика ────────────────────────────────────

    /**
     * График рисуется столбиками из div, без SVG и без библиотек.
     *
     * Шестьдесят точек за час — это шестьдесят элементов; для такого объёма
     * canvas и d3 не нужны, а страница остаётся одним бандлом без внешних
     * зависимостей, как и весь остальной сайт.
     */
    val spark by style {
        property("display", "flex")
        property("align-items", "flex-end")
        property("gap", "2px")
        property("height", "76px")
        property("margin-top", "14px")
    }

    val sparkBar by style {
        property("flex", "1")
        property("min-width", "2px")
        property("border-radius", "3px 3px 0 0")
        property("background", Tok.accent)
        property("opacity", ".55")
        property("transition", "opacity .15s ${Tok.ease}")
        property("position", "relative")
    }

    /** Минуты с ошибками и отбитыми запросами перекрашиваются целиком. */
    val sparkBad by style {
        property("background", "#F87171")
        property("opacity", ".85")
    }

    val sparkAxis by style {
        property("display", "flex")
        property("justify-content", "space-between")
        property("font-size", "11px")
        property("color", Tok.textDim)
        property("margin-top", "6px")
    }

    // ── Плотные строки ───────────────────────────────────────

    val rows by style {
        property("display", "flex")
        property("flex-direction", "column")
        property("gap", "8px")
    }

    val rowCard by style {
        property("display", "flex")
        property("flex-wrap", "wrap")
        property("align-items", "center")
        property("gap", "10px 14px")
        property("padding", "12px 14px")
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "14px")
        property("background", Tok.surface)
    }

    /**
     * Зелёная точка «сейчас в приложении». Точка, а не слово: в строке
     * покупателя и так тесно, а взглядом она читается быстрее подписи.
     */
    val onlineDot by style {
        property("display", "inline-block")
        property("width", "8px")
        property("height", "8px")
        property("border-radius", "50%")
        property("background", Tok.accent)
        property("margin-right", "7px")
        property("flex", "none")
    }

    val mono by style {
        property("font-family", "ui-monospace,SFMono-Regular,Menlo,monospace")
        property("font-size", "12.5px")
    }

    val kv by style {
        property("display", "flex")
        property("justify-content", "space-between")
        property("gap", "12px")
        property("padding", "7px 0")
        property("border-bottom", "1px solid ${Tok.line}")
        property("font-size", "13px")
    }

    val kvKey by style {
        property("color", Tok.textMuted)
    }

    val kvVal by style {
        property("font-weight", "700")
        property("text-align", "right")
        property("overflow-wrap", "anywhere")
    }

    // ── Панель фильтров ──────────────────────────────────────

    val toolbar by style {
        property("display", "flex")
        property("flex-wrap", "wrap")
        property("gap", "8px")
        property("align-items", "center")
        property("margin", "18px 0 14px")
    }

    val search by style {
        property("flex", "1")
        property("min-width", "200px")
        property("height", "44px")
        property("padding", "0 14px")
        property("border-radius", "12px")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.bgElev)
        property("color", Tok.text)
        property("font-size", "14px")
        property("outline", "none")
    }

    /** Индикатор автообновления в шапке. */
    val pulse by style {
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "7px")
        property("font-size", "11.5px")
        property("font-weight", "700")
        property("letter-spacing", ".06em")
        property("text-transform", "uppercase")
        property("color", Tok.textDim)
    }

    val pulseDot by style {
        property("width", "7px")
        property("height", "7px")
        property("border-radius", "50%")
        property("background", Tok.accent)
    }

    init {
        media(mediaMaxWidth(640.px)) {
            // На телефоне подпись «обновлено» съедает ширину, которая нужна
            // названию заведения и кнопке выхода.
            at(".$pulse") { property("display", "none") }
            at(".$spark") { property("height", "58px") }
        }
    }
}

/** Медиазапросы в Compose HTML собираются в своём билдере. */
private fun GenericStyleSheetBuilder<CSSStyleRuleBuilder>.at(
    selector: String,
    build: CSSStyleRuleBuilder.() -> Unit,
) {
    selector(selector) style build
}
