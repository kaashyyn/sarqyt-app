package com.sarqyt.server.security

import org.bouncycastle.asn1.x500.style.BCStyle
import org.bouncycastle.asn1.x500.style.IETFUtils
import org.bouncycastle.cert.X509CertificateHolder
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cms.CMSSignedData
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.util.Selector
import org.slf4j.LoggerFactory
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.Security
import java.security.cert.CertPathValidator
import java.security.cert.CertificateFactory
import java.security.cert.PKIXParameters
import java.security.cert.TrustAnchor
import java.security.cert.X509Certificate
import java.time.Instant
import java.util.Base64
import java.util.Date

private val log = LoggerFactory.getLogger("Cms")

/**
 * Кто подписал документ — по самой подписи, а не по словам клиента.
 */
data class SignerIdentity(
    /** ФИО или название из сертификата. */
    val name: String,
    /** ИИН физлица; у ключа организации бывает пустым. */
    val iin: String,
    /** БИН организации; у ИП с личным ключом пустой. */
    val bin: String,
    /** Сертификат в PEM: подпись проверяют и через десять лет, уже без нас. */
    val certPem: String,
    /** Дошла ли цепочка до корня НУЦ РК. Ложь — корней на сервере нет. */
    val chainVerified: Boolean,
    /** Время подписи из самой подписи; null — атрибута не было. */
    val signedAt: Instant?
)

/** Подпись не годится. Текст уходит человеку в кабинет, поэтому он по-русски. */
class SignatureRejected(message: String) : Exception(message)

/**
 * Проверка CMS-подписи ЭЦП РК.
 *
 * Подписывает партнёр у себя: NCALayer открывает его ключ, спрашивает
 * пароль и отдаёт браузеру готовый CMS. Всё, что после этого приходит
 * к нам, — недоверенные байты: клиент может прислать подпись под другим
 * документом, подпись чужого человека или просто мусор. Поэтому здесь
 * проверяется четыре вещи, и все четыре обязательны:
 *
 *  1. подпись математически верна;
 *  2. подписан именно наш документ, байт в байт;
 *  3. сертификат действует на момент приёма подписи;
 *  4. цепочка сертификатов ведёт к корню НУЦ РК.
 *
 * Без настроенных корней результат разбора не подтверждает доверие к
 * сертификату. ContractService запрещает принимать такие договоры.
 *
 * Отзыв сертификата (CRL/OCSP) не проверяется: для этого нужен доступ
 * наружу в момент подписания, а отозванный ключ — редкий и разбираемый
 * руками случай. В подписи хранится сертификат целиком, поэтому проверить
 * отзыв задним числом можно всегда.
 */
class CmsVerifier(private val anchors: Set<X509Certificate>) {

    /**
     * Настроены ли корни НУЦ.
     *
     * Если да — подпись с несошедшейся цепочкой отвергается: раз мы умеем
     * отличать настоящую ЭЦП от самодельной, принимать самодельную нельзя.
     * Если нет — сервис договоров отказывает в подписании до настройки корней.
     */
    val strict: Boolean get() = anchors.isNotEmpty()

