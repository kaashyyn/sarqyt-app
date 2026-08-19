package com.sarqyt.ui.screen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Female
import androidx.compose.material.icons.filled.Male
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Transgender
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.i18n.title
import com.sarqyt.ui.theme.*
import com.sarqyt.model.Gender

/**
 * Онбординг после регистрации: имя → пол (необязательно) → возраст → готово.
 * Перенесён из web/index.html (секция ONBOARDING SCREEN).
 * TODO: подключить к POST /auth/onboarding.
 */
@Composable
fun OnboardingScreen(
    initialFirstName: String,
    onComplete: (firstName: String, lastName: String, gender: Gender?, age: Int?) -> Unit,
    onSkip: () -> Unit
) {
    val isDark = LocalDarkTheme.current
    val bg = if (isDark) DarkBackground else SlateCard
    val onBg = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder
    val cardBg = if (isDark) DarkCard else SlateBackground
    val trackBg = if (isDark) DarkSurfaceAlt else SlateBackground
    // Главная кнопка везде брендовая. Тёмная slate-900 осталась от
    // HTML-прототипа и спорила с зелёным CTA оплаты — два разных
    // «главных действия» в одном продукте.
    val ctaBg = if (isDark) SarqytGreenBright else SarqytGreen

    var step by remember { mutableIntStateOf(1) }
    var firstName by remember { mutableStateOf(initialFirstName) }
    var lastName by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf<Gender?>(null) }
    var age by remember { mutableIntStateOf(25) }

    val stepTitle = when (step) {
        1 -> t("Как вас зовут?", "Атыңыз кім?", "What is your name?")
        2 -> t("Ваш пол", "Жынысыңыз", "Your gender")
        3 -> t("Ваш возраст", "Жасыңыз", "Your age")
        else -> t("Всё готово!", "Бәрі дайын!", "All set!")
    }
    val progress by animateFloatAsState(targetValue = step / 4f, label = "onboardProgress")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .statusBarsPadding()
    ) {
        // Прогресс-бар
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(trackBg)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .background(SarqytGreen)
            )
        }

        // Хедер: назад / шаг / пропустить
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (step in 2..3) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(trackBg)
                        .clickable { step-- },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("Назад", "Артқа", "Back"), tint = muted, modifier = Modifier.size(16.dp))
                }
            } else {
                Spacer(Modifier.size(36.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    t("ШАГ $step ИЗ 4", "4 ҚАДАМНЫҢ $step-і", "STEP $step OF 4"),
                    color = subtle,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )
                Text(stepTitle, color = onBg, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            if (step < 4) {
                Text(
                    t("Пропустить", "Өткізіп жіберу", "Skip"),
                    color = subtle,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(onClick = onSkip)
                )
            }
        }

        // Контент шага
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                if (targetState > initialState) {
                    slideInHorizontally { it / 3 } togetherWith slideOutHorizontally { -it / 3 }
                } else {
                    slideInHorizontally { -it / 3 } togetherWith slideOutHorizontally { it / 3 }
                }
            },
            label = "onboardStep",
            modifier = Modifier.weight(1f)
        ) { currentStep ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (currentStep) {
                    1 -> NameStep(
                        firstName = firstName,
                        lastName = lastName,
                        onFirstNameChange = { firstName = it },
                        onLastNameChange = { lastName = it },
                        cardBg = cardBg, border = border, onBg = onBg, muted = muted, subtle = subtle,
                        isDark = isDark
                    )
                    2 -> GenderStep(
                        selected = gender,
                        onSelect = { g ->
                            gender = g
                            step = 3
                        },
                        cardBg = cardBg, border = border, onBg = onBg, muted = muted, subtle = subtle,
                        isDark = isDark
                    )
                    3 -> AgeStep(
                        age = age,
                        onAgeChange = { age = it.coerceIn(14, 80) },
                        cardBg = cardBg, onBg = onBg, muted = muted, subtle = subtle, isDark = isDark
                    )
                    else -> DoneStep(
                        firstName = firstName,
                        lastName = lastName,
                        gender = gender,
                        age = age,
                        cardBg = cardBg, border = border, onBg = onBg, muted = muted, subtle = subtle
                    )
                }
            }
        }

        // Нижняя кнопка
        Column(modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding()) {
            Button(
                onClick = {
                    when (step) {
                        1 -> if (firstName.isNotBlank()) step = 2
                        2 -> step = 3 // пол необязателен
                        3 -> step = 4
                        else -> onComplete(firstName.trim(), lastName.trim(), gender, age)
                    }
                },
                enabled = step != 1 || firstName.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ctaBg,
                    // Белый на зелёном не держит контраст ни в одной теме
                    // (2.5:1) — берём почти-чёрный, как на кнопках сайта.
                    contentColor = Color(0xFF04140F),
                    disabledContainerColor = ctaBg.copy(alpha = 0.35f),
                    disabledContentColor = Color(0xFF04140F).copy(alpha = 0.7f)
                )
            ) {
                Text(
                    if (step == 4) {
                        t("Начать спасать еду", "Тағам құтқаруды бастау", "Start saving food")
                    } else {
                        t("Далее", "Әрі қарай", "Next")
                    },
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp
                )
                Spacer(Modifier.width(8.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/**
 * Единая «шапка» шага вместо эмодзи: круг в фирменном градиенте с тонким
 * ореолом и иконкой внутри. Один визуальный ритм на все четыре шага.
 */
@Composable
private fun StepIcon(icon: ImageVector, isDark: Boolean) {
    val halo = if (isDark) SarqytGreenDarker.copy(alpha = 0.35f) else SarqytGreenExtraLight
    val disc = if (isDark) SarqytGreenDarker else SarqytGreenLight
    Box(
        modifier = Modifier.size(104.dp).clip(CircleShape).background(halo),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.size(76.dp).clip(CircleShape).background(disc),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = sarqytAccent(),
                modifier = Modifier.size(36.dp)
            )
        }
    }
}

// ── Шаг 1: Имя ──

@Composable
private fun NameStep(
    firstName: String,
    lastName: String,
    onFirstNameChange: (String) -> Unit,
    onLastNameChange: (String) -> Unit,
    cardBg: Color, border: Color, onBg: Color, muted: Color, subtle: Color,
    isDark: Boolean
) {
    StepIcon(Icons.Default.Person, isDark)
    Spacer(Modifier.height(20.dp))
    Text(t("Ваше имя", "Атыңыз", "Your name"), color = onBg, fontSize = 28.sp, fontWeight = FontWeight.Black)
    Spacer(Modifier.height(8.dp))
    Text(
        t("Как вас называть в приложении?", "Қосымшада сізді қалай атайық?", "What should we call you in the app?"),
        color = muted,
        fontSize = 14.sp,
    )
    Spacer(Modifier.height(28.dp))
    OnboardField(firstName, onFirstNameChange, t("Введите имя", "Атыңызды енгізіңіз", "Enter your first name"), cardBg, border, onBg, subtle)
    Spacer(Modifier.height(16.dp))
    OnboardField(lastName, onLastNameChange, t("Введите фамилию", "Тегіңізді енгізіңіз", "Enter your last name"), cardBg, border, onBg, subtle)
}

@Composable
private fun OnboardField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    cardBg: Color, border: Color, onBg: Color, subtle: Color
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, color = subtle) },
        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = subtle) },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = cardBg,
            unfocusedContainerColor = cardBg,
            focusedBorderColor = SarqytGreen,
            unfocusedBorderColor = border,
            focusedTextColor = onBg,
            unfocusedTextColor = onBg,
            cursorColor = SarqytGreen
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

