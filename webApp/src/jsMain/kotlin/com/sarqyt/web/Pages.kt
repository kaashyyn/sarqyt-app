package com.sarqyt.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.web.i18n.t
import com.sarqyt.web.partner.PSS
import com.sarqyt.web.partner.SERVICE_FEE
import com.sarqyt.web.partner.SERVICE_PERCENT
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.H3
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * Текстовые страницы сайта: то, что раньше висело в подвале ссылками «#».
 *
 * Собраны из тех же классов, что партнёрский лендинг ([PSS]): фон, шапка
 * и подвал у витрины общие, и страница «О проекте» не должна выглядеть
 * как чужая вкладка. Своих стилей здесь нет намеренно — новый файл со
 * стилями означал бы второй набор отступов и заголовков, который начнёт
 * расходиться с остальным сайтом на первой же правке.
 *
 * Цифр, которых мы не считаем, на этих страницах нет: «спасено N кг» уже
 * однажды убрали из подвала как выдуманное. Здесь только то, что верно
 * по устройству продукта — сбор $SERVICE_FEE ₸ поверх цены, ноль за
 * подключение, города, в которых мы работаем.
 */
enum class Page(val slug: String) {
    ABOUT("about"),
    HOW("how"),
    CAREERS("careers"),
    BLOG("blog"),
    PRICING("pricing"),
    ;

    companion object {
        fun bySlug(slug: String): Page? = entries.find { it.slug == slug }
    }
}

/** Заголовок вкладки: попадает в историю, закладки и выдачу поисковиков. */
fun Page.title(): String = when (this) {
    Page.ABOUT -> t("О проекте · Sarqyt App", "Жоба туралы · Sarqyt App", "About · Sarqyt App")
    Page.HOW -> t("Как это работает · Sarqyt App", "Қалай жұмыс істейді · Sarqyt App", "How it works · Sarqyt App")
    Page.CAREERS -> t("Карьера · Sarqyt App", "Мансап · Sarqyt App", "Careers · Sarqyt App")
    Page.BLOG -> t("Блог · Sarqyt App", "Блог · Sarqyt App", "Blog · Sarqyt App")
    Page.PRICING -> t("Тарифы · Sarqyt App", "Тарифтер · Sarqyt App", "Pricing · Sarqyt App")
}

@Composable
fun InfoPage(page: Page, onHome: () -> Unit) {
    Section({ classes(PSS.section) }) {
        Div({
            classes(PSS.textLink)
            style {
                property("display", "inline-flex")
                property("align-items", "center")
                property("gap", "6px")
                property("font-size", "14px")
                property("margin-bottom", "22px")
            }
            onClick { onHome() }
        }) {
            Icon(Ic.chevronLeft(16))
            Text(t("К витрине", "Витринаға", "Back to storefront"))
        }
    }

    when (page) {
        Page.ABOUT -> AboutPage()
        Page.HOW -> HowPage()
        Page.CAREERS -> CareersPage()
        Page.BLOG -> BlogPage()
        Page.PRICING -> PricingPage()
    }
}

// ─────────────────────────────────────────────────────────────
// Общие кирпичики
// ─────────────────────────────────────────────────────────────

/**
 * Шапка страницы.
 *
 * H1 здесь [PSS.heroTitle], а не [PSS.h2]: на странице он один, и он же —
 * то, что покажет поисковик в выдаче.
 */
@Composable
private fun PageHead(eyebrow: String, title: String, lead: String) {
    Section({ classes(PSS.section); style { property("padding-top", "0") } }) {
        Div({ classes(PSS.eyebrow) }) {
            Span({ classes(PSS.pulseDot) })
            Text(eyebrow)
        }
        H1({ classes(PSS.heroTitle); style { property("margin-top", "18px") } }) { Text(title) }
        P({ classes(PSS.heroLead); style { property("max-width", "760px") } }) { Text(lead) }
    }
}

@Composable
private fun Block(title: String, lead: String? = null, content: @Composable () -> Unit) {
    Section({ classes(PSS.section) }) {
        Div({ classes(PSS.sectionHead) }) {
            H2({ classes(PSS.h2) }) { Text(title) }
            if (lead != null) P({ classes(PSS.sectionLead) }) { Text(lead) }
        }
        content()
    }
}

@Composable
private fun Feature(icon: String, title: String, text: String) {
    Div({ classes(PSS.featureCard) }) {
        Div({ classes(PSS.featureIcon) }) { Icon(icon) }
        H3({ classes(PSS.featureTitle) }) { Text(title) }
        P({ classes(PSS.featureText) }) { Text(text) }
    }
}

@Composable
private fun Step(n: Int, title: String, text: String) {
    Div({ classes(PSS.featureCard) }) {
        Span({ classes(PSS.stepNum) }) { Text(n.toString()) }
        H3({ classes(PSS.featureTitle) }) { Text(title) }
        P({ classes(PSS.featureText) }) { Text(text) }
    }
}

@Composable
private fun Figure(num: String, caption: String) {
    Div({ classes(PSS.figure) }) {
        Div({ classes(PSS.figureNum) }) { Text(num) }
        Div({ classes(PSS.figureCap) }) { Text(caption) }
    }
}

/**
 * Ряд крупных цифр — тот же блок, что на партнёрском лендинге.
 *
 * Шире оригинала: там он стоит в узкой колонке рядом с формой заявки,
 * здесь под ним пустая страница, и три карточки по 170 пикселей у левого
 * края смотрелись бы обрезком чужого макета.
 */
