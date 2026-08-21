package com.sarqyt.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Значки городов для списка выбора.
 *
 * Раньше в плитке стояла монограмма — «Ал», «Ас», «Шы», «Қа». Две буквы в
 * приглушённом сером читались как заглушка: город узнавался только по подписи
 * рядом, а сама плитка не несла ничего. Здесь у каждого города свой силуэт —
 * то, чем город и опознают: горы Алматы, высотки Астаны с шаром Байтерека,
 * южное солнце Шымкента, заводские трубы Қарағанды.
 *
 * Иконок такого смысла в Material нет, поэтому они нарисованы здесь же — в той
 * же сетке 24×24 и той же плотностью штриха, что и [SqIcons], чтобы в одном
 * списке они не выбивались из общего набора.
 */
object CityIcons {

    /** Алматы: хребет Заилийского Алатау над городом. */
    val Mountains: ImageVector by lazy {
        cityIcon("M1 20L9 7l4.5 7l2-3L23 20z")
    }

    /** Астана: правый берег — высотки и шар Байтерека посередине. */
    val Skyline: ImageVector by lazy {
        cityIcon(
            "M2.6 20v-7.6h4.6V20z",
            "M16.8 20v-9.6h4.6V20z",
            "M12 2.2a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5z",
            "M11.2 7h1.6v2.2h-1.6z",
            "M9.2 20V10.2l2.8-1.2l2.8 1.2V20z",
        )
    }

    /** Шымкент: южное солнце. */
    val Sun: ImageVector by lazy {
        cityIcon(
            "M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0-8z",
            "M17 12.85h3.6v-1.7H17z" +
                "M14.93 16.14l2.55 2.54l1.2-1.2l-2.54-2.55z" +
                "M11.15 17v3.6h1.7V17z" +
                "M7.86 14.93l-2.54 2.55l1.2 1.2l2.55-2.54z" +
                "M7 11.15H3.4v1.7H7z" +
                "M9.07 7.86L6.52 5.32l-1.2 1.2l2.54 2.55z" +
                "M12.85 7V3.4h-1.7V7z" +
                "M16.14 9.07l2.54-2.55l-1.2-1.2l-2.55 2.54z",
        )
    }

    /** Қарағанды: заводские корпуса и труба. */
    val Factory: ImageVector by lazy {
        cityIcon(
            "M2.5 20v-8.5L8 14.5v-3l5.5 3V20z",
            "M16.2 20V4.5h2.6V20z",
            "M15.4 3.2h4.2v1.6h-4.2z",
        )
    }

    /** Силуэт города по его идентификатору из `City.ALL`. */
    fun forCity(id: String): ImageVector = when (id) {
        "almaty" -> Mountains
        "astana" -> Skyline
        "shymkent" -> Sun
        "karaganda" -> Factory
        else -> Skyline
    }
}

private fun cityIcon(vararg pathData: String): ImageVector =
    ImageVector.Builder(
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        pathData.forEach { addPath(PathParser().parsePathString(it).toNodes(), fill = SolidColor(Color.Black)) }
    }.build()
