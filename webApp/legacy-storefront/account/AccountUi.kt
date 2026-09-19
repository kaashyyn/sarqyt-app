package com.sarqyt.web.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.model.City
import com.sarqyt.model.OrderStatus
import com.sarqyt.model.Gender
import com.sarqyt.web.Ic
import com.sarqyt.web.Icon
import com.sarqyt.web.S
import com.sarqyt.web.oneDecimal
import com.sarqyt.web.tenge
import com.sarqyt.web.legalPage
import com.sarqyt.web.i18n.Lang
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Img
import com.sarqyt.web.i18n.L
import com.sarqyt.web.i18n.t
import com.sarqyt.web.ui.CodeField
import com.sarqyt.web.ui.FS
import com.sarqyt.web.ui.FloatField
import com.sarqyt.web.ui.EmailField
import com.sarqyt.web.ui.looksLikeEmail
import com.sarqyt.web.ui.formatPhone
import kotlinx.browser.document
import kotlinx.coroutines.delay
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import org.w3c.dom.events.Event
import org.w3c.dom.events.KeyboardEvent

/**
 * Аккаунт покупателя на витрине: кнопка в шапке, вход по коду из письма и заказы.
 *
 * Вход сделан диалогом, а не отдельной страницей: человек приходит на
 * витрину смотреть боксы, и уводить его с прокрученного списка на
 * /login значит терять то, что он уже нашёл.
 */

// ── Кнопка в шапке ───────────────────────────────────────────

/**
 * Кнопка входа и меню профиля. Живёт в шапке — и только она.
 *
 * Диалоги отсюда не рисуются намеренно: у шапки есть backdrop-filter,
 * а он делает её точкой отсчёта для `position: fixed`. Оверлей,
 * отрисованный внутри, растягивался не на экран, а на шапку, и окно
 * входа centrировалось по её высоте — половина уезжала за верхний край.
 * Диалоги рисует [AccountDialogs] на верхнем уровне страницы.
 */
@Composable
fun AccountControl(store: AccountStore, onOrders: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }

    // Клик мимо меню и Escape закрывают его — как у выпадашки города.
    DisposableEffect(Unit) {
        val close: (Event) -> Unit = { menuOpen = false }
        document.addEventListener("click", close)
        onDispose { document.removeEventListener("click", close) }
    }

    Div({
        classes(ACS.wrap)
        onClick { it.stopPropagation() }
    }) {
        val profile = store.user
        if (profile == null) {
            Button({
                classes(S.pill)
                attr("aria-label", t("Войти в аккаунт", "Аккаунтқа кіру", "Sign in"))
                onClick { store.openLogin() }
            }) {
                Icon(Ic.person(16))
                Span({ classes(S.hideMd) }) { Text(t("Войти", "Кіру", "Sign in")) }
            }
        } else {
            Button({
                classes(ACS.avatar)
                attr("aria-label", t("Аккаунт", "Аккаунт", "Account"))
                attr("aria-expanded", menuOpen.toString())
                onClick { menuOpen = !menuOpen }
            }) {
                val avatar = when (profile.gender) {
                    Gender.FEMALE -> "/sarqyt_avatar_female.png"
                    Gender.MALE -> "/sarqyt_avatar_male.png"
                    else -> ""
                }
                if (avatar.isBlank()) Text(profile.displayName.take(1).uppercase())
                else Img(src = avatar, attrs = { attr("alt", "") })
            }

            if (menuOpen) {
                Div({ classes(ACS.menu) }) {
                    Div({ classes(ACS.menuHead) }) {
                        Div({ classes(ACS.menuName) }) { Text(profile.displayName) }
                        // Под именем — то, чем человек входил. Телефон
                        // необязателен и у части аккаунтов пустой, поэтому
                        // показываем его только если он есть; номер сервер
                        // хранит сплошняком, а таким его никто не видел.
                        Div({ classes(ACS.menuPhone) }) {
                            Text(
                                profile.email.ifBlank {
                                    "+7 " + formatPhone(profile.phone.removePrefix("+7"))
                                },
                            )
                        }

                        if (store.savedMoney > 0) {
                            Div({ classes(ACS.savings) }) {
                                Span({ classes(ACS.savingsNum) }) { Text(store.savedMoney.tenge()) }
                                Text(
                                    t(
                                        " сэкономлено и ${store.savedCo2.toDouble().oneDecimal()} кг CO₂ не улетело в воздух",
                                        " үнемделді және ${store.savedCo2.toDouble().oneDecimal()} кг CO₂ ауаға шықпады",
                                        " saved and ${store.savedCo2.toDouble().oneDecimal()} kg of CO₂ kept out of the air",
                                    ),
                                )
                            }
                        }
                    }

                    Button({
                        classes(ACS.item)
                        onClick { menuOpen = false; onOrders() }
                    }) {
                        Icon(Ic.bag(17))
                        Text(t("Мои заказы", "Менің тапсырыстарым", "My orders"))
                        val active = store.orders.count { it.status == OrderStatus.ACTIVE }
                        if (active > 0) Span({ classes(ACS.itemCount) }) { Text(active.toString()) }
                    }

                    Button({
                        classes(ACS.item)
                        onClick { menuOpen = false; store.logout() }
                    }) {
                        Icon(Ic.exit(17))
                        Text(t("Выйти", "Шығу", "Sign out"))
                    }

                    Button({
                        classes(ACS.item, ACS.itemDanger)
                        onClick { menuOpen = false; store.deleteOpen = true }
                    }) {
                        Icon(Ic.trash(17))
                        Text(t("Удалить аккаунт", "Аккаунтты жою", "Delete account"))
                    }
                }
            }
        }
    }

}

