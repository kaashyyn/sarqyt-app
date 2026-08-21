package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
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
private val CARD_OVERLAP = 24.dp

/**
 * Насколько карточка опущена ниже геометрического центра экрана.
 * Ровно по центру она смотрится высоковато: сверху её подпирает плотный
 * хедер, снизу — только тонкая сноска, и глаз читает это как перекос вверх.
 */
private val CARD_DROP = 30.dp

/**
 * Вход по адресу почты и коду из письма.
 *
 * Раньше экран собирал пароль, который никуда не уходил: `onRegister`
 * его не принимал, а вход спрашивал только телефон. Теперь пароля нет —
 * подтверждение идёт кодом через POST /auth/request-code и /auth/verify.
 *
 * @param codeSent сервер принял адрес и ждёт код
 * @param devCode код из ответа, когда сервер поднят с SMS_CODE_IN_RESPONSE=true
 */
@Composable
fun AuthScreen(
    isLoading: Boolean,
    codeSent: Boolean,
    devCode: String?,
    onRequestCode: (email: String) -> Unit,
    onVerify: (email: String, code: String) -> Unit,
    onChangePhone: () -> Unit
) {
    val isDark = LocalDarkTheme.current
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

    var email by remember { mutableStateOf("") }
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

    // Карточка формы стоит по центру экрана, а не липнет к верху: хедер
    // растягивается ровно настолько, чтобы воздуха над карточкой стало
    // столько же, сколько под ней. Высоту карточки узнаём после замера —
    // на шаге с кодом она другая, и центр пересчитывается сам.
    var cardHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(bg)) {
        val headerMin = ((maxHeight - cardHeight) / 2 + CARD_OVERLAP + CARD_DROP).coerceAtLeast(0.dp)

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
                    .heightIn(min = headerMin)
                    .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(SarqytGreen, SarqytGreenDarker),
                            start = Offset(0f, 0f),
                            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
                        )
                    )
            ) {
                Icon(
                    SqIcons.Eco,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.08f),
                    modifier = Modifier
                        .size(160.dp)
                        .align(Alignment.TopEnd)
                        .offset(x = 40.dp, y = 8.dp)
                )
                Column(
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(horizontal = 24.dp)
                        .padding(top = 36.dp, bottom = 44.dp)
                ) {
                    // Тот же локап, что и в шапке приложения и на сайте,
                    // вместо набранного вручную «Sarqyt App.».
                    SarqytWordmark(fontSize = 32, subtitle = false, onBrand = true)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        t("Спасай еду · Береги планету", "Тағамды құтқар · Планетаны сақта", "Save food · Save the planet"),
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(24.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DiscountChip(SqIcons.BakeryDining, t("Выпечка", "Наубайхана", "Bakery"), "−70%", Modifier.weight(1f))
                        DiscountChip(SqIcons.LunchDining, t("Фастфуд", "Фастфуд", "Fast food"), "−68%", Modifier.weight(1f))
                        DiscountChip(SqIcons.Restaurant, t("Кафе", "Кафе", "Cafés"), "−65%", Modifier.weight(1f))
                    }
                }
            }

            // ── Форма в карточке, наезжающей на хедер ──
            Column(
                modifier = Modifier
                    .onSizeChanged { cardHeight = with(density) { it.height.toDp() } }
                    .padding(horizontal = 20.dp)
                    .offset(y = -CARD_OVERLAP)
                    .clip(RoundedCornerShape(24.dp))
                    .background(card)
                    .border(1.dp, border, RoundedCornerShape(24.dp))
                    .padding(horizontal = 20.dp, vertical = 24.dp)
            ) {

                if (!codeSent) {
                    // ── Шаг 1: адрес почты ──
                    Text(
                        t("Вход и регистрация", "Кіру және тіркелу", "Sign in or sign up"),
                        color = onBg,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        t(
                            "Отправим код на почту. Отдельный пароль придумывать не нужно.",
                            "Кодты поштаға жібереміз. Бөлек құпиясөз ойлап табудың қажеті жоқ.",
                            "We will email you a code. No password to invent.",
                        ),
                        color = muted,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    Spacer(Modifier.height(24.dp))

                    FieldLabel(t("Почта", "Пошта", "Email"), muted)
                    OutlinedTextField(
                        value = email,
                        // Пробелы режем на вводе, а не при отправке: их приносит
                        // автоподстановка, и человек их не видит.
                        onValueChange = { input -> email = input.filterNot(Char::isWhitespace).take(200) },
                        placeholder = { Text("you@example.com", color = subtle) },
                        leadingIcon = {
                            Icon(
                                SqIcons.MailOutline,
                                contentDescription = null,
                                tint = if (email.isEmpty()) subtle else SarqytGreen,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        shape = RoundedCornerShape(16.dp),
                        colors = authFieldColors(inputBg, border, onBg),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(20.dp))

                    BrandButton(
                        text = t("Получить код", "Кодты алу", "Get the code"),
                        enabled = !isLoading && emailOk,
                        isLoading = isLoading,
                        onClick = { if (emailOk) onRequestCode(email) }
                    )
                } else {
                    // ── Шаг 2: код из письма ──
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(circleBg)
                                .clickable(onClick = onChangePhone),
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
                        onValueChange = { input -> code = input.filter { it.isDigit() }.take(CODE_LENGTH) },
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
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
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
                        onClick = { if (code.length == CODE_LENGTH) onVerify(email, code) }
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
                            .clickable(enabled = !isLoading) { onRequestCode(email) }
                            .padding(12.dp)
                    )
                }
            }

            // Дисклеймер — вне карточки, на фоне экрана: это сноска, а не часть формы.
            LegalNotice(subtle)

            Spacer(Modifier.navigationBarsPadding().height(24.dp))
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
            .height(56.dp)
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
private fun DiscountChip(icon: ImageVector, label: String, discount: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.15f))
            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = SarqytGreenLight, modifier = Modifier.size(22.dp))
        Column {
            Text(label, color = SarqytGreenLight, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text(discount, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black)
        }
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
