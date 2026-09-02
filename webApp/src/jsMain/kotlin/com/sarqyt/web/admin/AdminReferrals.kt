package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.REFERRAL_CODE_MAX
import com.sarqyt.api.ReferralDto
import com.sarqyt.api.isValidReferralCode
import com.sarqyt.api.normalizeReferralCode
import com.sarqyt.web.i18n.t
import com.sarqyt.web.partner.PS
import com.sarqyt.web.tenge
import kotlinx.browser.window
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * Ссылки блогеров.
 *
 * Кабинета с отдельным входом у блогера нет и пока не нужно: их единицы,
 * заводит их человек руками, а отчёт — четыре числа, которые проще
 * отправить сообщением, чем поддерживать ради них четвёртый тип сессии
 * рядом с покупателем, заведением и админом.
 *
 * Главное, что должен объяснять этот экран, — почему «переходов» всегда
 * заметно больше, чем «установок», и почему на iOS разрыв больше, чем на
 * Android. Причина не в нашей статистике: Apple не отдаёт приложению
 * источник установки вообще никак, и там код вводится руками. Без этой
 * подписи цифры выглядят как ошибка, и разговор с блогером начинается
 * с недоверия.
 */
@Composable
fun AdminReferralsScreen(store: AdminStore) {
    Section {
        H1({ classes(PS.h1) }) { Text(t("Ссылки блогеров", "Блогерлер сілтемелері", "Creator links")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Одна ссылка на всех: Android уходит в Google Play, iPhone — в App Store, " +
                        "компьютер видит страницу с QR. Если приложение уже стоит — ссылка открывает его.",
                    "Барлығына бір сілтеме: Android — Google Play, iPhone — App Store, " +
                        "компьютер QR бар бетті көреді. Қосымша орнатылған болса — сілтеме оны ашады.",
                    "One link for everyone: Android goes to Google Play, iPhone to the App Store, " +
                        "a computer sees a page with a QR code. If the app is installed, the link opens it.",
                ),
            )
        }

        NewReferralForm(store)

        Div({ classes(AS.toolbar) }) {
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { store.loadReferrals() }
            }) { Text(t("Обновить", "Жаңарту", "Refresh")) }
        }

        Div({ classes(AS.rows) }) {
            if (store.referrals.isEmpty()) {
                Div({ classes(PS.emptyState) }) {
                    Text(
                        t(
                            "Ссылок пока нет. Заведите код — и её можно отдавать.",
                            "Әзірге сілтеме жоқ. Код жасаңыз — сілтемені беруге болады.",
                            "No links yet. Create a code and it is ready to hand out.",
                        ),
                    )
                }
            } else {
                store.referrals.forEach { ReferralCard(store, it) }
            }
        }

        P({ classes(PS.sub); style { property("margin-top", "18px") } }) {
            Text(
                t(
                    "Переходов всегда больше установок — это нормально: человек посмотрел и не поставил. " +
                        "На iPhone разрыв больше, потому что Apple не сообщает приложению, откуда пришла " +
                        "установка: там код вводится руками, и «измерено» показывает только Android.",
                    "Өтулер әрқашан орнатулардан көп — бұл қалыпты жағдай. iPhone-да айырма үлкенірек, " +
                        "себебі Apple қосымшаға орнату көзін хабарламайды: онда код қолмен енгізіледі, " +
                        "ал «өлшенген» тек Android-ты көрсетеді.",
                    "Clicks always outnumber installs — that is normal. The gap is wider on iPhone because " +
                        "Apple never tells the app where an install came from: there the code is typed by hand, " +
                        "and “measured” counts Android only.",
                ),
            )
        }
    }
}

/**
 * Заведение нового кода.
 *
 * Код проверяется прямо в поле, а не только на сервере: его придумывает
 * человек и тут же диктует блогеру по телефону. Узнать об опечатке после
 * того, как ссылка уже ушла в сторис, — самая дорогая ошибка на этом
 * экране.
 */
@Composable
private fun NewReferralForm(store: AdminStore) {
    var code by remember { mutableStateOf("") }
    var blogger by remember { mutableStateOf("") }
    var reward by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    val normalized = normalizeReferralCode(code)
    val codeOk = isValidReferralCode(normalized)
    val ready = codeOk && blogger.isNotBlank()

    Div({ classes(PS.card); style { property("margin-top", "18px") } }) {
        Div({ classes(PS.label) }) { Text(t("Новая ссылка", "Жаңа сілтеме", "New link")) }

        Div({ style { property("display", "grid"); property("gap", "10px"); property("margin-top", "10px") } }) {
            Input(InputType.Text) {
                classes(PS.field)
                attr("placeholder", t("код: aizhan", "код: aizhan", "code: aizhan"))
                attr("aria-label", t("Код ссылки", "Сілтеме коды", "Link code"))
                attr("maxlength", REFERRAL_CODE_MAX.toString())
                value(code)
                onInput { code = it.value }
            }
            Input(InputType.Text) {
                classes(PS.field)
                attr("placeholder", t("чей код: Айжан, @aizhan", "кімнің коды: Айжан, @aizhan", "whose code: Aizhan, @aizhan"))
                attr("aria-label", t("Блогер", "Блогер", "Creator"))
                value(blogger)
                onInput { blogger = it.value }
            }
            Input(InputType.Number) {
                classes(PS.field)
                attr("placeholder", t("₸ за заказ, можно 0", "тапсырысқа ₸, 0 болуы мүмкін", "₸ per order, 0 is fine"))
                attr("aria-label", t("Вознаграждение за заказ", "Тапсырыс үшін сыйақы", "Reward per order"))
                attr("min", "0")
                value(reward)
                onInput { reward = it.value?.toString().orEmpty() }
            }
            Input(InputType.Text) {
                classes(PS.field)
                attr("placeholder", t("заметка для себя", "өзіңізге ескертпе", "note to self"))
                attr("aria-label", t("Заметка", "Ескертпе", "Note"))
                value(note)
                onInput { note = it.value }
            }
        }

        if (code.isNotBlank() && !codeOk) {
            Div({ classes(PS.note, PS.noteErr) }) {
                Text(
                    t(
                        "Код: от 3 до $REFERRAL_CODE_MAX символов, латиница, цифры, дефис и подчёркивание. " +
                            "Его диктуют голосом — кириллица и пробелы не годятся.",
                        "Код: 3-тен $REFERRAL_CODE_MAX таңбаға дейін, латын әрпі, сандар, дефис және астыңғы сызық. " +
                            "Оны дауыстап айтады — кириллица мен бос орын жарамайды.",
                        "Code: 3 to $REFERRAL_CODE_MAX characters, Latin letters, digits, hyphen and underscore. " +
                            "It gets read out loud, so Cyrillic and spaces will not do.",
                    ),
                )
            }
        }

        Button({
            classes(PS.btn, PS.btnPrimary)
            style { property("margin-top", "12px") }
            if (!ready) attr("disabled", "")
            onClick {
                store.createReferral(normalized, blogger.trim(), reward.toIntOrNull() ?: 0, note.trim())
                code = ""; blogger = ""; reward = ""; note = ""
            }
        }) { Text(t("Создать ссылку", "Сілтеме жасау", "Create link")) }
    }
}

