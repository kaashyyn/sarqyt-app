package com.sarqyt.web

import androidx.compose.runtime.Composable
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
import com.sarqyt.api.isValidAdminSlug
import com.sarqyt.web.admin.AS
import com.sarqyt.web.admin.AdminGate
import com.sarqyt.web.net.WebApi
import com.sarqyt.web.partner.PS
import com.sarqyt.web.partner.PartnerApp
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.web.css.Style
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Main
import org.jetbrains.compose.web.renderComposable
import org.w3c.dom.get
import org.w3c.dom.set

/** Разделитель для списка избранного в localStorage. */
private const val SEP = "\u001F"

/**
 * Состояние витрины.
 *
 * Каталог теперь приходит с бэкенда, а не из захардкоженного списка:
 * на сайте и в приложении одни и те же заведения и одинаковые остатки.
 */
class AppState(private val api: WebApi, private val scope: CoroutineScope) {
    var city by mutableStateOf(localStorage["sq.city"] ?: City.DEFAULT.id)
        private set
    var category by mutableStateOf(Category.ALL)
    var query by mutableStateOf("")
    var cart by mutableStateOf(0)
    var theme by mutableStateOf(localStorage["sq.theme"] ?: "dark")
        private set

    var listings by mutableStateOf<List<Listing>>(emptyList())
        private set
    var cities by mutableStateOf<List<CityDto>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var loadError by mutableStateOf<String?>(null)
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
    }

    fun reload() {
        scope.launch {
            loading = true
            loadError = null
            runCatching { api.listings(city, Category.ALL) }
                .onSuccess { listings = it }
                .onFailure {
                    loadError = "Не удалось загрузить предложения. Сервер недоступен."
                    listings = emptyList()
                }
            loading = false
        }
    }

    fun selectCity(id: String) {
        if (id == city) return
        city = id
        category = Category.ALL
        localStorage["sq.city"] = id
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
    fun filtered(): List<Listing> {
        val q = query.trim().lowercase()
        return listings.filter { v ->
            (category == Category.ALL || v.category == category) &&
                (
                    q.isEmpty() ||
                        v.name.lowercase().contains(q) ||
                        v.address.lowercase().contains(q) ||
                        v.description.lowercase().contains(q)
                    )
        }
    }
}

fun categoryName(category: Category): String = category.displayName

fun main() {
    // Кабинет заведения живёт на /partner, админка — на секретном сегменте
    // из ADMIN_PATH. Nginx уже отдаёт index.html на любой путь (try_files),
    // так что отдельной настройки не нужно ни тому, ни другой.
    val path = window.location.pathname.trimEnd('/')
    val isPartner = path.endsWith("/partner")

    // Адрес панели в бандле не лежит: проверяем только форму последнего
    // сегмента, а «панель ли это на самом деле» знает один сервер.
    val lastSegment = path.substringAfterLast('/')
    val maybeAdmin = !isPartner && isValidAdminSlug(lastSegment)

    renderComposable(rootElementId = "root") {
        Style(S)
        Style(PS)
        Style(AS)

        when {
            isPartner -> PartnerApp()
            maybeAdmin -> AdminGate(lastSegment) { Storefront() }
            else -> Storefront()
        }
    }
}

/** Витрина — то, что видит обычный посетитель на любом неслужебном адресе. */
@Composable
private fun Storefront() {
    val scope = rememberCoroutineScope()
    val state = remember {
        AppState(WebApi(), scope).also {
            it.applyTheme()
            it.start()
        }
    }

    Header(state)

    Main({ classes(S.shell); style { property("padding-top", "34px") } }) {
        LoadErrorBanner(state)
        CategoryRail(state)
        BannerCarousel()
        VenueRows(state)
        AllVenues(state)
        ImpactStrip(state)
    }

    Footer()
}

/** Точка-разделитель между мета-полями карточки. */
@Composable
fun MetaDot() {
    Div({ classes(S.dotSep) })
}
