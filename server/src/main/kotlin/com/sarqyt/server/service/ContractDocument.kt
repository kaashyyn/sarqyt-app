package com.sarqyt.server.service

import com.sarqyt.api.SERVICE_FEE_PERCENT
import com.sarqyt.api.payoutKbe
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
const val CONTRACT_TEMPLATE_VERSION = "2026-12-02"

/** Наша сторона договора. Меняется реже, чем текст, но лежит рядом с ним. */
object Operator {
    const val NAME = "Индивидуальный предприниматель «Wectas»"
    const val PERSON = "Қараұл Шынғыс Нұрланұлы"
    const val IIN = "050514550348"
    const val ADDRESS = "Республика Казахстан, г. Алматы, пр. Гагарина, 133/8"
    const val EMAIL = "info@sarqytapp.com"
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

/** Блок текста договора: из них собираются и PDF, и образец .docx. */
sealed interface ContractBlock {
    data class Title(val text: String) : ContractBlock
    data class Centered(val text: String) : ContractBlock
    data class Heading(val text: String) : ContractBlock
    data class Paragraph(val text: String) : ContractBlock
    data object Gap : ContractBlock
}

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

    private val fonts: Pair<Path, Path> = resolveFonts(fontPath)

    fun render(facts: ContractFacts): ByteArray {
        val document = PDDocument()
        val regular = Files.newInputStream(fonts.first).use { PDType0Font.load(document, it, true) }
        val bold = if (fonts.second == fonts.first) regular
        else Files.newInputStream(fonts.second).use { PDType0Font.load(document, it, true) }

        val writer = PageWriter(document, regular, bold)
        content(facts).forEach { block ->
            when (block) {
                is ContractBlock.Title -> writer.title(block.text)
                is ContractBlock.Centered -> writer.centered(block.text)
                is ContractBlock.Heading -> writer.heading(block.text)
                is ContractBlock.Paragraph -> writer.text(block.text)
                ContractBlock.Gap -> writer.gap()
            }
        }
        writer.close()

        val out = ByteArrayOutputStream()
        document.use { it.save(out) }
        return out.toByteArray()
    }

