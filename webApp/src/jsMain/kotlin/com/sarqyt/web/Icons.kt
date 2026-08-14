package com.sarqyt.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import org.jetbrains.compose.web.dom.Span

/**
 * Иконки — инлайновые SVG. Compose HTML не умеет собирать SVG-дерево
 * типобезопасно, поэтому разметка кладётся через innerHTML один раз
 * на элемент (строки — наши константы, пользовательских данных здесь нет).
 */
object Ic {
    private fun stroke(w: String, body: String, size: Int) =
        """<svg width="$size" height="$size" viewBox="0 0 24 24" fill="none" stroke="currentColor"
            stroke-width="$w" stroke-linecap="round" stroke-linejoin="round">$body</svg>"""

    fun pin(size: Int = 17) = stroke("2", """<path d="M20 10c0 6-8 12-8 12s-8-6-8-12a8 8 0 0 1 16 0Z"/><circle cx="12" cy="10" r="3"/>""", size)
    fun chevronDown(size: Int = 15) = stroke("2.4", """<path d="m6 9 6 6 6-6"/>""", size)
    fun chevronLeft(size: Int = 17) = stroke("2.4", """<path d="m15 18-6-6 6-6"/>""", size)
    fun chevronRight(size: Int = 17) = stroke("2.4", """<path d="m9 18 6-6-6-6"/>""", size)
    fun search(size: Int = 19) = stroke("2.2", """<circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/>""", size)
    fun moon(size: Int = 18) = stroke("2", """<path d="M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8Z"/>""", size)
    fun sun(size: Int = 18) = stroke(
        "2",
        """<circle cx="12" cy="12" r="4.2"/><path d="M12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5 5l1.4 1.4M17.6 17.6 19 19M19 5l-1.4 1.4M6.4 17.6 5 19"/>""",
        size,
    )
    fun bag(size: Int = 18) = stroke(
        "2",
        """<path d="M6 2 4 6v14a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V6l-2-4Z"/><path d="M4 6h16"/><path d="M16 10a4 4 0 0 1-8 0"/>""",
        size,
    )
    fun clock(size: Int = 13) = stroke("2.2", """<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>""", size)
    fun heart(size: Int = 17) = stroke(
        "2",
        """<path d="M20.8 5.6a5 5 0 0 0-7.1 0L12 7.3l-1.7-1.7a5 5 0 1 0-7.1 7.1L12 21.5l8.8-8.8a5 5 0 0 0 0-7.1Z"/>""",
        size,
    )

    fun check(size: Int = 15) = stroke("2.6", """<path d="m4.5 12.5 5 5 10-11"/>""", size)

    // ── Категории ────────────────────────────────────────────
    // Один геометрический набор в 24×24: обводка 1.7, скруглённые концы.
    // Эмодзи выглядели по-разному в каждой ОС — здесь рисунок наш и
    // окрашивается currentColor, поэтому одинаково ложится на любой градиент.

    private fun cat(body: String, size: Int) = stroke("1.7", body, size)

    fun icAll(size: Int) = cat("""<circle cx="12" cy="12" r="9"/><path d="m15.8 8.2-2.1 5.5-5.5 2.1 2.1-5.5 5.5-2.1Z"/>""", size)

    fun icBakery(size: Int) = cat(
        """<path d="M4 12.5A4.5 4.5 0 0 1 8.5 8h7a4.5 4.5 0 0 1 4.5 4.5V17a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-4.5Z"/>""" +
            """<path d="M9.2 8.4 7.6 12.4M13 8.4l-1.6 4M16.8 8.4l-1.6 4"/>""",
        size,
    )

    fun icCafe(size: Int) = cat(
        """<path d="M6 3v5.5a2.6 2.6 0 0 0 5.2 0V3"/><path d="M8.6 11.1V21"/>""" +
            """<path d="M17.4 3c1.7 1.7 2.4 4 2.4 6.4 0 1.9-.8 3.3-2.4 3.9V21"/>""",
        size,
    )

