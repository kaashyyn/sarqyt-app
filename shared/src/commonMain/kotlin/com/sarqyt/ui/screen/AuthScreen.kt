package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.sarqyt.data.rememberFormDraft
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.icons.SqIcons
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import com.sarqyt.ui.i18n.Lang
import com.sarqyt.ui.i18n.LocalLang
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.theme.*

/**
 * Длина кода входа. Держится синхронно с сервером (AuthService.CODE_LENGTH):
 * четыре цифры перебирались, шесть — уже нет.
 */
private const val CODE_LENGTH = 6

/** Насколько карточка формы наезжает на нижний край зелёного хедера. */
private val CARD_OVERLAP = 30.dp

/**
 * Насколько карточка опущена ниже геометрического центра экрана.
 * Ровно по центру она смотрится высоковато: сверху её подпирает плотный
 * хедер, снизу — только тонкая сноска, и глаз читает это как перекос вверх.
 */
/**
 * Вход по адресу почты и коду из письма.
 *
 * Раньше экран собирал пароль, который никуда не уходил: `onRegister`
 * его не принимал, а вход спрашивал только телефон. Теперь пароля нет —
 * подтверждение идёт кодом через POST /auth/request-code и /auth/verify.
 *
 * Экран не является входной дверью в приложение: витрину, карту и карточки
 * боксов человек смотрит без аккаунта. Сюда он попадает только с действия,
 * которое без аккаунта не выполнить, и [onDismiss] возвращает его ровно туда,
 * откуда он пришёл.
 *
 * @param codeSent сервер принял адрес и ждёт код
 * @param devCode код из ответа, когда сервер поднят с SMS_CODE_IN_RESPONSE=true
 * @param reason подпись «зачем вход» под заголовком; null — вход открыт сам по себе
 * @param onDismiss закрыть вход и продолжить без аккаунта
 * @param title заголовок формы; null — «Вход в Sarqyt» покупательского приложения
 * @param subtitle строка под заголовком; null — про код на почту
 * @param tagline подпись под локапом в шапке
 * @param banner плашка в шапке; null — витринная «до −66%». Кабинету партнёра
 *   она не подходит: скидка — это про покупателя, а не про заведение
 * @param dismissLabel подпись ссылки выхода; null — «Продолжить без аккаунта»
 */
