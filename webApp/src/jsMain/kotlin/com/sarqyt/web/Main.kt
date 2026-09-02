package com.sarqyt.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.sarqyt.api.CityDto
import com.sarqyt.model.Category
import com.sarqyt.model.City
import com.sarqyt.model.Listing
import com.sarqyt.model.MerchantReviews
import com.sarqyt.model.matchesQuery
import com.sarqyt.model.searchScore
import com.sarqyt.api.isValidAdminSlug
import com.sarqyt.web.account.ACS
import com.sarqyt.web.account.AccountDialogs
import com.sarqyt.web.account.AccountStore
import com.sarqyt.web.account.OS
import com.sarqyt.web.account.OrdersPage
import com.sarqyt.web.account.PickupPage
import com.sarqyt.web.cart.CS
import com.sarqyt.web.cart.CartPage
import com.sarqyt.web.cart.CartStore
import com.sarqyt.web.admin.AS
import com.sarqyt.web.admin.AdminGate
import com.sarqyt.web.net.WebApi
import com.sarqyt.web.partner.PS
import com.sarqyt.web.partner.PSS
import com.sarqyt.web.partner.PartnerSite
import com.sarqyt.web.map.MS
import com.sarqyt.web.map.VenueMapSection
import com.sarqyt.web.ui.Ambience
import com.sarqyt.web.i18n.L
import com.sarqyt.web.i18n.t
import com.sarqyt.web.i18n.title
import com.sarqyt.web.ui.FS
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import kotlin.js.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Main
import org.jetbrains.compose.web.dom.Style
import org.jetbrains.compose.web.renderComposable
import org.w3c.dom.get
import org.w3c.dom.set

/** Разделитель для списка избранного в localStorage. */
private const val SEP = "\u001F"

/** Как часто перечитывать остатки, пока вкладка открыта и видима. */
private const val STOCK_REFRESH_INTERVAL_MS = 60_000L

/** Как часто сверять витрину с часами: срок службы карточки. */
private const val EXPIRY_TICK_MS = 30_000L

/** Текущее время в секундах эпохи UTC — для срока службы карточек. */
internal fun nowEpochSeconds(): Long = (Date.now() / 1000).toLong()

/**
 * Состояние витрины.
 *
 * Каталог теперь приходит с бэкенда, а не из захардкоженного списка:
 * на сайте и в приложении одни и те же заведения и одинаковые остатки.
 */
class AppState(private val api: WebApi, private val scope: CoroutineScope) {

    /** Аккаунт покупателя: вход, заказы, накопленная экономия. */
    val account = AccountStore(api, scope)

    /** Корзина: боксы, отложенные до оформления. */
    val cart = CartStore(api, scope, onStockChanged = { refreshStock() })

    var city by mutableStateOf(localStorage["sq.city"] ?: City.DEFAULT.id)
        private set
    var category by mutableStateOf(Category.ALL)
    var query by mutableStateOf("")
    var theme by mutableStateOf(localStorage["sq.theme"] ?: "dark")
        private set

    var listings by mutableStateOf<List<Listing>>(emptyList())
        private set
    var cities by mutableStateOf<List<CityDto>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var loadFailed by mutableStateOf(false)
        private set

    val favourites = mutableStateListOf<String>().also { list ->
        localStorage["sq.favs"]?.split(SEP)?.filter { it.isNotBlank() }?.let(list::addAll)
    }

    val currentCity: CityDto?
        get() = cities.find { it.id == city }

    val currentCityName: String
        get() = currentCity?.name ?: City.ALL.find { it.id == city }?.name ?: ""

    fun start() {
        scope.launch {
            runCatching { api.cities() }.onSuccess { cities = it }
        }
        reload()

        // Вкладку не закрывают. Её оставляют открытой на день, а к вечеру
        // возвращаются — и без этого цикла видят утренние остатки и боксы,
        // которые давно разобрали. Пока страница на экране, тихо
        // перечитываем витрину; в свёрнутой вкладке сеть не тратим.
        scope.launch {
            while (true) {
                delay(STOCK_REFRESH_INTERVAL_MS)
                // `hidden` в типах Kotlin/JS не описан, а браузеры его
                // держат с незапамятных времён.
                if (document.asDynamic().hidden != true) refreshStock()
            }
        }

        // Срок службы карточки — по часам, а не по ответу сервера: вкладка
        // могла остаться со вчера, и до первого удачного запроса человек
        // смотрит на боксы, которые выдавали вчера вечером.
        scope.launch {
            while (true) {
                delay(EXPIRY_TICK_MS)
                dropExpired()
            }
        }
    }