@Composable
private fun Figures(content: @Composable () -> Unit) {
    Section({ classes(PSS.section); style { property("padding-top", "clamp(26px,3vw,44px)") } }) {
        Div({ classes(PSS.figures); style { property("max-width", "880px"); property("margin-top", "0") } }) { content() }
    }
}

/** Складные вопросы. Открыт первый: закрытый список читают реже. */
@Composable
private fun Faq(items: List<Pair<String, String>>) {
    var open by remember { mutableStateOf(0) }

    Div({ classes(PSS.faq) }) {
        items.forEachIndexed { i, (question, answer) ->
            Div({ classes(PSS.faqItem) }) {
                Button({
                    classes(PSS.faqBtn)
                    attr("aria-expanded", (i == open).toString())
                    onClick { open = if (open == i) -1 else i }
                }) {
                    Text(question)
                    Span({ if (i == open) classes(PSS.faqSign, PSS.faqSignOn) else classes(PSS.faqSign) }) {
                        Icon(Ic.chevronDown(18))
                    }
                }
                if (i == open) Div({ classes(PSS.faqBody) }) { Text(answer) }
            }
        }
    }
}

/**
 * Кнопки внизу страницы.
 *
 * Ссылками, а не onClick: «Подключить заведение» ведёт на другой раздел,
 * и его открывают в новой вкладке чаще, чем нажимают — у владельца кафе
 * страница с условиями обычно остаётся открытой рядом.
 */
@Composable
private fun Cta(primary: Pair<String, String>, secondary: Pair<String, String>? = null) {
    Section({ classes(PSS.section) }) {
        Div({
            style {
                property("display", "flex")
                property("flex-wrap", "wrap")
                property("gap", "12px")
                property("margin-top", "8px")
            }
        }) {
            A(primary.second, {
                classes(PSS.btn, PSS.btnPrimary)
                style { property("flex", "none"); property("padding", "0 30px"); property("text-decoration", "none") }
            }) {
                Text(primary.first)
                Icon(Ic.arrowRight(16))
            }
            if (secondary != null) {
                A(secondary.second, {
                    classes(PSS.btn, PSS.btnGhost)
                    style { property("flex", "none"); property("padding", "0 30px"); property("text-decoration", "none") }
                }) { Text(secondary.first) }
            }
        }
    }
}

private fun pagePath(page: Page): String = WebConfig.BASE_PATH + page.slug

private const val MAIL = "karaulsyngys89@gmail.com"

// ─────────────────────────────────────────────────────────────
// О проекте
// ─────────────────────────────────────────────────────────────

