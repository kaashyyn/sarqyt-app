package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.data.rememberFormDraft
import com.sarqyt.platform.nowEpochSeconds
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.theme.Sq
import com.sarqyt.ui.theme.SqBackButton
import com.sarqyt.ui.theme.SqButton
import com.sarqyt.ui.theme.SqMedium
import com.sarqyt.ui.theme.SqTextField
import com.sarqyt.ui.theme.SqTopBar

/**
 * «Личные данные» после первого входа: имя, фамилия, дата рождения.
 *
 * Пол и возраст колесом из прошлой анкеты в макете больше нет. Сервер
 * по-прежнему принимает возраст, поэтому дата рождения пересчитывается
 * в полные годы здесь и уходит тем же полем `age`; саму дату сервер
 * не хранит — значит, и обещать её хранение в политике не нужно.
 *
 * Обязательны имя и телефон: имя подписывает заказ на кассе, телефон
 * нужен для звонка заведения и запасной оплаты счётом Kaspi.
 * Стрелка «назад» пропускает анкету — данные можно дописать в профиле.
 */
@Composable
fun PersonalDataScreen(
    initialFirstName: String,
    initialPhone: String,
    knownReferral: String,
    onReferralCode: (String) -> Unit,
    onComplete: (firstName: String, lastName: String, age: Int?, phone: String) -> Unit,
    onSkip: (phone: String) -> Unit,
) {
    val draft = rememberFormDraft("onboarding.personal")
    var firstName by draft.string("first", initialFirstName)
    var lastName by draft.string("last")
    var birth by draft.string("birth")
    var referral by draft.string("referral")
    var phoneDigits by draft.string("phone", kzNationalDigits(initialPhone))

    val age = ageFromBirthDigits(birth)
    val birthComplete = birth.length == 8
    val birthValid = !birthComplete || age != null
    val phoneReady = phoneDigits.length == KZ_PHONE_DIGITS
    val canContinue = firstName.isNotBlank() && phoneReady && (birth.isEmpty() || (birthComplete && birthValid))

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.White)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        SqTopBar(
            title = t("Личные данные", "Жеке деректер", "Personal details"),
            leading = { SqBackButton(onClick = { onSkip(kzPhone(phoneDigits).ifBlank { initialPhone }) }) },
        )
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 40.dp),
        ) {
            Text(t("Давайте знакомиться!", "Танысайық!", "Let's get acquainted!"), color = Color.Black, fontSize = 20.sp, fontWeight = SqMedium)
            Spacer(Modifier.height(10.dp))
            Text(
                t(
                    "Укажите свои данные, чтобы завершить регистрацию",
                    "Тіркелуді аяқтау үшін деректеріңізді көрсетіңіз",
                    "Enter your details to finish signing up",
                ),
                color = Sq.Muted, fontSize = 14.sp, lineHeight = 20.sp,
            )
            Spacer(Modifier.height(16.dp))
            SqTextField(
                value = firstName,
                onValueChange = { firstName = it.take(40) },
                placeholder = t("Ваше имя", "Атыңыз", "First name"),
            )
            Spacer(Modifier.height(16.dp))
            SqTextField(
                value = lastName,
                onValueChange = { lastName = it.take(40) },
                placeholder = t("Ваша фамилия", "Тегіңіз", "Last name"),
            )
            Spacer(Modifier.height(16.dp))
            BirthDateField(birth, onChange = { birth = it })
            Spacer(Modifier.height(16.dp))
            KzPhoneField(phoneDigits, onDigits = { phoneDigits = it }, placeholder = "707 123 45 67")
            Spacer(Modifier.height(6.dp))
            Text(
                t(
                    "Нужен для заказа: на него заведение может позвонить, а Kaspi — выставить счёт.",
                    "Тапсырыс үшін керек: мекеме қоңырау шала алады, Kaspi шот жібере алады.",
                    "Needed for orders: the venue can call you and Kaspi can send an invoice.",
                ),
                color = Sq.Muted, fontSize = 12.sp, lineHeight = 16.sp,
            )
            if (birthComplete && !birthValid) {
                Spacer(Modifier.height(6.dp))
                Text(t("Проверьте дату рождения", "Туған күнді тексеріңіз", "Check your date of birth"), color = Sq.Red, fontSize = 13.sp)
            }
            // Промокод блогера: на iPhone это единственный способ узнать,
            // от кого пришёл человек (docs/REFERRALS.md). Уже известный код
            // из ссылки или Play второй раз не спрашиваем.
            if (knownReferral.isBlank()) {
                Spacer(Modifier.height(16.dp))
                SqTextField(
                    value = referral,
                    onValueChange = { referral = it.trim().take(32) },
                    placeholder = t("Промокод блогера (если есть)", "Блогер промокоды (бар болса)", "Creator promo code (optional)"),
                    imeAction = ImeAction.Done,
                )
            }
        }
        SqButton(
            text = t("Продолжить", "Жалғастыру", "Continue"),
            onClick = {
                if (referral.isNotBlank()) onReferralCode(referral)
                onComplete(firstName.trim(), lastName.trim(), age, kzPhone(phoneDigits))
            },
            enabled = canContinue,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        )
    }
}

