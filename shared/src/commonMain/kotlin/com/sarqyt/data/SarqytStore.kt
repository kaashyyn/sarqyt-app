package com.sarqyt.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.sarqyt.model.City
import com.sarqyt.model.Order
import com.sarqyt.model.UserProfile
import com.sarqyt.platform.SecureTokenStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.Path.Companion.toPath

/**
 * Локальное состояние сессии. До появления бэкенда это единственный источник правды:
 * без него перезапуск приложения выкидывал пользователя обратно на экран входа
 * и терял все заказы.
 */
data class PersistedState(
    val signedIn: Boolean = false,
    val onboardingDone: Boolean = false,
    /** JWT сессии. Пустая строка — пользователь не авторизован. */
    val token: String = "",
    val user: UserProfile = UserProfile(),
    val cityId: String = City.DEFAULT.id,
    val themeMode: String = "SYSTEM",
    /** Язык интерфейса: RU, KZ или EN. */
    val language: String = "RU",
    val notificationsEnabled: Boolean = true,
    /** Согласие на рекламные пуши «Новые боксы рядом». По умолчанию нет. */
    val newBoxPushEnabled: Boolean = false,
    val biometricEnabled: Boolean = false,
    /** Пользователь уже видел уведомление о локальном хранении данных. */
    val storageNoticeAccepted: Boolean = false,
    /** Карточку «Покажем боксы рядом» уже показывали: второй раз не спрашиваем. */
    val locationPromptSeen: Boolean = false,
    /** Приветствие с котом уже показывали: дальше приложение открывается сразу на витрине. */
    val welcomeSeen: Boolean = false,
    /** Кэш заказов: показать список сразу, не дожидаясь сети. */
    val orders: List<Order> = emptyList(),
    val savedMoney: Int = 0,
    val savedCo2: Float = 0f,
    /** Избранные заведения: ключи `Listing.venueKey`. */
    val favourites: Set<String> = emptySet(),
    /**
     * Корзина: идентификатор бокса → количество.
     *
     * Хранятся только номера, а не сами боксы: за ночь у бокса меняется
     * остаток, а то и вся публикация, и восстановленная из файла карточка
     * обещала бы цену, которой уже нет. Содержимое подтягивается из
     * свежего каталога при первом же его ответе.
     */
    val cart: Map<Int, Int> = emptyMap(),
    /**
     * Код блогера, ещё не привязанный к аккаунту.
     *
     * Живёт на диске, потому что между переходом по ссылке и входом
     * проходит время: человек ставит приложение, смотрит витрину, уходит
     * и возвращается назавтра. Код, оставшийся только в памяти, к этому
     * моменту потерян, и блогеру не засчиталось бы ничего.
     */
    val pendingReferral: String = "",
    /** Откуда взялся [pendingReferral]: имя [com.sarqyt.api.ReferralSource]. */
    val pendingReferralSource: String = "",
    /**
     * Install Referrer уже спрашивали.
     *
     * Значение у Play неизменное, и спрашивать его на каждом холодном
     * старте — это подключение к Play Store ради строки, которая уже
     * известна.
     */
    val installReferrerChecked: Boolean = false,
    /**
     * Версия, про которую человек уже сказал «позже».
     *
     * Без неё предложение обновиться приходило бы на каждый запуск, а это
     * ровно тот экран, который люди перестают читать через два раза.
     * Хранится номер, а не флаг: следующая версия спросит заново.
     */
    val dismissedUpdateVersion: String = "",
    /**
     * Заведения, о новых боксах которых просили сообщить, — ключи `Listing.venueKey`.
     *
     * Отдельно от избранного: избранное — это фильтр витрины («покажи
     * только их»), а это подписка на уведомление. Человек, который следит
     * за одной пекарней, не обязан ради этого прятать всю остальную еду.
     */
    val venueAlerts: Set<String> = emptySet(),
    val seenListings: Map<String, Set<Int>> = emptyMap(),
    val newBoxNotifications: List<com.sarqyt.model.Listing> = emptyList(),
)

/**
 * [filePath] — абсолютный путь к файлу настроек, его даёт платформа
 * (см. `dataStoreFilePath()`), потому что каталог данных приложения
 * на Android и iOS вычисляется по-разному.
 */
