package com.sarqyt.ui.screen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.i18n.title
import com.sarqyt.ui.theme.*
import com.sarqyt.model.Gender
import com.sarqyt.api.REFERRAL_CODE_MAX

/**
 * Онбординг после входа: телефон → имя → пол (необязательно) → возраст → готово.
 *
 * Телефон спрашивается первым и пропустить его нельзя. Он нужен заведению,
 * чтобы позвонить, если с заказом что-то не так, и без него сервер не даёт
 * оформить заказ ([com.sarqyt.api.ErrorCode.PHONE_REQUIRED]). Раньше человек
 * узнавал об этом на кассе оплаты — в самый неподходящий момент.
 */
@Composable
fun OnboardingScreen(
    initialFirstName: String,
    initialPhone: String,
    /**
     * Код блогера, который приложение уже узнало само — из открытой
     * ссылки или из Play. Непустой — поле промокода не показывается:
     * спрашивать то, что уже известно, значит только дать человеку
     * шанс ошибиться.
     */
    knownReferral: String = "",
    onReferralCode: (String) -> Unit = {},
    onComplete: (firstName: String, lastName: String, gender: Gender?, age: Int?, phone: String) -> Unit,
    onSkip: (phone: String) -> Unit
) {
    val isDark = LocalDarkTheme.current
    val keyboardController = LocalSoftwareKeyboardController.current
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
    // Храним только национальные 10 цифр: «+7» дорисовывает поле, а на
    // сервер уходит уже собранный номер.
    var phoneDigits by remember { mutableStateOf(kzNationalDigits(initialPhone)) }
    var gender by remember { mutableStateOf<Gender?>(null) }
    var age by remember { mutableIntStateOf(25) }
    var referral by remember { mutableStateOf("") }

    val stepTitle = when (step) {
        1 -> t("Ваш телефон", "Телефоныңыз", "Your phone")
        2 -> t("Как вас зовут?", "Атыңыз кім?", "What is your name?")
        3 -> t("Ваш пол", "Жынысыңыз", "Your gender")
        4 -> t("Ваш возраст", "Жасыңыз", "Your age")
        else -> t("Всё готово!", "Бәрі дайын!", "All set!")
    }
    val phoneReady = phoneDigits.length == KZ_PHONE_DIGITS
    val progress by animateFloatAsState(targetValue = step / 5f, label = "onboardProgress")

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
            // Назад доступно с любого шага, кроме первого: с итогового
            // экрана тоже — увидеть «21 год» вместо своего возраста и не
            // иметь возможности вернуться было тупиком.
            if (step > 1) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(trackBg)
                        .clickable {
                            keyboardController?.hide()
                            step--
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(SqIcons.ArrowBack, contentDescription = t("Назад", "Артқа", "Back"), tint = muted, modifier = Modifier.size(16.dp))
                }
            } else {
                Spacer(Modifier.size(36.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    t("ШАГ $step ИЗ 5", "5 ҚАДАМНЫҢ $step-і", "STEP $step OF 5"),
                    color = subtle,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )
                Text(stepTitle, color = onBg, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            // Телефон пропустить нельзя: без него заказ не оформится,
            // и «Пропустить» здесь означало бы тупик на кассе.
            if (step in 2..4) {
                Text(
                    t("Пропустить", "Өткізіп жіберу", "Skip"),
                    color = subtle,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    // Пропуск уносит с собой уже введённый номер: иначе
                    // человек вводит телефон и теряет его на следующем шаге.
                    modifier = Modifier.clickable {
                        keyboardController?.hide()
                        onSkip(kzPhone(phoneDigits))
                    }
                )
            }
        }

        // Контент шага
        AnimatedContent(
            targetState = step,
            // Уходящий и приходящий шаги живут в анимации одновременно.
            // Без затухания они были видны насквозь друг через друга —
            // на середине перехода два текста накладывались, и казалось,
            // что экран слипся. Фон шага непрозрачный по той же причине:
            // приходящий шаг должен закрывать уходящий, а не просвечивать.
            transitionSpec = {
                val enterOffset: (Int) -> Int = if (targetState > initialState) {
                    { it / 3 }
                } else {
                    { -it / 3 }
                }
                val exitOffset: (Int) -> Int = if (targetState > initialState) {
                    { -it / 3 }
                } else {
                    { it / 3 }
                }
                (slideInHorizontally(animationSpec = tween(260), initialOffsetX = enterOffset) +
                    fadeIn(animationSpec = tween(160))) togetherWith
                    (slideOutHorizontally(animationSpec = tween(260), targetOffsetX = exitOffset) +
                        fadeOut(animationSpec = tween(120)))
            },
            label = "onboardStep",
            modifier = Modifier.weight(1f)
        ) { currentStep ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bg)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (currentStep) {
                    1 -> PhoneStep(
                        digits = phoneDigits,
                        onDigitsChange = { phoneDigits = it },
                        onDone = { keyboardController?.hide() },
                        cardBg = cardBg, border = border, onBg = onBg, muted = muted, subtle = subtle,
                        isDark = isDark
                    )
                    2 -> NameStep(
                        firstName = firstName,
                        onFirstNameChange = { firstName = it },
                        onDone = {
                            keyboardController?.hide()
                            if (firstName.isNotBlank()) step = 3
                        },
                        cardBg = cardBg, border = border, onBg = onBg, muted = muted, subtle = subtle,
                        isDark = isDark
                    )
                    3 -> GenderStep(
                        selected = gender,
                        onSelect = { g ->
                            gender = g
                            step = 4
                        },
                        cardBg = cardBg, border = border, onBg = onBg, muted = muted, subtle = subtle,
                        isDark = isDark
                    )
                    4 -> AgeStep(
                        age = age,
                        onAgeChange = { age = it.coerceIn(14, 80) },
                        cardBg = cardBg, onBg = onBg, muted = muted, subtle = subtle, isDark = isDark
                    )
                    else -> DoneStep(
                        firstName = firstName,
                        gender = gender,
                        age = age,
                        referral = referral,
                        onReferralChange = { referral = it },
                        askReferral = knownReferral.isBlank(),
                        cardBg = cardBg, border = border, onBg = onBg, muted = muted, subtle = subtle
                    )
                }
            }
        }

        // Нижняя кнопка
        Column(modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding()) {
            Button(
                onClick = {
                    keyboardController?.hide()
                    when (step) {
                        1 -> if (phoneReady) step = 2
                        2 -> if (firstName.isNotBlank()) step = 3
                        3 -> step = 4 // пол необязателен
                        4 -> step = 5
                        // Фамилия в анкете не спрашивается — на сервер уходит пустой.
                        else -> {
                            // Промокод уходит до завершения анкеты: следом
                            // экран сменится на витрину, и второго шанса
                            // отправить введённое не будет.
                            if (referral.isNotBlank()) onReferralCode(referral)
                            onComplete(firstName.trim(), "", gender, age, kzPhone(phoneDigits))
                        }
                    }
                },
                enabled = when (step) {
                    1 -> phoneReady
                    2 -> firstName.isNotBlank()
                    else -> true
                },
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
                    if (step == 5) {
                        t("Начать спасать еду", "Тағам құтқаруды бастау", "Start saving food")
                    } else {
                        t("Далее", "Әрі қарай", "Next")
                    },
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp
                )
                Spacer(Modifier.width(8.dp))
                Icon(SqIcons.ArrowForward, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/**
 * Единая «шапка» шага вместо эмодзи: круг в фирменном градиенте с тонким
 * ореолом и иконкой внутри. Один визуальный ритм на все шаги.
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

// ── Шаг 1: Телефон ──

/** Столько цифр в казахстанском номере без кода страны: 7XX XXX XX XX. */
private const val KZ_PHONE_DIGITS = 10

/**
 * Из любого написания номера — только национальные цифры.
 *
 * Человек вводит и «+7 707…», и «8 707…», и просто «707…». Хранить и
 * показывать надо одно и то же, иначе «8» из начала уедет в номер и
 * сервер вернёт «некорректный номер» на верную запись.
 */
private fun kzNationalDigits(raw: String): String {
    val digits = raw.filter(Char::isDigit)
    val national = when {
        digits.length > KZ_PHONE_DIGITS && (digits.startsWith("7") || digits.startsWith("8")) ->
            digits.drop(digits.length - KZ_PHONE_DIGITS)
        else -> digits
    }
    return national.take(KZ_PHONE_DIGITS)
}

/** Номер в том виде, в каком его ждёт сервер. */
private fun kzPhone(digits: String): String = if (digits.length == KZ_PHONE_DIGITS) "+7$digits" else ""

/** «7071234567» → «707 123 45 67»: группы читаются глазом, а не пересчитываются. */
private fun formatKzPhone(digits: String): String = buildString {
    digits.forEachIndexed { i, c ->
        if (i == 3 || i == 6 || i == 8) append(' ')
        append(c)
    }
}

/**
 * Пробелы видны пользователю, но не попадают в значение поля. Раньше
 * отформатированная строка подавалась обратно в TextField на каждом символе,
 * из-за чего iOS терял позицию курсора и ввод начинал дёргаться.
 */
private object KzPhoneVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text.take(KZ_PHONE_DIGITS)
        val formatted = formatKzPhone(raw)
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                val safe = offset.coerceIn(0, raw.length)
                return (safe + when {
                    safe <= 3 -> 0
                    safe <= 6 -> 1
                    safe <= 8 -> 2
                    else -> 3
                }).coerceAtMost(formatted.length)
            }

            override fun transformedToOriginal(offset: Int): Int {
                val safe = offset.coerceIn(0, formatted.length)
                return (safe - when {
                    safe <= 3 -> 0
                    safe <= 7 -> 1
                    safe <= 10 -> 2
                    else -> 3
                }).coerceIn(0, raw.length)
            }
        }
        return TransformedText(AnnotatedString(formatted), mapping)
    }
}

