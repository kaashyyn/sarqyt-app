package com.sarqyt.platform

import android.app.Activity
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import java.lang.ref.WeakReference
import java.util.concurrent.Executor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

object AndroidBiometricHost {
    private var ref = WeakReference<Activity>(null)
    fun bind(activity: Activity) { ref = WeakReference(activity) }
    internal fun activity(): Activity? = ref.get()
}

actual object BiometricAuth {
    /**
     * Есть ли на устройстве биометрия, которой можно закрыть билеты.
     *
     * Обёрнуто в `runCatching` не для красоты: `canAuthenticate` — вызов
     * в системную службу, и она бросает `SecurityException`, если у
     * приложения нет `USE_BIOMETRIC`. Разрешение объявлено в манифесте,
     * но манифест — не единственная правда: его перекрывают прошивки
     * производителей и корпоративные политики. Биометрия здесь —
     * необязательное удобство, и её отсутствие обязано выглядеть как
     * «её нет», а не как упавший профиль.
     */
    actual fun kind(): BiometricKind {
        if (Build.VERSION.SDK_INT < 28) return BiometricKind.NONE
        val context = AndroidBiometricHost.activity() ?: return BiometricKind.NONE
        val manager = context.getSystemService(BiometricManager::class.java) ?: return BiometricKind.NONE
        val status = runCatching { manager.canAuthenticate() }.getOrNull() ?: return BiometricKind.NONE
        return if (status == BiometricManager.BIOMETRIC_SUCCESS) {
            BiometricKind.BIOMETRIC
        } else BiometricKind.NONE
    }

    actual suspend fun authenticate(reason: String): Boolean {
        if (Build.VERSION.SDK_INT < 28) return false
        val activity = AndroidBiometricHost.activity() ?: return false
        return suspendCancellableCoroutine { continuation ->
            val cancel = CancellationSignal()
            continuation.invokeOnCancellation { cancel.cancel() }
            val executor = Executor { activity.runOnUiThread(it) }
            val prompt = BiometricPrompt.Builder(activity)
                .setTitle("Sarqyt App")
                .setSubtitle(reason)
                .setNegativeButton("Отмена", executor) { _, _ ->
                    if (continuation.isActive) continuation.resume(false)
                }
                .build()
            // Тот же случай, что и в [kind]: без USE_BIOMETRIC вызов кидает
            // SecurityException, а он здесь улетел бы из корутины наружу и
            // уронил приложение прямо на экране блокировки — там, где выхода
            // у человека уже нет. Отказ подтверждения — это `false`.
            val started = runCatching {
                prompt.authenticate(cancel, executor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        if (continuation.isActive) continuation.resume(true)
                    }
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        if (continuation.isActive) continuation.resume(false)
                    }
                })
            }.isSuccess
            if (!started && continuation.isActive) continuation.resume(false)
        }
    }
}
