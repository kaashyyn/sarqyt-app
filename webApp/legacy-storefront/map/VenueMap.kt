package com.sarqyt.web.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.model.Listing
import com.sarqyt.web.AppState
import com.sarqyt.web.Ic
import com.sarqyt.web.Icon
import com.sarqyt.web.S
import com.sarqyt.web.i18n.t
import com.sarqyt.web.tenge
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.delay
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.Img
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import org.w3c.dom.HTMLElement
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Карта заведений на витрине.
 *
 * Раньше адрес бокса был строкой в карточке, и понять, «это по дороге
 * домой или через весь город», можно было только скопировав его в другую
 * карту. Здесь видно сразу: метка с ценой, тап — карточка с кнопкой
 * «Забрать».
 *
 * Тайлы — растровые, от OpenStreetMap: сторонний скрипт в бандл не
 * приходит, и CSP, запрещающая чужие скрипты, остаётся нетронутой.
 */
@Composable
fun VenueMapSection(state: AppState) {
    val listings = remember(state.filtered()) { state.filtered().filter { !it.soldOut } }

    Section({ classes(S.section); id("map") }) {
        Div({ classes(S.railHead) }) {
            Div {
                H2({ classes(S.h2) }) { Text(t("Где забрать", "Қайдан алуға болады", "Where to pick up")) }
                P({ classes(S.sub) }) {
                    Text(
                        if (listings.isEmpty()) {
                            t(
                                "Сегодня на карте пусто — боксы появятся ближе к вечеру",
                                "Бүгін картада бос — бокстар кешке қарай шығады",
                                "The map is empty today — boxes appear closer to the evening",
                            )
                        } else {
                            t(
                                "${listings.size} ${venueWord(listings.size)} рядом. Тяните карту, метка — цена бокса",
                                "Жақын жерде ${listings.size} мекеме. Картаны сүйреңіз, белгі — бокс бағасы",
                                "${listings.size} venues nearby. Drag the map — each pin is a box price",
                            )
                        },
                    )
                }
            }
        }

        VenueMap(state, listings)
    }
}

