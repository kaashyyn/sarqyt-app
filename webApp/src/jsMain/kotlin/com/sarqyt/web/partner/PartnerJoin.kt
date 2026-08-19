package com.sarqyt.web.partner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.sarqyt.api.DEFAULT_SERVICE_FEE
import com.sarqyt.api.SERVICE_FEE_PERCENT
import com.sarqyt.api.PartnerApplicationRequest
import com.sarqyt.model.Category
import com.sarqyt.model.City
import com.sarqyt.web.Ic
import com.sarqyt.web.Icon
import com.sarqyt.web.grouped
import com.sarqyt.web.i18n.cityTitle
import com.sarqyt.web.i18n.apiErrorText
import com.sarqyt.web.legalPage
import com.sarqyt.web.i18n.Lang
import org.jetbrains.compose.web.dom.A
import com.sarqyt.web.i18n.L
import com.sarqyt.web.i18n.t
import com.sarqyt.web.i18n.title
import com.sarqyt.web.net.WebApi
import com.sarqyt.web.ui.FS
import com.sarqyt.web.ui.FloatArea
import com.sarqyt.web.ui.FloatField
import com.sarqyt.web.ui.EmailField
import com.sarqyt.web.ui.PhoneField
import com.sarqyt.web.ui.looksLikeEmail
import com.sarqyt.web.ui.formatPhone
import com.sarqyt.web.net.WebApiException
import com.sarqyt.web.style
import com.sarqyt.web.tenge
import kotlinx.browser.window
import kotlinx.coroutines.launch
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.H3
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * Экран подключения заведения.
 *
 * Форма стоит первым экраном справа от короткого объяснения, а не под
 * длинным лендингом: человек, который дошёл до partner.sarqytapp.com,
 * уже что-то о нас знает, и заставлять его прокручивать три экрана до
 * поля «Название» — самый дешёвый способ его потерять. Всё остальное
 * (почему, как устроено, сколько выходит) лежит ниже — для тех, кто
 * пришёл смотреть, а не подключаться.
 */

/**
 * Сервисный сбор Sarqyt App: 350 ₸ за бокс, и платит их покупатель.
 *
 * Сбор добавляется к цене сверху, а не удерживается из выручки: заведение
 * получает ровно ту цену, которую само поставило. Это и есть главный
 * аргумент на этой странице — «мы ничего у вас не забираем».
 */
const val SERVICE_FEE = DEFAULT_SERVICE_FEE

/** Переменная часть цены за сервис, % от цены бокса. */
const val SERVICE_PERCENT = SERVICE_FEE_PERCENT

@Composable
fun JoinScreen(onLogin: () -> Unit) {
    // Порядок в разметке — это же порядок на телефоне: заголовок, форма,
    // аргументы. На широком экране сетка расставляет их по колонкам сама.
    Div({ classes(PSS.hero) }) {
        PitchHead()
        Div({ classes(PSS.cardWrap) }) { JoinCard(onLogin) }
        PitchProof(onLogin)
    }

    WhySection()
    HowSection()
    CalculatorSection()
    FaqSection()
}

// ── Левая колонка ────────────────────────────────────────────

@Composable
private fun PitchHead() {
    Div({ classes(PSS.heroHead) }) {
        Div({ classes(PSS.eyebrow) }) {
            Span({ classes(PSS.pulseDot) })
            Text(
                t(
                    "Бесплатно для заведений · без комиссий с выручки",
                    "Мекемелерге тегін · табыстан комиссия жоқ",
                    "Free for venues · no cut of your revenue",
                ),
            )
        }

        H1({ classes(PSS.heroTitle) }) {
            Text(t("Продавайте то,", "Кеше есептен", "Sell what you"))
            org.jetbrains.compose.web.dom.Br()
            Text(t("что вчера ", "шығарғаныңызды ", "used to "))
            Span({ classes(PSS.heroAccent) }) { Text(t("списывали", "сатыңыз", "throw away")) }
        }

        P({ classes(PSS.heroLead) }) {
            Text(
                t(
                    "Sarqyt App показывает вашу непроданную еду людям, которые сейчас рядом " +
                        "и готовы забрать её до закрытия. Вместо акта списания — выручка, " +
                        "новые гости и место в приложении, которое открывают ради скидки.",
                    "Sarqyt App сатылмаған тағамыңызды жақын жердегі, жабылғанға дейін алып кетуге дайын " +
                        "адамдарға көрсетеді. Есептен шығару актісінің орнына — табыс, жаңа қонақтар " +
                        "және жеңілдік үшін ашылатын қосымшадағы орын.",
                    "Sarqyt App shows your unsold food to people who are nearby right now and ready to " +
                        "collect it before you close. Instead of a write-off you get revenue, new guests " +
                        "and a place in an app people open looking for a deal.",
                ),
            )
        }
    }
}

