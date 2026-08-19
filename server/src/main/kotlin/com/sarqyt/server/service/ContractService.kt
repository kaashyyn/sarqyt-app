package com.sarqyt.server.service

import com.sarqyt.api.ContractDto
import com.sarqyt.api.ContractStatus
import com.sarqyt.api.ErrorCode
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config
import com.sarqyt.server.db.Contracts
import com.sarqyt.server.db.KZ_ZONE
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.security.CmsVerifier
import com.sarqyt.server.security.SignatureRejected
import com.sarqyt.server.security.randomToken
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import org.slf4j.LoggerFactory
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val log = LoggerFactory.getLogger("Contract")

private val ISO: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT

/**
 * Договор присоединения: подготовка, выдача и подписание ЭЦП.
 *
 * Смысл всей затеи в одном: между нами и заведением должен быть документ,
 * который признаёт суд. До него мы принимали чужие деньги за чужую еду
 * по устной договорённости — и в любом споре у обеих сторон на руках была
 * только переписка.
 *
 * Процесс намеренно устроен так, что подписать может только заведение
 * и только своим ключом:
 *
 *  1. заявку одобряет человек, проверив БИН и реквизиты;
 *  2. сервер собирает договор с данными этого заведения и запоминает
 *     его байты — те самые, что уйдут в подпись;
 *  3. заведение подписывает файл в NCALayer своей ЭЦП;
 *  4. сервер проверяет подпись и сверяет БИН из сертификата с реквизитами.
 *
 * Кнопки «я согласен» здесь нет нигде. Отметка, поставленная нашим же
 * кодом по нажатию кнопки, в споре стоит ровно столько же, сколько наше
 * слово, — то есть нисколько.
 */