@Composable
private fun VenueMap(state: AppState, listings: List<Listing>) {
    /**
     * Размер рамки одним состоянием, и работаем с ним явно, без `by`.
     *
     * С двумя делегированными локальными `var`, в которые писала
     * захваченная локальная функция, запись проходила (эффект видел
     * новое значение), а перерисовки не случалось: композиция так и
     * оставалась с нулём, и карта не рисовала ни одного тайла.
     */
    val size = remember { mutableStateOf(0.0 to 0.0) }
    val width = size.value.first
    val height = size.value.second

    var camera by remember { mutableStateOf(ALMATY) }
    var selected by remember { mutableStateOf<Listing?>(null) }

    // Нажатие и перетаскивание — разные вещи, и различает их порог.
    // Без него клик по метке съедался: палец сдвигался на пиксель, карта
    // перерисовывалась, и кнопка под курсором успевала смениться до click.
    var pressedAt by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var lastPoint by remember { mutableStateOf(0.0 to 0.0) }
    var dragging by remember { mutableStateOf(false) }

    // Пока человек сам не тронул карту, она подстраивается под метки.
    // Тронул — остаётся там, куда он её привёл: «показать все» вернёт.
    var owned by remember { mutableStateOf(false) }

    fun measure(node: HTMLElement) {
        val w = node.clientWidth.toDouble()
        val h = node.clientHeight.toDouble()
        if (w > 0 && h > 0 && size.value != w to h) size.value = w to h
    }

    /**
     * Рамка по id, а не по ссылке из `ref`.
     *
     * На `ref` полагаться нельзя: карта приезжала пустой — ни одного
     * тайла в DOM при рамке 1328×448. Замер внутри `ref` случается до
     * того, как браузер разложил элемент, отдаёт нули, и второго шанса
     * нет: слушатель resize держал ту же несостоявшуюся ссылку и молчал
     * даже на настоящем resize.
     */
    fun frameNode(): HTMLElement? = document.getElementById(FRAME_ID) as? HTMLElement

    // Замеряем после раскладки и повторяем, пока не получим ненулевой
    // размер: между вставкой узла и его версткой проходит кадр-другой,
    // а высота рамки задана в vh и зависит от вьюпорта.
    LaunchedEffect(Unit) {
        repeat(MEASURE_TRIES) {
            frameNode()?.let(::measure)
            if (size.value.first > 0) return@LaunchedEffect
            delay(MEASURE_DELAY_MS)
        }
    }

    DisposableEffect(Unit) {
        val onResize: (org.w3c.dom.events.Event) -> Unit = { frameNode()?.let(::measure) }
        window.addEventListener("resize", onResize)
        onDispose { window.removeEventListener("resize", onResize) }
    }

    // Набор меток сменился — новый город или другая категория: показываем
    // их целиком, прежний кадр к ним отношения не имеет.
    LaunchedEffect(listings, width, height) {
        selected = null
        owned = false
        if (width > 0 && listings.isNotEmpty()) camera = fit(listings, width, height)
    }

    val scale = scaleOf(camera.zoom)
    val centerX = worldX(camera.lng, scale)
    val centerY = worldY(camera.lat, scale)
    val originX = centerX - width / 2
    val originY = centerY - height / 2

    /** Сдвинулись ли настолько, что это уже перетаскивание, а не нажатие. */
    fun beyondThreshold(x: Double, y: Double): Boolean {
        val start = pressedAt ?: return false
        val dx = x - start.first
        val dy = y - start.second
        return dx * dx + dy * dy > DRAG_THRESHOLD * DRAG_THRESHOLD
    }

    fun panBy(dx: Double, dy: Double) {
        owned = true
        val nx = centerX - dx
        val ny = (centerY - dy).coerceIn(0.0, scale)
        camera = camera.copy(lat = latAt(ny, scale), lng = lngAt(nx, scale))
    }

    fun zoomTo(zoom: Int, lat: Double = camera.lat, lng: Double = camera.lng) {
        owned = true
        camera = Camera(lat, lng, zoom.coerceIn(MIN_ZOOM, MAX_ZOOM))
    }

    Div({
        id(FRAME_ID)
        if (dragging) classes(MS.frame, MS.frameDragging) else classes(MS.frame)
        onMouseDown { ev ->
            pressedAt = ev.clientX.toDouble() to ev.clientY.toDouble()
            lastPoint = ev.clientX.toDouble() to ev.clientY.toDouble()
        }
        onMouseMove { ev ->
            val x = ev.clientX.toDouble()
            val y = ev.clientY.toDouble()
            if (pressedAt == null) return@onMouseMove
            if (!dragging && !beyondThreshold(x, y)) return@onMouseMove
            dragging = true
            panBy(x - lastPoint.first, y - lastPoint.second)
            lastPoint = x to y
        }
        onMouseUp { pressedAt = null; dragging = false }
        // Курсор ушёл за край с зажатой кнопкой — дальше мы событий не
        // видим, и держать «перетаскивание» бессмысленно.
        onMouseLeave { pressedAt = null; dragging = false }
        onTouchStart { ev ->
            ev.touches.item(0)?.let {
                pressedAt = it.clientX.toDouble() to it.clientY.toDouble()
                lastPoint = it.clientX.toDouble() to it.clientY.toDouble()
            }
        }
        onTouchMove { ev ->
            val touch = ev.touches.item(0) ?: return@onTouchMove
            val x = touch.clientX.toDouble()
            val y = touch.clientY.toDouble()
            if (pressedAt == null) return@onTouchMove
            if (!dragging && !beyondThreshold(x, y)) return@onTouchMove
            dragging = true
            panBy(x - lastPoint.first, y - lastPoint.second)
            lastPoint = x to y
        }
        onTouchEnd { pressedAt = null; dragging = false }
    }) {
        Tiles(camera, originX, originY, width, height, dark = state.theme == "dark")

        if (width > 0) {
            Pins(
                listings = listings,
                zoom = camera.zoom,
                originX = originX,
                originY = originY,
                scale = scale,
                width = width,
                height = height,
                selectedId = selected?.id,
                onSelect = { selected = it },
                onCluster = { lat, lng -> zoomTo(camera.zoom + 2, lat, lng) },
                onClusterAtMax = { selected = it },
            )
        }

        Div({ classes(MS.controls) }) {
            Button({
                classes(MS.ctrl)
                attr("aria-label", t("Приблизить", "Жақындату", "Zoom in"))
                if (camera.zoom >= MAX_ZOOM) attr("disabled", "")
                onClick { zoomTo(camera.zoom + 1) }
            }) { Text("+") }
            Button({
                classes(MS.ctrl)
                attr("aria-label", t("Отдалить", "Алыстату", "Zoom out"))
                if (camera.zoom <= MIN_ZOOM) attr("disabled", "")
                onClick { zoomTo(camera.zoom - 1) }
            }) { Text("−") }
            if (owned && listings.isNotEmpty()) {
                Button({
                    classes(MS.ctrl, MS.ctrlWide)
                    onClick {
                        camera = fit(listings, width, height)
                        owned = false
                    }
                }) { Text(t("Все", "Барлығы", "All")) }
            }
        }

        selected?.let { venue ->
            Callout(state, venue) { selected = null }
        }

        Div({ classes(MS.credit) }) {
            Text("© ")
            A("https://www.openstreetmap.org/copyright", {
                classes(MS.creditLink)
                attr("target", "_blank")
                attr("rel", "noopener noreferrer")
            }) { Text("OpenStreetMap") }
        }

        // Плашка, а не штора на всю рамку. Раньше пустое состояние висело
        // с `inset: 0` и непрозрачным фоном — то есть карта скрывалась
        // ровно тогда, когда она сама по себе и есть весь смысл раздела:
        // человек хочет видеть район, даже если боксы появятся к вечеру.
        if (listings.isEmpty()) {
            Div({ classes(MS.emptyBadge) }) {
                Text(
                    t(
                        "Боксов на карте пока нет",
                        "Картада әзірше бокс жоқ",
                        "No boxes on the map yet",
                    ),
                )
            }
        }
    }
}

