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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.BakeryDining
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LunchDining
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.theme.*

/**
 * Длина кода входа. Держится синхронно с сервером (AuthService.CODE_LENGTH):
 * четыре цифры перебирались, шесть — уже нет.
 */
private const val CODE_LENGTH = 6

/**
 * Вход по номеру телефона и коду из SMS.
 *
 * Раньше экран собирал пароль, который никуда не уходил: `onRegister`
 * его не принимал, а вход спрашивал только телефон. Теперь пароля нет —
 * подтверждение идёт кодом через POST /auth/request-code и /auth/verify.
 *
 * @param codeSent сервер принял номер и ждёт код
 * @param devCode код из ответа, когда сервер поднят с SMS_SIMULATED=true
 */
@Composable
fun AuthScreen(
    isLoading: Boolean,
    codeSent: Boolean,
    devCode: String?,
    onRequestCode: (phone: String) -> Unit,
    onVerify: (phone: String, code: String) -> Unit,
    onChangePhone: () -> Unit
) {
    val isDark = LocalDarkTheme.current
    val bg = if (isDark) DarkBackground else SlateCard
    val onBg = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder
    val inputBg = if (isDark) DarkBackground else SlateBackground
    val tabTrackBg = if (isDark) DarkCard else Color(0xFFF1F5F9)
    val tabActiveBg = if (isDark) DarkBorder else SlateCard
    // Тёмная кнопка из прототипа (slate-900); в тёмной теме — брендовый зелёный
    val ctaBg = if (isDark) SarqytGreen else Color(0xFF0F172A)

    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    // Вернулись к вводу номера — старый код больше не актуален.
    LaunchedEffect(codeSent) { if (!codeSent) code = "" }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .verticalScroll(rememberScrollState())
    ) {
        // ── Градиентный хедер с маркетинговыми плашками ──
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(listOf(SarqytGreen, SarqytGreenDarker))
                )
                .statusBarsPadding()
                .padding(horizontal = 32.dp)
                .padding(top = 40.dp, bottom = 40.dp)
        ) {
            Text(
                "Sarqyt App.",
                fontWeight = FontWeight.Black,
                fontSize = 36.sp,
                color = Color.White
            )
            Text(
                "Спасай еду · Береги планету",
                color = SarqytGreenLight,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DiscountChip(Icons.Default.BakeryDining, "Выпечка", "−70%", Modifier.weight(1f))
                DiscountChip(Icons.Default.LunchDining, "Фастфуд", "−68%", Modifier.weight(1f))
                DiscountChip(Icons.Default.Restaurant, "Кафе", "−65%", Modifier.weight(1f))
            }
        }

        // ── Форма ──
        Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp)) {

            if (!codeSent) {
                // ── Шаг 1: номер телефона ──
                Text(
                    "Вход и регистрация",
                    color = onBg,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Отправим код в SMS. Отдельный пароль придумывать не нужно.",
                    color = muted,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
                Spacer(Modifier.height(24.dp))

                // Код страны — плашкой, а не флагом-эмодзи: флаг рисуется
                // системным шрифтом и на части устройств вырождается в буквы.
                FieldLabel("Номер телефона", muted)
                OutlinedTextField(
                    value = phone,
                    onValueChange = { input -> phone = input.filter { it.isDigit() }.take(10) },
                    placeholder = { Text("700 000 00 00", color = subtle) },
                    leadingIcon = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (isDark) DarkBorder else SlateBorder)
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    "KZ",
                                    color = muted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.5.sp
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text("+7", fontWeight = FontWeight.Bold, color = onBg, fontSize = 14.sp)
                            Spacer(Modifier.width(10.dp))
                            Box(Modifier.width(1.dp).height(24.dp).background(border))
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    visualTransformation = PhoneVisualTransformation,
                    shape = RoundedCornerShape(16.dp),
                    colors = authFieldColors(inputBg, border, onBg),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(24.dp))

                Button(
                    onClick = { if (phone.length == 10) onRequestCode("+7$phone") },
                    enabled = !isLoading && phone.length == 10,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ctaBg,
                        contentColor = Color.White,
                        disabledContainerColor = ctaBg.copy(alpha = 0.5f),
                        disabledContentColor = Color.White.copy(alpha = 0.7f)
                    )
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = Color.White,
                            strokeWidth = 2.5.dp
                        )
                    } else {
                        Text("Получить код", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                // ── Шаг 2: код из SMS ──
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(tabTrackBg)
                            .clickable(onClick = onChangePhone),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Изменить номер",
                            tint = muted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Введите код", color = onBg, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Отправили на +7 $phone", color = muted, fontSize = 13.sp)
                    }
                }

                Spacer(Modifier.height(24.dp))

                OutlinedTextField(
                    value = code,
                    onValueChange = { input -> code = input.filter { it.isDigit() }.take(CODE_LENGTH) },
                    placeholder = { Text("000000", color = subtle) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    textStyle = LocalTextStyle.current.copy(
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 12.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    ),
                    shape = RoundedCornerShape(16.dp),
                    colors = authFieldColors(inputBg, border, onBg),
                    modifier = Modifier.fillMaxWidth()
                )

                // Сервер в демонстрационном режиме возвращает код в ответе —
                // показываем его честно, а не притворяемся, что пришла SMS.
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
                            "Локальный режим: SMS не отправляется. Ваш код — $devCode",
                            color = if (isDark) SarqytGreen else SarqytGreenDark,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        )
                    }
                }

                Spacer(Modifier.height(24.dp))

                Button(
                    onClick = { if (code.length == CODE_LENGTH) onVerify("+7$phone", code) },
                    enabled = !isLoading && code.length == CODE_LENGTH,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ctaBg,
                        contentColor = Color.White,
                        disabledContainerColor = ctaBg.copy(alpha = 0.5f),
                        disabledContentColor = Color.White.copy(alpha = 0.7f)
                    )
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = Color.White,
                            strokeWidth = 2.5.dp
                        )
                    } else {
                        Text("Войти", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    "Отправить код повторно",
                    color = SarqytGreenDark,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !isLoading) { onRequestCode("+7$phone") }
                        .padding(12.dp)
                )
            }

            Spacer(Modifier.height(20.dp))

            Text(
                "Продолжая, вы соглашаетесь с Условиями использования и Политикой конфиденциальности",
                color = subtle,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
            )

            Spacer(Modifier.navigationBarsPadding().height(8.dp))
        }
    }
}

// ── Вспомогательные компоненты ──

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


/** Форматирует 10 цифр как «700 000 00 00» (см. formatPhone в прототипе). */
private val PhoneVisualTransformation = VisualTransformation { text ->
    val digits = text.text
    val formatted = buildString {
        digits.forEachIndexed { i, c ->
            if (i == 3 || i == 6 || i == 8) append(' ')
            append(c)
        }
    }
    androidx.compose.ui.text.input.TransformedText(
        androidx.compose.ui.text.AnnotatedString(formatted),
        object : androidx.compose.ui.text.input.OffsetMapping {
            override fun originalToTransformed(offset: Int) =
                offset + when {
                    offset > 8 -> 3
                    offset > 6 -> 2
                    offset > 3 -> 1
                    else -> 0
                }

            override fun transformedToOriginal(offset: Int) =
                offset - when {
                    offset > 10 -> 3
                    offset > 7 -> 2
                    offset > 3 -> 1
                    else -> 0
                }
        }
    )
}
