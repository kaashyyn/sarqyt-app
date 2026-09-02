package com.sarqyt.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSError
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LABiometryTypeFaceID
import platform.LocalAuthentication.LABiometryTypeTouchID
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthenticationWithBiometrics
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.coroutines.resume

@OptIn(ExperimentalForeignApi::class)
actual object BiometricAuth {
    actual fun kind(): BiometricKind {
        val context = LAContext()
        val available = memScoped {
            val error = alloc<kotlinx.cinterop.ObjCObjectVar<NSError?>>()
            context.canEvaluatePolicy(LAPolicyDeviceOwnerAuthenticationWithBiometrics, error.ptr)
        }
        if (!available) return BiometricKind.NONE
        return when (context.biometryType) {
            LABiometryTypeFaceID -> BiometricKind.FACE
            LABiometryTypeTouchID -> BiometricKind.FINGERPRINT
            else -> BiometricKind.BIOMETRIC
        }
    }

    actual suspend fun authenticate(reason: String): Boolean = suspendCancellableCoroutine { continuation ->
        val context = LAContext()
        context.evaluatePolicy(LAPolicyDeviceOwnerAuthenticationWithBiometrics, reason) { success, _ ->
            dispatch_async(dispatch_get_main_queue()) {
                if (continuation.isActive) continuation.resume(success)
            }
        }
        continuation.invokeOnCancellation { context.invalidate() }
    }
}
