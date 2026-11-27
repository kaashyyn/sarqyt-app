package com.sarqyt.web.partner

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.browser.document
import kotlinx.browser.window
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.set
import org.w3c.dom.HTMLAnchorElement
import org.w3c.dom.WebSocket
import org.w3c.dom.url.URL
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Подписание через NCALayer.
 *
 * NCALayer — программа Национального удостоверяющего центра, которая стоит
 * у партнёра на компьютере и держит локальный WebSocket. Ключ ЭЦП не
 * покидает его машину: браузер отдаёт туда документ, человек выбирает
 * ключ и вводит пароль в окне NCALayer, а обратно приходит готовая подпись.
 * Ни ключа, ни пароля мы не видим — и не должны.
 *
 * Протокол — модуль `kz.gov.pki.knca.basics`, метод `sign`. Старый
 * `commonUtils` объявлен устаревшим самим НУЦ, и новые версии NCALayer
 * от него постепенно отказываются.
 *
 * Библиотеку `ncalayer-js-client` не берём: это тридцать строк протокола
 * против npm-зависимости в проекте, где npm-зависимостей нет вовсе.
 */
object NcaLayer {

    /** Адрес локального NCALayer. Он всегда на этом порту. */
    private const val URL = "wss://127.0.0.1:13579"

    /** Ссылка на установку — единственное, что можно предложить, если его нет. */
    const val INSTALL_URL = "https://pki.gov.kz/ncalayer/"

    /** Браузер не смог подключиться: запуск программы, TLS или разрешения браузера. */
    class NotRunning : Exception("NCALayer не отвечает")

    /** Человек закрыл окно выбора ключа. Это не ошибка, а отказ. */
    class Cancelled : Exception("Подписание отменено")

    /** NCALayer ответил ошибкой — её текст показываем как есть. */
    class Failed(message: String) : Exception(message)

    /**
     * Подписать документ и вернуть CMS в Base64.
     *
     * Данные уходят как Base64 с `decode: true` и `encapsulate: true`:
     * NCALayer раскодирует их, подпишет и вложит документ внутрь подписи.
     * Вложенный документ важен: подпись и файл дальше живут одним
     * комплектом, и вопрос «а под чем эта подпись» не возникает.
     */
    suspend fun signCms(documentBase64: String): String = suspendCancellableCoroutine { cont ->
        val socket = WebSocket(URL)
        var answered = false
        val connectTimer = window.setTimeout({
            if (!answered) {
                answered = true
                cont.resumeWithException(NotRunning())
                runCatching { socket.close() }
            }
        }, 10_000)

        socket.onopen = {
            window.clearTimeout(connectTimer)
            if (!answered) {
            val request = buildJsonObject {
                put("module", JsonPrimitive("kz.gov.pki.knca.basics"))
                put("method", JsonPrimitive("sign"))
                put(
                    "args",
                    buildJsonObject {
                        // null — любое хранилище: у кого-то ключ файлом,
                        // у кого-то на удостоверении личности или токене.
                        put("allowedStorages", JsonNull)
                        put("format", JsonPrimitive("cms"))
                        put("data", JsonPrimitive(documentBase64))
                        put(
                            "signingParams",
                            buildJsonObject {
                                put("decode", JsonPrimitive(true))
                                put("encapsulate", JsonPrimitive(true))
                                put("digested", JsonPrimitive(false))
                                put("tsaProfile", buildJsonObject { })
                            },
                        )
                        put(
                            "signerParams",
                            buildJsonObject {
                                // OID «подписание»: ключи аутентификации
                                // для подписи документов не годятся, и лучше
                                // отсеять их в окне выбора, чем отказом
                                // сервера после ввода пароля.
                                put(
                                    "extKeyUsageOids",
                                    buildJsonArray { add(JsonPrimitive("1.3.6.1.5.5.7.3.4")) },
                                )
                            },
                        )
                        put("locale", JsonPrimitive("ru"))
                    },
                )
            }
            socket.send(request.toString())
            }
        }

        socket.onmessage = { event ->
            if (!answered) {
                val text = event.asDynamic().data as? String
                runCatching { parse(text.orEmpty()) }
                    .onSuccess { signature ->
                        // NCALayer first sends its version, independently of our
                        // request. Only the following signing result completes it.
                        if (signature != null) {
                            answered = true
                            cont.resume(signature)
                            socket.close()
                        }
                    }
                    .onFailure {
                        answered = true
                        cont.resumeWithException(it)
                        socket.close()
                    }
            }
            Unit
        }

        // WebSocket errors do not distinguish a stopped application from
        // TLS, CSP or browser local-network permission failures.
        socket.onerror = {
            window.clearTimeout(connectTimer)
            if (!answered) {
                answered = true
                cont.resumeWithException(NotRunning())
                socket.close()
            }
            Unit
        }

        socket.onclose = {
            window.clearTimeout(connectTimer)
            if (!answered) {
                answered = true
                cont.resumeWithException(NotRunning())
            }
            Unit
        }

        cont.invokeOnCancellation {
            window.clearTimeout(connectTimer)
            answered = true
            runCatching { socket.close() }
        }
    }

