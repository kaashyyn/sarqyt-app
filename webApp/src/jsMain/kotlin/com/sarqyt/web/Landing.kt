package com.sarqyt.web

import androidx.compose.runtime.Composable
import com.sarqyt.web.i18n.t
import com.sarqyt.web.partner.PSS
import com.sarqyt.web.partner.SERVICE_PERCENT
import kotlinx.browser.document
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.Img
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * Главная страница — лендинг приложения.
 *
 * Покупать на сайте больше нельзя: каталог, корзина и заказы живут
 * только в приложении. Сайт рассказывает, что это, и ведёт в стор.
 * Устроен как у Too Good To Go: первый экран со значками магазинов,
 * три шага, зачем это нужно, блок для заведений, вопросы и ещё раз
 * «скачать» внизу — до него доходят те, кто дочитал и решился.
 */
@Composable
fun Landing() {
    Hero()
    HowItWorks()
    WhyItMatters()
    ForBusiness()
    Questions()
    DownloadBand()
    Div({ classes(LS.footerSpace) })
}

/** Якоря секций: шапка прокручивает к ним без перезагрузки. */
object Anchor {
    const val HOW = "how-it-works"
    const val BUSINESS = "business"
    const val FAQ = "faq"
    const val DOWNLOAD = "download"

    fun scrollTo(id: String) {
        document.getElementById(id)?.asDynamic()?.scrollIntoView(js("({behavior:'smooth',block:'start'})"))
    }
}

// ── Первый экран ─────────────────────────────────────────────

@Composable
private fun Hero() {
    Section({ classes(LS.hero) }) {
        Div({ classes(LS.heroText) }) {
            Div({ classes(PSS.eyebrow) }) {
                Span({ classes(PSS.pulseDot) })
                Text(t("Уже в App Store · Google Play — скоро", "App Store-да бар · Google Play — жақында", "Out on the App Store · Google Play soon"))
            }

            H1({ classes(PSS.heroTitle) }) {
                Text(t("Спасайте вкусную еду ", "Дәмді тағамды ", "Save good food "))
                Span({ classes(PSS.heroAccent) }) {
                    Text(t("за треть цены", "үштен бір бағаға құтқарыңыз", "for a third of the price"))
                }
            }

            P({ classes(PSS.heroLead) }) {
                Text(
                    t(
                        "Кафе, пекарни и рестораны рядом с вами собирают то, что осталось к концу дня, в сюрприз-боксы. " +
                            "Бронируйте бокс в приложении Sarqyt App, забирайте в окно выдачи — и еда достаётся вам, а не мусорке.",
                        "Жаныңыздағы кафе, наубайхана мен мейрамханалар күн соңында қалғанын сюрприз-бокстарға жинайды. " +
                            "Боксты Sarqyt App қосымшасында брондап, беру уақытында алып кетіңіз — тағам қоқысқа емес, сізге жетеді.",
                        "Cafés, bakeries and restaurants near you pack what is left at the end of the day into surprise boxes. " +
                            "Reserve one in the Sarqyt App, collect it during the pickup window — and the food ends up with you, not in the bin.",
                    ),
                )
            }

            Div({ classes(LS.badges) }) { StoreBadges() }
            P({ classes(LS.badgeNote) }) {
                Text(
                    t(
                        "Бронирование и оплата — только в приложении.",
                        "Брондау мен төлем — тек қосымшада.",
                        "Reserving and paying happen in the app only.",
                    ),
                )
            }
        }

        Div({ classes(LS.phoneWrap); attr("aria-hidden", "true") }) { PhoneMock() }
    }
}

/**
 * Значки магазинов.
 *
 * Google Play виден, но не нажимается: пустая ссылка на ещё не
 * опубликованное приложение ведёт на «не найдено» в сторе, а метка
 * «скоро» честно говорит Android-пользователю, что ждать осталось недолго.
 */
