package com.sarqyt.api

import kotlinx.serialization.Serializable

/**
 * Реферальные ссылки блогеров.
 *
 * Одна ссылка `https://sarqytapp.com/go/<код>` работает в трёх разных
 * ситуациях, и это единственная причина, по которой всё устроено сложнее
 * редиректа:
 *
 *   * приложение уже стоит — ссылку перехватывает сама система (App Links
 *     на Android, Universal Links на iOS) и открывает приложение, минуя
 *     и браузер, и наш сервер;
 *   * приложения нет, телефон — сервер отдаёт 302 в нужный стор;
 *   * компьютер — сервер отдаёт страницу с QR, потому что открыть стор
 *     на ноутбуке бессмысленно.
 *
 * Атрибуция после установки на платформах разная и одинаковой быть не
 * может. На Android код доезжает сам: он уходит в Play параметром
 * `referrer` и читается приложением через Install Referrer API. На iOS
 * такого механизма у Apple нет вовсе, поэтому там код вводится руками —
 * его блогер называет голосом, а мы показываем на странице-фолбэке.
 * Отсюда [ReferralSource]: по нему видно, чему верить.
 */
object ReferralApi {
    /**
     * Публичная ссылка блогера. Живёт в корне домена, а не под `/api/`:
     * её произносят вслух и печатают на визитках.
     */
    const val GO = "/go"

    fun go(code: String) = "$GO/$code"

    /** Ссылка целиком, для показа блогеру и для QR. */
    fun goUrl(siteUrl: String, code: String) = siteUrl.trimEnd('/') + go(code)

    /**
     * Приложение сообщает код, который узнало: из Install Referrer или
     * от человека. Требует входа — код привязывается к аккаунту.
     */
    const val ATTACH = "${Api.BASE_PATH}/referral/attach"
}

/** Откуда взялся код. Нужен, чтобы отличать измеренное от рассказанного. */
enum class ReferralSource {
    /** Play Install Referrer: код доехал сам, человек его не набирал. */
    INSTALL_REFERRER,

    /** App Links / Universal Links: приложение уже стояло, ссылку открыли. */
    DEEP_LINK,

    /** Ввод руками — единственный путь на iOS. */
    MANUAL,
}

/** Платформа, с которой пришли по ссылке. Считается по User-Agent. */
enum class ReferralPlatform {
    ANDROID,
    IOS,
    OTHER,
}

/**
 * Годится ли строка на роль кода блогера.
 *
 * Только строчные латинские буквы, цифры, дефис и подчёркивание: код
 * диктуют в видео голосом и набирают на телефоне, а кириллица в адресной
 * строке превращается в punycode и перестаёт быть узнаваемой. Регистр
 * не значим — сравнение и хранение идут в нижнем.
 */
fun isValidReferralCode(value: String): Boolean =
    value.length in REFERRAL_CODE_MIN..REFERRAL_CODE_MAX &&
        value.all { it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' }

/** Приводит введённое человеком к каноническому виду. */
fun normalizeReferralCode(value: String): String = value.trim().lowercase()

const val REFERRAL_CODE_MIN = 3
const val REFERRAL_CODE_MAX = 32

/**
 * Код из ссылки `https://sarqytapp.com/go/<код>`.
 *
 * Домен не проверяется: приложению ссылку отдаёт система, и она отдаёт
 * её, только если домен прошёл проверку по `assetlinks.json` или
 * `apple-app-site-association`. Второй раз сверять его здесь значило бы
 * зашить домен ещё в одно место и сломать всё при переезде.
 */
fun parseGoLink(url: String): String? {
    val path = url.substringAfter("://", "")
        .substringAfter('/', "")
        .substringBefore('?')
        .substringBefore('#')
    val segments = path.split('/').filter { it.isNotBlank() }
    if (segments.size < 2) return null
    if (segments[0] != ReferralApi.GO.trimStart('/')) return null
    return normalizeReferralCode(segments[1]).takeIf(::isValidReferralCode)
}

/**
 * Код из строки Play Install Referrer.
 *
 * Строка приходит в двух видах. Наша ссылка кладёт туда сам код
 * (`aizhan`), а органическая установка — набор utm-меток
 * (`utm_source=google-play&utm_medium=organic`). Второе кодом не
 * является, и принимать его за код нельзя: иначе каждая органическая
 * установка записывалась бы на несуществующего блогера.
 */
fun parseInstallReferrer(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return null

    if ('=' !in value) {
        return normalizeReferralCode(value).takeIf(::isValidReferralCode)
    }

    return value.split('&')
        .firstOrNull { it.startsWith("referrer=") }
        ?.substringAfter('=')
        ?.let(::normalizeReferralCode)
        ?.takeIf(::isValidReferralCode)
}

// ── Приложение → сервер ──────────────────────────────────────

@Serializable
data class AttachReferralRequest(
    val code: String,
    val source: ReferralSource,
)

/**
 * Чем кончилась привязка.
 *
 * [attached] = false без ошибки — нормальный и частый случай: код уже
 * привязан (человек переустановил приложение) или его не существует.
 * Ронять из-за этого экран нечем: покупателю реферальная программа не
 * видна вовсе, и ошибка ему ничего не объяснит.
 */
@Serializable
data class AttachReferralResponse(
    val attached: Boolean,
    /** Имя блогера — только чтобы показать «по приглашению N», если захотим. */
    val blogger: String = "",
)

// ── Панель ───────────────────────────────────────────────────

@Serializable
data class ReferralDto(
    val code: String,
    val blogger: String,
    val note: String = "",
    /** Сколько платим за один состоявшийся заказ приведённого, ₸. */
    val rewardPerOrder: Int = 0,
    val active: Boolean = true,
    val createdAt: String,
    /** Ссылка целиком — её и копируют, чтобы отдать блогеру. */
    val url: String,

    // Ниже — то, ради чего экран открывают.

    val clicks: Int = 0,
    val clicksAndroid: Int = 0,
    val clicksIos: Int = 0,
    val clicksOther: Int = 0,
    /** Кликов за последние семь суток: по ним видно, жива ли ссылка. */
    val clicks7d: Int = 0,
    /** Аккаунтов, привязанных к коду. */
    val installs: Int = 0,
    /** Из них те, кто дошёл до Install Referrer, а не ввёл код руками. */
    val installsMeasured: Int = 0,
    /** Заказов, которые эти люди оплатили. */
    val orders: Int = 0,
    /** Сколько они всего заплатили, ₸. */
    val revenue: Int = 0,
    /** Заработок блогера: заказы × ставка, ₸. */
    val reward: Int = 0,
)

@Serializable
data class ReferralsResponse(val referrals: List<ReferralDto>)

@Serializable
data class CreateReferralRequest(
    val code: String,
    val blogger: String,
    val note: String = "",
    val rewardPerOrder: Int = 0,
)

@Serializable
data class ReferralActiveRequest(val active: Boolean)
