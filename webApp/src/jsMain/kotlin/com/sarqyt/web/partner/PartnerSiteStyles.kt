package com.sarqyt.web.partner

import com.sarqyt.web.Tok
import org.jetbrains.compose.web.css.*

/**
 * Плитка фонового орнамента: розетка из четырёх бараньих рогов
 * (қошқар мүйіз) в центре и по углам, ромбы-тұмарша на серединах сторон.
 *
 * Одна и та же розетка нарисована во всех четырёх углах: то, что выходит
 * за край плитки, дорисовывает соседняя копия — узор сходится без швов.
 *
 * SVG лежит прямо в CSS как data-URI: отдельный файл — это ещё один
 * сетевой запрос ради картинки, которую и так почти не видно, а CSP
 * сайта не пускает ничего со сторонних хостов.
 */
private val ORNAMENT_TILE: String = buildOrnamentTile()

private fun buildOrnamentTile(): String {
    /**
     * Половина мотива: рог растёт от основания вверх-вбок и заворачивается
     * внутрь. Начинается ровно на оси x=0, поэтому зеркальная копия
     * стыкуется с ним без шва — получается пара рогов, а не два отдельных
     * завитка. Именно парой қошқар мүйіз и рисуют.
     */
    val horn = "M0,16C1,0 18,-11 31,-2C42,6 41,23 29,26C21,28 15,22 18,15C21,9 28,10 30,15"
    val diamond = "M0,-9L9,0L0,9L-9,0Z"

    fun hornPair(cx: Int, cy: Int, turn: Int) =
        "<g transform='translate($cx,$cy) rotate($turn)'>" +
            "<path d='$horn'/><path d='$horn' transform='scale(-1,1)'/>" +
            "</g>"

    // Одна и та же пара во всех четырёх углах — плитка сходится по краям.
    // Центральная развёрнута на 180°: узор перестаёт выглядеть штампом
    // из одинаковых строк.
    val corners = listOf(0 to 0, 220 to 0, 0 to 220, 220 to 220)
    val edges = listOf(110 to 0, 0 to 110, 220 to 110, 110 to 220)

    val svg = "<svg xmlns='http://www.w3.org/2000/svg' width='220' height='220' viewBox='0 0 220 220'>" +
        "<g fill='none' stroke='#000' stroke-width='2.2' stroke-linecap='round' stroke-linejoin='round'>" +
        hornPair(110, 110, 180) +
        corners.joinToString("") { (x, y) -> hornPair(x, y, 0) } +
        edges.joinToString("") { (x, y) -> "<path d='$diamond' transform='translate($x,$y)'/>" } +
        "</g></svg>"

    return "data:image/svg+xml," + svg
        .replace("#", "%23")
        .replace("<", "%3C")
        .replace(">", "%3E")
        .replace(" ", "%20")
}

/**
 * Стили публичной части партнёрского сайта: подключение и вход.
 *
 * Отдельно от [PS] (стили кабинета) намеренно: кабинет — рабочий
 * инструмент за прилавком, а это витрина, которую видят один раз и по
 * которой решают, работать с нами или нет. Поэтому здесь крупная
 * типографика, живой фон и стекло, а не плотные списки.
 *
 * Всё держится на тех же CSS-переменных, что и остальной сайт, поэтому
 * светлая тема получается сама и переключается тем же `data-theme`.
 */
object PSS : StyleSheet() {

    // ── Фон ──────────────────────────────────────────────────

    /**
     * Пятна света за контентом. Два больших радиальных градиента, которые
     * медленно дышат: страница перестаёт выглядеть как форма на плоском
     * фоне, но ничего не отвлекает — движение на грани заметности.
     */
    private val drift by keyframes {
        from {
            property("transform", "translate3d(0,0,0) scale(1)")
        }
        to {
            property("transform", "translate3d(4vw,-3vh,0) scale(1.18)")
        }
    }

    private val driftBack by keyframes {
        from {
            property("transform", "translate3d(0,0,0) scale(1.12)")
        }
        to {
            property("transform", "translate3d(-5vw,4vh,0) scale(1)")
        }
    }

    private val riseIn by keyframes {
        from {
            property("opacity", "0")
            property("transform", "translateY(18px)")
        }
        to {
            property("opacity", "1")
            property("transform", "translateY(0)")
        }
    }

