package com.sarqyt.web.partner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.web.Ic
import com.sarqyt.web.Icon
import com.sarqyt.web.i18n.t
import com.sarqyt.web.ui.FS
import com.sarqyt.web.ui.CodeField
import com.sarqyt.web.ui.FloatField
import com.sarqyt.web.ui.EmailField
import com.sarqyt.web.ui.looksLikeEmail
import com.sarqyt.web.ui.formatPhone
import kotlinx.coroutines.delay
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * Вход в кабинет.
 *
 * Основной путь — код письмом на почту владельца: код заведения один
 * на всех, его нельзя отобрать у уволившегося кассира, а телефон привязан
 * к человеку. Вход по коду остаётся вторым способом — для планшета в зале,
 * который держат залогиненным всю смену.
 */
@Composable
fun LoginScreen(store: PartnerStore, onJoin: () -> Unit) {
    var byCode by remember { mutableStateOf(false) }

    Div({ classes(PSS.loginWrap) }) {
        Div({ classes(PSS.card) }) {
            if (store.hasSavedSession) {
                H2({ classes(PSS.cardTitle) }) { Text(t("Вход в кабинет", "Кабинетке кіру", "Sign in to your dashboard")) }
                if (store.loading) P { Text(t("Восстанавливаем вход…", "Сеанс қалпына келтірілуде…", "Restoring your session…")) }
                else {
                    store.loginError?.let { Div({ classes(PSS.alert) }) { Text(it) } }
                    Button({ classes(PSS.btn, PSS.btnPrimary); onClick { store.refresh() } }) {
                        Text(t("Повторить", "Қайталау", "Retry"))
                    }
                    Button({ classes(PSS.btn); onClick { store.logout() } }) {
                        Text(t("Войти в другой аккаунт", "Басқа аккаунтқа кіру", "Use another account"))
                    }
                }
            } else if (byCode) CodeLogin(store) { byCode = false } else EmailLogin(store) { byCode = true }
        }

        P({ classes(PSS.legal); style { property("margin-top", "22px") } }) {
            Text(t("Ещё не подключены? ", "Әлі қосылмадыңыз ба? ", "Not connected yet? "))
            Span({ classes(PSS.textLink); onClick { onJoin() } }) { Text(t("Оставить заявку", "Өтінім қалдыру", "Apply")) }
        }
    }
}

// ── Вход по почте ────────────────────────────────────────────