/** Растровые тайлы OSM. Ровно те, что попадают в кадр, плюс кольцо про запас. */
@Composable
private fun Tiles(
    camera: Camera,
    originX: Double,
    originY: Double,
    width: Double,
    height: Double,
    dark: Boolean,
) {
    if (width <= 0 || height <= 0) return

    val tiles = 1 shl camera.zoom
    val firstX = floor(originX / TILE).toInt()
    val firstY = floor(originY / TILE).toInt()
    val lastX = floor((originX + width) / TILE).toInt()
    val lastY = floor((originY + height) / TILE).toInt()

    Div({
        classes(MS.tiles)
        // Тайлы OSM нарисованы для светлой темы. Инверсия с поворотом
        // тона — дешёвый способ получить тёмную карту: свои тайлы
        // означали бы свой рендер-сервер.
        if (dark) {
            style {
                property("filter", "invert(1) hue-rotate(180deg) brightness(.86) contrast(.92) saturate(.75)")
            }
        }
    }) {
        for (ty in firstY..lastY) {
            if (ty < 0 || ty >= tiles) continue
            for (tx in firstX..lastX) {
                // По горизонтали мир замкнут: за 180-м меридианом идёт тот же.
                val wrapped = ((tx % tiles) + tiles) % tiles
                val left = (tx * TILE - originX).roundToInt()
                val top = (ty * TILE - originY).roundToInt()
                Img("https://tile.openstreetmap.org/${camera.zoom}/$wrapped/$ty.png", "") {
                    classes(MS.tile)
                    attr("loading", "lazy")
                    attr("draggable", "false")
                    attr("aria-hidden", "true")
                    style {
                        property("left", "${left}px")
                        property("top", "${top}px")
                    }
                }
            }
        }
    }
}

/**
 * Метки. Близкие сливаются в кружок с числом: десять булавок в одном
 * квартале — это пятно, по которому не попасть пальцем.
 */
