package com.sarqyt.model

import kotlinx.serialization.Serializable

@Serializable
data class UserProfile(
    val firstName: String = "",
    val lastName: String = "",
    /** Ключ входа: код приходит сюда. */
    val email: String = "",
    /**
     * Телефон для связи. Кодом не подтверждается — заведение звонит по нему,
     * если с заказом что-то не так, а выдачу опознаёт код и QR.
     */
    val phone: String = "",
    val gender: Gender? = null,
    val age: Int? = null
) {
    val displayName: String
        get() = listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ")
            .ifBlank { "Гость" }
}

@Serializable
enum class Gender(val displayName: String) {
    MALE("Мужской"),
    FEMALE("Женский"),
    OTHER("Другое"),
    UNSPECIFIED("Не указан")
}
