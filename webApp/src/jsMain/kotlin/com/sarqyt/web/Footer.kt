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

/**
 * Ссылка подвала.
 *
 * [page] заполнен у внутренних страниц: по ним уходим без перезагрузки,
 * а `href` остаётся настоящим — по нему работает «открыть в новой
 * вкладке» и его видит поисковик.
 */
private data class FooterLink(val label: String, val href: String, val page: Page? = null)

private fun link(label: String, page: Page) = FooterLink(label, WebConfig.BASE_PATH + page.slug, page)

private data class FooterColumn(val title: String, val links: List<FooterLink>)

/**
 * Подвал собирается на текущем языке при каждой отрисовке, а не один раз
 * на старте: список верхнего уровня посчитался бы до выбора языка и
 * остался бы русским навсегда.
 */
private fun footerColumns(): List<FooterColumn> = listOf(
    FooterColumn(
        "Sarqyt App",
        listOf(
            link(t("О проекте", "Жоба туралы", "About"), Page.ABOUT),
            link(t("Как это работает", "Қалай жұмыс істейді", "How it works"), Page.HOW),
            link(t("Карьера", "Мансап", "Careers"), Page.CAREERS),
            link(t("Блог", "Блог", "Blog"), Page.BLOG),
        ),
    ),
    FooterColumn(
        t("Партнёрам", "Серіктестерге", "For partners"),
        listOf(
            // Партнёрский раздел уже есть — обе ссылки ведут туда, а не на
            // копию формы внутри витрины. `#login` открывает сразу вход:
            // кассир, который жмёт «Кабинет заведения», подключаться не
            // собирается, он уже подключён.
            FooterLink(t("Стать партнёром", "Серіктес болу", "Become a partner"), partnerUrl()),
            FooterLink(t("Кабинет заведения", "Мекеме кабинеті", "Venue dashboard"), partnerUrl("#login")),
            link(t("Тарифы", "Тарифтер", "Pricing"), Page.PRICING),
            FooterLink(t("Поддержка", "Қолдау", "Support"), WebConfig.BASE_PATH + "support"),
        ),
    ),
    FooterColumn(
        t("Правовое", "Құқықтық", "Legal"),
        listOf(
            // Правовые страницы статические, поэтому у казахской версии
            // отдельный файл, а не переключение внутри одной. Английской
            // версии нет: документы юридические, и переводить их «примерно»
            // нельзя — англоязычному читателю отдаём русскую.
            FooterLink(t("Политика конфиденциальности", "Құпиялылық саясаты", "Privacy policy"), legalPage("privacy")),
            // Условия и есть публичная оферта — это один документ, и вторая
            // ссылка на него только заставляла бы искать разницу.
            FooterLink(t("Условия использования", "Пайдалану шарттары", "Terms of use"), legalPage("terms")),
            FooterLink(t("Юридические документы", "Заң құжаттары", "Legal documents"), WebConfig.BASE_PATH + "legal-documents"),
            FooterLink(t("Удаление аккаунта", "Аккаунтты жою", "Delete account"), WebConfig.BASE_PATH + "delete-account"),
            // Пока не заведены ящики на домене — контакт ведёт на рабочую почту.
            FooterLink("info@sarqytapp.com", "mailto:info@sarqytapp.com"),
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
                        StoreBadge(t("Скачать в", "Жүктеп алу", "Download on the"), "App Store", APP_STORE_URL)
                    }
                }

                footerColumns().forEach { column ->
                    Div {
                        H4({ classes(S.footerH) }) { Text(column.title) }
                        Ul({ classes(S.footerList) }) {
                            column.links.forEach { item ->
                                Li {
                                    A(item.href, {
                                        classes(S.footerLink)
                                        item.page?.let { target ->
                                            onClick { event ->
                                                event.preventDefault()
                                                Nav.goPage(target)
                                            }
                                        }
                                    }) { Text(item.label) }
                                }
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

/**
 * Кнопка магазина.
 *
 * Открывается в новой вкладке: у человека в корзине могут лежать боксы,
 * а уход в стор из той же вкладки означал бы возврат кнопкой «назад»
 * на перезагруженный сайт. `rel` обязателен вместе с `target`: без него
 * открытая страница получает доступ к `window.opener`.
 *
 * `aria-label` собирается целиком, потому что подпись и название лежат
 * в двух разных элементах: скринридер иначе читает «Скачать в» и
 * «App Store» как две несвязанные строки.
 */
@Composable
private fun StoreBadge(caption: String, store: String, href: String) {
    A(href, {
        classes(S.store)
        attr("target", "_blank")
        attr("rel", "noopener noreferrer")
        attr("aria-label", "$caption $store")
    }) {
        Span {
            Small({ classes(S.storeSmall) }) { Text(caption) }
            Text(store)
        }
    }
}
