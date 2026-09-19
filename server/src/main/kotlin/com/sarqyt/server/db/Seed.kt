package com.sarqyt.server.db

import com.sarqyt.model.Category
import com.sarqyt.model.ListingKind
import com.sarqyt.server.Config
import com.sarqyt.server.security.hmacSha256
import com.sarqyt.server.security.randomToken
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.slf4j.LoggerFactory
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.random.Random

private val log = LoggerFactory.getLogger("Seed")

/** Часовой пояс Казахстана — окна выдачи считаются в местном времени. */
val KZ_ZONE: ZoneId = ZoneId.of("Asia/Almaty")

private data class SeedMerchant(
    val name: String,
    val category: Category,
    val city: String,
    val lat: Double,
    val lng: Double,
    val address: String,
    val rating: Float,
    val image: String,
    val loginCode: String,
    val description: String,
    val price: Int,
    val oldPrice: Int,
    val bags: Int,
    val from: String,
    val to: String,
    /**
     * Конкретные позиции этого заведения — «Пицца Маргарита», «Круассан».
     *
     * У бокса состав неизвестен, у позиции человек знает, за чем идёт,
     * и берёт её даже тогда, когда бокс бы не взял. Заведения выставляют
     * и то, и другое одним вечером, поэтому демо-каталог без позиций
     * показывал только половину продукта: витрина из одинаковых
     * «Сюрприз-боксов» не отвечает на вопрос «что взять».
     */
    val items: List<SeedItem> = emptyList(),
)

/** Конкретная позиция: у неё есть название, своя цена и своё фото. */
private data class SeedItem(
    val title: String,
    val description: String,
    val price: Int,
    val oldPrice: Int,
    val bags: Int,
    val image: String = "",
)

private const val U = "https://images.unsplash.com/photo-"
private const val Q = "?auto=format&fit=crop&w=700&q=80"

