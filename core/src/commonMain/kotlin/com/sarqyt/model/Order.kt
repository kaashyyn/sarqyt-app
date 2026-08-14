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
)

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
