package com.sarqyt.model

import kotlinx.serialization.Serializable

/**
 * Что именно заведение выставило.
 *
 * Сюрприз-бокс — исходный сценарий: состав неизвестен, покупатель берёт
 * остаток смены. Позиция — конкретное блюдо с названием, и продаётся оно
 * иначе: человек знает, за чем идёт, и берёт даже когда бокс бы не взял.
 * Тип нужен и витрине (карточка выглядит по-разному), и заведению —
 * пекарня выставляет и то, и другое одним вечером.
 */
@Serializable
enum class ListingKind(val displayName: String) {
    SURPRISE_BOX("Сюрприз-бокс"),
    ITEM("Конкретная позиция");

    companion object {
        fun fromId(raw: String?): ListingKind =
            entries.find { it.name.equals(raw, ignoreCase = true) } ?: SURPRISE_BOX
    }
}

/**
 * Товар, выставленный заведением: сюрприз-бокс или конкретная позиция.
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
    val kind: ListingKind = ListingKind.SURPRISE_BOX,
    /**
     * Название позиции — «Пицца Маргарита», «Круассан с миндалём».
     * У сюрприз-бокса пустое: его название заранее не существует.
     */
    val title: String = "",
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
    val rating: Float = 4.8f,
    /**
     * Сервисный сбор Sarqyt App, ₸. Покупатель платит цену бокса плюс его.
     * Приходит вместе с боксом, чтобы корзина показывала ровно ту сумму,
     * которую спишет сервер, а не догадывалась о тарифе.
     */
    val serviceFee: Int = 0
) {
    val soldOut: Boolean get() = bagsLeft <= 0

    /**
     * Заголовок карточки. У позиции это её название, у бокса — заведение:
     * «Круассан с миндалём» человек ищет глазами, «Сюрприз-бокс» — нет.
     */
    val headline: String get() = title.ifBlank { name }

    /** Сколько заплатит покупатель за один бокс. */
    val totalPrice: Int get() = price + serviceFee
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
