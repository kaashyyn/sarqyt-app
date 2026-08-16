package com.sarqyt.web.i18n

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sarqyt.api.ErrorCode
import com.sarqyt.model.Category
import com.sarqyt.model.City
import com.sarqyt.model.OrderStatus
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import org.w3c.dom.get
import org.w3c.dom.set

/**
 * Язык интерфейса.
 *
 * Три языка, между которыми переключает кнопка в шапке. Раньше она
 * переключала только собственную надпись: `lang` нигде больше не
 * использовался, переводов в проекте не было вовсе.
 *
 * Код страницы — по-настоящему языковой (`kk` у казахского), он уезжает
 * в атрибут `lang` у <html>: по нему браузер выбирает переносы и словарь,
 * а поисковики понимают, на каком языке страница.
 */
/**
 * [autonym] — название языка на нём самом, а не на текущем языке
 * интерфейса. В списке выбора это единственный правильный вариант:
 * человек, который не читает по-русски, ищет глазами «Қазақша», а не
 * «казахский» — слово, которого он может и не знать.
 */
enum class Lang(val code: String, val label: String, val autonym: String) {
    RU("ru", "RU", "Русский"),
    KZ("kk", "KZ", "Қазақша"),
    EN("en", "EN", "English"),
}

private const val K_LANG = "sq.lang"

object L {

    var current by mutableStateOf(restore())
        private set

    fun set(lang: Lang) {
        current = lang
        localStorage[K_LANG] = lang.name
        apply()
    }

    /** Кнопка в шапке перебирает языки по кругу. */
    fun next() = set(Lang.entries[(current.ordinal + 1) % Lang.entries.size])

    fun apply() {
        document.documentElement?.setAttribute("lang", current.code)
    }

    /**
     * Выбранный язык, а если его ещё не выбирали — язык браузера.
     * Казахская локаль приходит и как `kk`, и как `kz`, английская —
     * с любым регионом, поэтому смотрим на начало строки.
     */
    private fun restore(): Lang {
        localStorage[K_LANG]?.let { saved ->
            Lang.entries.find { it.name == saved }?.let { return it }
        }
        val browser = window.navigator.language.lowercase()
        return when {
            browser.startsWith("kk") || browser.startsWith("kz") -> Lang.KZ
            browser.startsWith("en") -> Lang.EN
            else -> Lang.RU
        }
    }
}

/**
 * Строка на текущем языке.
 *
 * Тексты лежат прямо в месте использования, а не в отдельном файле
 * с ключами: ключи расходятся с текстом на второй неделе, а забытый
 * перевод в таком виде виден сразу — его негде не заметить.
 */
fun t(ru: String, kz: String, en: String): String = when (L.current) {
    Lang.RU -> ru
    Lang.KZ -> kz
    Lang.EN -> en
}

/**
 * Число со словом.
 *
 * У русского три формы, у английского две, у казахского после числа
 * существительное вообще не меняется — «3 бокс», и это правильно.
 */
fun count(
    n: Int,
    ruOne: String,
    ruFew: String,
    ruMany: String,
    kz: String,
    enOne: String,
    enMany: String,
): String = when (L.current) {
    Lang.RU -> "$n ${ruPlural(n, ruOne, ruFew, ruMany)}"
    Lang.KZ -> "$n $kz"
    Lang.EN -> "$n ${if (n == 1) enOne else enMany}"
}

/** Только слово, без числа — когда число уже стоит рядом крупно. */
fun word(
    n: Int,
    ruOne: String,
    ruFew: String,
    ruMany: String,
    kz: String,
    enOne: String,
    enMany: String,
): String = when (L.current) {
    Lang.RU -> ruPlural(n, ruOne, ruFew, ruMany)
    Lang.KZ -> kz
    Lang.EN -> if (n == 1) enOne else enMany
}

private fun ruPlural(n: Int, one: String, few: String, many: String): String {
    val m10 = n % 10
    val m100 = n % 100
    return when {
        m10 == 1 && m100 != 11 -> one
        m10 in 2..4 && (m100 < 10 || m100 >= 20) -> few
        else -> many
    }
}

// ── Названия из моделей ──────────────────────────────────────
//
// Модели общие с сервером и мобильным приложением, поэтому переводы
// живут здесь, а не в `core`: серверу они не нужны, а тащить в общий
// модуль три языка ради веба значит навязать их всем.

