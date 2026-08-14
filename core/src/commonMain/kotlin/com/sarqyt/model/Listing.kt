package com.sarqyt.model

import kotlinx.serialization.Serializable

/**
 * Пакет («сюрприз-бокс»), выставленный заведением.
 *
 * Имена полей — контракт с бэкендом: сервер отдаёт ровно их
 * (см. BACKEND_TZ.md §6), поэтому переименование поля здесь ломает API.
 */
@Serializable
data class Listing(
    val id: Int,
    val merchantId: String = "",
    val name: String,
    val category: Category,
    /** Идентификатор города из [City.ALL] — по нему фильтруется витрина. */
    val city: String = City.DEFAULT.id,
    val lat: Double,
    val lng: Double,
    val bagsLeft: Int,
    val bagsTotal: Int = bagsLeft,
    val price: Int,
    val oldPrice: Int,
    val pickupTime: String,
    val address: String,
    val description: String,
    val imageUrl: String,
    val rating: Float = 4.8f
) {
    val soldOut: Boolean get() = bagsLeft <= 0
    val discountPercent: Int get() =
        if (oldPrice <= 0) 0 else ((1.0 - price.toDouble() / oldPrice) * 100).toInt()
}

/**
 * Категории заведений. Единый список для приложения, сайта и бэкенда —
 * раньше в приложении их было четыре, а на сайте четырнадцать, и они расходились.
 */
@Serializable
enum class Category(val displayName: String) {
    ALL("Все"),
    BAKERY("Выпечка"),
    CAFE("Кафе и еда"),
    FASTFOOD("Фастфуд"),
    SUSHI("Суши"),
    COFFEE("Кофейни"),
    GROCERY("Продукты"),
    DESSERT("Десерты"),
    NATIONAL("Ұлттық ас"),
    PIZZA("Пицца"),
    HEALTHY("ЗОЖ и салаты"),
    DRINKS("Напитки"),
    VEGAN("Веган"),
    MARKET("Sarqyt App Market");

    companion object {
        /** Категории для фильтров — без псевдо-категории ALL. */
        val REAL: List<Category> get() = entries.filter { it != ALL }

        fun fromId(raw: String?): Category =
            entries.find { it.name.equals(raw, ignoreCase = true) } ?: ALL
    }
}
