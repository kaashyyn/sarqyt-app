package com.sarqyt.server.service

/**
 * Реестр платежей: файл, который загружают в кабинет банка вместо того,
 * чтобы набивать переводы по одному.
 *
 * Смысл файла не в экономии нажатий, а в том, что реквизиты в нём никто
 * не набирает руками. Счёт, БИН, сумма, КНП и КБе приезжают из базы
 * ровно такими, какими их проверили при подключении заведения, и
 * подписываются одной ЭЦП целиком. Опечататься негде.
 *
 * Формат — CSV с точкой с запятой и BOM: так его открывает Excel
 * с русскими буквами, и так его принимает импорт платёжных поручений
 * в интернет-банках. Банки различаются набором и порядком колонок,
 * поэтому формат вынесен сюда отдельной функцией: под другой банк
 * пишется соседняя, а всё остальное — очередь, статусы, сверка —
 * остаётся как есть.
 */

/** Коды и назначение платежа общие с ботом и панелью — см. [com.sarqyt.api.PAYOUT_KNP]. */
const val PAYOUT_KNP = com.sarqyt.api.PAYOUT_KNP

fun payoutKbe(bin: String): String = com.sarqyt.api.payoutKbe(bin)

/**
 * Одна строка реестра — один перевод одному заведению.
 *
 * Реквизиты лежат здесь копией, а не ссылкой на заведение: файл
 * отражает тот вечер, когда его собрали, и переехавший назавтра счёт
 * не должен менять уже отданную в банк бумагу.
 */
data class PayoutRegistryRow(
    val payoutId: String,
    val merchantName: String,
    val iban: String,
    val bic: String,
    val bin: String,
    val payeeName: String,
    val amount: Int,
    val orders: Int,
)

/** Назначение платежа в файле реестра: с номером перевода. */
fun payoutPurpose(row: PayoutRegistryRow): String = com.sarqyt.api.payoutPurpose(row.orders, row.payoutId)

/**
 * Реестр целиком.
 *
 * Заголовок на месте намеренно: импорт в банке спрашивает, какая
 * колонка чему соответствует, и делать это вслепую по номерам — тот
 * самый способ отправить сумму в поле БИН.
 */
fun payoutRegistryCsv(rows: List<PayoutRegistryRow>): String {
    val header = listOf(
        "Получатель",
        "БИН/ИИН",
        "IBAN",
        "БИК",
        "Сумма",
        "КНП",
        "КБе",
        "Назначение платежа",
    )

    val lines = buildList {
        add(header.joinToString(CSV_SEPARATOR))
        rows.forEach { row ->
            add(
                listOf(
                    row.payeeName,
                    row.bin,
                    row.iban,
                    row.bic,
                    row.amount.toString(),
                    PAYOUT_KNP,
                    payoutKbe(row.bin),
                    payoutPurpose(row),
                ).joinToString(CSV_SEPARATOR, transform = ::csvCell),
            )
        }
    }

    // BOM — не украшение: без него Excel читает файл как ANSI, и
    // получатель в кабинете банка выглядит как набор вопросительных
    // знаков ещё до того, как платёж уйдёт.
    return BOM + lines.joinToString(CSV_NEWLINE) + CSV_NEWLINE
}

private const val CSV_SEPARATOR = ";"

/** Windows-перевод строки: файл читает банковский кабинет, а не мы. */
private const val CSV_NEWLINE = "\r\n"

private const val BOM = "﻿"

/**
 * Ячейка в кавычках, если внутри есть разделитель, кавычка или перенос.
 *
 * Название заведения приходит из заявки и содержит что угодно, включая
 * точку с запятой. Незакавыченная, она разъезжает строку на две, и в
 * банк уходит платёж с суммой из соседней колонки.
 */
private fun csvCell(value: String): String {
    val clean = value.replace('\n', ' ').replace('\r', ' ').trim()
    return if (clean.contains(CSV_SEPARATOR) || clean.contains('"')) {
        "\"" + clean.replace("\"", "\"\"") + "\""
    } else {
        clean
    }
}