@Composable
private fun EmailLogin(store: PartnerStore, onCodeLogin: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var branch by remember { mutableStateOf("") }
    var seconds by remember { mutableStateOf(0) }

    val sent = store.codeSentTo != null

    // Обратный отсчёт до повторной отправки: сервер всё равно не даст
    // запросить чаще раза в минуту, и лучше показать это заранее.
    LaunchedEffect(store.codeSentTo, store.codeRequestVersion) {
        if (store.codeSentTo == null) return@LaunchedEffect
        seconds = 60
        while (seconds > 0) {
            delay(1000)
            seconds -= 1
        }
    }

    H2({ classes(PSS.cardTitle) }) {
        Text(
            if (sent) t("Код из письма", "Хаттағы код", "Code from the email")
            else t("Вход в кабинет", "Кабинетке кіру", "Sign in to your dashboard"),
        )
    }
    P({ classes(PSS.cardSub) }) {
        Text(
            if (sent) {
                t(
                    "Если ${store.codeSentTo.orEmpty()} привязана к включённому заведению, письмо с кодом будет отправлено. Нет письма — проверьте «Спам», адрес и статус заведения у менеджера.",
                    "Егер ${store.codeSentTo.orEmpty()} белсенді мекемеге тіркелсе, код хатпен жіберіледі. Хат жоқ болса, «Спамды», мекенжайды және мекеме мәртебесін менеджермен тексеріңіз.",
                    "If ${store.codeSentTo.orEmpty()} is linked to an enabled venue, a code will be emailed. If it does not arrive, check spam and confirm the address and venue status with your manager.",
                )
            } else {
                t(
                    "Введите почту, указанную при подключении. Код придёт письмом.",
                    "Қосылу кезінде көрсеткен поштаңызды енгізіңіз. Код хатпен келеді.",
                    "Enter the email you gave us when joining. The code arrives by email.",
                )
            },
        )
    }

    Div({ classes(PSS.form) }) {
        if (!sent) {
            EmailField(email) { email = it }
        } else {
            Input(InputType.Text) {
                classes(FS.codeInput)
                attr("placeholder", "••••••")
                attr("inputmode", "numeric")
                attr("autocomplete", "one-time-code")
                attr("aria-label", t("Код из письма", "Хаттағы код", "Code from the email"))
                value(code)
                onInput { code = it.value.filter(Char::isDigit).take(6) }
                onKeyDown { if (it.key == "Enter" && code.length == 6) store.verifyCode(code, branch) }
            }
            // У владельца нескольких филиалов почта общая, и кабинет
            // выбирается кодом филиала. С одним филиалом поле не нужно.
            FloatField(
                label = t(
                    "Код филиала, если их несколько",
                    "Филиалдар бірнешеу болса, филиал коды",
                    "Branch code, if you have several",
                ),
                value = branch,
                maxLength = 32,
            ) { branch = it.uppercase() }
        }
    }

    store.loginError?.let { Div({ classes(PSS.alert) }) { Text(it) } }

    // Код, показанный сервером в ответе, — режим локальной разработки.
    store.devCode?.let {
        Div({ classes(FS.hint); style { property("margin-top", "12px") } }) {
            Text(t("Сервер в режиме разработки, код: $it", "Сервер әзірлеу режимінде, коды: $it", "Server in dev mode, code: $it"))
        }
    }

    Div({ classes(PSS.actions) }) {
        Button({
            classes(PSS.btn, PSS.btnPrimary)
            val blocked = store.loading || (if (sent) code.length < 6 else !looksLikeEmail(email.trim()))
            if (blocked) attr("disabled", "")
            onClick { if (sent) store.verifyCode(code, branch) else store.requestCode(email) }
        }) {
            Text(
                when {
                    store.loading -> t("Проверяем…", "Тексерілуде…", "Checking…")
                    sent -> t("Войти", "Кіру", "Sign in")
                    else -> t("Получить код", "Кодты алу", "Get the code")
                },
            )
            if (!store.loading) Icon(Ic.arrowRight(16))
        }
    }

    if (sent) {
        Div({ classes(PSS.resend) }) {
            if (seconds > 0) {
                Text(t("Новый код можно запросить через $seconds с", "Жаңа кодты $seconds сек кейін сұрауға болады", "You can request a new code in $seconds s"))
            } else {
                Span({
                    classes(PSS.textLink)
                    onClick { store.requestCode(store.codeSentTo.orEmpty()) }
                }) { Text(t("Отправить код ещё раз", "Кодты қайта жіберу", "Send the code again")) }
            }
        }
        Div({ classes(PSS.resend) }) {
            Span({ classes(PSS.textLink); onClick { store.resetLogin() } }) { Text(t("Другая почта", "Басқа пошта", "Another email")) }
        }
    } else {
        Div({ classes(PSS.resend) }) {
            Span({ classes(PSS.textLink); onClick { onCodeLogin() } }) { Text(t("Войти по коду заведения", "Мекеме коды арқылы кіру", "Sign in with venue code")) }
        }
    }
}

// ── Код заведения ────────────────────────────────────────────

@Composable
private fun CodeLogin(store: PartnerStore, onSms: () -> Unit) {
    var code by remember { mutableStateOf("") }

    H2({ classes(PSS.cardTitle) }) { Text(t("Вход по коду заведения", "Мекеме коды арқылы кіру", "Sign in with venue code")) }
    P({ classes(PSS.cardSub) }) {
        Text(
            t(
                "Код выдаёт менеджер при подключении. Он общий для смены — держите его у кассы, а не в переписке.",
                "Кодты қосылу кезінде менеджер береді. Ол ауысымға ортақ — оны хат алмасуда емес, касса қасында сақтаңыз.",
                "The manager gives you this code when you join. It is shared across the shift — keep it at the till, not in chats.",
            ),
        )
    }

    Div({ classes(PSS.form) }) {
        FloatField(label = t("Код заведения", "Мекеме коды", "Venue code"), value = code, maxLength = 32) { code = it.uppercase() }
    }

    store.loginError?.let { Div({ classes(PSS.alert) }) { Text(it) } }

    Div({ classes(PSS.actions) }) {
        Button({
            classes(PSS.btn, PSS.btnPrimary)
            if (store.loading || code.isBlank()) attr("disabled", "")
            onClick { store.login(code) }
        }) {
            Text(if (store.loading) t("Проверяем…", "Тексерілуде…", "Checking…") else t("Войти", "Кіру", "Sign in"))
            if (!store.loading) Icon(Ic.arrowRight(16))
        }
    }

    Div({ classes(PSS.resend) }) {
        Span({ classes(PSS.textLink); onClick { onSms() } }) { Text(t("Войти по почте", "Пошта арқылы кіру", "Sign in by email")) }
    }
}
