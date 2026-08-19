package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.AdminMerchantDto
import com.sarqyt.web.i18n.count
import com.sarqyt.api.SERVICE_FEE_PERCENT
import com.sarqyt.web.i18n.t
import com.sarqyt.web.partner.PS
import com.sarqyt.web.tenge
import org.jetbrains.compose.web.attributes.InputType
import com.sarqyt.api.ContractDto
import com.sarqyt.api.ContractStatus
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

        Div({ classes(AS.gridWide) }) {
            if (list.isEmpty()) {
                Div({ classes(PS.emptyState) }) { Text(t("Ничего не нашлось.", "Ештеңе табылмады.", "Nothing found.")) }
            } else {
                list.forEach { MerchantCard(store, it) }
            }
        }
    }
}

@Composable
private fun MerchantCard(store: AdminStore, merchant: AdminMerchantDto) {
    var confirmingCode by remember { mutableStateOf(false) }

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
                    "цена за сервис ${merchant.serviceFee.tenge()} + $SERVICE_FEE_PERCENT% с бокса",
                    "бокс үшін сервис бағасы ${merchant.serviceFee.tenge()} + $SERVICE_FEE_PERCENT%",
                    "service price ${merchant.serviceFee.tenge()} + $SERVICE_FEE_PERCENT% per box",
                ),
            )
            Row(
                t("Последний заказ", "Соңғы тапсырыс", "Last order"),
                merchant.lastOrderAt?.let(::humanTime) ?: t("не было", "болмаған", "none"),
            )
            Row(
                t("Вход владельца", "Иесінің кіруі", "Owner sign-in"),
                merchant.ownerPhone.ifBlank {
                    t("только код кабинета", "тек кабинет коды", "dashboard code only")
                },
            )
            // Договор стоит рядом с оборотом намеренно: деньги через нас
            // ходят, а основанием под ними служит именно он.
            Row(t("Договор", "Шарт", "Contract"), contractLine(merchant.contract))
        }

        OwnerPhoneField(store, merchant)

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