/**
 * Диалоги аккаунта. Рисуются в самом конце страницы, вне шапки и вне
 * любых блоков с фильтрами и трансформациями — иначе `position: fixed`
 * перестаёт означать «на весь экран».
 */
@Composable
fun AccountDialogs(store: AccountStore, city: String) {
    store.step?.let { AuthDialog(store, city) }
    if (store.deleteOpen) DeleteDialog(store) { store.deleteOpen = false }
    AccountToast(store)
}

// ── Вход ─────────────────────────────────────────────────────

@Composable
private fun AuthDialog(store: AccountStore, city: String) {
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var seconds by remember { mutableStateOf(0) }

    LaunchedEffect(store.codeSentTo, store.step) {
        if (store.step != AuthStep.CODE) return@LaunchedEffect
        seconds = 60
        while (seconds > 0) {
            delay(1000)
            seconds -= 1
        }
    }

    Sheet(onClose = { store.closeLogin() }) {
        when (store.step) {
            AuthStep.EMAIL -> {
                SheetHead(
                    t("Вход в Sarqyt App", "Sarqyt App-қа кіру", "Sign in to Sarqyt App"),
                    t(
                        "Введите почту — пришлём код письмом. Пароль придумывать не нужно.",
                        "Поштаңызды енгізіңіз — кодты хатпен жібереміз. Құпиясөз ойлап табудың қажеті жоқ.",
                        "Enter your email — we’ll send you a code. No password to invent.",
                    ),
                ) {
                    store.closeLogin()
                }
                Div({ classes(ACS.form) }) {
                    EmailField(email) { email = it }
                }
                Err(store)
                Button({
                    classes(ACS.btn)
                    if (store.loading || !looksLikeEmail(email)) attr("disabled", "")
                    onClick { store.requestCode(email) }
                }) {
                    Text(
                        if (store.loading) {
                            t("Отправляем…", "Жіберілуде…", "Sending…")
                        } else {
                            t("Получить код", "Кодты алу", "Get the code")
                        },
                    )
                }

                // Текст ссылался на условия и на обработку номера, но открыть
                // их было негде. Согласие, которого нельзя прочитать, согласием
                // не является, поэтому оба документа стоят здесь ссылками.
                P({ classes(ACS.legal) }) {
                    val terms = legalPage("terms")
                    val privacy = legalPage("privacy")
                    when (L.current) {
                        Lang.RU -> {
                            Text("Продолжая, вы соглашаетесь с ")
                            A(terms, { classes(ACS.legalLink) }) { Text("условиями использования") }
                            Text(" и ")
                            A(privacy, { classes(ACS.legalLink) }) { Text("политикой конфиденциальности") }
                            Text(".")
                        }
                        Lang.KZ -> {
                            Text("Жалғастыра отырып, сіз ")
                            A(terms, { classes(ACS.legalLink) }) { Text("пайдалану шарттарымен") }
                            Text(" және ")
                            A(privacy, { classes(ACS.legalLink) }) { Text("құпиялылық саясатымен") }
                            Text(" келісесіз.")
                        }
                        Lang.EN -> {
                            Text("By continuing you agree to the ")
                            A(terms, { classes(ACS.legalLink) }) { Text("terms of use") }
                            Text(" and the ")
                            A(privacy, { classes(ACS.legalLink) }) { Text("privacy policy") }
                            Text(".")
                        }
                    }
                }
            }

            AuthStep.CODE -> {
                SheetHead(
                    t("Код из письма", "Хаттағы код", "Code from the email"),
                    t(
                        "Отправили шесть цифр на ${store.codeSentTo}. Если письма нет — проверьте «Спам».",
                        "${store.codeSentTo} мекенжайына алты сан жібердік. Хат жоқ болса — «Спам» бумасын тексеріңіз.",
                        "We sent six digits to ${store.codeSentTo}. No email? Check your spam folder.",
                    ),
                ) {
                    store.closeLogin()
                }
                Div({ classes(ACS.form) }) {
                    CodeField(code, onInput = { code = it }) { store.verify(code) }
                }
                store.devCode?.let {
                    Div({ classes(FS.hint); style { property("margin-top", "12px") } }) {
                        Text(t("Сервер в режиме разработки, код: $it", "Сервер әзірлеу режимінде, коды: $it", "Server in dev mode, code: $it"))
                    }
                }
                Err(store)
                Button({
                    classes(ACS.btn)
                    if (store.loading || code.length < 6) attr("disabled", "")
                    onClick { store.verify(code) }
                }) {
                    Text(
                        if (store.loading) t("Проверяем…", "Тексерілуде…", "Checking…") else t("Войти", "Кіру", "Sign in"),
                    )
                }

                Div({ classes(ACS.note) }) {
                    if (seconds > 0) {
                        Text(t("Новый код можно запросить через $seconds с", "Жаңа кодты $seconds сек кейін сұрауға болады", "You can request a new code in $seconds s"))
                    } else {
                        Span({
                            classes(ACS.textLink)
                            onClick { code = ""; store.requestCode(store.codeSentTo) }
                        }) { Text(t("Отправить код ещё раз", "Кодты қайта жіберу", "Send the code again")) }
                    }
                }
                Div({ classes(ACS.note) }) {
                    Span({
                        classes(ACS.textLink)
                        onClick { code = ""; store.backToEmail() }
                    }) { Text(t("Другая почта", "Басқа пошта", "Another email")) }
                }
            }

            AuthStep.NAME -> {
                // Диалог не закрывается крестиком: человек уже вошёл,
                // и пустое имя — это просто «Гость» в заказе, а не потеря.
                SheetHead(
                    t("Как вас зовут?", "Атыңыз кім?", "What’s your name?"),
                    t(
                        "Имя увидит кассир рядом с кодом выдачи — так проще найти ваш бокс.",
                        "Атыңызды кассир код қасынан көреді — боксыңызды табу оңай болады.",
                        "The cashier sees your name next to the pickup code — it makes finding your box easier.",
                    ),
                ) {
                    store.closeLogin()
                }
                Div({ classes(ACS.form) }) {
                    FloatField(label = t("Имя", "Аты", "Name"), value = name, maxLength = 40) { name = it }
                }
                Err(store)
                Button({
                    classes(ACS.btn)
                    if (store.loading || name.trim().length < 2) attr("disabled", "")
                    onClick { store.completeOnboarding(name, city.ifBlank { City.DEFAULT.id }) }
                }) {
                    Text(
                        if (store.loading) t("Сохраняем…", "Сақталуда…", "Saving…") else t("Готово", "Дайын", "Done"),
                    )
                }

                Button({
                    classes(ACS.btn, ACS.btnQuiet)
                    onClick { store.closeLogin() }
                }) { Text(t("Позже", "Кейінірек", "Later")) }
            }

            null -> Unit
        }
    }
}