    /**
     * Текст договора по блокам.
     *
     * Отдельно от вёрстки, потому что из этого же текста собирается и
     * образец .docx для сайта: два текста одного договора разъезжаются
     * при первой же правке, и партнёр читает одно, а подписывает другое.
     */
    fun content(facts: ContractFacts): List<ContractBlock> = buildList {
        fun title(text: String) = add(ContractBlock.Title(text))
        fun centered(text: String) = add(ContractBlock.Centered(text))
        fun heading(text: String) = add(ContractBlock.Heading(text))
        fun text(text: String) = add(ContractBlock.Paragraph(text))

        val legal = "${facts.siteUrl}/legal-documents"

        title("ДОГОВОР ПРИСОЕДИНЕНИЯ № ${facts.number}")
        centered("о размещении предложений Партнёра на платформе Sarqyt App")
        centered("г. Алматы · ${facts.date.format(HUMAN_DATE)}")
        centered("Редакция шаблона ${CONTRACT_TEMPLATE_VERSION}")
        add(ContractBlock.Gap)

        heading("1. Стороны и порядок заключения")
        text(
            "1.1. Оператор: ${Operator.NAME} (${Operator.PERSON}), ИИН ${Operator.IIN}, " +
                "${Operator.ADDRESS}, e-mail ${Operator.EMAIL}.",
        )
        text(
            "1.2. Партнёр: ${facts.partnerName}, БИН/ИИН ${facts.partnerBin}, ${facts.partnerAddress}, " +
                "e-mail ${facts.partnerEmail}. Банковские реквизиты Партнёра: получатель ${facts.payee}, " +
                "счёт ${facts.iban}, БИК ${facts.bic}, Кбе ${payoutKbe(facts.partnerBin)}.",
        )
        text(
            "1.3. Договор является договором присоединения (статья 389 Гражданского кодекса " +
                "Республики Казахстан): его условия определены Оператором в стандартной форме и " +
                "принимаются Партнёром не иначе как путём присоединения к ним в целом. Условия " +
                "заключаются на основании публичной оферты Оператора для партнёров (статья 395 " +
                "Гражданского кодекса Республики Казахстан).",
        )
        text(
            "1.4. Публичная оферта для партнёров и приложения, опубликованные по адресу $legal, " +
                "являются неотъемлемой частью Договора. При расхождении между ними и настоящим " +
                "Договором применяется настоящий Договор.",
        )

        heading("2. Термины")
        text(
            "2.1. Платформа — сайт sarqytapp.com, мобильные приложения Sarqyt App и кабинет " +
                "Партнёра. Покупатель — лицо, оформившее заказ на Платформе. Бокс — набор продукции " +
                "Партнёра (в том числе сюрприз-бокс) или отдельная позиция, предлагаемые на Платформе. " +
                "Окно выдачи — указанный Партнёром интервал времени, в который Покупатель получает " +
                "Бокс. Код выдачи — код, по которому Партнёр выдаёт оплаченный Бокс.",
        )

        heading("3. Предмет договора")
        text(
            "3.1. Партнёр поручает, а Оператор обязуется от имени и за счёт Партнёра: размещать " +
                "предложения Партнёра на Платформе; принимать от Покупателей заказы и передавать их " +
                "Партнёру; принимать от Покупателей оплату цены Боксов и перечислять её Партнёру " +
                "в порядке раздела 5. К отношениям Сторон применяются нормы Гражданского кодекса " +
                "Республики Казахстан о договоре поручения в части, не урегулированной Договором.",
        )
        text(
            "3.2. Продавцом продукции является Партнёр. Договор купли-продажи продукции " +
                "заключается между Покупателем и Партнёром; Оператор его стороной не является " +
                "и не отвечает за состав, качество, безопасность, маркировку и сроки годности " +
                "продукции.",
        )

        heading("4. Вознаграждение Оператора")
        text(
            "4.1. Вознаграждением Оператора является цена за сервис, которую Покупатель оплачивает " +
                "сверх цены Бокса: $SERVICE_FEE_PERCENT% от цены Бокса с округлением до целого тенге. " +
                "Партнёр вознаграждение Оператору не уплачивает; цена Бокса перечисляется Партнёру " +
                "без удержания вознаграждения.",
        )
        text(
            "4.2. Об изменении размера цены за сервис Оператор уведомляет Партнёра через кабинет " +
                "и по электронной почте не менее чем за 10 календарных дней. Изменение не " +
                "распространяется на заказы, оплаченные до его вступления в силу.",
        )

        heading("5. Расчёты")
        text(
            "5.1. Денежные средства, полученные Оператором от Покупателей в оплату цены Боксов, " +
                "подлежат перечислению Партнёру. Перечислению подлежит цена Боксов по заказам со " +
                "статусами «Получен» и «Не забрали». Бокс, не полученный Покупателем в Окно выдачи, " +
                "оплачивается Партнёру наравне с выданным: продукция была подготовлена и снята " +
                "с продажи.",
        )
        text(
            "5.2. Оператор перечисляет Партнёру причитающуюся сумму ежедневно, одним платежом " +
                "за день, не позднее следующего рабочего дня после дня выдачи, на счёт, указанный " +
                "в пункте 1.2, а после его изменения в кабинете — на новый счёт. Срок зачисления " +
                "зависит от банка получателя. Партнёр отвечает за достоверность своих реквизитов.",
        )
        text(
            "5.3. Если заказ отменён до выдачи, не исполнен Партнёром либо оплата возвращена " +
                "Покупателю из-за недостатков продукции, за которые отвечает Партнёр, цена Бокса " +
                "Партнёру не перечисляется, а перечисленная ранее засчитывается в счёт ближайших " +
                "выплат. Каждая такая операция отражается в кабинете с указанием заказа и причины.",
        )
        text(
            "5.4. Расшифровка по каждому заказу и каждой выплате доступна Партнёру в кабинете и " +
                "является отчётом Оператора об исполнении поручения. По запросу Партнёра Оператор " +
                "в течение 5 рабочих дней составляет акт-отчёт о взаиморасчётах за указанный период. " +
                "Возражения по отчёту направляются в течение 5 рабочих дней с его получения; при их " +
                "отсутствии отчёт считается принятым.",
        )
        text(
            "5.5. Каждая Сторона самостоятельно исполняет налоговые обязательства по своим доходам: " +
                "Оператор — по вознаграждению, Партнёр — по выручке от реализации продукции. " +
                "Обязанности по применению контрольно-кассовых машин и выдаче Покупателю документов " +
                "об оплате Стороны исполняют в соответствии с налоговым законодательством " +
                "Республики Казахстан.",
        )

        heading("6. Обязанности Партнёра")
        text(
            "6.1. Партнёр обязуется: выдавать оплаченный Бокс по Коду выдачи в указанное им Окно " +
                "выдачи; размещать достоверные сведения о продукции, в том числе о составе, " +
                "аллергенах и сроках годности, в объёме, требуемом законодательством Республики " +
                "Казахстан о безопасности пищевой продукции и о защите прав потребителей; не " +
                "предлагать продукцию с истёкшим сроком годности или иным образом небезопасную; " +
                "размещать только те фотографии и обозначения, на которые у него есть права; " +
                "поддерживать актуальность карточки заведения и банковских реквизитов в кабинете. " +
                "Партнёр соглашается, что его наименование и БИН/ИИН из реквизитов показываются " +
                "Покупателям в карточке Бокса как сведения о продавце.",
        )
        text(
            "6.2. Партнёр самостоятельно отвечает перед Покупателями и государственными органами " +
                "за качество и безопасность продукции и возмещает Оператору документально " +
                "подтверждённые расходы, понесённые Оператором по требованиям, вызванным " +
                "нарушением Партнёром пункта 6.1.",
        )
        text(
            "6.3. Наименование Sarqyt, логотип, оформление Платформы и её персонаж — кот-маскот " +
                "во всех позах и вариантах изображения (далее — Персонаж) — принадлежат Оператору. " +
                "Партнёр вправе на срок действия Договора использовать их без изменений только для " +
                "сообщения о том, что его продукция доступна в Sarqyt. Иное использование, в том " +
                "числе изменение Персонажа, создание сходных с ним до степени смешения персонажей, " +
                "его использование на товарах, в собственной рекламе, обозначениях и при обучении " +
                "моделей искусственного интеллекта, допускается только с письменного согласия " +
                "Оператора. После прекращения Договора Партнёр прекращает такое использование.",
        )

        heading("7. Обязанности Оператора")
        text(
            "7.1. Оператор обязуется: обеспечивать работу Платформы и кабинета Партнёра, за " +
                "исключением плановых и аварийных технических работ; передавать Партнёру заказы " +
                "в момент их оплаты; перечислять Партнёру денежные средства в порядке раздела 5; " +
                "хранить подписанный Договор и файл подписи и предоставлять их Партнёру; " +
                "уведомлять Партнёра об изменении условий в порядке, установленном Договором.",
        )
        text(
            "7.2. Оператор заверяет, что Персонаж, логотип и оформление Платформы созданы " +
                "Оператором самостоятельно, не заимствованы у третьих лиц и не нарушают их прав; " +
                "сторонние элементы оформления (наборы иконок) используются на условиях их " +
                "открытых лицензий.",
        )

        heading("8. Персональные данные и конфиденциальность")
        text(
            "8.1. Стороны обрабатывают персональные данные в соответствии с Законом Республики " +
                "Казахстан «О персональных данных и их защите» и Цифровым кодексом Республики " +
                "Казахстан. Оператор передаёт Партнёру только данные, необходимые для выдачи " +
                "заказа; Партнёр использует их исключительно для выдачи заказа, не передаёт " +
                "третьим лицам, принимает меры по их защите и уничтожает их по достижении этой " +
                "цели. О нарушении безопасности таких данных Партнёр сообщает Оператору " +
                "незамедлительно, не позднее одного рабочего дня с момента обнаружения.",
        )
        text(
            "8.2. Стороны не раскрывают третьим лицам сведения о коммерческой деятельности друг " +
                "друга, ставшие им известными в связи с Договором, кроме случаев, предусмотренных " +
                "законодательством. Обязанность действует в течение срока Договора и трёх лет " +
                "после его прекращения.",
        )

        heading("9. Ответственность")
        text(
            "9.1. За неисполнение или ненадлежащее исполнение Договора Стороны отвечают в " +
                "соответствии с законодательством Республики Казахстан. Оператор не отвечает " +
                "за задержку зачисления, вызванную действиями банков и платёжных организаций, " +
                "при условии своевременной отправки платежа.",
        )
        text(
            "9.2. Стороны освобождаются от ответственности, если неисполнение вызвано " +
                "обстоятельствами непреодолимой силы. Сторона, для которой они наступили, " +
                "уведомляет другую Сторону в течение 5 рабочих дней.",
        )

        heading("10. Срок, изменение и расторжение")
        text(
            "10.1. Договор вступает в силу с момента его подписания Партнёром электронной " +
                "цифровой подписью и действует бессрочно.",
        )
        text(
            "10.2. Изменения текста Договора оформляются его новой редакцией и вступают в силу " +
                "для Партнёра с момента подписания им новой редакции; до этого действует " +
                "подписанная Партнёром редакция. Размер цены за сервис изменяется в порядке " +
                "пункта 4.2.",
        )
        text(
            "10.3. Любая Сторона вправе отказаться от Договора, уведомив другую Сторону через " +
                "кабинет или по электронной почте не менее чем за 14 календарных дней. Оператор " +
                "вправе немедленно приостановить размещение предложений Партнёра при угрозе " +
                "жизни или здоровью Покупателей, уведомив Партнёра с указанием причины.",
        )
        text(
            "10.4. Прекращение Договора не освобождает Оператора от обязанности перечислить " +
                "Партнёру денежные средства по заказам, выданным до прекращения, а Стороны — " +
                "от исполнения иных обязательств, возникших до прекращения.",
        )

        heading("11. Разрешение споров")
        text(
            "11.1. Договор регулируется правом Республики Казахстан. Споры разрешаются путём " +
                "переговоров и в претензионном порядке; срок ответа на претензию — 15 календарных " +
                "дней с её получения. При недостижении согласия спор передаётся в суд по месту " +
                "нахождения Оператора (г. Алматы), если иное не установлено законом.",
        )

        heading("12. Подписание и уведомления")
        text(
            "12.1. Договор подписывается электронной цифровой подписью Партнёра, выданной " +
                "Национальным удостоверяющим центром Республики Казахстан. В силу пункта 2 " +
                "статьи 49 и пункта 2 статьи 62 Цифрового кодекса Республики Казахстан от 9 января " +
                "2026 года № 255-VIII электронная цифровая подпись равнозначна собственноручной " +
                "подписи, а электронный документ, удостоверенный ею, равнозначен подписанному " +
                "документу на бумажном носителе.",
        )
        text(
            "12.2. Со стороны Оператора Договор является публичной офертой; подписание его " +
                "Партнёром является полным и безоговорочным акцептом, отдельная подпись Оператора " +
                "не требуется. Подписанный комплект — настоящий файл и файл подписи формата CMS " +
                "(.p7s) — хранится в кабинете Партнёра и доступен обеим Сторонам.",
        )
        text(
            "12.3. Уведомления направляются через кабинет Партнёра или по адресам электронной " +
                "почты, указанным в разделе 1, и считаются полученными в день отправки. Каждая " +
                "Сторона своевременно сообщает об изменении своего адреса электронной почты.",
        )

        add(ContractBlock.Gap)
        text(
            "Приложения (опубликованы по адресу $legal и являются частью Договора): публичная " +
                "оферта для партнёров; тарифы и комиссии; регламент работы партнёра; политика " +
                "конфиденциальности; правила возврата и отмены заказа; политика оплаты.",
        )
    }

