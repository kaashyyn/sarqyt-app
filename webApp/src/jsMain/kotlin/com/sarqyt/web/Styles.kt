package com.sarqyt.web

import org.jetbrains.compose.web.css.*

/**
 * Дизайн-токены Sarqyt App. Значения совпадают с палитрой Compose-приложения
 * (см. shared/.../ui/theme/Theme.kt), поэтому сайт и приложение выглядят одинаково.
 *
 * Цвета вынесены в CSS-переменные: тема переключается одним атрибутом
 * `data-theme` на <html>, без перерисовки дерева.
 */
object Tok {
    /**
     * Зелёный фирменного знака. Отдельно от палитры интерфейса: та
     * построена на изумрудном, а знак пришёл из макета со своим,
     * более приглушённым — подгонять его под UI значит рисовать
     * не тот логотип.
     */
    const val brand = "#5F9774"

    const val green300 = "#6EE7B7"
    const val green400 = "#34D399"
    const val green500 = "#10B981"
    const val green600 = "#059669"
    const val green900 = "#064E3B"

    const val bg = "var(--sq-bg)"
    const val bgElev = "var(--sq-bg-elev)"
    const val surface = "var(--sq-surface)"
    const val surface2 = "var(--sq-surface-2)"
    const val line = "var(--sq-line)"
    const val lineStrong = "var(--sq-line-strong)"
    const val text = "var(--sq-text)"
    const val textMuted = "var(--sq-text-muted)"
    const val textDim = "var(--sq-text-dim)"
    const val headerBg = "var(--sq-header-bg)"
    const val accent = "var(--sq-accent)"
    const val shadow = "var(--sq-shadow)"

    const val ease = "cubic-bezier(.4,0,.2,1)"
    const val shell = "1440px"
    const val gutter = "clamp(16px,4vw,56px)"
    const val fontUi = "Inter,system-ui,-apple-system,'Segoe UI',sans-serif"
    const val fontDisplay = "Urbanist,Inter,sans-serif"
}

object S : StyleSheet() {

    // ── Сброс, токены, базовая типографика ───────────────────

    init {
        rule("*,*::before,*::after") { property("box-sizing", "border-box") }

        rule("html[data-theme='dark']") {
            property("--sq-bg", "#07100D")
            property("--sq-bg-elev", "#0E1A16")
            property("--sq-surface", "#12211C")
            property("--sq-surface-2", "#182C25")
            property("--sq-line", "rgba(255,255,255,.09)")
            property("--sq-line-strong", "rgba(255,255,255,.18)")
            property("--sq-text", "#ECF6F1")
            property("--sq-text-muted", "#8FA69C")
            property("--sq-text-dim", "#63776E")
            property("--sq-header-bg", "rgba(7,16,13,.82)")
            property("--sq-accent", Tok.green400)
            property("--sq-shadow", "0 18px 40px -18px rgba(0,0,0,.85)")
        }
        rule("html[data-theme='light']") {
            property("--sq-bg", "#F6F9F7")
            property("--sq-bg-elev", "#FFFFFF")
            property("--sq-surface", "#FFFFFF")
            property("--sq-surface-2", "#ECFDF5")
            property("--sq-line", "rgba(6,78,59,.10)")
            property("--sq-line-strong", "rgba(6,78,59,.22)")
            property("--sq-text", "#0B1F18")
            property("--sq-text-muted", "#5B7268")
            property("--sq-text-dim", "#8AA096")
            property("--sq-header-bg", "rgba(246,249,247,.85)")
            property("--sq-accent", Tok.green600)
            property("--sq-shadow", "0 18px 40px -22px rgba(6,78,59,.35)")
        }

        rule("html") { property("scroll-behavior", "smooth") }
        rule("body") {
            property("margin", "0")
            property("background", Tok.bg)
            property("color", Tok.text)
            property("font-family", Tok.fontUi)
            property("-webkit-font-smoothing", "antialiased")
            property("transition", "background .3s ${Tok.ease},color .3s ${Tok.ease}")
        }
        rule("img") { property("display", "block"); property("max-width", "100%") }
        rule("button") {
            property("font", "inherit")
            property("color", "inherit")
            property("background", "none")
            property("border", "0")
            property("cursor", "pointer")
        }
        rule("a") { property("color", "inherit"); property("text-decoration", "none") }
        rule("h1,h2,h3,h4") {
            property("font-family", Tok.fontDisplay)
            property("margin", "0")
            property("letter-spacing", "-.02em")
        }
        rule(":focus-visible") {
            property("outline", "2px solid ${Tok.green400}")
            property("outline-offset", "3px")
            property("border-radius", "8px")
        }
    }

    // ── Раскладка ────────────────────────────────────────────

    val shell by style {
        property("max-width", Tok.shell)
        property("margin", "0 auto")
        property("padding-inline", Tok.gutter)
    }

    val noBar by style {
        property("scrollbar-width", "none")
        property("-ms-overflow-style", "none")
    }

    val section by style { property("margin-top", "58px") }

    // ── Логотип ──────────────────────────────────────────────

