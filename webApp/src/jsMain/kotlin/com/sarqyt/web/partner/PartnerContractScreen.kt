package com.sarqyt.web.partner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.sarqyt.api.ContractStatus
import com.sarqyt.web.i18n.t
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * Договор присоединения и его подписание.
 *
 * До этого экрана отношения с заведением держались на переписке: мы
 * возили его еду и держали его деньги без единого документа. Здесь
 * заведение видит свой договор, скачивает его и подписывает своей ЭЦП —
 * той же, которой подписывает счета-фактуры и отчётность.
 *
 * Кнопки «согласен с условиями» на экране нет намеренно. Галочка,
 * поставленная в нашем интерфейсе и записанная в нашу же базу, в споре
 * стоит ровно столько, сколько наше слово. ЭЦП — не стоит ничего лишнего
 * заведению и стоит всего в суде.
 */
@Composable
fun ContractScreen(store: PartnerStore) {
    LaunchedEffect(store.merchant?.id) { store.loadContract() }

    val contract = store.contract

    Section {
        H1({ classes(PS.h1) }) { Text(t("Договор", "Шарт", "Contract")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Договор присоединения между вами и Sarqyt App. Подписывается вашей ЭЦП — привозить и печатать ничего не нужно",
                    "Сіз бен Sarqyt App арасындағы қосылу шарты. ЖЭҚ-мен қол қойылады — ештеңе басып шығарудың қажеті жоқ",
                    "The partnership contract between you and Sarqyt App. Signed with your digital signature — nothing to print",
                ),
            )
        }

        if (contract == null) {
            Div({ classes(PS.card, PS.sectionGap) }) {
                H2({ classes(PS.h2) }) {
                    Text(
                        if (store.contractNeedsAccount) {
                            t("Сначала реквизиты", "Алдымен деректемелер", "Bank details first")
                        } else {
                            t("Загружаем…", "Жүктелуде…", "Loading…")
                        },
                    )
                }
                if (store.contractNeedsAccount) {
                    P({ classes(PS.sub) }) {
                        Text(
                            t(
                                "Договор соберётся сам, как только вы укажете в профиле БИН/ИИН и счёт: из них состоит " +
                                    "раздел о расчётах, и по БИН мы сверяем, что договор подписал именно владелец реквизитов.",
                                "Профильде БСН/ЖСН мен шотты көрсеткен бойда шарт өзі жиналады: есеп айырысу бөлімі солардан " +
                                    "тұрады, ал БСН бойынша шартқа дәл деректемелер иесі қол қойғанын тексереміз.",
                                "The contract is generated as soon as you add your business ID and bank account in the profile: " +
                                    "they make up the settlement section, and the ID is what we check the signature against.",
                            ),
                        )
                    }
                }
            }
            return@Section
        }

        val signed = contract.status == ContractStatus.SIGNED

        Div({ classes(PS.card, PS.sectionGap) }) {
            H2({ classes(PS.h2) }) { Text(contract.number) }
            P({ classes(PS.sub) }) {
                Text(
                    if (signed) {
                        t(
                            "Подписан ${contract.signerName} (${contract.signerId})",
                            "Қол қойған: ${contract.signerName} (${contract.signerId})",
                            "Signed by ${contract.signerName} (${contract.signerId})",
                        )
                    } else {
                        t(
                            "Ждёт вашей подписи",
                            "Сіздің қолыңызды күтуде",
                            "Waiting for your signature",
                        )
                    },
                )
            }

            Div({ classes(PS.list); style { property("margin-top", "14px") } }) {
                Fact(t("Редакция", "Редакция", "Revision"), contract.templateVersion)
                contract.signedAt?.let {
                    Fact(t("Подписан", "Қол қойылды", "Signed"), humanMoment(it))
                }
                // Хеш — это то, чем скачанный файл сверяют с подписанным.
                // Он же попадает в письмо: расхождение в одном знаке
                // означает, что подписан другой документ.
                Fact(t("Хеш документа", "Құжат хеші", "Document hash"), contract.documentHash)
                if (signed && !contract.chainVerified) {
                    Fact(
                        t("Проверка НУЦ", "ҰКО тексеруі", "CA check"),
                        t(
                            "цепочка сертификата не проверялась",
                            "сертификат тізбегі тексерілмеді",
                            "certificate chain was not verified",
                        ),
                    )
                }
            }

            Div({ classes(PS.formActions); style { property("margin-top", "18px") } }) {
                Button({
                    classes(PS.btn, PS.btnGhost)
                    onClick { store.downloadContract() }
                }) { Text(t("Скачать договор", "Шартты жүктеу", "Download contract")) }

                if (signed) {
                    Button({
                        classes(PS.btn, PS.btnGhost)
                        onClick { store.downloadSignature() }
                    }) { Text(t("Скачать подпись (.p7s)", "Қолтаңбаны жүктеу (.p7s)", "Download signature (.p7s)")) }
                } else {
                    Button({
                        classes(PS.btn, PS.btnPrimary)
                        if (store.signing) attr("disabled", "")
                        onClick { store.signContract() }
                    }) {
                        Text(
                            if (store.signing) t("Подписываем…", "Қол қойылуда…", "Signing…")
                            else t("Подписать на компьютере", "Компьютерде қол қою", "Sign on a computer"),
                        )
                    }
                    // Второй способ стоит рядом первым по важности: у кассы
                    // обычно планшет и телефон, а не компьютер с NCALayer.
                    Button({
                        classes(PS.btn, PS.btnPrimary)
                        onClick { store.startMobileSign() }
                    }) { Text(t("Подписать с телефона", "Телефоннан қол қою", "Sign from a phone")) }
                }
            }

            store.mobileSign?.let { session ->
                Div({ style { property("margin-top", "18px") } }) {
                    P({ classes(PS.sub) }) {
                        Text(
                            t(
                                "Отсканируйте код камерой телефона — откроется eGov mobile с этим договором. " +
                                    "Если кабинет открыт на самом телефоне, нажмите кнопку ниже.",
                                "Кодты телефон камерасымен сканерлеңіз — осы шартпен eGov mobile ашылады. " +
                                    "Кабинет телефонда ашық болса, төмендегі түймені басыңыз.",
                                "Scan the code with your phone camera — eGov mobile opens with this contract. " +
                                    "If the dashboard is already on your phone, use the button below.",
                            ),
                        )
                    }

                    // QR приходит готовым SVG с сервера — тем же кодом, что
                    // рисует код выдачи. Второй рисовалки в бандле не нужно.
                    Div({
                        classes(PS.qrBox)
                        ref { el ->
                            el.innerHTML = session.qrSvg
                            onDispose { }
                        }
                    })

                    Div({ classes(PS.formActions) }) {
                        A(href = session.deeplink, attrs = { classes(PS.btn, PS.btnPrimary) }) {
                            Text(t("Открыть eGov mobile", "eGov mobile ашу", "Open eGov mobile"))
                        }
                        Button({
                            classes(PS.btn, PS.btnGhost)
                            onClick { store.cancelMobileSign() }
                        }) { Text(t("Отмена", "Болдырмау", "Cancel")) }
                    }

                    P({ classes(PS.sub) }) {
                        Text(
                            t(
                                "Ссылка действует 10 минут и только для этого договора. Эта страница сама " +
                                    "обновится, как только подпись дойдёт до нас.",
                                "Сілтеме 10 минут және тек осы шарт үшін жарамды. Қолтаңба бізге жеткен бойда " +
                                    "бұл бет өзі жаңарады.",
                                "The link works for 10 minutes and only for this contract. This page updates " +
                                    "itself as soon as the signature reaches us.",
                            ),
                        )
                    }
                }
            }

            store.signError?.let { error ->
                Div({ classes(PS.sub); style { property("margin-top", "12px") } }) {
                    Span { Text(error) }
                    if (store.ncaLayerMissing) {
                        Text(" ")
                        A(href = NcaLayer.INSTALL_URL, attrs = { attr("target", "_blank") }) {
                            Text(t("Скачать NCALayer", "NCALayer жүктеу", "Download NCALayer"))
                        }
                    }
                }
            }
        }

        if (!signed) {
            Div({ classes(PS.card, PS.sectionGap) }) {
                H2({ classes(PS.h2) }) { Text(t("Как это работает", "Бұл қалай жұмыс істейді", "How it works")) }
                Step(
                    "1",
                    t(
                        "Скачайте договор и прочитайте его — подписывается именно этот файл",
                        "Шартты жүктеп алып оқыңыз — қол осы файлға қойылады",
                        "Download the contract and read it — this exact file is what gets signed",
                    ),
                )
                Step(
                    "2",
                    t(
                        "С телефона: нажмите «Подписать с телефона» и отсканируйте код в eGov mobile — " +
                            "ключ ЭЦП там уже есть, компьютер не нужен",
                        "Телефоннан: «Телефоннан қол қою» түймесін басып, кодты eGov mobile-де сканерлеңіз — " +
                            "ЭЦҚ кілті сонда бар, компьютердің қажеті жоқ",
                        "From a phone: press “Sign from a phone” and scan the code in eGov mobile — " +
                            "your key is already there, no computer needed",
                    ),
                )
                Step(
                    "3",
                    t(
                        "С компьютера: запустите NCALayer, нажмите «Подписать на компьютере» и выберите ключ",
                        "Компьютерден: NCALayer-ді іске қосып, «Компьютерде қол қою» түймесін басып, кілтті таңдаңыз",
                        "From a computer: start NCALayer, press “Sign on a computer” and pick your key",
                    ),
                )
                Step(
                    "4",
                    t(
                        "Подписанный комплект придёт вам на почту и останется здесь",
                        "Қол қойылған жинақ поштаңызға келеді және осында қалады",
                        "The signed set is emailed to you and stays here",
                    ),
                )
                P({ classes(PS.sub); style { property("margin-top", "12px") } }) {
                    Text(
                        t(
                            "Ключ ЭЦП остаётся у вас: NCALayer подписывает документ на вашем компьютере, а нам приходит только подпись.",
                            "ЭЦҚ кілті сізде қалады: NCALayer құжатқа сіздің компьютеріңізде қол қояды, бізге тек қолтаңба келеді.",
                            "Your key never leaves your computer: NCALayer signs locally and we only receive the signature.",
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun Step(number: String, text: String) {
    Div({ classes(PS.row) }) {
        Span({ classes(PS.navCount) }) { Text(number) }
        Div({ classes(PS.grow) }) {
            Div({ classes(PS.rowSub) }) { Text(text) }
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

/**
 * Момент подписания в человеческий вид.
 *
 * Отдельно от [humanDate] для дат выдачи: там нужны «сегодня» и «завтра»,
 * здесь — точные минуты. Дата подписания договора — это то, что называют
 * вслух в споре, и округлять её до дня нельзя.
 */
private fun humanMoment(iso: String): String = runCatching {
    val date = kotlin.js.Date(iso)
    val two = { n: Int -> n.toString().padStart(2, '0') }
    "${two(date.getDate())}.${two(date.getMonth() + 1)}.${date.getFullYear()} ${two(date.getHours())}:${two(date.getMinutes())}"
}.getOrDefault(iso)