    /**
     * Шрифт договора — Times New Roman, как во всём юридическом комплекте.
     *
     * Стандартные четырнадцать шрифтов PDF кириллицу не содержат вовсе,
     * поэтому файл шрифта нужен снаружи. Сам Times New Roman в Linux-образ
     * поставить нельзя (лицензия Microsoft), поэтому в образе стоит
     * Liberation Serif — его метрически совместимая замена: те же ширины
     * знаков и та же вёрстка строк. На Mac берётся настоящий Times New Roman.
     * CONTRACT_FONT перекрывает выбор (жирное начертание тогда — тот же файл).
     * DejaVu — последний запасной вариант, чтобы договор собрался хоть как-то.
     */
    private fun resolveFonts(configured: String): Pair<Path, Path> {
        val candidates: List<Pair<String, String>> = listOfNotNull(
            configured.takeIf(String::isNotBlank)?.let { it to it },
            "/System/Library/Fonts/Supplemental/Times New Roman.ttf" to
                "/System/Library/Fonts/Supplemental/Times New Roman Bold.ttf",
            "/Library/Fonts/Times New Roman.ttf" to "/Library/Fonts/Times New Roman Bold.ttf",
            "/usr/share/fonts/truetype/msttcorefonts/Times_New_Roman.ttf" to
                "/usr/share/fonts/truetype/msttcorefonts/Times_New_Roman_Bold.ttf",
            "/usr/share/fonts/truetype/liberation2/LiberationSerif-Regular.ttf" to
                "/usr/share/fonts/truetype/liberation2/LiberationSerif-Bold.ttf",
            "/usr/share/fonts/truetype/liberation/LiberationSerif-Regular.ttf" to
                "/usr/share/fonts/truetype/liberation/LiberationSerif-Bold.ttf",
            "/usr/share/fonts/truetype/dejavu/DejaVuSerif.ttf" to
                "/usr/share/fonts/truetype/dejavu/DejaVuSerif-Bold.ttf",
            "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf" to
                "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
        )
        val found = candidates.firstOrNull { (regular, _) -> Files.isRegularFile(Path.of(regular)) }
        if (found == null) {
            log.error(
                "Шрифта с кириллицей нет ни по одному из путей {}. Договор собрать нечем — " +
                    "поставь fonts-liberation или задай CONTRACT_FONT.",
                candidates.map { it.first },
            )
            error("Нет шрифта для договора")
        }
        val regular = Path.of(found.first)
        val bold = Path.of(found.second).takeIf(Files::isRegularFile) ?: regular
        return regular to bold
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
private class PageWriter(
    private val document: PDDocument,
    private val font: PDType0Font,
    private val bold: PDType0Font,
) {

    private var page = newPage()
    private var stream = PDPageContentStream(document, page)
    private var y = TOP

    // Весь договор — 12 pt, как и остальной юридический комплект; заголовки
    // отличаются только жирным начертанием. Цвет — чёрный по белому (по
    // умолчанию PDF), никаких цветных выделений.
    fun title(text: String) {
        wrap(text, BODY_SIZE, bold).forEach { line(it, BODY_SIZE, centered = true, face = bold) }
        y -= 6f
    }

    fun centered(text: String) = wrap(text, BODY_SIZE).forEach { line(it, BODY_SIZE, centered = true) }

    fun heading(text: String) {
        y -= 8f
        wrap(text, BODY_SIZE, bold).forEach { line(it, BODY_SIZE, face = bold) }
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

    private fun line(raw: String, size: Float, centered: Boolean = false, face: PDType0Font = font) {
        if (y < BOTTOM) newPageBreak()
        val text = safe(raw, face)
        val width = face.getStringWidth(text) / 1000f * size
        val x = if (centered) (PDRectangle.A4.width - width) / 2 else MARGIN
        stream.beginText()
        stream.setFont(face, size)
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
    private fun safe(text: String, face: PDType0Font = font): String = buildString {
        text.forEach { ch ->
            val encodable = runCatching { face.encode(ch.toString()) }.isSuccess
            if (encodable) append(ch) else if (!isEmpty() && last() != ' ') append(' ')
        }
    }.trim()

    /** Перенос по словам: в PDF строка не переносится сама. */
    private fun wrap(rawText: String, size: Float, face: PDType0Font = font): List<String> {
        val text = safe(rawText, face)
        val limit = PDRectangle.A4.width - MARGIN * 2
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        text.split(' ').forEach { word ->
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (face.getStringWidth(candidate) / 1000f * size <= limit) {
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
        const val BODY_SIZE = 12f
        const val LINE_HEIGHT = 1.3f
    }
}
