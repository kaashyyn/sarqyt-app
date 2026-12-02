package com.sarqyt.api

import com.sarqyt.model.Category
import kotlinx.serialization.Serializable

/**
 * Контракт партнёрского сайта (partner.sarqytapp.com).
 *
 * Кабинет со входом по коду умеет только боксы, заказы и выплаты
 * (см. [Api.Merchant]). Здесь — всё, что нужно заведению до и вокруг
 * этого: заявка на подключение, вход по коду из Telegram на телефон владельца,
 * меню-шаблоны с расписанием, акции, статистика и доступы сотрудников.
 *
 * Пути живут под `/api/v1/partner/`, а не под `/merchant/`: у них другая
 * авторизация (телефон владельца вместо кода заведения) и другие лимиты в nginx.
 */

// ── Заявка на подключение ────────────────────────────────────

@Serializable
enum class ApplicationStatus(val label: String) {
    PENDING("На рассмотрении"),
    APPROVED("Подключено"),
    REJECTED("Отклонено"),
}

/**
 * Заявка кафе. Ни одного поля, которое менеджер может узнать сам:
 * длинная форма на этом шаге отсеивает больше партнёров, чем фейков.
 */
@Serializable
data class PartnerApplicationRequest(
    val name: String,
    /**
     * Категории заведения. Список, а не одно значение: пекарня с кофе
     * и кулинарией — это норма, а не исключение, и загонять её в одну
     * строку значит терять половину поисковых запросов, по которым её
     * ищут в приложении.
     *
     * Первая в списке становится основной: карточка на витрине
     * показывает одну иконку, и выбирать её за заведение мы не будем.
     */
    val categories: List<Category>,
    val city: String,
    val address: String,
    val contactName: String,
    /** Почта владельца: на неё придёт код входа в кабинет. */
    val email: String,
    /** Телефон владельца — для связи менеджера, кодом не подтверждается. */
    val phone: String,
    /** БИН/ИИН — по нему менеджер проверяет, что заведение настоящее. */
    val bin: String = "",
    val comment: String = "",
)

/**
 * Ответ на заявку. Идентификатор короткий, его называют в переписке;
 * [status] всегда `PENDING` — подтверждает человек, а не сервер.
 */
@Serializable
data class PartnerApplicationResponse(
    val id: String,
    val status: ApplicationStatus = ApplicationStatus.PENDING,
)

// ── Вход в кабинет по телефону владельца ─────────────────────

@Serializable
data class PartnerCodeRequest(val email: String)

/** [devCode] приходит только при SMS_CODE_IN_RESPONSE — см. RequestCodeResponse. */
@Serializable
data class PartnerCodeResponse(val ok: Boolean = true, val devCode: String? = null)

/**
 * [merchantCode] — код филиала (`ALM-…`), который выдаём заведению.
 * Нужен, только если на эту почту записано несколько филиалов: по нему
 * сервер понимает, в чей кабинет пускать. С одним филиалом не нужен.
 */
@Serializable
data class PartnerVerifyRequest(val email: String, val code: String, val merchantCode: String? = null)

@Serializable
enum class MerchantRole(val label: String) {
    /** Видит выплаты и статистику, управляет доступами. */
    OWNER("Владелец"),

    /** Только выдача заказов и публикация боксов. */
    STAFF("Сотрудник"),
}

@Serializable
data class MerchantUserDto(
    /** Ключ входа в кабинет: код приходит сюда. */
    val email: String,
    /** Телефон для связи — необязателен и кодом не подтверждается. */
    val phone: String = "",
    val name: String,
    val role: MerchantRole,
    val lastSeenAt: String? = null,
)

@Serializable
data class PartnerAuthResponse(
    val token: String,
    val merchant: MerchantDto,
    val user: MerchantUserDto,
)

@Serializable
data class AddStaffRequest(
    val phone: String,
    val name: String,
    val role: MerchantRole = MerchantRole.STAFF,
)

@Serializable
data class StaffResponse(val staff: List<MerchantUserDto>)

// ── Меню: шаблоны боксов ─────────────────────────────────────

