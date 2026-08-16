package com.sarqyt.web.ui

import androidx.compose.runtime.Composable
import com.sarqyt.web.i18n.t
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.Label
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import org.jetbrains.compose.web.dom.TextArea

/**
 * Поля форм: заявка партнёра, вход в кабинет, вход покупателя.
 *
 * Одни и те же примитивы на всех формах сайта — иначе поле «телефон»
 * пришлось бы чинить в трёх местах, и в одном из них про это забыли бы.
 */

/**
 * Поле с плавающей подписью.
 *
 * Подпись не исчезает при вводе, а уезжает наверх: в форме из восьми полей
 * placeholder, пропавший после первого символа, стоит одного возврата
 * назад на каждое второе поле.
 */
@Composable
fun FloatField(
    label: String,
    value: String,
    placeholder: String = "",
    invalid: Boolean = false,
    hint: String = "",
    maxLength: Int = 120,
    onInput: (String) -> Unit,
) {
    Div {
        Div({ classes(FS.fieldWrap) }) {
            Input(InputType.Text) {
                if (invalid) classes(FS.input, FS.inputBad) else classes(FS.input)
                attr("placeholder", placeholder.ifBlank { " " })
                attr("maxlength", maxLength.toString())
                attr("autocomplete", "off")
                attr("aria-label", label)
                value(value)
                onInput { onInput(it.value) }
            }
            Label(attrs = {
                if (value.isNotEmpty()) classes(FS.floatLabel, FS.floatLabelUp) else classes(FS.floatLabel)
            }) { Text(label) }
        }
        if (hint.isNotBlank()) {
            Div({ if (invalid) classes(FS.hint, FS.hintBad) else classes(FS.hint) }) { Text(hint) }
        }
    }
}

/**
 * Поле адреса почты — ключа входа.
 *
 * Отдельно от [FloatField] ради типа `email` и `autocomplete`: браузер
 * подставляет сохранённый адрес и на телефоне открывает клавиатуру
 * с «@», а не буквенную. Пробелы режем на вводе: их приносит
 * автоподстановка, и человек их не видит.
 */
@Composable
fun EmailField(value: String, invalid: Boolean = false, hint: String = "", onInput: (String) -> Unit) {
    val label = t("Почта", "Пошта", "Email")
    Div {
        Div({ classes(FS.fieldWrap) }) {
            Input(InputType.Email) {
                if (invalid) classes(FS.input, FS.inputBad) else classes(FS.input)
                attr("placeholder", " ")
                attr("maxlength", "200")
                attr("inputmode", "email")
                attr("autocomplete", "email")
                attr("aria-label", label)
                value(value)
                onInput { onInput(it.value.filterNot(Char::isWhitespace).take(200)) }
            }
            Label(attrs = {
                if (value.isNotEmpty()) classes(FS.floatLabel, FS.floatLabelUp) else classes(FS.floatLabel)
            }) { Text(label) }
        }
        if (hint.isNotBlank()) {
            Div({ if (invalid) classes(FS.hint, FS.hintBad) else classes(FS.hint) }) { Text(hint) }
        }
    }
}

/**
 * Годится ли строка на адрес. Проверка та же грубая, что и на сервере:
 * строгий разбор по RFC отвергает живые ящики чаще, чем ловит опечатки,
 * а окончательный ответ всё равно даёт почтовый провайдер.
 */
fun looksLikeEmail(value: String): Boolean {
    val at = value.indexOf('@')
    val dot = value.lastIndexOf('.')
    return at > 0 && dot > at + 1 && dot < value.length - 1 && value.none(Char::isWhitespace)
}

@Composable
fun FloatArea(label: String, value: String, maxLength: Int = 400, onInput: (String) -> Unit) {
    Div({ classes(FS.fieldWrap) }) {
        TextArea(value) {
            classes(FS.input, FS.inputArea)
            attr("maxlength", maxLength.toString())
            attr("aria-label", label)
            onInput { onInput(it.value) }
        }
        Label(attrs = {
            if (value.isNotEmpty()) classes(FS.floatLabel, FS.floatLabelUp) else classes(FS.floatLabel)
        }) { Text(label) }
    }
}

/**
 * Телефон. Код страны один и не выбирается: сервер всё равно приводит
 * номер к +7XXXXXXXXXX и другой не примет.
 */
@Composable
fun PhoneField(digits: String, invalid: Boolean = false, onInput: (String) -> Unit) {
    Div({ classes(FS.phoneRow) }) {
        // Каждая часть — в своём <span>. Два голых текстовых узла подряд
        // флексбокс склеивает в один анонимный элемент, и `gap` в стиле
        // оказывался между ничем: флаг и «+7» стояли впритык.
        Div({ classes(FS.phonePrefix) }) {
            Span { Text("🇰🇿") }
            Span { Text("+7") }
        }
        Div({ classes(FS.fieldWrap); style { property("flex", "1") } }) {
            Input(InputType.Tel) {
                if (invalid) classes(FS.input, FS.inputBad) else classes(FS.input)
                attr("placeholder", " ")
                attr("inputmode", "numeric")
                attr("autocomplete", "tel-national")
                attr("aria-label", t("Номер телефона", "Телефон нөмірі", "Phone number"))
                value(formatPhone(digits))
                onInput { onInput(it.value.filter(Char::isDigit).take(10)) }
            }
            Label(attrs = {
                if (digits.isNotEmpty()) classes(FS.floatLabel, FS.floatLabelUp) else classes(FS.floatLabel)
            }) { Text(t("Номер телефона", "Телефон нөмірі", "Phone number")) }
        }
    }
}

/** Поле шестизначного кода из письма. */
@Composable
fun CodeField(code: String, onInput: (String) -> Unit, onSubmit: () -> Unit) {
    Input(InputType.Text) {
        classes(FS.codeInput)
        attr("placeholder", "••••••")
        attr("inputmode", "numeric")
        attr("autocomplete", "one-time-code")
        attr("aria-label", t("Код из письма", "Хаттағы код", "Emailed code"))
        value(code)
        onInput { onInput(it.value.filter(Char::isDigit).take(6)) }
        onKeyDown { if (it.key == "Enter" && code.length == 6) onSubmit() }
    }
}

/** 7001234567 → «700 123 45 67». */
fun formatPhone(digits: String): String {
    val d = digits.take(10)
    return buildString {
        d.forEachIndexed { i, c ->
            if (i == 3 || i == 6 || i == 8) append(' ')
            append(c)
        }
    }
}
