package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.AdminMerchantDto
import com.sarqyt.api.CreateMerchantRequest
import com.sarqyt.web.i18n.count
import com.sarqyt.api.SERVICE_FEE_PERCENT
import com.sarqyt.web.i18n.t
import com.sarqyt.web.partner.PS
import com.sarqyt.web.tenge
import org.jetbrains.compose.web.attributes.InputType
import com.sarqyt.api.ContractDto
import com.sarqyt.api.ContractStatus
import com.sarqyt.api.PayoutAccountDto
import com.sarqyt.model.Category
import com.sarqyt.model.City
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * Заведения.
 *
 * Три действия, которых нет больше нигде: выключить партнёра, перевыпустить
 * код входа в кабинет и посмотреть, сколько он реально приносит. Список
 * короткий и целиком помещается в памяти, поэтому поиск здесь — на клиенте,
 * в отличие от заказов.
 */
@Composable
fun MerchantsScreen(store: AdminStore) {
    var query by remember { mutableStateOf("") }
    var onlyOff by remember { mutableStateOf(false) }

    val q = query.trim().lowercase()
    val list = store.merchants.filter { m ->
        (!onlyOff || !m.active) &&
            (q.isEmpty() || m.name.lowercase().contains(q) || m.city.lowercase().contains(q))
    }

    Section {
        H1({ classes(PS.h1) }) { Text(t("Заведения", "Мекемелер", "Venues")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Партнёры, их боксы и выручка. Комиссия считается от закрытых заказов.",
                    "Серіктестер, олардың бокстары және түсімі. Комиссия жабылған тапсырыстардан есептеледі.",
                    "Partners, their boxes and revenue. Commission is counted from closed orders.",
                ),
            )
        }

        Div({ classes(AS.toolbar) }) {
            Input(InputType.Search) {
                classes(AS.search)
                attr("placeholder", t("Название или город", "Атауы немесе қаласы", "Name or city"))
                attr("aria-label", t("Поиск по заведениям", "Мекемелерден іздеу", "Search venues"))
                value(query)
                onInput { query = it.value }
            }
            Button({
                if (onlyOff) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                onClick { onlyOff = !onlyOff }
            }) { Text(t("Только выключенные", "Тек өшірілгендер", "Disabled only")) }
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { store.loadMerchants() }
            }) { Text(t("Обновить", "Жаңарту", "Refresh")) }
        }

        AddMerchant(store)

        Div({ classes(AS.gridWide) }) {
            if (list.isEmpty()) {
                Div({ classes(PS.emptyState) }) { Text(t("Ничего не нашлось.", "Ештеңе табылмады.", "Nothing found.")) }
            } else {
                list.forEach { MerchantCard(store, it) }
            }
        }
    }
}

/**
 * Завести заведение руками.
 *
 * Штатный путь — заявка с сайта, и он остаётся главным. Но договариваются
 * с кофейней раньше, чем она доходит до формы: витрина в районе должна
 * быть не пустой к дню, когда там появятся первые боксы. Поля здесь те же,
 * что менеджер заполняет при одобрении заявки, плюс контакты владельца —
 * их можно оставить пустыми и вписать позже в карточке.
 */
