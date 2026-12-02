package com.sarqyt.platform

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.sarqyt.ui.AppConfig

@Composable
actual fun rememberSocialSignIn(): SocialSignIn {
    // Нужен именно контекст активности: системная шторка выбора аккаунта
    // открывается поверх неё.
    val context = LocalContext.current
    return remember(context) { AndroidSocialSignIn(context) }
}

private class AndroidSocialSignIn(private val context: Context) : SocialSignIn {
    /**
     * Apple на Android требует веб-входа через отдельный Services ID —
     * пока не подключали. Правило App Store 4.8 Android не касается.
     */
    override val appleAvailable = false
    override val googleAvailable get() = AppConfig.googleClientId.isNotBlank()

    override suspend fun apple(): String? = null

    override suspend fun google(): String? {
        val option = GetSignInWithGoogleOption.Builder(AppConfig.googleClientId).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        return try {
            val credential = CredentialManager.create(context).getCredential(context, request).credential
            if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                GoogleIdTokenCredential.createFrom(credential.data).idToken
            } else {
                throw IllegalStateException("Не удалось войти через Google. Попробуйте войти по почте.")
            }
        } catch (_: GetCredentialCancellationException) {
            null
        } catch (e: GetCredentialException) {
            throw IllegalStateException("Не удалось войти через Google. Попробуйте войти по почте.", e)
        }
    }
}
