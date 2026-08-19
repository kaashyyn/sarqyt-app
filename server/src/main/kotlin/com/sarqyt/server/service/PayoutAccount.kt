package com.sarqyt.server.service

import com.sarqyt.api.ErrorCode
import com.sarqyt.api.PayoutAccountDto
import com.sarqyt.server.ApiException

/**
 * Приведение реквизитов заведения к одному виду и их проверка.
 *
 * Реквизиты набирают с бумаги или из банковского приложения: с пробелами
 * в IBAN, строчными буквами, дефисами в БИН. В панели их вечером копируют
 * в платёжку, поэтому в базе они должны лежать в том виде, в каком банк их
 * и ждёт, — а не в том, как их набрали.
 *
 * Проверка здесь настоящая, а не «не пусто»: платёж по кривому счёту не
 * отвергается на месте, а уходит и возвращается через день-два. Всё это
 * время заведение считает, что деньги в пути, а мы — что мы их отправили.
 *
 * Пустые реквизиты — законное состояние: заведение только подключилось и
 * счёт ещё не ввело. А вот половина реквизитов — нет.
 */
internal fun normalizePayoutAccount(raw: PayoutAccountDto): PayoutAccountDto? {
    val iban = raw.iban.filterNot(Char::isWhitespace).uppercase()
    val bic = raw.bic.filterNot(Char::isWhitespace).uppercase()
    val bin = raw.bin.filter(Char::isDigit)
    val name = raw.name.trim().take(200)

    val filled = listOf(iban, bic, bin, name).count(String::isNotEmpty)
    if (filled == 0) return null
    if (filled < 4) {
        throw ApiException(
            400,
            ErrorCode.VALIDATION,
            "Реквизиты заполняются целиком: счёт, БИК, БИН/ИИН и получатель",
        )
    }

    if (!isValidKzIban(iban)) {
        throw ApiException(400, ErrorCode.VALIDATION, "Проверьте номер счёта: он должен начинаться с KZ и содержать 20 знаков")
    }
    // БИК — только буквы и цифры: восемь знаков у банка, одиннадцать с
    // отделением. Списком банков не проверяем, он меняется без нас.
    if (bic.length !in 8..11 || !bic.all(Char::isLetterOrDigit)) {
        throw ApiException(400, ErrorCode.VALIDATION, "Проверьте БИК банка: например, CASPKZKA")
    }
    if (bin.length != 12) {
        throw ApiException(400, ErrorCode.VALIDATION, "БИН или ИИН — это 12 цифр")
    }
    if (name.length < 2) {
        throw ApiException(400, ErrorCode.VALIDATION, "Укажите получателя так, как он записан в банке")
    }

    return PayoutAccountDto(iban = iban, bic = bic, bin = bin, name = name)
}

/**
 * Казахстанский IBAN: `KZ`, две контрольные цифры и 16 знаков счёта.
 *
 * Контрольная сумма считается по ISO 13616 — той же, что и в банке:
 * первые четыре знака уезжают в конец, буквы становятся числами (A = 10),
 * и остаток от деления на 97 обязан быть единицей. Ловит именно то, ради
 * чего проверка и нужна: переставленные и потерянные цифры.
 */
private fun isValidKzIban(iban: String): Boolean {
    if (iban.length != 20 || !iban.startsWith("KZ")) return false
    if (!iban.all(Char::isLetterOrDigit)) return false

    val rearranged = iban.drop(4) + iban.take(4)
    // Остаток считаем по кускам: число из 20 знаков в Long не помещается,
    // а остаток от деления на 97 позволяет идти слева направо.
    var remainder = 0
    for (ch in rearranged) {
        val value = if (ch.isDigit()) ch - '0' else ch - 'A' + 10
        remainder = if (value > 9) (remainder * 100 + value) % 97 else (remainder * 10 + value) % 97
    }
    return remainder == 1
}