class SarqytStore(
    filePath: String,
    private val privateCache: PrivateAccountCache = PrivateAccountCache(),
    private val loadToken: () -> String? = SecureTokenStore::load,
    private val saveToken: (String) -> Unit = SecureTokenStore::save,
    private val clearToken: () -> Unit = SecureTokenStore::clear,
    private val isRejected: (String) -> Boolean = SessionLogouts.consumer::isRejected,
    storageScope: kotlinx.coroutines.CoroutineScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default + kotlinx.coroutines.SupervisorJob()),
) {
    private val mutex = Mutex()

    private val store: DataStore<Preferences> =
        PreferenceDataStoreFactory.createWithPath(scope = storageScope, produceFile = { filePath.toPath() })
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Токен, который уже лежит в Keychain/Keystore.
     *
     * Состояние сохраняется после каждого фонового обновления заказов, раз
     * в несколько секунд, а токен при этом почти никогда не меняется. Запись
     * в Keychain на iOS — это удаление и добавление через системный сервис,
     * заметная пауза; без этой проверки приложение подтормаживало на ровном
     * месте. `null` — ещё не знаем, что там лежит.
     */
    private var storedToken: String? = null
    private var lastSavedState: PersistedState? = null

    suspend fun load(): PersistedState = mutex.withLock {
        val p = store.data.first()
        // Миграция: токен, сохранённый прошлой версией открытым текстом,
        // переносим в защищённое хранилище и стираем из настроек.
        p[KEY_TOKEN]?.takeIf { it.isNotBlank() }?.let { legacy ->
            saveToken(legacy)
            store.edit { it.remove(KEY_TOKEN) }
        }
        val token = loadToken().orEmpty().let {
            // Keychain entries can outlive an iOS uninstall. Without this install's
            // signed-in state they must not restore an old account or private cache.
            if (p[KEY_SIGNED_IN] != true || isRejected(it)) { clearToken(); "" } else it
        }.also { storedToken = it }
        var personal = privateCache.load(token)
        if (personal == null && token.isNotBlank() && (p[KEY_USER] != null || p[KEY_ORDERS] != null)) {
            privateCache.save(token,
                p[KEY_USER]?.let { decode(it, UserProfile()) } ?: UserProfile(),
                p[KEY_ORDERS]?.let { decode<List<Order>>(it, emptyList()) } ?: emptyList())
            personal = privateCache.load(token)
        }
        // Successful protected write precedes erasing legacy personal data.
        store.edit { it.remove(KEY_USER); it.remove(KEY_ORDERS); it.remove(KEY_TOKEN) }
        PersistedState(
            signedIn = p[KEY_SIGNED_IN] ?: false,
            onboardingDone = p[KEY_ONBOARDING_DONE] ?: false,
            token = token,
            user = personal?.user ?: UserProfile(),
            cityId = p[KEY_CITY] ?: City.DEFAULT.id,
            themeMode = p[KEY_THEME] ?: "SYSTEM",
            language = p[KEY_LANG] ?: "RU",
            notificationsEnabled = p[KEY_NOTIFICATIONS] ?: true,
            newBoxPushEnabled = p[KEY_NEW_BOX_PUSH] ?: false,
            biometricEnabled = p[KEY_BIOMETRIC] ?: false,
            storageNoticeAccepted = p[KEY_STORAGE_NOTICE] ?: false,
            locationPromptSeen = p[KEY_LOCATION_PROMPT] ?: false,
            welcomeSeen = p[KEY_WELCOME_SEEN] ?: false,
            orders = personal?.orders.orEmpty(),
            savedMoney = p[KEY_SAVED_MONEY] ?: 0,
            savedCo2 = p[KEY_SAVED_CO2] ?: 0f,
            favourites = p[KEY_FAVOURITES] ?: emptySet(),
            cart = p[KEY_CART]?.let { decode(it, emptyMap()) } ?: emptyMap(),
            pendingReferral = p[KEY_REFERRAL] ?: "",
            pendingReferralSource = p[KEY_REFERRAL_SOURCE] ?: "",
            installReferrerChecked = p[KEY_REFERRER_CHECKED] ?: false,
            dismissedUpdateVersion = p[KEY_DISMISSED_UPDATE] ?: "",
            venueAlerts = p[KEY_VENUE_ALERTS] ?: emptySet(),
            seenListings = p[KEY_SEEN_LISTINGS]?.let { decode(it, emptyMap()) } ?: emptyMap(),
            newBoxNotifications = p[KEY_NEW_BOXES]?.let { decode(it, emptyList()) } ?: emptyList(),
        )
    }

    suspend fun save(state: PersistedState) = mutex.withLock {
        if (isRejected(state.token)) return@withLock
        val previous = lastSavedState
        if (state == previous) return@withLock
        // Токен — не в настройки: Keychain на iOS, Keystore на Android.
        if (state.token != storedToken) {
            saveToken(state.token)
            storedToken = state.token
        }
        privateCache.save(state.token, state.user, state.orders)
        store.edit { p ->
            p[KEY_SIGNED_IN] = state.signedIn
            p[KEY_ONBOARDING_DONE] = state.onboardingDone
            p.remove(KEY_USER)
            p.remove(KEY_TOKEN)
            p[KEY_CITY] = state.cityId
            p[KEY_THEME] = state.themeMode
            p[KEY_LANG] = state.language
            p[KEY_NOTIFICATIONS] = state.notificationsEnabled
            p[KEY_NEW_BOX_PUSH] = state.newBoxPushEnabled
            p[KEY_BIOMETRIC] = state.biometricEnabled
            p[KEY_STORAGE_NOTICE] = state.storageNoticeAccepted
            p[KEY_LOCATION_PROMPT] = state.locationPromptSeen
            p[KEY_WELCOME_SEEN] = state.welcomeSeen
            p.remove(KEY_ORDERS)
            p[KEY_SAVED_MONEY] = state.savedMoney
            p[KEY_SAVED_CO2] = state.savedCo2
            p[KEY_FAVOURITES] = state.favourites
            if (previous?.cart != state.cart) p[KEY_CART] = json.encodeToString(state.cart)
            p[KEY_REFERRAL] = state.pendingReferral
            p[KEY_REFERRAL_SOURCE] = state.pendingReferralSource
            p[KEY_REFERRER_CHECKED] = state.installReferrerChecked
            p[KEY_DISMISSED_UPDATE] = state.dismissedUpdateVersion
            p[KEY_VENUE_ALERTS] = state.venueAlerts
            if (previous?.seenListings != state.seenListings) p[KEY_SEEN_LISTINGS] = json.encodeToString(state.seenListings)
            if (previous?.newBoxNotifications != state.newBoxNotifications) p[KEY_NEW_BOXES] = json.encodeToString(state.newBoxNotifications)
        }
        lastSavedState = state
    }

    /** Выход: чистим всё, чтобы на общем устройстве не осталось чужих заказов. */
    suspend fun clear() = mutex.withLock {
        clearToken()
        privateCache.clear()
        storedToken = ""
        lastSavedState = null
        store.edit { it.clear() }
    }

    /** Битый/устаревший JSON не должен ронять запуск — откатываемся на значение по умолчанию. */
    private inline fun <reified T> decode(raw: String, fallback: T): T =
        runCatching { json.decodeFromString<T>(raw) }.getOrDefault(fallback)

    private companion object {
        val KEY_SIGNED_IN = booleanPreferencesKey("signed_in")
        val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        /** Только для миграции: токен больше не хранится в настройках. */
        val KEY_TOKEN = stringPreferencesKey("token")
        val KEY_USER = stringPreferencesKey("user")
        val KEY_CITY = stringPreferencesKey("city")
        val KEY_THEME = stringPreferencesKey("theme_mode")
        val KEY_LANG = stringPreferencesKey("language")
        val KEY_NOTIFICATIONS = booleanPreferencesKey("notifications")
        val KEY_NEW_BOX_PUSH = booleanPreferencesKey("new_box_push")
        val KEY_BIOMETRIC = booleanPreferencesKey("biometric_enabled")
        val KEY_STORAGE_NOTICE = booleanPreferencesKey("storage_notice_accepted")
        val KEY_LOCATION_PROMPT = booleanPreferencesKey("location_prompt_seen")
        val KEY_WELCOME_SEEN = booleanPreferencesKey("welcome_seen")
        val KEY_ORDERS = stringPreferencesKey("orders")
        val KEY_SAVED_MONEY = intPreferencesKey("saved_money")
        val KEY_SAVED_CO2 = floatPreferencesKey("saved_co2")
        val KEY_FAVOURITES = stringSetPreferencesKey("favourites")
        val KEY_CART = stringPreferencesKey("cart")
        val KEY_REFERRAL = stringPreferencesKey("pending_referral")
        val KEY_REFERRAL_SOURCE = stringPreferencesKey("pending_referral_source")
        val KEY_REFERRER_CHECKED = booleanPreferencesKey("install_referrer_checked")
        val KEY_DISMISSED_UPDATE = stringPreferencesKey("dismissed_update_version")
        val KEY_SEEN_LISTINGS = stringPreferencesKey("seen_listings")
        val KEY_NEW_BOXES = stringPreferencesKey("new_box_notifications")
        val KEY_VENUE_ALERTS = stringSetPreferencesKey("venue_alerts")
    }
}
