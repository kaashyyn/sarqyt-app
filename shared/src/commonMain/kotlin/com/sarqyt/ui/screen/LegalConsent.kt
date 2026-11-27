package com.sarqyt.ui.screen

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.i18n.Lang
import com.sarqyt.ui.i18n.LocalLang
import com.sarqyt.ui.i18n.t

/**
 * «Продолжая, вы соглашаетесь с Условиями использования и Политикой
 * конфиденциальности» — со ссылками на sarqytapp.com.
 *
 * Стоит на приветствии под «Вход и регистрация» и на шаге с почтой:
 * при входе по коду сервер записывает, какую редакцию документов человек
 * принял (`terms_version`), — значит, документы должны быть открыты ему
 * до этого, рабочими ссылками, а не просто словами. Того же требуют
 * App Store и Google Play для экранов регистрации.
 *
 * Казахская версия интерфейса ведёт на казахские версии документов
 * (`-kk`), как и подвал сайта.
 */
@Composable
internal fun LegalConsent(textColor: Color, linkColor: Color, modifier: Modifier = Modifier) {
    val kz = LocalLang.current == Lang.KZ
    val terms = LEGAL_SITE + if (kz) "terms-kk" else "terms"
    val privacy = LEGAL_SITE + if (kz) "privacy-kk" else "privacy"
    val links = TextLinkStyles(
        style = SpanStyle(color = linkColor, fontWeight = FontWeight.Medium, textDecoration = TextDecoration.Underline),
    )
    val text = buildAnnotatedString {
        append(t("Продолжая, вы соглашаетесь с ", "Жалғастыра отырып, сіз ", "By continuing you agree to the "))
        withLink(LinkAnnotation.Url(terms, links)) {
            append(t("Условиями использования", "Пайдалану шарттарымен", "Terms of Use"))
        }
        append(t(" и ", " және ", " and the "))
        withLink(LinkAnnotation.Url(privacy, links)) {
            append(t("Политикой конфиденциальности", "Құпиялық саясатымен", "Privacy Policy"))
        }
        append(t("", " келісесіз", ""))
    }
    Text(text, color = textColor, fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center, modifier = modifier)
}

private const val LEGAL_SITE = "https://sarqytapp.com/"