    fun icFastfood(size: Int) = cat(
        """<path d="M4 10.2C4 6.8 7.6 4 12 4s8 2.8 8 6.2"/><path d="M3.6 10.2h16.8M3.6 13.8h16.8"/>""" +
            """<path d="M4 17.3h16a3.5 3.5 0 0 1-3.5 2.7h-9A3.5 3.5 0 0 1 4 17.3Z"/>""",
        size,
    )

    fun icSushi(size: Int) = cat(
        """<path d="M4.5 15.6c0-2.5 3.4-4.4 7.5-4.4s7.5 1.9 7.5 4.4A2 2 0 0 1 17.5 18h-11a2 2 0 0 1-2-2.4Z"/>""" +
            """<path d="M4.9 13.4C6.5 11 9.1 9.4 12 9.4s5.5 1.6 7.1 4"/><path d="M10.9 10.6h2.2V18h-2.2Z"/>""",
        size,
    )

    fun icCoffee(size: Int) = cat(
        """<path d="M4 8h13v5.5a5.5 5.5 0 0 1-5.5 5.5h-2A5.5 5.5 0 0 1 4 13.5V8Z"/>""" +
            """<path d="M17 9.6h1.4a2.6 2.6 0 0 1 0 5.2H17"/><path d="M8 2.6c-.8 1-.8 2 0 3M12 2.6c-.8 1-.8 2 0 3"/>""",
        size,
    )

    fun icGrocery(size: Int) = cat(
        """<path d="M3 9.2h18l-1.7 9.2a2 2 0 0 1-2 1.6H6.7a2 2 0 0 1-2-1.6L3 9.2Z"/>""" +
            """<path d="m8.2 9.2 2.4-5.2M15.8 9.2l-2.4-5.2"/><path d="M9.6 12.8v3.4M14.4 12.8v3.4"/>""",
        size,
    )

    fun icDessert(size: Int) = cat(
        """<path d="M5.6 12.2h12.8l-1.6 6.6a2 2 0 0 1-2 1.5H9.2a2 2 0 0 1-2-1.5L5.6 12.2Z"/>""" +
            """<path d="M6.7 12.2a3 3 0 0 1 1.7-4.6 3.9 3.9 0 0 1 7.2 0 3 3 0 0 1 1.7 4.6"/><path d="M12 3.2v1.6"/>""",
        size,
    )

    /** Ұлттық ас — самса: треугольник со швом. */
    fun icNational(size: Int) = cat(
        """<path d="M12 3.4 20.9 19a1.2 1.2 0 0 1-1 1.8H4.1a1.2 1.2 0 0 1-1-1.8L12 3.4Z"/>""" +
            """<path d="M12 8.6 7.9 20.8M12 8.6l4.1 12.2M12 3.4v5.2"/>""",
        size,
    )

    fun icPizza(size: Int) = cat(
        """<path d="M12 3.2 20.8 19a1.2 1.2 0 0 1-1.3 1.8 23 23 0 0 1-15 0A1.2 1.2 0 0 1 3.2 19L12 3.2Z"/>""" +
            """<path d="M6.2 13.4h11.6"/><circle cx="10.2" cy="16.6" r="1.15"/><circle cx="14.4" cy="17.4" r="1.15"/>""",
        size,
    )

    fun icHealthy(size: Int) = cat(
        """<path d="M3.2 12.6h17.6a8.8 8.8 0 0 1-17.6 0Z"/>""" +
            """<path d="M12 12.6c0-3.6 2.5-6.2 6-6.6-.2 3.7-2.5 6.2-6 6.6Z"/>""" +
            """<path d="M12 12.6c0-2.8-2-4.8-5-5.2.2 2.9 2 4.8 5 5.2Z"/>""",
        size,
    )

    fun icDrinks(size: Int) = cat(
        """<path d="M6 7.2h12l-1.4 12a2 2 0 0 1-2 1.8H9.4a2 2 0 0 1-2-1.8L6 7.2Z"/>""" +
            """<path d="m14.6 7.2 2.6-4.8"/><path d="M6.7 12.4h10.6"/>""",
        size,
    )

    fun icVegan(size: Int) = cat(
        """<path d="M12 21v-7.6"/><path d="M12 13.4c0-3.6 2.4-6 6-6.4-.2 3.8-2.4 6-6 6.4Z"/>""" +
            """<path d="M12 16c0-3-2-5-5-5.4.2 3.1 2 5 5 5.4Z"/>""",
        size,
    )