@Composable
fun AuthScreen(
    isLoading: Boolean,
    codeSent: Boolean,
    devCode: String?,
    errorMessage: String?,
    onRequestCode: (email: String) -> Unit,
    onVerify: (email: String, code: String) -> Unit,
    onChangePhone: () -> Unit,
    reason: String? = null,
    onDismiss: (() -> Unit)? = null,
    title: String? = null,
    subtitle: String? = null,
    tagline: String? = null,
    banner: (@Composable () -> Unit)? = null,
    dismissLabel: String? = null,
) {
    val isDark = LocalDarkTheme.current
    val keyboardController = LocalSoftwareKeyboardController.current
    // Фон и карточка — те же, что на витрине: экран входа не должен
    // выглядеть чужим по отношению к остальному приложению.
    val bg = if (isDark) DarkBackground else SlateBackground
    val card = if (isDark) DarkCard else SlateCard
    val onBg = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder
    val inputBg = if (isDark) DarkBackground else SlateBackground
    val circleBg = if (isDark) DarkSurfaceAlt else SlateBackground

    val formDraft = rememberFormDraft("auth.email")
    var email by formDraft.string("email")
    var code by remember { mutableStateOf("") }

    // Адрес считаем годным по той же грубой проверке, что и сервер:
    // строгий разбор по RFC отвергает живые ящики чаще, чем ловит опечатки.
    val emailOk = email.length in 5..200 &&
        email.indexOf('@') > 0 &&
        email.lastIndexOf('.') > email.indexOf('@') + 1 &&
        email.last() != '.' &&
        email.none(Char::isWhitespace)

    // Вернулись к вводу адреса — старый код больше не актуален.
    LaunchedEffect(codeSent) { if (!codeSent) code = "" }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(bg)) {
        // Макет держит сильную вертикальную композицию: бренд находится не
        // под status bar, а в нижней половине высокого зелёного полотна.
        val headerHeight = (maxHeight * 0.46f).coerceIn(370.dp, 430.dp)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            // ── Градиентный хедер с маркетинговыми плашками ──
            // Скруглён снизу и перекрывается карточкой формы — тот же приём,
            // что у эко-карточки на витрине.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(headerHeight)
                    .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
                    .sarqytBrandBackground()
            ) {
                Column(
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(horizontal = 24.dp)
                        .padding(top = 100.dp, bottom = 48.dp)
                ) {
                    // Тот же локап, что и в шапке приложения и на сайте,
                    // вместо набранного вручную «Sarqyt App.».
                    SarqytWordmark(fontSize = 34, subtitle = false, onBrand = true)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        tagline ?: t("Спасай еду · Береги планету", "Тағамды құтқар · Планетаны сақта", "Save food · Save the planet"),
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(30.dp))
                    if (banner != null) banner() else DiscountBanner()
                }

                // Крестик, а не только ссылка внизу: вход открылся поверх
                // витрины, и закрыть его должно быть видно сразу, не пролистывая
                // форму до конца.
                if (onDismiss != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(top = 8.dp, end = 16.dp)
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .clickable {
                                keyboardController?.hide()
                                onDismiss()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            SqIcons.Close,
                            contentDescription = t("Закрыть", "Жабу", "Close"),
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                if (errorMessage != null) {
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Text(
                            errorMessage,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
            }

            // ── Форма в карточке, наезжающей на хедер ──
            Column(
                modifier = Modifier
                    .widthIn(max = 620.dp)
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = 20.dp)
                    .offset(y = -CARD_OVERLAP)
                    .clip(RoundedCornerShape(30.dp))
                    .background(card)
                    .border(1.dp, border, RoundedCornerShape(30.dp))
                    .padding(horizontal = 28.dp, vertical = 34.dp)
            ) {

                if (!codeSent) {
                    // ── Шаг 1: адрес почты ──
                    Text(
                        title ?: t("Вход в Sarqyt", "Sarqyt-қа кіру", "Sign in to Sarqyt"),
                        color = onBg,
                        fontSize = 25.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        subtitle ?: t(
                            "Получите код на почту — пароль не нужен.",
                            "Кодты поштаға алыңыз — құпиясөз қажет емес.",
                            "Get a code by email — no password needed.",
                        ),
                        color = muted,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                    if (reason != null) {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            reason,
                            color = sarqytAccent(),
                            fontSize = 13.5.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(Modifier.height(30.dp))

                    FieldLabel(t("Почта", "Пошта", "Email"), muted)
                    OutlinedTextField(
                        value = email,
                        // Пробелы режем на вводе, а не при отправке: их приносит
                        // автоподстановка, и человек их не видит.
                        onValueChange = { input -> email = input.filterNot(Char::isWhitespace).take(200) },
                        placeholder = {
                            Text(t("Введите e-mail", "E-mail енгізіңіз", "Enter your email"), color = subtle)
                        },
                        leadingIcon = {
                            Icon(
                                SqIcons.MailOutline,
                                contentDescription = null,
                                tint = if (email.isEmpty()) subtle else SarqytGreen,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                keyboardController?.hide()
                                if (!isLoading && emailOk) onRequestCode(email)
                            }
                        ),
                        shape = RoundedCornerShape(16.dp),
                        colors = authFieldColors(inputBg, border, onBg),
                        modifier = Modifier.fillMaxWidth().height(64.dp)
                    )

                    Spacer(Modifier.height(24.dp))

                    BrandButton(
                        text = t("Получить код", "Кодты алу", "Get the code"),
                        enabled = !isLoading && emailOk,
                        isLoading = isLoading,
                        onClick = {
                            keyboardController?.hide()
                            if (emailOk) onRequestCode(email)
                        }
                    )
                } else {
                    // ── Шаг 2: код из письма ──
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(circleBg)
                                .clickable {
                                    keyboardController?.hide()
                                    onChangePhone()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                SqIcons.ArrowBack,
                                contentDescription = t("Изменить адрес", "Мекенжайды өзгерту", "Change address"),
                                tint = muted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(t("Введите код", "Кодты енгізіңіз", "Enter the code"), color = onBg, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                            Text(t("Отправили письмо на $email", "$email мекенжайына хат жібердік", "We sent an email to $email"), color = muted, fontSize = 13.sp)
                        }
                    }

                    Spacer(Modifier.height(24.dp))

                    // Стиль ввода и подсказки — один: подсказка должна стоять
                    // ровно там, где появятся цифры, иначе при первом нажатии
                    // текст прыгает из левого края в центр.
                    val codeTextStyle = LocalTextStyle.current.copy(
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 12.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )

                    OutlinedTextField(
                        value = code,
                        onValueChange = { input ->
                            val digits = input.filter { it.isDigit() }.take(CODE_LENGTH)
                            code = digits
                            // Цифровая клавиатура iPhone не имеет системной
                            // клавиши Return/Done и игнорирует imeAction. После
                            // последней цифры закрываем её сами, чтобы сразу
                            // открыть кнопку входа под полем.
                            if (digits.length == CODE_LENGTH) keyboardController?.hide()
                        },
                        // Не нули: «000000» в пустом поле читается как уже
                        // введённый код — человек жмёт «Войти» и получает
                        // отказ. Шесть точек — это шесть пустых мест.
                        placeholder = {
                            Text(
                                "······",
                                color = subtle,
                                style = codeTextStyle,
                                modifier = Modifier.fillMaxWidth()
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                keyboardController?.hide()
                                if (!isLoading && code.length == CODE_LENGTH) onVerify(email, code)
                            }
                        ),
                        textStyle = codeTextStyle,
                        shape = RoundedCornerShape(16.dp),
                        colors = authFieldColors(inputBg, border, onBg),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Сервер в демонстрационном режиме возвращает код в ответе —
                    // показываем его честно, а не притворяемся, что код доставлен.
                    if (devCode != null) {
                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isDark) SarqytGreenDarker.copy(alpha = 0.4f) else SarqytGreenExtraLight)
                                .padding(12.dp)
                        ) {
                            Text(
                                t(
                                    "Локальный режим: код никуда не отправляется. Ваш код — $devCode",
                                    "Жергілікті режим: код ешқайда жіберілмейді. Сіздің кодыңыз — $devCode",
                                    "Local mode: the code is sent nowhere. Your code is $devCode",
                                ),
                                color = sarqytAccent(),
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp
                            )
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    BrandButton(
                        text = t("Войти", "Кіру", "Sign in"),
                        enabled = !isLoading && code.length == CODE_LENGTH,
                        isLoading = isLoading,
                        onClick = {
                            keyboardController?.hide()
                            if (code.length == CODE_LENGTH) onVerify(email, code)
                        }
                    )

                    Spacer(Modifier.height(8.dp))
                    Text(
                        t("Отправить код повторно", "Кодты қайта жіберу", "Send the code again"),
                        color = sarqytAccent(),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !isLoading) {
                                keyboardController?.hide()
                                onRequestCode(email)
                            }
                            .padding(12.dp)
                    )
                }
            }

            // Просмотр без аккаунта — не запасной выход, а обычный режим:
            // витрина, карта и карточки боксов открыты всем.
            if (onDismiss != null) {
                Text(
                    dismissLabel ?: t("Продолжить без аккаунта", "Аккаунтсыз жалғастыру", "Continue without an account"),
                    color = sarqytAccent(),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier
                        .widthIn(max = 620.dp)
                        .align(Alignment.CenterHorizontally)
                        .fillMaxWidth()
                        .offset(y = -CARD_OVERLAP)
                        .padding(horizontal = 20.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            keyboardController?.hide()
                            onDismiss()
                        }
                        .padding(vertical = 12.dp),
                )
            }

            // Дисклеймер — вне карточки, на фоне экрана: это сноска, а не часть формы.
            LegalNotice(subtle)

            Spacer(Modifier.navigationBarsPadding().height(18.dp))
        }
    }
}