    fun reload() {
        scope.launch {
            loading = true
            loadFailed = false
            runCatching { api.listings(city, Category.ALL) }
                .onSuccess { publish(it) }
                .onFailure {
                    loadFailed = true
                    listings = emptyList()
                }
            loading = false
        }
    }

    /**
     * Принять свежий каталог.
     *
     * Просроченное отсекается и здесь: между ответом сервера и его
     * разбором проходят доли секунды, но бокс мог закрыться ровно на
     * границе, и показывать его до следующего тика незачем.
     *
     * Заодно обновляется корзина: её строки — снимки карточек на момент
     * нажатия «Забрать», и без этого человек видел в корзине остаток,
     * которого на витрине уже нет.
     */
    private fun publish(fresh: List<Listing>) {
        val now = nowEpochSeconds()
        listings = fresh.filterNot { it.isExpiredAt(now) }
        cart.sync(listings)
    }

    /** Убрать карточки, у которых окно выдачи закрылось. */
    private fun dropExpired() {
        val now = nowEpochSeconds()
        val alive = listings.filterNot { it.isExpiredAt(now) }
        if (alive.size != listings.size) {
            listings = alive
            cart.sync(alive)
        }
        elsewhere = elsewhere.filterNot { it.isExpiredAt(now) }
    }

    /**
     * Тихо перечитать остатки.
     *
     * Отдельно от [reload]: тот показывает скелет, и после отмены оплаты
     * витрина мигала бы загрузкой на ровном месте. Здесь меняются только
     * цифры остатков, а карточки остаются на своих местах.
     */
    fun refreshStock() {
        scope.launch {
            runCatching { api.listings(city, Category.ALL) }.onSuccess { publish(it) }
        }
    }

    // ── Отзывы ───────────────────────────────────────────────

    /** Заведение, чьи отзывы открыты окном. null — окно закрыто. */
    var reviewsFor by mutableStateOf<Listing?>(null)
        private set
    var venueReviews by mutableStateOf<MerchantReviews?>(null)
        private set
    var venueReviewsLoading by mutableStateOf(false)
        private set

    /**
     * Открыть отзывы заведения.
     *
     * Ошибку наружу не выносим отдельным баннером: окно само скажет,
     * что загрузить не удалось, — витрина при этом продолжает работать.
     */
    fun openReviews(listing: Listing) {
        reviewsFor = listing
        venueReviews = null
        venueReviewsLoading = true
        scope.launch {
            val loaded = runCatching { api.merchantReviews(listing.merchantId) }.getOrNull()
            // Пока грузили, окно могли закрыть или открыть другое заведение.
            if (reviewsFor?.merchantId == listing.merchantId) {
                venueReviews = loaded
                venueReviewsLoading = false
            }
        }
    }

    fun closeReviews() {
        reviewsFor = null
        venueReviews = null
        venueReviewsLoading = false
    }

    fun selectCity(id: String) {
        if (id == city) return
        city = id
        category = Category.ALL
        localStorage["sq.city"] = id
        // Найденное «в других городах» относилось к прежнему городу: после
        // переключения эти же боксы приедут в основную выдачу, и показывать
        // их вторым списком значит дублировать.
        resetElsewhere()
        reload()
    }

    fun toggleTheme() {
        theme = if (theme == "dark") "light" else "dark"
        localStorage["sq.theme"] = theme
        applyTheme()
    }

    fun applyTheme() {
        document.documentElement?.setAttribute("data-theme", theme)
    }

    fun toggleFavourite(key: String) {
        if (!favourites.remove(key)) favourites.add(key)
        localStorage["sq.favs"] = favourites.joinToString(SEP)
    }

    fun isFavourite(key: String) = key in favourites

    /** Категории, по которым в этом городе реально что-то есть. */
    val presentCategories: List<Category>
        get() = listOf(Category.ALL) + Category.REAL.filter { c -> listings.any { it.category == c } }

    /** Выдача для нижней сетки: категория + поисковый запрос. */
    fun filtered(): List<Listing> =
        listings.filter { v ->
            (category == Category.ALL || v.category == category) && matches(v, query)
        }

    // ── Поиск ────────────────────────────────────────────────

    val isSearching: Boolean get() = query.isBlank().not()

    /** Найденное в других городах — грузится только по явной просьбе. */
    var elsewhere by mutableStateOf<List<Listing>>(emptyList())
        private set
    var searchingElsewhere by mutableStateOf(false)
        private set
    var searchedElsewhere by mutableStateOf(false)
        private set