@Composable
private fun PitchProof(onLogin: () -> Unit) {
    Div({ classes(PSS.heroProof) }) {
        Div({ classes(PSS.figures) }) {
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
                    "цены бокса остаётся вам — из выручки не удерживаем ничего",
                    "бокс бағасы сізде қалады — табысыңыздан ештеңе ұстамаймыз",
                    "of the box price stays with you — we take nothing from your revenue",
                ),
            )
            Figure(
                t("3 мин", "3 мин", "3 min"),
                t(
                    "чтобы выставить боксы на сегодняшний вечер",
                    "бүгінгі кешке бокс қою үшін",
                    "to publish tonight’s boxes",
                ),
            )
        }

        Div({ classes(PSS.trust) }) {
            TrustItem(t("Без абонплаты и комиссий", "Абоненттік төлемсіз және комиссиясыз", "No subscription, no commission"))
            TrustItem(t("Выплаты каждый вечер, с расшифровкой", "Күн сайын кешке, толық есебімен", "Payouts every evening, itemised"))
            TrustItem(t("Работает с телефона на кассе", "Кассадағы телефоннан жұмыс істейді", "Works from the phone at your till"))
            TrustItem(t("Поддержка қазақша и по-русски", "Қолдау қазақша және орысша", "Support in Kazakh, Russian and English"))
        }

        P({ classes(PSS.heroLead); style { property("margin-top", "26px") } }) {
            Text(t("Уже подключены? ", "Қосылып қойдыңыз ба? ", "Already with us? "))
            Span({ classes(PSS.textLink); onClick { onLogin() } }) { Text(t("Войти в кабинет", "Кабинетке кіру", "Sign in")) }
        }
    }
}

@Composable
private fun Figure(num: String, caption: String) {
    Div({ classes(PSS.figure) }) {
        Div({ classes(PSS.figureNum) }) { Text(num) }
        Div({ classes(PSS.figureCap) }) { Text(caption) }
    }
}

@Composable
private fun TrustItem(text: String) {
    Span({ classes(PSS.trustItem) }) {
        Span({ classes(PSS.trustTick) }) { Icon(Ic.check(11)) }
        Text(text)
    }
}

// ── Форма заявки ─────────────────────────────────────────────

/** Экран успеха шагом не считается — полоса показывает только то, что заполняют. */
private fun steps() = listOf(t("Заведение", "Мекеме", "Venue"), t("Контакты", "Байланыс", "Contacts"))