    private val popIn by keyframes {
        from {
            property("opacity", "0")
            property("transform", "scale(.82)")
        }
        to {
            property("opacity", "1")
            property("transform", "scale(1)")
        }
    }

    private val drawCheck by keyframes {
        from { property("stroke-dashoffset", "40") }
        to { property("stroke-dashoffset", "0") }
    }

    val page by style {
        property("position", "relative")
        property("min-height", "100vh")
        property("background", Tok.bg)
        property("color", Tok.text)
        property("overflow-x", "clip")
    }

    /** Слой с пятнами. Под контентом и не ловит клики. */
    val glow by style {
        property("position", "fixed")
        property("inset", "0")
        property("z-index", "0")
        property("pointer-events", "none")
        property("overflow", "hidden")
    }

    val blob by style {
        property("position", "absolute")
        property("border-radius", "50%")
        property("filter", "blur(90px)")
        property("will-change", "transform")
    }

    val blobA by style {
        property("width", "clamp(340px,44vw,720px)")
        property("height", "clamp(340px,44vw,720px)")
        property("top", "-18vh")
        property("right", "-8vw")
        property("background", "radial-gradient(circle,rgba(16,185,129,.42),rgba(16,185,129,0) 68%)")
        property("animation", "${drift.name} 19s ${Tok.ease} infinite alternate")
    }

    val blobB by style {
        property("width", "clamp(300px,38vw,620px)")
        property("height", "clamp(300px,38vw,620px)")
        property("bottom", "-22vh")
        property("left", "-10vw")
        property("background", "radial-gradient(circle,rgba(45,212,191,.30),rgba(45,212,191,0) 70%)")
        property("animation", "${driftBack.name} 24s ${Tok.ease} infinite alternate")
    }

    /**
     * Орнамент на фоне: қошқар мүйіз — бараньи рога, самый узнаваемый
     * казахский мотив.
     *
     * Раньше здесь была техническая клетка — она читалась как миллиметровка
     * под формой и ничего не говорила о том, чей это продукт. Розетки
     * из четырёх рогов повторяются плиткой и уходят в фон почти на грани
     * различимости: орнамент должен угадываться, а не соревноваться
     * с заголовком.
     *
     * Два слоя вместо одного нарочно. Плитке нужна своя маска, растворению
     * к краям — своя, а складывать две маски в одном элементе умеет только
     * mask-composite, который в вебките называется иначе и ведёт себя
     * по-другому. Вложенность работает везде одинаково.
     */
    val ornamentFade by style {
        property("position", "absolute")
        property("inset", "0")
        property("mask-image", "radial-gradient(ellipse 100% 78% at 50% 0%,#000 22%,transparent 82%)")
        property("-webkit-mask-image", "radial-gradient(ellipse 100% 78% at 50% 0%,#000 22%,transparent 82%)")
    }

    val ornament by style {
        property("position", "absolute")
        property("inset", "0")
        // Цвет берётся из токена темы, а сам рисунок работает маской:
        // так орнамент сам перекрашивается в светлой теме.
        property("background-color", Tok.lineStrong)
        property("mask-image", "url(\"$ORNAMENT_TILE\")")
        property("-webkit-mask-image", "url(\"$ORNAMENT_TILE\")")
        property("mask-size", "215px 215px")
        property("-webkit-mask-size", "215px 215px")
        property("mask-repeat", "repeat")
        property("-webkit-mask-repeat", "repeat")
        property("opacity", ".75")
    }

    val content by style {
        property("position", "relative")
        property("z-index", "1")
    }

    // ── Шапка ────────────────────────────────────────────────

    val bar by style {
        property("position", "sticky")
        property("top", "0")
        property("z-index", "50")
        property("background", Tok.headerBg)
        property("backdrop-filter", "blur(20px) saturate(170%)")
        property("-webkit-backdrop-filter", "blur(20px) saturate(170%)")
        property("border-bottom", "1px solid ${Tok.line}")
    }

    val barIn by style {
        property("max-width", "1280px")
        property("margin", "0 auto")
        property("padding", "0 clamp(16px,4vw,40px)")
        property("height", "72px")
        property("display", "flex")
        property("align-items", "center")
        property("gap", "14px")
    }