@Composable
private fun AddMerchant(store: AdminStore) {
    var open by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var city by remember { mutableStateOf(City.DEFAULT.id) }
    var category by remember { mutableStateOf(Category.COFFEE) }
    val place = rememberPlaceCheck()
    var imageUrl by remember { mutableStateOf("") }
    var ownerPhone by remember { mutableStateOf("") }
    var ownerEmail by remember { mutableStateOf("") }
    var active by remember { mutableStateOf(true) }

    fun reset() {
        name = ""; imageUrl = ""; ownerPhone = ""; ownerEmail = ""
        place.clear(); active = true; category = Category.COFFEE
        open = false
    }

    if (!open) {
        Div({ style { property("margin-bottom", "14px") } }) {
            Button({
                classes(PS.btn, PS.btnPrimary)
                onClick { open = true }
            }) { Text(t("Добавить заведение", "Мекеме қосу", "Add a venue")) }
        }
        return
    }

    Div({ classes(PS.card, PS.cardTight); style { property("margin-bottom", "14px") } }) {
        Div({ classes(PS.rowTitle) }) { Text(t("Новое заведение", "Жаңа мекеме", "New venue")) }
        Div({ classes(PS.rowSub) }) {
            Text(
                t(
                    "Без заявки: кабинет и код входа выдаются сразу.",
                    "Өтінімсіз: кабинет пен кіру коды бірден беріледі.",
                    "Without an application: the dashboard and its code are issued right away.",
                ),
            )
        }

        FormField(t("Название", "Атауы", "Name"), name) { name = it }

        FormLabel(t("Город", "Қала", "City"))
        CityChips(city) { city = it; place.forget() }

        FormLabel(t("Категория", "Санат", "Category"))
        CategoryChips(category) { category = it }

        AddressCheck(store, city, place)

        FormField(t("Ссылка на фото заведения", "Мекеме фотосының сілтемесі", "Venue photo link"), imageUrl) { imageUrl = it }
        FormField(t("Телефон владельца (необязательно)", "Иесінің телефоны (міндетті емес)", "Owner phone (optional)"), ownerPhone) { ownerPhone = it }
        FormField(t("Почта владельца (необязательно)", "Иесінің поштасы (міндетті емес)", "Owner email (optional)"), ownerEmail) { ownerEmail = it }

        Button({
            if (active) classes(PS.chip, PS.chipOn) else classes(PS.chip)
            style { property("margin-top", "10px") }
            onClick { active = !active }
        }) {
            Text(
                if (active) t("Показывать покупателям", "Сатып алушыларға көрсету", "Visible to buyers")
                else t("Пока скрыто", "Әзірге жасырын", "Hidden for now"),
            )
        }

        Div({ style { property("display", "flex"); property("gap", "8px"); property("margin-top", "12px") } }) {
            val ready = name.isNotBlank() && place.address.isNotBlank() && place.point != null
            Button({
                if (ready) classes(PS.btn, PS.btnPrimary) else classes(PS.btn, PS.btnGhost)
                if (!ready) attr("disabled", "")
                onClick {
                    place.point?.let {
                        store.createMerchant(
                            CreateMerchantRequest(
                                name = name.trim(),
                                city = city,
                                address = place.address.trim(),
                                category = category,
                                lat = it.lat,
                                lng = it.lng,
                                imageUrl = imageUrl.trim(),
                                ownerPhone = ownerPhone.trim(),
                                ownerEmail = ownerEmail.trim(),
                                active = active,
                            ),
                        ) { reset() }
                    }
                }
            }) { Text(t("Создать", "Құру", "Create")) }
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { reset() }
            }) { Text(t("Отмена", "Болдырмау", "Cancel")) }
        }
    }
}

