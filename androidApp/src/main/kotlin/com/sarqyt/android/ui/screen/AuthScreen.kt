package com.sarqyt.android.ui.screen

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
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.android.ui.theme.*

/**
 * Экран входа/регистрации. Перенесён из web/index.html (секция AUTH SCREEN).
 * TODO: подключить к POST /auth/register, /auth/verify, /auth/social.
 */
@Composable
fun AuthScreen(
    isLoading: Boolean,
    onLogin: (phone: String) -> Unit,
    onRegister: (name: String, phone: String) -> Unit,
    onGoogleSignIn: () -> Unit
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

    var isRegister by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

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
                "Sarqyt.",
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
                DiscountChip("🥐", "Выпечка", "−70%", Modifier.weight(1f))
                DiscountChip("🍔", "Фастфуд", "−68%", Modifier.weight(1f))
                DiscountChip("🍱", "Кафе", "−65%", Modifier.weight(1f))
            }
        }

        // ── Форма ──
        Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp)) {

            // Таб-переключатель Войти / Регистрация
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(tabTrackBg)
                    .padding(4.dp)
            ) {
                AuthTab("Войти", !isRegister, tabActiveBg, onBg, subtle, Modifier.weight(1f)) {
                    isRegister = false
                }
                AuthTab("Регистрация", isRegister, tabActiveBg, onBg, subtle, Modifier.weight(1f)) {
                    isRegister = true
                }
            }

            Spacer(Modifier.height(24.dp))

            // Имя (только регистрация)
            if (isRegister) {
                FieldLabel("Ваше имя", muted)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("Введите имя", color = subtle) },
                    leadingIcon = {
                        Icon(Icons.Default.Person, contentDescription = null, tint = subtle)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = authFieldColors(inputBg, border, onBg),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
            }

            // Телефон: префикс 🇰🇿 +7 зафиксирован, ввод только цифр
            FieldLabel("Номер телефона", muted)
            OutlinedTextField(
                value = phone,
                onValueChange = { input ->
                    phone = input.filter { it.isDigit() }.take(10)
                },
                placeholder = { Text("700 000 00 00", color = subtle) },
                leadingIcon = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 12.dp)
                    ) {
                        Text("🇰🇿", fontSize = 18.sp)
                        Spacer(Modifier.width(6.dp))
                        Text("+7", fontWeight = FontWeight.Bold, color = onBg, fontSize = 14.sp)
                        Spacer(Modifier.width(10.dp))
                        Box(
                            Modifier
                                .width(1.dp)
                                .height(24.dp)
                                .background(border)
                        )
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                visualTransformation = PhoneVisualTransformation,
                shape = RoundedCornerShape(16.dp),
                colors = authFieldColors(inputBg, border, onBg),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(16.dp))

            // Пароль
            FieldLabel("Пароль", muted)
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                placeholder = { Text("••••••••", color = subtle) },
                leadingIcon = {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = subtle)
                },
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (passwordVisible) "Скрыть пароль" else "Показать пароль",
                            tint = subtle
                        )
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                shape = RoundedCornerShape(16.dp),
                colors = authFieldColors(inputBg, border, onBg),
                modifier = Modifier.fillMaxWidth()
            )

            if (!isRegister) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        "Забыли пароль?",
                        color = SarqytGreenDark,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { /* TODO: восстановление пароля */ }
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            // Основная кнопка
            Button(
                onClick = {
                    if (phone.isNotBlank() && password.isNotBlank()) {
                        if (isRegister) onRegister(name.trim(), "+7$phone")
                        else onLogin("+7$phone")
                    }
                },
                enabled = !isLoading && phone.isNotBlank() && password.isNotBlank() &&
                    (!isRegister || name.isNotBlank()),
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
                    Text(
                        if (isRegister) "Зарегистрироваться" else "Войти",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Default.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }

            Spacer(Modifier.height(16.dp))

            // Разделитель «или»
            Row(verticalAlignment = Alignment.CenterVertically) {
                HorizontalDivider(modifier = Modifier.weight(1f), color = border)
                Text(
                    "или",
                    color = subtle,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                HorizontalDivider(modifier = Modifier.weight(1f), color = border)
            }

            Spacer(Modifier.height(16.dp))

            // Google Sign-In
            OutlinedButton(
                onClick = onGoogleSignIn,
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(2.dp, border),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = onBg)
            ) {
                GoogleGIcon()
                Spacer(Modifier.width(12.dp))
                Text("Продолжить с Google", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }

            Spacer(Modifier.height(20.dp))

            // Дисклеймер
            Text(
                buildString {
                    append("Нажимая «Войти», вы соглашаетесь с Условиями использования и Политикой конфиденциальности")
                },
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
private fun DiscountChip(emoji: String, label: String, discount: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.15f))
            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(emoji, fontSize = 22.sp)
        Column {
            Text(label, color = SarqytGreenLight, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text(discount, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black)
        }
    }
}

@Composable
private fun AuthTab(
    label: String,
    active: Boolean,
    activeBg: Color,
    activeText: Color,
    inactiveText: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) activeBg else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            color = if (active) activeText else inactiveText
        )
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

@Composable
private fun GoogleGIcon() {
    // Честная Google G (4 цвета), как в прототипе
    androidx.compose.foundation.Canvas(modifier = Modifier.size(20.dp)) {
        val w = size.width
        val stroke = w * 0.18f
        val rectSize = androidx.compose.ui.geometry.Size(w - stroke, w - stroke)
        val topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2)
        val style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke)
        drawArc(Color(0xFFEA4335), startAngle = 180f, sweepAngle = 100f, useCenter = false, topLeft = topLeft, size = rectSize, style = style)
        drawArc(Color(0xFFFBBC05), startAngle = 100f, sweepAngle = 80f, useCenter = false, topLeft = topLeft, size = rectSize, style = style)
        drawArc(Color(0xFF34A853), startAngle = 35f, sweepAngle = 65f, useCenter = false, topLeft = topLeft, size = rectSize, style = style)
        drawArc(Color(0xFF4285F4), startAngle = 320f, sweepAngle = 60f, useCenter = false, topLeft = topLeft, size = rectSize, style = style)
        // Горизонтальная перекладина «G»
        drawLine(
            Color(0xFF4285F4),
            start = androidx.compose.ui.geometry.Offset(w / 2, w / 2),
            end = androidx.compose.ui.geometry.Offset(w - stroke / 2, w / 2),
            strokeWidth = stroke
        )
    }
}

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