@Composable
private fun AboutPage() {
    PageHead(
        t("Проект из Алматы", "Алматыдағы жоба", "A project from Almaty"),
        t("О проекте", "Жоба туралы", "About Sarqyt"),
        t(
            "Сарқыт — то, что забирают с дастархана домой. Слово знакомо каждому в Казахстане, и означает оно " +
                "ровно то, чем мы занимаемся: хорошая еда доедается, а не выбрасывается. Sarqyt App показывает, " +
                "что осталось у кафе и пекарен рядом с вами к концу дня, и позволяет забрать это примерно за треть цены.",
            "Сарқыт — дастарқаннан үйге алып кететін тағам. Бұл сөзді Қазақстанда әркім біледі, ал мағынасы — " +
                "біздің ісіміздің дәл өзі: жақсы тағам қоқысқа емес, дастарқанға барады. Sarqyt App жаныңыздағы " +
                "кафе мен наубайханаларда күн соңында не қалғанын көрсетеді және оны шамамен үштен бір бағаға алуға мүмкіндік береді.",
            "Sarqyt is the food you take home from the dastarkhan. Everyone in Kazakhstan knows the word, and it " +
                "means exactly what we do: good food gets eaten instead of binned. Sarqyt App shows what cafés and " +
                "bakeries near you have left at the end of the day, and lets you take it for about a third of the price.",
        ),
    )

    Figures {
        Figure(
            t("⅓ цены", "⅓ баға", "⅓ of the price"),
            t(
                "примерно столько стоит бокс с едой, которую иначе списали бы",
                "әйтпесе есептен шығарылатын тағамы бар бокс шамамен осындай тұрады",
                "roughly what a box of otherwise written-off food costs",
            ),
        )
        Figure(
            "0 ₸",
            t(
                "берём с заведения за подключение, кабинет и оборудование",
                "мекемеден қосылу, кабинет және жабдық үшін аламыз",
                "we charge venues to join — dashboard and equipment included",
            ),
        )
        Figure(
            t("4 города", "4 қала", "4 cities"),
            t(
                "Алматы, Астана, Шымкент и Қарағанды — и дальше по стране",
                "Алматы, Астана, Шымкент және Қарағанды — әрі қарай ел бойынша",
                "Almaty, Astana, Shymkent and Karaganda — more to come",
            ),
        )
    }

    Block(
        t("Зачем это нужно", "Не үшін керек", "Why this exists"),
        t(
            "Кафе и пекарни каждый вечер остаются с едой, которую нельзя продать завтра. Она уже стоила продуктов, " +
                "работы повара и места на полке — и уезжает на полигон. Одновременно рядом живут люди, для которых " +
                "цена в меню высоковата. Мы соединяем эти две стороны, и обе остаются в выигрыше.",
            "Кафе мен наубайханаларда әр кеш сайын ертең сатуға болмайтын тағам қалады. Ол азық-түлікке, аспаздың " +
                "жұмысына және сөредегі орынға түсіп қойған — сосын полигонға кетеді. Сол уақытта жақын жерде мәзірдегі " +
                "баға қымбат көрінетін адамдар тұрады. Біз осы екі жақты қосамыз, екеуі де ұтады.",
            "Every evening cafés and bakeries are left with food they cannot sell tomorrow. It already cost them " +
                "ingredients, a cook's time and shelf space — and it goes to landfill. Meanwhile people live nearby " +
                "for whom the menu price is a stretch. We connect the two sides, and both come out ahead.",
        ),
    ) {
        Div({ classes(PSS.cardsGrid) }) {
            Feature(
                Ic.leaf(22),
                t("Еда доедается", "Тағам желінеді", "Food gets eaten"),
                t(
                    "Каждый бокс — это порции, которые не поедут на полигон и не превратятся в метан. " +
                        "Приготовленная еда — самый дорогой мусор, который бывает.",
                    "Әр бокс — полигонға кетпейтін және метанға айналмайтын порциялар. " +
                        "Дайындалған тағам — ең қымбат қоқыс.",
                    "Every box is portions that will not reach a landfill or turn into methane. " +
                        "Cooked food is the most expensive rubbish there is.",
                ),
            )
            Feature(
                Ic.wallet(22),
                t("Заведение возвращает деньги", "Мекеме ақшасын қайтарады", "Venues get money back"),
                t(
                    "Списание превращает потраченное в ноль. Бокс уходит дешевле обычного, но эта сумма — " +
                        "деньги, которых при списании не было бы вовсе.",
                    "Есептен шығару жұмсалғанды нөлге айналдырады. Бокс арзанырақ кетеді, бірақ бұл сома — " +
                        "есептен шығарғанда мүлдем болмайтын ақша.",
                    "A write-off turns spending into zero. A box sells for less than usual, but that amount is " +
                        "money a write-off would never have brought in.",
                ),
            )
            Feature(
                Ic.users(22),
                t("Человек ест лучше", "Адам жақсырақ тамақтанады", "People eat better"),
                t(
                    "Та же пекарня и та же кухня, только вечером и за треть цены. Многие впервые заходят " +
                        "в заведение именно так — и потом возвращаются уже за полную.",
                    "Сол наубайхана, сол ас үй, тек кешке және үштен бір бағаға. Көбі мекемеге алғаш рет осылай " +
                        "кіреді — сосын толық бағаға қайта оралады.",
                    "The same bakery and the same kitchen, only in the evening and for a third of the price. " +
                        "Many people first walk into a venue this way — and come back at full price later.",
                ),
            )
        }
    }

    Block(
        t("Как мы зарабатываем", "Біз қалай табыс табамыз", "How we make money"),
        t(
            "Об этом стоит сказать прямо: непонятная экономика — первый вопрос и у заведения, и у покупателя.",
            "Бұл туралы ашық айтқан жөн: түсініксіз экономика — мекеменің де, сатып алушының да бірінші сұрағы.",
            "Worth saying plainly: unclear economics is the first question both venues and buyers ask.",
        ),
    ) {
        Div({ classes(PSS.cardsGrid) }) {
            Feature(
                Ic.shield(22),
                t(
                    "Цена за сервис $SERVICE_FEE ₸ + $SERVICE_PERCENT%",
                    "Сервис бағасы $SERVICE_FEE ₸ + $SERVICE_PERCENT%",
                    "Service price: $SERVICE_FEE ₸ + $SERVICE_PERCENT%",
                ),
                t(
                    "Его платит покупатель сверх цены бокса — это и есть наш доход. Заведению уходит вся " +
                        "цена, которую оно поставило.",
                    "Оны сатып алушы бокс бағасының үстіне төлейді — бұл біздің табысымыз. Мекемеге өзі қойған " +
                        "толық баға түседі.",
                    "The buyer pays it on top of the box price — that is our income. The venue receives the full " +
                        "price it set.",
                ),
            )
            Feature(
                Ic.store(22),
                t("С заведений — ничего", "Мекемелерден — ештеңе", "Nothing from venues"),
                t(
                    "Ни абонплаты, ни процента с продаж, ни платы за подключение. Дни без публикаций тоже " +
                        "ничего не стоят.",
                    "Абоненттік төлем де, сатылымнан пайыз да, қосылу ақысы да жоқ. Жарияланымсыз күндер де " +
                        "ештеңеге түспейді.",
                    "No subscription, no cut of sales, no joining fee. Days without publications cost nothing either.",
                ),
            )
            Feature(
                Ic.bolt(22),
                t("Никакой скрытой платы", "Жасырын төлем жоқ", "No hidden charges"),
                t(
                    "Покупатель видит цену бокса и сбор отдельными строками до оплаты, заведение — расшифровку " +
                        "по каждому заказу в кабинете.",
                    "Сатып алушы бокс бағасы мен алымды төлеуге дейін бөлек жолмен көреді, мекеме — кабинетте " +
                        "әр тапсырыс бойынша толық есепті.",
                    "Buyers see the box price and the fee as separate lines before paying; venues see an " +
                        "itemised breakdown per order in the dashboard.",
                ),
            )
        }
    }

    Block(
        t("Кто мы", "Біз кімбіз", "Who we are"),
    ) {
        P({ classes(PSS.sectionLead); style { property("max-width", "760px"); property("margin-top", "0") } }) {
            Text(
                t(
                    "Небольшая команда из Алматы. Мы делаем приложение, сайт и кабинет для заведений сами — " +
                        "и сами же отвечаем на письма. Если что-то работает не так или у вас есть предложение, " +
                        "пишите на $MAIL: письмо дойдёт до тех, кто это писал.",
                    "Алматыдағы шағын команда. Қосымшаны, сайтты және мекемелерге арналған кабинетті өзіміз жасаймыз — " +
                        "хаттарға да өзіміз жауап береміз. Бірдеңе дұрыс жұмыс істемесе немесе ұсынысыңыз болса, " +
                        "$MAIL мекенжайына жазыңыз: хат оны жазғандардың өзіне жетеді.",
                    "A small team in Almaty. We build the app, the site and the venue dashboard ourselves — and we " +
                        "answer the mail ourselves too. If something is broken or you have an idea, write to $MAIL: " +
                        "it reaches the people who wrote the thing.",
                ),
            )
        }
    }

    Cta(
        t("Посмотреть боксы рядом", "Жақындағы бокстарды көру", "See boxes near you") to WebConfig.BASE_PATH,
        t("Подключить заведение", "Мекемені қосу", "Add your venue") to partnerUrl(),
    )
}

