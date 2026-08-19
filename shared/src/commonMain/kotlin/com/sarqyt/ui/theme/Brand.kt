package com.sarqyt.ui.theme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.sarqyt.ui.i18n.t
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Фирменный знак: пакет-сарқыт с листом и белой «s» внутри.
 *
 * Контуры перенесены один в один из `Ic.logoMark()` на сайте
 * (webApp/.../Icons.kt) — знак должен совпадать пиксель в пиксель,
 * иначе шапка приложения и шапка сайта покажут два разных логотипа.
 */
private val BAG_PATH =
        "M48.71 0C47.62 0.04 46.94 0.14 46.1 0.28C45.27 0.43 44.5 0.63 43.7 0.87C42.9 1.11 42.12 1.36 41.31 1.72C40.5 " +
        "2.08 39.83 2.35 38.81 3C37.8 3.65 36.08 4.91 35.22 5.61C34.36 6.31 34.19 6.58 33.65 7.19C33.11 7.8 32.59 8.36 " +
        "31.99 9.25C31.39 10.14 30.55 11.59 30.08 12.52C29.6 13.45 29.4 14.04 29.14 14.8C28.88 15.56 28.7 16.08 28.51 " +
        "17.08C28.32 18.08 28.08 18.77 27.99 20.78C27.9 22.79 28.02 27.72 27.99 29.15C27.96 30.58 29.52 29.3 27.83 " +
        "29.36C26.13 29.42 19.78 29.36 17.82 29.51C15.86 29.66 16.56 29.96 16.08 30.25C15.6 30.54 15.27 30.88 14.96 " +
        "31.22C14.65 31.56 14.41 31.88 14.2 32.31C13.99 32.75 13.81 33.27 13.68 33.83C13.55 34.39 13.57 33.92 13.42 " +
        "35.68C13.27 37.44 12.91 42.79 12.77 44.38C12.62 45.98 12.66 44.09 12.55 45.25C12.44 46.41 12.47 47.37 12.11 " +
        "51.34C11.75 55.31 10.66 65.87 10.37 69.06C10.08 72.25 10.4 70.12 10.37 70.48C10.33 70.84 10.27 70.08 10.16 " +
        "71.24C10.05 72.4 9.98 74.67 9.72 77.44C9.46 80.21 8.81 85.85 8.63 87.88C8.45 89.91 8.67 89.24 8.63 89.62C8.6 " +
        "90 8.53 89.34 8.42 90.16C8.31 90.97 8.01 93.51 7.98 94.51C7.95 95.51 8.08 95.62 8.24 96.14C8.4 96.66 8.73 " +
        "97.26 8.96 97.66C9.19 98.06 9.33 98.25 9.63 98.53C9.93 98.81 10.29 99.1 10.75 99.33C11.21 99.56 -0.3 99.78 " +
        "12.39 99.89C25.08 100 74.2 100.03 86.87 100C99.54 99.97 87.87 99.89 88.4 99.7C88.93 99.51 89.61 99.15 90.03 " +
        "98.85C90.45 98.55 90.68 98.26 90.95 97.88C91.22 97.5 91.47 97.08 91.65 96.57C91.83 96.06 92.77 103.73 92.02 " +
        "94.83C91.27 85.93 88 51.88 87.15 43.18C86.3 34.48 86.97 43.06 86.93 42.64C86.89 42.22 87.04 42.15 86.93 " +
        "40.68C86.82 39.21 86.47 35.21 86.28 33.83C86.09 32.45 86.04 32.86 85.82 32.42C85.6 31.99 85.38 31.63 84.97 " +
        "31.22C84.56 30.81 83.92 30.27 83.39 29.97C82.86 29.67 83.43 29.52 81.76 29.43C80.09 29.34 74.84 29.38 73.39 " +
        "29.43C71.94 29.48 73.24 29.27 73.05 29.7C72.86 30.12 72.62 31.09 72.23 31.98C71.84 32.87 71.1 34.29 70.7 " +
        "35.03C70.3 35.77 70.28 35.81 69.81 36.44C69.34 37.07 68.79 37.91 67.9 38.83C67.01 39.75 65.33 41.23 64.47 " +
        "41.95C63.61 42.67 63.44 42.74 62.73 43.17C62.02 43.6 61.41 44.02 60.23 44.54C59.05 45.06 57.3 45.83 55.67 " +
        "46.32C54.04 46.81 51.85 47.23 50.45 47.48C49.05 47.73 48.59 47.73 47.29 47.8C45.98 47.87 43.94 47.93 42.62 " +
        "47.91C41.3 47.89 39.97 47.74 39.35 47.69C38.73 47.64 39.04 47.67 38.92 47.61C38.8 47.55 38.77 47.85 38.65 " +
        "47.31C38.53 46.77 38.28 45.94 38.21 44.38C38.14 42.82 38.14 39.68 38.21 37.96C38.28 36.24 38.4 35.43 38.65 " +
        "34.05C38.9 32.67 39.59 30.47 39.73 29.7C39.86 28.93 40.41 29.48 39.46 29.43C38.51 29.38 34.98 29.48 34.03 " +
        "29.43C33.08 29.38 33.8 30.5 33.75 29.15C33.7 27.8 33.68 23.09 33.75 21.32C33.82 19.55 33.99 19.32 34.15 " +
        "18.5C34.31 17.68 34.48 17.1 34.73 16.43C34.97 15.76 35.32 15.05 35.62 14.47C35.92 13.89 36.14 13.49 36.52 " +
        "12.95C36.9 12.41 37.26 11.88 37.89 11.21C38.52 10.54 39.41 9.62 40.33 8.94C41.24 8.26 42.56 7.55 43.38 " +
        "7.13C44.2 6.71 44.6 6.62 45.23 6.42C45.86 6.22 46.6 6.06 47.18 5.94C47.76 5.82 48.02 5.76 48.71 5.72C49.4 5.68 " +
        "50.29 5.6 51.32 5.72C52.35 5.84 53.72 6.03 54.9 6.42C56.08 6.81 57.33 7.42 58.38 8.05C59.43 8.68 60.39 9.47 " +
        "61.21 10.18C62.03 10.89 62.12 12.06 63.28 12.33C64.44 12.6 67.21 11.93 68.17 11.81C69.13 11.69 68.85 11.69 " +
        "69.04 11.61C69.23 11.53 69.53 11.82 69.29 11.32C69.05 10.82 68.16 9.39 67.59 8.6C67.02 7.81 66.59 7.3 65.89 " +
        "6.6C65.19 5.9 64.28 5.06 63.39 4.39C62.5 3.72 61.56 3.12 60.56 2.59C59.56 2.06 58.42 1.57 57.41 1.2C56.39 0.83 " +
        "55.27 0.56 54.47 0.37C53.67 0.18 53.58 0.13 52.62 0.07C51.66 0.01 49.8 -0.04 48.71 0Z M69.26 15.12C67.88 15.26 " +
        "64.22 15.72 62.73 15.94C61.24 16.16 61.34 16.18 60.34 16.44C59.34 16.7 57.67 17.21 56.75 17.51C55.83 17.81 " +
        "55.6 17.89 54.8 18.25C54 18.61 52.77 19.22 51.97 19.66C51.17 20.1 50.7 20.4 50.01 20.9C49.32 21.4 48.51 22.05 " +
        "47.84 22.68C47.18 23.31 46.52 24.07 46.02 24.7C45.52 25.33 45.34 25.48 44.85 26.44C44.36 27.4 43.5 29.27 43.06 " +
        "30.46C42.62 31.66 42.44 32.5 42.21 33.61C41.98 34.72 41.81 35.91 41.69 37.09C41.57 38.27 41.48 39.77 41.47 " +
        "40.68C41.46 41.59 41.55 42.23 41.64 42.52C41.73 42.81 41.15 43.48 42.04 42.42C42.93 41.36 45.64 37.68 46.97 " +
        "36.13C48.3 34.58 48.67 34.33 50.01 33.12C51.35 31.91 53.38 30.13 55.01 28.86C56.64 27.59 58.94 26.06 59.8 " +
        "25.51C60.66 24.96 60.11 25.52 60.15 25.57C60.19 25.62 60.84 25.02 60.06 25.78C59.29 26.54 56.94 28.61 55.5 " +
        "30.13C54.06 31.65 52.73 33.29 51.44 34.92C50.15 36.55 48.76 38.47 47.74 39.92C46.73 41.37 45.78 42.91 45.35 " +
        "43.62C44.92 44.33 45.16 44.02 45.17 44.16C45.19 44.29 44.76 44.42 45.44 44.43C46.12 44.44 48.02 44.35 49.25 " +
        "44.21C50.48 44.07 51.81 43.8 52.84 43.58C53.87 43.36 54.6 43.15 55.45 42.87C56.3 42.59 57.12 42.28 57.95 " +
        "41.91C58.78 41.54 59.47 41.24 60.45 40.63C61.43 40.02 62.96 38.93 63.82 38.23C64.68 37.53 64.98 37.21 65.62 " +
        "36.44C66.26 35.67 67.12 34.48 67.68 33.61C68.24 32.74 68.5 32.36 68.96 31.22C69.42 30.08 70.03 28.48 70.42 " +
        "26.76C70.81 25.04 71.13 22.79 71.27 20.89C71.41 18.99 71.31 16.31 71.27 15.34C71.22 14.37 71.33 15.11 71 " +
        "15.07C70.67 15.03 70.64 14.97 69.26 15.12Z"

