package com.sarqyt.api

import kotlinx.serialization.Serializable

/**
 * Переписка с поддержкой.
 *
 * Не форма «напишите нам на почту», а именно чат: человек открывает
 * экран, пишет и видит ответ там же. Письмо уходит в никуда — на него
 * отвечают через день и в другом приложении, а вопрос к поддержке почти
 * всегда срочный: заказ не выдали, деньги списались, окно закрылось.
 *
 * У покупателя одна переписка на аккаунт, а не тред на каждый вопрос.
 * Так устроены Wolt и Glovo, и по той же причине: человек не заводит
 * «обращение», он пишет в поддержку — и хочет видеть один разговор,
 * а не архив заявок с номерами.
 *
 * Тикет заводится первым сообщением, а не открытием экрана: иначе панель
 * заполнилась бы пустыми переписками всех, кто просто нажал на строку.
 */

/** Кто написал. Ровно две стороны: покупатель и мы. */
@Serializable
enum class SupportAuthor { USER, SUPPORT }

/**
 * Состояние переписки.
 *
 * [CLOSED] не запрещает писать: следующее сообщение покупателя открывает
 * ту же переписку снова. Закрытие — это отметка «здесь всё решено» для
 * того, кто разбирает очередь, а не дверь перед человеком.
 */
@Serializable
enum class SupportTicketStatus { OPEN, CLOSED }

/** Длиннее не принимаем: это чат, а не письмо. */
const val SUPPORT_MESSAGE_MAX = 2000

@Serializable
data class SupportMessageDto(
    val id: Long,
    val author: SupportAuthor,
    val text: String,
    /** Секунды epoch — как и везде в клиентских моделях. */
    val createdAt: Long,
)

/**
 * Переписка целиком.
 *
 * [ticketId] пуст, пока человек ничего не написал: экран открыт, тикета
 * ещё нет, и показывать нечего, кроме приветствия.
 */
@Serializable
data class SupportThreadResponse(
    val ticketId: String = "",
    val status: SupportTicketStatus = SupportTicketStatus.OPEN,
    val messages: List<SupportMessageDto> = emptyList(),
    /**
     * Сколько ответов поддержки человек ещё не открывал. Считается по
     * отметке прочтения, а не по признаку на сообщении: экран открывают
     * с двух устройств, и «прочитано» — свойство переписки, не строки.
     */
    val unread: Int = 0,
)

@Serializable
data class SendSupportMessageRequest(val text: String)

// ── Сторона панели ───────────────────────────────────────────

/**
 * Строка в очереди поддержки.
 *
 * Контакты маскированы, как и на вкладке покупателей: переписку читают
 * с телефона, и чужая почта целиком на этом экране не нужна. Найти
 * человека это не мешает — рядом есть его имя и id.
 */
@Serializable
data class AdminSupportTicketDto(
    val id: String,
    val userId: String,
    val userName: String = "",
    val userEmail: String = "",
    val status: SupportTicketStatus = SupportTicketStatus.OPEN,
    /** Последняя реплика — по ней видно, о чём разговор, не открывая его. */
    val lastMessage: String = "",
    val lastMessageAt: Long = 0,
    /**
     * Последним написал покупатель — то есть ждут нас.
     *
     * Это единственный признак, по которому очередь сортируется: «новых»
     * и «в работе» здесь нет, потому что работа тут одна — ответить.
     */
    val awaitingReply: Boolean = false,
    val messagesTotal: Int = 0,
)

@Serializable
data class AdminSupportTicketsResponse(
    val tickets: List<AdminSupportTicketDto>,
    /** Сколько из них ждут ответа: счётчик виден с любой вкладки. */
    val awaiting: Int = 0,
)

@Serializable
data class SupportReplyRequest(val text: String)

@Serializable
data class SupportStatusRequest(val status: SupportTicketStatus)

/**
 * Шаблон ответа.
 *
 * Живёт в коде, а не в базе: набор меняется раз в несколько месяцев,
 * а редактор шаблонов в панели — это ещё один экран, который надо
 * написать, чтобы хранить шесть абзацев. Шаблон вставляется в поле
 * ввода, а не отправляется по нажатию: половина ответов требует
 * дописать номер заказа или сумму.
 */
@Serializable
data class SupportTemplate(
    val id: String,
    val titleRu: String,
    val titleKz: String,
    val titleEn: String,
    val textRu: String,
    val textKz: String,
    val textEn: String,
)