@Composable
private fun JoinCard(onLogin: () -> Unit) {
    val scope = rememberCoroutineScope()
    val api = remember { WebApi() }

    var step by remember { mutableStateOf(0) }
    var name by remember { mutableStateOf("") }
    // Список, а не множество: порядок выбора и есть приоритет — первая
    // отмеченная категория становится основной.
    var categories by remember { mutableStateOf<List<Category>>(emptyList()) }
    var city by remember { mutableStateOf(City.DEFAULT.id) }
    var address by remember { mutableStateOf("") }
    var contact by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var bin by remember { mutableStateOf("") }
    var comment by remember { mutableStateOf("") }

    // Подсветка незаполненного включается только после нажатия «Далее»:
    // красная форма, к которой ещё не притрагивались, — это грубо.
    var showErrors by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var ticket by remember { mutableStateOf<String?>(null) }

    val nameBad = name.trim().length < 2
    val addressBad = address.trim().length < 4
    val contactBad = contact.trim().length < 2
    val phoneBad = phone.length != 10
    val emailBad = !looksLikeEmail(email.trim())

    Div({ classes(PSS.card) }) {

        ticket?.let { id ->
            Submitted(id, phone)
            return@Div
        }

        H2({ classes(PSS.cardTitle) }) { Text(t("Заявка на подключение", "Қосылуға өтінім", "Application to join")) }
        P({ classes(PSS.cardSub) }) {
            Text(
                t(
                    "Ответим в течение рабочего дня. Ничего оплачивать и подписывать сейчас не нужно — ",
                    "Жұмыс күні ішінде жауап береміз. Қазір ештеңе төлеудің және қол қоюдың қажеті жоқ — ",
                    "We reply within a business day. Nothing to pay or sign right now — ",
                ),
            )
            Span({ classes(PSS.textLink); onClick { onLogin() } }) { Text(t("уже партнёр?", "серіктессіз бе?", "already a partner?")) }
        }

        Div({ classes(PSS.steps) }) {
            steps().indices.forEach { i ->
                Div({ classes(PSS.stepBar) }) {
                    Div({ if (i <= step) classes(PSS.stepFill, PSS.stepFillOn) else classes(PSS.stepFill) })
                }
            }
        }
        Div({ classes(PSS.stepMeta) }) {
            Span({ classes(PSS.stepName) }) { Text(steps()[step]) }
            Span({ classes(PSS.stepName) }) {
                Text(t("Шаг ${step + 1} из ${steps().size}", "${steps().size}-тен ${step + 1}-қадам", "Step ${step + 1} of ${steps().size}"))
            }
        }

        when (step) {
            0 -> Div({ classes(PSS.form) }) {
                FloatField(
                    label = t("Название заведения", "Мекеме атауы", "Venue name"),
                    value = name,
                    invalid = showErrors && nameBad,
                    hint = if (showErrors && nameBad) t("Как заведение называется на вывеске", "Маңдайшада қалай жазылған", "The name on your sign") else "",
                ) { name = it }

                Div {
                    Div({ classes(PSS.chipHead) }) {
                        Span({ classes(PSS.stepName) }) { Text(t("Категории", "Санаттар", "Categories")) }
                        Span({ classes(PSS.chipCounter) }) {
                            Text(
                                if (categories.isEmpty()) {
                                    t("можно выбрать несколько", "бірнешеуін таңдауға болады", "you can pick several")
                                } else {
                                    // Первая выбранная — основная: именно её иконку
                                    // покупатель увидит на карточке.
                                    t(
                                        "основная — ${categories.first().title()}",
                                        "негізгісі — ${categories.first().title()}",
                                        "primary — ${categories.first().title()}",
                                    )
                                },
                            )
                        }
                    }
                    Div({ classes(PSS.chipGrid) }) {
                        Category.REAL.forEach { c ->
                            val on = c in categories
                            Button({
                                if (on) classes(PSS.chip, PSS.chipOn) else classes(PSS.chip)
                                attr("aria-pressed", on.toString())
                                onClick {
                                    categories = if (on) categories - c else categories + c
                                }
                            }) {
                                Icon(if (on) Ic.check(16) else c.style().icon(16))
                                Text(c.title())
                            }
                        }
                    }
                    if (showErrors && categories.isEmpty()) {
                        Div({ classes(FS.hint, FS.hintBad); style { property("margin-top", "8px") } }) {
                            Text(
                                t(
                                    "Выберите хотя бы одну — по ним вас найдут в приложении",
                                    "Кемінде біреуін таңдаңыз — қосымшада сізді солар арқылы табады",
                                    "Pick at least one — that’s how people find you in the app",
                                ),
                            )
                        }
                    }
                }

                Div {
                    Div({ classes(PSS.chipHead) }) {
                        Span({ classes(PSS.stepName) }) { Text(t("Город", "Қала", "City")) }
                        // Город один: заведение стоит по одному адресу, а сеть
                        // подключается отдельной заявкой на каждую точку.
                        Span({ classes(PSS.chipCounter) }) { Text(t("по одной точке на заявку", "бір өтінімге бір нүкте", "one location per application")) }
                    }
                    Div({ classes(PSS.chipGrid) }) {
                        City.ALL.forEach { c ->
                            Button({
                                if (c.id == city) classes(PSS.chip, PSS.chipOn) else classes(PSS.chip)
                                onClick { city = c.id }
                            }) { Text(cityTitle(c.id)) }
                        }
                    }
                }

                FloatField(
                    label = t("Адрес", "Мекенжай", "Address"),
                    value = address,
                    invalid = showErrors && addressBad,
                    hint = if (showErrors && addressBad) t("Улица и дом — покупатель поедет именно туда", "Көше және үй — сатып алушы дәл сонда барады", "Street and building — that’s where the buyer goes") else "",
                ) { address = it }
            }

            1 -> Div({ classes(PSS.form) }) {
                FloatField(
                    label = t("Контактное лицо", "Байланысатын адам", "Contact person"),
                    value = contact,
                    invalid = showErrors && contactBad,
                ) { contact = it }

                EmailField(
                    value = email,
                    invalid = showErrors && emailBad,
                    hint = t(
                        "На эту почту придёт код входа в кабинет",
                        "Осы поштаға кабинетке кіру коды келеді",
                        "We’ll email the dashboard sign-in code to this address",
                    ),
                ) { email = it }

                Div {
                    PhoneField(phone, invalid = showErrors && phoneBad) { phone = it }
                    Div({ if (showErrors && phoneBad) classes(FS.hint, FS.hintBad) else classes(FS.hint) }) {
                        Text(t("Для связи — менеджер позвонит по нему", "Байланыс үшін — менеджер осы нөмірге қоңырау шалады", "For contact — our manager will call this number"))
                    }
                }

                FloatField(label = t("БИН или ИИН", "БСН немесе ЖСН", "Business ID (BIN/IIN)"), value = bin, maxLength = 12) {
                    bin = it.filter(Char::isDigit)
                }

                FloatArea(
                    t(
                        "Комментарий: сколько боксов в день, во сколько закрываетесь",
                        "Пікір: күніне қанша бокс, нешеде жабыласыз",
                        "Notes: how many boxes a day, what time you close",
                    ),
                    comment,
                ) { comment = it }
            }
        }

        error?.let { Div({ classes(PSS.alert) }) { Text(it) } }

        Div({ classes(PSS.actions) }) {
            if (step > 0) {
                Button({
                    classes(PSS.btn, PSS.btnGhost)
                    if (sending) attr("disabled", "")
                    onClick { step -= 1; showErrors = false; error = null }
                }) { Text(t("Назад", "Артқа", "Back")) }
            }

            Button({
                classes(PSS.btn, PSS.btnPrimary)
                if (sending) attr("disabled", "")
                onClick {
                    error = null
                    if (step == 0) {
                        if (nameBad || addressBad || categories.isEmpty()) {
                            showErrors = true
                        } else {
                            showErrors = false
                            step = 1
                        }
                        return@onClick
                    }

                    if (contactBad || emailBad || phoneBad) {
                        showErrors = true
                        return@onClick
                    }

                    sending = true
                    scope.launch {
                        runCatching {
                            api.partnerApply(
                                PartnerApplicationRequest(
                                    name = name.trim(),
                                    categories = categories,
                                    city = city,
                                    address = address.trim(),
                                    contactName = contact.trim(),
                                    email = email.trim().lowercase(),
                                    phone = "+7$phone",
                                    bin = bin,
                                    comment = comment.trim(),
                                ),
                            )
                        }
                            .onSuccess { ticket = it.id; step = 2 }
                            .onFailure {
                                error = when (it) {
                                    is WebApiException -> apiErrorText(it.code, it.message)
                                    else -> t(
                                        "Не получилось отправить заявку. Проверьте связь и попробуйте ещё раз.",
                                        "Өтінімді жіберу мүмкін болмады. Байланысты тексеріп, қайталап көріңіз.",
                                        "Could not send the application. Check your connection and try again.",
                                    )
                                }
                            }
                        sending = false
                    }
                }
            }) {
                Text(
                    when {
                        sending -> t("Отправляем…", "Жіберілуде…", "Sending…")
                        step == 0 -> t("Далее", "Әрі қарай", "Next")
                        else -> t("Отправить заявку", "Өтінім жіберу", "Send application")
                    },
                )
                if (!sending) Icon(Ic.arrowRight(16))
            }
        }

        // Согласие на обработку данных — со ссылкой на документ, где
        // написано, что именно с этими данными происходит.
        P({ classes(PSS.legal) }) {
            val privacy = legalPage("privacy")
            when (L.current) {
                Lang.RU -> {
                    Text("Отправляя заявку, вы соглашаетесь с обработкой контактных данных для связи по подключению — см. ")
                    A(privacy, { classes(PSS.legalLink) }) { Text("политику конфиденциальности") }
                    Text(".")
                }
                Lang.KZ -> {
                    Text("Өтінім жібере отырып, қосылу мәселесі бойынша байланысу үшін деректеріңізді өңдеуге келісесіз — ")
                    A(privacy, { classes(PSS.legalLink) }) { Text("құпиялылық саясатын") }
                    Text(" қараңыз.")
                }
                Lang.EN -> {
                    Text("By sending the application you agree that we may use your contact details to get in touch — see the ")
                    A(privacy, { classes(PSS.legalLink) }) { Text("privacy policy") }
                    Text(".")
                }
            }
        }
    }
}

