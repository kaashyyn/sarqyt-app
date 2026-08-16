package com.sarqyt.web

import com.sarqyt.model.Category
import com.sarqyt.web.i18n.t
import kotlin.math.roundToInt

// ─────────────────────────────────────────────────────────────
// Оформление витрины. Сами заведения приходят с бэкенда
// (см. WebApi), здесь остаётся только то, что относится
// к внешнему виду: иконка и градиент плитки категории.
// ─────────────────────────────────────────────────────────────

data class CategoryStyle(
    /** Иконка из нашего набора: (размер в px) → готовый SVG. */
    val icon: (Int) -> String,
    /** Градиент плитки — как у категорий Wolt, но в гамме Sarqyt App. */
    val bg: String,
)

/**
 * Градиенты приглушены и уведены в одну тёмную гамму: раньше плитки были
 * набором несвязанных неоновых цветов, теперь это одна шкала вокруг зелёного
 * бренда с тёплыми сдвигами для выпечки, кофе и десертов.
 */
val CATEGORY_STYLE: Map<Category, CategoryStyle> = mapOf(
    Category.ALL to CategoryStyle(Ic::icAll, "linear-gradient(150deg,#0E7C63,#06382C)"),
    Category.BAKERY to CategoryStyle(Ic::icBakery, "linear-gradient(150deg,#6B4423,#2A1A0E)"),
    Category.CAFE to CategoryStyle(Ic::icCafe, "linear-gradient(150deg,#0F6B52,#06342A)"),
    Category.FASTFOOD to CategoryStyle(Ic::icFastfood, "linear-gradient(150deg,#7A3B22,#2E160C)"),
    Category.SUSHI to CategoryStyle(Ic::icSushi, "linear-gradient(150deg,#0D6E6A,#063434)"),
    Category.COFFEE to CategoryStyle(Ic::icCoffee, "linear-gradient(150deg,#513322,#20140D)"),
    Category.GROCERY to CategoryStyle(Ic::icGrocery, "linear-gradient(150deg,#1F7A46,#0A3320)"),
    Category.DESSERT to CategoryStyle(Ic::icDessert, "linear-gradient(150deg,#6D3A50,#2A1522)"),
    Category.NATIONAL to CategoryStyle(Ic::icNational, "linear-gradient(150deg,#12667B,#072F3A)"),
    Category.PIZZA to CategoryStyle(Ic::icPizza, "linear-gradient(150deg,#7A2E2E,#2E1010)"),
    Category.HEALTHY to CategoryStyle(Ic::icHealthy, "linear-gradient(150deg,#4A7A22,#1C300B)"),
    Category.DRINKS to CategoryStyle(Ic::icDrinks, "linear-gradient(150deg,#2E5A8C,#101F33)"),
    Category.VEGAN to CategoryStyle(Ic::icVegan, "linear-gradient(150deg,#0B7A5A,#033027)"),
    Category.MARKET to CategoryStyle(Ic::icMarket, "linear-gradient(150deg,#1D4D8C,#0A1E38)"),
)

fun Category.style(): CategoryStyle = CATEGORY_STYLE[this] ?: CATEGORY_STYLE.getValue(Category.ALL)

// ── Баннеры: маркетинговый контент, не данные каталога ───────

data class Banner(
    val gradient: String,
    val img: String,
    val tag: String,
    val title: String,
    val text: String,
    val promo: String,
)

private const val U = "https://images.unsplash.com/photo-"
private const val Q = "?auto=format&fit=crop&w=700&q=80"

/**
 * Баннеры собираются при отрисовке, а не один раз на старте: список
 * верхнего уровня посчитался бы до выбора языка и остался бы русским.
 */
fun banners(): List<Banner> = listOf(
    Banner(
        "linear-gradient(120deg,#064E3B,#0F766E 55%,#065F46)", "${U}1509440159596-0249088772ff$Q",
        t("Новым пользователям", "Жаңа қолданушыларға", "New here"),
        t("−1000 ₸ на первый сарқыт", "Алғашқы сарқытқа −1000 ₸", "−1000 ₸ off your first sarqyt"),
        t(
            "Скачай приложение, забери первый бокс и убедись: спасать еду — вкусно и выгодно.",
            "Қосымшаны жүктеп ал, алғашқы боксты алып кет және көз жеткіз: тағам құтқару — дәмді әрі тиімді.",
            "Install the app, take your first box and see for yourself: saving food is tasty and cheap.",
        ),
        "SARQYT1000",
    ),
    Banner(
        "linear-gradient(120deg,#0B3B2E,#166534 60%,#14532D)", "${U}1565299585323-38d6b0865b47$Q",
        t("Ұлттық ас", "Ұлттық ас", "Kazakh cuisine"),
        t("Дастархан, который не пропадёт", "Далада қалмайтын дастарқан", "A dastarkhan that won’t go to waste"),
        t(
            "Манты, самса, лагман и бешбармак от домашних кухонь — вечером по цене втрое ниже.",
            "Үй асханаларынан мәнті, самса, лағман және бесбармақ — кешке үш есе арзан.",
            "Manty, samsa, lagman and beshbarmak from home kitchens — three times cheaper in the evening.",
        ),
        "DASTARQAN",
    ),
    Banner(
        "linear-gradient(120deg,#134E4A,#0F766E 50%,#047857)", "${U}1542838132-92c53300491e$Q",
        "Sarqyt App Market",
        t("Продукты со скидкой до 70%", "Азық-түлік 70%-ға дейін жеңілдікпен", "Groceries up to 70% off"),
        t(
            "Свежие овощи, молочка и выпечка из супермаркетов рядом — с коротким сроком, но в отличном виде.",
            "Жақын дүкендерден балғын көкөніс, сүт өнімдері және нан — мерзімі қысқа, бірақ сапасы тамаша.",
            "Fresh vegetables, dairy and bread from supermarkets nearby — short shelf life, perfect condition.",
        ),
        "MARKET70",
    ),
    Banner(
        "linear-gradient(120deg,#065F46,#0D9488 55%,#064E3B)", "${U}1495474472287-4d71bcdd2085$Q",
        t("Утро", "Таң", "Morning"),
        t("Кофе и круассан за 990 ₸", "Кофе мен круассан 990 ₸", "Coffee and a croissant for 990 ₸"),
        t(
            "Кофейни отдают вчерашнюю выпечку утром — она всё ещё свежая, просто уже не «сегодняшняя».",
            "Кофеханалар кешегі нанын таңертең береді — ол әлі де балғын, тек «бүгінгі» емес.",
            "Coffee shops sell yesterday’s pastry in the morning — still fresh, just not “today’s”.",
        ),
        "MORNING990",
    ),
)

// ── Хелперы форматирования ───────────────────────────────────

/** 1200 → «1 200 ₸» (неразрывный пробел между разрядами). */
fun Int.tenge(): String = grouped() + " ₸"

fun Int.grouped(): String {
    val s = toString()
    val sb = StringBuilder()
    for ((i, ch) in s.withIndex()) {
        if (i > 0 && (s.length - i) % 3 == 0) sb.append(' ')
        sb.append(ch)
    }
    return sb.toString()
}

fun Double.oneDecimal(): String {
    val r = (this * 10).roundToInt()
    return "${r / 10},${r % 10}"
}

/** Русское склонение: 1 заведение / 2 заведения / 5 заведений. */
fun plural(n: Int, one: String, few: String, many: String): String {
    val m10 = n % 10
    val m100 = n % 100
    return when {
        m10 == 1 && m100 != 11 -> one
        m10 in 2..4 && (m100 < 10 || m100 >= 20) -> few
        else -> many
    }
}
