package com.sarqyt.platform

import androidx.compose.runtime.Composable

/**
 * Системный вход через Apple и Google.
 *
 * Обе функции возвращают ID-токен провайдера — его проверяет сервер
 * (`POST /auth/social`). null — человек сам закрыл окно провайдера:
 * это не ошибка, и экран ничего не показывает. Остальные сбои —
 * исключением с текстом для человека.
 */
interface SocialSignIn {
    val appleAvailable: Boolean
    val googleAvailable: Boolean
    suspend fun apple(): String?
    suspend fun google(): String?
}

@Composable
expect fun rememberSocialSignIn(): SocialSignIn
