package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.api.AdminComingSoonItem
import com.sarqyt.api.ComingSoonUpsertRequest
import com.sarqyt.model.Category
import com.sarqyt.model.City
import com.sarqyt.model.ComingSoonVenue
import com.sarqyt.web.i18n.t
import com.sarqyt.web.i18n.title
import com.sarqyt.web.partner.PS
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

/**
 * «Скоро в Sarqyt» — витринное обещание, которым управляет человек.
 *
 * Раньше список был зашит в приложение, и снять вывеску отменившегося
 * заведения можно было только релизом. Здесь строка появляется и уходит
 * в тот же день: покупатели видят изменение при следующем открытии
 * витрины, обновлять приложение не нужно.
 */
@Composable
fun AdminComingSoonScreen(store: AdminStore) {
    var id by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var city by remember { mutableStateOf(City.DEFAULT.id) }
    var category by remember { mutableStateOf(Category.COFFEE) }
    var address by remember { mutableStateOf("") }
    var logo by remember { mutableStateOf("") }
    var published by remember { mutableStateOf(true) }
    var point by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var geocoding by remember { mutableStateOf(false) }
    var geocodedName by remember { mutableStateOf("") }

    val validId = id.matches(Regex("[a-zA-Z0-9_-]{1,80}"))
    val ready = validId && name.isNotBlank() && point != null && !store.comingSoonSaving

    fun reset() {
        id = ""; name = ""; address = ""; logo = ""; published = true
        point = null; geocodedName = ""
    }

    Section {
        H1({ classes(PS.h1) }) { Text(t("Скоро в Sarqyt", "Жақында Sarqyt-та", "Coming soon to Sarqyt")) }
        P({ classes(PS.sub) }) {
            Text(
                t(
                    "Заведения, с которыми договорились, но боксов у них ещё нет. Блок показывается под витриной и исчезает сам, когда заведение появляется в каталоге.",
                    "Келісілген, бірақ бокстары әлі жоқ мекемелер. Блок витринаның астында көрсетіледі және мекеме каталогта пайда болғанда өзі жоғалады.",
                    "Venues you have agreed with that have no boxes yet. The block sits under the storefront and disappears once the venue shows up in the catalog.",
                ),
            )
        }

        Div({ classes(PS.card, PS.cardTight); style { property("margin-bottom", "14px") } }) {
            Div({ classes(PS.rowTitle) }) { Text(t("Новая строка", "Жаңа жол", "New entry")) }

            SoonField(t("Код строки: латиница, цифры, дефис", "Жол коды: латын, сандар, дефис", "Entry code: Latin letters, digits, hyphen"), id) { id = it }
            SoonField(t("Название", "Атауы", "Name"), name) { name = it }

            SoonLabel(t("Город", "Қала", "City"))
            Div({ classes(PS.chips) }) {
                City.ALL.forEach { c ->
                    Button({
                        if (c.id == city) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                        onClick { city = c.id; point = null; geocodedName = "" }
                    }) { Text(c.name) }
                }
            }

            SoonLabel(t("Категория", "Санат", "Category"))
            Div({ classes(PS.chips) }) {
                Category.entries.filter { it != Category.ALL }.forEach { c ->
                    Button({
                        if (c == category) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                        onClick { category = c }
                    }) { Text(c.title()) }
                }
            }

            SoonField(
                t("Адрес или ссылка с карты", "Мекенжай немесе картадан сілтеме", "Address or map link"),
                address,
            ) { address = it; point = null; geocodedName = "" }

            // Координаты руками не набирают: по ним обещание снимается,
            // когда заведение приезжает в каталог, и промах в квартал
            // оставил бы вывеску висеть рядом с живой карточкой.
            Button({
                classes(PS.btn, PS.btnGhost)
                style { property("margin-top", "8px") }
                if (geocoding || address.isBlank()) attr("disabled", "")
                onClick {
                    geocoding = true
                    geocodedName = ""
                    store.geocode(city, address.trim()) { result ->
                        geocoding = false
                        if (result.found) {
                            point = result.lat to result.lng
                            geocodedName = result.displayName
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
                    if (geocoding) t("Проверяем…", "Тексерудеміз…", "Checking…")
                    else t("Проверить на карте", "Картада тексеру", "Check on the map"),
                )
            }

            if (geocodedName.isNotBlank()) {
                Div({
                    style {
                        property("margin-top", "8px"); property("font-size", "13px")
                        property("opacity", if (geocodedName == NOT_FOUND) "0.75" else "1")
                    }
                }) {
                    Text(
                        if (geocodedName == NOT_FOUND) {
                            t(
                                "Не нашли такого места. Уточните улицу и дом или вставьте ссылку с карты.",
                                "Мұндай орын табылмады. Көше мен үйді нақтылаңыз немесе картадан сілтеме қойыңыз.",
                                "No such place found. Refine the street and building, or paste a map link.",
                            )
                        } else {
                            t("Нашли: ", "Табылды: ", "Found: ") + geocodedName
                        },
                    )
                }
            }

            SoonField(
                t("Логотип · необязательно (ключ в приложении)", "Логотип · міндетті емес", "Logo key · optional"),
                logo,
            ) { logo = it }
            P({
                style { property("margin-top", "6px"); property("font-size", "13px"); property("opacity", "0.7") }
            }) {
                Text(
                    t(
                        "Пусто — карточка нарисует первую букву названия. Готовый логотип в приложении один: ",
                        "Бос болса — карточка атаудың бірінші әрпін салады. Қосымшадағы дайын логотип біреу: ",
                        "Leave empty and the card draws the first letter of the name. One logo ships with the app: ",
                    ) + ComingSoonVenue.FLASK_LOGO,
                )
            }

            Div({ style { property("margin-top", "12px") } }) {
                Input(InputType.Checkbox) {
                    checked(published)
                    onChange { published = it.value }
                }
                Span({ style { property("margin-left", "8px") } }) {
                    Text(
                        if (published) t("Показывать покупателям", "Сатып алушыларға көрсету", "Show to customers")
                        else t("Скрыто: строка сохранится, но её не увидят", "Жасырын: жол сақталады, бірақ көрінбейді", "Hidden: saved but not shown"),
                    )
                }
            }

            Div({ style { property("margin-top", "12px") } }) {
                Button({
                    classes(PS.btn, PS.btnPrimary)
                    if (!ready) attr("disabled", "")
                    onClick {
                        val p = point ?: return@onClick
                        store.saveComingSoon(
                            ComingSoonUpsertRequest(
                                id = id.trim(), name = name.trim(), city = city,
                                address = address.trim(), lat = p.first, lng = p.second,
                                category = category, logo = logo.trim().ifBlank { null },
                                published = published,
                            ),
                        ) { reset() }
                    }
                }) {
                    Text(
                        if (store.comingSoonSaving) t("Сохраняем…", "Сақталуда…", "Saving…")
                        else t("Добавить", "Қосу", "Add"),
                    )
                }
                if (point == null) {
                    Span({ style { property("margin-left", "10px"); property("font-size", "13px"); property("opacity", "0.7") } }) {
                        Text(t("Сначала проверьте адрес на карте", "Алдымен мекенжайды картадан тексеріңіз", "Check the address on the map first"))
                    }
                }
            }
        }

        if (store.comingSoon.isEmpty()) {
            Div({ classes(PS.card, PS.cardTight) }) {
                Div({ classes(PS.rowSub) }) {
                    Text(
                        t(
                            "Список пуст — блок «Скоро в Sarqyt» в приложении не показывается.",
                            "Тізім бос — қосымшада «Жақында Sarqyt-та» блогы көрсетілмейді.",
                            "The list is empty — the app does not show the block at all.",
                        ),
                    )
                }
            }
        } else {
            store.comingSoon.forEach { item -> SoonRow(store, item) }
        }
    }
}

@Composable
private fun SoonRow(store: AdminStore, item: AdminComingSoonItem) {
    val venue = item.venue
    Div({ classes(PS.card, PS.cardTight); style { property("margin-bottom", "10px") } }) {
        Div({ classes(PS.rowTitle) }) { Text(venue.name) }
        Div({ classes(PS.rowSub) }) { Text("${City.ALL.find { it.id == venue.city }?.name ?: venue.city} · ${venue.address}") }

        Div({ style { property("margin-top", "8px"); property("font-size", "13px"); property("opacity", "0.75") } }) {
            Text(
                when {
                    item.liveInCatalog -> t(
                        "Заведение уже в каталоге — покупателям эта строка не показывается.",
                        "Мекеме каталогта бар — бұл жол сатып алушыларға көрсетілмейді.",
                        "Already in the catalog — customers do not see this entry.",
                    )
                    !item.published -> t("Скрыто вручную.", "Қолмен жасырылған.", "Hidden manually.")
                    else -> t("Показывается покупателям.", "Сатып алушыларға көрсетіледі.", "Visible to customers.")
                },
            )
        }

        Div({ style { property("margin-top", "10px") } }) {
            Button({
                classes(PS.btn, PS.btnGhost)
                onClick {
                    store.saveComingSoon(
                        ComingSoonUpsertRequest(
                            id = venue.id, name = venue.name, city = venue.city,
                            address = venue.address, lat = venue.lat, lng = venue.lng,
                            category = venue.category, logo = venue.logo,
                            published = !item.published, sortOrder = item.sortOrder,
                        ),
                    )
                }
            }) {
                Text(
                    if (item.published) t("Скрыть", "Жасыру", "Hide")
                    else t("Показать", "Көрсету", "Show"),
                )
            }
            Button({
                classes(PS.btn, PS.btnGhost)
                style { property("margin-left", "8px") }
                onClick { store.deleteComingSoon(venue.id) }
            }) { Text(t("Удалить", "Жою", "Delete")) }
        }
    }
}

@Composable
private fun SoonLabel(text: String) {
    Div({
        style {
            property("margin-top", "12px"); property("font-size", "13px"); property("opacity", "0.7")
        }
    }) { Text(text) }
}

@Composable
private fun SoonField(placeholder: String, value: String, onChange: (String) -> Unit) {
    Input(InputType.Text) {
        classes(AS.search)
        style { property("width", "100%"); property("margin-top", "8px") }
        attr("placeholder", placeholder)
        attr("aria-label", placeholder)
        value(value)
        onInput { onChange(it.value) }
    }
}

private const val NOT_FOUND = " not-found"
