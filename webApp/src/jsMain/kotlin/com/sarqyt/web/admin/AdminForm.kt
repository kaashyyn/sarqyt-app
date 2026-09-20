package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.model.Category
import com.sarqyt.model.City
import com.sarqyt.model.MapLink
import com.sarqyt.web.i18n.t
import com.sarqyt.web.i18n.title
import com.sarqyt.web.partner.PS
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.Text

/*
 * Элементы форм панели: заведение и строка «Скоро в Sarqyt» заполняются
 * одними и теми же полями, и выглядеть они должны одинаково.
 */

/** Подпись над группой полей. */
@Composable
internal fun FormLabel(text: String) {
    Div({
        style {
            property("margin-top", "12px")
            property("font-size", "13px")
            property("opacity", "0.7")
        }
    }) { Text(text) }
}

/** Однострочное поле; подсказка внутри служит ему и подписью для скринридера. */
@Composable
internal fun FormField(placeholder: String, value: String, onChange: (String) -> Unit) {
    Input(InputType.Text) {
        classes(AS.search)
        style { property("width", "100%"); property("margin-top", "8px") }
        attr("placeholder", placeholder)
        attr("aria-label", placeholder)
        value(value)
        onInput { onChange(it.value) }
    }
}

/** Выбор города плашками. */
@Composable
internal fun CityChips(selected: String, onSelect: (String) -> Unit) {
    Div({ classes(PS.chips) }) {
        City.ALL.forEach { c ->
            Button({
                if (c.id == selected) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                onClick { onSelect(c.id) }
            }) { Text(c.name) }
        }
    }
}

/** Выбор категории плашками; «Все» — фильтр витрины, а не категория заведения. */
@Composable
internal fun CategoryChips(selected: Category, onSelect: (Category) -> Unit) {
    Div({ classes(PS.chips) }) {
        Category.entries.filter { it != Category.ALL }.forEach { c ->
            Button({
                if (c == selected) classes(PS.chip, PS.chipOn) else classes(PS.chip)
                onClick { onSelect(c) }
            }) { Text(c.title()) }
        }
    }
}

/**
 * Адрес заведения и точка, найденная по нему на карте.
 *
 * Координаты руками не набирают: по ним заведение стоит на карте,
 * а обещание «Скоро в Sarqyt» снимается, когда оно приезжает в каталог, —
 * промах в квартал оставил бы вывеску висеть рядом с живой карточкой.
 * Поэтому точка есть только после проверки и пропадает при любой правке
 * адреса или города.
 */
@Stable
internal class PlaceCheck {
    var address by mutableStateOf("")
        private set

    /** Найденная точка. Пока её нет — сохранять нечего. */
    var point by mutableStateOf<MapLink.Point?>(null)
        private set

    var checking by mutableStateOf(false)
        private set

    /** Что нашёл геокодер; пусто — ещё не искали. */
    private var foundName by mutableStateOf("")

    var notFound by mutableStateOf(false)
        private set

    fun edit(newAddress: String) {
        address = newAddress
        forget()
    }

    /** Адрес остаётся, но найденная точка к нему больше не относится — например, сменился город. */
    fun forget() {
        point = null
        foundName = ""
        notFound = false
    }

    fun clear() = edit("")

    fun check(store: AdminStore, city: String) {
        checking = true
        forget()
        store.geocode(city, address.trim()) { result ->
            checking = false
            if (!result.found) {
                notFound = true
                return@geocode
            }
            point = MapLink.Point(result.lat, result.lng)
            foundName = result.displayName
            // Ссылка в поле адреса — способ показать место, а не
            // адрес для витрины: её покупателю читать нечем.
            if (address.trim().startsWith("http") && result.displayName.isNotBlank()) {
                address = result.displayName
            }
        }
    }

    /** Итог проверки для человека; `null` — проверки не было. */
    fun outcome(): String? = when {
        notFound -> t(
            "Не нашли такого места. Уточните улицу и дом или вставьте ссылку с карты.",
            "Мұндай орын табылмады. Көше мен үйді нақтылаңыз немесе картадан сілтеме қойыңыз.",
            "No such place found. Refine the street and building, or paste a map link.",
        )
        foundName.isNotBlank() -> t("Нашли: ", "Табылды: ", "Found: ") + foundName
        else -> null
    }
}

@Composable
internal fun rememberPlaceCheck(): PlaceCheck = remember { PlaceCheck() }

/** Поле адреса, кнопка «Проверить на карте» и что она нашла. */
@Composable
internal fun AddressCheck(store: AdminStore, city: String, place: PlaceCheck) {
    FormField(
        t("Адрес или ссылка с карты", "Мекенжай немесе картадан сілтеме", "Address or map link"),
        place.address,
    ) { place.edit(it) }

    Button({
        classes(PS.btn, PS.btnGhost)
        style { property("margin-top", "8px") }
        if (place.checking || place.address.isBlank()) attr("disabled", "")
        onClick { place.check(store, city) }
    }) {
        Text(
            if (place.checking) t("Проверяем…", "Тексерудеміз…", "Checking…")
            else t("Проверить на карте", "Картада тексеру", "Check on the map"),
        )
    }

    val outcome = place.outcome() ?: return
    Div({
        style {
            property("margin-top", "8px")
            property("font-size", "13px")
            property("opacity", if (place.notFound) "0.75" else "1")
        }
    }) { Text(outcome) }
}
