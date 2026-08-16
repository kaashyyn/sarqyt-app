package com.sarqyt.web

import androidx.compose.runtime.Composable
import com.sarqyt.web.i18n.t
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

/**
 * Подвал собирается на текущем языке при каждой отрисовке, а не один раз
 * на старте: список верхнего уровня посчитался бы до выбора языка и
 * остался бы русским навсегда.
 */
private fun footerColumns(): List<FooterColumn> = listOf(
    FooterColumn(
        "Sarqyt App",
        listOf(
            t("О проекте", "Жоба туралы", "About") to "#",
            t("Как это работает", "Қалай жұмыс істейді", "How it works") to "#",
            t("Карьера", "Мансап", "Careers") to "#",
            t("Блог", "Блог", "Blog") to "#",
        ),
    ),
    FooterColumn(
        t("Партнёрам", "Серіктестерге", "For partners"),
        listOf(
            t("Стать партнёром", "Серіктес болу", "Become a partner") to "#",
            t("Кабинет заведения", "Мекеме кабинеті", "Venue dashboard") to "#",
            t("Тарифы", "Тарифтер", "Pricing") to "#",
            t("Поддержка", "Қолдау", "Support") to "support",
        ),
    ),
    FooterColumn(
        t("Правовое", "Құқықтық", "Legal"),
        listOf(
            // Правовые страницы статические, поэтому у казахской версии
            // отдельный файл, а не переключение внутри одной. Английской
            // версии нет: документы юридические, и переводить их «примерно»
            // нельзя — англоязычному читателю отдаём русскую.
            t("Политика конфиденциальности", "Құпиялылық саясаты", "Privacy policy") to legalPage("privacy"),
            // Условия и есть публичная оферта — это один документ, и вторая
            // ссылка на него только заставляла бы искать разницу.
            t("Условия использования", "Пайдалану шарттары", "Terms of use") to legalPage("terms"),
            t("Удаление аккаунта", "Аккаунтты жою", "Delete account") to "delete-account",
            // Пока не заведены ящики на домене — контакт ведёт на рабочую почту.
            "karaulsyngys89@gmail.com" to "mailto:karaulsyngys89@gmail.com",
        ),
    ),
)

@Composable
fun Footer() {
    org.jetbrains.compose.web.dom.Footer({ classes(S.footer) }) {
        Div({ classes(S.shell) }) {
            Div({ classes(S.footerGrid) }) {
                Div {
                    Logo(withSubtitle = false)
                    P({ classes(S.about) }) {
                        Text(
                            t(
                                "Сарқыт — то, что забирают с дастархана домой. Мы вернули слову смысл: " +
                                    "забирай хорошую еду из кафе и пекарен вместо того, чтобы она оказалась в мусорке.",
                                "Сарқыт — дастарқаннан үйге алып кететін тағам. Біз сөзге мағынасын қайтардық: " +
                                    "кафе мен наубайханалардың жақсы тағамын қоқысқа кетудің орнына алып кет.",
                                "Sarqyt is the food you take home from the dastarkhan. We gave the word its meaning " +
                                    "back: take good food from cafés and bakeries instead of letting it hit the bin.",
                            ),
                        )
                    }
                    Div({ classes(S.stores) }) {
                        StoreBadge(t("Скачать в", "Жүктеп алу", "Get it on"), "Google Play", PLAY_URL)
                        StoreBadge(t("Скачать в", "Жүктеп алу", "Download on the"), "App Store", "#")
                    }
                }

                footerColumns().forEach { column ->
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
                Span { Text(t("© 2026 Sarqyt App. Алматы, Казахстан.", "© 2026 Sarqyt App. Алматы, Қазақстан.", "© 2026 Sarqyt App. Almaty, Kazakhstan.")) }
                // Счётчик «спасено сегодня» убран: число было выдумано и
                // подавалось как факт. Вернём, когда сервер начнёт считать
                // накопительную статистику.
                Span {
                    Text(
                        t(
                            "Спасаем еду в Алматы, Астане, Шымкенте и Қарағанды",
                            "Алматы, Астана, Шымкент және Қарағандыда тағам құтқарамыз",
                            "Saving food in Almaty, Astana, Shymkent and Karaganda",
                        ),
                    )
                }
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
