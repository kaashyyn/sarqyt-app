package com.sarqyt.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.isValidAdminSlug
import com.sarqyt.web.admin.AS
import com.sarqyt.web.admin.AdminGate
import com.sarqyt.web.i18n.L
import com.sarqyt.web.i18n.t
import com.sarqyt.web.partner.PS
import com.sarqyt.web.partner.PSS
import com.sarqyt.web.partner.PartnerSite
import com.sarqyt.web.ui.Ambience
import com.sarqyt.web.ui.FS
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import kotlin.js.Date
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Main
import org.jetbrains.compose.web.dom.Style
import org.jetbrains.compose.web.renderComposable
import org.w3c.dom.get
import org.w3c.dom.set

/** Текущее время в секундах эпохи UTC — для срока службы карточек. */
internal fun nowEpochSeconds(): Long = (Date.now() / 1000).toLong()

/**
 * Состояние сайта.
 *
 * Раньше здесь жили каталог, корзина, избранное и аккаунт покупателя.
 * Покупки ушли в приложение, и от витрины осталась только тема.
 */
class SiteState {
    var theme by mutableStateOf(localStorage["sq.theme"] ?: "dark")
        private set

    fun toggleTheme() {
        theme = if (theme == "dark") "light" else "dark"
        localStorage["sq.theme"] = theme
        applyTheme()
    }

    fun applyTheme() {
        document.documentElement?.setAttribute("data-theme", theme)
    }
}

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
        Style({ attr("nonce", cspNonce) }, AS.cssRules)
        Style({ attr("nonce", cspNonce) }, RS.cssRules)
        Style({ attr("nonce", cspNonce) }, LS.cssRules)

        when {
            isPartner -> PartnerSite()
            maybeAdmin -> AdminGate(lastSegment) { Storefront() }
            else -> Storefront()
        }
    }
}

/**
 * Маршруты сайта.
 *
 * Роутер простейший: главная, текстовые страницы из подвала и адрес
 * с наклейки у кассы. Старые адреса витрины (/cart, /orders) никуда
 * специально не ведут — неизвестный путь показывает главную.
 */
object Nav {
    private val base = WebConfig.BASE_PATH.trimEnd('/')

    var path by mutableStateOf(window.location.pathname)
        private set

    /** Текстовая страница из подвала: «О проекте», «Тарифы» и остальные. */
    val page: Page?
        get() = Page.bySlug(path.trimEnd('/').substringAfterLast('/'))

    /**
     * Адрес `/q/<токен>` с наклейки у кассы. Выдача по нему теперь
     * подтверждается только в приложении, а сайт объясняет, что делать.
     */
    val onPickupQr: Boolean
        get() = path.trim('/').split('/').let { parts ->
            val i = parts.indexOf("q")
            i >= 0 && parts.getOrNull(i + 1).isNullOrBlank().not()
        }

    init {
        window.addEventListener("popstate", { path = window.location.pathname })
    }

    fun goHome() = go(WebConfig.BASE_PATH)

    fun goPage(page: Page) = go("$base/${page.slug}")

    /** Секция лендинга: с другой страницы сначала уходим на главную. */
    fun goSection(anchor: String) {
        val onHome = page == null && !onPickupQr
        if (!onHome) go(WebConfig.BASE_PATH, scrollTop = false)
        window.setTimeout({ Anchor.scrollTo(anchor) }, if (onHome) 0 else 60)
    }

    private fun go(target: String, scrollTop: Boolean = true) {
        if (window.location.pathname == target) return
        window.history.pushState(null, "", target)
        path = target
        if (scrollTop) window.scrollTo(0.0, 0.0)
    }
}

/** Сайт — то, что видит обычный посетитель на любом неслужебном адресе. */
@Composable
private fun Storefront() {
    val site = remember {
        SiteState().also {
            it.applyTheme()
            L.apply()
        }
    }

    // Заголовок вкладки попадает в историю браузера, закладки и выдачу поисковиков.
    LaunchedEffect(L.current, Nav.path) {
        document.title = Nav.page?.title() ?: t(
            "Sarqyt App — спасайте еду за треть цены",
            "Sarqyt App — тағамды үштен бір бағаға құтқарыңыз",
            "Sarqyt App — save good food for a third of the price",
        )
    }

    // Тот же живой фон, что и на партнёрском сайте: это один продукт.
    Div({ classes(PSS.page) }) {
        Ambience()

        Div({ classes(PSS.content) }) {
            Header(site)

            val page = Nav.page
            when {
                Nav.onPickupQr -> {
                    Main { PickupInApp() }
                    Footer()
                }
                page != null -> {
                    InfoPage(page) { Nav.goHome() }
                    Footer()
                }
                else -> {
                    Main { Landing() }
                    Footer()
                }
            }
        }
    }

    StorageNotice()
}