@Composable
fun StoreBadges() {
    A(APP_STORE_URL, {
        classes(LS.badge)
        attr("target", "_blank")
        attr("rel", "noopener noreferrer")
        attr("aria-label", t("Скачать в App Store", "App Store-дан жүктеу", "Download on the App Store"))
    }) {
        Icon(APPLE_LOGO)
        Span({ classes(LS.badgeText) }) {
            Span({ classes(LS.badgeCaption) }) { Text(t("Скачать в", "Жүктеп алу", "Download on the")) }
            Text("App Store")
        }
    }

    Div({
        classes(LS.badge, LS.badgeSoon)
        attr("role", "img")
        attr("aria-label", t("Google Play — скоро", "Google Play — жақында", "Google Play — coming soon"))
    }) {
        Icon(PLAY_LOGO)
        Span({ classes(LS.badgeText) }) {
            Span({ classes(LS.badgeCaption) }) { Text(t("Скоро в", "Жақында", "Coming soon to")) }
            Text("Google Play")
        }
        Span({ classes(LS.soonChip) }) { Text(t("скоро", "жақында", "soon")) }
    }
}

/**
 * Экран приложения, собранный разметкой в стиле настоящей ленты «Обзор».
 *
 * Заведения — официальные партнёры (The Donut Castle и Délice), логотипы
 * лежат в `landing/`. Боксы, цены и остатки — иллюстрация: живых предложений
 * в момент съёмки не было, а пустая лента продаёт хуже. Ленты крутятся
 * сами, а сбоку всплывает уведомление о брони — чтобы картинка была
 * похожа на пользование приложением, а не на скриншот.
 */
@Composable
private fun PhoneMock() {
    Div({ classes(LS.phoneStage) }) {
        Div({ classes(LS.phone) }) {
            Div({ classes(LS.screen) }) {
                Div({ classes(LS.statusBar) }) {
                    Span { Text("9:41") }
                    Span({ classes(LS.island) })
                    Span({ classes(LS.statusIcons) }) { Icon(STATUS_ICONS) }
                }

                Div({ classes(LS.appHead) }) {
                    Div {
                        Div({ classes(LS.appCity) }) {
                            Icon(Ic.pin(13))
                            Text(t("Алматы", "Алматы", "Almaty"))
                        }
                        Div({ classes(LS.appCitySub) }) { Text(t("Рядом с вами", "Жаныңызда", "Near you")) }
                    }
                    Span({ classes(LS.appCart) }) {
                        Icon(Ic.bag(16))
                        Span({ classes(LS.appCartBadge) }) { Text("1") }
                    }
                }

                Div({ classes(LS.appSearch) }) {
                    Icon(Ic.search(13))
                    Text(t("Поиск еды и заведений", "Тағам мен мекемелерді іздеу", "Search food and venues"))
                }

                Div({ classes(LS.appRowHead) }) {
                    Span { Text(t("Рекомендуем вам", "Сізге ұсынамыз", "Picked for you")) }
                    Span({ classes(LS.appAll) }) { Text(t("Все ›", "Барлығы ›", "All ›")) }
                }
                MockRail(mockBoxes().take(2), reverse = false)

                Div({ classes(LS.appRowHead) }) {
                    Span { Text(t("Сохрани, пока не поздно", "Кеш болмай тұрып сақта", "Save it before it's gone")) }
                    Span({ classes(LS.appAll) }) { Text(t("Все ›", "Барлығы ›", "All ›")) }
                }
                MockRail(mockBoxes().drop(2), reverse = true)

                Div({ classes(LS.tabBar) }) {
                    MockTab(Ic.icAll(18), t("Обзор", "Шолу", "Discover"), active = true)
                    MockTab(Ic.bag(18), t("Заказы", "Тапсырыстар", "Orders"))
                    MockTab(Ic.pin(18), t("Карты", "Карта", "Map"))
                    MockTab(Ic.person(18), t("Профиль", "Профиль", "Profile"))
                }
            }
        }

        // Уведомление о брони — поверх рамки, как пуш на экране блокировки.
        Div({ classes(LS.toast) }) {
            Img(WebConfig.BASE_PATH + "landing/logo-donut-castle.png", "") { classes(LS.toastLogo) }
            Div {
                Div({ classes(LS.toastTitle) }) { Text(t("Бокс забронирован!", "Бокс брондалды!", "Box reserved!")) }
                Div({ classes(LS.toastText) }) {
                    Text(t("The Donut Castle · выдача в 20:00", "The Donut Castle · беру 20:00", "The Donut Castle · pickup at 20:00"))
                }
            }
        }

        Div({ classes(LS.saveChip) }) {
            Span({ classes(LS.saveChipNum) }) { Text("−67%") }
            Text(t("к цене в меню", "мәзір бағасынан", "off the menu price"))
        }
    }
}

