package com.sarqyt.ui.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import com.sarqyt.model.Category
import com.sarqyt.model.Gender
import com.sarqyt.model.Listing
import com.sarqyt.model.OrderStatus
import com.sarqyt.viewmodel.ThemeMode

/**
 * Язык интерфейса.
 *
 * Три языка, те же, что на сайте: казахский нужен по закону о языках
 * и по делу — в Шымкенте и Таразе им пользуются охотнее, чем русским;
 * английский нужен приезжим, которых в Алматы много круглый год.
 *
 * `code` совпадает с кодом языка на сайте, чтобы одна и та же настройка
 * читалась одинаково в приложении и в вебе.
 */
enum class Lang(val code: String, val title: String) {
    RU("ru", "Русский"),
    KZ("kk", "Қазақша"),
    EN("en", "English")
}

/**
 * Текущий язык. Меняется в профиле и переживает перезапуск.
 *
 * `staticCompositionLocalOf`, а не `compositionLocalOf`: язык меняется
 * раз в жизни приложения, и перерисовывать всё дерево целиком в этот
 * момент дешевле, чем следить за подпиской на каждой строке.
 */
val LocalLang = staticCompositionLocalOf { Lang.RU }

/**
 * Строка на языке интерфейса.
 *
 * Три аргумента подряд, а не ключ в файле ресурсов: перевод стоит там же,
 * где текст, и его видно при чтении экрана. Ровно так же сделано на сайте
 * (`webApp/.../i18n`), и переводы между приложением и вебом можно сверять
 * глазами, не собирая их из двух разных мест.
 *
 * Отсутствующий перевод не притворяется переводом: пустая строка
 * заменяется русской, чтобы экран не оказался пустым.
 */
@Composable
@ReadOnlyComposable
fun t(ru: String, kz: String, en: String): String = when (LocalLang.current) {
    Lang.RU -> ru
    Lang.KZ -> kz.ifBlank { ru }
    Lang.EN -> en.ifBlank { ru }
}

/**
 * То же вне composable — для ViewModel и форматтеров, где `@Composable`
 * недоступен, а язык всё равно нужен.
 */
fun t(lang: Lang, ru: String, kz: String, en: String): String = when (lang) {
    Lang.RU -> ru
    Lang.KZ -> kz.ifBlank { ru }
    Lang.EN -> en.ifBlank { ru }
}

/**
 * Названия категорий и статусов.
 *
 * В моделях (`core`) у них есть `displayName` по-русски — он остаётся
 * для сервера, логов и админки. Здесь то же самое для человека, и
 * переводы дословно совпадают с сайтом: одна категория не должна
 * называться в приложении иначе, чем на sarqytapp.com.
 */
@Composable
@ReadOnlyComposable
fun Category.title(): String = title(LocalLang.current)

/**
 * То же вне composable: поиск сверяет запрос с названием категории на
 * языке интерфейса («bakery» должно находить выпечку при English), а
 * фильтрация живёт в модели, где `@Composable` недоступен.
 */
fun Category.title(lang: Lang): String = when (this) {
    Category.ALL -> t(lang, "Все", "Барлығы", "All")
    Category.BAKERY -> t(lang, "Выпечка", "Наубайхана", "Bakery")
    Category.CAFE -> t(lang, "Кафе и еда", "Кафе және тамақ", "Cafés & food")
    Category.FASTFOOD -> t(lang, "Фастфуд", "Фастфуд", "Fast food")
    Category.SUSHI -> t(lang, "Суши", "Суши", "Sushi")
    Category.COFFEE -> t(lang, "Кофейни", "Кофеханалар", "Coffee")
    Category.GROCERY -> t(lang, "Продукты", "Азық-түлік", "Groceries")
    Category.DESSERT -> t(lang, "Десерты", "Десерттер", "Desserts")
    Category.NATIONAL -> t(lang, "Ұлттық ас", "Ұлттық ас", "Kazakh cuisine")
    Category.PIZZA -> t(lang, "Пицца", "Пицца", "Pizza")
    Category.HEALTHY -> t(lang, "ЗОЖ и салаты", "Сау тамақ", "Healthy & salads")
    Category.DRINKS -> t(lang, "Напитки", "Сусындар", "Drinks")
    Category.VEGAN -> t(lang, "Веган", "Веган", "Vegan")
    Category.MARKET -> t(lang, "Sarqyt App Market", "Sarqyt App Market", "Sarqyt App Market")
}