@Composable
private fun Pins(
    listings: List<Listing>,
    zoom: Int,
    originX: Double,
    originY: Double,
    scale: Double,
    width: Double,
    height: Double,
    selectedId: Int?,
    onSelect: (Listing) -> Unit,
    onCluster: (Double, Double) -> Unit,
    onClusterAtMax: (Listing) -> Unit,
) {
    val placed = listings.map { listing ->
        listing to (worldX(listing.lng, scale) - originX to worldY(listing.lat, scale) - originY)
    }.filter { (_, point) ->
        point.first > -80 && point.first < width + 80 && point.second > -60 && point.second < height + 60
    }

    // Сетка вместо честной кластеризации: ячейка размером с метку,
    // и этого хватает, чтобы булавки перестали налезать друг на друга.
    val cells = placed.groupBy { (_, point) ->
        floor(point.first / CELL).toInt() to floor(point.second / CELL).toInt()
    }

    // У самой земли не кластеризуем вовсе: два заведения по одному адресу
    // (а в данных это норма — два бокса одной пекарни) иначе слипались бы
    // в кружок, который уже некуда приближать.
    val clustering = zoom < NO_CLUSTER_ZOOM

    cells.values.forEach { group ->
        val single = group.singleOrNull()
        if (!clustering || single != null || group.any { it.first.id == selectedId }) {
            group.forEach { (listing, point) ->
                Button({
                    if (listing.id == selectedId) classes(MS.pin, MS.pinOn) else classes(MS.pin)
                    style {
                        property("left", "${point.first.roundToInt()}px")
                        property("top", "${point.second.roundToInt()}px")
                    }
                    attr("aria-label", "${listing.name}, ${listing.price.tenge()}")
                    onClick { onSelect(listing) }
                }) { Text(listing.price.tenge()) }
            }
        } else {
            val centerPoint = group.map { it.second }.let { points ->
                points.sumOf { it.first } / points.size to points.sumOf { it.second } / points.size
            }
            val centerLat = group.sumOf { it.first.lat } / group.size
            val centerLng = group.sumOf { it.first.lng } / group.size
            Button({
                classes(MS.cluster)
                style {
                    property("left", "${centerPoint.first.roundToInt()}px")
                    property("top", "${centerPoint.second.roundToInt()}px")
                }
                attr("aria-label", t("Показать ${group.size} заведения", "${group.size} мекемені көрсету", "Show ${group.size} venues"))
                onClick {
                    // Ближе некуда — вместо бессмысленного приближения
                    // открываем первое из заведений группы.
                    if (zoom >= MAX_ZOOM) onClusterAtMax(group.first().first)
                    else onCluster(centerLat, centerLng)
                }
            }) { Text(group.size.toString()) }
        }
    }
}

/** С этого зума метки показываются поштучно, как бы близко ни стояли. */
private const val NO_CLUSTER_ZOOM = 16

/** Ячейка кластеризации: примерно размер метки, чтобы они не налезали. */
private const val CELL = 64.0

/** Меньше четырёх пикселей — это дрожание руки, а не перетаскивание. */
private const val DRAG_THRESHOLD = 4.0

/** id рамки: по нему её находим для замера, не полагаясь на ref. */
private const val FRAME_ID = "venue-map-frame"

/** Сколько раз пробуем замерить рамку, пока браузер её раскладывает. */
private const val MEASURE_TRIES = 40
private const val MEASURE_DELAY_MS = 50L

/** Карточка выбранного заведения — прямо на карте, без ухода со страницы. */
@Composable
private fun Callout(state: AppState, venue: Listing, onClose: () -> Unit) {
    Div({ classes(MS.callout) }) {
        Img(venue.imageUrl, venue.name) {
            classes(MS.calloutImg)
            attr("loading", "lazy")
        }
        Div({ classes(MS.calloutBody) }) {
            Div({ classes(MS.calloutName) }) { Text(venue.name) }
            Div({ classes(MS.calloutMeta) }) { Text("${venue.address} · ${venue.pickupTime}") }
            Div({ classes(MS.calloutMeta) }) {
                Span({ style { property("color", "inherit") } }) {
                    Text(
                        t(
                            "${venue.price.tenge()} вместо ${venue.oldPrice.tenge()}",
                            "${venue.oldPrice.tenge()} орнына ${venue.price.tenge()}",
                            "${venue.price.tenge()} instead of ${venue.oldPrice.tenge()}",
                        ),
                    )
                }
            }
        }

        val inCart = state.cart.qtyOf(venue.id)
        Button({
            classes(S.btnTake)
            if (inCart >= venue.bagsLeft) attr("disabled", "")
            onClick { state.cart.add(venue) }
        }) {
            Text(
                if (inCart > 0) t("В корзине: $inCart", "Себетте: $inCart", "In cart: $inCart")
                else t("Забрать", "Алу", "Take it"),
            )
            if (inCart == 0) Icon(Ic.arrowRight(14))
        }

        Button({
            classes(MS.calloutClose)
            attr("aria-label", t("Закрыть", "Жабу", "Close"))
            onClick { onClose() }
        }) { Text("×") }
    }
}

/** «1 заведение», «3 заведения», «7 заведений». */
private fun venueWord(count: Int): String {
    if (count % 100 in 11..14) return "заведений"
    return when (count % 10) {
        1 -> "заведение"
        2, 3, 4 -> "заведения"
        else -> "заведений"
    }
}