// ─────────────────────────────────────────────────────────────
// Как это работает
// ─────────────────────────────────────────────────────────────

@Composable
private fun HowPage() {
    PageHead(
        t("Для покупателя", "Сатып алушыға", "For buyers"),
        t("Как это работает", "Қалай жұмыс істейді", "How it works"),
        t(
            "Заведение собирает то, что осталось к концу дня, в сюрприз-бокс и ставит на него цену примерно " +
                "втрое ниже обычной. Вы бронируете бокс в приложении или на сайте, оплачиваете в Kaspi и забираете " +
                "его сами в окно выдачи — курьера здесь нет.",
            "Мекеме күн соңында қалғанын сюрприз-бокске жинап, оған әдеттегіден шамамен үш есе арзан баға қояды. " +
                "Сіз боксты қосымшада немесе сайтта брондап, Kaspi арқылы төлейсіз және беру уақытында өзіңіз " +
                "алып кетесіз — курьер жоқ.",
            "The venue packs what is left at the end of the day into a surprise box and prices it at roughly a " +
                "third of the usual. You reserve the box in the app or on the site, pay with Kaspi and collect it " +
                "yourself during the pickup window — there is no courier.",
        ),
    )

    Block(
        t("Четыре шага", "Төрт қадам", "Four steps"),
        t(
            "От «посмотрел, что рядом» до «забрал» — обычно меньше вечера.",
            "«Жанымда не бар екен» дегеннен «алып кеттім» дегенге дейін — әдетте бір кештен аз.",
            "From “let's see what's nearby” to “collected” usually takes less than an evening.",
        ),
    ) {
        Div({ classes(PSS.cardsGrid) }) {
            Step(
                1,
                t("Выбираете город и бокс", "Қала мен боксты таңдайсыз", "Pick your city and a box"),
                t(
                    "На витрине видно, что осталось прямо сейчас: заведение, категория, окно выдачи, старая и " +
                        "новая цена. Есть карта — по ней удобно искать то, что по дороге домой.",
                    "Витринада дәл қазір не қалғаны көрінеді: мекеме, санат, беру уақыты, ескі және жаңа баға. " +
                        "Карта бар — үйге қайтар жолдағыны іздеуге ыңғайлы.",
                    "The storefront shows what is left right now: the venue, the category, the pickup window, the " +
                        "old and the new price. There is a map, handy for finding something on your way home.",
                ),
            )
            Step(
                2,
                t("Бронируете и платите", "Брондап, төлейсіз", "Reserve and pay"),
                t(
                    "Оплата проходит в Kaspi. Сверх цены бокса добавляется цена за сервис — $SERVICE_FEE ₸ плюс $SERVICE_PERCENT% от цены бокса — " +
                        "это наша работа, заведению уходит полная цена бокса.",
                    "Төлем Kaspi арқылы өтеді. Бокс бағасының үстіне сервис бағасы қосылады — $SERVICE_FEE ₸ плюс бокс бағасының $SERVICE_PERCENT%-ы — " +
                        "бұл біздің жұмысымыз, мекемеге бокстың толық бағасы түседі.",
                    "Payment goes through Kaspi. A service price of $SERVICE_FEE ₸ plus $SERVICE_PERCENT% of the box price is added on top — " +
                        "that is our work; the venue receives the full box price.",
                ),
            )
            Step(
                3,
                t("Приходите в окно выдачи", "Беру уақытында келесіз", "Come during the pickup window"),
                t(
                    "Время указано в заказе. Оно короткое не просто так: бокс собирают из того, что осталось " +
                        "к закрытию, и раньше его физически ещё нет.",
                    "Уақыт тапсырыста көрсетілген. Ол тегін қысқа емес: бокс жабылар алдында қалғаннан жиналады, " +
                        "одан бұрын ол әлі жоқ.",
                    "The time is shown on the order. It is short for a reason: the box is packed from what is left " +
                        "at closing, and before that it physically does not exist yet.",
                ),
            )
            Step(
                4,
                t("Называете код", "Кодты айтасыз", "Give your code"),
                t(
                    "В заказе есть короткий код выдачи. Кассир вводит его в кабинете — и отдаёт бокс. " +
                        "Ничего печатать и сканировать не нужно.",
                    "Тапсырыста қысқа беру коды бар. Кассир оны кабинетке енгізеді — және боксты береді. " +
                        "Ештеңе басып шығарудың, сканерлеудің қажеті жоқ.",
                    "The order carries a short pickup code. The cashier types it into the dashboard and hands over " +
                        "the box. Nothing to print or scan.",
                ),
            )
        }
    }

    Block(
        t("Частые вопросы", "Жиі қойылатын сұрақтар", "Frequently asked"),
    ) {
        Faq(
            listOf(
                t("Что лежит в боксе?", "Бокске не салынған?", "What is in the box?") to
                    t(
                        "То, что осталось у заведения к концу дня и будет съедобным: выпечка, готовые блюда, салаты, " +
                            "продукты с коротким сроком. Категорию и примерное описание видно заранее, точный состав — нет: " +
                            "в этом и смысл сюрприз-бокса, и поэтому он стоит втрое дешевле.",
                        "Мекемеде күн соңында қалған және жеуге жарамды нәрсе: нан-тоқаш, дайын тағам, салат, мерзімі қысқа " +
                            "өнімдер. Санат пен шамамен сипаттама алдын ала көрінеді, нақты құрамы — жоқ: сюрприз-бокстың мәні " +
                            "осында, сондықтан ол үш есе арзан.",
                        "Whatever the venue has left at the end of the day and is still good: pastry, cooked dishes, salads, " +
                            "short-dated products. You see the category and a rough description in advance, but not the exact " +
                            "contents — that is the point of a surprise box, and why it costs a third of the price.",
                    ),
                t("Еда точно свежая?", "Тағам сөзсіз жаңа ма?", "Is the food fresh?") to
                    t(
                        "Да. В бокс кладут то, что сегодня продавалось в зале и просто не успело уйти. Просроченному " +
                            "в боксе не место — это условие подключения, и заведение подтверждает его при заявке.",
                        "Иә. Бокске бүгін залда сатылған, бірақ таралып үлгермеген тағам салынады. Мерзімі өткен тағамға " +
                            "боксте орын жоқ — бұл қосылу шарты, мекеме оны өтінім кезінде растайды.",
                        "Yes. A box holds what was on sale in the venue today and simply did not sell. Expired food has no " +
                            "place in a box — that is a condition of joining, confirmed by the venue when it applies.",
                    ),
                t("А если я не успею забрать?", "Алып кетуге үлгермесем ше?", "What if I cannot make it?") to
                    t(
                        "Отмените заказ в приложении до начала окна выдачи — бокс вернётся в продажу, а деньги " +
                            "придут вам полностью, вместе с сервисным сбором. Если не отменить и не прийти, заказ " +
                            "получает статус «не забрали»: бокс уже собрали и сняли с продажи, и сумма не возвращается.",
                        "Тапсырысты беру уақыты басталғанға дейін қосымшада болдырмаңыз — бокс сатылымға қайтады, " +
                            "ақша сервистік алыммен бірге толық қайтады. Болдырмасаңыз және келмесеңіз, тапсырыс " +
                            "«алынбады» мәртебесін алады: бокс жиналып, сатылымнан алынған, сома қайтарылмайды.",
                        "Cancel the order in the app before the pickup window opens — the box goes back on sale and " +
                            "you get everything back, service fee included. If you neither cancel nor show up, the order " +
                            "is marked “not collected”: the box was packed and taken out of sale, and the money is not returned.",
                    ),
                t("Нужно ли приложение?", "Қосымша керек пе?", "Do I need the app?") to
                    t(
                        "Нет, сайт умеет то же самое: посмотреть, забронировать и оплатить можно прямо здесь. " +
                            "Приложение удобнее тем, что показывает боксы рядом и напоминает об окне выдачи.",
                        "Жоқ, сайт та солай істейді: қарау, брондау және төлеу осында мүмкін. Қосымша жақындағы " +
                            "бокстарды көрсетіп, беру уақытын еске салатынымен ыңғайлы.",
                        "No, the site does the same: browse, reserve and pay right here. The app is handier because it " +
                            "shows boxes near you and reminds you about the pickup window.",
                    ),
                t("Можно вернуть деньги?", "Ақшаны қайтаруға бола ма?", "Can I get a refund?") to
                    t(
                        "Да, если заказ отменён до окна выдачи — вами или самим заведением, когда оно не смогло " +
                            "собрать бокс. Возврат полный, включая сервисный сбор, тем же способом, которым платили. " +
                            "Если с продукцией что-то не так — напишите в поддержку, разберём вместе с заведением.",
                        "Иә, тапсырыс беру уақытына дейін болдырылмаса — сіз немесе бокс жинай алмаған мекеменің өзі. " +
                            "Қайтару толық, сервистік алыммен қоса, төлеген тәсіліңізбен. Тағамда бірдеңе дұрыс болмаса — " +
                            "қолдауға жазыңыз, мекемемен бірге қараймыз.",
                        "Yes, if the order is cancelled before the pickup window — by you, or by the venue when it could " +
                            "not pack the box. The refund is full, service fee included, by the same method you paid with. " +
                            "If something is wrong with the food, write to support and we will look into it with the venue.",
                    ),
            ),
        )
    }

    Cta(
        t("Посмотреть боксы рядом", "Жақындағы бокстарды көру", "See boxes near you") to WebConfig.BASE_PATH,
        t("Написать в поддержку", "Қолдауға жазу", "Contact support") to WebConfig.BASE_PATH + "support",
    )
}