    /**
     * Локап логотипа: знак работает буквой «s», дальше идёт «arqyt App».
     *
     * Пропорции сняты с фирменного макета и заданы в em от кегля слова,
     * который живёт здесь: так знак и надпись остаются в одном масштабе,
     * а узкой шапке достаточно поменять один `font-size`.
     *
     * Выравнивание по базовой линии, а не по центру: в макете пакет стоит
     * на строке и выступает под неё ровно на 20,5% своей высоты.
     */
    val logo by style {
        property("display", "inline-flex")
        property("align-items", "baseline")
        property("gap", "0")
        property("font-size", "27px")
        // Знак стоит на базовой линии слова и рассчитан ровно на одну
        // строку: перенос ломает не вёрстку строки, а сам знак.
        property("white-space", "nowrap")
    }

    val logoMark by style {
        // 1.744em — высота пакета в макете относительно высоты надписи
        // с выносами (1.836 её высоты, а сама она 0.95 кегля).
        property("width", "1.744em")
        property("height", "1.744em")
        property("flex", "none")
        // Знак садится низом ровно на базовую линию слова — её задаёт
        // вложенный <svg>. В фирменном макете пакет ещё и свисает под
        // строку, но в шапке под ним идёт подпись, и свисающий знак на неё
        // ложился, поэтому здесь он стоит на строке.
        // Тень мягче прежней: она рисовалась под плашку-squircle, а у знака
        // с прозрачными вырезами сильное свечение лезло сквозь ручку и лист.
        property("filter", "drop-shadow(0 3px 8px rgba(0,0,0,.35))")
    }

    val logoWord by style {
        property("position", "relative")
        property("white-space", "nowrap")
        // Бокс знака квадратный, а пакет занимает 84% его ширины — справа
        // остаётся воздух. Отступ съедает его, оставляя тот же волосяной
        // зазор до «arqyt», что и в макете.
        property("margin-left", "-.131em")
        property("font-family", Tok.fontDisplay)
        property("font-weight", "900")
        property("font-size", "1em")
        property("letter-spacing", "-.055em")
        property("line-height", "1")
        property("background", "linear-gradient(96deg,${Tok.green300},${Tok.green500} 55%,${Tok.green600})")
        property("-webkit-background-clip", "text")
        property("background-clip", "text")
        property("color", "transparent")
    }

    /** Акцентная точка над «y» — фирменный знак леттеринга. */
    val logoDot by style {
        property("position", "absolute")
        property("right", ".407em")
        property("top", "-.111em")
        property("width", ".222em")
        property("height", ".222em")
        property("border-radius", "50%")
        property("background", Tok.green400)
        property("box-shadow", "0 0 10px ${Tok.green400}")
    }

    /**
     * Видно только скринридеру.
     *
     * Нужно логотипу: на экране написано «arqyt App» — первую букву
     * рисует знак, — и вслух это прочиталось бы как «аркыт».
     */
    val srOnly by style {
        property("position", "absolute")
        property("width", "1px")
        property("height", "1px")
        property("padding", "0")
        property("margin", "-1px")
        property("overflow", "hidden")
        property("clip-path", "inset(50%)")
        property("white-space", "nowrap")
        property("border", "0")
    }

    val logoSub by style {
        property("font-family", Tok.fontDisplay)
        property("font-weight", "700")
        property("font-size", "9.5px")
        property("letter-spacing", ".26em")
        property("text-transform", "uppercase")
        property("color", Tok.textDim)
        property("margin-top", "3px")
    }

    // ── Шапка ────────────────────────────────────────────────

    val header by style {
        property("position", "sticky")
        property("top", "0")
        property("z-index", "60")
        property("background", Tok.headerBg)
        property("backdrop-filter", "blur(18px) saturate(160%)")
        property("-webkit-backdrop-filter", "blur(18px) saturate(160%)")
        property("border-bottom", "1px solid ${Tok.line}")
    }

    val headerIn by style {
        property("display", "flex")
        property("align-items", "center")
        property("gap", "14px")
        property("height", "76px")
    }

    val brandBlock by style {
        property("display", "flex")
        property("flex-direction", "column")
        property("justify-content", "center")
        property("margin-right", "6px")
        // Локап не сжимается соседями по шапке. В тесной строке — в кабинете
        // партнёра рядом стоит плашка «Кабинет партнёра» — флексбокс ужимал
        // блок, слово переносилось на вторую строку, и знак-пакет ложился
        // прямо на неё: получалось «arqyt» с «App» под ним и пакетом поверх.
        property("flex", "none")
        /*
         * Локап приподнят на два пикселя.
         *
         * Блок центрируется по высоте вместе с подписью, но глаз считает
         * серединой само слово — подпись из разрежённых капителей весит
         * меньше. Из-за этого логотип казался осевшим относительно
         * соседних плашек, хотя геометрически стоял ровно.
         */
        property("transform", "translateY(-2px)")
    }

