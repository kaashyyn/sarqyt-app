package com.sarqyt.web.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sarqyt.web.net.WebApi
import com.sarqyt.web.partner.PS
import org.jetbrains.compose.web.dom.Div

private enum class Probe { CHECKING, PANEL, NOT_PANEL }

/**
 * Развилка на неизвестном адресе: панель здесь или просто опечатка в URL.
 *
 * Секретный сегмент нельзя зашить в бандл — его прочтут все, кто откроет
 * исходники страницы, и прятать адрес станет незачем. Поэтому сайт
 * спрашивает у сервера: «по этому пути панель?». Ответ «да» получает
 * только тот, кто уже знает секрет, а без пароля он всё равно бесполезен.
 *
 * Пока ответа нет — пустой экран, а не форма входа: иначе любая опечатка
 * в адресе показывала бы посетителю, что панель вообще существует.
 * Ответ «нет» отдаёт управление витрине, как на любом другом чужом пути.
 */
@Composable
fun AdminGate(slug: String, fallback: @Composable () -> Unit) {
    var probe by remember(slug) { mutableStateOf(Probe.CHECKING) }

    LaunchedEffect(slug) {
        probe = if (WebApi(adminSlug = slug).adminExists()) Probe.PANEL else Probe.NOT_PANEL
    }

    when (probe) {
        // Фон в цвет темы: белая вспышка на пару сотен миллисекунд заметнее,
        // чем кажется, особенно ночью с телефона.
        Probe.CHECKING -> Div({ classes(PS.page) })
        Probe.PANEL -> AdminApp(slug)
        Probe.NOT_PANEL -> fallback()
    }
}