private val S_PATH =
        "M32.91 85.22Z M49.36 85.84C46.45 85.84 43.58 85.53 40.76 84.91C37.94 84.28 35.65 83.47 33.91 82.48L37.77 " +
        "73.2C39.39 74.15 41.26 74.9 43.38 75.44C45.54 75.98 47.63 76.25 49.67 76.25C51.37 76.25 52.51 76.1 53.09 " +
        "75.81C53.72 75.52 54.03 75.13 54.03 74.63C54.03 74.13 53.68 73.78 52.97 73.57C52.26 73.32 51.33 73.13 50.17 " +
        "73.01C49 72.88 47.72 72.74 46.3 72.57C44.93 72.36 43.54 72.07 42.13 71.7C40.72 71.33 39.43 70.77 38.27 " +
        "70.02C37.11 69.27 36.17 68.27 35.46 67.03C34.76 65.74 34.41 64.12 34.41 62.17C34.41 60.01 35.05 58.06 36.34 " +
        "56.31C37.67 54.57 39.62 53.18 42.19 52.14C44.81 51.06 48.03 50.52 51.85 50.52C54.34 50.52 56.83 50.75 59.32 " +
        "51.2C61.82 51.66 63.96 52.37 65.74 53.32L61.88 62.6C60.13 61.65 58.41 61.01 56.71 60.67C55.05 60.3 53.49 60.11 " +
        "52.04 60.11C50.25 60.11 49.02 60.28 48.36 60.61C47.74 60.94 47.43 61.32 47.43 61.73C47.43 62.23 47.78 62.6 " +
        "48.48 62.85C49.19 63.1 50.13 63.29 51.29 63.41C52.45 63.54 53.72 63.71 55.09 63.91C56.5 64.08 57.89 64.37 " +
        "59.26 64.79C60.67 65.16 61.96 65.72 63.12 66.47C64.29 67.21 65.22 68.23 65.93 69.52C66.63 70.77 66.99 72.36 " +
        "66.99 74.32C66.99 76.35 66.34 78.26 65.06 80.05C63.77 81.79 61.82 83.2 59.2 84.28C56.58 85.32 53.3 85.84 49.36 " +
        "85.84Z"