    val pill by style {
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "9px")
        property("height", "44px")
        property("padding", "0 16px")
        property("border-radius", "999px")
        property("background", Tok.surface)
        property("border", "1px solid ${Tok.line}")
        property("font-size", "14px")
        property("font-weight", "600")
        property("white-space", "nowrap")
        property("transition", "border-color .2s ${Tok.ease},background .2s ${Tok.ease}")
    }

    val chev by style { property("transition", "transform .2s ${Tok.ease}") }
    val chevOpen by style { property("transform", "rotate(180deg)") }

    val search by style {
        property("flex", "1")
        property("max-width", "560px")
        property("margin-inline", "auto")
        property("position", "relative")
    }

    val searchInput by style {
        property("width", "100%")
        property("height", "48px")
        property("border-radius", "999px")
        property("padding", "0 20px 0 50px")
        property("background", Tok.surface)
        property("border", "1px solid ${Tok.line}")
        property("color", Tok.text)
        property("font-size", "15px")
        property("font-family", "inherit")
        property("transition", "border-color .2s ${Tok.ease},box-shadow .2s ${Tok.ease}")
    }

    val searchIcon by style {
        property("position", "absolute")
        property("left", "18px")
        property("top", "50%")
        property("transform", "translateY(-50%)")
        property("color", Tok.textDim)
        property("pointer-events", "none")
        property("display", "flex")
    }

    /** Крестик в поле поиска. Появляется только когда есть что стирать. */
    val searchClear by style {
        property("position", "absolute")
        property("right", "8px")
        property("top", "50%")
        property("transform", "translateY(-50%)")
        property("width", "32px")
        property("height", "32px")
        property("border-radius", "50%")
        property("display", "inline-flex")
        property("align-items", "center")
        property("justify-content", "center")
        property("color", Tok.textMuted)
        property("cursor", "pointer")
    }

    val iconBtn by style {
        property("width", "44px")
        property("height", "44px")
        property("border-radius", "999px")
        property("display", "grid")
        property("place-items", "center")
        property("background", Tok.surface)
        property("border", "1px solid ${Tok.line}")
        property("transition", "border-color .2s ${Tok.ease},transform .15s ${Tok.ease}")
    }

    val iconBtnSm by style {
        property("width", "36px")
        property("height", "36px")
    }

    val cartWrap by style { property("position", "relative") }

    val cartBadge by style {
        property("position", "absolute")
        property("top", "-4px")
        property("right", "-4px")
        property("min-width", "20px")
        property("height", "20px")
        property("padding", "0 5px")
        property("border-radius", "999px")
        property("background", Tok.green500)
        property("color", "#04140F")
        property("font-size", "11px")
        property("font-weight", "800")
        property("display", "grid")
        property("place-items", "center")
        property("border", "2px solid ${Tok.bg}")
    }

    val btnPrimary by style {
        property("display", "grid")
        property("place-items", "center")
        property("height", "44px")
        property("padding", "0 22px")
        property("border-radius", "999px")
        property("background", "linear-gradient(135deg,${Tok.green400},${Tok.green600})")
        property("color", "#04140F")
        property("font-weight", "800")
        property("font-size", "14px")
        property("white-space", "nowrap")
        property("box-shadow", "0 8px 22px -10px rgba(16,185,129,.9)")
        property("transition", "transform .15s ${Tok.ease},box-shadow .2s ${Tok.ease}")
    }

    // ── Выпадающее меню городов ──────────────────────────────

    val dropdown by style { property("position", "relative") }

    val menu by style {
        property("position", "absolute")
        property("top", "calc(100% + 10px)")
        property("left", "0")
        property("width", "280px")
        property("background", Tok.bgElev)
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "16px")
        property("box-shadow", Tok.shadow)
        property("padding", "8px")
        property("z-index", "70")
        // Не шире экрана: список городов на 390px упирался в правый край.
        property("max-width", "calc(100vw - 24px)")
        property("opacity", "0")
        property("transform", "translateY(-8px) scale(.98)")
        property("pointer-events", "none")
        property("transition", "opacity .18s ${Tok.ease},transform .18s ${Tok.ease}")
    }

    val menuOpen by style {
        property("opacity", "1")
        property("transform", "none")
        property("pointer-events", "auto")
    }

    /**
     * Меню языка висит у правого края шапки, поэтому раскрывается влево:
     * городское меню прибито к `left: 0` и с этой позиции уехало бы
     * за край экрана. Оно же и уже — в строке всего одно слово.
     */
    val menuRight by style {
        property("left", "auto")
        property("right", "0")
        property("width", "210px")
    }

    val menuTitle by style {
        property("font-size", "11px")
        property("font-weight", "700")
        property("letter-spacing", ".12em")
        property("text-transform", "uppercase")
        property("color", Tok.textDim)
        property("padding", "8px 12px 6px")
    }

    val menuItem by style {
        property("display", "flex")
        property("align-items", "center")
        property("gap", "12px")
        property("width", "100%")
        property("padding", "11px 12px")
        property("border-radius", "12px")
        property("text-align", "left")
        property("transition", "background .15s ${Tok.ease}")
    }

    val menuItemActive by style {
        property("background", Tok.surface2)
        property("color", Tok.accent)
    }

    /** Монограмма города вместо эмодзи: «Ал», «Ас», «Шы», «Қа». */
    val cityMark by style {
        property("flex", "none")
        property("width", "34px")
        property("height", "34px")
        property("border-radius", "11px")
        property("display", "grid")
        property("place-items", "center")
        property("background", Tok.surface2)
        property("border", "1px solid ${Tok.line}")
        property("font-family", Tok.fontDisplay)
        property("font-size", "13px")
        property("font-weight", "800")
        property("letter-spacing", ".01em")
        property("color", Tok.textMuted)
        property("transition", "background .15s ${Tok.ease},color .15s ${Tok.ease}")
    }

    val cityMarkOn by style {
        property("background", "linear-gradient(150deg,${Tok.green300},${Tok.green500})")
        property("border-color", "transparent")
        property("color", "#04140F")
    }

    // ── Заголовки секций и стрелки прокрутки ─────────────────

    val railHead by style {
        property("display", "flex")
        property("align-items", "flex-end")
        property("justify-content", "space-between")
        property("gap", "16px")
        property("margin-bottom", "18px")
    }

    val h2 by style {
        property("font-size", "clamp(20px,2.2vw,26px)")
        property("font-weight", "800")
    }

    val sub by style {
        property("font-size", "14px")
        property("color", Tok.textMuted)
        property("margin", "4px 0 0")
    }

    val railNav by style {
        property("display", "flex")
        property("gap", "8px")
        property("flex", "none")
    }

    val navBtn by style {
        property("width", "40px")
        property("height", "40px")
        property("border-radius", "999px")
        property("display", "grid")
        property("place-items", "center")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.surface)
        property("transition", "background .2s ${Tok.ease},border-color .2s ${Tok.ease},opacity .2s ${Tok.ease}")
    }

    val linkAll by style {
        property("font-size", "14px")
        property("font-weight", "700")
        property("color", Tok.accent)
    }

    val rail by style {
        property("display", "flex")
        property("gap", "14px")
        property("overflow-x", "auto")
        property("scroll-behavior", "smooth")
        property("padding-bottom", "4px")
    }

    // ── Категории ────────────────────────────────────────────

    val cat by style {
        property("flex", "none")
        property("width", "132px")
        property("text-align", "center")
    }

    val catTile by style {
        property("position", "relative")
        property("overflow", "hidden")
        property("height", "112px")
        property("border-radius", "16px")
        property("display", "grid")
        property("place-items", "center")
        property("line-height", "1")
        property("border", "1px solid ${Tok.line}")
        property("transition", "transform .25s ${Tok.ease},border-color .25s ${Tok.ease}")
    }

    /**
     * Иконка на плитке категории: белая с лёгкой тенью, чтобы контур не
     * растворялся на светлой части градиента.
     */
    val catIcon by style {
        property("color", "#fff")
        property("opacity", ".95")
        property("filter", "drop-shadow(0 2px 6px rgba(0,0,0,.35))")
    }

    val catName by style {
        property("display", "block")
        property("margin-top", "10px")
        property("font-size", "13.5px")
        property("font-weight", "600")
        property("line-height", "1.3")
    }

    // ── Баннеры ──────────────────────────────────────────────

    val banners by style { property("margin-top", "34px") }

    val bannerTrack by style {
        property("display", "grid")
        property("grid-template-columns", "repeat(2,1fr)")
        property("gap", "20px")
    }

    val banner by style {
        property("position", "relative")
        property("isolation", "isolate")
        property("overflow", "hidden")
        property("border-radius", "24px")
        property("border", "1px solid ${Tok.line}")
        property("min-height", "280px")
        property("padding", "38px 40px")
        property("display", "flex")
        property("flex-direction", "column")
        property("justify-content", "center")
    }

    val bannerImg by style {
        property("position", "absolute")
        property("inset", "0")
        property("z-index", "-1")
        property("opacity", ".34")
        property("background-position", "center")
        property("background-size", "cover")
        property("background-repeat", "no-repeat")
    }

    val bannerTag by style {
        property("align-self", "flex-start")
        property("font-size", "11px")
        property("font-weight", "800")
        property("letter-spacing", ".14em")
        property("text-transform", "uppercase")
        property("padding", "7px 12px")
        property("border-radius", "999px")
        property("background", "rgba(255,255,255,.14)")
        property("color", "#DFFCEF")
        property("backdrop-filter", "blur(6px)")
    }

    val bannerTitle by style {
        property("margin-top", "16px")
        property("font-size", "clamp(26px,3vw,38px)")
        property("font-weight", "900")
        property("color", "#fff")
        property("max-width", "15ch")
        property("line-height", "1.05")
    }

    val bannerText by style {
        property("margin", "12px 0 0")
        property("font-size", "15px")
        property("color", "rgba(255,255,255,.82)")
        property("max-width", "38ch")
        property("line-height", "1.5")
    }

    val bannerPromo by style {
        property("margin-top", "22px")
        property("align-self", "flex-start")
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "10px")
        property("background", "#fff")
        property("color", "#064E3B")
        property("font-weight", "800")
        property("font-size", "15px")
        property("padding", "12px 20px")
        property("border-radius", "999px")
    }

    val bannerCtrl by style {
        property("display", "flex")
        property("align-items", "center")
        property("justify-content", "center")
        property("gap", "10px")
        property("margin-top", "18px")
    }

    val dot by style {
        property("width", "7px")
        property("height", "7px")
        property("border-radius", "999px")
        property("background", Tok.lineStrong)
        property("transition", "all .25s ${Tok.ease}")
    }

    val dotOn by style {
        property("width", "26px")
        property("background", Tok.green400)
    }

    // ── Карточки ─────────────────────────────────────────────

    val cards by style {
        property("display", "flex")
        property("gap", "20px")
        property("overflow-x", "auto")
        property("scroll-behavior", "smooth")
        property("padding-bottom", "6px")
    }

    val grid by style {
        property("display", "grid")
        property("grid-template-columns", "repeat(auto-fill,minmax(268px,1fr))")
        property("gap", "22px")
    }

    val card by style {
        property("flex", "none")
        property("width", "302px")
        property("background", Tok.surface)
        property("border", "1px solid ${Tok.line}")
        property("border-radius", "24px")
        property("overflow", "hidden")
        property("display", "flex")
        property("flex-direction", "column")
        property("transition", "transform .25s ${Tok.ease},border-color .25s ${Tok.ease},box-shadow .25s ${Tok.ease}")
    }

    val cardMedia by style {
        property("position", "relative")
        property("aspect-ratio", "16/10")
        property("background", Tok.surface2)
        property("overflow", "hidden")
    }

    val cardImg by style {
        property("width", "100%")
        property("height", "100%")
        property("object-fit", "cover")
        property("transition", "transform .5s ${Tok.ease}")
    }

    /**
     * Заглушка на месте фотографии. Не серый прямоугольник: карточка без
     * фото стоит в одном ряду с остальными, и мёртвое пятно в ленте
     * читается как ошибка загрузки, а не как «фотографии нет».
     */
    val cardNoPhoto by style {
        property("position", "absolute")
        property("inset", "0")
        property("display", "flex")
        property("flex-direction", "column")
        property("align-items", "center")
        property("justify-content", "center")
        property("gap", "8px")
        property("background", "linear-gradient(150deg,color-mix(in srgb,${Tok.accent} 12%,${Tok.surface}),${Tok.surface})")
        property("color", Tok.textMuted)
        property("font-size", "12.5px")
        property("font-weight", "700")
        property("letter-spacing", ".01em")
    }

    val cardScrim by style {
        property("position", "absolute")
        property("inset", "0")
        property("background", "linear-gradient(to top,rgba(0,0,0,.55),transparent 52%)")
    }

    val chip by style {
        property("position", "absolute")
        property("z-index", "2")
        property("font-size", "11.5px")
        property("font-weight", "800")
        property("padding", "6px 11px")
        property("border-radius", "999px")
    }

    val chipOff by style {
        property("top", "12px")
        property("left", "12px")
        property("background", Tok.green500)
        property("color", "#04140F")
    }

    val chipLeft by style {
        property("top", "12px")
        property("right", "12px")
        property("background", "rgba(7,16,13,.72)")
        property("color", "#fff")
        property("backdrop-filter", "blur(6px)")
    }

    val chipLast by style {
        property("top", "12px")
        property("right", "12px")
        property("background", "#F59E0B")
        property("color", "#3B1D00")
    }

    val chipTime by style {
        property("bottom", "12px")
        property("left", "12px")
        property("background", "rgba(7,16,13,.72)")
        property("color", "#fff")
        property("backdrop-filter", "blur(6px)")
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "6px")
        property("font-weight", "600")
    }

    val fav by style {
        property("position", "absolute")
        property("z-index", "3")
        property("bottom", "12px")
        property("right", "12px")
        property("width", "36px")
        property("height", "36px")
        property("border-radius", "999px")
        property("display", "grid")
        property("place-items", "center")
        property("background", "rgba(7,16,13,.6)")
        property("backdrop-filter", "blur(6px)")
        property("color", "#fff")
        property("transition", "transform .15s ${Tok.ease},color .2s ${Tok.ease}")
    }

    val favOn by style { property("color", "#FB7185") }

    val cardBody by style {
        property("padding", "16px 18px 18px")
        property("display", "flex")
        property("flex-direction", "column")
        property("gap", "8px")
        property("flex", "1")
    }

    val cardTitle by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "17.5px")
        property("font-weight", "800")
        property("line-height", "1.25")
    }

    val cardMeta by style {
        property("font-size", "13px")
        property("color", Tok.textMuted)
        property("display", "flex")
        property("align-items", "center")
        property("gap", "7px")
        property("flex-wrap", "wrap")
    }

    val dotSep by style {
        property("width", "3px")
        property("height", "3px")
        property("border-radius", "50%")
        property("background", Tok.textDim)
        property("flex", "none")
    }

    val rating by style {
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "4px")
        property("font-weight", "700")
        property("color", Tok.text)
    }

    val ratingStar by style { property("color", Tok.accent); property("display", "flex") }

    /**
     * Оценка как кнопка: она открывает отзывы. Своей рамки и фона нет —
     * в строке меты она должна читаться как текст, а не как элемент формы.
     */
    val ratingBtn by style {
        property("border", "0")
        property("background", "transparent")
        property("padding", "0")
        property("font", "inherit")
        property("cursor", "pointer")
    }

    val ratingCount by style {
        property("color", Tok.textDim)
        property("font-weight", "600")
    }

    val cardFoot by style {
        property("margin-top", "auto")
        property("padding-top", "10px")
        property("display", "flex")
        property("align-items", "center")
        property("justify-content", "space-between")
        property("gap", "10px")
        property("border-top", "1px solid ${Tok.line}")
    }

    val price by style {
        property("display", "flex")
        property("align-items", "baseline")
        property("gap", "8px")
    }

    val priceNow by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "20px")
        property("font-weight", "900")
        property("color", Tok.accent)
    }

    val priceOld by style {
        property("font-size", "13px")
        property("color", Tok.textDim)
        property("text-decoration", "line-through")
    }

    val btnTake by style {
        property("height", "36px")
        property("padding", "0 16px")
        property("border-radius", "999px")
        property("font-size", "13px")
        property("font-weight", "800")
        property("background", Tok.surface2)
        property("border", "1px solid ${Tok.line}")
        property("white-space", "nowrap")
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "6px")
        property("transition", "background .2s ${Tok.ease},color .2s ${Tok.ease},border-color .2s ${Tok.ease}")
    }

    /**
     * Счётчик на карточке. Появляется на месте «Забрать», как только бокс
     * попал в корзину.
     *
     * Ширина совпадает с кнопкой, а по центру — не действие, а само число.
     * Это и есть защита от случайного двойного клика: курсор после первого
     * нажатия стоит в середине, и второй клик попадает в счётчик, а не в
     * «плюс». При этом осознанно добавить ещё можно сразу, без задержек —
     * блокировать кнопку на секунду оказалось хуже болезни.
     */
    val stepper by style {
        property("min-width", "108px")
        property("height", "36px")
        property("padding", "0 4px")
        property("border-radius", "999px")
        property("background", Tok.surface2)
        property("border", "1px solid ${Tok.line}")
        property("display", "inline-flex")
        property("align-items", "center")
        property("justify-content", "space-between")
        property("gap", "2px")
        property("flex", "none")
    }

    val stepBtn by style {
        property("width", "28px")
        property("height", "28px")
        property("border-radius", "50%")
        property("display", "inline-flex")
        property("align-items", "center")
        property("justify-content", "center")
        property("font-size", "17px")
        property("font-weight", "800")
        property("line-height", "1")
        property("color", Tok.text)
        property("cursor", "pointer")
        property("transition", "background .16s ${Tok.ease}")
    }

    val stepNum by style {
        property("min-width", "34px")
        property("text-align", "center")
        property("font-size", "13.5px")
        property("font-weight", "800")
        property("font-variant-numeric", "tabular-nums")
        property("user-select", "none")
    }

    // ── Фильтры и пустое состояние ───────────────────────────

    val filters by style {
        property("display", "flex")
        property("gap", "10px")
        property("flex-wrap", "wrap")
        property("margin-bottom", "22px")
    }

    val filter by style {
        property("height", "38px")
        property("padding", "0 16px")
        property("border-radius", "999px")
        property("font-size", "13.5px")
        property("font-weight", "700")
        property("background", Tok.surface)
        property("border", "1px solid ${Tok.line}")
        property("color", Tok.textMuted)
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "8px")
        property("transition", "all .2s ${Tok.ease}")
    }

    val filterOn by style {
        property("background", Tok.green500)
        property("border-color", "transparent")
        property("color", "#04140F")
    }

    val emptyBox by style {
        property("grid-column", "1/-1")
        property("width", "100%")
        property("text-align", "center")
        property("padding", "60px 20px")
        property("color", Tok.textMuted)
        property("border", "1px dashed ${Tok.lineStrong}")
        property("border-radius", "24px")
    }

    /** Знак пустой выдачи — приглушённая лупа над текстом. */
    val emptyMark by style {
        property("display", "flex")
        property("justify-content", "center")
        property("margin-bottom", "16px")
        property("color", Tok.textMuted)
        property("opacity", ".5")
    }

    // ── Полоса «наш вклад» ───────────────────────────────────

    val impact by style {
        property("margin-top", "64px")
        property("border-radius", "24px")
        property("padding", "44px ${Tok.gutter}")
        property("background", "linear-gradient(120deg,${Tok.surface},${Tok.surface2})")
        property("border", "1px solid ${Tok.line}")
        property("display", "grid")
        property("grid-template-columns", "repeat(auto-fit,minmax(190px,1fr))")
        property("gap", "32px")
        property("text-align", "center")
    }

    val impactNum by style {
        property("font-family", Tok.fontDisplay)
        property("font-size", "clamp(30px,3.6vw,44px)")
        property("font-weight", "900")
        property("color", Tok.accent)
    }

    val impactLabel by style {
        property("font-size", "13.5px")
        property("color", Tok.textMuted)
        property("margin-top", "6px")
    }

    // ── Подвал ───────────────────────────────────────────────

    val footer by style {
        property("margin-top", "72px")
        property("border-top", "1px solid ${Tok.line}")
        property("padding", "52px 0 40px")
        property("background", Tok.bgElev)
    }

    val footerGrid by style {
        property("display", "grid")
        property("grid-template-columns", "1.4fr repeat(3,1fr)")
        property("gap", "40px")
    }

    val footerH by style {
        property("font-size", "14px")
        property("font-weight", "800")
        property("margin", "0 0 14px")
    }

    val footerList by style {
        property("list-style", "none")
        property("margin", "0")
        property("padding", "0")
        property("display", "flex")
        property("flex-direction", "column")
        property("gap", "10px")
    }

    val footerLink by style {
        property("font-size", "14px")
        property("color", Tok.textMuted)
        property("transition", "color .18s ${Tok.ease}")
    }

    val about by style {
        property("font-size", "14px")
        property("color", Tok.textMuted)
        property("line-height", "1.65")
        property("margin", "16px 0 0")
        property("max-width", "34ch")
    }

    val stores by style {
        property("display", "flex")
        property("gap", "10px")
        property("margin-top", "18px")
    }

    val store by style {
        property("display", "inline-flex")
        property("align-items", "center")
        property("gap", "9px")
        property("padding", "10px 16px")
        property("border-radius", "12px")
        property("border", "1px solid ${Tok.line}")
        property("background", Tok.surface)
        property("font-size", "12.5px")
        property("font-weight", "700")
        property("transition", "border-color .2s ${Tok.ease}")
    }

    val storeSmall by style {
        property("display", "block")
        property("font-size", "9.5px")
        property("font-weight", "600")
        property("color", Tok.textDim)
        property("letter-spacing", ".08em")
        property("text-transform", "uppercase")
    }

    val copy by style {
        property("margin-top", "44px")
        property("padding-top", "22px")
        property("border-top", "1px solid ${Tok.line}")
        property("display", "flex")
        property("justify-content", "space-between")
        property("gap", "16px")
        property("flex-wrap", "wrap")
        property("font-size", "13px")
        property("color", Tok.textDim)
    }

    val hideMd by style {}

    /**
     * Переключатель языка. Единственная кнопка шапки, которая переживает
     * узкий экран: на телефоне язык меняют чаще, чем на ноутбуке.
     */
    val langBtn by style {}

    // ─────────────────────────────────────────────────────────
    // Составные правила: :hover, ::placeholder, вложенные
    // селекторы и медиазапросы. Идут после объявления классов,
    // потому что ссылаются на их сгенерированные имена.
    // ─────────────────────────────────────────────────────────

    init {
        rule(".$noBar::-webkit-scrollbar") { property("display", "none") }
        rule("#all") { property("scroll-margin-top", "100px") }

        rule(".$pill:hover, .$iconBtn:hover, .$store:hover") { property("border-color", Tok.lineStrong) }
        rule(".$iconBtn:active") { property("transform", "scale(.94)") }
        rule(".$pill[aria-expanded='true'] .$chev") { property("transform", "rotate(180deg)") }

        rule(".$searchInput::placeholder") { property("color", Tok.textDim) }
        rule(".$searchInput:focus") {
            property("outline", "none")
            property("border-color", Tok.green500)
            property("box-shadow", "0 0 0 4px rgba(16,185,129,.14)")
        }

        rule(".$btnPrimary:hover") {
            property("transform", "translateY(-1px)")
            property("box-shadow", "0 14px 30px -12px rgba(16,185,129,1)")
        }
        rule(".$btnPrimary:active") { property("transform", "translateY(0)") }

        rule(".$menuItem:hover") { property("background", Tok.surface2) }

        rule(".$navBtn:hover") {
            property("background", Tok.surface2)
            property("border-color", Tok.lineStrong)
        }
        rule(".$navBtn:disabled") { property("opacity", ".32"); property("cursor", "default") }

        // Плитка категории: мягкий блик снизу + подъём на ховере.
        rule(".$catTile::after") {
            property("content", "''")
            property("position", "absolute")
            property("inset", "0")
            property("background", "radial-gradient(120% 90% at 50% 118%,rgba(255,255,255,.16),transparent 62%)")
        }
        rule(".$cat:hover .$catTile") {
            property("transform", "translateY(-4px)")
            property("border-color", Tok.lineStrong)
        }

        rule(".$card:hover") {
            property("transform", "translateY(-5px)")
            property("border-color", Tok.lineStrong)
            property("box-shadow", Tok.shadow)
        }
        rule(".$card:hover .$cardImg") { property("transform", "scale(1.06)") }
        rule(".$card:hover .$btnTake") {
            property("background", Tok.green500)
            property("color", "#04140F")
            property("border-color", "transparent")
        }
        rule(".$stepBtn:hover") { property("background", "rgba(255,255,255,.10)") }
        rule(".$stepBtn:disabled") { property("opacity", ".35"); property("cursor", "not-allowed") }
        rule(".$fav:hover") { property("transform", "scale(1.1)") }
        rule(".$favOn svg") { property("fill", "currentColor") }

        rule(".$filter:hover") { property("border-color", Tok.lineStrong); property("color", Tok.text) }
        rule(".$footerLink:hover") { property("color", Tok.accent) }

        // ── Адаптив ──────────────────────────────────────────
        media(mediaMaxWidth(1080.px)) {
            at(".$bannerTrack") { property("grid-template-columns", "1fr") }
            at(".$bannerTrack > *:nth-child(2)") { property("display", "none") }
            at(".$footerGrid") { property("grid-template-columns", "1fr 1fr") }
        }
        media(mediaMaxWidth(860.px)) {
            at(".$headerIn") {
                property("height", "auto")
                property("padding", "12px 0")
                property("flex-wrap", "wrap")
            }
            at(".$search") {
                property("order", "5")
                property("flex-basis", "100%")
                property("max-width", "none")
                property("margin", "4px 0 2px")
            }
            at(".$hideMd") { property("display", "none") }
            // Кнопка языка остаётся, но ужимается.
            at(".$langBtn") {
                property("height", "38px")
                property("padding", "0 10px")
                property("gap", "4px")
            }
            at(".$banner") { property("min-height", "230px"); property("padding", "28px 24px") }
        }
        media(mediaMaxWidth(560.px)) {
            // Подвал в две колонки, а не в одну: списками по четыре ссылки
            // одна колонка растягивала его на три экрана прокрутки.
            at(".$footerGrid") { property("grid-template-columns", "1fr 1fr"); property("gap", "26px 18px") }
            // Первая колонка — о проекте и кнопки магазинов — занимает всю
            // ширину: в половину экрана «СКАЧАТЬ В Google Play» переносилось
            // по слову и превращалось в четырёхэтажную плашку.
            at(".$footerGrid > *:first-child") { property("grid-column", "1 / -1") }
            // Почта длиннее колонки и вылезала за край: рвём её по месту.
            at(".$footerLink") { property("overflow-wrap", "anywhere") }
            at(".$card") { property("width", "84vw"); property("max-width", "320px") }
            at(".$railNav") { property("display", "none") }
            at(".$logoSub") { property("display", "none") }
            // На телефоне в шапке остаются логотип, корзина и поиск:
            // ссылка на приложение дублируется в подвале и баннерах.
            at(".$btnPrimary") { property("display", "none") }
            // Кегль задаётся на локапе: знак привязан к нему в em.
            at(".$logo") { property("font-size", "24px") }
            at(".$banners") { property("margin-top", "26px") }

            // Шапка липкая и на телефоне занимала две строки по 76 и 48 —
            // почти четверть экрана. Ужимаем обе: логотип с иконками в одну
            // невысокую строку, поиск под ними.
            at(".$headerIn") {
                property("gap", "8px")
                property("padding", "8px 0 10px")
                property("row-gap", "8px")
            }
            at(".$iconBtn") { property("width", "42px"); property("height", "42px") }
            at(".$pill") { property("height", "42px"); property("padding", "0 12px") }
            at(".$search") { property("margin", "0") }

            // Расстояния между блоками: на десктопе 58px читаются как воздух,
            // на телефоне — как пустой экран между двумя рядами карточек.
            at(".$section") { property("margin-top", "38px") }
            at(".$sub") { property("font-size", "13px") }
            at(".$footer") { property("margin-top", "48px"); property("padding", "36px 0 28px") }
            at(".$about") { property("max-width", "none") }

            // Плитки категорий: на 390px их влезало две с половиной, и полоса
            // выглядела обрезанной случайно, а не прокручиваемой.
            at(".$cat") { property("width", "104px") }

            at(".$banner") { property("min-height", "0"); property("padding", "24px 20px") }
            at(".$filters") { property("gap", "8px"); property("margin-bottom", "16px") }
            at(".$filter") { property("height", "36px"); property("padding", "0 13px"); property("font-size", "13px") }

            /*
             * Кегль любого поля ввода — не меньше 16px.
             *
             * Safari на iPhone сам увеличивает страницу, когда фокус
             * попадает в поле с более мелким шрифтом, и обратно уже
             * не возвращает: после первого касания поиска сайт оставался
             * увеличенным, с уехавшей за экран шапкой.
             */
            at("input,textarea,select") { property("font-size", "16px") }
        }

        // Совсем узкие экраны — от iPhone SE и старых Android.
        media(mediaMaxWidth(380.px)) {
            at(".$footerGrid") { property("grid-template-columns", "1fr") }
            at(".$card") { property("width", "88vw") }
            at(".$logo") { property("font-size", "21px") }
        }
    }

    /** Хелпер для «сырых» селекторов, которых нет в типизированном DSL. */
    private fun rule(sel: String, build: CSSStyleRuleBuilder.() -> Unit) {
        selector(sel) style build
    }
}

/** То же самое, но внутри блока media — там свой builder-скоуп. */
private fun GenericStyleSheetBuilder<CSSStyleRuleBuilder>.at(
    sel: String,
    build: CSSStyleRuleBuilder.() -> Unit,
) {
    selector(sel) style build
}
