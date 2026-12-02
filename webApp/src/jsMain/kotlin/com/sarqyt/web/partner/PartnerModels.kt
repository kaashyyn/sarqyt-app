package com.sarqyt.web.partner

import com.sarqyt.model.Listing
import com.sarqyt.web.i18n.L
import com.sarqyt.web.i18n.Lang
import com.sarqyt.web.i18n.t
import kotlin.js.Date

// ─────────────────────────────────────────────────────────────
// Хелперы дат и текста для кабинета. Сами модели живут в :core
// и общие с сервером и приложением.
// ─────────────────────────────────────────────────────────────

fun Date.isoDate(): String {
    val m = (getMonth() + 1).toString().padStart(2, '0')
    val d = getDate().toString().padStart(2, '0')
    return "${getFullYear()}-$m-$d"
}

fun todayIso(): String = Date().isoDate()

fun tomorrowIso(): String = Date(Date().getTime() + 24 * 60 * 60 * 1000).isoDate()

/** «2026-08-01» → «сегодня» / «завтра» / «1 августа» на языке интерфейса. */
fun humanDate(iso: String): String = when (iso) {
    todayIso() -> t("сегодня", "бүгін", "today")
    tomorrowIso() -> t("завтра", "ертең", "tomorrow")
    else -> {
        val d = Date("${iso}T12:00:00")
        val months = when (L.current) {
            Lang.RU -> listOf(
                "января", "февраля", "марта", "апреля", "мая", "июня",
                "июля", "августа", "сентября", "октября", "ноября", "декабря",
            )
            Lang.KZ -> listOf(
                "қаңтар", "ақпан", "наурыз", "сәуір", "мамыр", "маусым",
                "шілде", "тамыз", "қыркүйек", "қазан", "қараша", "желтоқсан",
            )
            Lang.EN -> listOf(
                "January", "February", "March", "April", "May", "June",
                "July", "August", "September", "October", "November", "December",
            )
        }
        if (L.current == Lang.EN) {
            "${months[d.getMonth()]} ${d.getDate()}"
        } else {
            "${d.getDate()} ${months[d.getMonth()]}"
        }
    }
}

/**
 * Окно выдачи сервер отдаёт готовой строкой: «20:00 – 21:00» для сегодня
 * и «Завтра, 20:00 – 21:00» для остальных дней.
 */
fun isToday(listing: Listing): Boolean {
    // Публикация с утренним окном живёт через ночь: ночью строка уже
    // «Завтра, 08:00 – 10:00», но это сегодняшняя публикация и её заказы.
    val now = (kotlin.js.Date.now() / 1000).toLong()
    if (listing.pauseFrom > 0 && now >= listing.pauseFrom && now < listing.expiresAt) return true
    return !listing.pickupTime.contains(",")
}

/** Русское склонение для счётчиков кабинета. */
fun plural(n: Int, one: String, few: String, many: String): String {
    val m10 = n % 10
    val m100 = n % 100
    return when {
        m10 == 1 && m100 != 11 -> one
        m10 in 2..4 && (m100 < 10 || m100 >= 20) -> few
        else -> many
    }
}