private class MockBoxData(
    val venue: String,
    val logo: String?,
    val photo: String,
    val title: String,
    val window: String,
    val distance: String,
    val price: String,
    val old: String,
    val left: Int,
)

private fun mockBoxes() = listOf(
    MockBoxData(
        "The Donut Castle", "logo-donut-castle.png", "donut.jpg",
        t("Сюрприз-бокс пончиков", "Пончик сюрприз-боксы", "Donut surprise box"),
        "20:00–21:00", "1.2 км", "1 490 ₸", "4 500 ₸", 3,
    ),
    MockBoxData(
        "Délice", "logo-delice.png", "croissant.jpg",
        t("Круассаны и выпечка", "Круассан мен тоқаш", "Croissants & pastry"),
        "20:30–21:30", "1.6 км", "1 290 ₸", "3 900 ₸", 2,
    ),
    MockBoxData(
        "Délice", "logo-delice.png", "cake.jpg",
        t("Десерты дня", "Күн десерттері", "Desserts of the day"),
        "21:00–22:00", "1.6 км", "1 190 ₸", "3 600 ₸", 1,
    ),
    MockBoxData(
        "The Donut Castle", "logo-donut-castle.png", "donuts-assorted.jpg",
        t("Ассорти пончиков", "Пончик ассортиі", "Assorted donuts"),
        "21:00–22:00", "1.2 км", "1 190 ₸", "3 500 ₸", 4,
    ),
)

/** Бегущая лента карточек. Список повторён дважды, чтобы сдвиг на −50% замыкался без скачка. */
@Composable
private fun MockRail(items: List<MockBoxData>, reverse: Boolean) {
    Div({ classes(LS.rail) }) {
        Div({ if (reverse) classes(LS.track, LS.trackReverse) else classes(LS.track) }) {
            (items + items).forEach { MockCard(it) }
        }
    }
}

@Composable
private fun MockCard(box: MockBoxData) {
    Div({ classes(LS.cardSlot) }) {
        Div({ classes(LS.card) }) {
            Div({ classes(LS.cardPhoto) }) {
                Img(WebConfig.BASE_PATH + "landing/" + box.photo, "") {
                    classes(LS.cardImg)
                    attr("loading", "lazy")
                }
                Span({ classes(LS.leftBadge) }) { Text(t("Осталось ", "Қалды ", "Left ") + box.left) }
                Span({ classes(LS.heart) }) { Icon(Ic.heart(12)) }
                Div({ classes(LS.venueTag) }) {
                    if (box.logo != null) {
                        Img(WebConfig.BASE_PATH + "landing/" + box.logo, "") { classes(LS.venueLogo) }
                    } else {
                        Span({ classes(LS.venueLogo, LS.venueLetter) }) { Text(box.venue.take(1)) }
                    }
                    Span { Text(box.venue) }
                }
            }
            Div({ classes(LS.cardBody) }) {
                Div({ classes(LS.cardTitle) }) { Text(box.title) }
                Div({ classes(LS.cardMeta) }) { Text(box.window) }
                Div({ classes(LS.cardFoot) }) {
                    Span({ classes(LS.cardMeta) }) { Text(box.distance) }
                    Span({ classes(LS.cardPrice) }) {
                        Span({ classes(LS.cardOld) }) { Text(box.old) }
                        Text(box.price)
                    }
                }
            }
        }
    }
}