    /**
     * Ответ NCALayer. null означает служебное приветствие, а не подпись.
     *
     * Успех — `{"status":true,"body":{"result":"<base64>"}}`; поля `result`
     * может не быть вовсе — это и означает «человек закрыл окно». Ошибка
     * приходит как `{"status":false,"message":…}`.
     */
    private fun parse(raw: String): String? {
        val json = Json.parseToJsonElement(raw).jsonObject
        val greeting = json["result"] as? JsonObject
        val version = greeting?.get("version") as? JsonPrimitive
        if ("status" !in json && version?.isString == true && !version.content.isBlank()) {
            return null
        }
        val ok = json["status"]?.jsonPrimitive?.contentOrNull?.toBoolean() ?: false
        if (!ok) {
            val message = json["message"]?.jsonPrimitive?.contentOrNull
                ?: json["code"]?.jsonPrimitive?.contentOrNull
                ?: "NCALayer вернул ошибку"
            throw Failed(message)
        }

        val body = json["body"] as? JsonObject ?: throw Failed("NCALayer ответил без результата")
        val result = body["result"] ?: throw Cancelled()
        // Несколько документов за раз мы не подписываем, но NCALayer
        // всё равно иногда отвечает массивом из одной подписи.
        return when (result) {
            is JsonArray -> result.firstOrNull()?.jsonPrimitive?.contentOrNull
            is JsonPrimitive -> result.contentOrNull
            else -> null
        } ?: throw Cancelled()
    }
}

/** Base64 для байт документа: их отдают в NCALayer в этом виде. */
fun ByteArray.toBase64(): String {
    // Через строку с кодами символов: `btoa` в браузере принимает строку,
    // а не массив байт. Посимвольно, потому что `fromCharCode` со всем
    // массивом сразу упирается в предел числа аргументов уже на сотне
    // килобайт — ровно на размере договора.
    val text = StringBuilder(size)
    forEach { text.append((it.toInt() and 0xFF).toChar()) }
    return window.btoa(text.toString())
}

/**
 * Отдать файл человеку.
 *
 * Через Blob, а не ссылкой на API: файл лежит за токеном кабинета,
 * а обычная ссылка токен не несёт и вернула бы 401.
 */
fun downloadBytes(bytes: ByteArray, fileName: String, mime: String) {
    val array = Uint8Array(bytes.size)
    bytes.forEachIndexed { index, byte -> array[index] = byte }
    val blob = Blob(arrayOf(array), BlobPropertyBag(type = mime))
    val url = URL.createObjectURL(blob)
    val link = document.createElement("a") as HTMLAnchorElement
    link.href = url
    link.download = fileName
    link.click()
    // Ссылку освобождаем сразу: она держит файл в памяти вкладки,
    // а вкладка кабинета живёт всю смену.
    URL.revokeObjectURL(url)
}