@Composable
private fun MerchantCard(store: AdminStore, merchant: AdminMerchantDto) {
    var confirmingCode by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }

    Div({ classes(PS.card, PS.cardTight) }) {
        Div({ style { property("display", "flex"); property("gap", "10px"); property("align-items", "center") } }) {
            Div({ classes(PS.grow) }) {
                Div({ classes(PS.rowTitle) }) { Text(merchant.name) }
                Div({ classes(PS.rowSub) }) { Text("${merchant.city} · ${merchant.address}") }
            }
            Span({ classes(PS.tag, if (merchant.active) PS.tagDone else PS.tagDead) }) {
                Text(
                    if (merchant.active) t("включено", "қосулы", "on")
                    else t("выключено", "өшірулі", "off"),
                )
            }
        }

        Div({ style { property("margin-top", "12px") } }) {
            val offers = count(
                merchant.listingsActive,
                "предл.", "предл.", "предл.",
                "ұсыныс",
                "offer", "offers",
            )
            val boxes = count(
                merchant.bagsLeft,
                "бокс", "бокса", "боксов",
                "бокс",
                "box", "boxes",
            )
            Row(t("На витрине", "Витринада", "On the storefront"), "$offers · $boxes")
            Row(t("Заказов", "Тапсырыстар", "Orders"), merchant.ordersTotal.toString())
            Row(
                t("Оборот", "Айналым", "Revenue"),
                merchant.revenue.tenge() + " · " + t(
                    "цена за сервис $SERVICE_FEE_PERCENT% с бокса",
                    "бокс үшін сервис бағасы $SERVICE_FEE_PERCENT%",
                    "service price $SERVICE_FEE_PERCENT% per box",
                ),
            )
            Row(
                t("Последний заказ", "Соңғы тапсырыс", "Last order"),
                merchant.lastOrderAt?.let(::humanTime) ?: t("не было", "болмаған", "none"),
            )
            // Вход в кабинет идёт по почте, телефон остался контактом.
            // Раньше здесь стоял телефон с подписью «вход владельца» —
            // строка обещала не то, что происходит на самом деле.
            Row(
                t("Вход владельца", "Иесінің кіруі", "Owner sign-in"),
                merchant.ownerEmail.ifBlank {
                    t("только код кабинета", "тек кабинет коды", "dashboard code only")
                },
            )
            Row(
                t("Телефон для связи", "Байланыс телефоны", "Contact phone"),
                merchant.ownerPhone.ifBlank { t("не указан", "көрсетілмеген", "not set") },
            )
            Row(t("Реквизиты", "Деректемелер", "Payout details"), payoutLine(merchant))
            // Договор стоит рядом с оборотом намеренно: деньги через нас
            // ходят, а основанием под ними служит именно он.
            Row(t("Договор", "Шарт", "Contract"), contractLine(merchant.contract))
        }

        merchant.contract?.let { contract ->
            Div({
                style { property("display", "flex"); property("flex-wrap", "wrap"); property("gap", "8px"); property("margin-top", "12px") }
            }) {
                Button({
                    classes(PS.btn, PS.btnGhost)
                    if (merchant.id in store.contractDownloads) attr("disabled", "")
                    onClick { store.downloadContract(merchant) }
                }) { Text(t("Скачать договор (PDF)", "Шартты жүктеу (PDF)", "Download contract (PDF)")) }
                if (contract.status == ContractStatus.SIGNED) {
                    Button({
                        classes(PS.btn, PS.btnGhost)
                        if (merchant.id in store.contractDownloads) attr("disabled", "")
                        onClick { store.downloadContract(merchant, signature = true) }
                    }) { Text(t("Скачать подписанный документ (.p7s)", "Қол қойылған құжатты жүктеу (.p7s)", "Download signed document (.p7s)")) }
                }
            }
        }

        OwnerEmailField(store, merchant)
        OwnerPhoneField(store, merchant)
        PayoutAccountFields(store, merchant)

        Div({
            style {
                property("display", "flex")
                property("flex-wrap", "wrap")
                property("gap", "8px")
                property("margin-top", "14px")
            }
        }) {
            Button({
                if (merchant.active) classes(PS.btn, PS.btnDanger) else classes(PS.btn, PS.btnPrimary)
                onClick { store.setMerchantActive(merchant, !merchant.active) }
            }) {
                Text(
                    if (merchant.active) t("Выключить", "Өшіру", "Turn off")
                    else t("Включить", "Қосу", "Turn on"),
                )
            }

            if (confirmingCode) {
                Button({
                    classes(PS.btn, PS.btnDanger)
                    onClick {
                        confirmingCode = false
                        store.reissueCode(merchant)
                    }
                }) {
                    Text(
                        t(
                            "Да, старый код перестанет работать",
                            "Иә, ескі код жарамсыз болады",
                            "Yes, the old code will stop working",
                        ),
                    )
                }
                Button({
                    classes(PS.btn, PS.btnGhost)
                    onClick { confirmingCode = false }
                }) { Text(t("Нет", "Жоқ", "No")) }
            } else {
                Button({
                    classes(PS.btn)
                    onClick { confirmingCode = true }
                }) { Text(t("Новый код кабинета", "Кабинеттің жаңа коды", "New dashboard code")) }
            }

            // Обычно договор собирается сам, как только у заведения есть
            // БИН и счёт. Кнопка — для случая «реквизиты поправили, нужен
            // новый договор» и чтобы было видно, чего не хватает.
            if (merchant.contract == null) {
                Button({
                    classes(PS.btn, PS.btnGhost)
                    onClick { store.prepareContract(merchant) }
                }) { Text(t("Подготовить договор", "Шартты дайындау", "Prepare contract")) }
            }

            // Удалять можно только то, что не успело поработать: за заказом
            // стоят платежи и выплаты, и карточка нужна как основание под ними.
            // Такие заведения выключают — кнопки удаления у них нет вовсе.
            if (merchant.ordersTotal == 0) {
                if (confirmingDelete) {
                    Button({
                        classes(PS.btn, PS.btnDanger)
                        onClick {
                            confirmingDelete = false
                            store.deleteMerchant(merchant)
                        }
                    }) {
                        Text(
                            t(
                                "Да, удалить «${merchant.name}» навсегда",
                                "Иә, «${merchant.name}» мүлдем жойылсын",
                                "Yes, delete “${merchant.name}” for good",
                            ),
                        )
                    }
                    Button({
                        classes(PS.btn, PS.btnGhost)
                        onClick { confirmingDelete = false }
                    }) { Text(t("Нет", "Жоқ", "No")) }
                } else {
                    Button({
                        classes(PS.btn, PS.btnGhost)
                        onClick { confirmingDelete = true }
                    }) { Text(t("Удалить", "Жою", "Delete")) }
                }
            }
        }
    }
}

