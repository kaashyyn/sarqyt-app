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
    private fun service(anchors: Set<X509Certificate> = setOf(root)) = ContractService(
        config = config,
        documents = ContractDocument(),
        verifier = CmsVerifier(anchors),
        email = null,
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