/** Экран после отправки: номер заявки и что произойдёт дальше. */
@Composable
private fun Submitted(ticket: String, phone: String) {
    Div({ classes(PSS.done) }) {
        Div({ classes(PSS.doneMark) }) { Icon(Ic.check(38)) }

        H2({ classes(PSS.cardTitle) }) { Text(t("Заявка принята", "Өтінім қабылданды", "Application received")) }
        P({ classes(PSS.cardSub) }) {
            Text(
                t(
                    "Менеджер позвонит на +7 ${formatPhone(phone)} в течение рабочего дня.",
                    "Менеджер жұмыс күні ішінде +7 ${formatPhone(phone)} нөміріне қоңырау шалады.",
                    "A manager will call +7 ${formatPhone(phone)} within a business day.",
                ),
            )
        }

        Div({ classes(PSS.ticket) }) {
            Icon(Ic.check(16))
            Text(ticket)
        }

        Div({ classes(PSS.timeline) }) {
            TimeStep(
                true,
                t("Заявка у менеджера", "Өтінім менеджерде", "With a manager"),
                t(
                    "Проверим заведение и перезвоним, чтобы обсудить условия и окно выдачи.",
                    "Мекемені тексеріп, шарттар мен беру уақытын талқылау үшін қоңырау шаламыз.",
                    "We check the venue and call you back to agree the terms and pickup window.",
                ),
            )
            TimeStep(
                false,
                t("Подключаем кабинет", "Кабинетті қосамыз", "Dashboard setup"),
                t(
                    "Заводим заведение в системе — вход в кабинет по коду из письма на вашу почту.",
                    "Мекемені жүйеге енгіземіз — кабинетке кіру поштаңызға хатпен келетін код арқылы.",
                    "We add your venue to the system — you sign in with a code emailed to your address.",
                ),
            )
            TimeStep(
                false,
                t("Первый бокс", "Алғашқы бокс", "First box"),
                t(
                    "Выставляете боксы на вечер, покупатели видят вас в приложении сразу.",
                    "Кешке бокс қоясыз, сатып алушылар сізді қосымшадан бірден көреді.",
                    "You publish boxes for the evening and buyers see you in the app straight away.",
                ),
            )
        }
    }
}

@Composable
private fun TimeStep(done: Boolean, title: String, text: String) {
    Div({ classes(PSS.timeStep) }) {
        Div({ if (done) classes(PSS.timeDot, PSS.timeDotOn) else classes(PSS.timeDot) })
        Div({ classes(PSS.timeTitle) }) { Text(title) }
        Div({ classes(PSS.timeSub) }) { Text(text) }
    }
}