// ─────────────────────────────────────────────────────────────
// Тарифы
// ─────────────────────────────────────────────────────────────

@Composable
private fun PricingPage() {
    PageHead(
        t("Для заведений", "Мекемелерге", "For venues"),
        t("Тарифы", "Тарифтер", "Pricing"),
        t(
            "Тариф один, и он бесплатный. С заведения мы не берём ни абонплаты, ни процента с его выручки: " +
                "Sarqyt App живёт на цене за сервис — $SERVICE_FEE ₸ плюс $SERVICE_PERCENT% от цены бокса, — " +
                "и платит её покупатель сверх вашей цены.",
            "Тариф біреу, әрі тегін. Мекемеден абоненттік төлем де, табысынан пайыз да алмаймыз: " +
                "Sarqyt App сервис бағасымен жұмыс істейді — $SERVICE_FEE ₸ плюс бокс бағасының " +
                "$SERVICE_PERCENT%-ы, — оны сатып алушы сіздің бағаңыздың үстіне төлейді.",
            "There is one plan, and it is free. We take no subscription and no cut of venue revenue: " +
                "Sarqyt App lives on the service price — $SERVICE_FEE ₸ plus $SERVICE_PERCENT% of the box " +
                "price — and the buyer pays it on top of yours.",
        ),
    )

    Figures {
        Figure(
            "0 ₸",
            t(
                "за подключение, кабинет и оборудование",
                "қосылу, кабинет және жабдық үшін",
                "to join — dashboard and equipment included",
            ),
        )
        Figure(
            "100%",
            t(
                "цены бокса остаётся заведению — из выручки не удерживаем ничего",
                "бокс бағасы мекемеде қалады — табыстан ештеңе ұстамаймыз",
                "of the box price stays with the venue — nothing is withheld",
            ),
        )
        Figure(
            "$SERVICE_FEE ₸ + $SERVICE_PERCENT%",
            t(
                "цена за сервис, её платит покупатель сверх цены бокса",
                "сервис бағасы, оны сатып алушы бокс бағасының үстіне төлейді",
                "service price, paid by the buyer on top of the box price",
            ),
        )
    }

    Block(
        t("Что входит", "Не кіреді", "What is included"),
        t(
            "Всё перечисленное — часть бесплатного подключения. Платных опций у нас нет.",
            "Барлығы тегін қосылудың бөлігі. Ақылы опциялар жоқ.",
            "Everything listed is part of joining for free. We have no paid options.",
        ),
    ) {
        Div({ classes(PSS.cardsGrid) }) {
            Feature(
                Ic.store(22),
                t("Кабинет заведения", "Мекеме кабинеті", "Venue dashboard"),
                t(
                    "Боксы на сегодня, заказы, выдача по коду и история выплат. Открывается в браузере " +
                        "телефона или планшета, который уже стоит на кассе.",
                    "Бүгінгі бокстар, тапсырыстар, код бойынша беру және төлемдер тарихы. Кассада тұрған " +
                        "телефон немесе планшет браузерінде ашылады.",
                    "Today's boxes, orders, code-based handover and payout history. Opens in the browser of the " +
                        "phone or tablet already at your till.",
                ),
            )
            Feature(
                Ic.users(22),
                t("Место в приложении", "Қосымшадағы орын", "A place in the app"),
                t(
                    "Заведение видно в каталоге и на карте города — в том числе тем, кто у вас ещё ни разу не был.",
                    "Мекеме қала каталогы мен картасында көрінеді — сізде әлі болмағандарға да.",
                    "Your venue appears in the catalogue and on the city map — including to people who have never " +
                        "been to you.",
                ),
            )
            Feature(
                Ic.wallet(22),
                t("Выплаты каждый вечер", "Күн сайын кешке төлем", "Payouts every evening"),
                t(
                    "Деньги приходят на счёт вашего ИП или ТОО в тот же вечер, одной суммой за день, " +
                        "с расшифровкой по каждому заказу в кабинете.",
                    "Ақша сол күні кешке ЖК немесе ЖШС шотына түседі, күніне бір сомамен, кабинетте әр " +
                        "тапсырыс бойынша толық есебімен.",
                    "Money arrives in your business bank account the same evening, one sum per day, " +
                        "itemised by order in your dashboard.",
                ),
            )
            Feature(
                Ic.phone(22),
                t("Поддержка на трёх языках", "Үш тілде қолдау", "Support in three languages"),
                t(
                    "Қазақша, по-русски и по-английски — в переписке, без очередей в тональном меню.",
                    "Қазақша, орысша және ағылшынша — хат арқылы, үнді мәзірдегі кезексіз.",
                    "Kazakh, Russian and English — over mail, with no phone queues.",
                ),
            )
        }
    }

    Block(
        t("Что не так с бесплатным", "Тегінде не бар", "The catch, honestly"),
    ) {
        P({ classes(PSS.sectionLead); style { property("max-width", "760px"); property("margin-top", "0") } }) {
            Text(
                t(
                    "Бесплатно не значит «пока не вырастем». С вашей выручки мы не берём ничего и брать не " +
                        "собираемся: наш доход — цена за сервис, и платит её покупатель. Она складывается из " +
                        "$SERVICE_FEE ₸ и $SERVICE_PERCENT% от цены бокса: постоянная часть покрывает работу вокруг " +
                        "заказа, процент — то, что растёт вместе с суммой платежа, вроде комиссии банка. Цену бокса " +
                        "вы получаете целиком в любом случае.",
                    "Тегін дегеніміз «өскенше ғана» деген сөз емес. Табысыңыздан ештеңе алмаймыз және алмақ емеспіз: " +
                        "біздің табысымыз — сервис бағасы, оны сатып алушы төлейді. Ол $SERVICE_FEE ₸ мен бокс " +
                        "бағасының $SERVICE_PERCENT%-ынан құралады: тұрақты бөлігі тапсырыс айналасындағы жұмысты " +
                        "өтейді, пайызы — банк комиссиясы сияқты төлем сомасымен бірге өсетінін. Бокс бағасы кез " +
                        "келген жағдайда сізге толық түседі.",
                    "Free does not mean “until we grow”. We take nothing from your revenue and do not intend to: our " +
                        "income is the service price, and the buyer pays it. It is $SERVICE_FEE ₸ plus " +
                        "$SERVICE_PERCENT% of the box price — the flat part covers the work around an order, the " +
                        "percentage covers what grows with the payment itself, like the bank’s cut. You keep the full " +
                        "box price either way.",
                ),
            )
        }
    }

    Block(
        t("Вопросы про деньги", "Ақша туралы сұрақтар", "Questions about money"),
    ) {
        Faq(
            listOf(
                t("Кто может подключиться?", "Кім қосыла алады?", "Who can join?") to
                    t(
                        "Кафе, пекарни, кофейни, рестораны, столовые, кулинарии и магазины у дома с действующим " +
                            "ИП или ТОО в Казахстане.",
                        "Қазақстанда жұмыс істеп тұрған ЖК немесе ЖШС-і бар кафелер, наубайханалар, кофеханалар, " +
                            "мейрамханалар, асханалар, кулинариялар және үй жанындағы дүкендер.",
                        "Cafés, bakeries, coffee shops, restaurants, canteens, delis and corner shops with a " +
                            "registered business in Kazakhstan.",
                    ),
                t("Какую цену ставить на бокс?", "Бокске қандай баға қою керек?", "What price should I set?") to
                    t(
                        "Обычно около трети от того, что содержимое стоило бы в зале. Цену вы ставите сами и " +
                            "меняете в любой день — мы в неё не вмешиваемся.",
                        "Әдетте залдағы құнының шамамен үштен бірі. Бағаны өзіңіз қоясыз және кез келген күні " +
                            "өзгертесіз — біз араласпаймыз.",
                        "Usually about a third of what the contents would cost in the venue. You set the price " +
                            "yourself and change it any day — we do not interfere.",
                    ),
                t("Есть ли минимум боксов?", "Ең аз бокс саны бар ма?", "Is there a minimum?") to
                    t(
                        "Нет. Можно поставить один бокс в день или не ставить вовсе: дни без публикаций ничего " +
                            "не стоят и ни на что не влияют.",
                        "Жоқ. Күніне бір бокс қоюға немесе мүлдем қоймауға болады: жарияланымсыз күндер ештеңеге " +
                            "түспейді және ештеңеге әсер етпейді.",
                        "No. You can list one box a day or none at all: days without publications cost nothing and " +
                            "affect nothing.",
                    ),
                t("Если покупатель не пришёл?", "Сатып алушы келмесе ше?", "What if the buyer never shows up?") to
                    t(
                        "Деньги остаются у заведения: бокс был собран и снят с продажи. В кабинете такой заказ " +
                            "отмечается как «не забрали» и попадает в выплату наравне с выданными.",
                        "Ақша мекемеде қалады: бокс жиналып, сатылымнан алынған. Кабинетте мұндай тапсырыс " +
                            "«алынбады» деп белгіленеді және берілгендермен бірдей төлемге кіреді.",
                        "The money stays with the venue: the box was packed and taken out of sale. In the dashboard " +
                            "such an order is marked “not collected” and goes into the payout like any other.",
                    ),
            ),
        )
    }

    Cta(
        t("Подключить заведение", "Мекемені қосу", "Add your venue") to partnerUrl(),
        t("Войти в кабинет", "Кабинетке кіру", "Sign in") to partnerUrl("#login"),
    )
}