    /**
     * Результаты поиска по текущему городу, отсортированные по тому,
     * насколько попадание осмысленное.
     *
     * Совпадение в названии важнее совпадения в описании: человек, который
     * набрал «неделька», ищет конкретное кафе, а не все боксы, где это
     * слово попало в состав. При равном весе выше идут те, у кого больше
     * осталось — их точно ещё можно забрать.
     */
    fun searchResults(): List<Listing> =
        listings.filter { matches(it, query) && (category == Category.ALL || it.category == category) }
            .sortedWith(compareByDescending<Listing> { score(it, query) }.thenByDescending { it.bagsLeft })

    /** Категории, встречающиеся в текущей выдаче поиска. */
    fun searchCategories(): List<Category> {
        val found = listings.filter { matches(it, query) }
        return listOf(Category.ALL) + Category.REAL.filter { c -> found.any { it.category == c } }
    }

    fun searchElsewhere() {
        if (searchingElsewhere) return
        scope.launch {
            searchingElsewhere = true
            // Пустой город — сервер отдаёт каталог целиком; фильтруем уже здесь.
            runCatching { api.listings(city = "", category = Category.ALL) }
                .onSuccess { all ->
                    val now = nowEpochSeconds()
                    elsewhere = all.filter {
                        it.city != city && matches(it, query) && !it.isExpiredAt(now)
                    }
                }
                .onFailure { elsewhere = emptyList() }
            searchedElsewhere = true
            searchingElsewhere = false
        }
    }

    fun resetElsewhere() {
        elsewhere = emptyList()
        searchedElsewhere = false
    }
}

// ── Совпадение и вес ─────────────────────────────────────────
//
// Само правило живёт в `core` (`model/ListingSearch.kt`): по нему ищет
// и приложение. Здесь остаётся только то, чего в модели нет, —
// название категории на языке интерфейса.

private fun matches(listing: Listing, rawQuery: String): Boolean =
    listing.matchesQuery(rawQuery, extra = listing.category.title())

private fun score(listing: Listing, rawQuery: String): Int =
    listing.searchScore(rawQuery, extra = listing.category.title())

fun main() {
    val cspNonce = document.querySelector("meta[name='csp-nonce']")
        ?.getAttribute("content")
        .orEmpty()
    // Партнёрская часть живёт на своём поддомене (partner.sarqytapp.com),
    // админка — на секретном сегменте из ADMIN_PATH. Бандл один: nginx
    // отдаёт тот же index.html обоим хостам, а маршрут выбирается здесь.
    //
    // Путь /partner на витрине оставлен рабочим: он раздан партнёрам
    // в переписке и напечатан на памятках у касс.
    val path = window.location.pathname.trimEnd('/')
    val isPartner = path.endsWith("/partner") || window.location.hostname.startsWith("partner.")

    // Адрес панели в бандле не лежит: проверяем только форму последнего
    // сегмента, а «панель ли это на самом деле» знает один сервер.
    val lastSegment = path.substringAfterLast('/')
    // `/q/<токен>` исключён явно: сейчас токен состоит из заглавных букв
    // и под форму слага не подходит, но зависеть от этого совпадения —
    // значит однажды увести гостя с кассы на экран входа в админку.
    val isPickup = path.trim('/').split('/').contains("q")
    val maybeAdmin = !isPartner && !isPickup && isValidAdminSlug(lastSegment)

    renderComposable(rootElementId = "root") {
        Style({ attr("nonce", cspNonce) }, S.cssRules)
        Style({ attr("nonce", cspNonce) }, FS.cssRules)
        Style({ attr("nonce", cspNonce) }, PS.cssRules)
        Style({ attr("nonce", cspNonce) }, PSS.cssRules)
        Style({ attr("nonce", cspNonce) }, ACS.cssRules)
        Style({ attr("nonce", cspNonce) }, OS.cssRules)
        Style({ attr("nonce", cspNonce) }, CS.cssRules)
        Style({ attr("nonce", cspNonce) }, AS.cssRules)
        Style({ attr("nonce", cspNonce) }, MS.cssRules)
        Style({ attr("nonce", cspNonce) }, RS.cssRules)

        when {
            isPartner -> PartnerSite()
            maybeAdmin -> AdminGate(lastSegment) { Storefront() }
            else -> Storefront()
        }
    }
}

/**
 * Маршруты витрины.
 *
 * Роутер простейший: адресов всего два, а история браузера нужна — из
 * корзины возвращаются кнопкой «назад» чаще, чем ссылкой.
 */
object Nav {
    private val base = WebConfig.BASE_PATH.trimEnd('/')

    var path by mutableStateOf(window.location.pathname)
        private set

    val onCart: Boolean get() = path.trimEnd('/').endsWith("/cart")
    val onOrders: Boolean get() = path.trimEnd('/').endsWith("/orders")