// ── Удаление аккаунта ────────────────────────────────────────

@Composable
private fun DeleteDialog(store: AccountStore, onClose: () -> Unit) {
    Sheet(onClose = onClose) {
        SheetHead(
            t("Удалить аккаунт?", "Аккаунтты жою керек пе?", "Delete your account?"),
            t(
                "Профиль и история заказов будут стёрты, вернуть их будет нельзя. " +
                    "Уже оплаченные боксы останутся у заведения — их можно забрать по коду.",
                "Профиль мен тапсырыстар тарихы өшіріледі, қайтару мүмкін болмайды. " +
                    "Төленген бокстар мекемеде қалады — оларды код бойынша алуға болады.",
                "Your profile and order history will be erased for good. " +
                    "Boxes you have already paid for stay with the venue — you can still collect them by code.",
            ),
            onClose,
        )
        Button({
            classes(ACS.btn)
            style { property("background", "linear-gradient(120deg,#DC2626,#EF4444)"); property("color", "#fff") }
            onClick { store.deleteAccount(); onClose() }
        }) { Text(t("Удалить навсегда", "Біржола жою", "Delete permanently")) }

        Button({
            classes(ACS.btn, ACS.btnQuiet)
            onClick { onClose() }
        }) { Text(t("Оставить", "Қалдыру", "Keep it")) }
    }
}