@Composable
private fun MockTab(icon: String, label: String, active: Boolean = false) {
    Div({ if (active) classes(LS.tab, LS.tabOn) else classes(LS.tab) }) {
        Icon(icon)
        Span { Text(label) }
    }
}

// ── Как это работает ─────────────────────────────────────────

@Composable
private fun HowItWorks() {
    Block(
        t("Как это работает", "Қалай жұмыс істейді", "How it works"),
        t(
            "Три шага — и ужин из любимой пекарни стоит как перекус.",
            "Үш қадам — және сүйікті наубайханадан кешкі ас жеңіл тағамдай тұрады.",
            "Three steps, and dinner from your favourite bakery costs as much as a snack.",
        ),
        anchor = Anchor.HOW,
    ) {
        Div({ classes(PSS.cardsGrid) }) {
            Step(
                1,
                t("Скачайте приложение", "Қосымшаны жүктеңіз", "Get the app"),
                t(
                    "Выберите город — и увидите списком или на карте боксы, которые заведения выставили на сегодня.",
                    "Қаланы таңдаңыз — мекемелер бүгінге қойған бокстарды тізімнен де, картадан да көресіз.",
                    "Pick your city and see the boxes venues have listed for today, as a list or on the map.",
                ),
            )
            Step(
                2,
                t("Забронируйте бокс", "Боксты брондаңыз", "Reserve a box"),
                t(
                    "Оплата в Kaspi прямо в приложении. Цена бокса обычно втрое ниже обычной, сверху — сервисный сбор $SERVICE_PERCENT%.",
                    "Төлем қосымшада Kaspi арқылы. Бокс бағасы әдетте үш есе арзан, үстіне — $SERVICE_PERCENT% сервистік алым.",
                    "Pay with Kaspi right in the app. A box usually costs a third of the usual price, plus a $SERVICE_PERCENT% service fee.",
                ),
            )
            Step(
                3,
                t("Заберите в окно выдачи", "Беру уақытында алыңыз", "Collect it"),
                t(
                    "Приходите в указанное время и покажите код из заказа на кассе. Курьера нет — зато и доставка не нужна.",
                    "Көрсетілген уақытта келіп, кассада тапсырыстағы кодты көрсетіңіз. Курьер жоқ — жеткізу де керек емес.",
                    "Come at the stated time and show the code from your order at the till. No courier — and no delivery fee.",
                ),
            )
        }
    }
}

// ── Зачем ────────────────────────────────────────────────────