/**
 * Готовые ответы поддержки.
 *
 * Отвечает один человек, и без шаблонов каждый третий ответ он набирает
 * заново — про сервисный сбор, про окно выдачи, про возврат. Тексты
 * написаны так, чтобы их можно было отправить без правок, но в них
 * намеренно нет цифр конкретного заказа: их дописывают руками.
 */
val SUPPORT_TEMPLATES: List<SupportTemplate> = listOf(
    SupportTemplate(
        id = "greeting",
        titleRu = "Приветствие",
        titleKz = "Сәлемдесу",
        titleEn = "Greeting",
        textRu = "Здравствуйте! Это поддержка Sarqyt. Разбираемся с вашим вопросом, ответим в этом чате.",
        textKz = "Сәлеметсіз бе! Бұл Sarqyt қолдау қызметі. Сұрағыңызды қарап жатырмыз, осы чатта жауап береміз.",
        textEn = "Hello! This is Sarqyt support. We're looking into your question and will reply right here.",
    ),
    SupportTemplate(
        id = "order-not-given",
        titleRu = "Заказ не выдали",
        titleKz = "Тапсырыс берілмеді",
        titleEn = "Order not handed over",
        textRu = "Извините за ситуацию. Свяжемся с заведением и вернёмся с ответом в течение дня. " +
            "Если бокс так и не выдали — вернём деньги полностью, включая сервисный сбор.",
        textKz = "Жағдай үшін кешірім сұраймыз. Мекемемен байланысып, күн ішінде жауап береміз. " +
            "Бокс берілмесе — қызмет ақысымен бірге барлық соманы қайтарамыз.",
        textEn = "Sorry about this. We'll contact the venue and get back to you today. " +
            "If the box was never handed over, we'll refund everything, service fee included.",
    ),
    SupportTemplate(
        id = "refund",
        titleRu = "Возврат денег",
        titleKz = "Ақшаны қайтару",
        titleEn = "Refund",
        textRu = "Возврат оформили. Деньги вернутся на ту же карту, которой вы платили, — " +
            "обычно в течение 1–3 рабочих дней, срок зависит от банка.",
        textKz = "Қайтаруды рәсімдедік. Ақша төлеген картаңызға қайтады — әдетте 1–3 жұмыс күні ішінде, " +
            "мерзім банкке байланысты.",
        textEn = "The refund is processed. The money goes back to the card you paid with, " +
            "usually within 1–3 business days depending on your bank.",
    ),
    SupportTemplate(
        id = "service-fee",
        titleRu = "Про сервисный сбор",
        titleKz = "Қызмет ақысы туралы",
        titleEn = "About the service fee",
        textRu = "Сервисный сбор — $SERVICE_FEE_PERCENT% от цены бокса. Это плата за работу сервиса; " +
            "цена самого бокса полностью уходит заведению.",
        textKz = "Қызмет ақысы — бокс бағасының $SERVICE_FEE_PERCENT%-ы. Бұл сервистің жұмысы үшін; " +
            "бокстың бағасы толығымен мекемеге кетеді.",
        textEn = "The service fee is $SERVICE_FEE_PERCENT% of the box price, added on top. It pays for the service itself; " +
            "the box price goes to the venue in full.",
    ),
    SupportTemplate(
        id = "pickup-window",
        titleRu = "Окно выдачи закрылось",
        titleKz = "Беру уақыты жабылды",
        titleEn = "Pickup window closed",
        textRu = "Бокс нужно забрать в указанное в заказе время — заведение готовит его к этому часу " +
            "и после закрытия не хранит. Напишите, если не успели по нашей вине, — разберёмся.",
        textKz = "Боксты тапсырыста көрсетілген уақытта алу керек — мекеме оны сол уақытқа дайындайды " +
            "және жабылғаннан кейін сақтамайды. Біздің кінәмізден үлгермесеңіз — жазыңыз, қарастырамыз.",
        textEn = "The box has to be collected within the window shown in the order — the venue prepares it " +
            "for that time and doesn't keep it afterwards. If you missed it because of us, tell us and we'll sort it out.",
    ),
    SupportTemplate(
        id = "closing",
        titleRu = "Закрываем вопрос",
        titleKz = "Сұрақты жабамыз",
        titleEn = "Closing the ticket",
        textRu = "Рады, что всё решилось. Если появится что-то ещё — просто напишите сюда, " +
            "переписка сохранится.",
        textKz = "Мәселе шешілгеніне қуаныштымыз. Тағы сұрақ туса — осында жазыңыз, жазысу сақталады.",
        textEn = "Glad that's sorted. If anything else comes up, just write here — the chat stays.",
    ),
)
