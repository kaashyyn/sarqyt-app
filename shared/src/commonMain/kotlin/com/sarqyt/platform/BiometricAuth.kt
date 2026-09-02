package com.sarqyt.platform

enum class BiometricKind { NONE, FACE, FINGERPRINT, BIOMETRIC }

expect object BiometricAuth {
    fun kind(): BiometricKind
    suspend fun authenticate(reason: String): Boolean
}
