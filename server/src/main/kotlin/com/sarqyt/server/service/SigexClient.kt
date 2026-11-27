package com.sarqyt.server.service

import com.sarqyt.server.security.SignatureRejected
import com.sarqyt.server.security.SignerIdentity
import com.sarqyt.server.security.decodeCmsSignature
import kotlinx.serialization.json.*
import org.bouncycastle.cms.CMSSignedData
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.UUID
import org.slf4j.LoggerFactory

class SigexUnavailable : RuntimeException("SIGEX временно недоступен. Попробуйте ещё раз.")

data class SigexQr(
    val expiresAt: Instant,
    val qrPngBase64: String,
    val mobileLink: String,
    val businessLink: String,
    val dataUrl: String,
    val signUrl: String,
)

data class SigexVerifiedSignature(
    val identity: SignerIdentity,
    val cms: ByteArray,
    val documentId: String,
    val signId: Int,
    val evidence: String,
)

/** Public SIGEX API: QR transport and registration with OCSP/TSP verification. */
open class SigexClient(
    private val baseUrl: String = "https://sigex.kz",
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(8))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build(),
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val log = LoggerFactory.getLogger(SigexClient::class.java)
    // Fixed translations from https://sigex.kz/api/strings. Never echo arbitrary
    // upstream bodies: they may contain document data or secret QR URLs.
    private val errorTranslations: JsonObject by lazy {
        javaClass.getResourceAsStream("/sigex-errors-ru.json")!!.bufferedReader().use {
            json.parseToJsonElement(it.readText()).jsonObject
        }
    }

    private enum class Operation(val title: String) {
        REGISTER("зарегистрировать подпись"), BIND("связать подпись с договором"),
        QR_START("начать подписание через eGov"), QR_DATA("передать договор в eGov"),
        QR_RESULT("получить подпись из eGov")
    }

    open fun start(description: String, backUrl: String): SigexQr {
        val response = request(Operation.QR_START, "$baseUrl/api/egovQr", buildJsonObject {
            put("description", description)
            putJsonObject("whenDone") { put("backUrl", backUrl) }
        })
        val expiry = Instant.ofEpochMilli(response["expireAt"]?.jsonPrimitive?.longOrNull ?: throw SigexUnavailable())
        if (!expiry.isAfter(Instant.now())) throw SigexUnavailable()
        val png = response.required("qrCode")
        val bytes = runCatching { Base64.getDecoder().decode(png) }.getOrElse { throw SigexUnavailable() }
        if (bytes.size !in 8..1_000_000 || !bytes.take(8).toByteArray().contentEquals(
                byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a))) throw SigexUnavailable()
        return SigexQr(expiry, png, launchLink(response.required("eGovMobileLaunchLink")),
            launchLink(response.required("eGovBusinessLaunchLink")),
            providerUri(response.required("dataURL")).toString(), providerUri(response.required("signURL")).toString())
    }

    open fun sendData(url: String, payload: MgovSignPayload) {
        request(Operation.QR_DATA, url, json.encodeToJsonElement(MgovSignPayload.serializer(), payload).jsonObject, timeoutSeconds = 45)
    }

    open fun awaitSignature(url: String): String {
        val response = request(Operation.QR_RESULT, url, timeoutSeconds = 45)
        if (response["status"]?.jsonPrimitive?.contentOrNull == "CANCELED") {
            throw SignatureRejected("Подписание отменено в eGov. Начните заново, когда будете готовы.")
        }
        val docs = response["documentsToSign"] as? JsonArray ?: throw SigexUnavailable()
        if (response["signMethod"]?.jsonPrimitive?.contentOrNull != "CMS_WITH_DATA" || docs.size != 1 ||
            docs.single().jsonObject["id"]?.jsonPrimitive?.intOrNull != 1) {
            throw SignatureRejected("eGov вернул неподходящий результат подписания")
        }
        return docs.single().jsonObject["document"]?.jsonObject?.get("file")?.jsonObject?.required("data")
            ?: throw SigexUnavailable()
    }

    /** No local GOST cryptography: SIGEX verifies it; exact PDF binding is also checked here. */
    open fun verify(cmsBase64: String, pdf: ByteArray, title: String): SigexVerifiedSignature {
        val raw = decodeCmsSignature(cmsBase64)
        val cms = runCatching { CMSSignedData(raw) }.getOrElse { throw SignatureRejected("Это не подпись формата CMS") }
        if (cms.signerInfos.signers.size != 1) throw SignatureRejected("Ожидается одна подпись партнёра")
        if (!(cms.signedContent?.content as? ByteArray).contentEquals(pdf)) {
            throw SignatureRejected("Подписан не тот документ. Скачайте договор заново и подпишите его.")
        }
        val registered = request(Operation.REGISTER, "$baseUrl/api", buildJsonObject {
            put("title", title); put("description", "Договор присоединения Sarqyt")
            put("signType", "cms"); put("signature", Base64.getEncoder().encodeToString(raw))
            putJsonObject("settings") {
                put("private", true)
                put("strictSignersRequirements", true)
                putJsonArray("signersRequirements") { add(buildJsonObject { put("ca", "nca") }) }
            }
        })
        val id = registered.required("documentId")
        if (!id.matches(Regex("[A-Za-z0-9_-]{1,100}"))) throw SigexUnavailable()
        val signId = registered["signId"]?.jsonPrimitive?.intOrNull ?: throw SigexUnavailable()
        val bound = request(Operation.BIND, "$baseUrl/api/$id/data", bytes = pdf)
        if (bound.required("documentId") != id) throw SigexUnavailable()
        val signer = cms.signerInfos.signers.single()
        // Registration validates the signature, CA, OCSP and TSP. Completing it
        // binds the original document. Private registry read/verify/export APIs
        // require separate SIGEX authentication; they are not part of this flow.
        val digestAttribute = signer.signedAttributes
            ?.get(org.bouncycastle.asn1.cms.CMSAttributes.messageDigest)
            ?.takeIf { it.attrValues.size() == 1 }
            ?: throw SignatureRejected("В подписи отсутствует хеш документа")
        val signedDigest = runCatching {
            org.bouncycastle.asn1.ASN1OctetString.getInstance(digestAttribute.attrValues.getObjectAt(0)).octets
        }.getOrElse { throw SignatureRejected("Неверный хеш в подписи документа") }
        val confirmedDigest = runCatching {
            val digests = bound["digests"] as? JsonObject ?: throw SigexUnavailable()
            Base64.getDecoder().decode(digests.required(signer.digestAlgOID))
        }.getOrElse { throw SigexUnavailable() }
        if (!java.security.MessageDigest.isEqual(signedDigest, confirmedDigest)) {
            throw SignatureRejected("SIGEX не подтвердил соответствие подписи этому договору")
        }
        val size = (bound["signedDataSize"] as? JsonPrimitive)?.longOrNull
        if (size != null && size != 0L && size != pdf.size.toLong()) throw SigexUnavailable()
        val cert = cms.certificates.getMatches(null).singleOrNull { signer.sid.match(it) }
            ?: throw SignatureRejected("Нет сертификата подписанта")
        fun subjectId(prefix: String): String = cert.subject.rdNs.asSequence().flatMap { it.typesAndValues.asSequence() }
            .map { it.value.toString() }.firstOrNull { it.startsWith(prefix) }?.removePrefix(prefix).orEmpty()
        val iin = subjectId("IIN")
        val bin = subjectId("BIN")
        if ((iin.isNotEmpty() && !iin.matches(Regex("[0-9]{12}"))) ||
            (bin.isNotEmpty() && !bin.matches(Regex("[0-9]{12}"))) || (iin.isEmpty() && bin.isEmpty())) throw SigexUnavailable()
        val name = cert.subject.getRDNs(org.bouncycastle.asn1.x500.style.BCStyle.CN).firstOrNull()
            ?.first?.value?.toString().orEmpty().take(200)
        val pem = "-----BEGIN CERTIFICATE-----\n" + Base64.getMimeEncoder(64, byteArrayOf(10)).encodeToString(cert.encoded) +
            "\n-----END CERTIFICATE-----\n"
        val verifiedAt = Instant.now()
        return SigexVerifiedSignature(SignerIdentity(name, iin, bin, pem, true, verifiedAt), raw, id, signId,
            buildJsonObject {
                put("registration", JsonObject(registered.filterKeys { it != "data" }))
                putJsonObject("verification") {
                    put("method", "sigex-registration-and-document-binding")
                    put("verifiedAt", verifiedAt.toString())
                    put("documentSha256", sha256Hex(pdf))
                    put("binding", bound)
                }
            }.toString())
    }

    private fun request(operation: Operation, url: String, body: JsonObject? = null, bytes: ByteArray? = null, timeoutSeconds: Long = 20): JsonObject {
        val builder = HttpRequest.newBuilder(providerUri(url)).timeout(Duration.ofSeconds(timeoutSeconds))
        when {
            bytes != null -> builder.header("Content-Type", "application/octet-stream").POST(HttpRequest.BodyPublishers.ofByteArray(bytes))
            body != null -> builder.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            else -> builder.GET()
        }
        val response = try { http.send(builder.build(), HttpResponse.BodyHandlers.ofString()) }
        catch (e: InterruptedException) { Thread.currentThread().interrupt(); throw e }
        catch (e: java.io.IOException) {
            log.warn("SIGEX transport failure operation={} type={}", operation, e.javaClass.simpleName)
            throw SigexUnavailable()
        }
        if (response.statusCode() != 200 || response.body().length > 16_000_000) {
            log.warn("SIGEX response failure operation={} http_status={}", operation, response.statusCode())
            throw SigexUnavailable()
        }
        val parsed = runCatching { json.parseToJsonElement(response.body()).jsonObject }.getOrElse { throw SigexUnavailable() }
        if (parsed.containsKey("message")) {
            val message = (parsed["message"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val translation = errorTranslations[message]?.jsonPrimitive?.contentOrNull
            val requestId = (parsed["requestID"] as? JsonPrimitive)?.contentOrNull
                ?.takeIf { it.matches(Regex("[0-9]{1,30}")) } ?: "unavailable"
            val reference = "sigex-${UUID.randomUUID().toString().take(8)}"
            val safeMessage = if (translation != null) message else "unknown:${sha256Hex(message.toByteArray()).take(16)}"
            log.warn("SIGEX rejected operation={} reason={} request_id={} reference={}",
                operation, safeMessage, requestId, reference)
            val reason = translation?.let { "Причина SIGEX: $it." }
                ?: "Сервис вернул неизвестную ошибку. Передайте код в поддержку Sarqyt."
            throw SignatureRejected("Не удалось ${operation.title}. $reason Код: $reference")
        }
        return parsed
    }

    /** Returned URLs are secrets; keep them server-side and prevent redirects/SSRF. */
    private fun providerUri(url: String): URI {
        val uri = runCatching { URI(url) }.getOrElse { throw SigexUnavailable() }
        val base = URI(baseUrl)
        val sameOrigin = uri.scheme == base.scheme && uri.host == base.host && uri.port == base.port
        val sigex = uri.scheme == "https" && uri.port in listOf(-1, 443) &&
            (uri.host == "sigex.kz" || uri.host?.endsWith(".sigex.kz") == true)
        if ((!sameOrigin && !sigex) || uri.userInfo != null || uri.fragment != null) throw SigexUnavailable()
        return uri
    }

    private fun launchLink(value: String): String {
        val uri = runCatching { URI(value) }.getOrElse { throw SigexUnavailable() }
        if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null) throw SigexUnavailable()
        return value
    }

    private fun JsonObject.required(key: String): String =
        (get(key) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: throw SigexUnavailable()
}
