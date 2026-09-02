package com.sarqyt.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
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

private const val SERVICE = "com.sarqytapp.session"
private const val ACCOUNT = "jwt"

/**
 * Keychain вместо файла в Documents.
 *
 * Documents попадает в резервную копию iCloud, то есть токен сессии
 * уезжал с устройства вместе с бэкапом. `AfterFirstUnlockThisDeviceOnly`
 * оставляет запись на этом устройстве и не переносит её в копию.
 */
@OptIn(ExperimentalForeignApi::class)
actual object SecureTokenStore {

    actual fun save(token: String) {
        clear()
        if (token.isBlank()) return

        val data = (token as NSString).dataUsingEncoding(NSUTF8StringEncoding) ?: return
        val query = CFDictionaryCreateMutable(kCFAllocatorDefault, 5, null, null)
        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        val service = CFBridgingRetain(SERVICE as NSString)
        val account = CFBridgingRetain(ACCOUNT as NSString)
        val value = CFBridgingRetain(data)
        CFDictionarySetValue(query, kSecAttrService, service)
        CFDictionarySetValue(query, kSecAttrAccount, account)
        CFDictionarySetValue(query, kSecValueData, value)
        CFDictionarySetValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)

        SecItemAdd(query, null)

        CFRelease(service)
        CFRelease(account)
        CFRelease(value)
        CFRelease(query)
    }

    actual fun load(): String? = memScoped {
        val query = CFDictionaryCreateMutable(kCFAllocatorDefault, 4, null, null)
        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        val service = CFBridgingRetain(SERVICE as NSString)
        val account = CFBridgingRetain(ACCOUNT as NSString)
        CFDictionarySetValue(query, kSecAttrService, service)
        CFDictionarySetValue(query, kSecAttrAccount, account)
        CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue)

        val result = alloc<CFTypeRefVar>()
        val status = SecItemCopyMatching(query, result.ptr)

        CFRelease(service)
        CFRelease(account)
        CFRelease(query)

        if (status != errSecSuccess) return@memScoped null
        val data = CFBridgingRelease(result.value) as? NSData ?: return@memScoped null
        NSString.create(data, NSUTF8StringEncoding) as String?
    }

    actual fun clear() {
        val query = CFDictionaryCreateMutable(kCFAllocatorDefault, 3, null, null)
        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        val service = CFBridgingRetain(SERVICE as NSString)
        val account = CFBridgingRetain(ACCOUNT as NSString)
        CFDictionarySetValue(query, kSecAttrService, service)
        CFDictionarySetValue(query, kSecAttrAccount, account)

        SecItemDelete(query)

        CFRelease(service)
        CFRelease(account)
        CFRelease(query)
    }
}

private const val PARTNER_SERVICE = "com.sarqytapp.partner.session"
private const val PARTNER_ACCOUNT = "partner-jwt"

@OptIn(ExperimentalForeignApi::class)
actual object PartnerTokenStore {
    actual fun save(token: String) {
        clear()
        if (token.isBlank()) return
        val data = (token as NSString).dataUsingEncoding(NSUTF8StringEncoding) ?: return
        val query = CFDictionaryCreateMutable(kCFAllocatorDefault, 5, null, null)
        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        val service = CFBridgingRetain(PARTNER_SERVICE as NSString)
        val account = CFBridgingRetain(PARTNER_ACCOUNT as NSString)
        val value = CFBridgingRetain(data)
        CFDictionarySetValue(query, kSecAttrService, service)
        CFDictionarySetValue(query, kSecAttrAccount, account)
        CFDictionarySetValue(query, kSecValueData, value)
        CFDictionarySetValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
        SecItemAdd(query, null)
        CFRelease(service); CFRelease(account); CFRelease(value); CFRelease(query)
    }

    actual fun load(): String? = memScoped {
        val query = CFDictionaryCreateMutable(kCFAllocatorDefault, 4, null, null)
        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        val service = CFBridgingRetain(PARTNER_SERVICE as NSString)
        val account = CFBridgingRetain(PARTNER_ACCOUNT as NSString)
        CFDictionarySetValue(query, kSecAttrService, service)
        CFDictionarySetValue(query, kSecAttrAccount, account)
        CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue)
        val result = alloc<CFTypeRefVar>()
        val status = SecItemCopyMatching(query, result.ptr)
        CFRelease(service); CFRelease(account); CFRelease(query)
        if (status != errSecSuccess) return@memScoped null
        val data = CFBridgingRelease(result.value) as? NSData ?: return@memScoped null
        NSString.create(data, NSUTF8StringEncoding) as String?
    }

    actual fun clear() {
        val query = CFDictionaryCreateMutable(kCFAllocatorDefault, 3, null, null)
        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        val service = CFBridgingRetain(PARTNER_SERVICE as NSString)
        val account = CFBridgingRetain(PARTNER_ACCOUNT as NSString)
        CFDictionarySetValue(query, kSecAttrService, service)
        CFDictionarySetValue(query, kSecAttrAccount, account)
        SecItemDelete(query)
        CFRelease(service); CFRelease(account); CFRelease(query)
    }
}
