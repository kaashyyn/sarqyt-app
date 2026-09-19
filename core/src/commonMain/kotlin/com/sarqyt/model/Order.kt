package com.sarqyt.model

import kotlinx.serialization.Serializable

@Serializable
data class Order(
    val id: String,
    val listing: Listing,
    val date: String,
    val status: OrderStatus = OrderStatus.ACTIVE,
    /**
     * Четырёхзначный код выдачи. Он же зашит в QR у покупателя; заведение
     * вводит его в кабинете, чтобы закрыть заказ. Пустая строка — заказ
     * из старой локальной сессии, созданной до появления бэкенда.
     */
    val pickupCode: String = "",
    val pricePaid: Int = listing.price,
    val savedMoney: Int = listing.oldPrice - listing.price,
    val savedCo2Kg: Float = 2.5f
) {
    /**
     * Можно ли ещё отменить заказ с возвратом денег в момент [nowEpochSeconds].
     *
     * Отменяет поддержка, а не сам покупатель (оферта, п. 4), но срок один
     * для всех: не позже чем за [ORDER_CANCEL_CUTOFF_SECONDS] до конца окна
     * выдачи. В последний час заведение уже собрало бокс, продать его заново
     * некому, и возврат означал бы списанную еду за его счёт. Исключения —
     * вина заведения или недостатки товара — решает человек в поддержке.
     */
    fun cancellableAt(nowEpochSeconds: Long): Boolean =
        status == OrderStatus.ACTIVE &&
            // Срок неизвестен — заказ из старой сохранённой сессии, до поля
            // expiresAt. Кнопку не прячем: сервер знает окно и откажет сам,
            // а надпись «меньше часа» здесь была бы неправдой.
            (listing.expiresAt <= 0 || nowEpochSeconds < listing.expiresAt - ORDER_CANCEL_CUTOFF_SECONDS)
}

/** За сколько до конца окна выдачи покупатель теряет право отменить заказ сам. */
const val ORDER_CANCEL_CUTOFF_SECONDS: Long = 60 * 60

@Serializable
enum class OrderStatus(val label: String) {
    ACTIVE("Активен"),
    PICKED_UP("Получен"),
    CANCELLED("Отменён"),

    /**
     * Оплачен, но не забран до конца окна. Для заведения это выручка
     * наравне с выданным — еда была собрана и всё равно списана,
     * поэтому деньги покупателю не возвращаются.
     */
    NO_SHOW("Не забрали");

    /** Учитывается ли заказ в накопленной экономии пользователя. */
    val countsTowardsSavings: Boolean get() = this == ACTIVE || this == PICKED_UP
}