    val barTag by style {
        property("font-size", "10.5px")
        property("font-weight", "800")
        property("letter-spacing", ".12em")
        property("text-transform", "uppercase")
        property("color", Tok.accent)
        property("background", Tok.surface2)
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "999px")
        property("padding", "5px 12px")
        property("white-space", "nowrap")
    }

    val spacer by style { property("flex", "1") }

    val barLink by style {
        property("font-size", "14px")
        property("font-weight", "700")
        property("color", Tok.textMuted)
        property("padding", "10px 14px")
        property("border-radius", "10px")
        property("cursor", "pointer")
        property("white-space", "nowrap")
        property("transition", "color .18s ${Tok.ease},background .18s ${Tok.ease}")
    }

    // ── Экран подключения ────────────────────────────────────

    val hero by style {
        property("max-width", "1280px")
        property("margin", "0 auto")
        property("padding", "clamp(28px,5vw,64px) clamp(16px,4vw,40px) 40px")
        property("display", "grid")
        property("grid-template-columns", "minmax(0,1.05fr) minmax(0,.95fr)")
        property("gap", "clamp(28px,4vw,64px)")
        property("align-items", "start")
    }

    /**
     * Левая колонка разрезана надвое не ради вёрстки, а ради телефона.
     *
     * На узком экране колонки схлопываются в одну, и если оставить блок
     * целым, форма уезжает под три экрана цифр и галочек. Заголовок нужен
     * до формы, остальное — после: сначала «что это», потом действие,
     * потом аргументы для тех, кто ещё думает.
     */
    val heroHead by style {
        property("grid-column", "1")
        property("grid-row", "1")
        property("padding-top", "18px")
        property("animation", "${riseIn.name} .6s ${Tok.ease} both")
    }

    val heroProof by style {
        property("grid-column", "1")
        property("grid-row", "2")
        property("animation", "${riseIn.name} .7s ${Tok.ease} both")
        property("animation-delay", ".12s")
    }

    val eyebrow by style {
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "9px")
        property("font-size", "12.5px")
        property("font-weight", "800")
        property("letter-spacing", ".04em")
        property("color", Tok.accent)
        property("background", "linear-gradient(135deg,rgba(16,185,129,.16),rgba(16,185,129,.04))")
        property("border", "1px solid rgba(16,185,129,.28)")
        property("border-radius", "999px")
        property("padding", "8px 16px 8px 12px")
    }

    val pulseDot by style {
        property("width", "8px")
        property("height", "8px")
        property("border-radius", "50%")
        property("background", Tok.green400)
        property("box-shadow", "0 0 0 0 rgba(52,211,153,.7)")
        property("animation", "${popIn.name} 1.8s ${Tok.ease} infinite alternate")
    }

    val heroTitle by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "clamp(38px,5.6vw,72px)")
        property("font-weight", "900")
        property("line-height", "1.02")
        property("letter-spacing", "-.035em")
        property("margin", "22px 0 0")
    }

    /** Ключевая фраза заголовка — градиентом, чтобы взгляд цеплялся за неё. */
    val heroAccent by style {
        property("background", "linear-gradient(105deg,${Tok.green300},${Tok.green500} 55%,#2DD4BF)")
        property("-webkit-background-clip", "text")
        property("background-clip", "text")
        property("color", "transparent")
    }

    val heroLead by style {
        property("margin", "22px 0 0")
        property("max-width", "30em")
        property("font-size", "clamp(15px,1.25vw,17.5px)")
        property("line-height", "1.65")
        property("color", Tok.textMuted)
    }

    /** Цифры под заголовком: три коротких факта вместо абзаца текста. */
    val figures by style {
        property("display", "grid")
        property("grid-template-columns", "repeat(3,minmax(0,1fr))")
        property("gap", "10px")
        property("margin-top", "34px")
        property("max-width", "540px")
    }

    val figure by style {
        property("background", "linear-gradient(160deg,${Tok.surface},transparent)")
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "18px")
        property("padding", "16px 16px 14px")
    }

    val figureNum by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "clamp(24px,2.4vw,32px)")
        property("font-weight", "900")
        property("letter-spacing", "-.03em")
        property("line-height", "1")
        // «3 мин» и «0 ₸» — единицы, а не два слова: перенос между ними
        // читается как обрыв.
        property("white-space", "nowrap")
    }

    val figureCap by style {
        property("margin-top", "7px")
        property("font-size", "12.5px")
        property("line-height", "1.45")
        property("color", Tok.textMuted)
    }

    val trust by style {
        property("display", "flex")
        property("flex-wrap", "wrap")
        property("gap", "8px 18px")
        property("margin-top", "28px")
    }

    val trustItem by style {
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "8px")
        property("font-size", "13.5px")
        property("color", Tok.textMuted)
    }

    val trustTick by style {
        property("width", "18px")
        property("height", "18px")
        property("flex", "none")
        property("border-radius", "50%")
        property("background", "rgba(16,185,129,.16)")
        property("color", Tok.green300)
        property("display", "inline-flex")
        property("align-items", "center")
        property("justify-content", "center")
    }

    // ── Карточка формы ───────────────────────────────────────

    val cardWrap by style {
        property("position", "relative")
        property("grid-column", "2")
        // Форма занимает обе строки правой колонки: она выше заголовка,
        // и делить её по строкам сетки нечем.
        property("grid-row", "1 / span 2")
        property("animation", "${riseIn.name} .7s ${Tok.ease} both")
        property("animation-delay", ".08s")
    }

    /**
     * Стеклянная карточка с градиентной рамкой в один пиксель. Рамка
     * рисуется псевдоэлементом с маской: обычный border такого перехода
     * не даёт, а два вложенных div ради этого — лишний слой в разметке.
     */
    val card by style {
        property("position", "relative")
        property("background", "color-mix(in srgb,${Tok.surface} 82%,transparent)")
        property("backdrop-filter", "blur(24px) saturate(160%)")
        property("-webkit-backdrop-filter", "blur(24px) saturate(160%)")
        property("border-radius", "28px")
        property("padding", "clamp(22px,2.6vw,34px)")
        property("box-shadow", "0 34px 80px -40px rgba(0,0,0,.75),0 2px 10px -6px rgba(0,0,0,.4)")
    }

    val cardTitle by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "clamp(22px,2.2vw,27px)")
        property("font-weight", "900")
        property("letter-spacing", "-.025em")
        property("margin", "0")
    }

    val cardSub by style {
        property("margin", "8px 0 0")
        property("font-size", "14px")
        property("line-height", "1.6")
        property("color", Tok.textMuted)
    }

    val textLink by style {
        property("color", Tok.accent)
        property("font-weight", "700")
        property("cursor", "pointer")
        property("border-bottom", "1px solid transparent")
    }

    // ── Шаги ─────────────────────────────────────────────────

    val steps by style {
        property("display", "flex")
        property("gap", "8px")
        property("margin", "26px 0 4px")
    }

    val stepBar by style {
        property("flex", "1")
        property("height", "4px")
        property("border-radius", "999px")
        property("background", Tok.surface2)
        property("overflow", "hidden")
        property("position", "relative")
    }

    val stepFill by style {
        property("position", "absolute")
        property("inset", "0")
        property("border-radius", "999px")
        property("background", "linear-gradient(90deg,${Tok.green500},${Tok.green300})")
        property("transform", "scaleX(0)")
        property("transform-origin", "left")
        property("transition", "transform .45s ${Tok.ease}")
    }

    val stepFillOn by style { property("transform", "scaleX(1)") }

    val stepMeta by style {
        property("display", "flex")
        property("align-items", "baseline")
        property("justify-content", "space-between")
        property("gap", "12px")
        property("margin-top", "14px")
    }

    val stepName by style {
        property("font-size", "12px")
        property("font-weight", "800")
        property("letter-spacing", ".1em")
        property("text-transform", "uppercase")
        property("color", Tok.textDim)
    }

    // ── Поля ─────────────────────────────────────────────────

    val form by style {
        property("display", "grid")
        property("gap", "12px")
        property("margin-top", "22px")
    }

    val pair by style {
        property("display", "grid")
        property("grid-template-columns", "1fr 1fr")
        property("gap", "12px")
    }

    // ── Выбор из вариантов ───────────────────────────────────

    /**
     * Заголовок группы чипов. Справа — подсказка, что выбор не один:
     * без неё человек кликает первую подходящую категорию и идёт дальше,
     * а пекарня с кофейней теряет половину выдачи.
     */
    val chipHead by style {
        property("display", "flex")
        property("align-items", "baseline")
        property("justify-content", "space-between")
        property("gap", "12px")
        property("margin", "6px 0 10px")
    }

    val chipCounter by style {
        property("font-size", "12px")
        property("font-weight", "600")
        property("color", Tok.textDim)
        property("text-align", "right")
    }

    val chipGrid by style {
        property("display", "flex")
        property("flex-wrap", "wrap")
        property("gap", "8px")
    }

    val chip by style {
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "8px")
        property("height", "44px")
        property("padding", "0 15px")
        property("border-radius", "13px")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.bgElev)
        property("color", Tok.textMuted)
        property("font-size", "14px")
        property("font-weight", "700")
        property("cursor", "pointer")
        property("transition", "all .16s ${Tok.ease}")
    }

    val chipOn by style {
        property("background", "linear-gradient(135deg,rgba(16,185,129,.20),rgba(16,185,129,.07))")
        property("border-color", "rgba(16,185,129,.55)")
        property("color", Tok.text)
    }

    // ── Кнопки ───────────────────────────────────────────────

    val actions by style {
        property("display", "flex")
        property("gap", "10px")
        property("margin-top", "22px")
    }

    val btn by style {
        property("height", "56px")
        property("padding", "0 26px")
        property("border-radius", "16px")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.surface2)
        property("color", Tok.text)
        property("font-size", "15px")
        property("font-weight", "800")
        property("cursor", "pointer")
        property("display", "inline-flex")
        property("align-items", "center")
        property("justify-content", "center")
        property("gap", "9px")
        property("white-space", "nowrap")
        property("transition", "all .18s ${Tok.ease}")
    }

    val btnPrimary by style {
        property("flex", "1")
        property("border-color", "transparent")
        property("background", "linear-gradient(120deg,${Tok.green500},${Tok.green400} 60%,${Tok.green300})")
        property("color", "#04140F")
        property("box-shadow", "0 16px 34px -18px rgba(16,185,129,.9)")
    }

    val btnGhost by style {
        property("background", "transparent")
        property("color", Tok.textMuted)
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
        property("font-size", "12.5px")
        property("line-height", "1.55")
        property("color", Tok.textDim)
        property("text-align", "center")
    }

    // ── Ошибка и успех ───────────────────────────────────────

    val alert by style {
        property("margin-top", "16px")
        property("border-radius", "14px")
        property("padding", "13px 16px")
        property("font-size", "13.5px")
        property("line-height", "1.5")
        property("background", "rgba(248,113,113,.14)")
        property("color", "#FECACA")
        property("border", "1px solid rgba(248,113,113,.25)")
    }

    val done by style {
        property("text-align", "center")
        property("padding", "12px 0 6px")
    }

    val doneMark by style {
        property("width", "84px")
        property("height", "84px")
        property("margin", "0 auto 22px")
        property("border-radius", "50%")
        property("background", "linear-gradient(140deg,rgba(16,185,129,.28),rgba(16,185,129,.08))")
        property("border", "1px solid rgba(16,185,129,.4)")
        property("color", Tok.green300)
        property("display", "flex")
        property("align-items", "center")
        property("justify-content", "center")
        property("animation", "${popIn.name} .5s ${Tok.ease} both")
    }

    val ticket by style {
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "10px")
        property("margin-top", "18px")
        property("padding", "12px 18px")
        property("border-radius", "14px")
        property("background", Tok.surface2)
        property("border", "1px dashed ${Tok.lineStrong}")
        property("font-family", Tok.fontDisplay)
        property("font-size", "20px")
        property("font-weight", "900")
        property("letter-spacing", ".08em")
    }

    /** Что будет дальше — три шага с линией слева. */
    val timeline by style {
        property("margin", "26px 0 0")
        property("padding", "0 0 0 26px")
        property("border-left", "1px solid ${Tok.line}")
        property("display", "grid")
        property("gap", "18px")
        property("text-align", "left")
    }

    val timeStep by style {
        property("position", "relative")
    }

    val timeDot by style {
        property("position", "absolute")
        property("left", "-33px")
        property("top", "3px")
        property("width", "14px")
        property("height", "14px")
        property("border-radius", "50%")
        property("background", Tok.bg)
        property("border", "2px solid ${Tok.lineStrong}")
    }

    val timeDotOn by style {
        property("border-color", Tok.green400)
        property("background", Tok.green400)
    }

    val timeTitle by style {
        property("font-size", "14.5px")
        property("font-weight", "800")
    }

    val timeSub by style {
        property("margin-top", "4px")
        property("font-size", "13px")
        property("line-height", "1.5")
        property("color", Tok.textMuted)
    }

    // ── Нижние секции лендинга ───────────────────────────────

    val section by style {
        property("max-width", "1280px")
        property("margin", "0 auto")
        property("padding", "clamp(48px,7vw,96px) clamp(16px,4vw,40px) 0")
    }

    val sectionHead by style {
        property("max-width", "660px")
        property("margin-bottom", "34px")
    }

    val h2 by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "clamp(26px,3.4vw,42px)")
        property("font-weight", "900")
        property("letter-spacing", "-.03em")
        property("line-height", "1.1")
        property("margin", "0")
    }

    val sectionLead by style {
        property("margin", "14px 0 0")
        property("font-size", "15.5px")
        property("line-height", "1.65")
        property("color", Tok.textMuted)
    }

    val cardsGrid by style {
        property("display", "grid")
        property("grid-template-columns", "repeat(auto-fit,minmax(260px,1fr))")
        property("gap", "14px")
    }

    val featureCard by style {
        property("position", "relative")
        property("background", "linear-gradient(165deg,${Tok.surface},color-mix(in srgb,${Tok.surface} 40%,transparent))")
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "22px")
        property("padding", "26px 24px 24px")
        property("overflow", "hidden")
        property("transition", "transform .22s ${Tok.ease},border-color .22s ${Tok.ease}")
    }

    val featureIcon by style {
        property("width", "46px")
        property("height", "46px")
        property("border-radius", "14px")
        property("background", "linear-gradient(140deg,rgba(16,185,129,.22),rgba(16,185,129,.06))")
        property("border", "1px solid rgba(16,185,129,.24)")
        property("color", Tok.green300)
        property("display", "flex")
        property("align-items", "center")
        property("justify-content", "center")
        property("margin-bottom", "18px")
    }

    val featureTitle by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "18.5px")
        property("font-weight", "800")
        property("letter-spacing", "-.01em")
    }

    val featureText by style {
        property("margin", "9px 0 0")
        property("font-size", "14px")
        property("line-height", "1.6")
        property("color", Tok.textMuted)
    }

    /** Номер шага в «как это работает» — крупной цифрой на фоне карточки. */
    val stepNum by style {
        property("position", "absolute")
        property("right", "16px")
        property("top", "6px")
        property("font-family", Tok.fontDisplay)
        property("font-size", "72px")
        property("font-weight", "900")
        property("line-height", "1")
        property("color", Tok.text)
        property("opacity", ".06")
    }

    // ── Калькулятор выручки ──────────────────────────────────

    val calc by style {
        property("display", "grid")
        property("grid-template-columns", "minmax(0,1fr) minmax(0,.85fr)")
        property("gap", "clamp(20px,3vw,42px)")
        property("align-items", "center")
        property("background", "linear-gradient(150deg,${Tok.surface},color-mix(in srgb,${Tok.surface} 35%,transparent))")
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "28px")
        property("padding", "clamp(22px,3vw,38px)")
    }

    val slider by style {
        property("width", "100%")
        property("height", "6px")
        property("margin", "18px 0 4px")
        property("appearance", "none")
        property("-webkit-appearance", "none")
        property("border-radius", "999px")
        property("background", Tok.surface2)
        property("outline", "none")
        property("cursor", "pointer")
    }

    val calcOut by style {
        property("background", "linear-gradient(150deg,${Tok.green900},#0B3B2E)")
        property("border", "1px solid rgba(110,231,183,.22)")
        property("border-radius", "22px")
        property("padding", "26px")
        property("color", "#EAFBF4")
        property("text-align", "center")
    }

    /**
     * Итог калькулятора.
     *
     * Цифры моноширинные, а строки под ними — фиксированной высоты.
     * Пропорциональные цифры разной ширины заставляли всё число дёргаться
     * при каждом шаге ползунка, а подпись то в одну строку, то в две —
     * прыгать всю карточку. Тянуть ползунок при этом было физически
     * неприятно.
     */
    val calcNum by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "clamp(34px,4.4vw,52px)")
        property("font-weight", "900")
        property("letter-spacing", "-.035em")
        property("line-height", "1.05")
        property("font-variant-numeric", "tabular-nums")
        property("font-feature-settings", "\"tnum\" 1")
        property("white-space", "nowrap")
        property("background", "linear-gradient(100deg,#A7F3D0,#6EE7B7 60%,#5EEAD4)")
        property("-webkit-background-clip", "text")
        property("background-clip", "text")
        property("color", "transparent")
    }

    val calcCap by style {
        property("margin-top", "10px")
        property("font-size", "13.5px")
        property("line-height", "1.55")
        property("color", "rgba(234,251,244,.72)")
        property("font-variant-numeric", "tabular-nums")
        // Две строки зарезервированы всегда: иначе переход «одна строка →
        // две» двигает всё, что ниже.
        property("min-height", "2.6em")
    }

    /** Значение под ползунком: своя колонка фиксированной ширины. */
    val sliderValue by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "22px")
        property("font-weight", "900")
        property("letter-spacing", "-.02em")
        property("font-variant-numeric", "tabular-nums")
        property("font-feature-settings", "\"tnum\" 1")
        property("white-space", "nowrap")
        property("text-align", "right")
        property("min-width", "7ch")
    }

    // ── Вопросы ──────────────────────────────────────────────

    val faq by style {
        property("display", "grid")
        property("gap", "10px")
        property("max-width", "860px")
    }

    val faqItem by style {
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "18px")
        property("background", Tok.surface)
        property("overflow", "hidden")
    }

    val faqBtn by style {
        property("width", "100%")
        property("display", "flex")
        property("align-items", "center")
        property("gap", "16px")
        property("padding", "20px 22px")
        property("text-align", "left")
        property("font-size", "15.5px")
        property("font-weight", "700")
        property("cursor", "pointer")
    }

    val faqSign by style {
        property("flex", "none")
        property("margin-left", "auto")
        property("color", Tok.textDim)
        property("transition", "transform .22s ${Tok.ease}")
    }

    val faqSignOn by style { property("transform", "rotate(180deg)") }

    val faqBody by style {
        property("padding", "0 22px 22px")
        property("font-size", "14.5px")
        property("line-height", "1.65")
        property("color", Tok.textMuted)
        property("max-width", "70ch")
    }

    // ── Подвал ───────────────────────────────────────────────

    val footer by style {
        property("max-width", "1280px")
        property("margin", "clamp(56px,8vw,110px) auto 0")
        property("padding", "28px clamp(16px,4vw,40px) 44px")
        property("border-top", "1px solid ${Tok.line}")
        property("display", "flex")
        property("flex-wrap", "wrap")
        property("align-items", "center")
        property("gap", "14px 26px")
        property("font-size", "13.5px")
        property("color", Tok.textMuted)
    }

    // ── Вход по SMS ──────────────────────────────────────────

    val loginWrap by style {
        property("max-width", "520px")
        property("margin", "0 auto")
        property("padding", "clamp(40px,8vh,90px) clamp(16px,4vw,24px) 60px")
        property("animation", "${riseIn.name} .5s ${Tok.ease} both")
    }

    val resend by style {
        property("margin-top", "16px")
        property("text-align", "center")
        property("font-size", "13.5px")
        property("color", Tok.textMuted)
    }

    // ── Ховеры, фокус, адаптив ───────────────────────────────

    init {
        selector(".$chip:hover") style { property("border-color", Tok.lineStrong) }
        selector(".$btn:hover") style { property("border-color", Tok.lineStrong) }
        selector(".$btnPrimary:hover") style {
            property("filter", "brightness(1.06)")
            property("border-color", "transparent")
        }
        selector(".$btn:disabled") style {
            property("opacity", ".45")
            property("cursor", "not-allowed")
        }
        selector(".$barLink:hover") style { property("color", Tok.text) }
        selector(".$textLink:hover") style { property("border-bottom-color", "currentColor") }
        selector(".$featureCard:hover") style {
            property("transform", "translateY(-3px)")
            property("border-color", Tok.lineStrong)
        }
        selector(".$doneMark path") style {
            property("stroke-dasharray", "40")
            property("animation", "${drawCheck.name} .55s ${Tok.ease} .2s both")
        }

        // Бегунок ползунка описан в index.html, а не здесь.
        //
        // Compose вставляет правила через insertRule, и браузер бросает
        // исключение на любом псевдоэлементе, которого не знает:
        // ::-moz-range-thumb роняет Chrome, ::-webkit-slider-thumb — Firefox.
        // Исключение прерывает применение композиции целиком — вместе с ним
        // пропадали все иконки на странице. В <style> невалидное правило
        // молча отбрасывается, поэтому вендорным селекторам место там.

        media(mediaMaxWidth(980.px)) {
            at(".$hero") { property("grid-template-columns", "minmax(0,1fr)"); property("gap", "26px") }
            // Сетка в одну колонку: порядок задаём явно, иначе строки
            // остаются от десктопной раскладки и форма прыгает вверх.
            at(".$heroHead") { property("grid-column", "1"); property("grid-row", "auto") }
            at(".$cardWrap") { property("grid-column", "1"); property("grid-row", "auto") }
            at(".$heroProof") { property("grid-column", "1"); property("grid-row", "auto") }
            at(".$calc") { property("grid-template-columns", "minmax(0,1fr)") }
        }

        media(mediaMaxWidth(620.px)) {
            at(".$pair") { property("grid-template-columns", "minmax(0,1fr)") }
            at(".$figures") { property("grid-template-columns", "minmax(0,1fr)") }
            at(".$figure") { property("display", "flex"); property("align-items", "baseline"); property("gap", "12px") }
            at(".$figureCap") { property("margin-top", "0") }
            at(".$card") { property("padding", "20px 18px") }
            at(".$barTag") { property("display", "none") }
            // Логотип в узкой шапке ломался на «arqyt / App». Кегль меняем
            // на локапе целиком: знак привязан к нему в em и ужмётся сам.
            at(".${com.sarqyt.web.S.logo}") { property("font-size", "21px") }
            at(".${com.sarqyt.web.S.logoWord}") { property("white-space", "nowrap") }
            at(".$barIn") {
                property("gap", "8px")
                property("height", "64px")
                property("padding", "0 14px")
            }
            // «Войти в кабинет» вылезало за правый край: на 390px строке
            // шапки не хватало восемнадцати пикселей, и половина слова
            // уходила под обрез.
            at(".$barLink") { property("font-size", "13px"); property("padding", "8px 10px") }
            at(".$actions") { property("flex-direction", "column-reverse") }
            // На телефоне кнопка — главное действие экрана и палец
            // целится в неё вслепую, поэтому она во всю ширину и ростом
            // с поле ввода. 56px рядом с полями по 62px выглядели так,
            // будто «Далее» здесь на всякий случай.
            at(".$btn") {
                property("width", "100%")
                // `flex: 1` у главной кнопки задумано для ряда из двух:
                // в колонке это флекс-база 0 по главной оси, и она
                // перебивает height — кнопка съёживалась до высоты
                // текста, 21px вместо 56. Поэтому здесь флекс снимаем.
                property("flex", "0 0 auto")
                property("height", "62px")
                property("border-radius", "18px")
                property("font-size", "16px")
            }
        }

        /*
         * На узких телефонах из шапки уходит переключатель темы.
         *
         * Он удобен, но не обязателен: сайт и без него следует системной
         * настройке, а вход в кабинет — единственное, зачем сюда приходит
         * владелец заведения, и он не должен обрезаться ради кнопки-луны.
         */
        media(mediaMaxWidth(430.px)) {
            at(".$barIn .${com.sarqyt.web.S.iconBtn}") { property("display", "none") }
        }

        // Уважаем системную настройку: анимации фона и появления выключаются.
        media(CSSMediaQuery.Raw("prefers-reduced-motion: reduce")) {
            at("*") { property("animation-duration", ".01ms !important") }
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
