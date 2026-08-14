package com.sarqyt.web

import androidx.compose.runtime.Composable
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H4
import org.jetbrains.compose.web.dom.Li
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Small
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import org.jetbrains.compose.web.dom.Ul

private data class FooterColumn(val title: String, val links: List<Pair<String, String>>)

private val FOOTER = listOf(
    FooterColumn(
        "Sarqyt App",
        listOf("О проекте" to "#", "Как это работает" to "#", "Карьера" to "#", "Блог" to "#"),
    ),
    FooterColumn(
        "Партнёрам",
        listOf("Стать партнёром" to "#", "Кабинет заведения" to "#", "Тарифы" to "#", "Поддержка" to "#"),
    ),
    FooterColumn(
        "Правовое",
        listOf(
            "Политика конфиденциальности" to "privacy.html",
            "Условия использования" to "#",
            "Публичная оферта" to "#",
            "hello@sarqyt.kz" to "mailto:hello@sarqyt.kz",
        ),
    ),
)

@Composable
fun Footer() {
    org.jetbrains.compose.web.dom.Footer({ classes(S.footer) }) {
        Div({ classes(S.shell) }) {
            Div({ classes(S.footerGrid) }) {
                Div {
                    Logo(withSubtitle = false, gradientId = "sqLogoFooter")
                    P({ classes(S.about) }) {
                        Text(
                            "Сарқыт — то, что забирают с дастархана домой. Мы вернули слову смысл: " +
                                "забирай хорошую еду из кафе и пекарен вместо того, чтобы она оказалась в мусорке.",
                        )
                    }
                    Div({ classes(S.stores) }) {
                        StoreBadge("Скачать в", "Google Play", PLAY_URL)
                        StoreBadge("Скачать в", "App Store", "#")
                    }
                }

                FOOTER.forEach { column ->
                    Div {
                        H4({ classes(S.footerH) }) { Text(column.title) }
                        Ul({ classes(S.footerList) }) {
                            column.links.forEach { (label, href) ->
                                Li { A(href, { classes(S.footerLink) }) { Text(label) } }
                            }
                        }
                    }
                }
            }

            Div({ classes(S.copy) }) {
                Span { Text("© 2026 Sarqyt App. Астана, Казахстан.") }
                // Счётчик «спасено сегодня» убран: число было выдумано и
                // подавалось как факт. Вернём, когда сервер начнёт считать
                // накопительную статистику.
                Span { Text("Спасаем еду в Алматы, Астане, Шымкенте и Қарағанды") }
            }
        }
    }
}

@Composable
private fun StoreBadge(caption: String, store: String, href: String) {
    A(href, { classes(S.store) }) {
        Span {
            Small({ classes(S.storeSmall) }) { Text(caption) }
            Text(store)
        }
    }
}