    /** Sarqyt App Market — витрина магазина с маркизой. */
    fun icMarket(size: Int) = cat(
        """<path d="M4.4 10.6V19a1 1 0 0 0 1 1h13.2a1 1 0 0 0 1-1v-8.4"/>""" +
            """<path d="M3 10.2 4.7 4.7a1 1 0 0 1 1-.7h12.6a1 1 0 0 1 1 .7L21 10.2a2.9 2.9 0 0 1-5.4 1.5A2.9 2.9 0 0 1 12 12a2.9 2.9 0 0 1-3.6-.3A2.9 2.9 0 0 1 3 10.2Z"/>""" +
            """<path d="M9.6 20v-5.4h4.8V20"/>""",
        size,
    )

    /** Пустая выдача: лупа с прочерком вместо грустного смайлика. */
    fun emptyResult(size: Int = 56) = stroke(
        "1.4",
        """<circle cx="10.5" cy="10.5" r="6.5"/><path d="m15.4 15.4 4.6 4.6"/><path d="M8 10.5h5"/>""",
        size,
    )

    fun star(size: Int = 14) =
        """<svg width="$size" height="$size" viewBox="0 0 24 24" fill="currentColor"><path d="m12 2.5 2.9 6 6.6.9-4.8 4.6 1.2 6.5L12 17.4 6.1 20.5l1.2-6.5-4.8-4.6 6.6-.9Z"/></svg>"""

    fun pause(size: Int = 14) =
        """<svg width="$size" height="$size" viewBox="0 0 24 24" fill="currentColor"><rect x="6" y="5" width="4" height="14" rx="1"/><rect x="14" y="5" width="4" height="14" rx="1"/></svg>"""

    fun play(size: Int = 14) =
        """<svg width="$size" height="$size" viewBox="0 0 24 24" fill="currentColor"><path d="M8 5.5v13l10-6.5-10-6.5Z"/></svg>"""

    /**
     * Знак Sarqyt App: squircle с градиентом бренда, внутри — эко-пакет
     * с ростком. Пакет = сарқыт, который забирают с собой,
     * росток = спасённая еда вместо свалки.
     */
    fun logoMark(gradientId: String) = """
        <svg viewBox="0 0 40 40" fill="none" width="100%" height="100%" aria-hidden="true">
          <defs>
            <linearGradient id="$gradientId" x1="4" y1="4" x2="36" y2="36" gradientUnits="userSpaceOnUse">
              <stop stop-color="${Tok.green300}"/>
              <stop offset=".55" stop-color="${Tok.green500}"/>
              <stop offset="1" stop-color="#047857"/>
            </linearGradient>
          </defs>
          <rect x="1.5" y="1.5" width="37" height="37" rx="12.5" fill="url(#$gradientId)"/>
          <path d="M13 15.5h14l-1.15 12.2a3 3 0 0 1-2.99 2.8h-5.72a3 3 0 0 1-2.99-2.8L13 15.5Z" fill="#04140F" fill-opacity=".22"/>
          <path d="M16 16v-1.6a4 4 0 0 1 8 0V16" stroke="#04140F" stroke-opacity=".45" stroke-width="2" stroke-linecap="round"/>
          <path d="M20 27.6c0-4.1 2.6-7 6.4-7.6-.2 4.2-2.6 6.9-6.4 7.6Z" fill="#fff"/>
          <path d="M20 27.6c0-3.2-1.9-5.5-4.9-6 .2 3.3 2 5.4 4.9 6Z" fill="#fff" fill-opacity=".72"/>
          <path d="M20 30.5v-4.6" stroke="#fff" stroke-width="1.8" stroke-linecap="round"/>
        </svg>
    """.trimIndent()
}

/** Вставляет готовый SVG в <span>. */
@Composable
fun Icon(svg: String, vararg cls: String) {
    Span({
        if (cls.isNotEmpty()) classes(*cls)
        style { property("display", "inline-flex") }
    }) {
        DisposableEffect(svg) {
            scopeElement.innerHTML = svg
            onDispose { }
        }
    }
}