@Composable
private fun ReferralCard(store: AdminStore, referral: ReferralDto) {
    Div({ classes(PS.card); style { property("margin-top", "12px") } }) {

        Div({ style { property("display", "flex"); property("align-items", "center"); property("gap", "10px"); property("flex-wrap", "wrap") } }) {
            Div({ classes(PS.grow) }) {
                Div({ classes(PS.rowTitle) }) {
                    Text(referral.blogger)
                    Span({ classes(AS.mono); style { property("margin-left", "10px"); property("opacity", ".7") } }) {
                        Text(referral.code)
                    }
                }
                Div({ classes(PS.rowSub) }) {
                    Text(referral.url)
                }
                if (referral.note.isNotBlank()) {
                    Div({ classes(PS.rowSub) }) { Text(referral.note) }
                }
            }

            Span({ classes(PS.tag, if (referral.active) PS.tagDone else PS.tagDead) }) {
                Text(
                    if (referral.active) t("работает", "жұмыс істейді", "live")
                    else t("выключена", "өшірілген", "off"),
                )
            }
        }

        Div({ classes(AS.grid); style { property("margin-top", "14px") } }) {
            Stat(
                referral.clicks.toString(),
                t("переходов", "өтулер", "clicks"),
                t(
                    "за 7 дней: ${referral.clicks7d} · Android ${referral.clicksAndroid} · " +
                        "iPhone ${referral.clicksIos} · прочее ${referral.clicksOther}",
                    "7 күнде: ${referral.clicks7d} · Android ${referral.clicksAndroid} · " +
                        "iPhone ${referral.clicksIos} · басқа ${referral.clicksOther}",
                    "last 7 days: ${referral.clicks7d} · Android ${referral.clicksAndroid} · " +
                        "iPhone ${referral.clicksIos} · other ${referral.clicksOther}",
                ),
            )
            Stat(
                referral.installs.toString(),
                t("привязок", "байланыстар", "attributions"),
                t(
                    "из них измерено: ${referral.installsMeasured}, остальные ввели код руками",
                    "оның ${referral.installsMeasured} өлшенген, қалғаны кодты қолмен енгізген",
                    "${referral.installsMeasured} measured, the rest typed the code by hand",
                ),
            )
            Stat(
                referral.orders.toString(),
                t("заказов", "тапсырыстар", "orders"),
                t(
                    "на ${referral.revenue.tenge()}",
                    "${referral.revenue.tenge()} сомаға",
                    "worth ${referral.revenue.tenge()}",
                ),
            )
            Stat(
                referral.reward.tenge(),
                t("начислено", "есептелген", "earned"),
                if (referral.rewardPerOrder > 0) t(
                    "${referral.rewardPerOrder.tenge()} за заказ",
                    "тапсырысқа ${referral.rewardPerOrder.tenge()}",
                    "${referral.rewardPerOrder.tenge()} per order",
                ) else t(
                    "без выплат",
                    "төлемсіз",
                    "no payout",
                ),
            )
        }

        Div({ classes(PS.formActions); style { property("margin-top", "14px") } }) {
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { copyToClipboard(referral.url) }
            }) { Text(t("Скопировать ссылку", "Сілтемені көшіру", "Copy link")) }

            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { store.setReferralActive(referral, !referral.active) }
            }) {
                Text(
                    if (referral.active) t("Выключить", "Өшіру", "Turn off")
                    else t("Включить", "Қосу", "Turn on"),
                )
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, hint: String) {
    Div({ classes(AS.tile) }) {
        Div({ classes(AS.tileNum) }) { Text(value) }
        Div({ classes(AS.tileLabel) }) { Text(label) }
        Div({ classes(AS.tileHint) }) { Text(hint) }
    }
}

/**
 * Ссылку копируют, а не перепечатывают.
 *
 * Clipboard API есть не везде (старый Safari, страница по http), и падать
 * из-за этого экран не должен: не скопировалось — ссылка всё равно видна
 * в карточке целиком и выделяется мышью.
 */
private fun copyToClipboard(value: String) {
    runCatching { window.navigator.asDynamic().clipboard.writeText(value) }
}