@Composable
private fun WhyItMatters() {
    Block(
        t("Хорошо для всех", "Барлығына жақсы", "Good for everyone"),
        t(
            "Каждый вечер заведения остаются с едой, которую завтра уже не продать. Мы помогаем ей найти того, кто её съест.",
            "Әр кеш сайын мекемелерде ертең сатылмайтын тағам қалады. Біз оған жейтін адамды табуға көмектесеміз.",
            "Every evening venues are left with food they cannot sell tomorrow. We help it find someone who will eat it.",
        ),
    ) {
        Div({ classes(PSS.cardsGrid) }) {
            Feature(
                Ic.wallet(22),
                t("Для вас", "Сіз үшін", "For you"),
                t(
                    "Та же кухня и та же выпечка, только вечером и примерно за треть цены.",
                    "Сол ас үй, сол нан-тоқаш, тек кешке және шамамен үштен бір бағаға.",
                    "The same kitchen and the same pastry, only in the evening and for about a third of the price.",
                ),
            )
            Feature(
                Ic.store(22),
                t("Для заведений", "Мекемелер үшін", "For venues"),
                t(
                    "Вместо списания — выручка и новые гости, которые потом возвращаются за полную цену.",
                    "Есептен шығарудың орнына — табыс және кейін толық бағаға қайтатын жаңа қонақтар.",
                    "Revenue instead of a write-off, and new guests who come back later at full price.",
                ),
            )
            Feature(
                Ic.leaf(22),
                t("Для планеты", "Планета үшін", "For the planet"),
                t(
                    "Приготовленная еда не едет на полигон и не превращается в метан. Самый дорогой мусор — тот, которого не стало.",
                    "Дайын тағам полигонға бармайды және метанға айналмайды. Ең жақсы қоқыс — болмаған қоқыс.",
                    "Cooked food does not go to landfill or turn into methane. The best rubbish is the rubbish that never was.",
                ),
            )
        }
    }

    Figures {
        Figure(
            t("⅓ цены", "⅓ баға", "⅓ of the price"),
            t("примерно столько стоит бокс", "бокс шамамен осынша тұрады", "roughly what a box costs"),
        )
        Figure(
            t("Алматы", "Алматы", "Almaty"),
            t("уже работаем, скоро — другие города", "жұмыс істеп жатырмыз, жақында — басқа қалалар", "live now, more cities soon"),
        )
        Figure(
            "0 ₸",
            t("за подключение для заведений", "мекемелер үшін қосылу ақысы", "for venues to join"),
        )
    }
}

// ── Для бизнеса ──────────────────────────────────────────────

@Composable
private fun ForBusiness() {
    Section({ classes(PSS.section); id(Anchor.BUSINESS) }) {
        Div({ classes(LS.band) }) {
            Div {
                H2({ classes(PSS.h2) }) {
                    Text(t("У вас кафе, пекарня или магазин?", "Кафе, наубайхана не дүкеніңіз бар ма?", "Run a café, bakery or shop?"))
                }
                P({ classes(PSS.sectionLead) }) {
                    Text(
                        t(
                            "Продавайте то, что раньше списывали. Подключение, кабинет и выплаты — бесплатно, из цены бокса мы ничего не удерживаем.",
                            "Бұрын есептен шығарғаныңызды сатыңыз. Қосылу, кабинет және төлемдер — тегін, бокс бағасынан ештеңе ұстамаймыз.",
                            "Sell what you used to write off. Joining, the dashboard and payouts are free, and we keep nothing from the box price.",
                        ),
                    )
                }
            }
            Div({ classes(LS.bandActions) }) {
                A(partnerUrl(), { classes(PSS.btn, PSS.btnPrimary, LS.bandLink) }) {
                    Text(t("Стать партнёром", "Серіктес болу", "Become a partner"))
                    Icon(Ic.arrowRight(16))
                }
                A(partnerUrl("#login"), { classes(PSS.btn, PSS.btnGhost, LS.bandLink) }) {
                    Text(t("Кабинет заведения", "Мекеме кабинеті", "Venue dashboard"))
                }
            }
        }
    }
}

// ── Вопросы ──────────────────────────────────────────────────

