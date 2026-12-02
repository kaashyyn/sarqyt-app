package com.sarqyt.ui.screen

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.theme.Sq
import com.sarqyt.ui.theme.SqMedium

/** Какая кнопка сейчас ждёт ответа провайдера — на ней крутится индикатор. */
enum class SocialPending { NONE, APPLE, GOOGLE }

/**
 * Кнопки «Вход с Apple» и «Войти через Google» под входом по почте.
 *
 * Оформление — по правилам самих провайдеров: Apple — чёрная кнопка
 * с белым логотипом, Google — белая с цветной «G» и серой рамкой.
 * Своими цветами их красить нельзя: на ревью App Store кнопку Apple
 * не в фирменном виде отклоняют.
 *
 * Apple стоит первой: правило App Store 4.8 требует, чтобы она была
 * не менее заметной, чем вход через Google.
 */
@Composable
fun SocialSignInButtons(
    onApple: (() -> Unit)?,
    onGoogle: (() -> Unit)?,
    pending: SocialPending,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    if (onApple == null && onGoogle == null) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OrDivider()
        if (onApple != null) {
            ProviderButton(
                text = t("Вход с Apple", "Apple арқылы кіру", "Sign in with Apple"),
                logo = AppleLogo,
                container = Color.Black,
                content = Color.White,
                border = null,
                loading = pending == SocialPending.APPLE,
                enabled = enabled,
                onClick = onApple,
            )
        }
        if (onGoogle != null) {
            ProviderButton(
                text = t("Войти через Google", "Google арқылы кіру", "Sign in with Google"),
                logo = GoogleLogo,
                container = Color.White,
                content = Color(0xFF1F1F1F),
                border = Color(0xFFDADCE0),
                loading = pending == SocialPending.GOOGLE,
                enabled = enabled,
                onClick = onGoogle,
            )
        }
    }
}

@Composable
private fun ProviderButton(
    text: String,
    logo: ImageVector,
    container: Color,
    content: Color,
    border: Color?,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    var modifier = Modifier
        .fillMaxWidth()
        .height(52.dp)
        .clip(Sq.Shape)
        .background(container)
    if (border != null) modifier = modifier.border(1.dp, border, Sq.Shape)
    Row(
        modifier
            .clickable(enabled = enabled && !loading, onClick = onClick)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(color = content, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        } else {
            Image(logo, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(text, color = content, fontSize = 16.sp, fontWeight = SqMedium)
        }
    }
}

@Composable
private fun OrDivider() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).height(1.dp).background(Sq.Field))
        Text(
            t("или", "немесе", "or"),
            color = Sq.Muted, fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        Box(Modifier.weight(1f).height(1.dp).background(Sq.Field))
    }
}

private fun logo(viewport: Float, vararg paths: Pair<Color, String>): ImageVector =
    ImageVector.Builder(
        defaultWidth = 20.dp, defaultHeight = 20.dp,
        viewportWidth = viewport, viewportHeight = viewport,
    ).apply {
        for ((color, d) in paths) addPath(pathData = addPathNodes(d), fill = SolidColor(color))
    }.build()

private val AppleLogo: ImageVector by lazy {
    logo(
        24f,
        Color.White to "M12.152 6.896c-.948 0-2.415-1.078-3.96-1.04-2.04.027-3.91 1.183-4.961 3.014-2.117 3.675-.546 " +
            "9.103 1.519 12.09 1.013 1.454 2.208 3.09 3.792 3.039 1.52-.065 2.09-.987 3.935-.987 1.831 0 2.35.987 " +
            "3.96.948 1.637-.026 2.676-1.48 3.676-2.948 1.156-1.688 1.636-3.325 1.662-3.415-.039-.013-3.182-1.221-" +
            "3.22-4.857-.026-3.04 2.48-4.494 2.597-4.559-1.429-2.09-3.623-2.324-4.39-2.376-2-.156-3.675 1.09-4.61 " +
            "1.09zM15.53 3.83c.843-1.012 1.4-2.427 1.245-3.83-1.207.052-2.662.805-3.532 1.818-.78.896-1.454 " +
            "2.338-1.273 3.714 1.338.104 2.715-.688 3.559-1.701",
    )
}

private val GoogleLogo: ImageVector by lazy {
    logo(
        48f,
        Color(0xFFEA4335) to "M24 9.5c3.54 0 6.71 1.22 9.21 3.6l6.85-6.85C35.9 2.38 30.47 0 24 0 14.62 0 6.51 5.38 " +
            "2.56 13.22l7.98 6.19C12.43 13.72 17.74 9.5 24 9.5z",
        Color(0xFF4285F4) to "M46.98 24.55c0-1.57-.15-3.09-.38-4.55H24v9.02h12.94c-.58 2.96-2.26 5.48-4.78 " +
            "7.18l7.73 6c4.51-4.18 7.09-10.36 7.09-17.65z",
        Color(0xFFFBBC05) to "M10.53 28.59c-.48-1.45-.76-2.99-.76-4.59s.27-3.14.76-4.59l-7.98-6.19C.92 16.46 0 " +
            "20.12 0 24c0 3.88.92 7.54 2.56 10.78l7.97-6.19z",
        Color(0xFF34A853) to "M24 48c6.48 0 11.93-2.13 15.89-5.81l-7.73-6c-2.15 1.45-4.92 2.3-8.16 2.3-6.26 " +
            "0-11.57-4.22-13.47-9.91l-7.98 6.19C6.51 42.62 14.62 48 24 48z",
    )
}
