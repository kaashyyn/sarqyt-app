package com.sarqyt.referral

import android.util.Log
import com.android.installreferrer.api.InstallReferrerClient
import com.android.installreferrer.api.InstallReferrerStateListener
import com.sarqyt.platform.sarqytAppContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Play Install Referrer.
 *
 * Единственный поддерживаемый способ узнать на Android, по чьей ссылке
 * человек поставил приложение: параметр `referrer` из адреса Play
 * сохраняется при установке и отдаётся здесь. Мы кладём туда код
 * блогера — см. `ReferralService.storeUrl` на сервере.
 *
 * Соединение живёт ровно один вызов: значение не меняется никогда,
 * и держать сервис подключённым незачем.
 */
actual suspend fun readInstallReferrer(): String? = suspendCancellableCoroutine { cont ->
    val client = runCatching { InstallReferrerClient.newBuilder(sarqytAppContext()).build() }
        .getOrElse {
            cont.resume(null)
            return@suspendCancellableCoroutine
        }

    // Колбэк может прийти дважды (сначала setup, потом disconnect), а
    // возобновить корутину можно один раз — отсюда проверка isActive
    // перед каждым resume.
    client.startConnection(object : InstallReferrerStateListener {
        override fun onInstallReferrerSetupFinished(responseCode: Int) {
            val value = runCatching {
                if (responseCode == InstallReferrerClient.InstallReferrerResponse.OK) {
                    client.installReferrer.installReferrer
                } else {
                    null
                }
            }.getOrElse {
                Log.w("Referrals", "Install Referrer недоступен", it)
                null
            }
            runCatching { client.endConnection() }
            if (cont.isActive) cont.resume(value)
        }

        // Play Store нет вовсе (сборка вне Play, кастомная прошивка) —
        // нормальная ситуация, просто источник останется неизвестным.
        override fun onInstallReferrerServiceDisconnected() {
            if (cont.isActive) cont.resume(null)
        }
    })

    cont.invokeOnCancellation { runCatching { client.endConnection() } }
}
