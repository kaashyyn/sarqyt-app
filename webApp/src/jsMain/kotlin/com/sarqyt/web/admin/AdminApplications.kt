package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.AdminApplicationDto
import com.sarqyt.api.ApplicationStatus
import com.sarqyt.model.City
import com.sarqyt.model.MapLink
import com.sarqyt.web.i18n.t
import com.sarqyt.web.i18n.title
import com.sarqyt.web.partner.PS
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * Заявки кафе на подключение.
 *
 * До этой вкладки заявки просто копились в базе: форма на партнёрском
 * сайте работала, а прочитать её было неоткуда, и заведение заводили
 * руками через SQL. Одобрение здесь делает три вещи разом — создаёт
 * заведение, привязывает телефон владельца и выдаёт код кабинета.
 */
@Composable
fun ApplicationsScreen(store: AdminStore) {
    var onlyPending by remember { mutableStateOf(true) }

    val list = store.applications.filter { !onlyPending || it.status == ApplicationStatus.PENDING }

    Section {
        H1({ classes(PS.h1) }) { Text(t("Заявки", "Өтінімдер", "Applications")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Заведения, которые хотят подключиться. После одобрения владелец входит в кабинет по своему номеру.",
                    "Қосылғысы келетін мекемелер. Мақұлдағаннан кейін иесі өз нөмірімен кабинетке кіреді.",
                    "Venues asking to join. Once approved, the owner signs in with their own phone number.",
                ),
            )
        }

        Div({ classes(AS.toolbar) }) {
            Button({
                if (onlyPending) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                onClick { onlyPending = !onlyPending }
            }) { Text(t("Только новые", "Тек жаңалары", "Pending only")) }
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick { store.loadApplications() }
            }) { Text(t("Обновить", "Жаңарту", "Refresh")) }
        }

        Div({ classes(AS.gridWide) }) {
            if (list.isEmpty()) {
                Div({ classes(PS.emptyState) }) {
                    Text(t("Заявок нет.", "Өтінім жоқ.", "No applications."))
                }
            } else {
                list.forEach { ApplicationCard(store, it) }
            }
        }
    }
}