/**
 * Договор одной строкой.
 *
 * Неподписанный договор и отсутствие договора — разные состояния: в первом
 * случае ждём партнёра, во втором нам нечего ждать, потому что документа
 * ещё нет вовсе.
 */
private fun contractLine(contract: ContractDto?): String = when {
    contract == null -> t(
        "нет — заведение работает без документа",
        "жоқ — мекеме құжатсыз жұмыс істеп жатыр",
        "none — the venue works without a document",
    )
    contract.status != ContractStatus.SIGNED -> t(
        "${contract.number} · ждёт подписи заведения",
        "${contract.number} · мекеменің қолын күтуде",
        "${contract.number} · waiting for the venue to sign",
    )
    !contract.chainVerified -> t(
        "${contract.number} · подписал ${contract.signerName} · цепочка НУЦ не проверялась",
        "${contract.number} · қол қойған ${contract.signerName} · ҰКО тізбегі тексерілмеді",
        "${contract.number} · signed by ${contract.signerName} · CA chain not verified",
    )
    else -> t(
        "${contract.number} · подписал ${contract.signerName} (${contract.signerId})",
        "${contract.number} · қол қойған ${contract.signerName} (${contract.signerId})",
        "${contract.number} · signed by ${contract.signerName} (${contract.signerId})",
    )
}

/**
 * Реквизиты одной строкой.
 *
 * Незаполненные и заполненные наполовину — разные состояния: во втором
 * случае перевести всё равно нельзя, но человек уверен, что счёт есть.
 */
private fun payoutLine(merchant: AdminMerchantDto): String {
    val account = merchant.payoutAccount
    return when {
        account.filled -> "${account.iban} · ${account.bic} · ${account.bin} · ${account.name}"
        account.iban.isBlank() && account.bic.isBlank() && account.bin.isBlank() && account.name.isBlank() -> t(
            "нет — перевести будет некуда",
            "жоқ — аударатын жер жоқ",
            "none — there will be nowhere to transfer",
        )
        else -> t(
            "заполнены не полностью — перевод не пройдёт",
            "толық толтырылмаған — аударым өтпейді",
            "incomplete — the transfer will not go through",
        )
    }
}

/**
 * Счёт заведения прямо в карточке.
 *
 * Те же поля есть на «Выплатах», но там заведение появляется, только
 * когда ему уже что-то должны: до первого заказа проверить и завести
 * реквизиты было негде, хотя нужны они как раз заранее — без них
 * не собирается и договор.
 */
