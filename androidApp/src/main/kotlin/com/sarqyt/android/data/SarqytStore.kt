package com.sarqyt.android.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.sarqyt.model.City
import com.sarqyt.model.Order
import com.sarqyt.model.UserProfile
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "sarqyt")

/**
 * Локальное состояние сессии. До появления бэкенда это единственный источник правды:
 * без него перезапуск приложения выкидывал пользователя обратно на экран входа
 * и терял все заказы.
 */
data class PersistedState(
    val signedIn: Boolean = false,
    val onboardingDone: Boolean = false,
    val user: UserProfile = UserProfile(),
    val cityId: String = City.DEFAULT.id,
    val themeMode: String = "SYSTEM",
    val notificationsEnabled: Boolean = true,
    val orders: List<Order> = emptyList(),
    val savedMoney: Int = 0,
    val savedCo2: Float = 0f
)

class SarqytStore(context: Context) {

    private val store = context.applicationContext.dataStore
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun load(): PersistedState {
        val p = store.data.first()
        return PersistedState(
            signedIn = p[KEY_SIGNED_IN] ?: false,
            onboardingDone = p[KEY_ONBOARDING_DONE] ?: false,
            user = p[KEY_USER]?.let { decode(it, UserProfile()) } ?: UserProfile(),
            cityId = p[KEY_CITY] ?: City.DEFAULT.id,
            themeMode = p[KEY_THEME] ?: "SYSTEM",
            notificationsEnabled = p[KEY_NOTIFICATIONS] ?: true,
            orders = p[KEY_ORDERS]?.let { decode(it, emptyList()) } ?: emptyList(),
            savedMoney = p[KEY_SAVED_MONEY] ?: 0,
            savedCo2 = p[KEY_SAVED_CO2] ?: 0f
        )
    }

    suspend fun save(state: PersistedState) {
        store.edit { p ->
            p[KEY_SIGNED_IN] = state.signedIn
            p[KEY_ONBOARDING_DONE] = state.onboardingDone
            p[KEY_USER] = json.encodeToString(state.user)
            p[KEY_CITY] = state.cityId
            p[KEY_THEME] = state.themeMode
            p[KEY_NOTIFICATIONS] = state.notificationsEnabled
            p[KEY_ORDERS] = json.encodeToString(state.orders)
            p[KEY_SAVED_MONEY] = state.savedMoney
            p[KEY_SAVED_CO2] = state.savedCo2
        }
    }

    /** Выход: чистим всё, чтобы на общем устройстве не осталось чужих заказов. */
    suspend fun clear() {
        store.edit { it.clear() }
    }

    /** Битый/устаревший JSON не должен ронять запуск — откатываемся на значение по умолчанию. */
    private inline fun <reified T> decode(raw: String, fallback: T): T =
        runCatching { json.decodeFromString<T>(raw) }.getOrDefault(fallback)

    private companion object {
        val KEY_SIGNED_IN = booleanPreferencesKey("signed_in")
        val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val KEY_USER = stringPreferencesKey("user")
        val KEY_CITY = stringPreferencesKey("city")
        val KEY_THEME = stringPreferencesKey("theme_mode")
        val KEY_NOTIFICATIONS = booleanPreferencesKey("notifications")
        val KEY_ORDERS = stringPreferencesKey("orders")
        val KEY_SAVED_MONEY = intPreferencesKey("saved_money")
        val KEY_SAVED_CO2 = floatPreferencesKey("saved_co2")
    }
}