// ── Почему ───────────────────────────────────────────────────

@Composable
private fun WhySection() {
    Section({ classes(PSS.section) }) {
        Div({ classes(PSS.sectionHead) }) {
            H2({ classes(PSS.h2) }) { Text(t("Что это даёт заведению", "Бұл мекемеге не береді", "What it gives your venue")) }
            P({ classes(PSS.sectionLead) }) {
                Text(
                    t(
                        "Непроданная еда уже стоила вам продуктов, времени повара и места на полке. " +
                            "Списание превращает эти деньги в ноль — мы возвращаем часть и приводим людей.",
                        "Сатылмаған тағам сізге азық-түлікке, аспаздың уақытына және сөредегі орынға түсіп қойған. " +
                            "Есептен шығару бұл ақшаны нөлге айналдырады — біз бір бөлігін қайтарамыз және адам әкелеміз.",
                        "Unsold food already cost you ingredients, a chef’s time and shelf space. " +
                            "Writing it off turns that money into zero — we give part of it back and bring people in.",
                    ),
                )
            }
        }

        Div({ classes(PSS.cardsGrid) }) {
            Feature(
                Ic.trend(22),
                t("Выручка вместо списания", "Есептен шығарудың орнына табыс", "Revenue instead of a write-off"),
                t(
                    "Бокс уходит за треть цены, но эта треть — деньги, которых при списании не было вовсе. " +
                        "Продукты уже куплены и приготовлены.",
                    "Бокс бағаның үштен біріне кетеді, бірақ бұл үштен бір — есептен шығарғанда мүлдем болмайтын ақша. " +
                        "Азық-түлік сатып алынған және дайындалған.",
                    "A box sells for a third of the price, but that third is money a write-off never gave you. " +
                        "The ingredients are already bought and cooked.",
                ),
            )
            Feature(
                Ic.users(22),
                t("Гости, которые вернутся", "Қайта келетін қонақтар", "Guests who come back"),
                t(
                    "Люди приходят за боксом и впервые видят заведение изнутри. " +
                        "Дальше многие возвращаются уже за полным чеком.",
                    "Адамдар бокс үшін келіп, мекемені алғаш рет іштен көреді. " +
                        "Кейін көбі толық чекпен қайта оралады.",
                    "People come for a box and see your place from the inside for the first time. " +
                        "Many come back later paying full price.",
                ),
            )
            Feature(
                Ic.wallet(22),
                t("Понятные деньги", "Түсінікті ақша", "Money you can see"),
                t(
                    "В кабинете видно каждый заказ и сумму к переводу. " +
                        "Никаких удержаний, процентов и абонплаты.",
                    "Кабинетте әр тапсырыс пен аударылатын сома көрінеді. " +
                        "Ешқандай ұстау, пайыз және абоненттік төлем жоқ.",
                    "The dashboard shows every order and the amount due to you. " +
                        "No deductions, no percentages, no subscription.",
                ),
            )
            Feature(
                Ic.shield(22),
                t("Никакого риска", "Тәуекел жоқ", "No risk"),
                t(
                    "Пустой день ничего не стоит: платить нам вам вообще не нужно. " +
                        "Отключиться можно в любой момент.",
                    "Бос күн ештеңеге түспейді: бізге төлеудің қажеті жоқ. " +
                        "Кез келген сәтте ажырауға болады.",
                    "An empty day costs nothing: you never pay us at all. " +
                        "You can leave at any moment.",
                ),
            )
        }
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

// ── Как устроено ─────────────────────────────────────────────

@Composable
private fun HowSection() {
    Section({ classes(PSS.section) }) {
        Div({ classes(PSS.sectionHead) }) {
            H2({ classes(PSS.h2) }) { Text(t("Как это работает", "Қалай жұмыс істейді", "How it works")) }
            P({ classes(PSS.sectionLead) }) {
                Text(
                    t(
                        "Четыре шага. Ни один из них не требует нового оборудования или отдельного сотрудника.",
                        "Төрт қадам. Ешқайсысы жаңа жабдықты да, бөлек қызметкерді де қажет етпейді.",
                        "Four steps. None of them needs new equipment or an extra employee.",
                    ),
                )
            }
        }

        Div({ classes(PSS.cardsGrid) }) {
            Step(
                1,
                t("Оставляете заявку", "Өтінім қалдырасыз", "You apply"),
                t(
                    "Мы проверяем заведение и звоним: договариваемся об окне выдачи и примерном количестве боксов.",
                    "Біз мекемені тексеріп, қоңырау шаламыз: беру уақыты мен бокс санын келісеміз.",
                    "We check the venue and call you: we agree the pickup window and roughly how many boxes.",
                ),
            )
            Step(
                2,
                t("Собираете боксы", "Бокс жинайсыз", "You pack the boxes"),
                t(
                    "В конце дня складываете непроданное в пакет. Состав на ваше усмотрение — покупатель берёт сюрприз " +
                        "и знает только категорию.",
                    "Күн соңында сатылмағанды пакетке саласыз. Құрамы өз қалауыңызша — сатып алушы сюрприз алады " +
                        "және тек санатын біледі.",
                    "At the end of the day you put what’s left into a bag. The contents are up to you — the buyer " +
                        "takes a surprise and only knows the category.",
                ),
            )
            Step(
                3,
                t("Публикуете в кабинете", "Кабинетте жариялайсыз", "You publish in the dashboard"),
                t(
                    "Цена, количество и время самовывоза. Один раз сохранили шаблон — дальше публикация в одно касание " +
                        "или автоматически по расписанию.",
                    "Баға, саны және алып кету уақыты. Үлгіні бір рет сақтадыңыз — әрі қарай жариялау бір рет " +
                        "түртумен немесе кесте бойынша автоматты.",
                    "Price, quantity and pickup time. Save a template once and publishing takes one tap — " +
                        "or happens automatically on a schedule.",
                ),
            )
            Step(
                4,
                t("Отдаёте по коду", "Код бойынша бересіз", "You hand it over by code"),
                t(
                    "Покупатель платит в приложении и показывает код. Вводите его в кабинете — заказ закрыт, " +
                        "сумма уйдёт вечерним переводом.",
                    "Сатып алушы қосымшада төлеп, кодты көрсетеді. Оны кабинетке енгізесіз — тапсырыс жабылды, " +
                        "сома кешкі аударыммен түседі.",
                    "The buyer pays in the app and shows a code. You type it into the dashboard — the order closes " +
                        "and the amount goes out with that evening’s transfer.",
                ),
            )
        }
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

// ── Калькулятор ──────────────────────────────────────────────

/**
 * Прикидка выручки.
 *
 * Считает ровно то, что написано под цифрой, и не притворяется прогнозом:
 * заведение подставляет свои боксы и свою цену, а мы честно вычитаем
 * комиссию. Врать здесь бессмысленно — через месяц партнёр всё равно
 * увидит настоящие суммы в разделе «Выплаты».
 */
@Composable
private fun CalculatorSection() {
    var boxes by remember { mutableStateOf(6) }
    var price by remember { mutableStateOf(1500) }

    val monthGross = boxes * price * 30
    // Заведению уходит вся цена боксов: сервисный сбор покупатель платит
    // сверх неё, и на эту сумму он не влияет.
    val monthNet = monthGross
    val foodKg = boxes * 30 * 1.1
    val co2 = foodKg * 2.5

    Section({ classes(PSS.section) }) {
        Div({ classes(PSS.sectionHead) }) {
            H2({ classes(PSS.h2) }) { Text(t("Сколько это в деньгах", "Ақшамен қанша болады", "What it means in money")) }
            P({ classes(PSS.sectionLead) }) {
                Text(
                    t(
                        "Подставьте своё количество боксов и цену — посчитаем, что придёт вам на счёт.",
                        "Өз бокс саныңыз бен бағаңызды қойыңыз — шотыңызға не түсетінін санаймыз.",
                        "Set your own number of boxes and price — we’ll show what lands in your account.",
                    ),
                )
            }
        }

        Div({ classes(PSS.calc) }) {
            Div {
                Div({ classes(PSS.stepMeta); style { property("margin-top", "0") } }) {
                    Span({ classes(PSS.stepName) }) { Text(t("Боксов в день", "Күніне бокс", "Boxes per day")) }
                    Span({ classes(PSS.sliderValue) }) { Text(boxes.toString()) }
                }
                Slider(min = 1, max = 40, step = 1, value = boxes, label = t("Боксов в день", "Күніне бокс", "Boxes per day")) { boxes = it }

                Div({ classes(PSS.stepMeta) }) {
                    Span({ classes(PSS.stepName) }) { Text(t("Цена бокса", "Бокс бағасы", "Box price")) }
                    Span({ classes(PSS.sliderValue) }) { Text(price.tenge()) }
                }
                Slider(min = 500, max = 5000, step = 100, value = price, label = t("Цена бокса", "Бокс бағасы", "Box price")) { price = it }

                P({ classes(PSS.featureText); style { property("margin-top", "22px") } }) {
                    Text(
                        t(
                            "Из этой суммы мы не удерживаем ничего: цену за сервис — $SERVICE_FEE ₸ плюс " +
                                "$SERVICE_PERCENT% от цены бокса — платит покупатель сверх неё. Дни без публикаций " +
                                "вам тоже ничего не стоят.",
                            "Бұл сомадан біз ештеңе ұстамаймыз: сервис бағасын — $SERVICE_FEE ₸ плюс бокс " +
                                "бағасының $SERVICE_PERCENT%-ы — сатып алушы үстіне төлейді. Жарияланымсыз күндер де " +
                                "сізге ештеңеге түспейді.",
                            "We take nothing out of this: the service price — $SERVICE_FEE ₸ plus $SERVICE_PERCENT% " +
                                "of the box price — is paid by the buyer on top. Days without publications cost you " +
                                "nothing either.",
                        ),
                    )
                }
            }

            Div({ classes(PSS.calcOut) }) {
                Div({ classes(PSS.calcNum) }) { Text(monthNet.tenge()) }
                Div({ classes(PSS.calcCap) }) {
                    Text(
                        t(
                            "вам на счёт за месяц при 30 днях работы — вся цена боксов, без удержаний.",
                            "30 күн жұмыс істегенде айына шотыңызға — бокстардың толық бағасы, ұстаусыз.",
                            "into your account per month over 30 days — the full box price, nothing deducted.",
                        ),
                    )
                }
                Div({
                    classes(PSS.calcCap)
                    style {
                        property("margin-top", "18px")
                        property("padding-top", "16px")
                        property("border-top", "1px solid rgba(255,255,255,.12)")
                    }
                }) {
                    Text(
                        t(
                            "≈ ${foodKg.toInt().grouped()} кг еды не уедет на полигон — это ${co2.toInt().grouped()} кг CO₂.",
                            "≈ ${foodKg.toInt().grouped()} кг тағам полигонға кетпейді — бұл ${co2.toInt().grouped()} кг CO₂.",
                            "≈ ${foodKg.toInt().grouped()} kg of food kept out of landfill — that’s ${co2.toInt().grouped()} kg of CO₂.",
                        ),
                    )
                }
            }
        }
    }
}

/**
 * Ползунок.
 *
 * Начальное значение выставляется через `ref`, а не атрибутом `value`,
 * и в этом весь смысл обёртки. Compose применяет атрибуты по порядку
 * объявления, но у только что созданного `input[type=range]` границы по
 * умолчанию — 0…100. Атрибут `value=3400`, поставленный до того, как
 * применился `max=5000`, браузер молча обрезает до 100, и дальше `max`
 * уже ничего не чинит: ползунок стоит в самом начале, а подпись рядом
 * показывает 3 400 ₸. `ref` срабатывает после того, как элемент собран
 * целиком, поэтому обрезать нечего.
 *
 * Дальше значение живёт в самом элементе: назад его двигает только
 * человек, и переприсваивать его на каждой перерисовке незачем.
 */
@Composable
private fun Slider(min: Int, max: Int, step: Int, value: Int, label: String, onChange: (Int) -> Unit) {
    Input(InputType.Range) {
        classes(PSS.slider, "sq-slider")
        attr("min", min.toString())
        attr("max", max.toString())
        attr("step", step.toString())
        attr("aria-label", label)
        onInput { onChange(it.value.toString().toDouble().toInt()) }
        ref { element ->
            element.value = value.toString()
            onDispose { }
        }
    }
}

// ── Вопросы ──────────────────────────────────────────────────

/** Вопросы собираются при отрисовке — иначе список застынет на языке старта. */
private fun faq(): List<Pair<String, String>> = listOf(
    t("Сколько стоит подключение?", "Қосылу қанша тұрады?", "How much does joining cost?") to
        t(
            "Для заведения — бесплатно, и это не рекламная формулировка: мы не берём ни абонплату, ни процент " +
                "с вашей выручки. Sarqyt App зарабатывает на цене за сервис — $SERVICE_FEE ₸ плюс " +
                "$SERVICE_PERCENT% от цены бокса, — и платит её покупатель сверх вашей цены. Вам приходит та " +
                "цена, которую вы поставили.",
            "Мекеме үшін тегін, және бұл жарнамалық сөз емес: біз абоненттік төлемді де, табысыңыздан пайызды да " +
                "алмаймыз. Sarqyt App сервис бағасынан табыс табады — $SERVICE_FEE ₸ плюс бокс бағасының " +
                "$SERVICE_PERCENT%-ы, — оны сатып алушы сіздің бағаңыздың үстіне төлейді. Сізге өзіңіз қойған " +
                "баға түседі.",
            "For the venue it is free, and that is not marketing: we take no subscription and no cut of your " +
                "revenue. Sarqyt App earns from the service price — $SERVICE_FEE ₸ plus $SERVICE_PERCENT% of the " +
                "box price — and the buyer pays it on top of yours. You receive exactly the price you set.",
        ),
    t("Что класть в бокс?", "Бокске не салу керек?", "What goes into a box?") to
        t(
            "То, что осталось к концу дня и будет съедобным: выпечку, готовые блюда, салаты, продукты с коротким сроком. " +
                "Покупатель заранее видит категорию и примерное описание, но не точный состав — в этом и смысл сюрприз-бокса.",
            "Күн соңында қалған және жеуге жарамды нәрсе: нан-тоқаш, дайын тағам, салат, мерзімі қысқа өнімдер. " +
                "Сатып алушы санат пен шамамен сипаттаманы алдын ала көреді, бірақ нақты құрамын емес — сюрприз-бокстың мәні осында.",
            "Whatever is left at the end of the day and is still good: pastry, cooked dishes, salads, short-dated products. " +
                "The buyer sees the category and a rough description in advance, but not the exact contents — that is the point of a surprise box.",
        ),
    t("Когда приходят деньги?", "Ақша қашан түседі?", "When do I get paid?") to
        t(
            "Покупатель платит в приложении, деньги приходят нам. Вашу часть переводим на счёт вашего ИП или ТОО " +
                "тем же вечером — одной суммой за день, с расшифровкой по каждому заказу в кабинете. " +
                "Реквизиты вы указываете сами в кабинете, во вкладке «Профиль».",
            "Сатып алушы қосымшада төлейді, ақша бізге түседі. Сіздің бөлігіңізді сол күні кешке ЖК немесе ЖШС " +
                "шотыңызға аударамыз — күніне бір сомамен, кабинетте әр тапсырыс бойынша есебімен. " +
                "Деректемелерді кабинеттегі «Профиль» бөлімінде өзіңіз көрсетесіз.",
            "The buyer pays in the app and the money comes to us. We transfer your share to your business bank " +
                "account the same evening — one sum per day, itemised by order in your dashboard. " +
                "You enter the account details yourself on the Profile tab.",
        ),
    t("А если покупатель не пришёл?", "Сатып алушы келмесе ше?", "What if the buyer never shows up?") to
        t(
            "Деньги остаются у заведения: еда была собрана и списана из продажи. В кабинете такой заказ отмечается " +
                "как «не забрали» и попадает в выплату наравне с выданными.",
            "Ақша мекемеде қалады: тағам жиналып, сатылымнан шығарылған. Кабинетте мұндай тапсырыс «алынбады» деп " +
                "белгіленеді және берілгендермен бірдей төлемге кіреді.",
            "The money stays with the venue: the food was packed and taken out of sale. In the dashboard such an order " +
                "is marked “not collected” and goes into the payout like any other.",
        ),
    t("Как подписывается договор?", "Шарт қалай жасалады?", "How is the contract signed?") to
        t(
            "В кабинете. Договор появляется с вашими реквизитами, вы подписываете его своей ЭЦП — " +
                "с телефона через eGov mobile или с компьютера через NCALayer. Никуда ехать и ничего " +
                "печатать не нужно: подписанный договор и файл подписи остаются у вас в кабинете и приходят на почту.",
            "Кабинетте. Шарт сіздің деректемелеріңізбен пайда болады, оған өз ЭЦҚ-ңызбен қол қоясыз — " +
                "телефоннан eGov mobile арқылы немесе компьютерден NCALayer арқылы. Ешқайда барудың және " +
                "басып шығарудың қажеті жоқ: қол қойылған шарт кабинетте қалады және поштаға келеді.",
            "In the dashboard. The contract appears with your details and you sign it with your own digital " +
                "signature — from a phone via eGov mobile or from a computer via NCALayer. Nothing to print " +
                "or deliver: the signed contract stays in your dashboard and arrives by email.",
        ),
    t("Нужно отдельное устройство?", "Бөлек құрылғы керек пе?", "Do I need a special device?") to
        t(
            "Нет. Кабинет открывается в браузере телефона или планшета, который уже стоит на кассе. " +
                "Печатать и сканировать ничего не нужно — код выдачи вводится вручную, четыре секунды.",
            "Жоқ. Кабинет кассада тұрған телефон немесе планшет браузерінде ашылады. " +
                "Ештеңе басып шығарудың және сканерлеудің қажеті жоқ — код қолмен енгізіледі, төрт секунд.",
            "No. The dashboard opens in the browser of the phone or tablet already sitting at your till. " +
                "Nothing to print or scan — the pickup code is typed in by hand, four seconds.",
        ),
    t("Кто может подключиться?", "Кім қосыла алады?", "Who can join?") to
        t(
            "Кафе, пекарни, кофейни, рестораны, столовые, кулинарии и магазины у дома с действующим ИП или ТОО в Казахстане.",
            "Қазақстанда жұмыс істеп тұрған ЖК немесе ЖШС-і бар кафелер, наубайханалар, кофеханалар, мейрамханалар, " +
                "асханалар, кулинариялар және үй жанындағы дүкендер.",
            "Cafés, bakeries, coffee shops, restaurants, canteens, delis and corner shops with a registered business in Kazakhstan.",
        ),
)

@Composable
private fun FaqSection() {
    var open by remember { mutableStateOf(0) }

    Section({ classes(PSS.section) }) {
        Div({ classes(PSS.sectionHead) }) {
            H2({ classes(PSS.h2) }) { Text(t("Частые вопросы", "Жиі қойылатын сұрақтар", "Frequently asked")) }
        }

        Div({ classes(PSS.faq) }) {
            faq().forEachIndexed { i, (question, answer) ->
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
                    if (i == open) {
                        Div({ classes(PSS.faqBody) }) { Text(answer) }
                    }
                }
            }
        }

        Div({
            style {
                property("margin-top", "42px")
                property("display", "flex")
                property("justify-content", "center")
            }
        }) {
            Button({
                classes(PSS.btn, PSS.btnPrimary)
                style { property("flex", "none"); property("padding", "0 34px") }
                onClick { window.scrollTo(0.0, 0.0) }
            }) {
                Text(t("Подключить заведение", "Мекемені қосу", "Add your venue"))
                Icon(Ic.arrowRight(16))
            }
        }
    }
}