    init {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(BouncyCastleProvider())
        }
        if (anchors.isEmpty()) {
            log.warn(
                "Корневых сертификатов НУЦ РК нет: подписание договоров недоступно. " +
                    "Положи их в каталог из NCA_TRUST_DIR — см. docs/LEGAL_SIGNING.md",
            )
        }
    }

    /**
     * Проверить подпись под [expectedContent].
     *
     * @param cmsBase64 CMS из NCALayer, как его отдал браузер.
     * @param expectedContent те самые байты PDF, что лежат у нас в базе.
     */
    fun verify(cmsBase64: String, expectedContent: ByteArray, now: Instant = Instant.now()): SignerIdentity {
        val raw = runCatching { Base64.getDecoder().decode(cmsBase64.trim()) }
            .getOrElse { throw SignatureRejected("Подпись пришла в непонятном виде") }

        val signed = runCatching { CMSSignedData(raw) }
            .getOrElse { throw SignatureRejected("Это не подпись формата CMS") }

        // Данные должны лежать внутри подписи: так подписанный комплект —
        // один файл, и вопрос «а под чем же эта подпись» не возникает
        // ни у нас, ни в суде.
        val content = signed.signedContent?.content as? ByteArray
            ?: throw SignatureRejected("Подпись пришла без документа внутри")
        if (!content.contentEquals(expectedContent)) {
            throw SignatureRejected("Подписан не тот документ. Скачайте договор заново и подпишите его.")
        }

        val signer = signed.signerInfos.signers.firstOrNull()
            ?: throw SignatureRejected("В подписи нет ни одного подписанта")

        // Приведение — плата за дженерики BouncyCastle: `SignerId` и есть
        // селектор держателей сертификатов, но объявлен он сырым типом.
        @Suppress("UNCHECKED_CAST")
        val certHolder = signed.certificates
            .getMatches(signer.sid as Selector<X509CertificateHolder>)
            .firstOrNull()
            ?: throw SignatureRejected("В подписи нет сертификата подписанта")
        val cert = JcaX509CertificateConverter()
            .setProvider(BouncyCastleProvider.PROVIDER_NAME)
            .getCertificate(certHolder)

        val verified = runCatching {
            signer.verify(
                JcaSimpleSignerInfoVerifierBuilder()
                    .setProvider(BouncyCastleProvider.PROVIDER_NAME)
                    .build(cert),
            )
        }.getOrElse {
            // Ключи ГОСТ НУЦ РК стоковый BouncyCastle не считает. Человеку
            // нужно сказать, что делать, а не «verification failed».
            log.warn("Подпись не проверилась: {}", it.toString())
            throw SignatureRejected(
                "Подпись не удалось проверить. Если ключ ГОСТ, подпишите RSA-ключом: " +
                    "в NCALayer он называется RSA256.",
            )
        }
        if (!verified) throw SignatureRejected("Подпись не сходится с документом")

        // signingTime сохраняем как заявленное подписантом время, но не
        // используем для проверки срока действия: это не доверенная метка времени.
        val signedAt = signer.signedAttributes
            ?.get(org.bouncycastle.asn1.cms.CMSAttributes.signingTime)
            ?.let { attr ->
                runCatching {
                    org.bouncycastle.asn1.cms.Time.getInstance(attr.attrValues.getObjectAt(0)).date.toInstant()
                }.getOrNull()
            }

        // Проверяем сертификат на текущую дату, чтобы не принимать истёкшие ключи.
        val at = now
        runCatching { cert.checkValidity(Date.from(at)) }
            .onFailure { throw SignatureRejected("Срок действия сертификата ЭЦП не подходит для подписания сейчас") }

        val chainVerified = if (anchors.isEmpty()) false else verifyChain(cert, signed, at)

        return SignerIdentity(
            name = subjectName(certHolder),
            iin = subjectId(certHolder, "IIN"),
            bin = subjectId(certHolder, "BIN"),
            certPem = pem(cert),
            chainVerified = chainVerified,
            signedAt = signedAt,
        )
    }

    /**
     * Цепочка от сертификата подписанта до корня НУЦ.
     *
     * Промежуточные сертификаты берём из самой подписи: NCALayer кладёт
     * их туда, и ходить за ними в сеть в момент подписания не нужно.
     * Проверка отзыва выключена намеренно — см. описание класса.
     */
    private fun verifyChain(cert: X509Certificate, signed: CMSSignedData, at: Instant): Boolean {
        val converter = JcaX509CertificateConverter().setProvider(BouncyCastleProvider.PROVIDER_NAME)
        val bundled = signed.certificates
            .getMatches(null as Selector<X509CertificateHolder>?)
            .map(converter::getCertificate)

        // Путь строим руками, снизу вверх: полноценный PKIXBuilder требует
        // хранилища сертификатов, а у нас их ровно столько, сколько прислали.
        val path = mutableListOf(cert)
        var current = cert
        while (anchors.none { it.subjectX500Principal == current.issuerX500Principal }) {
            val issuer = bundled.firstOrNull {
                it.subjectX500Principal == current.issuerX500Principal && it != current
            } ?: run {
                log.warn("Цепочка сертификата оборвалась на {}", current.issuerX500Principal)
                return false
            }
            if (issuer in path || path.size >= 16) {
                log.warn("Циклическая или слишком длинная цепочка сертификатов")
                return false
            }
            path += issuer
            current = issuer
        }

        return runCatching {
            val factory = CertificateFactory.getInstance("X.509")
            val params = PKIXParameters(anchors.map { TrustAnchor(it, null) }.toSet()).apply {
                isRevocationEnabled = false
                date = Date.from(at)
            }
            CertPathValidator.getInstance("PKIX").validate(factory.generateCertPath(path), params)
            true
        }.getOrElse {
            log.warn("Цепочка до корня НУЦ не сошлась: {}", it.toString())
            false
        }
    }

    private fun subjectName(holder: X509CertificateHolder): String {
        val cn = rdn(holder, BCStyle.CN)
        val org = rdn(holder, BCStyle.O)
        return listOf(cn, org).filter { it.isNotBlank() }.distinct().joinToString(", ").take(200)
    }

    /**
     * ИИН и БИН в сертификатах НУЦ лежат по-разному: то в `SERIALNUMBER`,
     * то в `OU`, то в обоих сразу. Ищем по всем полям строку вида `IIN…`
     * или `BIN…` — так находится и то и другое, независимо от того, куда
     * их положил конкретный УЦ.
     */
    private fun subjectId(holder: X509CertificateHolder, prefix: String): String {
        val values = holder.subject.rdNs.flatMap { rdn ->
            rdn.typesAndValues.map { IETFUtils.valueToString(it.value) }
        }
        return values.firstNotNullOfOrNull { value ->
            Regex("$prefix(\\d{12})").find(value)?.groupValues?.get(1)
        }.orEmpty()
    }

    private fun rdn(holder: X509CertificateHolder, type: org.bouncycastle.asn1.ASN1ObjectIdentifier): String =
        holder.subject.getRDNs(type).firstOrNull()
            ?.first?.value
            ?.let(IETFUtils::valueToString)
            .orEmpty()

    private fun pem(cert: X509Certificate): String {
        val body = Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(cert.encoded)
        return "-----BEGIN CERTIFICATE-----\n$body\n-----END CERTIFICATE-----\n"
    }
}

