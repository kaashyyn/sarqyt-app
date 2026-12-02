package com.sarqyt.ui.screen

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.data.rememberFormDraft
import com.sarqyt.platform.openUrl
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.icons.SqUi
import com.sarqyt.ui.theme.Sq
import com.sarqyt.ui.theme.SqBackButton
import com.sarqyt.ui.theme.SqButton
import com.sarqyt.ui.theme.SqIconButton
import com.sarqyt.ui.theme.SqMedium
import com.sarqyt.ui.theme.SqShadowIconButton
import com.sarqyt.ui.theme.SqTextField
import com.sarqyt.ui.theme.SqTopBar
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import sarqyt.shared.generated.resources.Res
import sarqyt.shared.generated.resources.sq_cat_think

/** Длина кода входа — как на сервере (AuthService.CODE_LENGTH). */
private const val CODE_LENGTH = 6

/** Через сколько секунд можно попросить код заново. */
private const val RESEND_SECONDS = 59

/**
 * Вход и регистрация по почте — одним потоком: адрес, затем код из письма.
 *
 * Регистрации как отдельного шага нет: сервер сам заводит аккаунт на
 * незнакомый адрес, а имя спрашивает следующий экран «Личные данные».
 *
 * @param codeSent сервер принял адрес и ждёт код
 * @param devCode код из ответа, если сервер поднят с SMS_CODE_IN_RESPONSE
 * @param onBack вернуться с кода к адресу
 * @param onDismiss закрыть вход и вернуться в приложение
 * @param onApple вход через Apple; null — кнопки нет (Android, веб)
 * @param onGoogle вход через Google; null — кнопки нет
 * @param socialPending какая из кнопок ждёт ответа провайдера
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignInScreen(
    isLoading: Boolean,
    codeSent: Boolean,
    devCode: String?,
    errorMessage: String?,
    onRequestCode: (email: String) -> Unit,
    onVerify: (email: String, code: String) -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
    onApple: (() -> Unit)? = null,
    onGoogle: (() -> Unit)? = null,
    socialPending: SocialPending = SocialPending.NONE,
) {
    val draft = rememberFormDraft("auth.email")
    var email by draft.string("email")
    var code by remember { mutableStateOf("") }
    var lastVerified by remember { mutableStateOf<String?>(null) }
    var refocus by remember { mutableStateOf(0) }
    // Код не подошёл — очищаем поле и снова открываем клавиатуру, как в
    // банковских приложениях. Раньше неверный код оставался в клетках,
    // клавиатура была спрятана, и стереть его не получалось.
    LaunchedEffect(errorMessage) {
        if (errorMessage != null && codeSent && code.length == CODE_LENGTH) {
            code = ""
            lastVerified = null
            refocus++
        }
    }
    var showHelp by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current

    val emailOk = email.length in 5..200 &&
        email.indexOf('@') > 0 &&
        email.lastIndexOf('.') > email.indexOf('@') + 1 &&
        email.last() != '.' &&
        email.none(Char::isWhitespace)

    LaunchedEffect(codeSent) { if (!codeSent) code = "" }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.White)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        if (!codeSent) {
            SqTopBar(
                title = t("Вход и регистрация", "Кіру және тіркелу", "Sign in or sign up"),
                navIcon = SqUi.Close,
                onNav = onDismiss,
                navDescription = t("Закрыть", "Жабу", "Close"),
            )
        } else {
            Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 20.dp)) {
                SqShadowIconButton(
                    SqUi.ChevronUp, t("Назад", "Артқа", "Back"), onBack,
                    rotation = -90f, modifier = Modifier.align(Alignment.CenterStart),
                )
                Text(
                    t("Подтверждение почты", "Поштаны растау", "Confirm your email"),
                    color = Color.Black, fontSize = 20.sp, fontWeight = SqMedium,
                    modifier = Modifier.align(Alignment.Center),
                )
                SqShadowIconButton(
                    SqUi.Question, t("Помощь", "Көмек", "Help"), { showHelp = true },
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
            }
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 40.dp),
        ) {
            if (!codeSent) {
                EmailStep(
                    // С кнопками Apple и Google клавиатуру сразу не открываем:
                    // она закрывала бы половину вариантов входа.
                    autofocus = onApple == null && onGoogle == null,
                    email = email,
                    onEmail = { email = it.trim() },
                    onSubmit = { if (emailOk && !isLoading) { keyboard?.hide(); onRequestCode(email) } },
                )
            } else {
                CodeStep(
                    email = email,
                    code = code,
                    devCode = devCode,
                    refocus = refocus,
                    onCode = { value ->
                        code = value
                        // Один и тот же код — на проверку один раз: повторная
                        // отправка гасит его на сервере, и вторая попытка
                        // приходит с «код уже использован».
                        if (value.length == CODE_LENGTH && !isLoading && value != lastVerified) {
                            lastVerified = value
                            keyboard?.hide()
                            onVerify(email, value)
                        }
                    },
                    onResend = {
                        lastVerified = null
                        onRequestCode(email)
                    },
                )
            }
            if (errorMessage != null) {
                Spacer(Modifier.height(16.dp))
                Text(errorMessage, color = Sq.Red, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }

        val canContinue = if (!codeSent) emailOk else code.length == CODE_LENGTH
        if (!codeSent) {
            LegalConsent(
                textColor = Sq.Muted,
                linkColor = Sq.GreenText,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
            )
        }
        SqButton(
            text = t("Продолжить", "Жалғастыру", "Continue"),
            onClick = {
                keyboard?.hide()
                if (!codeSent) onRequestCode(email) else onVerify(email, code)
            },
            enabled = canContinue,
            loading = isLoading,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        )
        // Apple и Google — внизу, под основной кнопкой: сверху экран
        // остаётся за почтой, а быстрый вход лежит под большим пальцем.
        if (!codeSent) {
            SocialSignInButtons(
                onApple = onApple?.let { action -> { keyboard?.hide(); action() } },
                onGoogle = onGoogle?.let { action -> { keyboard?.hide(); action() } },
                pending = socialPending,
                enabled = !isLoading,
                modifier = Modifier.padding(horizontal = 8.dp).padding(bottom = 8.dp),
            )
        }
    }

    if (showHelp) {
        ModalBottomSheet(
            onDismissRequest = { showHelp = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = Sq.SheetShape,
            containerColor = Color.White,
            dragHandle = null,
        ) {
            SignInHelp(onClose = { showHelp = false })
        }
    }
}

@Composable
private fun EmailStep(autofocus: Boolean, email: String, onEmail: (String) -> Unit, onSubmit: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (autofocus) runCatching { focus.requestFocus() } }
    Text(t("Вход по почте", "Пошта арқылы кіру", "Sign in with email"), color = Color.Black, fontSize = 20.sp, fontWeight = SqMedium)
    Spacer(Modifier.height(10.dp))
    Text(
        t(
            "Укажите электронную почту — мы отправим на неё код для входа",
            "Электрондық поштаңызды көрсетіңіз — оған кіру кодын жібереміз",
            "Enter your email — we will send you a sign-in code",
        ),
        color = Sq.Muted, fontSize = 14.sp, lineHeight = 20.sp,
    )
    Spacer(Modifier.height(16.dp))
    SqTextField(
        value = email,
        onValueChange = onEmail,
        placeholder = t("Электронная почта", "Электрондық пошта", "Email"),
        keyboardType = KeyboardType.Email,
        imeAction = ImeAction.Done,
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        modifier = Modifier.focusRequester(focus),
    )
}

@Composable
private fun CodeStep(email: String, code: String, devCode: String?, refocus: Int, onCode: (String) -> Unit, onResend: () -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Клавиатура — при открытии шага и каждый раз, когда код не подошёл и
    // поле очистилось: человек сразу вводит заново, ничего не стирая.
    LaunchedEffect(refocus) {
        runCatching { focus.requestFocus() }
        keyboard?.show()
    }
    var secondsLeft by remember { mutableIntStateOf(RESEND_SECONDS) }
    var resendRound by remember { mutableIntStateOf(0) }
    LaunchedEffect(resendRound) {
        secondsLeft = RESEND_SECONDS
        while (secondsLeft > 0) {
            delay(1_000)
            secondsLeft--
        }
    }

    Text(t("Введите код", "Кодты енгізіңіз", "Enter the code"), color = Color.Black, fontSize = 20.sp, fontWeight = SqMedium)
    Spacer(Modifier.height(10.dp))
    Text(
        buildAnnotatedString {
            append(t("Мы отправили 6-значный код подтверждения\nна ", "6 таңбалы растау кодын\nмына мекенжайға жібердік: ", "We sent a 6-digit confirmation code\nto "))
            withStyle(SpanStyle(color = Sq.Ink)) { append(email) }
        },
        color = Sq.Muted, fontSize = 14.sp, lineHeight = 20.sp,
    )
    Spacer(Modifier.height(16.dp))
    // Одно скрытое поле принимает все цифры, а шесть клеток только
    // показывают их: так работают вставка из буфера и подсказка кода
    // из письма на клавиатуре, чего шесть отдельных полей не дают.
    //
    // Курсор поля не виден, поэтому держим его всегда в конце. Иначе касание
    // по клеткам ставило курсор в начало или середину невидимого текста,
    // и «стереть» убирало не последнюю цифру, а ту, что перед курсором,
    // или не убирало ничего.
    BasicTextField(
        value = TextFieldValue(code, selection = TextRange(code.length)),
        // Поле зовёт onValueChange и когда меняется только курсор: такой
        // вызов дальше не передаём, иначе готовый код уходил на проверку
        // второй раз и сервер отвечал «код уже использован».
        onValueChange = { value ->
            val digits = value.text.filter(Char::isDigit).take(CODE_LENGTH)
            if (digits != code) onCode(digits)
        },
        // Number, а не NumberPassword: «парольное» поле iOS делает защищённым,
        // а для таких клавиатура не подсказывает код из письма. Подсказку
        // включает oneTimeCodeImeOptions (textContentType = .oneTimeCode).
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done,
            platformImeOptions = com.sarqyt.platform.oneTimeCodeImeOptions(),
        ),
        textStyle = TextStyle(color = Color.Transparent),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.Transparent),
        modifier = Modifier.focusRequester(focus).fillMaxWidth(),
        decorationBox = { inner ->
            Box {
                // Касание по клеткам всегда возвращает клавиатуру — после
                // шестой цифры она прячется, и без этого стереть ошибку
                // было нечем.
                Row(
                    Modifier.fillMaxWidth().clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        runCatching { focus.requestFocus() }
                        keyboard?.show()
                    },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    repeat(CODE_LENGTH) { index ->
                        val digit = code.getOrNull(index)?.toString().orEmpty()
                        val current = index == code.length
                        Box(
                            Modifier
                                .weight(1f)
                                .widthIn(max = 56.dp)
                                .aspectRatio(1f)
                                .background(Sq.Field, Sq.Shape)
                                .border(1.dp, if (current) Sq.Green.copy(alpha = 0.4f) else Color.Transparent, Sq.Shape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (digit.isEmpty() && current) "|" else digit,
                                color = if (digit.isEmpty()) Sq.Green else Sq.Ink,
                                fontSize = 20.sp,
                                fontWeight = SqMedium,
                            )
                        }
                    }
                }
                Box(Modifier.size(1.dp)) { inner() }
            }
        },
    )
    if (devCode != null) {
        Spacer(Modifier.height(8.dp))
        Text(t("Код для проверки: $devCode", "Тексеру коды: $devCode", "Test code: $devCode"), color = Sq.Muted, fontSize = 12.sp)
    }
    Spacer(Modifier.height(36.dp))
    Text(t("Не получили код ?", "Код келмеді ме?", "Didn't get the code?"), color = Sq.Muted, fontSize = 14.sp)
    Spacer(Modifier.height(10.dp))
    if (secondsLeft > 0) {
        Text(
            t("Отправить повторно через ", "Қайта жіберу: ", "Resend in ") + "00:${secondsLeft.toString().padStart(2, '0')}",
            color = Sq.Green, fontSize = 14.sp, fontWeight = SqMedium,
        )
    } else {
        Text(
            t("Отправить код повторно", "Кодты қайта жіберу", "Resend the code"),
            color = Sq.Green, fontSize = 14.sp, fontWeight = SqMedium,
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                onResend()
                resendRound++
            },
        )
    }
}

/**
 * «Не можете зайти?» — шторка с котом. Чат поддержки в приложении живёт
 * за входом, поэтому отсюда пишем на почту поддержки.
 */
@Composable
private fun SignInHelp(onClose: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SqTopBar(
            title = t("Тех. поддержка", "Техникалық қолдау", "Support"),
            navIcon = SqUi.Close,
            onNav = onClose,
            navDescription = t("Закрыть", "Жабу", "Close"),
        )
        Image(
            painterResource(Res.drawable.sq_cat_think),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.padding(top = 8.dp).size(120.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(t("Не можете зайти ? :(", "Кіре алмай жатырсыз ба? :(", "Can't sign in? :("), color = Sq.Ink, fontSize = 18.sp, fontWeight = SqMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            t(
                "Напишите нам — поможем решить проблему с входом или регистрацией в Sarqyt.",
                "Бізге жазыңыз — Sarqyt-қа кіру немесе тіркелу мәселесін шешуге көмектесеміз.",
                "Write to us — we will help with signing in or signing up to Sarqyt.",
            ),
            color = Sq.Muted, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp),
        )
        Spacer(Modifier.height(20.dp))
        SqButton(
            text = t("Обратиться в поддержку", "Қолдауға жүгіну", "Contact support"),
            onClick = { openUrl("mailto:support@sarqytapp.com?subject=Sarqyt%20sign-in") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
        )
    }
}