/**
 * Телефон — единственный обязательный шаг анкеты.
 *
 * Кодом он не подтверждается: вход в приложение идёт по почте, а номер
 * нужен заведению для звонка по конкретному заказу. Поэтому здесь нет ни
 * SMS, ни повторной отправки — только поле и понятное объяснение, зачем.
 */
@Composable
private fun PhoneStep(
    digits: String,
    onDigitsChange: (String) -> Unit,
    onDone: () -> Unit,
    cardBg: Color, border: Color, onBg: Color, muted: Color, subtle: Color,
    isDark: Boolean
) {
    StepIcon(SqIcons.Phone, isDark)
    Spacer(Modifier.height(20.dp))
    Text(t("Ваш телефон", "Телефоныңыз", "Your phone"), color = onBg, fontSize = 28.sp, fontWeight = FontWeight.Black)
    Spacer(Modifier.height(8.dp))
    Text(
        t(
            "Заведение позвонит по нему, если с вашим заказом что-то не так. Код входа мы по-прежнему шлём на почту.",
            "Тапсырысыңызбен бірдеңе болса, мекеме осы нөмірге қоңырау шалады. Кіру коды бұрынғыдай поштаға келеді.",
            "The venue calls this number if something is wrong with your order. Sign-in codes still go to your email.",
        ),
        color = muted, fontSize = 14.sp, textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(28.dp))
    OutlinedTextField(
        value = digits,
        // В state лежат только цифры; пробелы добавляет visualTransformation,
        // поэтому курсор остаётся стабильным и на iOS, и на Android.
        onValueChange = { input ->
            val normalized = kzNationalDigits(input)
            onDigitsChange(normalized)
            // Phone pad на iPhone, как и цифровая клавиатура OTP, не имеет
            // Return/Done. После полного номера закрываем её сами.
            if (normalized.length == KZ_PHONE_DIGITS) onDone()
        },
        placeholder = { Text("707 123 45 67", color = subtle) },
        prefix = { Text("+7 ", color = onBg, fontWeight = FontWeight.Bold) },
        leadingIcon = { Icon(SqIcons.Phone, contentDescription = null, tint = subtle) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Phone,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        visualTransformation = KzPhoneVisualTransformation,
        textStyle = LocalTextStyle.current.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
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

// ── Шаг 2: Имя ──

/**
 * Фамилию здесь не спрашивают.
 *
 * Она не нужна ни для чего: бокс отдают по коду из приложения, чек
 * выписывает заведение, а в списке заказов человек видит сам себя.
 * Лишнее поле в первом же экране — повод закрыть приложение.
 */
@Composable
private fun NameStep(
    firstName: String,
    onFirstNameChange: (String) -> Unit,
    onDone: () -> Unit,
    cardBg: Color, border: Color, onBg: Color, muted: Color, subtle: Color,
    isDark: Boolean
) {
    StepIcon(SqIcons.Person, isDark)
    Spacer(Modifier.height(20.dp))
    Text(t("Ваше имя", "Атыңыз", "Your name"), color = onBg, fontSize = 28.sp, fontWeight = FontWeight.Black)
    Spacer(Modifier.height(8.dp))
    Text(
        t("Как вас называть в приложении?", "Қосымшада сізді қалай атайық?", "What should we call you in the app?"),
        color = muted,
        fontSize = 14.sp,
    )
    Spacer(Modifier.height(28.dp))
    OnboardField(
        firstName,
        onFirstNameChange,
        t("Введите имя", "Атыңызды енгізіңіз", "Enter your first name"),
        onDone,
        cardBg,
        border,
        onBg,
        subtle,
    )
}

@Composable
private fun OnboardField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onDone: () -> Unit,
    cardBg: Color, border: Color, onBg: Color, subtle: Color
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, color = subtle) },
        leadingIcon = { Icon(SqIcons.Person, contentDescription = null, tint = subtle) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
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

// ── Шаг 3: Пол (необязательно) ──

@Composable
private fun GenderStep(
    selected: Gender?,
    onSelect: (Gender?) -> Unit,
    cardBg: Color, border: Color, onBg: Color, muted: Color, subtle: Color,
    isDark: Boolean
) {
    StepIcon(SqIcons.Groups, isDark)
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
        GenderCard(SqIcons.Male, Gender.MALE.title(), selected == Gender.MALE, cardBg, selectedBg, border, onBg, isDark, Modifier.weight(1f)) {
            onSelect(Gender.MALE)
        }
        GenderCard(SqIcons.Female, Gender.FEMALE.title(), selected == Gender.FEMALE, cardBg, selectedBg, border, onBg, isDark, Modifier.weight(1f)) {
            onSelect(Gender.FEMALE)
        }
    }
    Spacer(Modifier.height(12.dp))
    GenderCard(SqIcons.Transgender, Gender.OTHER.title(), selected == Gender.OTHER, cardBg, selectedBg, border, onBg, isDark, Modifier.fillMaxWidth(), horizontal = true) {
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
    StepIcon(SqIcons.Cake, isDark)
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
    gender: Gender?,
    age: Int,
    referral: String,
    onReferralChange: (String) -> Unit,
    askReferral: Boolean,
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
        Icon(SqIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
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
        SummaryRow(SqIcons.Person, t("Имя", "Аты", "Name"), firstName, onBg, subtle)
        SummaryRow(SqIcons.Groups, t("Пол", "Жынысы", "Gender"), (gender ?: Gender.UNSPECIFIED).title(), onBg, subtle)
        SummaryRow(
            SqIcons.Cake,
            t("Возраст", "Жасы", "Age"),
            t("$age лет", "$age жаста", "$age years old"),
            onBg,
            subtle,
        )
    }

    // Промокод спрашивается здесь, а не отдельным шагом: анкету и так
    // проходят пятью экранами, и шестой ради необязательного поля стоил
    // бы больше, чем даёт. Показывается только когда код неизвестен —
    // на Android он обычно доезжает из Play сам.
    if (askReferral) {
        Spacer(Modifier.height(20.dp))
        ReferralField(referral, onReferralChange, cardBg, border, onBg, muted, subtle)
    }
}

/**
 * Промокод блогера.
 *
 * Необязательное поле, и выглядеть оно должно именно так: без звёздочки,
 * без валидации на лету и без ошибки при опечатке. Неизвестный код сервер
 * молча не привяжет — человеку об этом знать незачем, он ничего не терял.
 */
@Composable
private fun ReferralField(
    value: String,
    onValueChange: (String) -> Unit,
    cardBg: Color, border: Color, onBg: Color, muted: Color, subtle: Color
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            t("Есть промокод?", "Промокод бар ма?", "Have a promo code?"),
            color = onBg,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            t(
                "Если пришли по рекомендации — введите код. Необязательно.",
                "Ұсыныс бойынша келсеңіз — кодты енгізіңіз. Міндетті емес.",
                "If someone recommended us, enter their code. Optional.",
            ),
            color = muted,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = value,
            // Код всегда в нижнем регистре, пробелы отсекаются сразу:
            // его диктуют голосом, и «Aizhan » — это тот же код.
            onValueChange = { onValueChange(it.trim().lowercase().take(REFERRAL_CODE_MAX)) },
            placeholder = { Text(t("например, aizhan", "мысалы, aizhan", "e.g. aizhan"), color = subtle) },
            leadingIcon = { Icon(SqIcons.CardGiftcard, contentDescription = null, tint = subtle) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = cardBg,
                unfocusedContainerColor = cardBg,
                focusedBorderColor = SarqytGreen,
                unfocusedBorderColor = border,
                focusedTextColor = onBg,
                unfocusedTextColor = onBg,
                cursorColor = SarqytGreen,
            ),
            modifier = Modifier.fillMaxWidth(),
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
