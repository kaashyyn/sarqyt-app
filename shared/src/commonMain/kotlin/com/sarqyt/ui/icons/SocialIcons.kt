package com.sarqyt.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Compact vector marks for the profile's social links. */
object SocialIcons {
    val Instagram: ImageVector by lazy {
        mark(
            "M7 2h10a5 5 0 0 1 5 5v10a5 5 0 0 1-5 5H7a5 5 0 0 1-5-5V7a5 5 0 0 1 5-5zm0 2a3 3 0 0 0-3 3v10a3 3 0 0 0 3 3h10a3 3 0 0 0 3-3V7a3 3 0 0 0-3-3H7z",
            "M12 7a5 5 0 1 1 0 10a5 5 0 1 1 0-10zm0 2a3 3 0 1 0 0 6a3 3 0 1 0 0-6z",
            "M18.5 6.5a1.25 1.25 0 1 1-2.5 0a1.25 1.25 0 1 1 2.5 0z",
        )
    }

    val TikTok: ImageVector by lazy {
        mark(
            "M14 2h3c.3 2.6 1.8 4.1 4 4.5v3c-1.6-.1-2.9-.6-4-1.5v8a6 6 0 1 1-6-6v3a3 3 0 1 0 3 3V2z",
        )
    }

    val Telegram: ImageVector by lazy {
        mark(
            "M21.6 3.3L2.8 10.6c-.9.4-.9 1.1-.1 1.4l4.8 1.5L18.8 6.4c.5-.3.8-.1.4.3L10 15l-.4 5.1c.5 0 .8-.2 1.1-.5l2.6-2.5 5.3 3.9c.8.5 1.4.2 1.6-.8l3.2-15.5c.3-1.3-.5-1.8-1.8-1.4z",
        )
    }

    val LinkedIn: ImageVector by lazy {
        mark(
            "M6.5 4.5a2 2 0 1 1-4 0a2 2 0 1 1 4 0zM3 8h3v13H3z",
            "M9 8h3v1.8C13 8.4 14.1 8 15.5 8c3.2 0 5 1.9 5 5.5V21h-3v-7c0-2-.7-3-2.2-3-1.7 0-3.3 1-3.3 3v7H9V8z",
        )
    }
}

private fun mark(vararg paths: String): ImageVector = ImageVector.Builder(
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    paths.forEach {
        addPath(PathParser().parsePathString(it).toNodes(), fill = SolidColor(Color.Black))
    }
}.build()
