package com.sarqyt.server.service

import com.sarqyt.api.SERVICE_FEE_PERCENT
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.PDType0Font
import org.slf4j.LoggerFactory
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val log = LoggerFactory.getLogger("Contract")

/**
 * Редакция шаблона договора.
 *
 * Меняется вместе с текстом ниже — и только вместе с ним. По ней видно,
 * что именно подписал конкретный партнёр: правки юриста дают новую
 * редакцию, а подписанные договоры остаются в прежней навсегда. Иначе
 * через год никто не скажет, под каким текстом стоит подпись.
 */
const val CONTRACT_TEMPLATE_VERSION = "2026-08-19"

/** Наша сторона договора. Меняется реже, чем текст, но лежит рядом с ним. */
object Operator {
    const val NAME = "Индивидуальный предприниматель «Wectas»"
    const val PERSON = "Қараұл Шыңғыс Нұрланұлы"
    const val IIN = "050514550348"
    const val ADDRESS = "Республика Казахстан, г. Алматы, пр. Гагарина, 133/8"
    const val EMAIL = "karaulsyngys89@gmail.com"
}

/**
 * Данные конкретного договора: всё, чем один договор отличается от другого.
 */
data class ContractFacts(
    val number: String,
    val date: LocalDate,
    val partnerName: String,
    /** БИН ТОО или ИИН предпринимателя — из реквизитов заведения. */
    val partnerBin: String,
    val partnerAddress: String,
    val partnerEmail: String,
    val iban: String,
    val bic: String,
    val payee: String,
    /** Постоянная часть цены за сервис, ₸. */
    val serviceFee: Int,
    val siteUrl: String
)

/**
 * Сборка PDF договора присоединения.
 *
 * PDF, а не HTML и не .docx: подписывается файл целиком, и человек должен
 * видеть ровно то, что подписывает. HTML выглядит по-разному в разных
 * браузерах, .docx — в разных версиях Word; PDF показывает одно и то же
 * всем, включая суд.
 *
 * Текст живёт здесь же, в коде, а не в базе: договор — часть поведения
 * сервиса, и менять его должен тот же процесс ревью, что и цену за сервис.
 * Правки юриста приезжают правкой этого файла и новой [CONTRACT_TEMPLATE_VERSION].
 */
class ContractDocument(private val fontPath: String = "") {

    private val font: Path = resolveFont(fontPath)