class ContractService(
    private val config: Config,
    private val documents: ContractDocument,
    private val verifier: CmsVerifier,
    private val email: EmailGateway?,
) {

    /** Текущий договор заведения — последний по времени. */
    fun contract(merchantId: String): ContractDto? = transaction {
        latest(merchantId)?.toDto()
    }

    /**
     * Договор, готовый к показу в кабинете.
     *
     * Собирается сам, как только у заведения появились БИН и счёт: ждать,
     * пока кто-то в панели нажмёт кнопку, — значит держать партнёра без
     * договора ровно столько, сколько мы не смотрим в панель. Пока
     * реквизитов нет, возвращается null: кабинет объясняет, чего не хватает.
     */
    fun ensure(merchantId: String): ContractDto? {
        contract(merchantId)?.let { return it }
        return runCatching { prepare(merchantId) }
            .getOrElse { failure ->
                if (failure is ApiException && failure.status == 409) null else throw failure
            }
    }

    /**
     * Собрать договор заведению.
     *
     * Идемпотентна по смыслу: если договор этой редакции уже есть,
     * возвращается он же. Пересобирать нельзя — подпись стоит под
     * конкретными байтами, и новый файл сделал бы её недействительной.
     */
    fun prepare(merchantId: String): ContractDto = transaction {
        val merchant = Merchants.selectAll().where { Merchants.id eq merchantId }.limit(1).firstOrNull()
            ?: throw ApiException(404, ErrorCode.VALIDATION, "Заведение не найдено")

        latest(merchantId)?.let { existing ->
            if (existing[Contracts.templateVersion] == CONTRACT_TEMPLATE_VERSION) {
                return@transaction existing.toDto()
            }
            // Редакция сменилась, а старый договор подписан: он остаётся
            // в силе до тех пор, пока заведение не подпишет новый.
            log.info("Заведение {} подписывало редакцию {}", merchantId, existing[Contracts.templateVersion])
        }

        // Без реквизитов договор бессмыслен: в нём нет ни счёта для
        // расчётов, ни БИН, с которым сверяется сертификат подписанта.
        val bin = merchant[Merchants.payoutBin]
        val iban = merchant[Merchants.payoutIban].orEmpty()
        if (bin.isBlank() || iban.isBlank()) {
            throw ApiException(
                409,
                ErrorCode.VALIDATION,
                "Сначала заведение должно указать БИН/ИИН и счёт: без них в договоре нет ни реквизитов, ни того, чью подпись проверять",
            )
        }

        val today = LocalDate.now(KZ_ZONE)
        val facts = ContractFacts(
            number = nextNumber(today),
            date = today,
            partnerName = merchant[Merchants.name],
            partnerBin = bin,
            partnerAddress = merchant[Merchants.address],
            partnerEmail = merchant[Merchants.ownerEmail].orEmpty(),
            iban = iban,
            bic = merchant[Merchants.payoutBic],
            payee = merchant[Merchants.payoutName],
            serviceFee = merchant[Merchants.serviceFee],
            siteUrl = config.publicSiteUrl,
        )

        val pdf = documents.render(facts)
        val id = "CT-" + randomToken(8)
        Contracts.insert {
            it[Contracts.id] = id
            it[Contracts.merchantId] = merchantId
            it[number] = facts.number
            it[templateVersion] = CONTRACT_TEMPLATE_VERSION
            it[status] = ContractStatus.PREPARED
            it[document] = pdf
            it[documentHash] = sha256Hex(pdf)
            it[createdAt] = Instant.now()
        }

        notifyPrepared(facts, merchant[Merchants.ownerEmail].orEmpty())

        Contracts.selectAll().where { Contracts.id eq id }.first().toDto()
    }

    /** Байты договора: ровно то, что уходит в подпись. */
    fun document(merchantId: String): Pair<String, ByteArray> = transaction {
        val row = latest(merchantId) ?: throw ApiException(404, ErrorCode.VALIDATION, "Договор ещё не подготовлен")
        row[Contracts.number] to row[Contracts.document]
    }

    /** Файл подписи: его отдают вместе с PDF тому, кто проверяет. */
    fun signature(merchantId: String): Pair<String, ByteArray> = transaction {
        val row = latest(merchantId) ?: throw ApiException(404, ErrorCode.VALIDATION, "Договор ещё не подготовлен")
        val signature = row[Contracts.signature]
            ?: throw ApiException(404, ErrorCode.VALIDATION, "Договор ещё не подписан")
        row[Contracts.number] to signature
    }

    /**
     * Принять подпись.
     *
     * Проверяется всё, что можно проверить, и в первую очередь — что
     * подписан именно наш документ и именно тем, кто указан в реквизитах.
     * Сертификат с чужим ИИН — это подпись соседа под чужим договором:
     * математически безупречная и юридически пустая.
     */
    fun sign(merchantId: String, cms: String, ip: String): ContractDto = transaction {
        val row = latest(merchantId) ?: throw ApiException(404, ErrorCode.VALIDATION, "Договор ещё не подготовлен")
        if (row[Contracts.status] == ContractStatus.SIGNED) {
            throw ApiException(409, ErrorCode.VALIDATION, "Договор уже подписан")
        }

        val identity = runCatching { verifier.verify(cms, row[Contracts.document]) }
            .getOrElse { failure ->
                if (failure is SignatureRejected) {
                    throw ApiException(400, ErrorCode.VALIDATION, failure.message.orEmpty())
                }
                throw failure
            }

        // Корни НУЦ на сервере есть, а цепочка не сошлась — значит ключ
        // выпущен не НУЦ. Такую подпись отличить от настоящей мы уже
        // умеем, и принимать её было бы сознательным самообманом.
        if (verifier.strict && !identity.chainVerified) {
            throw ApiException(
                400,
                ErrorCode.VALIDATION,
                "Сертификат выпущен не НУЦ РК. Подпишите ключом ЭЦП из egov или банка.",
            )
        }

        val merchant = Merchants.selectAll().where { Merchants.id eq merchantId }.limit(1).first()
        val expected = merchant[Merchants.payoutBin]
        // Сертификат организации несёт БИН, личный ключ ИП — ИИН.
        // Подходит любой из них, но совпасть он обязан: иначе договор
        // подписал кто-то другой.
        if (expected.isNotBlank() && expected != identity.bin && expected != identity.iin) {
            throw ApiException(
                400,
                ErrorCode.VALIDATION,
                "Подпись выдана на другой БИН/ИИН (${identity.bin.ifBlank { identity.iin }}). " +
                    "Договор подписывает владелец реквизитов $expected.",
            )
        }

        val signedAt = identity.signedAt ?: Instant.now()
        Contracts.update({ Contracts.id eq row[Contracts.id] }) {
            it[status] = ContractStatus.SIGNED
            it[signature] = java.util.Base64.getDecoder().decode(cms.trim())
            it[Contracts.signedAt] = signedAt
            it[signerName] = identity.name
            it[signerIin] = identity.iin
            it[signerBin] = identity.bin
            it[signerCert] = identity.certPem
            it[chainVerified] = identity.chainVerified
            it[signedIp] = ip.take(45)
        }

        log.info(
            "Договор {} подписан: {} ({}), цепочка НУЦ {}",
            row[Contracts.number],
            identity.name,
            identity.bin.ifBlank { identity.iin },
            if (identity.chainVerified) "проверена" else "НЕ проверялась",
        )

        val fresh = Contracts.selectAll().where { Contracts.id eq row[Contracts.id] }.first()
        notifySigned(fresh, merchant[Merchants.ownerEmail].orEmpty(), merchant[Merchants.name])
        fresh.toDto()
    }

    /**
     * Номер вида `SRQ-2026-0007`.
     *
     * Сквозной по году и без дыр: бухгалтерия ищет договор по номеру,
     * а «седьмой договор за 2026 год» — то, что человек может сказать
     * вслух. Случайные строки для этого не годятся.
     */
    private fun nextNumber(today: LocalDate): String {
        val year = today.year
        val used = Contracts.selectAll().count()
        return "SRQ-$year-%04d".format(used + 1)
    }

    private fun latest(merchantId: String): ResultRow? = Contracts.selectAll()
        .where { Contracts.merchantId eq merchantId }
        .orderBy(Contracts.createdAt to SortOrder.DESC)
        .limit(1)
        .firstOrNull()

    private fun notifyPrepared(facts: ContractFacts, ownerEmail: String) {
        if (ownerEmail.isBlank()) return
        letter(
            to = ownerEmail,
            subject = "Договор ${facts.number} готов к подписанию",
            text = """
                Здравствуйте!

                Мы подготовили договор ${facts.number} с реквизитами «${facts.partnerName}».
                Он ждёт вашей подписи в кабинете: ${config.publicSiteUrl}/partner — вкладка «Договор».

                Подписывается он электронной цифровой подписью НУЦ РК: понадобится
                установленный NCALayer и ваш ключ. Ничего распечатывать и привозить не нужно.

                —
                Sarqyt App
            """.trimIndent(),
        )
    }

    private fun notifySigned(row: ResultRow, ownerEmail: String, merchantName: String) {
        val number = row[Contracts.number]
        val body = """
            Договор $number подписан.

            Заведение: $merchantName
            Подписал: ${row[Contracts.signerName]} (${row[Contracts.signerBin].ifBlank { row[Contracts.signerIin] }})
            Когда: ${row[Contracts.signedAt]?.let(ISO::format)}
            Хеш документа: ${row[Contracts.documentHash]}
            Цепочка НУЦ: ${if (row[Contracts.chainVerified]) "проверена" else "не проверялась"}

            Подписанный комплект — договор и файл подписи — лежит в кабинете:
            ${config.publicSiteUrl}/partner

            —
            Sarqyt App
        """.trimIndent()

        if (ownerEmail.isNotBlank()) {
            letter(ownerEmail, "Договор $number подписан", body)
        }
        // Второй экземпляр — нам: подписанный договор не должен существовать
        // только внутри сервиса, который его и выпустил.
        letter(config.legalEmail, "Договор $number подписан: $merchantName", body)
    }

    private fun letter(to: String, subject: String, text: String) {
        val gateway = email ?: run {
            log.info("Почта не подключена, письмо «{}» для {} не ушло", subject, to)
            return
        }
        // Письмо не должно ронять подписание: договор уже подписан,
        // и откатывать его из-за недоступного почтового провайдера — хуже,
        // чем отправить письмо позже руками.
        runCatching { gateway.letter(to, subject, text) }
            .onFailure { log.warn("Письмо «{}» не ушло: {}", subject, it.toString()) }
    }

    private fun ResultRow.toDto() = ContractDto(
        number = this[Contracts.number],
        status = this[Contracts.status],
        templateVersion = this[Contracts.templateVersion],
        documentHash = this[Contracts.documentHash],
        createdAt = ISO.format(this[Contracts.createdAt]),
        signedAt = this[Contracts.signedAt]?.let(ISO::format),
        signerName = this[Contracts.signerName],
        signerId = this[Contracts.signerBin].ifBlank { this[Contracts.signerIin] },
        chainVerified = this[Contracts.chainVerified],
    )
}