// ─────────────────────────────────────────────────────────────
// Карьера
// ─────────────────────────────────────────────────────────────

/**
 * Страница карьеры без вакансий.
 *
 * Открытых позиций сейчас нет, и придумывать их ради солидности мы не
 * стали: человек потратит вечер на письмо, а в ответ получит «мы пока
 * не нанимаем». Вместо списка — что мы за команда и как написать так,
 * чтобы письмо не осталось без ответа.
 */
@Composable
private fun CareersPage() {
    PageHead(
        t("Команда", "Команда", "Team"),
        t("Карьера", "Мансап", "Careers"),
        t(
            "Открытых вакансий сейчас нет — команда маленькая, и мы честно говорим об этом, вместо того чтобы " +
                "держать на сайте список позиций, которых не существует. Но письма читаем все: если вы делаете " +
                "то, что нам понадобится через месяц, лучше познакомиться заранее.",
            "Қазір ашық вакансия жоқ — команда шағын, және біз жоқ позициялардың тізімін ұстағаннан гөрі, бұл " +
                "туралы ашық айтамыз. Бірақ хаттардың бәрін оқимыз: бір айдан кейін керек болатын істі істесеңіз, " +
                "алдын ала танысқан дұрыс.",
            "We have no open roles right now — the team is small, and we would rather say so than keep a list of " +
                "positions that do not exist. We do read every letter though: if you do something we will need in a " +
                "month, it is better to meet early.",
        ),
    )

    Block(
        t("Как мы работаем", "Біз қалай жұмыс істейміз", "How we work"),
        t(
            "Чтобы вы понимали, во что ввязываетесь, до того как напишете письмо.",
            "Хат жазбас бұрын неге араласатыныңызды түсінуіңіз үшін.",
            "So you know what you are getting into before you write.",
        ),
    ) {
        Div({ classes(PSS.cardsGrid) }) {
            Feature(
                Ic.bolt(22),
                t("Маленькая команда", "Шағын команда", "A small team"),
                t(
                    "Приложение, сайт, сервер и кабинет заведения делают одни и те же люди. Задача редко " +
                        "заканчивается на границе своей области.",
                    "Қосымшаны, сайтты, серверді және мекеме кабинетін бір адамдар жасайды. Тапсырма өз саласының " +
                        "шекарасында сирек аяқталады.",
                    "The app, the site, the server and the venue dashboard are built by the same people. Tasks rarely " +
                        "stop at the edge of your own area.",
                ),
            )
            Feature(
                Ic.store(22),
                t("Рядом с заведениями", "Мекемелердің қасында", "Close to the venues"),
                t(
                    "Мы ездим по кафе и пекарням, стоим у кассы в час выдачи и правим интерфейс по тому, что " +
                        "там видно, а не по тому, как задумывали.",
                    "Кафе мен наубайханаларды аралаймыз, беру сағатында кассада тұрамыз және интерфейсті " +
                        "ойлағанымыз бойынша емес, сол жерде көргеніміз бойынша түзетеміз.",
                    "We visit cafés and bakeries, stand at the till during the pickup hour and fix the interface by " +
                        "what we see there, not by what we planned.",
                ),
            )
            Feature(
                Ic.users(22),
                t("Три языка", "Үш тіл", "Three languages"),
                t(
                    "Продукт говорит қазақша, по-русски и по-английски. Текст здесь — часть работы, а не то, " +
                        "что дописывают в конце.",
                    "Өнім қазақша, орысша және ағылшынша сөйлейді. Мәтін мұнда — соңында жазылатын нәрсе емес, " +
                        "жұмыстың бөлігі.",
                    "The product speaks Kazakh, Russian and English. Copy is part of the work here, not something " +
                        "bolted on at the end.",
                ),
            )
        }
    }

    Block(
        t("Если хотите написать", "Жазғыңыз келсе", "If you want to write"),
    ) {
        P({ classes(PSS.sectionLead); style { property("max-width", "760px"); property("margin-top", "0") } }) {
            Text(
                t(
                    "Пишите на $MAIL. Полезнее всего — ссылка на то, что вы сделали, и пара строк о том, что в " +
                        "Sarqyt App вы бы поправили первым делом. Резюме на три страницы можно не прикладывать: " +
                        "мы всё равно начнём с работы, а не со списка мест.",
                    "$MAIL мекенжайына жазыңыз. Ең пайдалысы — жасаған ісіңізге сілтеме және Sarqyt App-те бірінші " +
                        "болып нені түзететініңіз туралы бірер жол. Үш беттік түйіндемені тіркемесеңіз де болады: " +
                        "біз бәрібір жұмыстан бастаймыз, жұмыс орындарының тізімінен емес.",
                    "Write to $MAIL. The most useful thing is a link to something you have made and a couple of lines " +
                        "on what you would fix in Sarqyt App first. No need for a three-page CV: we start from the work, " +
                        "not from a list of employers.",
                ),
            )
        }
    }

    Cta(
        t("Написать нам", "Бізге жазу", "Write to us") to "mailto:$MAIL",
        t("О проекте", "Жоба туралы", "About the project") to pagePath(Page.ABOUT),
    )
}