    fun render(facts: ContractFacts): ByteArray {
        val document = PDDocument()
        val typeface = Files.newInputStream(font).use { PDType0Font.load(document, it, true) }

        val writer = PageWriter(document, typeface)
        writer.title("ДОГОВОР ПРИСОЕДИНЕНИЯ № ${facts.number}")
        writer.centered("г. Алматы · ${facts.date.format(HUMAN_DATE)}")
        writer.centered("Редакция шаблона ${CONTRACT_TEMPLATE_VERSION}")
        writer.gap()

        writer.heading("1. Стороны")
        writer.text(
            "Оператор: ${Operator.NAME} (${Operator.PERSON}), ИИН ${Operator.IIN}, " +
                "${Operator.ADDRESS}, e-mail ${Operator.EMAIL}.",
        )
        writer.text(
            "Партнёр: ${facts.partnerName}, БИН/ИИН ${facts.partnerBin}, ${facts.partnerAddress}, " +
                "e-mail ${facts.partnerEmail}.",
        )
        writer.text(
            "Банковские реквизиты Партнёра: получатель ${facts.payee}, счёт ${facts.iban}, " +
                "БИК ${facts.bic}, Кбе 17.",
        )

        writer.heading("2. Предмет договора")
        writer.text(
            "Партнёр присоединяется к публичной оферте Оператора, опубликованной по адресу " +
                "${facts.siteUrl}/legal, и поручает Оператору размещать на витрине Sarqyt App " +
                "и продавать от своего имени продукцию Партнёра — сюрприз-боксы и отдельные позиции — " +
                "с последующей выдачей их покупателю в заведении Партнёра.",
        )
        writer.text(
            "Оператор не является продавцом продуктов питания и не отвечает за их состав, " +
                "качество и сроки годности. Оператор отвечает за работу платформы: приём заказа, " +
                "приём оплаты и перечисление доли Партнёра.",
        )

        writer.heading("3. Цена за сервис и расчёты")
        writer.text(
            "Покупатель оплачивает цену бокса, установленную Партнёром, и сверх неё — цену " +
                "за сервис Оператора: ${facts.serviceFee} тенге плюс $SERVICE_FEE_PERCENT% от цены бокса. " +
                "Из выручки Партнёра не удерживается ничего: цена бокса доходит до него целиком.",
        )
        writer.text(
            "Оплата покупателя поступает Оператору. Доля Партнёра — сумма цен выданных и " +
                "не забранных покупателем боксов — перечисляется Оператором на банковский счёт " +
                "Партнёра, указанный в разделе 1, в вечер того же дня, одной суммой за день.",
        )
        writer.text(
            "Не забранный покупателем бокс оплачивается Партнёру наравне с выданным: продукция " +
                "была собрана и снята с продажи.",
        )
        writer.text(
            "Расшифровка по каждому заказу доступна Партнёру в кабинете. Партнёр вправе " +
                "потребовать акт сверки за любой период.",
        )

        writer.heading("4. Обязанности Партнёра")
        writer.text(
            "Партнёр обязуется: выдавать оплаченный бокс по коду выдачи в указанное им окно " +
                "времени; указывать состав и сроки годности в объёме, требуемом законодательством " +
                "Республики Казахстан; не выставлять продукцию с истёкшим сроком годности; " +
                "поддерживать актуальность своей карточки и банковских реквизитов в кабинете.",
        )
        writer.text(
            "Партнёр самостоятельно отвечает перед покупателем и государственными органами " +
                "за качество и безопасность продукции.",
        )

        writer.heading("5. Персональные данные")
        writer.text(
            "Стороны обрабатывают персональные данные покупателей и сотрудников в соответствии " +
                "с Законом Республики Казахстан «О персональных данных и их защите». Оператор " +
                "передаёт Партнёру только те данные, без которых невозможна выдача заказа.",
        )

        writer.heading("6. Срок и расторжение")
        writer.text(
            "Договор вступает в силу с момента подписания его Партнёром электронной цифровой " +
                "подписью и действует бессрочно. Любая из Сторон вправе расторгнуть договор, " +
                "предупредив другую за 14 календарных дней. Расторжение не отменяет обязанности " +
                "Оператора перечислить долю за уже выданные боксы.",
        )

        writer.heading("7. Подписание")
        writer.text(
            "Договор подписывается электронной цифровой подписью Партнёра, выданной " +
                "Национальным удостоверяющим центром Республики Казахстан. В силу статьи 7 " +
                "Закона Республики Казахстан «Об электронном документе и электронной цифровой " +
                "подписи» электронный документ, заверенный ЭЦП, равнозначен документу на " +
                "бумажном носителе с собственноручной подписью и печатью.",
        )
        writer.text(
            "Со стороны Оператора договор является офертой, размещённой публично; отдельная " +
                "подпись Оператора не требуется.",
        )
        writer.text(
            "Подписанный комплект — этот файл и файл подписи формата CMS (.p7s) — хранится " +
                "в кабинете Партнёра и доступен обеим Сторонам для скачивания.",
        )

        writer.gap()
        writer.text(
            "Приложения (опубликованы по адресу ${facts.siteUrl}/legal и являются частью " +
                "договора): тарифы и комиссии; регламент работы; политика конфиденциальности; " +
                "правила возврата и отмены; политика оплаты.",
        )

        writer.close()

        val out = ByteArrayOutputStream()
        document.use { it.save(out) }
        return out.toByteArray()
    }