private var cachedMark: ImageVector? = null

val SarqytLogoMark: ImageVector
    get() = cachedMark ?: ImageVector.Builder(
        name = "SarqytLogoMark",
        defaultWidth = 100.dp,
        defaultHeight = 100.dp,
        viewportWidth = 100f,
        viewportHeight = 100f,
    ).apply {
        addPath(
            pathData = PathParser().parsePathString(BAG_PATH).toNodes(),
            fill = SolidColor(SarqytBrandMark),
            // Вырезы ручки и листа держатся на evenOdd: с nonZero
            // знак заливается сплошным пятном.
            pathFillType = PathFillType.EvenOdd,
        )
        addPath(
            pathData = PathParser().parsePathString(S_PATH).toNodes(),
            fill = SolidColor(Color.White),
        )
    }.build().also { cachedMark = it }

/**
 * Локап из шапки сайта: знак вплотную к слову «arqyt App».
 *
 * Первую букву названия рисует сам знак, поэтому слово начинается
 * с «arqyt» — вслух это читалось бы как «аркыт», и для голосового
 * доступа рядом лежит полное имя в contentDescription знака.
 *
 * @param subtitle показывать разрядку «СПАСИ ЕДУ · QAZAQSTAN» под словом
 * @param onBrand локап лежит на зелёной плашке: слово белое, потому что
 *   зелёный градиент на зелёном фоне не читается вовсе
 */