@Composable
private fun Questions() {
    Block(t("Частые вопросы", "Жиі қойылатын сұрақтар", "Frequently asked"), anchor = Anchor.FAQ) {
        Faq(
            listOf(
                t("Можно заказать на сайте?", "Сайтта тапсырыс беруге бола ма?", "Can I order on the website?") to
                    t(
                        "Нет, бронирование и оплата работают только в приложении Sarqyt App: там видно боксы рядом, " +
                            "код выдачи и напоминание об окне выдачи.",
                        "Жоқ, брондау мен төлем тек Sarqyt App қосымшасында істейді: онда жақындағы бокстар, " +
                            "беру коды және беру уақыты туралы еске салу бар.",
                        "No, reserving and paying work only in the Sarqyt App: that is where you see boxes nearby, " +
                            "your pickup code and a reminder about the pickup window.",
                    ),
                t("Когда появится версия для Android?", "Android нұсқасы қашан шығады?", "When is the Android version coming?") to
                    t(
                        "Скоро — приложение готовится к публикации в Google Play. Как только оно выйдет, " +
                            "кнопка на этой странице станет активной.",
                        "Жақында — қосымша Google Play-де жариялауға дайындалып жатыр. Шыққан бойда " +
                            "осы беттегі батырма белсенді болады.",
                        "Soon — the app is being prepared for Google Play. As soon as it is out, " +
                            "the button on this page will become active.",
                    ),
                t("Что лежит в боксе?", "Бокске не салынған?", "What is in the box?") to
                    t(
                        "То, что осталось у заведения к концу дня: выпечка, готовые блюда, салаты, продукты с коротким сроком. " +
                            "Категорию и примерное описание видно заранее, точный состав — сюрприз.",
                        "Мекемеде күн соңында қалғаны: нан-тоқаш, дайын тағам, салат, мерзімі қысқа өнімдер. " +
                            "Санат пен шамамен сипаттама алдын ала көрінеді, нақты құрамы — сюрприз.",
                        "Whatever the venue has left at the end of the day: pastry, cooked dishes, salads, short-dated products. " +
                            "You see the category and a rough description in advance; the exact contents are a surprise.",
                    ),
                t("А если я не успею забрать?", "Алып кетуге үлгермесем ше?", "What if I cannot make it?") to
                    t(
                        "Отмените заказ в приложении до начала окна выдачи — бокс вернётся в продажу, а деньги придут полностью, " +
                            "вместе с сервисным сбором. Если не отменить и не прийти, сумма не возвращается.",
                        "Тапсырысты беру уақыты басталғанға дейін қосымшада болдырмаңыз — бокс сатылымға қайтады, ақша " +
                            "сервистік алыммен бірге толық қайтады. Болдырмай, келмесеңіз, сома қайтарылмайды.",
                        "Cancel the order in the app before the pickup window opens — the box goes back on sale and you get " +
                            "everything back, service fee included. If you neither cancel nor show up, the money is not returned.",
                    ),
                t("Как связаться с поддержкой?", "Қолдаумен қалай байланысуға болады?", "How do I reach support?") to
                    t(
                        "Напишите в чат поддержки в приложении или на info@sarqytapp.com.",
                        "Қосымшадағы қолдау чатына немесе info@sarqytapp.com мекенжайына жазыңыз.",
                        "Write to the support chat in the app or to info@sarqytapp.com.",
                    ),
            ),
        )
    }
}

// ── Скачать ──────────────────────────────────────────────────

@Composable
private fun DownloadBand() {
    Section({ classes(PSS.section); id(Anchor.DOWNLOAD) }) {
        Div({ classes(LS.band) }) {
            Div {
                H2({ classes(PSS.h2) }) {
                    Text(t("Скачайте Sarqyt App", "Sarqyt App жүктеп алыңыз", "Get Sarqyt App"))
                }
                P({ classes(PSS.sectionLead) }) {
                    Text(
                        t(
                            "Для iPhone — уже в App Store. Версия для Android скоро появится в Google Play.",
                            "iPhone үшін — App Store-да бар. Android нұсқасы жақында Google Play-де шығады.",
                            "For iPhone — out now on the App Store. The Android version is coming soon to Google Play.",
                        ),
                    )
                }
            }
            Div({ classes(LS.bandActions) }) { StoreBadges() }
        }
    }
}

// ── Наклейка у кассы ─────────────────────────────────────────

/**
 * Адрес `/q/<токен>`, открытый камерой телефона.
 *
 * Выдачу по QR подтверждает только приложение: там у гостя есть вход и
 * его заказ, а сканер внутри приложения разбирает тот же адрес. Сайт
 * лишь подсказывает, где сканировать, и не угадывает заказ сам.
 */