@Composable
private fun PayoutAccountFields(store: AdminStore, merchant: AdminMerchantDto) {
    val account = merchant.payoutAccount
    var iban by remember(merchant.id, account.iban) { mutableStateOf(account.iban) }
    var bic by remember(merchant.id, account.bic) { mutableStateOf(account.bic) }
    var bin by remember(merchant.id, account.bin) { mutableStateOf(account.bin) }
    var payee by remember(merchant.id, account.name) { mutableStateOf(account.name) }

    val edited = iban.trim() != account.iban || bic.trim() != account.bic ||
        bin.trim() != account.bin || payee.trim() != account.name

    Div({
        style {
            property("display", "flex")
            property("flex-wrap", "wrap")
            property("gap", "8px")
            property("margin-top", "12px")
        }
    }) {
        AccountInput("KZ…", t("IBAN заведения", "Мекеменің IBAN-ы", "Venue IBAN"), iban) { iban = it }
        AccountInput("CASPKZKA", t("БИК банка", "Банк БСК-сы", "Bank BIC"), bic) { bic = it }
        AccountInput("БИН/ИИН", t("БИН или ИИН", "БСН немесе ЖСН", "BIN or IIN"), bin) { bin = it }
        AccountInput(
            t("ИП Асанов А.", "ЖК Асанов А.", "IE Asanov A."),
            t("Получатель платежа", "Төлем алушы", "Payee"),
            payee,
        ) { payee = it }
        Button({
            if (edited) classes(PS.btn, PS.btnPrimary) else classes(PS.btn, PS.btnGhost)
            if (!edited) attr("disabled", "")
            onClick {
                store.setPayoutAccount(
                    merchant.id,
                    PayoutAccountDto(
                        iban = iban.trim(),
                        bic = bic.trim(),
                        bin = bin.trim(),
                        name = payee.trim(),
                    ),
                )
            }
        }) { Text(t("Сохранить реквизиты", "Деректемелерді сақтау", "Save details")) }
    }
}

@Composable
private fun AccountInput(placeholder: String, label: String, value: String, onChange: (String) -> Unit) {
    Input(InputType.Text) {
        classes(AS.search)
        style { property("flex", "1"); property("min-width", "150px") }
        attr("placeholder", placeholder)
        attr("aria-label", label)
        value(value)
        onInput { onChange(it.value) }
    }
}

/**
 * Почта владельца — это и есть вход в кабинет: на неё приходит код.
 * Пустое поле отвязывает почту, и войти можно будет только кодом
 * кабинета с кассы.
 */
@Composable
private fun OwnerEmailField(store: AdminStore, merchant: AdminMerchantDto) {
    var email by remember(merchant.id, merchant.ownerEmail) { mutableStateOf(merchant.ownerEmail) }
    val changed = email.trim() != merchant.ownerEmail

    Div({
        style {
            property("display", "flex")
            property("gap", "8px")
            property("margin-top", "12px")
        }
    }) {
        Input(InputType.Email) {
            classes(AS.search)
            style { property("flex", "1") }
            attr("placeholder", "owner@cafe.kz")
            attr("aria-label", t("Почта владельца", "Иесінің поштасы", "Owner email"))
            value(email)
            onInput { email = it.value }
        }
        Button({
            if (changed) classes(PS.btn, PS.btnPrimary) else classes(PS.btn, PS.btnGhost)
            if (!changed) attr("disabled", "")
            onClick { store.setOwnerEmail(merchant, email.trim()) }
        }) {
            Text(
                if (email.isBlank()) t("Отвязать", "Ажырату", "Unlink")
                else t("Привязать", "Байлау", "Link"),
            )
        }
    }
}

/**
 * Телефон владельца — контакт для менеджера; вход в кабинет идёт по почте,
 * не называя код заведения. Пустое поле отвязывает номер.
 */
@Composable
private fun OwnerPhoneField(store: AdminStore, merchant: AdminMerchantDto) {
    var phone by remember(merchant.id, merchant.ownerPhone) { mutableStateOf(merchant.ownerPhone) }
    val changed = phone.trim() != merchant.ownerPhone

    Div({
        style {
            property("display", "flex")
            property("gap", "8px")
            property("margin-top", "12px")
        }
    }) {
        Input(InputType.Tel) {
            classes(AS.search)
            style { property("flex", "1") }
            attr("placeholder", t("+7 700 000 00 00", "+7 700 000 00 00", "+7 700 000 00 00"))
            attr("aria-label", t("Телефон владельца", "Иесінің телефоны", "Owner phone"))
            value(phone)
            onInput { phone = it.value }
        }
        Button({
            if (changed) classes(PS.btn, PS.btnPrimary) else classes(PS.btn, PS.btnGhost)
            if (!changed) attr("disabled", "")
            onClick { store.setOwnerPhone(merchant, phone.trim()) }
        }) {
            Text(
                if (phone.isBlank()) t("Отвязать", "Ажырату", "Unlink")
                else t("Привязать", "Байлау", "Link"),
            )
        }
    }
}

@Composable
private fun Row(key: String, value: String) {
    Div({ classes(AS.kv) }) {
        Span({ classes(AS.kvKey) }) { Text(key) }
        Span({ classes(AS.kvVal) }) { Text(value) }
    }
}
