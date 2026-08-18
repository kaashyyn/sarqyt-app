package com.sarqyt.web.partner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
 * вывеску, меняло номер Kaspi; витрина продолжала звать людей по старому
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
        // с подрезанным названием и нормализованным номером не доехал бы
        // до полей, и человек продолжал бы видеть набранное, а не то,
        // что сохранилось.
        val key = merchant.id + merchant.name + merchant.address + merchant.imageUrl + merchant.payoutPhone
        var name by remember(key) { mutableStateOf(merchant.name) }
        var address by remember(key) { mutableStateOf(merchant.address) }
        var photo by remember(key) { mutableStateOf(merchant.imageUrl) }
        var payoutPhone by remember(key) { mutableStateOf(merchant.payoutPhone) }

        // Номер для выплат — единственное поле, без которого экран выплат
        // не работает вовсе, поэтому о нём говорится до формы, а не внутри.
        if (merchant.payoutPhone.isBlank()) {
            Div({ classes(PS.card, PS.sectionGap) }) {
                H2({ classes(PS.h2) }) {
                    Text(t("Укажите номер Kaspi", "Kaspi нөмірін көрсетіңіз", "Add your Kaspi number"))
                }
                P({ classes(PS.sub) }) {
                    Text(
                        t(
                            "Деньги гостей приходят нам, а вашу долю мы переводим вечером на Kaspi. " +
                                "Пока номера нет, переводить некуда — заработанное просто копится.",
                            "Қонақтардың ақшасы бізге түседі, сіздің үлесіңізді кешке Kaspi-ге аударамыз. " +
                                "Нөмір болмаса, аударатын жер жоқ — табыс жиналып тұра береді.",
                            "Guests pay us, and we transfer your share to Kaspi in the evening. " +
                                "Without a number there is nowhere to send it — your earnings just pile up.",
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

            Div({ style { property("margin-top", "20px") } }) {
                Div({ classes(PS.label) }) { Text(t("Номер Kaspi", "Kaspi нөмірі", "Kaspi number")) }
                Input(InputType.Tel) {
                    classes(PS.field)
                    style { property("max-width", "260px") }
                    attr("inputmode", "tel")
                    attr("maxlength", "20")
                    attr("placeholder", "+7 700 000 00 00")
                    value(payoutPhone)
                    onInput { payoutPhone = it.value }
                }
                P({ classes(PS.sub) }) {
                    Text(
                        t(
                            "Перевод уходит на этот номер вечером того же дня, одной суммой за день. " +
                                "Номер может быть не ваш личный — чей угодно, кому вы доверяете деньги заведения.",
                            "Аударым сол күні кешке осы нөмірге, күніне бір сомамен түседі. " +
                                "Нөмір міндетті түрде сіздікі болмауы мүмкін — мекеменің ақшасын сенетін кез келген адамдікі.",
                            "The transfer goes to this number the same evening, one sum per day. " +
                                "It need not be your personal number — anyone you trust with the venue’s money.",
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
                onClick { store.saveProfile(name, address, photo, payoutPhone) }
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
