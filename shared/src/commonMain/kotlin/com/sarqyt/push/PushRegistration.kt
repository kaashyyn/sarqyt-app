package com.sarqyt.push

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** FCM-токен этого устройства и платформа, для которой он выдан. */
data class PushToken(val value: String, val platform: String)

/** Что открыть по нажатию на пуш о новом боксе. */
data class OpenedPush(val listingId: Int?, val merchantId: String)

/**
 * Куда платформа кладёт push-токен, а модель его забирает.
 *
 * Объект, а не expect/actual: токен приходит из нативного кода (на iOS —
 * из `iOSApp.swift` через Firebase), и там, где его никто не кладёт,
 * здесь просто `null` — ни одной платформе не нужна своя заглушка.
 */
object PushRegistration {
    private val _token = MutableStateFlow<PushToken?>(null)
    val token: StateFlow<PushToken?> = _token.asStateFlow()

    private val _opened = MutableStateFlow<OpenedPush?>(null)

    /** Пуш, по которому человек открыл приложение и который ещё не показан. */
    val opened: StateFlow<OpenedPush?> = _opened.asStateFlow()

    /**
     * Нажатие на уведомление. Вызывается из Swift — в том числе до того,
     * как поднялся общий UI: значение ждёт, пока модель его заберёт.
     */
    fun opened(listingId: String, merchantId: String) {
        _opened.value = OpenedPush(listingId.toIntOrNull(), merchantId)
    }

    /** Модель показала то, что было в пуше. */
    fun consumeOpened() {
        _opened.value = null
    }

    /** Вызывается из Swift при выдаче и при каждой смене токена. */
    fun update(token: String, platform: String) {
        if (token.isBlank()) return
        _token.value = PushToken(token, platform)
    }
}
