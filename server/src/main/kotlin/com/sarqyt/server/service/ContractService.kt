package com.sarqyt.server.service

import com.sarqyt.api.Api
import com.sarqyt.api.ContractDto
import com.sarqyt.api.ContractStatus
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.MobileSignStartResponse
import com.sarqyt.api.MobileSignStatus
import com.sarqyt.api.MobileSignStatusResponse
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config
import com.sarqyt.server.db.Contracts
import com.sarqyt.server.db.KZ_ZONE
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.SignSessions
import com.sarqyt.server.security.CmsVerifier
import com.sarqyt.server.security.SignatureRejected
import com.sarqyt.server.security.qrSvg
import com.sarqyt.server.security.randomToken
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.*

private val log = LoggerFactory.getLogger("Contract")

private val ISO: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT

/**
 * Сколько живёт ссылка на подписание с телефона.
 *
 * Десять минут — это «отойти за телефоном, найти ЭЦП, прочитать договор».
 * Дольше держать одноразовый адрес с чужим договором незачем: не успел —
 * нажал кнопку ещё раз.
 */
private val MOBILE_SIGN_TTL: Duration = Duration.ofMinutes(10)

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
    private val sigex: SigexClient? = null,
) : AutoCloseable {
    private val signingScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val signingJobs = ConcurrentHashMap<String, Job>()

    override fun close() { signingScope.cancel() }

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
        contract(merchantId)?.let { current ->
            // Неподписанный договор старой редакции пересобираем: иначе
            // партнёр подпишет текст, от которого мы уже отказались (так
            // договоры до 20.09 продолжали показывать сбор 25%). Подписанный
            // не трогаем — он в силе, пока не подписан новый.
            val stale = current.status != ContractStatus.SIGNED &&
                current.templateVersion != CONTRACT_TEMPLATE_VERSION
            if (!stale) return current
        }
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
    fun sign(merchantId: String, cms: String, ip: String): ContractDto {
        if (sigex == null) return transaction {
            val row = latest(merchantId) ?: throw ApiException(404, ErrorCode.VALIDATION, "Договор ещё не подготовлен")
            accept(row, cms, ip)
        }
        val snapshot = transaction {
            val row = latest(merchantId) ?: throw ApiException(404, ErrorCode.VALIDATION, "Договор ещё не подготовлен")
            if (row[Contracts.status] == ContractStatus.SIGNED) throw ApiException(409, ErrorCode.VALIDATION, "Договор уже подписан")
            Triple(row[Contracts.id], row[Contracts.document], row[Contracts.number])
        }
        val checked = verifyWithSigex(cms, snapshot.second, snapshot.third)
        return transaction {
            val row = Contracts.selectAll().where { Contracts.id eq snapshot.first }.forUpdate().first()
            if (latest(merchantId)?.get(Contracts.id) != snapshot.first) {
                throw ApiException(409, ErrorCode.VALIDATION, "Договор обновился. Подпишите новую редакцию.")
            }
            accept(row, cms, ip, checked)
        }
    }

    private fun verifyWithSigex(cms: String, pdf: ByteArray, number: String): SigexVerifiedSignature =
        try { requireNotNull(sigex).verify(cms, pdf, "$number.pdf") }
        catch (e: SigexUnavailable) { throw ApiException(503, ErrorCode.INTERNAL, e.message.orEmpty()) }
        catch (e: SignatureRejected) { throw ApiException(400, ErrorCode.VALIDATION, e.message.orEmpty()) }

    /**
     * Проверить подпись и закрыть ею договор.
     *
     * Общая часть для обоих способов подписания: с компьютера через
     * NCALayer и с телефона через eGov mobile. Проверки одни и те же —
     * канал доставки подписи не делает её ни надёжнее, ни слабее.
     */
    private fun accept(row: ResultRow, cms: String, ip: String, checked: SigexVerifiedSignature? = null): ContractDto {
        if (row[Contracts.status] == ContractStatus.SIGNED) {
            throw ApiException(409, ErrorCode.VALIDATION, "Договор уже подписан")
        }

        if (sigex != null && checked == null) {
            throw ApiException(503, ErrorCode.INTERNAL, "Подпись должна пройти проверку SIGEX")
        }

        if (checked == null && !verifier.strict) {
            throw ApiException(503, ErrorCode.INTERNAL, "Проверка ЭЦП временно недоступна. Обратитесь в поддержку.")
        }

        val identity = checked?.identity ?: runCatching { verifier.verify(cms, row[Contracts.document]) }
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

        val merchant = Merchants.selectAll()
            .where { Merchants.id eq row[Contracts.merchantId] }
            .limit(1)
            .first()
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
            it[signature] = checked?.cms ?: com.sarqyt.server.security.decodeCmsSignature(cms)
            it[Contracts.signedAt] = signedAt
            it[signerName] = identity.name
            it[signerIin] = identity.iin
            it[signerBin] = identity.bin
            it[signerCert] = identity.certPem
            it[chainVerified] = identity.chainVerified
            it[signedIp] = ip.take(45)
            if (checked != null) {
                it[sigexDocumentId] = checked.documentId
                it[sigexSignId] = checked.signId
                it[sigexEvidence] = checked.evidence
            }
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
        return fresh.toDto()
    }

    // ── Подписание с телефона (eGov mobile) ──────────────────

    /**
     * Начать подписание с телефона.
     *
     * Возвращает одноразовый адрес, завёрнутый в диплинк и в QR. Дальше
     * eGov mobile придёт по этому адресу сам: заберёт документ, покажет
     * его человеку и вернёт подпись.
     *
     * Прошлые незавершённые процедуры этого договора стираются: две живые
     * ссылки на один договор — это две возможности подписать его один раз,
     * и вторая всегда лишняя.
     */
    fun startMobileSign(merchantId: String): MobileSignStartResponse {
        if (sigex != null) return startSigexSign(merchantId)
        return startLocalMobileSign(merchantId)
    }

    private fun startSigexSign(merchantId: String): MobileSignStartResponse {
        val provider = requireNotNull(sigex)
        val snapshot = transaction {
            val row = latest(merchantId) ?: throw ApiException(404, ErrorCode.VALIDATION, "Договор ещё не подготовлен")
            if (row[Contracts.status] == ContractStatus.SIGNED) throw ApiException(409, ErrorCode.VALIDATION, "Договор уже подписан")
            row[Contracts.id] to row[Contracts.number]
        }
        val qr = try { provider.start("Договор Sarqyt ${snapshot.second}", "${config.publicSiteUrl}/partner") }
        catch (e: SigexUnavailable) { throw ApiException(503, ErrorCode.INTERNAL, e.message.orEmpty()) }
        catch (e: SignatureRejected) { throw ApiException(503, ErrorCode.INTERNAL, e.message.orEmpty()) }
        val token = randomToken(32)
        val retiredTokens = transaction {
            val row = Contracts.selectAll().where { Contracts.id eq snapshot.first }.forUpdate().first()
            if (row[Contracts.status] == ContractStatus.SIGNED || latest(merchantId)?.get(Contracts.id) != snapshot.first) {
                throw ApiException(409, ErrorCode.VALIDATION, "Договор уже подписан или обновился")
            }
            val previous = SignSessions.selectAll().where { SignSessions.contractId eq snapshot.first }
                .map { it[SignSessions.token] }
            SignSessions.deleteWhere { SignSessions.contractId eq snapshot.first }
            SignSessions.insert {
                it[SignSessions.token] = token
                it[contractId] = snapshot.first
                it[status] = MobileSignStatus.WAITING
                it[createdAt] = Instant.now()
                it[expiresAt] = qr.expiresAt
                it[sigexDataUrl] = qr.dataUrl
                it[sigexSignUrl] = qr.signUrl
            }
            previous
        }
        retiredTokens.forEach { signingJobs.remove(it)?.cancel() }
        resumeSigexSign(token)
        return MobileSignStartResponse(token, qr.mobileLink, "", ISO.format(qr.expiresAt), qr.qrPngBase64, qr.businessLink)
    }

    /** Polling after a server restart resumes the stored SIGEX exchange. */
    private fun resumeSigexSign(token: String) {
        synchronized(signingJobs) {
            if (signingJobs[token]?.isActive == true) return
            val job = signingScope.launch(start = CoroutineStart.LAZY) {
                try {
                    val session = transaction {
                        val row = liveSession(token)
                        Triple(row[SignSessions.sigexDataUrl], row[SignSessions.sigexSignUrl], row[SignSessions.expiresAt])
                    }
                    val dataUrl = session.first ?: return@launch
                    val signUrl = session.second ?: return@launch
                    val payload = documentForMobile(token)
                    coroutineScope {
                        val sender = launch {
                            retrySigex(token, session.third) { requireNotNull(sigex).sendData(dataUrl, payload) }
                        }
                        try {
                            val cms = retrySigex(token, session.third) { requireNotNull(sigex).awaitSignature(signUrl) }
                            sender.join()
                            val number = transaction {
                                val row = liveSession(token)
                                Contracts.selectAll().where { Contracts.id eq row[SignSessions.contractId] }.first()[Contracts.number]
                            }
                            val pdf = Base64.getDecoder().decode(payload.documentsToSign.single().document.file.data)
                            val checked = runInterruptible { verifyWithSigex(cms, pdf, number) }
                            val signed = payload.copy(documentsToSign = listOf(payload.documentsToSign.single().copy(
                                document = MgovFileWrapper(MgovFile(data = cms)))))
                            completeMobileSignature(token, signed, "", checked)
                        } finally { sender.cancel() }
                    }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    transaction {
                        val session = SignSessions.selectAll().where { SignSessions.token eq token }.firstOrNull()
                        if (session != null && session[SignSessions.status] == MobileSignStatus.WAITING) {
                            if (!Instant.now().isBefore(session[SignSessions.expiresAt])) {
                                SignSessions.update({ SignSessions.token eq token }) { it[status] = MobileSignStatus.EXPIRED }
                            } else fail(token, when (e) {
                                is ApiException, is SignatureRejected -> e.message.orEmpty()
                                else -> "SIGEX временно недоступен. Начните подписание заново."
                            })
                        }
                    }
                } finally {
                    synchronized(signingJobs) { signingJobs.remove(token) }
                }
            }
            signingJobs[token] = job
            job.start()
        }
    }

    private suspend fun <T> retrySigex(token: String, expiresAt: Instant, block: () -> T): T {
        while (Instant.now().isBefore(expiresAt)) {
            currentCoroutineContext().ensureActive()
            transaction { liveSession(token) }
            try { return runInterruptible { block() } }
            catch (e: SigexUnavailable) { delay(1_000) }
        }
        throw ApiException(410, ErrorCode.VALIDATION, "Ссылка устарела, начните подписание заново")
    }

    private fun startLocalMobileSign(merchantId: String): MobileSignStartResponse = transaction {
        val row = latest(merchantId) ?: throw ApiException(404, ErrorCode.VALIDATION, "Договор ещё не подготовлен")
        if (row[Contracts.status] == ContractStatus.SIGNED) {
            throw ApiException(409, ErrorCode.VALIDATION, "Договор уже подписан")
        }

        SignSessions.deleteWhere { SignSessions.contractId eq row[Contracts.id] }

        val token = randomToken(32)
        val now = Instant.now()
        val expiresAt = now.plus(MOBILE_SIGN_TTL)
        SignSessions.insert {
            it[SignSessions.token] = token
            it[contractId] = row[Contracts.id]
            it[status] = MobileSignStatus.WAITING
            it[createdAt] = now
            it[SignSessions.expiresAt] = expiresAt
        }

        // Адрес — публичный, на домене витрины: eGov mobile приходит по нему
        // из сети оператора, со своего сервера, без наших кук и заголовков.
        // Витрина проксирует /api/ на сервер, поэтому отдельный домен не нужен.
        val url = "${config.publicSiteUrl}${Api.mgovSign(token)}"
        MobileSignStartResponse(
            token = token,
            deeplink = egovDeeplink(url),
            qrSvg = qrSvg(egovDeeplink(url)),
            expiresAt = ISO.format(expiresAt),
        )
    }

    /** Чем кончилось подписание с телефона. Кабинет спрашивает это раз в пару секунд. */
    fun mobileSignStatus(merchantId: String, token: String): MobileSignStatusResponse {
        val answer = readMobileSignStatus(merchantId, token)
        if (sigex != null && answer.status == MobileSignStatus.WAITING) resumeSigexSign(token)
        return answer
    }

    private fun readMobileSignStatus(merchantId: String, token: String): MobileSignStatusResponse = transaction {
        val session = SignSessions.selectAll().where { SignSessions.token eq token }.limit(1).firstOrNull()
            ?: throw ApiException(404, ErrorCode.VALIDATION, "Подписание не найдено")

        val contract = Contracts.selectAll().where { Contracts.id eq session[SignSessions.contractId] }.first()
        if (contract[Contracts.merchantId] != merchantId) {
            // Чужая процедура: отвечаем как на несуществующую, чтобы по
            // ответу нельзя было проверять чужие токены.
            throw ApiException(404, ErrorCode.VALIDATION, "Подписание не найдено")
        }

        val status = session[SignSessions.status].let {
            if (it == MobileSignStatus.WAITING && Instant.now().isAfter(session[SignSessions.expiresAt])) {
                MobileSignStatus.EXPIRED
            } else {
                it
            }
        }

        MobileSignStatusResponse(
            status = status,
            error = session[SignSessions.error],
            contract = if (status == MobileSignStatus.SIGNED) contract.toDto() else null,
        )
    }

    /**
     * Документ для eGov mobile.
     *
     * Отдаётся без нашей авторизации — у чужого приложения её взять негде.
     * Вместо неё случайный одноразовый адрес на десять минут: по нему можно
     * увидеть один договор и подписать его один раз.
     */
    fun documentForMobile(token: String): MgovSignPayload = transaction {
        val session = liveSession(token)
        val contract = Contracts.selectAll().where { Contracts.id eq session[SignSessions.contractId] }.first()
        val merchant = Merchants.selectAll()
            .where { Merchants.id eq contract[Contracts.merchantId] }
            .limit(1)
            .first()

        val number = contract[Contracts.number]
        MgovSignPayload(
            documentsToSign = listOf(
                MgovDocument(
                    nameRu = "Договор присоединения $number",
                    nameKz = "Қосылу шарты $number",
                    nameEn = "Partnership contract $number",
                    // Метаданные видны человеку в приложении до подписи —
                    // это его единственная возможность заметить, что ему
                    // подсунули договор другого заведения.
                    meta = listOf(
                        MgovMeta("Заведение", merchant[Merchants.name]),
                        MgovMeta("БИН/ИИН", merchant[Merchants.payoutBin]),
                        MgovMeta("Оператор", Operator.NAME),
                    ),
                    document = MgovFileWrapper(
                        MgovFile(
                            mime = "@file/pdf",
                            data = Base64.getEncoder().encodeToString(contract[Contracts.document]),
                            name = "$number.pdf",
                        ),
                    ),
                ),
            ),
        )
    }

    /**
     * Подпись, вернувшаяся из eGov mobile.
     *
     * Проверяется ровно теми же правилами, что и подпись из NCALayer:
     * приложение с телефона для нас такой же недоверенный источник, как
     * и браузер. Ошибку запоминаем в процедуре — кабинет показывает её
     * человеку, который в этот момент смотрит на экран и ждёт.
     */
    fun acceptMobileSignature(token: String, payload: MgovSignPayload, ip: String) =
        completeMobileSignature(token, payload, ip)

    private fun completeMobileSignature(token: String, payload: MgovSignPayload, ip: String, checked: SigexVerifiedSignature? = null) {
        // Отказ сохраняется, а не выбрасывается наружу из транзакции:
        // исключение откатило бы вместе с собой и запись о причине,
        // и человек, который смотрит на экран кабинета, увидел бы вечное
        // «ждём подписи» вместо «подпись не подошла, потому что…».
        val failure = transaction {
            val session = liveSession(token)
            val contract = Contracts.selectAll().where { Contracts.id eq session[SignSessions.contractId] }.forUpdate().first()

            if (latest(contract[Contracts.merchantId])?.get(Contracts.id) != contract[Contracts.id]) {
                fail(token, "Договор обновился. Подпишите новую редакцию.")
                return@transaction ApiException(409, ErrorCode.VALIDATION, "Договор обновился")
            }
            val cms = payload.documentsToSign.firstOrNull()?.document?.file?.data
            if (cms.isNullOrBlank()) {
                fail(token, "eGov mobile вернул пустую подпись")
                return@transaction ApiException(400, ErrorCode.VALIDATION, "Пустая подпись")
            }

            runCatching { accept(contract, cms, ip, checked) }
                .fold(
                    onSuccess = {
                        SignSessions.update({ SignSessions.token eq token }) {
                            it[status] = MobileSignStatus.SIGNED
                        }
                        null
                    },
                    onFailure = { rejected ->
                        fail(token, (rejected as? ApiException)?.message ?: "Подпись не принята")
                        rejected
                    },
                )
        }

        // Ответ приложению всё равно должен быть честным: подпись не принята.
        if (failure != null) throw failure
    }

    /** Живая процедура: не протухшая и ещё не закрытая подписью. */
    private fun liveSession(token: String): ResultRow {
        val session = SignSessions.selectAll().where { SignSessions.token eq token }.limit(1).firstOrNull()
            ?: throw ApiException(404, ErrorCode.VALIDATION, "Ссылка недействительна")
        if (session[SignSessions.status] != MobileSignStatus.WAITING) {
            throw ApiException(409, ErrorCode.VALIDATION, "По этой ссылке уже подписано")
        }
        if (Instant.now().isAfter(session[SignSessions.expiresAt])) {
            throw ApiException(410, ErrorCode.VALIDATION, "Ссылка устарела, начните подписание заново")
        }
        return session
    }

    private fun fail(token: String, reason: String) {
        SignSessions.update({ SignSessions.token eq token }) {
            it[status] = MobileSignStatus.REJECTED
            it[error] = reason.take(300)
        }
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
        sigexDocumentUrl = this[Contracts.sigexDocumentId].takeIf { it.isNotBlank() }?.let { "https://sigex.kz/show/?id=$it" }.orEmpty(),
    )
}