// ── Шаг 2: Пол (необязательно) ──

@Composable
private fun GenderStep(
    selected: Gender?,
    onSelect: (Gender?) -> Unit,
    cardBg: Color, border: Color, onBg: Color, muted: Color, subtle: Color,
    isDark: Boolean
) {
    StepIcon(Icons.Default.Groups, isDark)
    Spacer(Modifier.height(20.dp))
    Text(t("Ваш пол", "Жынысыңыз", "Your gender"), color = onBg, fontSize = 28.sp, fontWeight = FontWeight.Black)
    Spacer(Modifier.height(8.dp))
    Text(
        t(
            "Необязательно — помогает персонализировать опыт",
            "Міндетті емес — ұсыныстарды жеке ыңғайлауға көмектеседі",
            "Optional — helps us tailor what you see",
        ),
        color = muted, fontSize = 14.sp, textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(28.dp))

    val selectedBg = if (isDark) SarqytGreenDarker.copy(alpha = 0.4f) else SarqytGreenExtraLight

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GenderCard(Icons.Default.Male, Gender.MALE.title(), selected == Gender.MALE, cardBg, selectedBg, border, onBg, isDark, Modifier.weight(1f)) {
            onSelect(Gender.MALE)
        }
        GenderCard(Icons.Default.Female, Gender.FEMALE.title(), selected == Gender.FEMALE, cardBg, selectedBg, border, onBg, isDark, Modifier.weight(1f)) {
            onSelect(Gender.FEMALE)
        }
    }
    Spacer(Modifier.height(12.dp))
    GenderCard(Icons.Default.Transgender, Gender.OTHER.title(), selected == Gender.OTHER, cardBg, selectedBg, border, onBg, isDark, Modifier.fillMaxWidth(), horizontal = true) {
        onSelect(Gender.OTHER)
    }
    Spacer(Modifier.height(12.dp))
    Text(
        t("Предпочитаю не указывать", "Көрсеткім келмейді", "Prefer not to say"),
        color = subtle,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { onSelect(Gender.UNSPECIFIED) }
            .padding(12.dp)
    )
}

