@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.sarqyt.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.sarqyt.ui.AppConfig
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.submitForm
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Parameters
import io.ktor.http.encodeURLParameter
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import platform.AuthenticationServices.ASAuthorization
import platform.AuthenticationServices.ASAuthorizationAppleIDCredential
import platform.AuthenticationServices.ASAuthorizationAppleIDProvider
import platform.AuthenticationServices.ASAuthorizationController
import platform.AuthenticationServices.ASAuthorizationControllerDelegateProtocol
import platform.AuthenticationServices.ASAuthorizationControllerPresentationContextProvidingProtocol
import platform.AuthenticationServices.ASAuthorizationErrorCanceled
import platform.AuthenticationServices.ASAuthorizationScopeEmail
import platform.AuthenticationServices.ASAuthorizationScopeFullName
import platform.AuthenticationServices.ASPresentationAnchor
import platform.AuthenticationServices.ASWebAuthenticationPresentationContextProvidingProtocol
import platform.AuthenticationServices.ASWebAuthenticationSession
import platform.AuthenticationServices.ASWebAuthenticationSessionErrorCodeCanceledLogin
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.Foundation.NSError
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLComponents
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault
import platform.UIKit.UIApplication
import platform.UIKit.UIWindow
import platform.darwin.NSObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@Composable
actual fun rememberSocialSignIn(): SocialSignIn = remember { IosSocialSignIn }

private class SignInFailed(message: String) : Exception(message)

private fun failed() = SignInFailed("Не удалось войти. Попробуйте ещё раз или войдите по почте.")

private fun keyWindow(): UIWindow =
    @Suppress("DEPRECATION")
    UIApplication.sharedApplication.keyWindow ?: UIWindow()

private object IosSocialSignIn : SocialSignIn {
    override val appleAvailable = true
    override val googleAvailable get() = AppConfig.googleClientId.isNotBlank()

    /**
     * Делегаты AuthenticationServices держатся слабыми ссылками: без
     * сильной ссылки здесь объект собирался раньше ответа, и окно входа
     * закрывалось молча.
     */
    private var inFlight: Any? = null

    override suspend fun apple(): String? = suspendCancellableCoroutine { cont ->
        val request = ASAuthorizationAppleIDProvider().createRequest()
        request.requestedScopes = listOf(ASAuthorizationScopeEmail, ASAuthorizationScopeFullName)
        val controller = ASAuthorizationController(listOf(request))
        val delegate = AppleDelegate { result ->
            inFlight = null
            if (cont.isActive) result.fold(cont::resume, cont::resumeWithException)
        }
        controller.delegate = delegate
        controller.presentationContextProvider = delegate
        inFlight = controller to delegate
        controller.performRequests()
    }

    override suspend fun google(): String? {
        val clientId = AppConfig.googleClientId.takeIf { it.isNotBlank() } ?: throw failed()
        val scheme = "com.googleusercontent.apps." + clientId.removeSuffix(".apps.googleusercontent.com")
        val redirect = "$scheme:/oauth2redirect"
        val verifier = randomUrlSafe(32)
        val state = randomUrlSafe(16)
        val url = "https://accounts.google.com/o/oauth2/v2/auth" +
            "?client_id=${clientId.encodeURLParameter()}" +
            "&redirect_uri=${redirect.encodeURLParameter()}" +
            "&response_type=code" +
            "&scope=${"openid email profile".encodeURLParameter()}" +
            "&code_challenge=${sha256UrlSafe(verifier)}" +
            "&code_challenge_method=S256" +
            "&state=$state" +
            "&prompt=select_account"

        val callback = webAuth(url, scheme) ?: return null
        val items = NSURLComponents(callback, resolvingAgainstBaseURL = false).queryItems.orEmpty()
            .mapNotNull { it as? platform.Foundation.NSURLQueryItem }
            .associate { it.name to it.value }
        if (items["state"] != state) throw failed()
        val code = items["code"] ?: throw failed()

        // Обмен кода на токены — по PKCE, без секрета: у iOS-клиента его нет.
        val client = HttpClient()
        try {
            val response = client.submitForm(
                "https://oauth2.googleapis.com/token",
                Parameters.build {
                    append("code", code)
                    append("client_id", clientId)
                    append("redirect_uri", redirect)
                    append("grant_type", "authorization_code")
                    append("code_verifier", verifier)
                },
            ).bodyAsText()
            return Json.parseToJsonElement(response).jsonObject["id_token"]?.jsonPrimitive?.content
                ?: throw failed()
        } finally {
            client.close()
        }
    }

    private suspend fun webAuth(url: String, scheme: String): NSURL? = suspendCancellableCoroutine { cont ->
        val provider = WebAnchor()
        val session = ASWebAuthenticationSession(
            uRL = NSURL(string = url),
            callbackURLScheme = scheme,
        ) { callback: NSURL?, error: NSError? ->
            inFlight = null
            if (!cont.isActive) return@ASWebAuthenticationSession
            when {
                callback != null -> cont.resume(callback)
                error?.code == ASWebAuthenticationSessionErrorCodeCanceledLogin -> cont.resume(null)
                else -> cont.resumeWithException(failed())
            }
        }
        session.presentationContextProvider = provider
        session.prefersEphemeralWebBrowserSession = false
        inFlight = session to provider
        if (!session.start()) {
            inFlight = null
            cont.resumeWithException(failed())
        }
        cont.invokeOnCancellation { session.cancel() }
    }
}

private class AppleDelegate(
    private val done: (Result<String?>) -> Unit,
) : NSObject(),
    ASAuthorizationControllerDelegateProtocol,
    ASAuthorizationControllerPresentationContextProvidingProtocol {

    @ObjCSignatureOverride
    override fun authorizationController(controller: ASAuthorizationController, didCompleteWithAuthorization: ASAuthorization) {
        val credential = didCompleteWithAuthorization.credential as? ASAuthorizationAppleIDCredential
        val token = credential?.identityToken?.let { NSString.create(data = it, encoding = NSUTF8StringEncoding) as String? }
        done(if (token != null) Result.success(token) else Result.failure(failed()))
    }

    @ObjCSignatureOverride
    override fun authorizationController(controller: ASAuthorizationController, didCompleteWithError: NSError) {
        done(if (didCompleteWithError.code == ASAuthorizationErrorCanceled) Result.success(null) else Result.failure(failed()))
    }

    override fun presentationAnchorForAuthorizationController(controller: ASAuthorizationController): ASPresentationAnchor =
        keyWindow()
}

private class WebAnchor : NSObject(), ASWebAuthenticationPresentationContextProvidingProtocol {
    override fun presentationAnchorForWebAuthenticationSession(session: ASWebAuthenticationSession): ASPresentationAnchor =
        keyWindow()
}

@OptIn(ExperimentalEncodingApi::class)
private val urlSafe = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

@OptIn(ExperimentalEncodingApi::class)
private fun randomUrlSafe(size: Int): String {
    val bytes = ByteArray(size)
    val status = bytes.usePinned { SecRandomCopyBytes(kSecRandomDefault, size.convert(), it.addressOf(0)) }
    check(status == 0) { "SecRandomCopyBytes: $status" }
    return urlSafe.encode(bytes)
}

@OptIn(ExperimentalEncodingApi::class)
private fun sha256UrlSafe(text: String): String {
    val input = text.encodeToByteArray()
    val digest = UByteArray(CC_SHA256_DIGEST_LENGTH)
    input.usePinned { src ->
        digest.usePinned { dst -> CC_SHA256(src.addressOf(0), input.size.convert(), dst.addressOf(0)) }
    }
    return urlSafe.encode(digest.asByteArray())
}