// ── Общие части диалога ──────────────────────────────────────

@Composable
private fun Sheet(
    wide: Boolean = false,
    onClose: () -> Unit,
    content: @Composable () -> Unit,
) {
    // Escape закрывает — это первое, что пробует человек, которому диалог
    // помешал.
    DisposableEffect(Unit) {
        val onKey: (Event) -> Unit = { e ->
            if ((e as? KeyboardEvent)?.key == "Escape") onClose()
        }
        document.addEventListener("keydown", onKey)
        onDispose { document.removeEventListener("keydown", onKey) }
    }

    Div({
        classes(ACS.overlay)
        attr("role", "dialog")
        attr("aria-modal", "true")
        onClick { onClose() }
    }) {
        Div({
            if (wide) classes(ACS.sheet, ACS.sheetWide) else classes(ACS.sheet)
            // Клик внутри карточки не должен закрывать диалог.
            onClick { it.stopPropagation() }
        }) { content() }
    }
}

@Composable
private fun SheetHead(title: String, sub: String, onClose: () -> Unit) {
    Div({ classes(ACS.sheetHead) }) {
        Div {
            H2({ classes(ACS.title) }) { Text(title) }
            P({ classes(ACS.sub) }) { Text(sub) }
        }
        Button({
            classes(ACS.close)
            attr("aria-label", t("Закрыть", "Жабу", "Close"))
            onClick { onClose() }
        }) { Icon(Ic.close(16)) }
    }
}

@Composable
private fun Err(store: AccountStore) {
    store.error?.let { Div({ classes(ACS.alert) }) { Text(it) } }
}

@Composable
private fun AccountToast(store: AccountStore) {
    store.toast?.let { message ->
        Div({ classes(ACS.toast) }) { Text(message) }
        LaunchedEffect(message) {
            delay(3000)
            if (store.toast == message) store.toast = null
        }
    }
}
