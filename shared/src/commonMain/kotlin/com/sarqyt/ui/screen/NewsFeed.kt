package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.api.DEFAULT_SERVICE_FEE
import com.sarqyt.api.SERVICE_FEE_PERCENT
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.theme.*

/**
 * Лента «Новости Сарқыт» на витрине.
 *
 * На сайте под витриной есть блоки о сервисе — кто мы, откуда берутся боксы,
 * сколько стоит сервис. В приложении этого не было совсем: человек видел
 * карточки с едой и ни слова о том, куда он попал и кому платит.
 *
 * Пока новостей и отзывов нет, здесь лежит рассказ о самом Сарқыте. Формат
 * выбран под будущее: это карточки в горизонтальной ленте — ровно то, чем
 * станут новости и отзывы, когда их будет отдавать сервер. Тогда [cards]
 * начнёт приходить параметром, а вёрстка останется этой же.
 *
 * Лента стоит в конце витрины, а не перед боксами: главное на экране — еда
 * рядом, и рассказ о сервисе не должен отодвигать её вниз.
 */
@Composable
fun NewsRail() {
    val isDark = LocalDarkTheme.current
    // Тексты собираются здесь, а не внутри `items`: там уже не composable,
    // и перевод оттуда не позвать.
    val cards = newsCards()

    Column(modifier = Modifier.padding(top = 18.dp)) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Text(
                text = t("Новости Сарқыт", "Сарқыт жаңалықтары", "Sarqyt news"),
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = if (isDark) DarkText else SlateText,
            )
            Text(
                text = t(
                    "Пока рассказываем о себе — здесь появятся новости и отзывы.",
                    "Әзірге өзіміз туралы айтамыз — мұнда жаңалықтар мен пікірлер шығады.",
                    "For now, a bit about us — news and reviews will appear here.",
                ),
                fontSize = 13.sp,
                color = if (isDark) DarkTextMuted else SlateTextMuted,
                modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
            )
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 20.dp),
        ) {
            items(cards, key = { it.id }) { card -> NewsCard(card) }
        }
    }
}

/**
 * Карточка ленты. `id` нужен `LazyRow` как ключ и переживёт переход на
 * серверные новости: там это будет идентификатор записи.
 */
private data class NewsCardData(
    val id: String,
    val icon: ImageVector,
    val badge: String,
    val title: String,
    val body: String,
)

/**
 * Тексты о сервисе. Слово в слово с сайтом (`webApp/.../Pages.kt`) — кроме
 * одного места: там «небольшая команда», здесь честно сказано, что человек
 * один. Сайт правится отдельно.
 */
@Composable
private fun newsCards(): List<NewsCardData> = listOf(
    NewsCardData(
        id = "about",
        icon = SqIcons.Eco,
        badge = t("О сервисе", "Сервис туралы", "About"),
        title = t("Что такое Сарқыт", "Сарқыт деген не", "What Sarqyt is"),
        body = t(
            "Заведения собирают то, что осталось к концу дня, в сюрприз-боксы и ставят цену примерно " +
                "втрое ниже обычной. Вы бронируете бокс, оплачиваете и забираете сами в окно выдачи — " +
                "курьера здесь нет.",
            "Мекемелер күн соңында қалғанын сюрприз-бокстарға жинап, оған әдеттегіден шамамен үш есе " +
                "арзан баға қояды. Сіз боксты брондап, төлеп, беру уақытында өзіңіз алып кетесіз — " +
                "курьер жоқ.",
            "Venues pack what is left at the end of the day into surprise boxes priced at roughly a third " +
                "of the usual. You reserve a box, pay, and collect it yourself during the pickup window — " +
                "there is no courier.",
        ),
    ),
    NewsCardData(
        id = "who",
        icon = SqIcons.Person,
        badge = t("Кто мы", "Біз кімбіз", "Who we are"),
        title = t(
            "Сарқыт делает один человек",
            "Сарқытты бір адам жасайды",
            "Sarqyt is built by one person",
        ),
        body = t(
            "Приложение, сайт и кабинет для заведений я пишу сам, один, из Алматы — и сам же отвечаю " +
                "на письма. Если что-то работает не так или есть предложение, пишите на $SUPPORT_MAIL: " +
                "письмо дойдёт до того, кто это писал.",
            "Қосымшаны, сайтты және мекемелерге арналған кабинетті Алматыда өзім, жалғыз жазамын — " +
                "хаттарға да өзім жауап беремін. Бірдеңе дұрыс жұмыс істемесе немесе ұсынысыңыз болса, " +
                "$SUPPORT_MAIL мекенжайына жазыңыз: хат оны жазған адамға жетеді.",
            "I build the app, the site and the venue dashboard myself, alone, from Almaty — and I answer " +
                "the mail myself too. If something is broken or you have an idea, write to $SUPPORT_MAIL: " +
                "it reaches the person who wrote the thing.",
        ),
    ),
    NewsCardData(
        id = "money",
        icon = SqIcons.Payments,
        badge = t("Честно о деньгах", "Ақша туралы ашық", "Money, plainly"),
        title = t(
            "Сервисный сбор $DEFAULT_SERVICE_FEE ₸ + $SERVICE_FEE_PERCENT%",
            "Сервистік алым $DEFAULT_SERVICE_FEE ₸ + $SERVICE_FEE_PERCENT%",
            "Service fee: $DEFAULT_SERVICE_FEE ₸ + $SERVICE_FEE_PERCENT%",
        ),
        body = t(
            "Его платит покупатель сверх цены бокса — это весь наш доход, и он виден отдельной строкой " +
                "до оплаты. Заведение получает полную цену, которую поставило: ни абонплаты, ни процента " +
                "с продаж мы с него не берём.",
            "Оны сатып алушы бокс бағасының үстіне төлейді — бұл біздің бүкіл табысымыз және ол төлеуге " +
                "дейін бөлек жолмен көрінеді. Мекеме өзі қойған толық бағаны алады: одан абоненттік " +
                "төлем де, сатылымнан пайыз да алмаймыз.",
            "The buyer pays it on top of the box price — that is all of our income, and it is shown as a " +
                "separate line before payment. The venue receives the full price it set: we take no " +
                "subscription and no cut of its sales.",
        ),
    ),
)

@Composable
private fun NewsCard(card: NewsCardData) {
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val border = if (isDark) DarkBorder else SlateBorder
    val muted = if (isDark) DarkTextMuted else SlateTextMuted

    Column(
        modifier = Modifier
            .width(300.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(surface)
            .border(1.dp, border, RoundedCornerShape(24.dp))
            .padding(18.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(if (isDark) DarkSurfaceAlt else SlateSurfaceAlt),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    card.icon,
                    contentDescription = null,
                    tint = sarqytAccent(),
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                card.badge.uppercase(),
                color = sarqytAccent(),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
            )
        }
        Text(
            card.title,
            color = if (isDark) DarkText else SlateText,
            fontSize = 16.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
        )
        Text(
            card.body,
            color = muted,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
    }
}

/** Адрес поддержки — тот же, что на сайте: письма читает один и тот же человек. */
private const val SUPPORT_MAIL = "karaulsyngys89@gmail.com"