fun Category.title(): String = when (this) {
    Category.ALL -> t("Все", "Барлығы", "All")
    Category.BAKERY -> t("Выпечка", "Наубайхана", "Bakery")
    Category.CAFE -> t("Кафе и еда", "Кафе және тамақ", "Cafés & food")
    Category.FASTFOOD -> t("Фастфуд", "Фастфуд", "Fast food")
    Category.SUSHI -> t("Суши", "Суши", "Sushi")
    Category.COFFEE -> t("Кофейни", "Кофеханалар", "Coffee")
    Category.GROCERY -> t("Продукты", "Азық-түлік", "Groceries")
    Category.DESSERT -> t("Десерты", "Десерттер", "Desserts")
    Category.NATIONAL -> t("Ұлттық ас", "Ұлттық ас", "Kazakh cuisine")
    Category.PIZZA -> t("Пицца", "Пицца", "Pizza")
    Category.HEALTHY -> t("ЗОЖ и салаты", "Сау тамақ", "Healthy & salads")
    Category.DRINKS -> t("Напитки", "Сусындар", "Drinks")
    Category.VEGAN -> t("Веган", "Веган", "Vegan")
    Category.MARKET -> t("Sarqyt App Market", "Sarqyt App Market", "Sarqyt App Market")
}

fun OrderStatus.title(): String = when (this) {
    OrderStatus.ACTIVE -> t("Активен", "Белсенді", "Active")
    OrderStatus.PICKED_UP -> t("Получен", "Алынды", "Picked up")
    OrderStatus.CANCELLED -> t("Отменён", "Бас тартылды", "Cancelled")
    OrderStatus.NO_SHOW -> t("Не забрали", "Алынбады", "Not collected")
}

// ── Ошибки сервера ───────────────────────────────────────────

/**
 * Сообщение об ошибке на языке интерфейса.
 *
 * Сервер отвечает по-русски: он один на приложение, сайт и админку и
 * не знает, кто и на каком языке смотрит. Клиент знает, поэтому текст
 * выбирается здесь по коду ошибки, а серверная фраза остаётся запасной —
 * на случай кода, которого этот билд ещё не знает.
 */
fun apiErrorText(code: String, serverMessage: String): String = when (code) {
    ErrorCode.INVALID_CODE -> t(
        "Неверный код",
        "Код қате",
        "Wrong code",
    )
    ErrorCode.CODE_EXPIRED -> t(
        "Код устарел — запросите новый",
        "Кодтың мерзімі өтті — жаңасын сұраңыз",
        "The code has expired — request a new one",
    )
    ErrorCode.TOO_MANY_REQUESTS -> t(
        "Слишком много попыток. Подождите немного.",
        "Тым көп әрекет. Сәл күте тұрыңыз.",
        "Too many attempts. Please wait a moment.",
    )
    ErrorCode.UNAUTHORIZED -> t(
        "Нужно войти заново",
        "Қайта кіру керек",
        "Please sign in again",
    )
    ErrorCode.FORBIDDEN -> t(
        "Доступ закрыт",
        "Қолжетімсіз",
        "Access denied",
    )
    ErrorCode.LISTING_NOT_FOUND -> t(
        "Предложение больше недоступно",
        "Ұсыныс қолжетімсіз",
        "This offer is no longer available",
    )
    ErrorCode.SOLD_OUT -> t(
        "Боксы разобрали",
        "Бокстар бітті",
        "Sold out",
    )
    ErrorCode.PICKUP_WINDOW_PASSED -> t(
        "Время выдачи уже прошло",
        "Алу уақыты өтіп кетті",
        "The pickup window has passed",
    )
    ErrorCode.ORDER_NOT_FOUND -> t(
        "Заказ не найден",
        "Тапсырыс табылмады",
        "Order not found",
    )
    ErrorCode.ORDER_ALREADY_CLOSED -> t(
        "Заказ уже закрыт",
        "Тапсырыс жабылған",
        "The order is already closed",
    )
    ErrorCode.PAYMENT_FAILED -> t(
        "Оплата не прошла",
        "Төлем өтпеді",
        "Payment failed",
    )
    ErrorCode.VALIDATION -> t(
        "Проверьте введённые данные",
        "Енгізілген деректерді тексеріңіз",
        "Check the details you entered",
    )
    ErrorCode.DELIVERY_FAILED -> t(
        "Не удалось отправить код. Попробуйте ещё раз через минуту.",
        "Кодты жіберу мүмкін болмады. Бір минуттан кейін қайталап көріңіз.",
        "Could not send the code. Try again in a minute.",
    )
    ErrorCode.INTERNAL -> t(
        "Что-то пошло не так на сервере",
        "Серверде бірдеңе дұрыс болмады",
        "Something went wrong on the server",
    )
    else -> serverMessage
}

fun cityTitle(id: String): String = when (id) {
    "almaty" -> t("Алматы", "Алматы", "Almaty")
    "astana" -> t("Астана", "Астана", "Astana")
    "shymkent" -> t("Шымкент", "Шымкент", "Shymkent")
    "karaganda" -> t("Қарағанды", "Қарағанды", "Karaganda")
    else -> City.ALL.find { it.id == id }?.name ?: id
}

fun citySubtitle(id: String): String = when (id) {
    "almaty" -> t("Южная столица", "Оңтүстік астана", "Southern capital")
    "astana" -> t("Столица", "Астана", "Capital")
    "shymkent" -> t("Южный хаб", "Оңтүстік хаб", "Southern hub")
    "karaganda" -> t("Промышленный центр", "Өнеркәсіп орталығы", "Industrial hub")
    else -> ""
}
