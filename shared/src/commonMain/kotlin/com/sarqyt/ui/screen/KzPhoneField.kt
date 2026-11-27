package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.theme.Sq
import com.sarqyt.ui.theme.SqMedium

/**
 * Телефон в анкете и в профиле.
 *
 * В редизайне анкета потеряла номер, а он нужен: на проде основная
 * оплата — QR Kaspi, запасная — счёт на номер, и без номера сервер
 * отвечает PHONE_REQUIRED. Вдобавок приложение возвращает на анкету
 * каждого, у кого номера нет, и без поля человек ходил бы по кругу.
 * Логика маски — та же, что была в прежней анкете.
 */
@Composable
internal fun KzPhoneField(digits: String, onDigits: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(Sq.Shape)
            .background(Sq.Field)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("+7", color = Sq.Ink, fontSize = 16.sp, fontWeight = SqMedium)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (digits.isEmpty()) Text(placeholder, color = Sq.Muted, fontSize = 16.sp, fontWeight = SqMedium)
            BasicTextField(
                value = digits,
                onValueChange = { onDigits(kzNationalDigits(it)) },
                singleLine = true,
                textStyle = TextStyle(color = Sq.Ink, fontSize = 16.sp, fontWeight = SqMedium),
                cursorBrush = SolidColor(Sq.Green),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
                visualTransformation = KzPhoneVisualTransformation,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Столько цифр в казахстанском номере без кода страны: 7XX XXX XX XX. */
internal const val KZ_PHONE_DIGITS = 10

/**
 * Из любого написания номера — только национальные цифры: «+7 707…»,
 * «8 707…» и «707…» дают одно и то же.
 */
internal fun kzNationalDigits(raw: String): String {
    val digits = raw.filter(Char::isDigit)
    val national = when {
        digits.length > KZ_PHONE_DIGITS && (digits.startsWith("7") || digits.startsWith("8")) ->
            digits.drop(digits.length - KZ_PHONE_DIGITS)
        else -> digits
    }
    return national.take(KZ_PHONE_DIGITS)
}

/** Номер в том виде, в каком его ждёт сервер; неполный — пустая строка. */
internal fun kzPhone(digits: String): String = if (digits.length == KZ_PHONE_DIGITS) "+7$digits" else ""

/** «7071234567» → «707 123 45 67». */
private fun formatKzPhone(digits: String): String = buildString {
    digits.forEachIndexed { i, c ->
        if (i == 3 || i == 6 || i == 8) append(' ')
        append(c)
    }
}

/** Пробелы видны, но не попадают в значение поля — курсор на iOS не прыгает. */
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