    /**
     * Шрифт с кириллицей.
     *
     * Стандартные четырнадцать шрифтов PDF кириллицу не содержат вовсе:
     * без внешнего файла договор собрался бы с пустыми прямоугольниками
     * вместо текста. В образе шрифт ставится пакетом (см. server/Dockerfile),
     * на ноутбуке разработчика берётся системный.
     */
    private fun resolveFont(configured: String): Path {
        val candidates = listOfNotNull(
            configured.takeIf(String::isNotBlank),
            "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
            "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf",
            "/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf",
            "/Library/Fonts/Arial Unicode.ttf",
            "/System/Library/Fonts/Supplemental/Arial Unicode.ttf",
            "/System/Library/Fonts/Supplemental/Arial.ttf",
        )
        val found = candidates.map(Path::of).firstOrNull(Files::isRegularFile)
        if (found == null) {
            log.error(
                "Шрифта с кириллицей нет ни по одному из путей {}. Договор собрать нечем — " +
                    "поставь fonts-dejavu-core или задай CONTRACT_FONT.",
                candidates,
            )
            error("Нет шрифта для договора")
        }
        return found
    }

    private companion object {
        val HUMAN_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy 'года'", Locale("ru"))
    }
}

/** SHA-256 подписываемых байт: по нему сверяют скачанный файл. */
fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/**
 * Текст, разложенный по страницам A4.
 *
 * Отдельный класс, потому что PDFBox не умеет ни переносов, ни новой
 * страницы по заполнению: он рисует строку в точке. Всё, что ниже, —
 * это ровно та арифметика, которой в нём нет.
 */
private class PageWriter(private val document: PDDocument, private val font: PDType0Font) {

    private var page = newPage()
    private var stream = PDPageContentStream(document, page)
    private var y = TOP

    fun title(text: String) {
        line(text, size = 13f, centered = true)
        y -= 6f
    }

    fun centered(text: String) = line(text, size = 10f, centered = true)

    fun heading(text: String) {
        y -= 8f
        line(text, size = 11f)
        y -= 2f
    }

    fun text(paragraph: String) {
        wrap(paragraph, BODY_SIZE).forEach { line(it, BODY_SIZE) }
        y -= 6f
    }

    fun gap() {
        y -= 10f
    }

    fun close() = stream.close()

    private fun line(raw: String, size: Float, centered: Boolean = false) {
        if (y < BOTTOM) newPageBreak()
        val text = safe(raw)
        val width = font.getStringWidth(text) / 1000f * size
        val x = if (centered) (PDRectangle.A4.width - width) / 2 else MARGIN
        stream.beginText()
        stream.setFont(font, size)
        stream.newLineAtOffset(x, y)
        stream.showText(text)
        stream.endText()
        y -= size * LINE_HEIGHT
    }

    /**
     * Знаки, которых нет в шрифте.
     *
     * Название заведения приходит из формы: там бывает и эмодзи, и знак
     * тенге, которого нет в старых шрифтах. PDFBox на таком знаке падает
     * — то есть договор не собрался бы вовсе из-за сердечка в названии
     * пекарни. Выбрасываем такие знаки: договор без эмодзи лучше, чем
     * отсутствие договора.
     */
    private fun safe(text: String): String = buildString {
        text.forEach { ch ->
            val encodable = runCatching { font.encode(ch.toString()) }.isSuccess
            if (encodable) append(ch) else if (!isEmpty() && last() != ' ') append(' ')
        }
    }.trim()

    /** Перенос по словам: в PDF строка не переносится сама. */
    private fun wrap(rawText: String, size: Float): List<String> {
        val text = safe(rawText)
        val limit = PDRectangle.A4.width - MARGIN * 2
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        text.split(' ').forEach { word ->
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (font.getStringWidth(candidate) / 1000f * size <= limit) {
                current = StringBuilder(candidate)
            } else {
                if (current.isNotEmpty()) lines += current.toString()
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) lines += current.toString()
        return lines
    }

    private fun newPageBreak() {
        stream.close()
        page = newPage()
        stream = PDPageContentStream(document, page)
        y = TOP
    }

    private fun newPage() = PDPage(PDRectangle.A4).also(document::addPage)

    private companion object {
        const val MARGIN = 56f
        const val TOP = 780f
        const val BOTTOM = 64f
        const val BODY_SIZE = 10f
        const val LINE_HEIGHT = 1.45f
    }
}