@Composable
fun SarqytWordmark(
    modifier: Modifier = Modifier,
    fontSize: Int = 25,
    subtitle: Boolean = true,
    onBrand: Boolean = false,
) {
    val isDark = LocalDarkTheme.current
    // Слово залито тем же градиентом, что и на сайте: мята → изумруд.
    val wordBrush = remember(onBrand) {
        if (onBrand) SolidColor(Color.White)
        else Brush.linearGradient(listOf(SarqytMint, SarqytGreen, SarqytGreenDark))
    }
    val markSize = (fontSize * 1.744f).dp

    Column(modifier = modifier) {
        Row {
            Box(
                modifier = Modifier
                    // `align-items: baseline` из макета: знак садится низом
                    // ровно на базовую линию слова. Выравнивание по низу
                    // боксов роняло его на глубину выносных элементов,
                    // и знак наезжал на «arqyt».
                    .alignBy { it.measuredHeight }
                    .size(markSize)
                    // На зелёной плашке пакет цвета #5F9774 сливается с фоном,
                    // поэтому там знак садится на светлый squircle — ровно так
                    // же, как в шапке сайта.
                    .then(
                        if (onBrand) {
                            Modifier
                                .clip(RoundedCornerShape(markSize * 0.28f))
                                .background(Color.White)
                                .padding(markSize * 0.1f)
                        } else {
                            Modifier
                        }
                    ),
            ) {
                Image(
                    imageVector = SarqytLogoMark,
                    contentDescription = "Sarqyt App",
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                // В вебе тут отрицательный отступ: он съедает воздух справа
                // от пакета. Шрифт здесь другой — системный вместо Urbanist,
                // и с тем же −.131em «a» ложилась на бок пакета, поэтому
                // зазор задан положительным и на глаз повторяет макет.
                modifier = Modifier
                    .offset(x = (fontSize * 0.04f).dp)
                    .alignBy(FirstBaseline),
            ) {
                Text(
                    "arqyt App",
                    style = TextStyle(
                        brush = wordBrush,
                        fontSize = fontSize.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-fontSize * 0.055f).sp,
                    ),
                )
                // Акцентная точка леттеринга: та же позиция, что и в CSS —
                // .407em от правого края слова, .111em выше его верха.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-fontSize * 0.407f).dp, y = (-fontSize * 0.111f).dp)
                        .size((fontSize * 0.222f).dp)
                        .clip(CircleShape)
                        .background(if (onBrand) Color.White else SarqytGreenBright),
                )
            }
        }
        if (subtitle) {
            Spacer(Modifier.height(3.dp))
            Text(
                t("СПАСИ ЕДУ · QAZAQSTAN", "ТАҒАМДЫ ҚҰТҚАР · QAZAQSTAN", "SAVE FOOD · QAZAQSTAN"),
                color = if (onBrand) Color.White.copy(alpha = 0.75f)
                    else if (isDark) DarkTextLight else SlateTextLight,
                fontSize = (fontSize * 0.36f).sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (fontSize * 0.1f).sp,
            )
        }
    }
}
