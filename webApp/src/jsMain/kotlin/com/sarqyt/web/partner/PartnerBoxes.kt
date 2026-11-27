package com.sarqyt.web.partner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.serviceFeeFor
import com.sarqyt.model.Listing
import com.sarqyt.model.ListingKind
import com.sarqyt.web.i18n.count
import com.sarqyt.web.i18n.t
import com.sarqyt.web.nowEpochSeconds
import com.sarqyt.web.tenge
import kotlinx.browser.document
import kotlinx.browser.window
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.Img
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import org.w3c.dom.HTMLInputElement

// Пресеты. Заведение вечером не считает и не печатает — оно тыкает.
private val PRICE_PRESETS = listOf(700, 900, 1200, 1500, 1800, 2200)
private val BAG_PRESETS = listOf(2, 3, 4, 5, 6, 8, 10)

/**
 * Границы своей цены. Снизу — чтобы случайный ноль не выставил бокс
 * даром: сервисный сбор покупателя больше такой «цены». Сверху —
 * защита от лишнего нуля в конце, а не запрет: 200 000 ₸ за бокс
 * с остатками не бывает, зато опечаткой бывает.
 */
/**
 * С этой скидки в форме появляется вопрос «не лишний ли ноль».
 *
 * Порог, а не запрет: −85% на тортике за час до закрытия бывает
 * настоящей ценой, и мешать её выставить незачем.
 */
private const val SUSPICIOUS_DISCOUNT = 85

private const val MIN_PRICE = 100
private const val MAX_PRICE = 200_000

/** Столько же принимает сервер: больше 99 боксов за вечер не бывает. */
private const val MAX_BAGS = 99

private data class Window(val from: String, val to: String, val title: String)

private val WINDOWS = listOf(
    Window("18:30", "19:30", t("Ранний вечер", "Ерте кеш", "Early evening")),
    Window("19:00", "20:00", t("Вечер", "Кеш", "Evening")),
    Window("20:00", "21:00", t("Перед закрытием", "Жабылар алдында", "Before closing")),
    Window("20:30", "21:30", t("Позднее закрытие", "Кеш жабылу", "Late closing")),
    Window("21:00", "22:30", t("Ночное", "Түнгі", "Night")),
)

/**
 * Экран боксов: список активных + форма публикации.
 *
 * Форма собрана на пресетах, а не на полях ввода: партнёр выставляет остаток
 * в последние минуты смены, и если это дольше минуты — он просто перестанет
 * это делать, а вместе с этим кончится и товар на витрине.
 */