/** Поле даты рождения: только цифры, точки ставятся сами — «12.05.1999». */
@Composable
private fun BirthDateField(digits: String, onChange: (String) -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(Sq.Field, Sq.Shape)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (digits.isEmpty()) {
            Text(t("Дата рождения", "Туған күні", "Date of birth"), color = Sq.Muted, fontSize = 16.sp, fontWeight = SqMedium)
        }
        BasicTextField(
            value = digits,
            onValueChange = { onChange(it.filter(Char::isDigit).take(8)) },
            singleLine = true,
            textStyle = TextStyle(color = Sq.Ink, fontSize = 16.sp, fontWeight = SqMedium),
            cursorBrush = SolidColor(Sq.Green),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next, capitalization = KeyboardCapitalization.None),
            visualTransformation = DateMask,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** ДДММГГГГ → ДД.ММ.ГГГГ по мере ввода. */
private object DateMask : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val out = buildString {
            raw.forEachIndexed { i, c ->
                append(c)
                if ((i == 1 || i == 3) && i != raw.lastIndex) append('.')
            }
        }
        // Точка стоит после второй и четвёртой цифры, только если за ней
        // уже есть следующая: «12» → «12», «123» → «12.3».
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                offset + (if (offset >= 3 && raw.length > 2) 1 else 0) + (if (offset >= 5 && raw.length > 4) 1 else 0)

            override fun transformedToOriginal(offset: Int): Int = when {
                offset <= 2 -> offset
                offset <= 5 -> offset - 1
                else -> offset - 2
            }.coerceIn(0, raw.length)
        }
        return TransformedText(AnnotatedString(out), mapping)
    }
}

/**
 * Полных лет по дате «ДДММГГГГ». `null` — дата не дописана или
 * невозможна: позже сегодняшней, младше 12 или старше 110 лет.
 */
internal fun ageFromBirthDigits(digits: String, nowSeconds: Long = nowEpochSeconds()): Int? {
    if (digits.length != 8) return null
    val day = digits.substring(0, 2).toIntOrNull() ?: return null
    val month = digits.substring(2, 4).toIntOrNull() ?: return null
    val year = digits.substring(4, 8).toIntOrNull() ?: return null
    if (month !in 1..12 || day !in 1..daysInMonth(year, month)) return null
    val (ny, nm, nd) = civilFromDays(nowSeconds / 86_400)
    var age = ny - year
    if (nm < month || (nm == month && nd < day)) age--
    return age.takeIf { it in 12..110 }
}

private fun daysInMonth(year: Int, month: Int): Int = when (month) {
    2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
    4, 6, 9, 11 -> 30
    else -> 31
}

/** Дни от 1970-01-01 → (год, месяц, день); алгоритм Х. Хиннанта, без библиотек дат. */
private fun civilFromDays(daysSinceEpoch: Long): Triple<Int, Int, Int> {
    val z = daysSinceEpoch + 719_468
    val era = (if (z >= 0) z else z - 146_096) / 146_097
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
    val y = yoe + era * 400
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = if (mp < 10) mp + 3 else mp - 9
    return Triple((if (m <= 2) y + 1 else y).toInt(), m.toInt(), d.toInt())
}
