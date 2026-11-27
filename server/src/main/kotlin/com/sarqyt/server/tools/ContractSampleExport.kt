package com.sarqyt.server.tools

import com.sarqyt.server.service.ContractBlock
import com.sarqyt.server.service.ContractDocument
import com.sarqyt.server.service.ContractFacts
import java.io.File
import java.time.LocalDate

/**
 * Образец договора присоединения для сайта (`01_dogovor_prisoedineniya_partner.docx`).
 *
 * Текст берётся из того же [ContractDocument.content], из которого собирается
 * подписываемый PDF, — иначе образец и подписываемый файл разъехались бы при
 * первой правке. Здесь только выгрузка блоков в JSON; .docx из них собирает
 * `tools/generate_legal_package.py` тем же оформлением, что и весь комплект
 * (Times New Roman 12 pt, чёрный текст).
 *
 * Запуск: `./gradlew :server:exportContractSample -Pout=build/contract-sample.json`.
 */
fun main(args: Array<String>) {
    val out = File(args.firstOrNull() ?: "build/contract-sample.json")
    val blank = "____________________"
    val facts = ContractFacts(
        number = "SRQ-________",
        date = args.getOrNull(1)?.takeIf(String::isNotBlank)?.let(LocalDate::parse) ?: LocalDate.now(),
        partnerName = blank,
        partnerBin = "____________",
        partnerAddress = blank,
        partnerEmail = blank,
        iban = blank,
        bic = "__________",
        payee = blank,
        serviceFee = 0,
        siteUrl = "https://sarqytapp.com",
    )
    val document = ContractDocument()
    val blocks = document.content(facts).joinToString(",\n", "[\n", "\n]\n") { block ->
        when (block) {
            is ContractBlock.Title -> item("title", block.text)
            is ContractBlock.Centered -> item("centered", block.text)
            is ContractBlock.Heading -> item("heading", block.text)
            is ContractBlock.Paragraph -> item("text", block.text)
            ContractBlock.Gap -> item("gap", "")
        }
    }
    out.parentFile?.mkdirs()
    out.writeText(blocks)
    // Тот же образец в PDF — посмотреть вёрстку подписываемого файла глазами.
    File(out.path.removeSuffix(".json") + ".pdf").writeBytes(document.render(facts))
    println("Образец договора: ${out.absolutePath}")
}

private fun item(kind: String, text: String) = """  {"kind": "$kind", "text": ${json(text)}}"""

private fun json(text: String): String = buildString {
    append('"')
    text.forEach { ch ->
        when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (ch < ' ') append("\\u%04x".format(ch.code)) else append(ch)
        }
    }
    append('"')
}
