package com.sarqyt.referral

import com.sarqyt.api.ReferralSource
import com.sarqyt.api.isValidReferralCode
import com.sarqyt.api.normalizeReferralCode
import com.sarqyt.api.parseGoLink
import com.sarqyt.api.parseInstallReferrer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Код блогера вместе с тем, откуда он взялся. */
data class ReferralHit(val code: String, val source: ReferralSource)

/**
 * Реферальные коды на стороне приложения.
 *
 * Три способа узнать код, и все три сходятся здесь:
 *
 *   * [handleLink] — систему попросили открыть `sarqytapp.com/go/<код>`,
 *     и она отдала ссылку приложению (App Links / Universal Links).
 *     Значит, приложение уже стояло;
 *   * [handleInstallReferrer] — Android: код доехал через Play вместе
 *     с установкой, человек его не набирал;
 *   * [submit] — человек ввёл код руками. На iOS это единственный
 *     работающий путь: источник установки Apple не отдаёт.
 *
 * Объект, а не поле ViewModel, потому что ссылка приходит в хост
 * (Activity на Android, SwiftUI-сцена на iOS) — то есть снаружи и,
 * как правило, раньше, чем ViewModel вообще создан.
 */
object Referrals {

    private val _pending = MutableStateFlow<ReferralHit?>(null)

    /**
     * Код, который ещё не привязан к аккаунту.
     *
     * Ждёт входа: привязать код можно только к пользователю, а по ссылке
     * человек приходит до него. ViewModel забирает значение, когда токен
     * появляется, и вызывает [consumed].
     */
    val pending: StateFlow<ReferralHit?> = _pending.asStateFlow()

    /** Ссылка, открытая системой. Не `/go/…` — молча игнорируем. */
    fun handleLink(url: String) {
        parseGoLink(url)?.let { offer(it, ReferralSource.DEEP_LINK) }
    }

    /** Строка из Play Install Referrer, как её отдаёт библиотека. */
    fun handleInstallReferrer(raw: String?) {
        parseInstallReferrer(raw)?.let { offer(it, ReferralSource.INSTALL_REFERRER) }
    }

    /** Код, введённый человеком. */
    fun submit(code: String) {
        val normalized = normalizeReferralCode(code)
        if (isValidReferralCode(normalized)) offer(normalized, ReferralSource.MANUAL)
    }

    /**
     * Поднять код, сохранённый на диске с прошлого запуска.
     *
     * Между переходом по ссылке и входом в аккаунт человек обычно
     * закрывает приложение хотя бы раз — иначе код терялся бы у всех,
     * кто не завёл аккаунт в первую же сессию.
     */
    fun restore(code: String, source: ReferralSource) {
        if (isValidReferralCode(code)) _pending.value = ReferralHit(code, source)
    }

    /** Код привязан (или отвергнут сервером) — больше не пытаемся. */
    fun consumed() {
        _pending.value = null
    }

    /**
     * Первый источник побеждает.
     *
     * Порядок здесь важнее свежести: код из Install Referrer приехал
     * вместе с установкой и точно принадлежит тому, кто привёл человека,
     * а ручной ввод поверх него — это либо опечатка, либо чужой код,
     * подсказанный уже после установки.
     */
    private fun offer(code: String, source: ReferralSource) {
        if (_pending.value == null) _pending.value = ReferralHit(code, source)
    }
}

/**
 * Код, с которым человек поставил приложение из Play.
 *
 * `null` — кода нет, органическая установка или другая платформа. Читать
 * имеет смысл ровно один раз за установку: Play отдаёт одно и то же
 * значение вечно, а лишний старт сервиса — это подключение к Play Store
 * на каждом холодном запуске.
 */
expect suspend fun readInstallReferrer(): String?