// ── Вспомогательные компоненты ──

/**
 * Главная кнопка экрана: брендовый зелёный градиент, как у акцентных
 * поверхностей витрины. Прототип рисовал её тёмной (slate-900) — в живом
 * приложении такой кнопки нет больше нигде.
 *
 * Выключенная кнопка — тот же градиент с прозрачностью: серая заливка
 * читалась как «сломано», а не как «заполни поле».
 */
@Composable
private fun BrandButton(
    text: String,
    enabled: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit
) {
    // На тёмной карточке полупрозрачный зелёный гаснет сильнее, чем на белой,
    // поэтому выключенное состояние там держим заметнее.
    val alpha = if (enabled) 1f else if (LocalDarkTheme.current) 0.55f else 0.35f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        SarqytGreen.copy(alpha = alpha),
                        SarqytGreenDark.copy(alpha = alpha)
                    )
                )
            )
            .clickable(enabled = enabled && !isLoading, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                color = Color(0xFF04140F),
                strokeWidth = 2.5.dp
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text,
                    // Тот же почти-чёрный, что и на кнопках сайта: белый на
                    // зелёном не проходит по контрасту.
                    color = Color(0xFF04140F).copy(alpha = if (enabled) 1f else 0.75f),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp
                )
                Spacer(Modifier.width(8.dp))
                Icon(
                    SqIcons.ArrowForward,
                    contentDescription = null,
                    tint = Color(0xFF04140F).copy(alpha = if (enabled) 1f else 0.75f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun DiscountBanner() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(24.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(SqIcons.ShoppingBasket, contentDescription = null, tint = SarqytGreenLight, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Text(t("До −66% на еду рядом", "Жақын тағамға −66% дейін", "Up to −66% on food nearby"), color = Color.White.copy(alpha = 0.9f), fontSize = 15.sp, modifier = Modifier.weight(1f))
        Icon(SqIcons.ChevronRight, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
    }
}


@Composable
private fun FieldLabel(text: String, color: Color) {
    Text(
        text.uppercase(),
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

@Composable
private fun authFieldColors(container: Color, border: Color, text: Color) =
    OutlinedTextFieldDefaults.colors(
        focusedContainerColor = container,
        unfocusedContainerColor = container,
        focusedBorderColor = SarqytGreen,
        unfocusedBorderColor = border,
        focusedTextColor = text,
        unfocusedTextColor = text,
        cursorColor = SarqytGreen
    )

/**
 * Сноска про условия и политику.
 *
 * Оба названия — рабочие ссылки на sarqytapp.com, а не просто слова:
 * человек соглашается с документами прямо здесь, и не дать ему их
 * прочитать — то же самое, что подсунуть договор рубашкой вверх.
 * Этого же требуют App Store и Google Play при регистрации аккаунта.
 *
 * Язык ссылки совпадает с языком интерфейса: на сайте у казахских
 * версий свои адреса с суффиксом `-kk`, как в `webApp/.../Legal.kt`.
 */
@Composable
private fun LegalNotice(subtle: Color) {
    val accent = sarqytAccent()
    val kz = LocalLang.current == Lang.KZ
    val terms = SITE_URL + if (kz) "terms-kk" else "terms"
    val privacy = SITE_URL + if (kz) "privacy-kk" else "privacy"

    val linkStyle = TextLinkStyles(
        style = SpanStyle(color = accent, textDecoration = TextDecoration.Underline),
    )
    val termsTitle = t("Условиями использования", "Пайдалану шарттары", "the Terms of Use")
    val privacyTitle = t("Политикой конфиденциальности", "Құпиялық саясатына", "the Privacy Policy")

    val text = buildAnnotatedString {
        append(
            t(
                "Продолжая, вы соглашаетесь с ",
                "Жалғастыра отырып, сіз ",
                "By continuing you agree to ",
            ),
        )
        withLink(LinkAnnotation.Url(terms, linkStyle)) { append(termsTitle) }
        append(t(" и ", " мен ", " and "))
        withLink(LinkAnnotation.Url(privacy, linkStyle)) { append(privacyTitle) }
        append(t("", " келісесіз", ""))
    }

    Text(
        text,
        color = subtle,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
    )
}

/** Сайт с документами. Тот же домен, что и в подвале sarqytapp.com. */
private const val SITE_URL = "https://sarqytapp.com/"