@Composable
fun BoxesScreen(store: PartnerStore) {
    // Какую позицию правим. Форма одна: и публикация, и правка идут
    // в одном месте экрана, чтобы не искать глазами, где что открылось.
    var editing by remember { mutableStateOf<Listing?>(null) }

    // Список перечитывается с сервера, и правимая строка приезжает новым
    // объектом. Держим её по идентификатору, иначе после сохранения форма
    // осталась бы со старыми числами.
    val edited = editing?.let { current -> store.listings.find { it.id == current.id } }

    Section {
        H1({ classes(PS.h1) }) { Text(t("Боксы", "Бокстар", "Boxes")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Выставьте то, что иначе уйдёт в мусор к концу смены",
                    "Ауысым соңында қоқысқа кетер нәрсені қойыңыз",
                    "Publish what would otherwise hit the bin by the end of the shift",
                ),
            )
        }

        /*
         * Прокрутка к форме — эффектом, а не прямо в обработчике нажатия.
         *
         * В обработчике она случалась до перерисовки: форма меняет высоту
         * (при правке из неё уходят вид и день), страница после этого
         * съезжала, и вместо формы человек оказывался ниже списка.
         * Эффект срабатывает после того, как новая разметка уже на месте.
         */
        LaunchedEffect(edited?.id) {
            if (edited == null) return@LaunchedEffect
            val anchor = document.getElementById(FORM_ANCHOR) ?: return@LaunchedEffect
            /*
             * Прокрутка окна вручную, а не `scrollIntoView()`.
             *
             * У формы есть предок с `overflow: hidden` — для браузера это
             * контейнер прокрутки, и `scrollIntoView` пытается прокрутить
             * именно его. Прокрутиться тот не может, а до окна вызов уже
             * не доходит: страница просто оставалась на списке.
             *
             * Вычитаем высоту липкой шапки, иначе заголовок формы уезжает
             * под неё наполовину.
             */
            val top = anchor.getBoundingClientRect().top + window.scrollY - HEADER_OFFSET
            window.scrollTo(0.0, top.coerceAtLeast(0.0))
        }

        Div({
            classes(PS.sectionGap)
            attr("id", FORM_ANCHOR)
        }) {
            BoxForm(store, editing = edited) { editing = null }
        }

        Div({ classes(PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text(t("Опубликованные", "Жарияланғандар", "Published")) }
            P({ classes(PS.sub) }) {
                Text(t("Гости видят их в приложении прямо сейчас", "Қонақтар оларды қосымшада дәл қазір көреді", "Guests see them in the app right now"))
            }

            Div({ classes(PS.list); style { property("margin-top", "14px") } }) {
                val active = store.listings
                if (active.isEmpty()) {
                    Div({ classes(PS.emptyState) }) {
                        Text(
                            t(
                                "Ничего не опубликовано. Пока боксов нет, заведение не показывается в приложении.",
                                "Ештеңе жарияланбаған. Бокс болмаса, мекеме қосымшада көрінбейді.",
                                "Nothing published. With no boxes your venue does not appear in the app.",
                            ),
                        )
                    }
                } else {
                    active.forEach { listing ->
                        ListingRow(
                            store = store,
                            l = listing,
                            editing = edited?.id == listing.id,
                            // Форма выше списка, и к ней прокручивает эффект
                            // выше: без этого нажатие «Изменить» на десятой
                            // строке выглядит так, будто ничего не произошло.
                            onEdit = { editing = listing },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Выбор фотографии с устройства.
 *
 * Нативный `input[type=file]` спрятан, а нажимает на него кнопка: у него
 * не оформляется ни текст, ни рамка, и в тёмной теме он выглядит куском
 * чужого интерфейса. Кнопка же — та же, что и остальные в кабинете.
 */
@Composable
internal fun PhotoPicker(store: PartnerStore, photoUrl: String, onPicked: (String) -> Unit) {
    var input by remember { mutableStateOf<HTMLInputElement?>(null) }

    Div({ classes(PS.photoRow) }) {
        if (photoUrl.isNotBlank()) {
            Img(photoUrl, "") {
                classes(PS.photoThumb)
                // Ссылку могли вставить руками, и она может не открыться.
                // Молча показывать пустую рамку хуже, чем убрать превью:
                // партнёр должен увидеть, что фотографии не будет.
                ref { el ->
                    el.addEventListener("error", { el.classList.add(PS.photoThumbBroken) })
                    onDispose { }
                }
            }
        }

        Button({
            classes(PS.btn, PS.btnGhost)
            if (store.photoUploading) attr("disabled", "")
            onClick { input?.click() }
        }) {
            Text(
                when {
                    store.photoUploading -> t("Загружаем…", "Жүктелуде…", "Uploading…")
                    photoUrl.isBlank() -> t("Загрузить фото", "Фото жүктеу", "Upload a photo")
                    else -> t("Заменить фото", "Фотоны ауыстыру", "Replace photo")
                },
            )
        }

        if (photoUrl.isNotBlank()) {
            Button({
                classes(PS.btn, PS.btnGhost, PS.btnDanger)
                onClick { onPicked("") }
            }) { Text(t("Убрать", "Алып тастау", "Remove")) }
        }

        Input(InputType.File) {
            style { property("display", "none") }
            attr("accept", "image/jpeg,image/png,image/webp")
            ref { el ->
                input = el
                el.addEventListener("change", {
                    el.files?.item(0)?.let { file -> store.uploadPhoto(file) { onPicked(it) } }
                    // Сбрасываем значение: иначе повторный выбор того же
                    // файла не даёт события, и кнопка «висит» без реакции.
                    el.value = ""
                })
                onDispose { input = null }
            }
        }
    }
}

/**
 * Форма товара: и публикация, и правка уже выставленного.
 *
 * Одна форма на два случая, а не две похожие: поля, проверки и подсчёт
 * скидки у них общие, и разъехались бы они на первой же правке — как
 * это уже случилось со старой ценой, которую форма публикации считала
 * сама.
 *
 * @param editing что правим; null — публикуем новое
 * @param onDone правка закончилась (сохранили или отменили)
 */
@Composable
private fun BoxForm(store: PartnerStore, editing: Listing? = null, onDone: () -> Unit = {}) {
    // Ключ remember — идентификатор правимой позиции: без него нажатие
    // «Изменить» на второй строке показывало бы поля от первой.
    val key = editing?.id
    var kind by remember(key) { mutableStateOf(editing?.kind ?: ListingKind.SURPRISE_BOX) }
    // Число и его текст в поле — разные состояния, и это не дубль.
    // Пока человек стирает «1200», чтобы набрать «950», поле проходит
    // через пустую строку и через «9»: если держать только число,
    // на первом же символе подставится ноль поверх набранного.
    var price by remember(key) { mutableStateOf(editing?.price ?: 1200) }
    var priceText by remember(key) { mutableStateOf((editing?.price ?: 1200).toString()) }
    var bags by remember(key) { mutableStateOf(editing?.bagsTotal ?: 4) }
    var bagsText by remember(key) { mutableStateOf((editing?.bagsTotal ?: 4).toString()) }
    var from by remember(key) { mutableStateOf(editing?.let { windowOf(it).first } ?: WINDOWS[2].from) }
    var to by remember(key) { mutableStateOf(editing?.let { windowOf(it).second } ?: WINDOWS[2].to) }
    var date by remember(key) { mutableStateOf(todayIso()) }
    var description by remember(key) { mutableStateOf(editing?.description.orEmpty()) }
    var title by remember(key) { mutableStateOf(editing?.title.orEmpty()) }
    // При правке пусто означает «фото не трогаем»: своё фото позиции или
    // бокса от фото заведения на клиенте не отличить — в карточке они
    // приходят одним полем, — и подставить сюда imageUrl значило бы
    // намертво приклеить фасад кафе к содержимому.
    var photoUrl by remember(key) { mutableStateOf("") }

    val isItem = kind == ListingKind.ITEM
    val isEdit = editing != null

    /*
     * Обычная цена — та, по которой это продаётся без скидки.
     *
     * Раньше она не спрашивалась, а считалась: цена × 3 у бокса и × 2
     * у позиции. Получалась выдумка — круассан за 2 200 ₸ выходил
     * в карточку с зачёркнутыми 4 400 ₸ и честным на вид «−50%», хотя
     * столько он не стоил никогда. Покупатель на такое ведётся один раз,
     * а заведение отвечает за цифру, которой не ставило.
     *
     * Поэтому поле обязательное и пустое: подставленное значение
     * большинство оставило бы как есть, и мы вернулись бы к выдумке,
     * только руками партнёра.
     */
    var oldPriceText by remember(key) { mutableStateOf(editing?.oldPrice?.toString() ?: "") }
    val oldPrice = oldPriceText.toIntOrNull() ?: 0

    // Скидка считается ровно так же, как её потом покажет карточка
    // (Listing.discountPercent) — партнёр видит то же число, что и гость.
    val discount = if (oldPrice > 0 && oldPrice >= price) {
        ((1.0 - price.toDouble() / oldPrice) * 100).toInt()
    } else {
        0
    }
    val oldPriceOk = oldPrice >= price
    // Цену за сервис платит покупатель сверх цены бокса, поэтому заведению
    // достаётся цена целиком — вычитать нечего. Считаем её от той цены,
    // которую партнёр набирает прямо сейчас: в ней есть процент, и на
    // разных ценах она разная.
    val fee = serviceFeeFor(price, store.serviceFee)

    Div({ classes(PS.card) }) {
        H2({ classes(PS.h2) }) {
            Text(
                when {
                    isEdit && isItem -> t("Изменить позицию", "Позицияны өзгерту", "Edit the item")
                    isEdit -> t("Изменить бокс", "Боксты өзгерту", "Edit the box")
                    isItem -> t("Выставить позицию", "Позиция қою", "Publish an item")
                    else -> t("Выставить бокс", "Бокс қою", "Publish a box")
                },
            )
        }
        P({ classes(PS.sub) }) {
            Text(
                when {
                    isEdit -> t(
                        "Изменения увидят все, кто ещё не оформил заказ. Уже оплаченные заказы останутся с прежней ценой.",
                        "Өзгерістерді тапсырыс бермегендер көреді. Төленген тапсырыстар бұрынғы бағамен қалады.",
                        "Changes apply to everyone who has not ordered yet. Paid orders keep the price they were paid at.",
                    )
                    isItem -> t(
                        "Конкретное блюдо: гость видит название и знает, за чем идёт",
                        "Нақты тағам: қонақ атауын көреді және не үшін келетінін біледі",
                        "A specific dish: the guest sees the name and knows what they are coming for",
                    )
                    else -> t("Три касания: цена, количество, окно выдачи", "Үш түрту: баға, саны, беру уақыты", "Three taps: price, quantity, pickup window")
                },
            )
        }

        // Тип решает всё остальное в форме, поэтому стоит первым:
        // выбрать его после цены и описания значит переписать их заново.
        // При правке его не показываем: бокс, ставший позицией, — это
        // другая карточка у тех, кто его уже оплатил.
        if (!isEdit) Div({ style { property("margin-top", "22px") } }) {
            Div({ classes(PS.label) }) { Text(t("Что выставляем", "Нені қоямыз", "What are we publishing")) }
            Div({ classes(PS.chips) }) {
                Button({
                    if (!isItem) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                    onClick { kind = ListingKind.SURPRISE_BOX }
                }) { Text(t("Сюрприз-бокс", "Сюрприз-бокс", "Surprise box")) }
                Button({
                    if (isItem) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                    onClick { kind = ListingKind.ITEM }
                }) { Text(t("Конкретная позиция", "Нақты позиция", "Specific item")) }
            }
        }

        if (isItem) Div({ style { property("margin-top", "20px") } }) {
            Div({ classes(PS.label) }) { Text(t("Название позиции", "Позиция атауы", "Item name")) }
            Input(InputType.Text) {
                classes(PS.field)
                attr(
                    "placeholder",
                    t("Например: круассан с миндалём", "Мысалы: бадаммен круассан", "For example: almond croissant"),
                )
                attr("maxlength", "120")
                value(title)
                onInput { title = it.value }
            }
        }

        // Фото есть у обоих видов, а не только у позиции. У бокса оно
        // сначала считалось лишним — внутри же сюрприз, — но карточка
        // без него показывает фасад кафе, и в ленте десяток боксов
        // выглядит одинаковыми серыми дверями. Снимок вчерашнего набора
        // на столе продаёт бокс лучше вывески, и это единственное, чем
        // заведение может отличить свой бокс от соседнего.
        Div({ style { property("margin-top", "20px") } }) {
            Div({ classes(PS.label) }) {
                Text(
                    if (isItem) t("Фото (необязательно)", "Фото (міндетті емес)", "Photo (optional)")
                    else t("Фото бокса (необязательно)", "Бокс фотосы (міндетті емес)", "Box photo (optional)"),
                )
            }

            PhotoPicker(store, photoUrl) { photoUrl = it }

            // Поле со ссылкой осталось: у сетевых заведений фотографии
            // блюд уже лежат на своём сайте, и заставлять их скачивать
            // картинку на телефон, чтобы загрузить обратно, незачем.
            Input(InputType.Text) {
                classes(PS.field)
                style { property("margin-top", "12px") }
                attr("placeholder", t("или вставьте ссылку: https://…", "немесе сілтеме қойыңыз: https://…", "or paste a link: https://…"))
                attr("maxlength", "500")
                value(photoUrl)
                onInput { photoUrl = it.value }
            }
            P({ classes(PS.sub) }) {
                Text(
                    if (isItem) {
                        t(
                            "Без фото в карточке будет фото заведения",
                            "Фотосыз карточкада мекеменің фотосы тұрады",
                            "Without a photo the card shows the venue photo",
                        )
                    } else {
                        t(
                            "Снимок вчерашнего набора подойдёт: гость смотрит на него, а не на вывеску. Без фото в карточке будет фото заведения.",
                            "Кешегі жиынтықтың суреті де жарайды: қонақ маңдайшаға емес, соған қарайды. Фотосыз карточкада мекеменің фотосы тұрады.",
                            "A shot of yesterday’s bundle will do: the guest looks at it, not at your sign. Without a photo the card shows the venue photo.",
                        )
                    },
                )
            }
        }

        Div({ style { property("margin-top", "22px") } }) {
            Div({ classes(PS.label) }) { Text(t("Цена для гостя", "Қонаққа баға", "Price for the guest")) }
            Div({ classes(PS.chips) }) {
                PRICE_PRESETS.forEach { p ->
                    Button({
                        if (p == price) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                        onClick { price = p; priceText = p.toString() }
                    }) { Text(p.tenge()) }
                }
            }

            // Пресеты остаются первым рядом: вечером в них попадает
            // большинство. Но тортик за 4 300 ₸ в шесть кнопок не влезет,
            // и без своей цены его пришлось бы округлять до чужой.
            Div({ classes(PS.priceOwn) }) {
                Span({ classes(PS.sub) }) { Text(t("или своя", "немесе өз бағаң", "or your own")) }
                Input(InputType.Text) {
                    classes(PS.field)
                    style { property("max-width", "150px") }
                    attr("inputmode", "numeric")
                    attr("maxlength", "6")
                    attr("aria-label", t("Своя цена", "Өз бағаң", "Custom price"))
                    value(priceText)
                    onInput { event ->
                        priceText = event.value.filter(Char::isDigit).take(6)
                        priceText.toIntOrNull()?.let { price = it }
                    }
                    // Проверяем на выходе из поля, а не на каждой букве:
                    // «9» по дороге к «950» иначе превращалось бы в сотню
                    // прямо под пальцами.
                    onBlur {
                        price = price.coerceIn(MIN_PRICE, MAX_PRICE)
                        priceText = price.toString()
                    }
                }
                Span({ classes(PS.sub) }) { Text("₸") }
            }
        }

        Div({ style { property("margin-top", "20px") } }) {
            Div({ classes(PS.label) }) {
                Text(
                    if (isItem) {
                        t("Обычная цена позиции", "Позицияның әдеттегі бағасы", "Regular price of the item")
                    } else {
                        t("Обычная цена содержимого", "Ішіндегінің әдеттегі бағасы", "Regular price of the contents")
                    },
                )
            }
            Div({ classes(PS.priceOwn) }) {
                Input(InputType.Text) {
                    classes(PS.field)
                    style { property("max-width", "150px") }
                    attr("inputmode", "numeric")
                    attr("maxlength", "6")
                    attr("placeholder", t("например 3600", "мысалы 3600", "for example 3600"))
                    attr("aria-label", t("Обычная цена", "Әдеттегі баға", "Regular price"))
                    value(oldPriceText)
                    onInput { event -> oldPriceText = event.value.filter(Char::isDigit).take(6) }
                    // Потолок тот же, что у цены для гостя. Нижней границы
                    // здесь нет: её роль играет сама цена — обычная цена
                    // ниже неё означала бы наценку вместо скидки.
                    onBlur {
                        oldPriceText.toIntOrNull()
                            ?.coerceAtMost(MAX_PRICE)
                            ?.let { oldPriceText = it.toString() }
                    }
                }
                Span({ classes(PS.sub) }) { Text("₸") }
                // Скидка появляется сразу: по ней видно, что цифра
                // осмысленная, ещё до публикации.
                if (discount > 0) {
                    Span({ classes(PS.accent) }) { Text("−$discount%") }
                }
            }
            P({ classes(PS.sub) }) {
                Text(
                    if (isItem) {
                        t(
                            "Сколько эта позиция стоит в меню в обычный день. От неё гость видит скидку.",
                            "Бұл позиция әдеттегі күні мәзірде қанша тұрады. Қонақ жеңілдікті осыдан көреді.",
                            "What this item costs on the menu on a normal day. The guest sees the discount from it.",
                        )
                    } else {
                        t(
                            "Сколько стоило бы содержимое бокса по меню. От неё гость видит скидку.",
                            "Бокстың ішіндегісі мәзір бойынша қанша тұрар еді. Қонақ жеңілдікті осыдан көреді.",
                            "What the contents of the box would cost on the menu. The guest sees the discount from it.",
                        )
                    },
                )
            }
            // Ошибка и предупреждение — разные вещи. Цена ниже гостевой
            // публиковаться не должна вовсе (её отклонит и сервер), а
            // скидка под девяносто процентов бывает настоящей, но чаще
            // это опечатка в лишний ноль.
            if (oldPriceText.isNotBlank() && !oldPriceOk) {
                P({ classes(PS.sub); style { property("color", "#FB7185") } }) {
                    Text(
                        t(
                            "Обычная цена не может быть ниже цены для гостя",
                            "Әдеттегі баға қонаққа арналған бағадан төмен бола алмайды",
                            "The regular price cannot be lower than the guest price",
                        ),
                    )
                }
            } else if (discount >= SUSPICIOUS_DISCOUNT) {
                P({ classes(PS.sub); style { property("color", "#FBBF24") } }) {
                    Text(
                        t(
                            "Скидка $discount% — проверьте обычную цену, не лишний ли ноль",
                            "Жеңілдік $discount% — әдеттегі бағаны тексеріңіз, артық нөл жоқ па",
                            "A $discount% discount — check the regular price for an extra zero",
                        ),
                    )
                }
            }
        }

        Div({ style { property("margin-top", "20px") } }) {
            Div({ classes(PS.label) }) {
                Text(
                    if (isItem) t("Сколько порций", "Қанша порция", "How many portions")
                    else t("Сколько боксов", "Қанша бокс", "How many boxes"),
                )
            }
            Div({ classes(PS.chips) }) {
                BAG_PRESETS.forEach { b ->
                    Button({
                        if (b == bags) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                        onClick { bags = b; bagsText = b.toString() }
                    }) { Text(b.toString()) }
                }
            }

            Div({ classes(PS.priceOwn) }) {
                Span({ classes(PS.sub) }) { Text(t("или своё", "немесе өзіңдікі", "or your own")) }
                Input(InputType.Text) {
                    classes(PS.field)
                    style { property("max-width", "110px") }
                    attr("inputmode", "numeric")
                    attr("maxlength", "2")
                    attr("aria-label", t("Своё количество", "Өз саны", "Custom quantity"))
                    value(bagsText)
                    onInput { event ->
                        bagsText = event.value.filter(Char::isDigit).take(2)
                        bagsText.toIntOrNull()?.let { bags = it }
                    }
                    // Потолок 99 — тот же, что у сервера: больше он не примет,
                    // и узнать об этом после нажатия «Опубликовать» обидно.
                    onBlur {
                        bags = bags.coerceIn(1, MAX_BAGS)
                        bagsText = bags.toString()
                    }
                }
                Span({ classes(PS.sub) }) {
                    Text(if (isItem) t("порций", "порция", "portions") else t("боксов", "бокс", "boxes"))
                }
            }
        }

        Div({ style { property("margin-top", "20px") } }) {
            Div({ classes(PS.label) }) { Text(t("Окно выдачи", "Беру уақыты", "Pickup window")) }
            Div({ classes(PS.chips) }) {
                WINDOWS.forEach { w ->
                    Button({
                        if (w.from == from && w.to == to) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                        attr("title", w.title)
                        onClick { from = w.from; to = w.to }
                    }) { Text("${w.from}–${w.to}") }
                }
            }

            // Пресеты собраны под вечер пекарни, а обед столовой в них не
            // попадает вовсе. Свои часы — обычные input[type=time]: на
            // телефоне это родной барабан выбора времени.
            Div({ classes(PS.priceOwn) }) {
                Span({ classes(PS.sub) }) { Text(t("или своё: с", "немесе өзіңдікі:", "or your own: from")) }
                Input(InputType.Time) {
                    classes(PS.field)
                    style { property("max-width", "130px") }
                    attr("aria-label", t("Начало окна", "Терезенің басы", "Window start"))
                    value(from)
                    onInput { event -> event.value.takeIf { it.isNotBlank() }?.let { from = it } }
                }
                Span({ classes(PS.sub) }) { Text(t("до", "дейін", "to")) }
                Input(InputType.Time) {
                    classes(PS.field)
                    style { property("max-width", "130px") }
                    attr("aria-label", t("Конец окна", "Терезенің соңы", "Window end"))
                    value(to)
                    onInput { event -> event.value.takeIf { it.isNotBlank() }?.let { to = it } }
                }
            }
        }

        // День правке не поддаётся: перенести бокс на завтра значит
        // перенести его и тем, кто уже заплатил, а сказать им об этом
        // нечем. Ошиблись днём — снять и выставить заново.
        if (!isEdit) Div({ style { property("margin-top", "20px") } }) {
            Div({ classes(PS.label) }) { Text(t("Когда", "Қашан", "When")) }
            Div({ classes(PS.chips) }) {
                listOf(todayIso() to t("Сегодня", "Бүгін", "Today"), tomorrowIso() to t("Завтра", "Ертең", "Tomorrow")).forEach { (iso, title) ->
                    Button({
                        if (iso == date) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                        onClick { date = iso }
                    }) { Text(title) }
                }
            }
        }

        Div({ style { property("margin-top", "20px") } }) {
            Div({ classes(PS.label) }) {
                Text(
                    if (isItem) t("Состав (необязательно)", "Құрамы (міндетті емес)", "Details (optional)")
                    else t("Что внутри (необязательно)", "Ішінде не бар (міндетті емес)", "What’s inside (optional)"),
                )
            }
            Input(InputType.Text) {
                classes(PS.field)
                attr(
                    "placeholder",
                    if (isItem) {
                        t(
                            "Например: миндальный крем, испечён утром",
                            "Мысалы: бадам кремі, таңертең пісірілген",
                            "For example: almond cream, baked this morning",
                        )
                    } else {
                        t(
                            "Например: ассорти выпечки — круассаны, слойки, булочки",
                            "Мысалы: нан-тоқаш жиынтығы — круассан, қатпарлы нан, тоқаш",
                            "For example: assorted pastry — croissants, puffs, buns",
                        )
                    },
                )
                attr("maxlength", "120")
                value(description)
                onInput { description = it.value }
            }
        }

        Div({ classes(PS.summary) }) {
            Text(t("Гость заплатит ", "Қонақ төлейді: ", "The guest pays "))
            Span({ classes(PS.accent) }) { Text(price.tenge()) }
            // Пока обычная цена не введена, зачёркивать нечего: показать
            // здесь ноль или выдуманное число значило бы вернуть ровно ту
            // цифру, ради которой это поле и появилось.
            if (oldPriceOk && oldPrice > 0) {
                Text(t(" вместо ", " орнына ", " instead of "))
                Span({ style { property("text-decoration", "line-through") } }) { Text(oldPrice.tenge()) }
                Text(t(" — скидка $discount%", " — жеңілдік $discount%", " — a $discount% discount"))
            }
            Text(
                t(
                    " (сверху ${fee.tenge()} — цена за сервис Sarqyt App). Вам придёт ",
                    " (үстіне ${fee.tenge()} — Sarqyt App сервис бағасы). Сізге түседі ",
                    " (plus ${fee.tenge()} service price for Sarqyt App). You receive ",
                ),
            )
            Span({ classes(PS.accent) }) { Text(price.tenge()) }
            Text(t(" с бокса, ", " бокстан, ", " per box, "))
            Span({ classes(PS.accent) }) {
                Text((bags * price).tenge())
            }
Text(t(" если разберут все $bags.", " егер барлық $bags бокс сатылса.", " if all $bags are taken."))
        }

        // Позиция без названия — это бокс, который в приложении выглядит
        // сломанным: сервер её всё равно отклонит, но лучше не дать нажать.
        // Перевёрнутое окно выдачи он отклонит тоже — «с 21:00 до 20:00»
        // легко получить, поправив только один из двух часов.
        val windowOk = to > from
        // Обычная цена обязательна: без неё карточка не сможет показать
        // скидку, а сервер отклонит публикацию (oldPrice < price).
        val ready = (!isItem || title.trim().length >= 2) && windowOk && oldPriceOk && oldPrice > 0

        if (oldPrice == 0) {
            P({ classes(PS.sub) }) {
                Text(
                    t(
                        "Укажите обычную цену — без неё гость не увидит, сколько экономит",
                        "Әдеттегі бағаны көрсетіңіз — онсыз қонақ қанша үнемдегенін көрмейді",
                        "Enter the regular price — without it the guest cannot see the saving",
                    ),
                )
            }
        }

        if (!windowOk) {
            P({ classes(PS.sub); style { property("color", "#FB7185") } }) {
                Text(
                    t(
                        "Окно выдачи должно заканчиваться позже начала",
                        "Беру уақыты басталғаннан кеш аяқталуы керек",
                        "The pickup window must end after it starts",
                    ),
                )
            }
        }

        // Меньше уже разобранного выставить нельзя: остаток на витрине
        // считается как «выставлено минус занято», и заниженное число
        // увело бы его в минус — то есть отобрало бы оплаченный бокс.
        val taken = editing?.let { it.bagsTotal - it.bagsLeft } ?: 0
        if (isEdit && bags < taken) {
            P({ classes(PS.sub); style { property("color", "#FB7185") } }) {
                Text(
                    t(
                        "Уже разобрано: $taken. Меньше этого выставить нельзя.",
                        "Қазірдің өзінде алынды: $taken. Одан азын қоюға болмайды.",
                        "Already taken: $taken. You cannot publish fewer than that.",
                    ),
                )
            }
        }

        Div({ classes(PS.formActions) }) {
            Button({
                classes(PS.btn, PS.btnPrimary)
                style { property("height", "52px"); property("padding", "0 24px") }
                if (store.listingSaving || !ready || (isEdit && bags < taken)) attr("disabled", "")
                onClick {
                    val text = description.trim().ifBlank {
                        if (isItem) title.trim()
                        else defaultDescription(store.merchant?.category?.name?.lowercase() ?: "")
                    }
                    if (editing != null) {
                        store.updateListing(
                            listingId = editing.id,
                            description = text,
                            price = price,
                            oldPrice = oldPrice,
                            bags = bags,
                            from = from,
                            to = to,
                            title = title.trim(),
                            photoUrl = photoUrl.trim(),
                            onDone = onDone,
                        )
                    } else {
                        store.addListing(
                            description = text,
                            price = price,
                            oldPrice = oldPrice,
                            bags = bags,
                            date = date,
                            from = from,
                            to = to,
                            kind = kind,
                            title = title.trim(),
                            photoUrl = photoUrl.trim(),
                            onDone = {
                                description = ""
                                title = ""
                                photoUrl = ""
                                oldPriceText = ""
                            },
                        )
                    }
                }
            }) {
                Text(
                    if (isEdit) t("Сохранить", "Сақтау", "Save")
                    else t("Опубликовать", "Жариялау", "Publish"),
                )
            }

            if (isEdit) {
                Button({
                    classes(PS.btn, PS.btnGhost)
                    style { property("height", "52px"); property("padding", "0 24px") }
                    onClick { onDone() }
                }) { Text(t("Отмена", "Болдырмау", "Cancel")) }
            }
        }
    }
}

/**
 * Часы окна выдачи из уже выставленной позиции.
 *
 * Сервер отдаёт окно строкой для показа («19:00 – 21:00»), отдельных полей
 * с временем в карточке нет. Разбираем её обратно, чтобы форма правки
 * открывалась с теми часами, которые стоят сейчас, а не с пресетом.
 */
private fun windowOf(listing: Listing): Pair<String, String> {
    val times = Regex("""\d{1,2}:\d{2}""").findAll(listing.pickupTime).map { it.value }.toList()
    val from = times.getOrNull(0)?.padStart(5, '0') ?: WINDOWS[2].from
    val to = times.getOrNull(1)?.padStart(5, '0') ?: WINDOWS[2].to
    return from to to
}

@Composable
private fun ListingRow(
    store: PartnerStore,
    l: Listing,
    editing: Boolean = false,
    onEdit: () -> Unit = {},
) {
    Div({ if (editing) classes(PS.row, PS.rowEditing) else classes(PS.row) }) {
        Div({ classes(PS.grow) }) {
            // В своём кабинете название заведения бесполезно, поэтому
            // не headline: у позиции показываем её имя, у бокса — состав.
            Div({ classes(PS.rowTitle) }) { Text(l.title.ifBlank { l.description }) }
            Div({ classes(PS.rowSub) }) {
                Text("${l.pickupTime} · ${l.price.tenge()} · −${l.discountPercent}%")
            }
        }

        // Окно закрылось — бокс уже не на витрине, но до конца суток
        // остаётся в кабинете: по нему считается сегодняшняя выручка.
        // Без этой подписи закрытый бокс не отличить от живого.
        val closed = l.isExpiredAt(nowEpochSeconds())

        Span({ classes(PS.tag, if (l.bagsLeft > 0 && !closed) PS.tagDone else PS.tagDead) }) {
            Text(
                if (closed) {
                    t("Окно выдачи закрыто", "Беру терезесі жабылды", "Pickup window closed")
                } else if (l.bagsLeft > 0) {
                    t(
                        "${l.bagsLeft} из ${l.bagsTotal} осталось",
                        "${l.bagsTotal}-тен ${l.bagsLeft} қалды",
                        "${l.bagsLeft} of ${l.bagsTotal} left",
                    )
                } else {
                    t("Разобрали все ${l.bagsTotal}", "Барлық ${l.bagsTotal} бокс сатылды", "All ${l.bagsTotal} taken")
                },
            )
        }
        // Неоплаченный резерв отдельно от продаж: брошенная оплата иначе
        // выглядит как бокс, пропавший из остатка.
        if (!closed && l.bagsReserved > 0) {
            Span({
                classes(PS.sub)
                attr("title", t(
                    "Покупатель начал оплату. Если не оплатит, бокс вернётся на витрину сам.",
                    "Сатып алушы төлемді бастады. Төлемесе, бокс витринаға өзі қайтады.",
                    "A buyer started paying. If they don't pay, the box returns to sale automatically.",
                ))
            }) {
                Text(t(
                    "продано ${l.bagsSold} · ждут оплаты ${l.bagsReserved}",
                    "сатылды ${l.bagsSold} · төлем күтуде ${l.bagsReserved}",
                    "sold ${l.bagsSold} · awaiting payment ${l.bagsReserved}",
                ))
            }
        }

        // «Изменить» стоит перед «Снять»: до сих пор исправить опечатку
        // в цене можно было только снятием, а вместе с боксом с витрины
        // пропадали и оплаченные на него заказы.
        Button({
            classes(PS.btn, PS.btnGhost)
            onClick { onEdit() }
        }) {
            Text(
                if (editing) t("Правим…", "Өзгертудеміз…", "Editing…")
                else t("Изменить", "Өзгерту", "Edit"),
            )
        }

        Button({
            classes(PS.btn, PS.btnGhost, PS.btnDanger)
            onClick { store.withdraw(l.id) }
        }) { Text(t("Снять", "Алып тастау", "Withdraw")) }
    }
}

/** Якорь формы: к ней прокручивает «Изменить» из списка. */
private const val FORM_ANCHOR = "sq-box-form"

/** Высота липкой шапки кабинета — на неё поднимается прокрутка к форме. */
private const val HEADER_OFFSET = 88.0

/** Подстановка, если партнёр не стал описывать содержимое. */
private fun defaultDescription(category: String): String = when (category) {
    "bakery" -> t("Сюрприз-бокс: выпечка дня", "Сюрприз-бокс: күн наны", "Surprise box: today’s bakes")
    "coffee" -> t("Сюрприз-бокс: кофейня", "Сюрприз-бокс: кофехана", "Surprise box: coffee shop")
    "grocery" -> t("Сюрприз-бокс: продукты дня", "Сюрприз-бокс: күн азығы", "Surprise box: today’s groceries")
    else -> t("Сюрприз-бокс от заведения", "Мекеменің сюрприз-боксы", "Surprise box from the venue")
}
