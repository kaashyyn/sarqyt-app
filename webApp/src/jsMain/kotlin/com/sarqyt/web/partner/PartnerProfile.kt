package com.sarqyt.web.partner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.PayoutAccountDto
import com.sarqyt.api.serviceFeeFor
import com.sarqyt.web.i18n.cityTitle
import com.sarqyt.web.i18n.t
import com.sarqyt.web.i18n.title
import com.sarqyt.web.tenge
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * Профиль заведения.
 *
 * Всё, что здесь правится, до сих пор заводилось один раз — при одобрении
 * заявки — и менялось только через нас. Заведение переезжало, меняло
 * вывеску, меняло банк; витрина продолжала звать людей по старому
 * адресу, а вечерний перевод уходить было некуда.
 *
 * Правится только то, за что отвечает само заведение. Город, категория
 * и цена за сервис показаны, но не редактируются: первые два меняют место
 * на витрине и в поиске, третья согласована договором — такое меняется
 * разговором, а не полем ввода.
 */
@Composable
fun ProfileScreen(store: PartnerStore) {
    val merchant = store.merchant

    Section {
        H1({ classes(PS.h1) }) { Text(t("Профиль", "Профиль", "Profile")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Так заведение выглядит для покупателя и так мы переводим вам деньги",
                    "Мекеме сатып алушыға осылай көрінеді және ақшаны осылай аударамыз",
                    "This is how the venue looks to buyers and how we send you money",
                ),
            )
        }

        if (merchant == null) {
            Div({ classes(PS.emptyState); style { property("margin-top", "20px") } }) {
                Text(t("Загружаем…", "Жүктелуде…", "Loading…"))
            }
            return@Section
        }

        // Ключ remember — идентификатор заведения: без него ответ сервера
        // с подрезанным названием и приведённым к банковскому виду счётом
        // не доехал бы до полей, и человек продолжал бы видеть набранное,
        // а не то, что сохранилось.
        val key = merchant.id + merchant.name + merchant.address + merchant.imageUrl + merchant.payoutAccount.iban
        var name by remember(key) { mutableStateOf(merchant.name) }
        var address by remember(key) { mutableStateOf(merchant.address) }
        var photo by remember(key) { mutableStateOf(merchant.imageUrl) }
        var iban by remember(key) { mutableStateOf(merchant.payoutAccount.iban) }
        var bic by remember(key) { mutableStateOf(merchant.payoutAccount.bic) }
        var bin by remember(key) { mutableStateOf(merchant.payoutAccount.bin) }
        var payee by remember(key) { mutableStateOf(merchant.payoutAccount.name) }

        // Реквизиты — единственное, без чего экран выплат не работает
        // вовсе, поэтому о них говорится до формы, а не внутри.
        if (!merchant.payoutAccount.filled) {
            Div({ classes(PS.card, PS.sectionGap) }) {
                H2({ classes(PS.h2) }) {
                    Text(t("Укажите счёт для выплат", "Төлем шотын көрсетіңіз", "Add your bank account"))
                }
                P({ classes(PS.sub) }) {
                    Text(
                        t(
                            "Деньги гостей приходят нам, а вашу долю мы переводим вечером на счёт вашего ИП или ТОО. " +
                                "Пока реквизитов нет, переводить некуда — заработанное просто копится.",
                            "Қонақтардың ақшасы бізге түседі, сіздің үлесіңізді кешке ЖК немесе ЖШС шотына аударамыз. " +
                                "Деректемелер болмаса, аударатын жер жоқ — табыс жиналып тұра береді.",
                            "Guests pay us, and in the evening we transfer your share to your business bank account. " +
                                "Without the details there is nowhere to send it — your earnings just pile up.",
                        ),
                    )
                }
            }
        }

        Div({ classes(PS.card, PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text(t("Заведение", "Мекеме", "Venue")) }

            Div({ style { property("margin-top", "20px") } }) {
                Div({ classes(PS.label) }) { Text(t("Название", "Атауы", "Name")) }
                Input(InputType.Text) {
                    classes(PS.field)
                    attr("maxlength", "150")
                    attr("placeholder", t("Например: Пекарня «Тандыр»", "Мысалы: «Тандыр» наубайханасы", "For example: Tandyr Bakery"))
                    value(name)
                    onInput { name = it.value }
                }
                P({ classes(PS.sub) }) {
                    Text(
                        t(
                            "Так вас видят в приложении и на карте",
                            "Сізді қосымшада және картада осылай көреді",
                            "This is what buyers see in the app and on the map",
                        ),
                    )
                }
            }

            Div({ style { property("margin-top", "20px") } }) {
                Div({ classes(PS.label) }) { Text(t("Адрес", "Мекенжай", "Address")) }
                Input(InputType.Text) {
                    classes(PS.field)
                    attr("maxlength", "300")
                    attr("placeholder", t("Улица, дом, ориентир", "Көше, үй, бағдар", "Street, building, landmark"))
                    value(address)
                    onInput { address = it.value }
                }
                P({ classes(PS.sub) }) {
                    Text(
                        t(
                            "Точку на карте пересчитаем сами, как только адрес изменится. " +
                                "Город — ${cityTitle(merchant.city)}; переезд в другой город делаем мы, напишите нам.",
                            "Мекенжай өзгерген бойда картадағы нүктені өзіміз қайта есептейміз. " +
                                "Қала — ${cityTitle(merchant.city)}; басқа қалаға көшуді біз жасаймыз, бізге жазыңыз.",
                            "We recalculate the map pin ourselves once the address changes. " +
                                "City — ${cityTitle(merchant.city)}; moving to another city is done by us, just write.",
                        ),
                    )
                }
            }

            Div({ style { property("margin-top", "20px") } }) {
                Div({ classes(PS.label) }) { Text(t("Фото заведения", "Мекеме фотосы", "Venue photo")) }

                PhotoPicker(store, photo) { photo = it }

                Input(InputType.Text) {
                    classes(PS.field)
                    style { property("margin-top", "12px") }
                    attr("placeholder", t("или вставьте ссылку: https://…", "немесе сілтеме қойыңыз: https://…", "or paste a link: https://…"))
                    attr("maxlength", "500")
                    value(photo)
                    onInput { photo = it.value }
                }
                P({ classes(PS.sub) }) {
                    Text(
                        t(
                            "Стоит в карточке каждого бокса, у которого нет своего фото",
                            "Өз фотосы жоқ әр бокстың карточкасында тұрады",
                            "Shown on every box card that has no photo of its own",
                        ),
                    )
                }
            }
        }

        Div({ classes(PS.card, PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text(t("Куда переводить деньги", "Ақшаны қайда аудару", "Where to send the money")) }
            P({ classes(PS.sub) }) {
                Text(
                    t(
                        "Перевод уходит вечером того же дня, одной суммой за день — платёжным поручением " +
                            "на счёт вашего ИП или ТОО. Кбе указывать не нужно: у ИП и ТОО он всегда 17.",
                        "Аударым сол күні кешке, күніне бір сомамен — ЖК немесе ЖШС шотына төлем тапсырмасымен " +
                            "жіберіледі. Кбе көрсетудің қажеті жоқ: ЖК мен ЖШС-те ол әрқашан 17.",
                        "The transfer goes out the same evening, one sum per day, by bank payment to your " +
                            "company or sole-proprietor account.",
                    ),
                )
            }

            Div({ style { property("margin-top", "20px") } }) {
                Div({ classes(PS.label) }) { Text(t("Номер счёта (IBAN)", "Шот нөмірі (IBAN)", "Account number (IBAN)")) }
                Input(InputType.Text) {
                    classes(PS.field)
                    style { property("max-width", "320px") }
                    attr("maxlength", "34")
                    attr("autocapitalize", "characters")
                    attr("spellcheck", "false")
                    attr("placeholder", "KZ00 000 0000 0000 0000")
                    value(iban)
                    onInput { iban = it.value }
                }
                P({ classes(PS.sub) }) {
                    Text(
                        t(
                            "Двадцать знаков, начинается с KZ. Пробелы можно не убирать.",
                            "Жиырма таңба, KZ-ден басталады. Бос орындарды өшірмесе де болады.",
                            "Twenty characters starting with KZ. Spaces are fine.",
                        ),
                    )
                }
            }

            Div({ style { property("margin-top", "20px") } }) {
                Div({ classes(PS.label) }) { Text(t("БИК банка", "Банктің БСК-сы", "Bank BIC")) }
                Input(InputType.Text) {
                    classes(PS.field)
                    style { property("max-width", "200px") }
                    attr("maxlength", "11")
                    attr("autocapitalize", "characters")
                    attr("spellcheck", "false")
                    attr("placeholder", "CASPKZKA")
                    value(bic)
                    onInput { bic = it.value }
                }
            }

            Div({ style { property("margin-top", "20px") } }) {
                Div({ classes(PS.label) }) { Text(t("БИН или ИИН", "БСН немесе ЖСН", "BIN or IIN")) }
                Input(InputType.Text) {
                    classes(PS.field)
                    style { property("max-width", "200px") }
                    attr("inputmode", "numeric")
                    attr("maxlength", "12")
                    attr("placeholder", "000000000000")
                    value(bin)
                    onInput { bin = it.value }
                }
                P({ classes(PS.sub) }) {
                    Text(
                        t(
                            "БИН ТОО или ИИН предпринимателя — банк сверяет его со счётом",
                            "ЖШС-нің БСН-і немесе кәсіпкердің ЖСН-і — банк оны шотпен салыстырады",
                            "The business ID the bank checks against the account",
                        ),
                    )
                }
            }

            Div({ style { property("margin-top", "20px") } }) {
                Div({ classes(PS.label) }) { Text(t("Получатель", "Алушы", "Recipient")) }
                Input(InputType.Text) {
                    classes(PS.field)
                    attr("maxlength", "200")
                    attr("placeholder", t("ИП Асанов А.", "ЖК Асанов А.", "Asanov A., sole proprietor"))
                    value(payee)
                    onInput { payee = it.value }
                }
                P({ classes(PS.sub) }) {
                    Text(
                        t(
                            "Так, как записано в банке. Название на вывеске может быть другим — платёж идёт по этому.",
                            "Банкте қалай жазылса, солай. Маңдайшадағы атау басқа болуы мүмкін — төлем осы бойынша жүреді.",
                            "Exactly as your bank has it. The name on the sign may differ — the payment follows this one.",
                        ),
                    )
                }
            }
        }

        Div({ classes(PS.formActions) }) {
            // Сохранение целиком, одной кнопкой: поля здесь правят редко
            // и обычно сразу несколько — переехали и заодно сменили номер.
            Button({
                classes(PS.btn, PS.btnPrimary)
                style { property("height", "52px"); property("padding", "0 24px") }
                if (store.profileSaving || name.trim().length < 2 || address.trim().length < 4) attr("disabled", "")
                onClick {
                    store.saveProfile(
                        name,
                        address,
                        photo,
                        PayoutAccountDto(iban = iban, bic = bic, bin = bin, name = payee),
                    )
                }
            }) {
                Text(
                    if (store.profileSaving) t("Сохраняем…", "Сақталуда…", "Saving…")
                    else t("Сохранить", "Сақтау", "Save"),
                )
            }
        }

        Div({ classes(PS.card, PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text(t("Договорное", "Келісімшарт бойынша", "Set by agreement")) }
            P({ classes(PS.sub) }) {
                Text(
                    t(
                        "Это меняется не полем ввода, а разговором — напишите нам",
                        "Бұл өріс арқылы емес, әңгіме арқылы өзгереді — бізге жазыңыз",
                        "These change by conversation, not by a form — just write to us",
                    ),
                )
            }

            Div({ classes(PS.list); style { property("margin-top", "14px") } }) {
                Fact(t("Город", "Қала", "City"), cityTitle(merchant.city))
                Fact(t("Категория", "Санат", "Category"), merchant.category.title())
                Fact(
                    t("Цена за сервис", "Сервис бағасы", "Service price"),
                    t(
                        "${merchant.serviceFee.tenge()} + $SERVICE_PERCENT% с бокса, платит покупатель",
                        "бокске ${merchant.serviceFee.tenge()} + $SERVICE_PERCENT%, сатып алушы төлейді",
                        "${merchant.serviceFee.tenge()} + $SERVICE_PERCENT% per box, paid by the buyer",
                    ),
                )
                // Пример на живой цене нагляднее формулы: заведение видит,
                // что его собственная цена доходит до него целиком.
                Fact(
                    t("Например, бокс за 1 200 ₸", "Мысалы, 1 200 ₸ бокс", "For example, a 1,200 ₸ box"),
                    t(
                        "гость платит ${(1200 + serviceFeeFor(1200, merchant.serviceFee)).tenge()}, вам уходит ${1200.tenge()}",
                        "қонақ ${(1200 + serviceFeeFor(1200, merchant.serviceFee)).tenge()} төлейді, сізге ${1200.tenge()} түседі",
                        "the guest pays ${(1200 + serviceFeeFor(1200, merchant.serviceFee)).tenge()}, you get ${1200.tenge()}",
                    ),
                )
                if (merchant.ownerEmail.isNotBlank()) {
                    Fact(t("Почта входа", "Кіру поштасы", "Sign-in email"), merchant.ownerEmail)
                }
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Div({ classes(PS.row) }) {
        Div({ classes(PS.grow) }) {
            Div({ classes(PS.rowTitle) }) { Text(label) }
            Div({ classes(PS.rowSub) }) { Text(value) }
        }
        Span()
    }
}