@Composable
private fun ApplicationCard(store: AdminStore, app: AdminApplicationDto) {
    var open by remember(app.id) { mutableStateOf(false) }
    /** Адрес для витрины: приезжает из заявки, но правится здесь. */
    var address by remember(app.id) { mutableStateOf(app.address) }
    /** Точка, найденная по адресу. Пока её нет — одобрять нечего. */
    var point by remember(app.id) { mutableStateOf<MapLink.Point?>(null) }
    var imageUrl by remember(app.id) { mutableStateOf("") }
    var geocoding by remember(app.id) { mutableStateOf(false) }
    /** Что вернул геокодер: найденный адрес либо [NOT_FOUND]. */
    var geocodedName by remember(app.id) { mutableStateOf("") }
    var confirmingReject by remember(app.id) { mutableStateOf(false) }

    Div({ classes(PS.card, PS.cardTight) }) {
        Div({ style { property("display", "flex"); property("gap", "10px"); property("align-items", "center") } }) {
            Div({ classes(PS.grow) }) {
                Div({ classes(PS.rowTitle) }) { Text(app.name) }
                Div({ classes(PS.rowSub) }) { Text("${app.city} · ${app.address}") }
            }
            Span({
                classes(
                    PS.tag,
                    when (app.status) {
                        ApplicationStatus.PENDING -> PS.tagActive
                        ApplicationStatus.APPROVED -> PS.tagDone
                        ApplicationStatus.REJECTED -> PS.tagDead
                    },
                )
            }) { Text(app.status.label) }
        }

        Div({ style { property("margin-top", "12px") } }) {
            Kv(t("Контакт", "Байланыс", "Contact"), "${app.contactName} · ${app.phone}")
            // Почта показывается до одобрения, потому что после него
            // менять её будет некому: по этому адресу владелец получает
            // код кабинета, и опечатку видно только здесь.
            Kv(
                t("Почта владельца", "Иесінің поштасы", "Owner email"),
                app.email.ifBlank { t("не указана", "көрсетілмеген", "not specified") },
            )
            Kv(
                t("Категории", "Санаттар", "Categories"),
                app.categories.joinToString(", ") { it.title() }
                    .ifBlank { t("не указаны", "көрсетілмеген", "not specified") },
            )
            Kv(t("БИН/ИИН", "БСН/ЖСН", "Business ID"), app.bin.ifBlank { "—" })
            Kv(t("Заявка", "Өтінім", "Application"), "${app.id} · ${humanTime(app.createdAt)}")
            if (app.comment.isNotBlank()) Kv(t("Комментарий", "Пікір", "Comment"), app.comment)
        }

        if (app.status != ApplicationStatus.PENDING) return@Div

        Div({
            style {
                property("display", "flex")
                property("flex-wrap", "wrap")
                property("gap", "8px")
                property("margin-top", "14px")
            }
        }) {
            if (!open) {
                Button({
                    classes(PS.btn, PS.btnPrimary)
                    onClick { open = true }
                }) { Text(t("Одобрить", "Мақұлдау", "Approve")) }
            }

            if (confirmingReject) {
                Button({
                    classes(PS.btn, PS.btnDanger)
                    onClick {
                        confirmingReject = false
                        store.rejectApplication(app)
                    }
                }) { Text(t("Да, отклонить", "Иә, қабылдамау", "Yes, reject")) }
                Button({
                    classes(PS.btn, PS.btnGhost)
                    onClick { confirmingReject = false }
                }) { Text(t("Нет", "Жоқ", "No")) }
            } else {
                Button({
                    classes(PS.btn, PS.btnGhost)
                    onClick { confirmingReject = true }
                }) { Text(t("Отклонить", "Қабылдамау", "Reject")) }
            }
        }

        if (!open) return@Div

        // На карте заведение должно стоять там, где оно есть, — иначе гость
        // приедет к соседнему дому и вернётся без бокса. Но координаты —
        // забота сервера: человек правит адрес словами и смотрит, что
        // нашлось. По неоднозначному адресу вроде «Абая 1» геокодер
        // уводит в другой район, и увидеть это надо до витрины.
        val ready = point != null

        Div({ style { property("margin-top", "14px") } }) {
            Div({ classes(PS.label) }) { Text(t("Адрес", "Мекенжай", "Address")) }

            Div({
                style {
                    property("display", "flex")
                    property("gap", "8px")
                    property("align-items", "center")
                    property("margin-top", "8px")
                }
            }) {
                Input(InputType.Text) {
                    classes(AS.search)
                    style { property("flex", "1") }
                    attr("placeholder", t("Улица и дом", "Көше және үй", "Street and building"))
                    attr("aria-label", t("Адрес", "Мекенжай", "Address"))
                    value(address)
                    // Правка адреса сбрасывает найденную точку: иначе
                    // заведение встанет там, где стоял прежний адрес.
                    onInput {
                        address = it.value
                        point = null
                        geocodedName = ""
                    }
                }
                A(
                    href = "https://2gis.kz/search/" + encodeURIComponent("${cityName(app.city)}, $address"),
                    attrs = {
                        classes(PS.btn, PS.btnGhost)
                        attr("target", "_blank")
                        attr("rel", "noopener")
                    },
                ) { Text(t("Открыть 2ГИС", "2ГИС-те ашу", "Open 2GIS")) }
            }

            Div({
                style {
                    property("margin-top", "6px")
                    property("font-size", "13px")
                    property("opacity", "0.7")
                }
            }) {
                Text(
                    t(
                        "Можно вставить ссылку с карты — если адреса у заведения нет.",
                        "Мекенжай болмаса — картадан сілтеме қоюға болады.",
                        "You can paste a map link — for venues without a street address.",
                    ),
                )
            }

            Button({
                classes(PS.btn, PS.btnGhost)
                style { property("margin-top", "8px") }
                if (geocoding || address.isBlank()) attr("disabled", "")
                onClick {
                    geocoding = true
                    geocodedName = ""
                    store.geocode(app.city, address.trim()) { result ->
                        geocoding = false
                        if (result.found) {
                            point = MapLink.Point(result.lat, result.lng)
                            geocodedName = result.displayName
                            // Ссылка в поле адреса — это способ показать
                            // место, а не адрес для витрины. Подставляем
                            // вместо неё найденный адрес словами: его
                            // увидит покупатель, и его же можно поправить.
                            if (address.trim().startsWith("http") && result.displayName.isNotBlank()) {
                                address = result.displayName
                            }
                        } else {
                            point = null
                            geocodedName = NOT_FOUND
                        }
                    }
                }
            }) {
                Text(
                    if (geocoding) {
                        t("Проверяем…", "Тексерудеміз…", "Checking…")
                    } else {
                        t("Проверить на карте", "Картада тексеру", "Check on the map")
                    },
                )
            }

            if (geocodedName.isNotBlank()) {
                Div({
                    style {
                        property("margin-top", "8px")
                        property("font-size", "13px")
                        property("line-height", "18px")
                        property("opacity", if (geocodedName == NOT_FOUND) "0.75" else "1")
                    }
                }) {
                    if (geocodedName == NOT_FOUND) {
                        // Короткая ссылка («go.2gis.com/…») координат в себе
                        // не несёт, а развернуть её удаётся не всегда: 2ГИС
                        // отвечает не каждому. Полный адрес из строки
                        // браузера работает всегда — о нём и просим.
                        Text(
                            if (address.trim().startsWith("http")) {
                                t(
                                    "По ссылке место не определилось. Откройте её и скопируйте адрес из строки браузера целиком — в нём есть координаты.",
                                    "Сілтеме бойынша орын анықталмады. Оны ашып, браузер жолындағы мекенжайды толық көшіріңіз — онда координаттар бар.",
                                    "Could not resolve the link. Open it and copy the full address from the browser bar — it carries the coordinates.",
                                )
                            } else {
                                t(
                                    "Не нашли такого места. Уточните улицу и дом или вставьте ссылку с карты.",
                                    "Мұндай орын табылмады. Көше мен үйді нақтылаңыз немесе картадан сілтеме қойыңыз.",
                                    "No such place found. Refine the street and building, or paste a map link.",
                                )
                            },
                        )
                    } else {
                        // Найденный адрес показывается целиком: только по нему
                        // видно, что геокодер понял не тот дом или не тот город.
                        Text(t("Нашли: ", "Табылды: ", "Found: ") + geocodedName)
                    }
                }
            }

            Input(InputType.Text) {
                classes(AS.search)
                style { property("width", "100%"); property("margin-top", "8px") }
                attr("placeholder", t("Ссылка на фото заведения", "Мекеме фотосының сілтемесі", "Venue photo link"))
                attr("aria-label", t("Фото заведения", "Мекеменің фотосы", "Venue photo"))
                value(imageUrl)
                onInput { imageUrl = it.value }
            }

            Div({ style { property("display", "flex"); property("gap", "8px"); property("margin-top", "10px") } }) {
                Button({
                    if (ready) classes(PS.btn, PS.btnPrimary) else classes(PS.btn, PS.btnGhost)
                    if (!ready) attr("disabled", "")
                    onClick {
                        point?.let {
                            store.approveApplication(app, it.lat, it.lng, address.trim(), imageUrl.trim())
                            open = false
                        }
                    }
                }) { Text(t("Подключить заведение", "Мекемені қосу", "Connect the venue")) }
                Button({
                    classes(PS.btn, PS.btnGhost)
                    onClick { open = false }
                }) { Text(t("Отмена", "Болдырмау", "Cancel")) }
            }
        }
    }
}

@Composable
private fun Kv(key: String, value: String) {
    Div({ classes(AS.kv) }) {
        Span({ classes(AS.kvKey) }) { Text(key) }
        Span({ classes(AS.kvVal) }) { Text(value) }
    }
}

/** Город в заявке хранится идентификатором, а искать надо словом. */
private fun cityName(id: String): String =
    City.ALL.find { it.id == id }?.name ?: id

private fun encodeURIComponent(value: String): String =
    js("encodeURIComponent(value)") as String

/** Маркер «геокодер ничего не нашёл» — отличается от пустого ответа. */
private const val NOT_FOUND = "\u0000not-found"
