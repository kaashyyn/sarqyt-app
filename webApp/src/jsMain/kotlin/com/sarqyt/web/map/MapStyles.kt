package com.sarqyt.web.map

import com.sarqyt.web.Tok
import org.jetbrains.compose.web.css.StyleSheet

/** Стили карты заведений. Отдельный лист: витрина о карте ничего не знает. */
object MS : StyleSheet() {

    val frame by style {
        property("position", "relative")
        property("height", "clamp(340px,52vh,560px)")
        property("border-radius", "24px")
        property("overflow", "hidden")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.surface2)
        // Курсор — единственный намёк, что карту можно тащить.
        property("cursor", "grab")
        property("touch-action", "pan-y")
        property("user-select", "none")
        property("-webkit-user-select", "none")
    }

    val frameDragging by style {
        property("cursor", "grabbing")
    }

    /** Слой тайлов. Тени и рамки — на слоях выше, чтобы он не перерисовывался. */
    val tiles by style {
        property("position", "absolute")
        property("inset", "0")
    }

    val tile by style {
        property("position", "absolute")
        property("width", "${TILE.toInt()}px")
        property("height", "${TILE.toInt()}px")
        // Тайлы приходят соседями и на стыке дают волосяную щель:
        // растягиваем на пиксель, шва не видно.
        property("transform", "scale(1.002)")
        property("pointer-events", "none")
    }

    val pin by style {
        property("position", "absolute")
        // Кончик булавки — в самой точке, поэтому смещаем на половину
        // ширины и на всю высоту.
        property("transform", "translate(-50%,-100%)")
        property("display", "flex")
        property("align-items", "center")
        property("gap", "4px")
        property("padding", "5px 9px 6px")
        property("border-radius", "14px 14px 14px 4px")
        property("background", Tok.green500)
        property("color", "#04150F")
        property("font-size", "12.5px")
        property("font-weight", "800")
        property("white-space", "nowrap")
        property("border", "1.5px solid rgba(255,255,255,.55)")
        property("box-shadow", "0 6px 16px rgba(0,0,0,.35)")
        property("cursor", "pointer")
        property("transition", "transform .14s ${Tok.ease},background .14s ${Tok.ease}")
    }

    /** Выбранная метка поднимается над остальными и меняет цвет. */
    val pinOn by style {
        property("background", "#0F172A")
        property("color", "#ECFDF5")
        property("border-color", Tok.green400)
        property("transform", "translate(-50%,-100%) scale(1.08)")
        property("z-index", "3")
    }

    val cluster by style {
        property("position", "absolute")
        property("transform", "translate(-50%,-50%)")
        property("display", "grid")
        property("place-items", "center")
        property("width", "44px")
        property("height", "44px")
        property("border-radius", "50%")
        property("background", "rgba(16,185,129,.92)")
        property("color", "#04150F")
        property("font-weight", "900")
        property("font-size", "15px")
        property("border", "2px solid rgba(255,255,255,.6)")
        property("box-shadow", "0 6px 18px rgba(0,0,0,.35)")
        property("cursor", "pointer")
    }

    // ── Управление ───────────────────────────────────────────

    val controls by style {
        property("position", "absolute")
        property("right", "14px")
        property("top", "14px")
        property("display", "flex")
        property("flex-direction", "column")
        property("gap", "8px")
        property("z-index", "4")
    }

    val ctrl by style {
        property("width", "38px")
        property("height", "38px")
        property("display", "grid")
        property("place-items", "center")
        property("border-radius", "12px")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.surface)
        property("color", Tok.text)
        property("font-size", "18px")
        property("font-weight", "800")
        property("cursor", "pointer")
        property("box-shadow", "0 4px 14px rgba(0,0,0,.22)")
    }

    val ctrlWide by style {
        property("width", "auto")
        property("padding", "0 12px")
        property("font-size", "13px")
        property("font-weight", "700")
        property("height", "38px")
    }

    // ── Карточка выбранного заведения ────────────────────────

    val callout by style {
        property("position", "absolute")
        property("left", "14px")
        property("right", "14px")
        property("bottom", "14px")
        property("z-index", "5")
        property("display", "flex")
        property("align-items", "center")
        property("gap", "12px")
        property("padding", "12px")
        property("border-radius", "18px")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.surface)
        property("box-shadow", "0 14px 40px rgba(0,0,0,.4)")
        property("max-width", "520px")
    }

    val calloutImg by style {
        property("width", "56px")
        property("height", "56px")
        property("border-radius", "12px")
        property("object-fit", "cover")
        property("flex", "none")
    }

    val calloutBody by style {
        property("min-width", "0")
        property("flex", "1")
    }

    val calloutName by style {
        property("font-weight", "800")
        property("font-size", "14.5px")
        property("white-space", "nowrap")
        property("overflow", "hidden")
        property("text-overflow", "ellipsis")
    }

    val calloutMeta by style {
        property("font-size", "12px")
        property("color", Tok.textMuted)
        property("white-space", "nowrap")
        property("overflow", "hidden")
        property("text-overflow", "ellipsis")
        property("margin-top", "2px")
    }

    val calloutClose by style {
        property("flex", "none")
        property("width", "28px")
        property("height", "28px")
        property("border-radius", "50%")
        property("border", "1px solid ${Tok.line}")
        property("background", "transparent")
        property("color", Tok.textMuted)
        property("cursor", "pointer")
        property("align-self", "flex-start")
    }

    /**
     * Подпись OSM. Не украшение: лицензия ODbL требует называть источник
     * данных на самой карте, а не в подвале сайта.
     */
    val credit by style {
        property("position", "absolute")
        property("right", "0")
        property("bottom", "0")
        property("z-index", "2")
        property("padding", "2px 6px")
        property("font-size", "10.5px")
        property("border-radius", "6px 0 0 0")
        property("background", "rgba(0,0,0,.45)")
        property("color", "rgba(255,255,255,.82)")
    }

    val creditLink by style {
        property("color", "inherit")
        property("text-decoration", "underline")
    }

    /**
     * Пустое состояние — плашка внизу карты, а не штора поверх неё.
     *
     * Раньше здесь было `inset: 0` с непрозрачным фоном: при пустом
     * каталоге раздел «Где забрать» показывал зелёный прямоугольник
     * вместо карты. Карта нужна и без боксов — по ней видно район.
     */
    val emptyBadge by style {
        property("position", "absolute")
        property("left", "50%")
        property("bottom", "16px")
        property("transform", "translateX(-50%)")
        property("max-width", "calc(100% - 32px)")
        property("text-align", "center")
        property("padding", "8px 14px")
        property("border-radius", "999px")
        property("color", Tok.text)
        property("font-size", "13px")
        property("background", Tok.surface)
        property("border", "1px solid ${Tok.line}")
        property("box-shadow", "0 6px 20px rgba(0,0,0,.28)")
        // Плашка не должна перехватывать перетаскивание карты под ней.
        property("pointer-events", "none")
        property("z-index", "6")
    }
}
