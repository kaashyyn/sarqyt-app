package com.sarqyt.server

import com.sarqyt.api.SERVICE_FEE_PERCENT
import com.sarqyt.api.ContractStatus
import com.sarqyt.api.MobileSignStatus
import com.sarqyt.model.Category
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Contracts
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.SignSessions
import com.sarqyt.server.security.CmsVerifier
import com.sarqyt.server.service.ContractDocument
import com.sarqyt.server.service.ContractService
import com.sarqyt.server.service.MgovDocument
import com.sarqyt.server.service.MgovFile
import com.sarqyt.server.service.MgovFileWrapper
import com.sarqyt.server.service.MgovSignPayload
import com.sarqyt.server.service.SigexClient
import com.sarqyt.server.service.SigexUnavailable
import kotlinx.serialization.json.*
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.cms.CMSProcessableByteArray
import org.bouncycastle.cms.CMSSignedDataGenerator
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoGeneratorBuilder
import org.bouncycastle.cert.jcajce.JcaCertStore
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Security
import java.security.cert.X509Certificate
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Base64
import java.util.Date
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Подписание договора ЭЦП.
 *
 * Здесь проверяется ровно то, ради чего вся затея: что подписью считается
 * только настоящая подпись. Договор с отметкой «подписан», которую поставил
 * наш же код по нажатию кнопки, в суде стоит столько же, сколько наше слово,
 * — поэтому каждый способ соврать проверяется отдельно: подпись под другим
 * документом, подпись чужим ключом, ключ не от НУЦ.
 *
 * Удостоверяющий центр здесь свой, выдуманный: настоящий ключ ЭЦП в тест
 * не положишь, а математика подписи от происхождения ключа не зависит.
 */
class ContractSigningTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:contract-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "SEED_ON_START" -> "false"
            else -> null
        }
    }

    private val shopId = "merchant-1"
    private val partnerBin = "123456789012"

    /** Наш выдуманный НУЦ и ключ партнёра, выпущенный им. */
    private lateinit var rootKey: KeyPair
    private lateinit var root: X509Certificate
    private lateinit var partnerKey: KeyPair
    private lateinit var partnerCert: X509Certificate

    @BeforeTest
    fun setUp() {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(BouncyCastleProvider())
        }

        rootKey = keys()
        root = certificate(
            subject = "CN=Test NCA Root",
            issuer = "CN=Test NCA Root",
            subjectKey = rootKey.public,
            issuerKey = rootKey.private,
            ca = true,
        )
        partnerKey = keys()
        partnerCert = certificate(
            // Так выглядит субъект в сертификатах НУЦ: ИИН человека и БИН
            // организации лежат в разных полях и оба с префиксами.
            subject = "CN=АСАНОВ АСАН,SERIALNUMBER=IIN050514550348,OU=BIN$partnerBin,O=ТОО Тандыр",
            issuer = "CN=Test NCA Root",
            subjectKey = partnerKey.public,
            issuerKey = rootKey.private,
            ca = false,
        )

        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            Merchants.insert {
                it[id] = shopId
                it[name] = "Пекарня «Тандыр»"
                it[category] = Category.BAKERY
                it[city] = "almaty"
                it[lat] = 43.25
                it[lng] = 76.94
                it[address] = "Абая, 1"
                it[imageUrl] = ""
                it[serviceFee] = 350
                it[ownerEmail] = "owner@example.com"
                it[payoutIban] = "KZ86125KZT5004100100"
                it[payoutBic] = "CASPKZKA"
                it[payoutBin] = partnerBin
                it[payoutName] = "ТОО Тандыр"
                it[createdAt] = Instant.now()
            }
        }
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    /** Сервис с нашим выдуманным НУЦ в доверенных: цепочка обязана сходиться. */
    private fun service(anchors: Set<X509Certificate> = setOf(root), sigex: SigexClient? = null) = ContractService(
        config = config,
        documents = ContractDocument(),
        verifier = CmsVerifier(anchors),
        email = null,
        sigex = sigex,
    )

    @Test
    fun `договор собирается с реквизитами заведения и подписывается его ключом`() {
        val contracts = service()
        val prepared = assertNotNull(contracts.ensure(shopId))
        assertEquals(ContractStatus.PREPARED, prepared.status)
        assertTrue(prepared.number.startsWith("SRQ-"), "номер нужен человеку, а не машине")

        val (_, pdf) = contracts.document(shopId)
        assertTrue(String(pdf, Charsets.ISO_8859_1).startsWith("%PDF-"), "подписывают именно PDF")

        val signed = contracts.sign(shopId, cms(pdf), ip = "203.0.113.7")

        assertEquals(ContractStatus.SIGNED, signed.status)
        assertEquals(partnerBin, signed.signerId, "кто подписал — известно из сертификата, а не из формы")
        assertTrue(signed.chainVerified, "цепочка до корня НУЦ проверена")
        assertNotNull(signed.signedAt)

        // Подпись хранится целиком: через год её будут проверять уже без нас.
        val row = transaction { Contracts.selectAll().where { Contracts.merchantId eq shopId }.first() }
        assertNotNull(row[Contracts.signature])
        assertTrue(row[Contracts.signerCert].startsWith("-----BEGIN CERTIFICATE-----"))
        assertEquals("203.0.113.7", row[Contracts.signedIp])
    }

    @Test
    fun `в договоре стоят реквизиты именно этого заведения`() {
        val contracts = service()
        val contract = assertNotNull(contracts.ensure(shopId))
        val (_, pdf) = contracts.document(shopId)

        // Читаем PDF так же, как его прочитает человек: если данные
        // подставились мимо, договор будет подписан пустым бланком.
        val text = org.apache.pdfbox.text.PDFTextStripper()
            .getText(org.apache.pdfbox.Loader.loadPDF(pdf))
            .replace('\n', ' ')

        assertTrue(contract.number in text, "номер договора виден в самом договоре")
        assertTrue("Пекарня «Тандыр»" in text, "название заведения")
        assertTrue(partnerBin in text, "БИН — по нему сверяется подпись")
        assertTrue("KZ86125KZT5004100100" in text, "счёт, на который уходят деньги")
        assertTrue("$SERVICE_FEE_PERCENT%" in text, "цена за сервис — существенное условие")
        assertTrue(Regex("Wectas").containsMatchIn(text), "вторая сторона договора")

        // Хеш считается по тем же байтам, что уходят в подпись.
        assertEquals(contract.documentHash, com.sarqyt.server.service.sha256Hex(pdf))
    }

    @Test
    fun `подпись под другим документом не проходит`() {
        val contracts = service()
        contracts.ensure(shopId)

        // Ровно тот случай, ради которого документ хранится у нас: партнёр
        // подписывает свой файл, а присылает подпись как будто под нашим.
        val e = assertFailsWith<ApiException> {
            contracts.sign(shopId, cms("другой договор".toByteArray()), ip = "203.0.113.7")
        }
        assertEquals(400, e.status)
        assertTrue("не тот документ" in e.message, "человеку надо сказать, что именно не так: ${e.message}")
    }

    @Test
    fun `чужой ключ договор не подписывает`() {
        val contracts = service()
        contracts.ensure(shopId)
        val (_, pdf) = contracts.document(shopId)

        // Сертификат настоящий и выпущен нашим НУЦ, но принадлежит другому
        // лицу: это подпись соседа под чужим договором.
        val strangerKey = keys()
        val stranger = certificate(
            subject = "CN=ПЕТРОВ ПЁТР,SERIALNUMBER=IIN990101300123,OU=BIN210987654321",
            issuer = "CN=Test NCA Root",
            subjectKey = strangerKey.public,
            issuerKey = rootKey.private,
            ca = false,
        )

        val e = assertFailsWith<ApiException> {
            contracts.sign(shopId, cms(pdf, stranger, strangerKey.private, chain = listOf(stranger, root)), ip = "203.0.113.7")
        }
        assertEquals(400, e.status)
        assertTrue("другой БИН/ИИН" in e.message, e.message)
    }

    @Test
    fun `самодельный сертификат не сходит за ЭЦП`() {
        val contracts = service()
        contracts.ensure(shopId)
        val (_, pdf) = contracts.document(shopId)

        // Ключ выпущен «самому себе» и несёт правильный БИН: подпись
        // математически безупречна, но НУЦ её не выдавал.
        val ownKey = keys()
        val own = certificate(
            subject = "CN=АСАНОВ АСАН,OU=BIN$partnerBin",
            issuer = "CN=АСАНОВ АСАН",
            subjectKey = ownKey.public,
            issuerKey = ownKey.private,
            ca = false,
        )

        val e = assertFailsWith<ApiException> {
            contracts.sign(shopId, cms(pdf, own, ownKey.private, chain = listOf(own)), ip = "203.0.113.7")
        }
        assertEquals(400, e.status)
        assertTrue("не НУЦ РК" in e.message, e.message)
    }

    @Test
    fun `без корней НУЦ договор нельзя пометить подписанным`() {
        val contracts = service(anchors = emptySet())
        contracts.ensure(shopId)
        val (_, pdf) = contracts.document(shopId)
        val error = assertFailsWith<ApiException> { contracts.sign(shopId, cms(pdf), ip = "203.0.113.7") }
        assertEquals(503, error.status)
        assertEquals(ContractStatus.PREPARED, contracts.ensure(shopId)!!.status)
    }

    @Test
    fun `цепочка с циклом отклоняется без зависания`() {
        val aKey = keys()
        val bKey = keys()
        val a = certificate("CN=Cycle A", "CN=Cycle B", aKey.public, bKey.private, true)
        val b = certificate("CN=Cycle B", "CN=Cycle A", bKey.public, aKey.private, true)
        val leaf = certificate("CN=Partner,OU=BIN$partnerBin", "CN=Cycle A", partnerKey.public, aKey.private, false)
        val contracts = service()
        contracts.ensure(shopId)
        val (_, pdf) = contracts.document(shopId)
        val error = assertFailsWith<ApiException> {
            contracts.sign(shopId, cms(pdf, leaf, partnerKey.private, listOf(leaf, a, b)), "203.0.113.7")
        }
        assertEquals(400, error.status)
    }

    @Test
    fun `время из CMS не позволяет принять истекший сертификат`() {
        val data = "document".toByteArray()
        val signature = cms(data)
        val future = Instant.now().plus(400, ChronoUnit.DAYS)
        assertFailsWith<com.sarqyt.server.security.SignatureRejected> {
            CmsVerifier(setOf(root)).verify(signature, data, now = future)
        }
    }

    @Test
    fun `второй раз тот же договор не подписывают`() {
        val contracts = service()
        contracts.ensure(shopId)
        val (_, pdf) = contracts.document(shopId)
        contracts.sign(shopId, cms(pdf), ip = "203.0.113.7")

        val e = assertFailsWith<ApiException> { contracts.sign(shopId, cms(pdf), ip = "203.0.113.7") }
        assertEquals(409, e.status)
    }

    @Test
    fun `неподписанный договор старой редакции пересобирается, подписанный остаётся`() {
        val contracts = service()
        val old = assertNotNull(contracts.ensure(shopId))
        transaction {
            Contracts.update({ Contracts.number eq old.number }) { it[templateVersion] = "2000-01-01" }
        }

        val fresh = assertNotNull(contracts.ensure(shopId))
        assertTrue(fresh.number != old.number, "старый текст партнёру на подпись больше не уходит")
        assertEquals(com.sarqyt.server.service.CONTRACT_TEMPLATE_VERSION, fresh.templateVersion)

        val (_, pdf) = contracts.document(shopId)
        contracts.sign(shopId, cms(pdf), ip = "203.0.113.7")
        transaction {
            Contracts.update({ Contracts.number eq fresh.number }) { it[templateVersion] = "2000-01-01" }
        }

        val kept = assertNotNull(contracts.ensure(shopId))
        assertEquals(fresh.number, kept.number, "подписанный договор в силе, пока не подписан новый")
        assertEquals(ContractStatus.SIGNED, kept.status)
    }

    @Test
    fun `без реквизитов договора нет`() {
        transaction {
            Merchants.update({ Merchants.id eq shopId }) {
                it[payoutIban] = null
                it[payoutBin] = ""
            }
        }
        // Договор без счёта и БИН — это документ, в котором нет ни расчётов,
        // ни того, чью подпись проверять. Кабинет вместо него говорит,
        // чего не хватает.
        assertNull(service().ensure(shopId))
    }

    // ── Подписание с телефона (eGov mobile) ─────────────────

    @Test
    fun `телефону отдаётся тот же документ в формате eGov mobile`() {
        val contracts = service()
        val contract = assertNotNull(contracts.ensure(shopId))
        val started = contracts.startMobileSign(shopId)

        assertTrue("mgovSign" in started.deeplink, "без этого слова eGov mobile ссылку не откроет")
        assertTrue(started.deeplink.startsWith("https://mgovsign.page.link/"), started.deeplink)
        assertTrue(started.qrSvg.startsWith("<svg"), "QR отдаём готовой картинкой")

        val payload = contracts.documentForMobile(started.token)
        assertEquals("CMS_WITH_DATA", payload.signMethod, "подпись должна нести документ внутри")
        val document = payload.documentsToSign.single()
        assertTrue(contract.number in document.nameRu)
        assertEquals("@file/pdf", document.document.file.mime)

        // Человек в приложении должен увидеть, чей это договор, до подписи.
        assertTrue(document.meta.any { it.value == partnerBin }, "БИН показывается перед подписанием")

        // И это ровно те байты, что лежат у нас: подписывается один документ,
        // а не «его копия для телефона».
        val (_, pdf) = contracts.document(shopId)
        assertTrue(Base64.getDecoder().decode(document.document.file.data).contentEquals(pdf))
    }

    @Test
    fun `подпись из eGov mobile закрывает договор`() {
        val contracts = service()
        contracts.ensure(shopId)
        val started = contracts.startMobileSign(shopId)
        val (_, pdf) = contracts.document(shopId)

        assertEquals(MobileSignStatus.WAITING, contracts.mobileSignStatus(shopId, started.token).status)

        contracts.acceptMobileSignature(started.token, signedPayload(pdf), ip = "203.0.113.7")

        val status = contracts.mobileSignStatus(shopId, started.token)
        assertEquals(MobileSignStatus.SIGNED, status.status)
        assertEquals(ContractStatus.SIGNED, assertNotNull(status.contract).status)
        assertEquals(partnerBin, status.contract?.signerId)
    }

    @Test
    fun `чужая подпись с телефона проверяется так же строго`() {
        val contracts = service()
        contracts.ensure(shopId)
        val started = contracts.startMobileSign(shopId)

        // Подпись под подменённым документом: канал доставки подписи
        // не делает её ни надёжнее, ни слабее.
        assertFailsWith<ApiException> {
            contracts.acceptMobileSignature(started.token, signedPayload("подделка".toByteArray()), ip = "203.0.113.7")
        }

        val status = contracts.mobileSignStatus(shopId, started.token)
        assertEquals(MobileSignStatus.REJECTED, status.status)
        assertTrue("не тот документ" in status.error, status.error)
        assertEquals(ContractStatus.PREPARED, assertNotNull(contracts.contract(shopId)).status)
    }

    @Test
    fun `устаревшая ссылка не подписывает и не показывает договор`() {
        val contracts = service()
        contracts.ensure(shopId)
        val started = contracts.startMobileSign(shopId)
        val (_, pdf) = contracts.document(shopId)

        // Десять минут прошло: ссылка публичная, и вечно живой она быть
        // не должна — по ней виден чужой договор.
        transaction {
            SignSessions.update({ SignSessions.token eq started.token }) {
                it[expiresAt] = Instant.now().minusSeconds(60)
            }
        }

        assertEquals(410, assertFailsWith<ApiException> { contracts.documentForMobile(started.token) }.status)
        assertEquals(
            410,
            assertFailsWith<ApiException> {
                contracts.acceptMobileSignature(started.token, signedPayload(pdf), ip = "203.0.113.7")
            }.status,
        )
        assertEquals(MobileSignStatus.EXPIRED, contracts.mobileSignStatus(shopId, started.token).status)
    }

    @Test
    fun `по одной ссылке подписывают один раз`() {
        val contracts = service()
        contracts.ensure(shopId)
        val started = contracts.startMobileSign(shopId)
        val (_, pdf) = contracts.document(shopId)
        contracts.acceptMobileSignature(started.token, signedPayload(pdf), ip = "203.0.113.7")

        assertEquals(
            409,
            assertFailsWith<ApiException> {
                contracts.acceptMobileSignature(started.token, signedPayload(pdf), ip = "203.0.113.7")
            }.status,
        )
    }

    @Test
    fun `чужую процедуру подписания не подсмотреть`() {
        val contracts = service()
        contracts.ensure(shopId)
        val started = contracts.startMobileSign(shopId)

        // Соседнее заведение спрашивает статус по угаданному токену:
        // ответ должен быть таким же, как на несуществующий.
        val e = assertFailsWith<ApiException> { contracts.mobileSignStatus("merchant-2", started.token) }
        assertEquals(404, e.status)
    }

    /** Подписанный комплект в том виде, в каком его возвращает eGov mobile. */
    private fun signedPayload(data: ByteArray) = MgovSignPayload(
        documentsToSign = listOf(
            MgovDocument(
                nameRu = "Договор",
                nameKz = "Шарт",
                nameEn = "Contract",
                document = MgovFileWrapper(MgovFile(data = cms(data))),
            ),
        ),
    )

    @Test
    fun `local verification accepts NCALayer PEM and stores the original CMS bytes`() {
        val contracts = service()
        contracts.ensure(shopId)
        val pdf = contracts.document(shopId).second
        val original = cms(pdf)
        val pem = "-----BEGIN CMS-----\r\n${original.chunked(64).joinToString("\r\n")}\r\n-----END CMS-----"
        val signed = contracts.sign(shopId, pem, "203.0.113.8")
        assertEquals(ContractStatus.SIGNED, signed.status)
        assertTrue(contracts.signature(shopId).second.contentEquals(Base64.getDecoder().decode(original)))
    }

    @Test
    fun `SIGEX receives normalized base64 for a real PEM CMS signature`() {
        SigexFixture().use { fixture ->
            service(emptySet(), fixture.client).use { contracts ->
                contracts.ensure(shopId)
                val pdf = contracts.document(shopId).second
                val original = cms(pdf)
                val pem = "-----BEGIN PKCS7-----\n${original.chunked(64).joinToString("\n")}\n-----END PKCS7-----"
                assertEquals(ContractStatus.SIGNED, contracts.sign(shopId, pem, "").status)
                assertEquals(original, fixture.verifiedCms)
            }
        }
    }

    @Test
    fun `PEM encoding does not bypass document or signer checks`() {
        SigexFixture().use { fixture ->
            service(emptySet(), fixture.client).use { contracts ->
                contracts.ensure(shopId)
                fun pem(value: String) = "-----BEGIN CMS-----\n${value.chunked(64).joinToString("\n")}\n-----END CMS-----"
                assertEquals(400, assertFailsWith<ApiException> { contracts.sign(shopId, pem(cms("wrong document".toByteArray())), "") }.status)
                assertTrue(fixture.requests.isEmpty())
                transaction { Merchants.update({ Merchants.id eq shopId }) { it[payoutBin] = "999999999999" } }
                assertEquals(400, assertFailsWith<ApiException> { contracts.sign(shopId, pem(cms(contracts.document(shopId).second)), "") }.status)
                assertEquals(ContractStatus.PREPARED, contracts.contract(shopId)?.status)
            }
        }
    }

    @Test
    fun `SIGEX проверяет подпись без локального провайдера и сохраняет комплект`() {
        SigexFixture().use { fixture ->
            service(emptySet(), fixture.client).use { contracts ->
                contracts.ensure(shopId)
                val pdf = contracts.document(shopId).second
                val signed = contracts.sign(shopId, cms(pdf), "203.0.113.8")
                assertEquals(ContractStatus.SIGNED, signed.status)
                assertTrue(signed.chainVerified)
                assertEquals(partnerBin, signed.signerId)
                assertTrue(signed.sigexDocumentUrl.contains(fixture.documentId))
                val row = transaction { Contracts.selectAll().where { Contracts.merchantId eq shopId }.first() }
                assertEquals(fixture.documentId, row[Contracts.sigexDocumentId])
                assertEquals(1, row[Contracts.sigexSignId])
                assertTrue(row[Contracts.sigexEvidence].contains("verification"))
                assertTrue((org.bouncycastle.cms.CMSSignedData(contracts.signature(shopId).second)
                    .signedContent.content as ByteArray).contentEquals(pdf))
                assertEquals(listOf("POST /api", "POST /api/testDocument/data"), fixture.requests.toList())
            }
        }
    }

    @Test
    fun `SIGEX не закрывает договор при чужом БИН или подмене файла`() {
        SigexFixture().use { fixture ->
            service(emptySet(), fixture.client).use { contracts ->
                contracts.ensure(shopId)
                val pdf = contracts.document(shopId).second
                transaction { Merchants.update({ Merchants.id eq shopId }) { it[payoutBin] = "999999999999" } }
                assertEquals(400, assertFailsWith<ApiException> { contracts.sign(shopId, cms(pdf), "") }.status)
                val calls = fixture.requests.size
                assertEquals(400, assertFailsWith<ApiException> { contracts.sign(shopId, cms("подмена".toByteArray()), "") }.status)
                assertEquals(calls, fixture.requests.size, "Подменённый PDF отсекается до регистрации в SIGEX")
                assertEquals(ContractStatus.PREPARED, contracts.contract(shopId)?.status)
            }
        }
    }

    @Test
    fun `ошибка проверки SIGEX и недоступность не превращаются в подпись`() {
        SigexFixture().use { fixture ->
            service(emptySet(), fixture.client).use { contracts ->
                contracts.ensure(shopId)
                val signature = cms(contracts.document(shopId).second)
                fixture.rejectSignature = true
                assertEquals(400, assertFailsWith<ApiException> { contracts.sign(shopId, signature, "") }.status)
                fixture.rejectSignature = false
                fixture.unavailable = true
                assertEquals(503, assertFailsWith<ApiException> { contracts.sign(shopId, signature, "") }.status)
                assertEquals(ContractStatus.PREPARED, contracts.contract(shopId)?.status)
            }
        }
    }

    @Test
    fun `мобильное подписание проходит через SIGEX и выдаёт QR и обе ссылки`() {
        SigexFixture().use { fixture ->
            service(emptySet(), fixture.client).use { contracts ->
                contracts.ensure(shopId)
                fixture.signature = cms(contracts.document(shopId).second)
                val started = contracts.startMobileSign(shopId)
                assertTrue(started.qrPngBase64.isNotBlank())
                assertEquals("", started.qrSvg)
                assertEquals("https://egov.kz/mobile", started.deeplink)
                assertEquals("https://egov.kz/business", started.businessDeeplink)
                assertEquals(404, assertFailsWith<ApiException> { contracts.mobileSignStatus("merchant-2", started.token) }.status)
                val result = awaitSigex(contracts, started.token)
                assertEquals(MobileSignStatus.SIGNED, result.status, result.error)
                assertEquals(partnerBin, result.contract?.signerId)
                assertEquals(ContractStatus.SIGNED, contracts.contract(shopId)?.status)
            }
        }
    }

    @Test
    fun `отмена eGov через SIGEX оставляет договор неподписанным`() {
        SigexFixture().use { fixture ->
            fixture.canceled = true
            service(emptySet(), fixture.client).use { contracts ->
                contracts.ensure(shopId)
                val started = contracts.startMobileSign(shopId)
                val result = awaitSigex(contracts, started.token)
                assertEquals(MobileSignStatus.REJECTED, result.status)
                assertTrue(result.error.contains("отменено"), result.error)
                assertEquals(ContractStatus.PREPARED, contracts.contract(shopId)?.status)
                assertTrue(fixture.requests.none { it == "POST /api" })
            }
        }
    }

    @Test
    fun `после перезапуска SIGEX процедура продолжается по сохранённым адресам`() {
        SigexFixture().use { fixture ->
            val first = service(emptySet(), fixture.client)
            first.ensure(shopId)
            fixture.signature = cms(first.document(shopId).second)
            // A stopped worker cannot exchange data; polling on a new instance resumes it.
            first.close()
            val started = first.startMobileSign(shopId)
            service(emptySet(), fixture.client).use { second ->
                val result = awaitSigex(second, started.token)
                assertEquals(MobileSignStatus.SIGNED, result.status, result.error)
            }
        }
    }

    @Test
    fun `SIGEX не разрешает отправить договор на посторонний адрес`() {
        SigexFixture().use { fixture ->
            fixture.foreignDataUrl = true
            assertFailsWith<SigexUnavailable> { fixture.client.start("Тест", "https://sarqytapp.com/partner") }
            assertEquals(listOf("POST /api/egovQr"), fixture.requests.toList())
        }
    }

    @Test
    fun `SIGEX errors identify the failed stage and leave the contract unsigned`() {
        SigexFixture().use { fixture ->
            service(emptySet(), fixture.client).use { contracts ->
                contracts.ensure(shopId)
                val signature = cms(contracts.document(shopId).second)
                val stages = mapOf("/api" to "зарегистрировать подпись",
                    "/api/testDocument/data" to "связать подпись с договором")
                for ((path, description) in stages) {
                    fixture.errorAt = path
                    fixture.errorMessage = "Authentication required"
                    val error = assertFailsWith<ApiException> { contracts.sign(shopId, signature, "127.0.0.1") }
                    assertEquals(400, error.status)
                    assertTrue(description in error.message, error.message)
                    assertTrue("требуется аутентификация" in error.message, error.message)
                    assertTrue("sigex-" in error.message)
                    assertEquals("POST $path", fixture.requests.last(), "Stop at the failed operation")
                    val row = transaction { Contracts.selectAll().where { Contracts.merchantId eq shopId }.first() }
                    assertEquals(ContractStatus.PREPARED, row[Contracts.status])
                    assertNull(row[Contracts.signature])
                }
            }
        }
    }

    @Test
    fun `private registration verifies the signature without protected registry calls`() {
        SigexFixture().use { fixture ->
            service(emptySet(), fixture.client).use { contracts ->
                contracts.ensure(shopId)
                val signature = cms(contracts.document(shopId).second)
                assertEquals(ContractStatus.SIGNED, contracts.sign(shopId, signature, "").status)
                assertEquals(listOf("POST /api", "POST /api/testDocument/data"), fixture.requests.toList())
                assertTrue(contracts.signature(shopId).second.contentEquals(Base64.getDecoder().decode(signature)))
            }
        }
    }

    @Test
    fun `provider digest mismatch and invalid cryptographic signature cannot sign a contract`() {
        SigexFixture().use { fixture ->
            service(emptySet(), fixture.client).use { contracts ->
                contracts.ensure(shopId)
                val pdf = contracts.document(shopId).second
                // Correct CMS structure and matching PDF, but signed with a key
                // unrelated to the embedded certificate: registration must fail.
                assertEquals(400, assertFailsWith<ApiException> {
                    contracts.sign(shopId, cms(pdf, key = keys().private), "")
                }.status)
                assertEquals(listOf("POST /api"), fixture.requests.toList())
                fixture.wrongDigest = true
                assertEquals(400, assertFailsWith<ApiException> { contracts.sign(shopId, cms(pdf), "") }.status)
                fixture.wrongDigest = false
                fixture.omitDigest = true
                assertEquals(503, assertFailsWith<ApiException> { contracts.sign(shopId, cms(pdf), "") }.status)
                assertEquals(ContractStatus.PREPARED, contracts.contract(shopId)?.status)
            }
        }
    }

    @Test
    fun `unknown SIGEX error data and secret URLs do not enter response or logs`() {
        val logger = org.slf4j.LoggerFactory.getLogger(SigexClient::class.java) as ch.qos.logback.classic.Logger
        val appender = ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>()
        appender.start()
        logger.addAppender(appender)
        try {
            SigexFixture().use { fixture ->
                fixture.errorAt = "/api"
                fixture.errorMessage = "private-cms-contents https://sigex.kz/api/qr/secret-token\nforged log line"
                fixture.errorRequestId = "private-request-id"
                val error = assertFailsWith<com.sarqyt.server.security.SignatureRejected> {
                    fixture.client.verify(cms("document".toByteArray()), "document".toByteArray(), "test.pdf")
                }
                assertTrue("неизвестную ошибку" in error.message.orEmpty())
                val logs = appender.list.joinToString { it.formattedMessage }
                for (secret in listOf("private-cms", "secret-token", "forged log", "private-request-id")) {
                    assertTrue(secret !in error.message.orEmpty())
                    assertTrue(secret !in logs)
                }
                assertTrue("operation=REGISTER" in logs)
                assertTrue("reason=unknown:" in logs)
            }
        } finally { logger.detachAppender(appender); appender.stop() }
    }

    private fun awaitSigex(contracts: ContractService, token: String): com.sarqyt.api.MobileSignStatusResponse {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
        while (true) {
            val result = contracts.mobileSignStatus(shopId, token)
            if (result.status != MobileSignStatus.WAITING) return result
            assertTrue(System.nanoTime() < deadline, "SIGEX signing did not finish")
            Thread.sleep(30)
        }
    }

    /** HTTP fixture: exercises the actual client, JSON, binary uploads and concurrent QR calls. */
    private inner class SigexFixture : AutoCloseable {
        val documentId = "testDocument"
        val requests = java.util.Collections.synchronizedList(mutableListOf<String>())
        @Volatile var signature = ""
        @Volatile var rejectSignature = false
        @Volatile var unavailable = false
        @Volatile var canceled = false
        var errorAt = ""
        var errorMessage = ""
        var errorRequestId = "1570108542768139099"
        var wrongDigest = false
        var omitDigest = false
        var foreignDataUrl = false
        var verifiedCms = ""
            private set
        private val dataSent = CountDownLatch(1)
        private val executor = Executors.newCachedThreadPool()
        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        private val baseUrl = "http://127.0.0.1:${server.address.port}"
        val client = SigexClient(baseUrl)
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        init {
            server.executor = executor
            server.createContext("/") { exchange ->
                val path = exchange.requestURI.path
                requests.add("${exchange.requestMethod} $path")
                try {
                    val body = exchange.requestBody.readBytes()
                    if (unavailable) {
                        exchange.sendResponseHeaders(503, -1)
                    } else {
                        val result = if (path == errorAt) buildJsonObject {
                            put("message", errorMessage); put("requestID", errorRequestId)
                        } else when (path) {
                            "/api/egovQr" -> buildJsonObject {
                                put("expireAt", Instant.now().plusSeconds(60).toEpochMilli())
                                put("qrCode", "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jwioAAAAASUVORK5CYII=")
                                put("eGovMobileLaunchLink", "https://egov.kz/mobile")
                                put("eGovBusinessLaunchLink", "https://egov.kz/business")
                                put("dataURL", if (foreignDataUrl) "https://attacker.example/steal" else "$baseUrl/api/qr/data")
                                put("signURL", "$baseUrl/api/qr/sign")
                            }
                            "/api/qr/data" -> {
                                val payload = json.decodeFromString<MgovSignPayload>(body.decodeToString())
                                assertEquals("CMS_WITH_DATA", payload.signMethod)
                                assertEquals(1, payload.documentsToSign.single().id)
                                dataSent.countDown()
                                buildJsonObject { put("signURL", "$baseUrl/api/qr/sign") }
                            }
                            "/api/qr/sign" -> {
                                assertTrue(dataSent.await(3, TimeUnit.SECONDS))
                                if (canceled) buildJsonObject { put("status", "CANCELED") }
                                else json.encodeToJsonElement(MgovSignPayload.serializer(), MgovSignPayload(documentsToSign = listOf(
                                    MgovDocument(nameRu = "Договор", nameKz = "Шарт", nameEn = "Contract",
                                        document = MgovFileWrapper(MgovFile(data = signature)))
                                ))).jsonObject
                            }
                            "/api" -> {
                                val request = json.parseToJsonElement(body.decodeToString()).jsonObject
                                assertEquals(true, request["settings"]?.jsonObject?.get("private")?.jsonPrimitive?.boolean)
                                assertEquals(true, request["settings"]?.jsonObject?.get("strictSignersRequirements")?.jsonPrimitive?.boolean)
                                assertEquals("nca", request["settings"]?.jsonObject?.get("signersRequirements")?.jsonArray?.single()?.jsonObject?.get("ca")?.jsonPrimitive?.content)
                                if (rejectSignature) buildJsonObject { put("message", "Certificate is revoked"); put("requestID", 1) }
                                else {
                                    verifiedCms = request["signature"]!!.jsonPrimitive.content
                                    val embedded = org.bouncycastle.cms.CMSSignedData(Base64.getDecoder().decode(verifiedCms)).signedContent.content as ByteArray
                                    if (runCatching { CmsVerifier(setOf(root)).verify(verifiedCms, embedded) }.isFailure) {
                                        buildJsonObject { put("message", "Invalid signature"); put("requestID", 2) }
                                    } else buildJsonObject { put("documentId", documentId); put("signId", 1) }
                                }
                            }
                            "/api/testDocument/data" -> {
                                CmsVerifier(setOf(root)).verify(verifiedCms, body)
                                buildJsonObject {
                                    put("documentId", documentId)
                                    put("signedDataSize", body.size)
                                    if (!omitDigest) putJsonObject("digests") {
                                        put("2.16.840.1.101.3.4.2.1", Base64.getEncoder().encodeToString(
                                            java.security.MessageDigest.getInstance("SHA-256").digest(if (wrongDigest) byteArrayOf(0) else body)))
                                    }
                                }
                            }
                            "/api/testDocument/verify", "/api/testDocument/buildEzSigner" -> {
                                buildJsonObject { put("message", "Authentication required"); put("requestID", 3) }
                            }
                            else -> error("Unexpected request $path (private document metadata must not be fetched)")
                        }
                        val bytes = result.toString().toByteArray()
                        exchange.responseHeaders.add("Content-Type", "application/json")
                        exchange.sendResponseHeaders(200, bytes.size.toLong())
                        exchange.responseBody.write(bytes)
                    }
                } catch (e: Throwable) {
                    exchange.sendResponseHeaders(500, -1)
                } finally { exchange.close() }
            }
            server.start()
        }

        override fun close() { server.stop(0); executor.shutdownNow() }
    }

    // ── Вспомогательное: свой удостоверяющий центр ───────────

    private fun keys(): KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()

    private fun certificate(
        subject: String,
        issuer: String,
        subjectKey: java.security.PublicKey,
        issuerKey: PrivateKey,
        ca: Boolean,
    ): X509Certificate {
        val from = Date.from(Instant.now().minus(1, ChronoUnit.DAYS))
        val to = Date.from(Instant.now().plus(365, ChronoUnit.DAYS))
        val builder = JcaX509v3CertificateBuilder(
            X500Name(issuer),
            BigInteger.valueOf(System.nanoTime()),
            from,
            to,
            X500Name(subject),
            subjectKey,
        )
        builder.addExtension(
            org.bouncycastle.asn1.x509.Extension.basicConstraints,
            true,
            org.bouncycastle.asn1.x509.BasicConstraints(ca),
        )
        val signer = JcaContentSignerBuilder("SHA256withRSA")
            .setProvider(BouncyCastleProvider.PROVIDER_NAME)
            .build(issuerKey)
        return JcaX509CertificateConverter()
            .setProvider(BouncyCastleProvider.PROVIDER_NAME)
            .getCertificate(builder.build(signer))
    }

    /** CMS с вложенным документом — ровно то, что отдаёт NCALayer. */
    private fun cms(
        data: ByteArray,
        cert: X509Certificate = partnerCert,
        key: PrivateKey = partnerKey.private,
        chain: List<X509Certificate> = listOf(partnerCert, root),
    ): String {
        val generator = CMSSignedDataGenerator()
        generator.addSignerInfoGenerator(
            JcaSimpleSignerInfoGeneratorBuilder()
                .setProvider(BouncyCastleProvider.PROVIDER_NAME)
                .build("SHA256withRSA", key, cert),
        )
        generator.addCertificates(JcaCertStore(chain))
        val signed = generator.generate(CMSProcessableByteArray(data), true)
        return Base64.getEncoder().encodeToString(signed.encoded)
    }
}
