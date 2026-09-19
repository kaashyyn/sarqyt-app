package com.sarqyt.model

import kotlinx.serialization.Serializable
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Заведение, с которым договорились, но боксов у него ещё нет.
 *
 * Витрина в новом городе или районе пуста не потому, что там нечего
 * спасать, а потому, что подключение занимает недели. Показать, кто
 * уже на подходе, честнее пустого экрана: человек видит знакомые
 * вывески и понимает, ради чего оставить приложение на телефоне.
 *
 * Список живёт в базе и правится в админке. Раньше он был зашит в код,
 * и это оказалось ошибкой: договорённость отменилась — и убрать вывеску
 * можно было только релизом в App Store, то есть неделей ожидания.
 * Обещание меняется чаще, чем выходит приложение, поэтому им управляет
 * тот, кто договаривается, а не тот, кто собирает билд.
 */
@Serializable
data class ComingSoonVenue(
    val id: String,
    val name: String,
    /** Идентификатор города из [City.ALL]. */
    val city: String,
    val address: String,
    val lat: Double,
    val lng: Double,
    val category: Category = Category.COFFEE,
    /** Ключ логотипа в ресурсах приложения; null — рисуем монограмму. */
    val logo: String? = null,
) {
    companion object {
        /**
         * Логотип Flask лежит в ресурсах приложения ещё с той поры,
         * когда список был зашит в код. Ключ оставлен, чтобы строку
         * с ним можно было завести из админки и получить картинку,
         * а не монограмму.
         */
        const val FLASK_LOGO: String = "flask_coffee_logo"

        /**
         * Точки города, которых ещё нет в каталоге.
         *
         * Заведение подключается само — через заявку в кабинете, — и день,
         * когда его одобрят, заранее неизвестен. Если сверять список руками,
         * заведение окажется в приложении дважды: настоящей карточкой
         * в «Заведениях» и обещанием «скоро» под ней. Поэтому обещание
         * снимается само, как только рядом появляется живое заведение.
         *
         * @param promised строки из админки — обещания по всем городам
         * @param published заведения из каталога — то, что вернул сервер
         */
        fun visible(
            city: String,
            promised: List<ComingSoonVenue>,
            published: List<Venue> = emptyList(),
        ): List<ComingSoonVenue> {
            val here = published.filter { it.city == city }
            return promised.filter { soon ->
                soon.city == city && here.none { it.matches(soon) }
            }
        }

        /**
         * Это ли заведение. Совпадением считаем 200 м: адрес в заявке
         * менеджер ставит по карте вручную, и точка редко ложится в ту же
         * координату, но в соседний дом не уедет.
         *
         * Названию отдельно доверять нельзя: у сети бывает несколько точек
         * в городе, и подключение одной не отменяет ожидания соседней. Но
         * одна и та же вывеска в километре — это почти наверняка тот же адрес,
         * записанный по-другому, поэтому имя работает как более широкий,
         * а не более узкий признак.
         */
        private fun Venue.matches(soon: ComingSoonVenue): Boolean {
            val km = haversineKm(lat, lng, soon.lat, soon.lng)
            return km <= 0.2 || (km <= 1.0 && name.normalized() == soon.name.normalized())
        }

        private fun String.normalized(): String =
            lowercase().filter { it.isLetterOrDigit() }

        private fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
            val r = 6371.0
            val dLat = (lat2 - lat1).toRadians()
            val dLng = (lng2 - lng1).toRadians()
            val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(lat1.toRadians()) * cos(lat2.toRadians()) * sin(dLng / 2) * sin(dLng / 2)
            return 2 * r * asin(min(1.0, sqrt(a)))
        }

        private fun Double.toRadians(): Double = this * kotlin.math.PI / 180.0
    }
}