@Composable
private fun GenderCard(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    cardBg: Color,
    selectedBg: Color,
    border: Color,
    onBg: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    horizontal: Boolean = false,
    onClick: () -> Unit
) {
    val iconTint = when {
        selected -> sarqytAccent()
        isDark -> DarkTextMuted
        else -> SlateTextMuted
    }
    val shape = RoundedCornerShape(24.dp)
    val containerModifier = modifier
        .clip(shape)
        .background(if (selected) selectedBg else cardBg)
        .border(2.dp, if (selected) sarqytAccent() else border, shape)
        .clickable(onClick = onClick)
        .padding(if (horizontal) 16.dp else 20.dp)

    if (horizontal) {
        Row(
            modifier = containerModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Text(label, fontWeight = FontWeight.Bold, color = onBg, fontSize = 16.sp)
        }
    } else {
        Column(
            modifier = containerModifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(32.dp))
            Text(label, fontWeight = FontWeight.Bold, color = onBg, fontSize = 15.sp)
        }
    }
}

// ── Шаг 3: Возраст ──

@Composable
private fun AgeStep(
    age: Int,
    onAgeChange: (Int) -> Unit,
    cardBg: Color, onBg: Color, muted: Color, subtle: Color,
    isDark: Boolean
) {
    StepIcon(Icons.Default.Cake, isDark)
    Spacer(Modifier.height(20.dp))
    Text(t("Ваш возраст", "Жасыңыз", "Your age"), color = onBg, fontSize = 28.sp, fontWeight = FontWeight.Black)
    Spacer(Modifier.height(8.dp))
    Text(
        t(
            "Поможет показывать подходящие предложения",
            "Қолайлы ұсыныстарды көрсетуге көмектеседі",
            "Helps us show offers that fit you",
        ),
        color = muted,
        fontSize = 14.sp,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(32.dp))

    // Крупная цифра
    Text(
        "$age",
        color = sarqytAccent(),
        fontSize = 72.sp,
        fontWeight = FontWeight.Black,
        lineHeight = 72.sp
    )
    Text(t("лет", "жаста", "years old"), color = muted, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(24.dp))

    // Кнопки −5 / −1 / +1 / +5
    val plusBg = if (isDark) SarqytGreenDarker.copy(alpha = 0.4f) else SarqytGreenExtraLight
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AgeButton("−5", cardBg, muted, Modifier.weight(1f)) { onAgeChange(age - 5) }
        AgeButton("−1", cardBg, muted, Modifier.weight(1f)) { onAgeChange(age - 1) }
        AgeButton("+1", plusBg, sarqytAccent(), Modifier.weight(1f)) { onAgeChange(age + 1) }
        AgeButton("+5", plusBg, sarqytAccent(), Modifier.weight(1f)) { onAgeChange(age + 5) }
    }
    Spacer(Modifier.height(24.dp))

    // Слайдер 14–80
    Slider(
        value = age.toFloat(),
        onValueChange = { onAgeChange(it.toInt()) },
        valueRange = 14f..80f,
        colors = SliderDefaults.colors(
            thumbColor = SarqytGreen,
            activeTrackColor = SarqytGreen,
            inactiveTrackColor = if (isDark) DarkBorder else SlateBorder
        ),
        modifier = Modifier.fillMaxWidth()
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("14", color = subtle, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text("47", color = subtle, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text("80", color = subtle, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun AgeButton(label: String, bg: Color, textColor: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = textColor, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

// ── Шаг 4: Готово ──

@Composable
private fun DoneStep(
    firstName: String,
    lastName: String,
    gender: Gender?,
    age: Int,
    cardBg: Color, border: Color, onBg: Color, muted: Color, subtle: Color
) {
    Spacer(Modifier.height(24.dp))
    Box(
        modifier = Modifier
            .size(96.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(SarqytGreen, SarqytGreenDark))),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
    }
    Spacer(Modifier.height(24.dp))
    Text(
        t(
            "Привет, ${firstName.ifBlank { "друг" }}!",
            "Сәлем, ${firstName.ifBlank { "дос" }}!",
            "Hi, ${firstName.ifBlank { "friend" }}!",
        ),
        color = onBg, fontSize = 28.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(12.dp))
    Text(
        t(
            "Профиль создан. Теперь вы можете спасать еду\nи беречь планету вместе с Sarqyt App",
            "Профиль жасалды. Енді Sarqyt App-пен бірге тағам құтқарып,\nпланетаны сақтай аласыз",
            "Your profile is ready. Now you can save food\nand the planet together with Sarqyt App",
        ),
        color = muted, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 20.sp
    )
    Spacer(Modifier.height(28.dp))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(cardBg)
            .border(1.dp, border, RoundedCornerShape(24.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SummaryRow(Icons.Default.Person, t("Имя", "Аты", "Name"), listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" "), onBg, subtle)
        SummaryRow(Icons.Default.Groups, t("Пол", "Жынысы", "Gender"), (gender ?: Gender.UNSPECIFIED).title(), onBg, subtle)
        SummaryRow(
            Icons.Default.Cake,
            t("Возраст", "Жасы", "Age"),
            t("$age лет", "$age жаста", "$age years old"),
            onBg,
            subtle,
        )
    }
}

@Composable
private fun SummaryRow(icon: ImageVector, label: String, value: String, onBg: Color, subtle: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SarqytGreenLight),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = sarqytAccent(), modifier = Modifier.size(16.dp))
        }
        Column {
            Text(label.uppercase(), color = subtle, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(value, color = onBg, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
}
