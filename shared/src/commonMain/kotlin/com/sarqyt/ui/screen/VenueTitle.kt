package com.sarqyt.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sarqyt.model.Venue
import com.sarqyt.ui.i18n.t

/**
 * Улицы филиалов: у сети с несколькими заведениями под одним названием к
 * имени добавляется улица из адреса, который партнёр указал при
 * регистрации, — «Luma coffee на Желтоксан». У единственного заведения с
 * таким названием улицы нет: адрес и так один.
 */
object VenueStreets {
    /** merchantId → улица; только для заведений, у которых есть тёзки. */
    var byMerchant by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    fun update(venues: List<Venue>) {
        byMerchant = branchStreets(venues)
    }
}

/** Название заведения для показа: с улицей, если у него есть тёзки. */
@Composable
@ReadOnlyComposable
fun venueTitle(merchantId: String, name: String): String {
    val street = VenueStreets.byMerchant[merchantId] ?: return name
    return t("$name на $street", "$name, $street", "$name, $street")
}

/** Улицы для заведений, чьё название встречается в списке больше одного раза. */
internal fun branchStreets(venues: List<Venue>): Map<String, String> =
    venues.groupBy { it.name.trim().lowercase() }
        .values
        .filter { it.size > 1 }
        .flatMap { group -> group.mapNotNull { venue -> streetOf(venue.address)?.let { venue.id to it } } }
        .toMap()

/**
 * Улица из адреса без номера дома, города и индекса.
 *
 * Адреса бывают короткими («Желтоксан 78/86») и полными, из геокодера
 * («Tuba, улица Рыскулбекова, Микрорайоны, …, Алматы, 050042, Казахстан»).
 * Сначала ищем часть со словом «улица», «проспект» и т. п., иначе берём
 * первую часть с буквами; слова-типы и номера убираем.
 */
internal fun streetOf(address: String): String? {
    val parts = address.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.isEmpty()) return null
    val part = parts.firstOrNull { p -> p.split(' ').any { it.lowercase().trimEnd('.') in StreetWords } }
        ?: parts.firstOrNull { p -> p.any(Char::isLetter) }
        ?: return null
    val street = part.split(' ')
        .filter { it.isNotBlank() && it.none(Char::isDigit) && it.lowercase().trimEnd('.') !in StreetWords }
        .joinToString(" ")
        .trim()
    return street.ifEmpty { null }
}

private val StreetWords = setOf(
    "улица", "ул", "проспект", "пр", "пр-т", "просп", "переулок", "пер", "бульвар", "б-р",
    "шоссе", "микрорайон", "мкр", "мкрн", "площадь", "пл", "к", "корпус", "дом", "д",
    "көшесі", "көше", "даңғылы", "даңғ", "street", "st", "avenue", "ave",
)
