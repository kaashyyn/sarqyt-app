package com.sarqyt.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.web.i18n.t
import kotlinx.browser.localStorage
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Text
import org.w3c.dom.get
import org.w3c.dom.set

private const val STORAGE_NOTICE_KEY = "sq.storage-notice.v1"

/** Уведомление о техническом localStorage; рекламных cookie и трекеров на сайте нет. */
@Composable
fun StorageNotice() {
    var visible by remember { mutableStateOf(localStorage[STORAGE_NOTICE_KEY] != "accepted") }
    if (!visible) return

    Div({
        style {
            property("position", "fixed")
            property("left", "16px")
            property("right", "16px")
            property("bottom", "16px")
            property("z-index", "10000")
            property("max-width", "760px")
            property("margin", "0 auto")
            property("padding", "18px")
            property("border", "1px solid rgba(52,211,153,.28)")
            property("border-radius", "22px")
            property("background", "rgba(6,24,18,.96)")
            property("box-shadow", "0 18px 60px rgba(0,0,0,.34)")
            property("backdrop-filter", "blur(18px)")
            property("color", "#e8f5ef")
            property("font-size", "14px")
            property("line-height", "1.55")
        }
    }) {
        Div {
            Text(t(
                "Сайт сохраняет в браузере только технические данные: язык, город, тему и корзину. Рекламных cookie и сторонних трекеров нет. ",
                "Сайт браузерде тек техникалық деректерді сақтайды: тіл, қала, тақырып және себет. Жарнамалық cookie мен бөгде трекерлер жоқ. ",
                "This site stores only technical data in your browser: language, city, theme and cart. There are no advertising cookies or third-party trackers. ",
            ))
            A(legalPage("privacy"), { style { property("color", "#34d399") } }) {
                Text(t("Подробнее", "Толығырақ", "Learn more"))
            }
        }
        Button({
            onClick {
                localStorage[STORAGE_NOTICE_KEY] = "accepted"
                visible = false
            }
            style {
                property("margin-top", "14px")
                property("padding", "10px 18px")
                property("border", "0")
                property("border-radius", "14px")
                property("background", "#34d399")
                property("color", "#04140f")
                property("font-weight", "800")
                property("cursor", "pointer")
            }
        }) { Text(t("Понятно", "Түсінікті", "Got it")) }
    }
}
