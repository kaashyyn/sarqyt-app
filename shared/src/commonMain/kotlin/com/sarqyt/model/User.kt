package com.sarqyt.model

import kotlinx.serialization.Serializable

@Serializable
data class UserProfile(
    val firstName: String = "",
    val lastName: String = "",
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