// ─────────────────────────────────────────────────────────────
// Блог
// ─────────────────────────────────────────────────────────────

/**
 * Блог до первых статей.
 *
 * Ссылка в подвале была на «#», и соблазн был поставить сюда три
 * выдуманные заметки с датами. Пустое состояние честнее: как только
 * материалы появятся, они встанут на место этого блока.
 */
@Composable
private fun BlogPage() {
    PageHead(
        t("Журнал", "Журнал", "Journal"),
        t("Блог", "Блог", "Blog"),
        t(
            "Здесь будут разборы: сколько еды на самом деле уходит в мусор у кафе, как заведения считают " +
                "списание, что происходит с непроданным хлебом и почему сюрприз-бокс дешевле того же товара с полки. " +
                "Первых материалов пока нет — публиковать текст ради текста мы не будем.",
            "Мұнда талдаулар болады: кафеде шын мәнінде қанша тағам қоқысқа кетеді, мекемелер есептен шығаруды " +
                "қалай санайды, сатылмаған нанмен не болады және сюрприз-бокс сөредегі сол тауардан неге арзан. " +
                "Алғашқы материалдар әзірге жоқ — мәтін үшін мәтін жазбаймыз.",
            "This is where the write-ups will go: how much food actually reaches the bin at a café, how venues count " +
                "write-offs, what happens to unsold bread, and why a surprise box costs less than the same goods on the " +
                "shelf. There is nothing published yet — we are not going to post text for the sake of text.",
        ),
    )

    Section({ classes(PSS.section) }) {
        Div({ classes(S.emptyBox) }) {
            Div({ classes(S.emptyMark) }) { Icon(Ic.emptyResult(48)) }
            P({ style { property("margin", "0"); property("font-size", "15px") } }) {
                Text(
                    t(
                        "Пока пусто. Хотите узнать о первой статье — напишите на $MAIL, пришлём ссылку.",
                        "Әзірге бос. Алғашқы мақала туралы білгіңіз келсе — $MAIL мекенжайына жазыңыз, сілтеме жібереміз.",
                        "Empty for now. Want to hear about the first post? Write to $MAIL and we will send the link.",
                    ),
                )
            }
        }
    }

    Cta(
        t("Как это работает", "Қалай жұмыс істейді", "How it works") to pagePath(Page.HOW),
        t("О проекте", "Жоба туралы", "About the project") to pagePath(Page.ABOUT),
    )
}