@Composable
fun PickupInApp() {
    Section({ classes(PSS.section) }) {
        Div({ classes(LS.band) }) {
            Div {
                H2({ classes(PSS.h2) }) {
                    Text(t("Отсканируйте код в приложении", "Кодты қосымшада сканерлеңіз", "Scan this code in the app"))
                }
                P({ classes(PSS.sectionLead) }) {
                    Text(
                        t(
                            "Чтобы получить заказ, откройте Sarqyt App, перейдите в «Заказы» и отсканируйте QR-код на кассе ещё раз. " +
                                "Можно и просто назвать кассиру код выдачи из заказа.",
                            "Тапсырысты алу үшін Sarqyt App ашып, «Тапсырыстар» бөліміне өтіп, кассадағы QR-кодты қайта сканерлеңіз. " +
                                "Кассирге тапсырыстағы беру кодын айтсаңыз да болады.",
                            "To collect your order, open Sarqyt App, go to Orders and scan the QR code at the till again. " +
                                "Or simply tell the cashier the pickup code from your order.",
                        ),
                    )
                }
            }
            Div({ classes(LS.bandActions) }) { StoreBadges() }
        }
    }
    Div({ classes(LS.footerSpace) })
}

// ── Логотипы магазинов ───────────────────────────────────────

private const val APPLE_LOGO =
    """<svg width="26" height="26" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M16.37 12.64c-.02-2.3 1.88-3.4 1.96-3.46-1.07-1.56-2.73-1.78-3.32-1.8-1.41-.14-2.76.83-3.47.83-.72 0-1.82-.81-2.99-.79-1.54.02-2.96.9-3.75 2.27-1.6 2.78-.41 6.89 1.15 9.14.76 1.1 1.67 2.34 2.86 2.3 1.15-.05 1.58-.74 2.97-.74 1.38 0 1.77.74 2.98.72 1.23-.02 2.01-1.12 2.76-2.23.87-1.28 1.23-2.52 1.25-2.58-.03-.01-2.39-.92-2.4-3.66ZM14.1 5.9c.63-.77 1.06-1.83.94-2.9-.91.04-2.01.61-2.67 1.37-.58.67-1.1 1.76-.96 2.8 1.01.08 2.05-.52 2.69-1.27Z"/></svg>"""

private const val PLAY_LOGO =
    """<svg width="24" height="24" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M4.1 2.6c-.2.2-.3.6-.3 1v16.8c0 .4.1.8.3 1l9.4-9.4L4.1 2.6Zm10.6 10.6 2.6 2.6-11 6.3c-.4.2-.8.2-1.1.1l9.5-9Zm0-2.4L5.2 1.8c.3-.1.7-.1 1.1.1l11 6.3-2.6 2.6Zm3.7 4.4-3-3 3-3 3.3 1.9c.9.5.9 1.8 0 2.3l-3.3 1.8Z"/></svg>"""

private const val STATUS_ICONS =
    """<svg width="42" height="11" viewBox="0 0 42 11" fill="currentColor" aria-hidden="true"><path d="M8 2.2a8.6 8.6 0 0 1 6.1 2.5l1-1A10 10 0 0 0 8 .8 10 10 0 0 0 .9 3.7l1 1A8.6 8.6 0 0 1 8 2.2Zm0 3a5.6 5.6 0 0 1 4 1.6l1-1a7 7 0 0 0-10 0l1 1a5.6 5.6 0 0 1 4-1.6Zm0 3a2.6 2.6 0 0 1 1.8.8L8 10.8 6.2 9A2.6 2.6 0 0 1 8 8.2Z"/><rect x="19.5" y=".5" width="19" height="10" rx="3" fill="none" stroke="currentColor" opacity=".45"/><rect x="21" y="2" width="16" height="7" rx="1.6"/><rect x="39.6" y="3.6" width="1.6" height="3.8" rx=".8" opacity=".45"/></svg>"""
