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
     * Сколько отзывов сложилось в [rating].
     *
     * Ноль значит, что оценку ещё никто не ставил и число рядом со
     * звездой — начальное. Витрина по этому полю отличает «4.8 у сорока
     * человек» от «4.8, потому что так завели карточку»: без него оценка
     * нового заведения выглядит заслуженной, а это неправда.
     */
    val reviewCount: Int = 0,
    /**
     * Сервисный сбор Sarqyt App, ₸. Покупатель платит цену бокса плюс его.
     * Приходит вместе с боксом, чтобы корзина показывала ровно ту сумму,
     * которую спишет сервер, а не догадывалась о тарифе.
     */
    val serviceFee: Int = 0,
    /**
     * Когда закрывается окно выдачи — секунды эпохи UTC.
     *
     * Срок службы карточки. Витрину сервер фильтрует сам, но список,
     * однажды загруженный, живёт в приложении и во вкладке сколько угодно:
     * телефон пролежал ночь в кармане, вкладка осталась открытой со вчера —
     * и человек видит боксы, которые заведение выдавало вчера в девять.
     * По этому полю клиент выбрасывает просроченное сам, не дожидаясь сети.
     *
     * Ноль — сервер срока не прислал (старая версия): тогда карточка живёт
     * до следующего ответа каталога, как раньше.
     */
    val expiresAt: Long = 0,
    /**
     * Когда начинается выдача — секунды эпохи UTC.
     *
     * По нему заказ отличает «ждёт вас с 20:00» от «можно забирать» и
     * ставит напоминание на открытие окна. Ноль — сервер старый, и
     * приложение считает окно уже открытым, как было до этого поля.
     */
    val startsAt: Long = 0,
    /**
     * Перерыв на ночь внутри окна выдачи — секунды эпохи UTC.
     *
     * Заведение выдаёт вечером (18:00–20:00) и ещё утром следующего дня
     * (08:00–10:00). Окно хранится одним куском от [startsAt] до
     * [expiresAt], чтобы срок заказа, «не забрали» и снятие с витрины
     * считались по утреннему концу, а [pauseFrom]..[pauseTo] — время,
     * когда заведение закрыто. Ноль — перерыва нет.
     */
    val pauseFrom: Long = 0,
    val pauseTo: Long = 0,
    /**
     * Продавец: наименование и БИН/ИИН заведения из его реквизитов.
     *
     * Продаёт бокс заведение, а не Sarqyt App, и покупатель до оплаты
     * должен знать, с кем заключает договор (закон о защите прав
     * потребителей). Пусто — реквизиты ещё не заполнены или сервер старый.
     */
    val sellerName: String = "",
    val sellerBin: String = "",
    /**
     * Сколько боксов сейчас занято неоплаченными платежами.
     *
     * Бокс снимается с витрины при нажатии «Оплатить», и до оплаты или
     * отмены он входит в разницу bagsTotal − bagsLeft вместе с проданными.
     * Кабинет по этому полю показывает «в резерве» отдельно от «продано»:
     * иначе брошенная оплата выглядит как пропавший бокс. Заполняется
     * только в списках заведения; на витрине всегда ноль.
     */
    val bagsReserved: Int = 0,
) {
    /** Оплаченные боксы — без тех, что только ждут оплаты. */
    val bagsSold: Int get() = (bagsTotal - bagsLeft - bagsReserved).coerceAtLeast(0)
    val soldOut: Boolean get() = bagsLeft <= 0
    val isNewPartner: Boolean get() = reviewCount == 0
    val isPopular: Boolean get() = reviewCount >= 10
    val isRunningLow: Boolean get() = bagsLeft in 1..2

    /**
     * Окно выдачи закрылось к моменту [nowEpochSeconds].
     *
     * Время передаётся снаружи: в общем коде часов нет, а у клиентов они
     * свои — Android, iOS и браузер берут их каждый по-своему.
     */
    fun isExpiredAt(nowEpochSeconds: Long): Boolean = expiresAt in 1..nowEpochSeconds

    /** Идёт ли сейчас ночной перерыв между вечерним и утренним окном. */
    fun isPausedAt(nowEpochSeconds: Long): Boolean =
        pauseFrom > 0 && pauseTo > pauseFrom && nowEpochSeconds in pauseFrom until pauseTo

    /**
     * Когда снова можно будет забрать: начало окна или конец ночного
     * перерыва. Ноль — забирать можно уже сейчас.
     */
    fun nextOpenAt(nowEpochSeconds: Long): Long = when {
        startsAt > 0 && nowEpochSeconds < startsAt -> startsAt
        isPausedAt(nowEpochSeconds) -> pauseTo
        else -> 0
    }

    /**
     * Заголовок карточки. У позиции это её название, у бокса — заведение:
     * «Круассан с миндалём» человек ищет глазами, «Сюрприз-бокс» — нет.
     */
    val headline: String get() = title.ifBlank { name }

    /**
     * Чем заведение опознаётся в избранном.
     *
     * Не идентификатор бокса: боксы живут один вечер, и «избранное»,
     * привязанное к ним, назавтра пустело бы само. Название — запасной
     * вариант для старых записей без `merchantId`.
     */
    val venueKey: String get() = merchantId.ifBlank { name }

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
