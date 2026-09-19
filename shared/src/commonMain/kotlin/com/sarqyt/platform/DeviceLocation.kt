package com.sarqyt.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Адрес последней точки — «Аль-Фараби, 25а» для шапки витрины.
 *
 * Заполняет платформа после обратного геокодирования (на iOS — CLGeocoder).
 * Где платформа этого не делает, адреса нет, и шапка показывает город.
 */
object DeviceLocation {
    private val _address = MutableStateFlow<String?>(null)
    val address: StateFlow<String?> = _address.asStateFlow()

    fun updateAddress(value: String?) {
        _address.value = value?.trim()?.takeIf { it.isNotEmpty() }
    }
}