/**
 * Шаблон бокса — то, что заведение выставляет изо дня в день.
 *
 * «Меню» у нас не список блюд: покупатель берёт сюрприз-бокс и заранее
 * не знает состав. Поэтому меню — это набор повторяющихся предложений
 * («Вечерняя выпечка», «Обеденный бокс») с ценой и окном выдачи, из
 * которых бокс публикуется одной кнопкой или сам по расписанию.
 */
@Serializable
data class BoxTemplateDto(
    val id: Long,
    val title: String,
    val description: String,
    val price: Int,
    val oldPrice: Int,
    val bags: Int,
    /** HH:mm в времени Казахстана. */
    val from: String,
    val to: String,
    /** Дни недели для автопубликации, 1 — понедельник. Пусто — только вручную. */
    val weekdays: List<Int> = emptyList(),
    val autoPublish: Boolean = false,
    val active: Boolean = true,
    val lastPublishedAt: String? = null,
    /** Скидка от акции, уже применённой к этому шаблону. 0 — акции нет. */
    val promoDiscountPct: Int = 0,
) {
    val discountPct: Int
        get() = if (oldPrice <= 0) 0 else ((1.0 - price.toDouble() / oldPrice) * 100).toInt()
}

@Serializable
data class SaveBoxTemplateRequest(
    val title: String,
    val description: String,
    val price: Int,
    val oldPrice: Int,
    val bags: Int,
    val from: String,
    val to: String,
    val weekdays: List<Int> = emptyList(),
    val autoPublish: Boolean = false,
    val active: Boolean = true,
)

@Serializable
data class TemplatesResponse(val templates: List<BoxTemplateDto>)

/** Публикация из шаблона. Дата — YYYY-MM-DD; пусто — сегодня. */
@Serializable
data class PublishTemplateRequest(val date: String = "", val bags: Int = 0)

// ── Акции ────────────────────────────────────────────────────

/**
 * Акция — дополнительная скидка на период.
 *
 * Применяется в момент публикации бокса и к уже опубликованным боксам
 * заведения: цена пересчитывается от [PromotionDto.discountPct], старая
 * цена не трогается — покупатель видит скидку тем же способом, что всегда.
 */
@Serializable
data class PromotionDto(
    val id: Long,
    val title: String,
    val discountPct: Int,
    /** YYYY-MM-DD включительно. */
    val startsOn: String,
    val endsOn: String,
    /** null — на все боксы заведения. */
    val templateId: Long? = null,
    val templateTitle: String = "",
    val active: Boolean = true,
    /** Сколько боксов сейчас продаётся по этой акции. */
    val listingsAffected: Int = 0,
    val ordersMade: Int = 0,
)

@Serializable
data class SavePromotionRequest(
    val title: String,
    val discountPct: Int,
    val startsOn: String,
    val endsOn: String,
    val templateId: Long? = null,
    val active: Boolean = true,
)

@Serializable
data class PromotionsResponse(val promotions: List<PromotionDto>)

// ── Статистика ───────────────────────────────────────────────

@Serializable
data class PartnerStatsResponse(
    val days: List<PartnerDayStat>,
    val totals: PartnerTotals,
    val topTemplates: List<TemplateStat>,
)

@Serializable
data class PartnerDayStat(
    /** YYYY-MM-DD. */
    val date: String,
    val orders: Int,
    val gross: Int,
    val net: Int,
    val bagsPublished: Int,
    val bagsSold: Int,
)

@Serializable
data class PartnerTotals(
    val orders: Int,
    val gross: Int,
    val commission: Int,
    val net: Int,
    val bagsPublished: Int,
    val bagsSold: Int,
    val pickedUp: Int,
    val noShow: Int,
    val cancelled: Int,
    val avgCheck: Int,
    /** Доля выкупленных боксов от опубликованных. */
    val sellThroughPct: Int,
    val noShowPct: Int,
    /** Спасённая еда, кг: считается по выданным боксам. */
    val savedFoodKg: Float,
    /** Покупатели, вернувшиеся больше одного раза. */
    val repeatCustomers: Int,
)

@Serializable
data class TemplateStat(
    val templateId: Long,
    val title: String,
    val bagsSold: Int,
    val gross: Int,
    val sellThroughPct: Int,
)