    /**
     * Текстовая страница из подвала: «О проекте», «Тарифы» и остальные.
     *
     * Узнаётся по последнему сегменту, как и всё в этом роутере. Слаг
     * сверяется со списком [Page]: неизвестный адрес должен показывать
     * витрину, а не пустую страницу без объяснений.
     */
    val page: Page?
        get() = Page.bySlug(path.trimEnd('/').substringAfterLast('/'))

    /**
     * Токен из QR заведения: адрес `/q/<токен>`, напечатанный на наклейке
     * у кассы. Короткий сегмент намеренно — его набирают руками, когда
     * камера не читает код.
     */
    val pickupToken: String?
        get() {
            val parts = path.trim('/').split('/')
            val i = parts.indexOf("q")
            return parts.getOrNull(i + 1)?.takeIf { i >= 0 && it.isNotBlank() }
        }

    init {
        window.addEventListener("popstate", { path = window.location.pathname })
    }

    fun goCart() = go("$base/cart")

    fun goOrders() = go("$base/orders")

    fun goHome() = go(WebConfig.BASE_PATH)

    fun goPage(page: Page) = go("$base/${page.slug}")

    private fun go(target: String) {
        if (window.location.pathname == target) return
        window.history.pushState(null, "", target)
        path = target
        window.scrollTo(0.0, 0.0)
    }
}

/** Витрина — то, что видит обычный посетитель на любом неслужебном адресе. */
@Composable
private fun Storefront() {
    val scope = rememberCoroutineScope()
    val state = remember {
        // Один клиент на витрину, аккаунт и корзину: токен покупателя нужен
        // всем троим, а два экземпляра означали бы, что часть запросов
        // уходит без него.
        AppState(WebApi(), scope).also {
            it.applyTheme()
            L.apply()
            it.start()
        }
    }

    // Заголовок вкладки — тоже интерфейс: он попадает в историю браузера,
    // в закладки и в выдачу поисковиков.
    LaunchedEffect(L.current, Nav.path) {
        document.title = when {
            Nav.onCart -> t("Корзина · Sarqyt App", "Себет · Sarqyt App", "Cart · Sarqyt App")
            Nav.onOrders -> t("Мои заказы · Sarqyt App", "Менің тапсырыстарым · Sarqyt App", "My orders · Sarqyt App")
            Nav.page != null -> Nav.page!!.title()
            else -> t(
                "Sarqyt App — спаси еду рядом с тобой",
                "Sarqyt App — жаныңдағы тағамды құтқар",
                "Sarqyt App — save good food near you",
            )
        }
    }

    // Тот же живой фон, что и на партнёрском сайте: пятна света
    // и орнамент. Это один продукт, и переход между его половинами
    // не должен выглядеть как переход на чужой сайт.
    Div({ classes(PSS.page) }) {
        Ambience()

        Div({ classes(PSS.content) }) {
            Header(state)

            val pickupToken = Nav.pickupToken
            val page = Nav.page

            if (pickupToken != null) {
                PickupPage(
                    state.account,
                    token = pickupToken,
                    onBack = { Nav.goHome() },
                    onLogin = { state.account.openLogin() },
                )
            } else if (Nav.onCart) {
                CartPage(state.cart, state.account) { Nav.goHome() }
            } else if (Nav.onOrders) {
                OrdersPage(state.account, onBack = { Nav.goHome() }, onLogin = { state.account.openLogin() })
            } else if (page != null) {
                // Текстовые страницы идут с тем же подвалом, что и витрина:
                // из «О проекте» чаще всего уходят по соседней ссылке.
                InfoPage(page) { Nav.goHome() }
                Footer()
            } else {
                Main({ classes(S.shell); style { property("padding-top", "34px") } }) {
                    LoadErrorBanner(state)

                    // В режиме поиска витрина уступает место выдаче: подборки и
                    // баннеры к запросу отношения не имеют.
                    if (state.isSearching) {
                        SearchResults(state)
                    } else {
                        CategoryRail(state)
                        BannerCarousel()
                        VenueRows(state)
                        VenueMapSection(state)
                        AllVenues(state)
                        ImpactStrip(state)
                    }
                }

                Footer()
            }
        }
    }

    // Диалоги — последними в дереве: они перекрывают страницу целиком
    // и не должны зависеть от контекста наложения шапки или сетки.
    AccountDialogs(state.account, state.city)
    // Отзывы заведения — поверх витрины: их открывают, чтобы решиться
    // на бокс, и уводить ради этого на отдельную страницу незачем.
    ReviewsDialog(state)
    StorageNotice()
}

/** Точка-разделитель между мета-полями карточки. */
@Composable
fun MetaDot() {
    Div({ classes(S.dotSep) })
}
