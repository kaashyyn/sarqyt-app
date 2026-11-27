package com.sarqyt.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/**
 * Keychain вместо файла в Documents.
 *
 * Documents попадает в резервную копию iCloud, то есть токен сессии
 * уезжал с устройства вместе с бэкапом. `AfterFirstUnlockThisDeviceOnly`
 * оставляет запись на этом устройстве и не переносит её в копию.
 */
@OptIn(ExperimentalForeignApi::class)
private class KeychainSlot(private val service: String, private val account: String) {

    fun save(token: String) {
        val data = (token as NSString).dataUsingEncoding(NSUTF8StringEncoding)
            ?: error("Could not encode protected data")
        val value = CFBridgingRetain(data)
        val attributes = CFDictionaryCreateMutable(kCFAllocatorDefault, 2, null, null)
        try {
            CFDictionarySetValue(attributes, kSecValueData, value)
            CFDictionarySetValue(attributes, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
            val status = withQuery(capacity = 3) { query ->
                val updated = SecItemUpdate(query, attributes)
                if (updated == errSecItemNotFound) {
                    CFDictionarySetValue(query, kSecValueData, value)
                    CFDictionarySetValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
                    SecItemAdd(query, null)
                } else updated
            }
            check(status == errSecSuccess) { "Protected storage write failed ($status)" }
        } finally {
            CFRelease(attributes)
            CFRelease(value)
        }
    }

    fun load(): String? = memScoped {
        val result = alloc<CFTypeRefVar>()
        val status = withQuery(capacity = 4) { query ->
            CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue)
            SecItemCopyMatching(query, result.ptr)
        }
        if (status == errSecItemNotFound) return@memScoped null
        check(status == errSecSuccess) { "Protected storage read failed ($status)" }
        val data = CFBridgingRelease(result.value) as? NSData ?: return@memScoped null
        NSString.create(data, NSUTF8StringEncoding) as String?
    }

    fun clear() {
        val status = withQuery(capacity = 3) { query -> SecItemDelete(query) }
        check(status == errSecSuccess || status == errSecItemNotFound) { "Protected storage erase failed ($status)" }
    }

    /** Запрос к записи этого слота; всё, что создано под него, освобождается здесь же. */
    private fun <T> withQuery(capacity: Long, block: (CFMutableDictionaryRef?) -> T): T {
        val query = CFDictionaryCreateMutable(kCFAllocatorDefault, capacity, null, null)
        val serviceRef = CFBridgingRetain(service as NSString)
        val accountRef = CFBridgingRetain(account as NSString)
        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        CFDictionarySetValue(query, kSecAttrService, serviceRef)
        CFDictionarySetValue(query, kSecAttrAccount, accountRef)
        try {
            return block(query)
        } finally {
            CFRelease(serviceRef)
            CFRelease(accountRef)
            CFRelease(query)
        }
    }
}

private val session = KeychainSlot(service = "com.sarqytapp.session", account = "jwt")
private val partnerSession = KeychainSlot(service = "com.sarqytapp.partner.session", account = "partner-jwt")

actual object SecureTokenStore {
    actual fun save(token: String) { if (token.isBlank()) clear() else session.save(token) }
    actual fun load(): String? = session.load()
    actual fun clear() = session.clear()
}

actual object PartnerTokenStore {
    actual fun save(token: String) { if (token.isBlank()) clear() else partnerSession.save(token) }
    actual fun load(): String? = partnerSession.load()
    actual fun clear() = partnerSession.clear()
}

actual object PrivateDataStorage {
    private fun slot(key: String) = KeychainSlot(service = "com.sarqytapp.private", account = key)
    actual fun load(key: String): String? = slot(key).load()
    actual fun save(key: String, value: String) = slot(key).save(value)
    actual fun remove(key: String) = slot(key).clear()
}