/**
 * Название бокса для списков — то, за чем человек идёт.
 *
 * У конкретной позиции это её название; у сюрприз-бокса своего названия
 * не существует, и вместо него стоит слово «Сюрприз-бокс» на языке
 * интерфейса. Раньше в этом месте подставлялось название заведения
 * (`Listing.headline`), и витрина отвечала на «кто продаёт» вместо
 * «что продают» — при том, что заведение и так написано строкой ниже.
 *
 * Не в модели (`core`), а здесь: подстановка зависит от языка интерфейса,
 * а он живёт в приложении, не в контракте с сервером.
 */
@Composable
@ReadOnlyComposable
fun Listing.boxTitle(): String =
    title.ifBlank { t("Сюрприз-бокс", "Сюрприз-бокс", "Surprise box") }

@Composable
@ReadOnlyComposable
fun OrderStatus.title(): String = when (this) {
    OrderStatus.ACTIVE -> t("Активен", "Белсенді", "Active")
    OrderStatus.PICKED_UP -> t("Получен", "Алынды", "Picked up")
    OrderStatus.CANCELLED -> t("Отменён", "Бас тартылды", "Cancelled")
    OrderStatus.NO_SHOW -> t("Не забрали", "Алынбады", "Not collected")
}

@Composable
@ReadOnlyComposable
fun Gender.title(): String = when (this) {
    Gender.MALE -> t("Мужской", "Ер", "Male")
    Gender.FEMALE -> t("Женский", "Әйел", "Female")
    Gender.OTHER -> t("Другое", "Басқа", "Other")
    Gender.UNSPECIFIED -> t("Не указан", "Көрсетілмеген", "Not specified")
}

@Composable
@ReadOnlyComposable
fun ThemeMode.title(): String = when (this) {
    ThemeMode.LIGHT -> t("Светлая", "Ашық", "Light")
    ThemeMode.DARK -> t("Тёмная", "Қараңғы", "Dark")
    ThemeMode.SYSTEM -> t("Системная", "Жүйелік", "System")
}

/** API pickup windows use Russian day labels; keep times intact in every locale. */
@Composable
@ReadOnlyComposable
fun Listing.pickupLabel(): String = localizedPickup(pickupTime, LocalLang.current)

internal fun localizedPickup(value: String, lang: Lang): String {
    val labels = listOf(
        Triple("Сегодня", "Бүгін", "Today"),
        Triple("Завтра", "Ертең", "Tomorrow"),
        Triple("Послезавтра", "Бүрсігүні", "Day after tomorrow"),
    )
    // Второе, утреннее окно: «18:00 – 20:00 и завтра 08:00 – 10:00».
    val morning = value
        .replace(" и завтра ", t(lang, " и завтра ", " және ертең ", " and tomorrow "))
        .replace(" и сегодня ", t(lang, " и сегодня ", " және бүгін ", " and today "))
        .replace(" и ", t(lang, " и ", " және ", " and "))
    val label = labels.firstOrNull { morning.startsWith(it.first, ignoreCase = true) } ?: return morning
    return t(lang, label.first, label.second, label.third) + morning.drop(label.first.length)
}

@Composable
@ReadOnlyComposable
fun com.sarqyt.model.City.title(): String = when (id) {
    "almaty" -> t("Алматы", "Алматы", "Almaty")
    "astana" -> t("Астана", "Астана", "Astana")
    "shymkent" -> t("Шымкент", "Шымкент", "Shymkent")
    "karaganda" -> t("Караганда", "Қарағанды", "Karaganda")
    else -> name
}