/**
 * Корневые сертификаты НУЦ РК из каталога.
 *
 * Каталога может не быть вовсе: на ноутбуке разработчика он не нужен,
 * а на проде его наполняют руками — файлы публичные, но качать их
 * автоматически мы не станем, иначе доверие к подписям будет зависеть
 * от того, кто в тот момент отвечал по этому адресу.
 */
fun loadTrustAnchors(dir: String): Set<X509Certificate> {
    val path = Path.of(dir)
    if (!Files.isDirectory(path)) return emptySet()

    val factory = CertificateFactory.getInstance("X.509")
    return Files.list(path).use { stream ->
        stream.toList()
            .filter { Files.isRegularFile(it) }
            .mapNotNull { file ->
                runCatching {
                    Files.newInputStream(file).use { factory.generateCertificate(it) as X509Certificate }
                }.onFailure { log.warn("Не сертификат, пропускаю: {}", file.fileName) }.getOrNull()
            }
            .toSet()
    }.also { log.info("Корневых сертификатов НУЦ загружено: {}", it.size) }
}

/** Разбор PEM без файла — для тестов и для повторной проверки старых подписей. */
fun certificateFrom(pem: String): X509Certificate =
    CertificateFactory.getInstance("X.509")
        .generateCertificate(ByteArrayInputStream(pem.toByteArray()))
        as X509Certificate