private val SEED = listOf(
    // ── Алматы ───────────────────────────────────────────────
    SeedMerchant(
        "Salam Bro", Category.FASTFOOD, "almaty", 43.2492, 76.9416, "Абылай хана, 113", 4.8f,
        "${U}1568901346375-23c9450c58cd$Q", "ALM-1001",
        "Сочные бургеры, хрустящий фри и соусы. Идеально для плотного вечернего перекуса.",
        1200, 3800, 4, "21:00", "22:30",
        items = listOf(
            SeedItem("Чизбургер двойной", "Две говяжьи котлеты, чеддер, солёный огурец. Собран сегодня.", 890, 2400, 3,
                "${U}1550547660-d9450f859349$Q"),
            SeedItem("Картофель фри большой", "Хрустящий, солится при выдаче.", 450, 1200, 5),
        ),
    ),
    SeedMerchant(
        "Six Coffee & Wine", Category.COFFEE, "almaty", 43.2524, 76.9397, "Желтоксан, 115", 4.9f,
        "${U}1509440159596-0249088772ff$Q", "ALM-1002",
        "Премиальная выпечка: миндальные круассаны, краффины, тарты и панини.",
        1500, 4500, 2, "20:00", "21:00",
        items = listOf(
            SeedItem("Круассан с миндалём", "Слоёный, с миндальным кремом и лепестками. Выпечен утром.", 690, 1900, 4,
                "${U}1555507036-ab1f4038808a$Q"),
            SeedItem("Тарт лимонный", "Песочная основа, лимонный курд, итальянская меренга.", 850, 2300, 2),
        ),
    ),
    SeedMerchant(
        "Кафе «Неделька»", Category.CAFE, "almaty", 43.2435, 76.9546, "Абая, 19", 4.6f,
        "${U}1546069901-ba9599a7e63c$Q", "ALM-1003",
        "Домашняя кулинария: свежие салаты, гарниры и мясные блюда сегодняшнего приготовления.",
        1300, 4000, 5, "19:00", "21:00",
    ),
    SeedMerchant(
        "Куликовский", Category.BAKERY, "almaty", 43.2612, 76.9456, "Гоголя, 87", 4.7f,
        "${U}1488477181946-6428a0291777$Q", "ALM-1004",
        "Пирожные, эклеры и кусочки фирменных тортов кондитерского дома.",
        1800, 5500, 8, "20:30", "21:30",
        items = listOf(
            SeedItem("Эклер шоколадный", "Заварное тесто, шоколадный крем, глазурь.", 520, 1500, 6,
                "${U}1509365465985-25d11c17e812$Q"),
            SeedItem("Кусок «Медовика»", "Фирменный торт кондитерского дома, порционно.", 780, 2100, 4),
        ),
    ),
    SeedMerchant(
        "Zheka's Doner House", Category.FASTFOOD, "almaty", 43.2588, 76.9421, "Панфилова, 102", 4.4f,
        "${U}1628840042765-356cda07504e$Q", "ALM-1005",
        "Сытные донеры, лепёшки, наггетсы и картофель фри перед закрытием.",
        900, 2800, 3, "22:00", "23:30",
    ),
    SeedMerchant(
        "Sushi Tochka", Category.SUSHI, "almaty", 43.2380, 76.9080, "Сатпаева, 30", 4.7f,
        "${U}1579871494447-9811cf80d66c$Q", "ALM-1006",
        "Роллы и сеты, собранные сегодня. Забрать в конце вечера.",
        2400, 7200, 2, "21:30", "22:30",
        items = listOf(
            SeedItem("Филадельфия, 8 шт", "Лосось, сливочный сыр, огурец. Собран сегодня вечером.", 2100, 5600, 2,
                "${U}1579871494447-9811cf80d66c$Q"),
        ),
    ),
    SeedMerchant(
        "Green Bowl", Category.HEALTHY, "almaty", 43.2200, 76.8900, "Розыбакиева, 247", 4.5f,
        "${U}1512621776951-a57141f2eefd$Q", "ALM-1007",
        "Салаты, боулы и смузи. Всё приготовлено сегодня утром.",
        1100, 3400, 6, "19:30", "20:30",
        items = listOf(
            SeedItem("Боул с киноа и лососем", "Киноа, лосось, авокадо, шпинат, кунжутная заправка.", 1600, 4200, 3,
                "${U}1512621776951-a57141f2eefd$Q"),
            SeedItem("Смузи манго-маракуйя", "Без сахара, на кокосовом молоке.", 590, 1500, 5),
        ),
    ),
    SeedMerchant(
        "Магнум Экспресс", Category.MARKET, "almaty", 43.2700, 76.9300, "Сейфуллина, 458", 4.3f,
        "${U}1542838132-92c53300491e$Q", "ALM-1008",
        "Овощи, молочка и выпечка с коротким сроком, но в отличном виде.",
        2200, 6600, 12, "21:00", "22:00",
    ),

    // ── Астана ───────────────────────────────────────────────
    SeedMerchant(
        "Divan Café", Category.CAFE, "astana", 51.1784, 71.4466, "Достык, 8", 4.6f,
        "${U}1554118811-1e0d58224f24$Q", "AST-2001",
        "Уютное кафе в центре столицы. Горячие блюда и фирменные напитки.",
        1400, 4200, 6, "20:00", "21:30",
    ),
    SeedMerchant(
        "Нұр Пекарня", Category.BAKERY, "astana", 51.1600, 71.4700, "Кенесары, 44", 4.8f,
        "${U}1590080875515-8a3a8dc5735e$Q", "AST-2002",
        "Хлеб, самса и сдоба, испечённые сегодня утром.",
        1100, 3300, 5, "19:30", "21:00",
    ),
    SeedMerchant(
        "Burger House Astana", Category.FASTFOOD, "astana", 51.1750, 71.4398, "Кабанбай батыра, 62", 4.5f,
        "${U}1572802419224-296b0aeee0d9$Q", "AST-2003",
        "Фирменные бургеры и картофель. Вкусно и быстро.",
        1600, 4800, 3, "21:30", "23:00",
    ),
    SeedMerchant(
        "Дәмді Ас", Category.NATIONAL, "astana", 51.1300, 71.4300, "Сарыарқа, 12", 4.9f,
        "${U}1565299585323-38d6b0865b47$Q", "AST-2004",
        "Манты, самса и лагман от домашней кухни.",
        1500, 4500, 7, "18:30", "20:00",
    ),
    SeedMerchant(
        "Coffee Boom", Category.COFFEE, "astana", 51.1500, 71.4100, "Туран, 37", 4.7f,
        "${U}1495474472287-4d71bcdd2085$Q", "AST-2005",
        "Кофе и вчерашняя выпечка — всё ещё свежая, просто уже не «сегодняшняя».",
        1000, 3000, 2, "19:00", "20:00",
    ),

    // ── Шымкент ──────────────────────────────────────────────
    SeedMerchant(
        "Южный Базар Café", Category.NATIONAL, "shymkent", 42.3417, 69.5901, "Байтурсынова, 3", 4.7f,
        "${U}1565299585323-38d6b0865b47$Q", "SHY-3001",
        "Плов, лагман и самса с южного базара.",
        900, 2700, 7, "18:30", "20:00",
    ),
    SeedMerchant(
        "Shymkent Bakery", Category.BAKERY, "shymkent", 42.3200, 69.5800, "Тауке хана, 17", 4.6f,
        "${U}1555507036-ab1f4038808a$Q", "SHY-3002",
        "Лепёшки, багеты и сладкая выпечка.",
        800, 2400, 4, "20:00", "21:30",
    ),
    SeedMerchant(
        "Chai & Coffee", Category.COFFEE, "shymkent", 42.3500, 69.6000, "Республики, 8", 4.5f,
        "${U}1495474472287-4d71bcdd2085$Q", "SHY-3003",
        "Чай, кофе и десерты конца дня.",
        700, 2100, 2, "19:00", "20:30",
    ),
    SeedMerchant(
        "Pizza Rio", Category.PIZZA, "shymkent", 42.3300, 69.5700, "Кунаева, 55", 4.3f,
        "${U}1513104890138-7c749659a591$Q", "SHY-3004",
        "Пицца целиком и кусочками перед закрытием.",
        1500, 4500, 5, "21:00", "22:30",
    ),

    // ── Қарағанды ────────────────────────────────────────────
    SeedMerchant(
        "Шахтёрская Кухня", Category.CAFE, "karaganda", 49.8047, 73.1094, "Ленина, 28", 4.5f,
        "${U}1547592180-85f173990554$Q", "KAR-4001",
        "Супы, вторые блюда и салаты домашней столовой.",
        1000, 3000, 5, "19:00", "21:00",
    ),
    SeedMerchant(
        "Степная Пекарня", Category.BAKERY, "karaganda", 49.8100, 73.1200, "Гоголя, 55", 4.8f,
        "${U}1549931319-a545dcf3bc73$Q", "KAR-4002",
        "Хлеб и сдоба по традиционным рецептам.",
        700, 2100, 6, "20:00", "21:30",
    ),
    SeedMerchant(
        "Fresh Market", Category.MARKET, "karaganda", 49.7900, 73.0900, "Бухар жырау, 41", 4.2f,
        "${U}1542838132-92c53300491e$Q", "KAR-4003",
        "Продукты с коротким сроком: молочка, овощи, готовая еда.",
        1800, 5400, 9, "20:30", "21:30",
    ),
    SeedMerchant(
        "Veggie Point", Category.VEGAN, "karaganda", 49.8200, 73.1300, "Ерубаева, 20", 4.6f,
        "${U}1512621776951-a57141f2eefd$Q", "KAR-4004",
        "Веганские боулы, салаты и десерты без животных продуктов.",
        1200, 3600, 2, "19:30", "20:30",
    ),
)

/**
 * Наполняет пустую базу заведениями по всем четырём городам.
 *
 * До этого каталог был захардкожен пятью алматинскими точками, и переключение
 * города в приложении ничего не меняло — в Астане показывались алматинские
 * адреса. Теперь у каждого заведения есть город, и фильтр наконец работает.
 */
fun seedIfEmpty(config: Config) = transaction {
    if (Merchants.selectAll().limit(1).any()) {
        log.info("База уже наполнена, сид пропущен")
        return@transaction
    }

    val now = Instant.now()
    var seeded = 0
    val issued = mutableListOf<String>()

    SEED.forEach { m ->
        val merchantId = "mch-" + m.loginCode.lowercase()
        // Коды из этого файла лежат в открытом репозитории, поэтому в базу
        // они не попадают: каждому заведению выдаём случайный код и печатаем
        // его один раз в лог — оттуда менеджер передаёт его заведению.
        val loginCode = m.loginCode + "-" + randomToken(6)
        issued += "${m.name}: $loginCode"
        Merchants.insert {
            it[id] = merchantId
            it[name] = m.name
            it[category] = m.category
            it[city] = m.city
            it[lat] = m.lat
            it[lng] = m.lng
            it[address] = m.address
            it[rating] = m.rating
            it[imageUrl] = m.image
            it[loginCodeHash] = hmacSha256(config.codeHmacKey, loginCode)
            it[createdAt] = now
        }

        // Боксы выставляем на сегодня и на завтра: если сервер поднят поздно
        // вечером, сегодняшнее окно уже прошло и витрина была бы пустой.
        listOf(LocalDate.now(KZ_ZONE), LocalDate.now(KZ_ZONE).plusDays(1)).forEach { day ->
            val from = day.atTime(LocalTime.parse(m.from)).atZone(KZ_ZONE).toInstant()
            val to = day.atTime(LocalTime.parse(m.to)).atZone(KZ_ZONE).toInstant()
            if (to.isBefore(now)) return@forEach

            val bags = m.bags + Random.nextInt(-1, 2).coerceAtLeast(1 - m.bags)
            Listings.insert {
                it[Listings.merchantId] = merchantId
                it[description] = m.description
                it[price] = m.price
                it[oldPrice] = m.oldPrice
                it[bagsTotal] = bags
                it[bagsLeft] = bags
                it[pickupFrom] = from
                it[pickupTo] = to
                it[createdAt] = now
            }
            seeded++

            // Конкретные позиции — в то же окно выдачи, что и бокс:
            // заведение отдаёт всё одним заходом, и разводить их по
            // времени значило бы звать человека дважды за вечер.
            m.items.forEach { item ->
                Listings.insert {
                    it[Listings.merchantId] = merchantId
                    it[kind] = ListingKind.ITEM
                    it[title] = item.title
                    it[photoUrl] = item.image
                    it[description] = item.description
                    it[price] = item.price
                    it[oldPrice] = item.oldPrice
                    it[bagsTotal] = item.bags
                    it[bagsLeft] = item.bags
                    it[pickupFrom] = from
                    it[pickupTo] = to
                    it[createdAt] = now
                }
                seeded++
            }
        }
    }

    log.info("Сид: {} заведений, {} боксов по 4 городам", SEED.size, seeded)
    log.warn(
        "Демо-коды входа в кабинет (в базе хранится только хэш, второй раз не покажем):\n{}",
        issued.joinToString("\n"),
    )
}
