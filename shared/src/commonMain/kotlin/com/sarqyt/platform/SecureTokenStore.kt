package com.sarqyt.platform

/**
 * Хранилище токена сессии.
 *
 * Токен лежал вместе с остальными настройками в DataStore — обычным
 * текстом в файле приложения. На Android его читает любой процесс с root
 * или бэкап-агент, на iOS каталог Documents уезжает в резервную копию
 * iCloud (комментарий в коде утверждал обратное). Токен живёт до месяца
 * и даёт полный доступ к аккаунту, поэтому ему место в хранилище,
 * которое шифрует система: Android Keystore и iOS Keychain.
 */
expect object SecureTokenStore {
    fun save(token: String)
    fun load(): String?
    fun clear()
}

/** Отдельная сессия кабинета партнёра — не пересекается с аккаунтом покупателя. */
expect object PartnerTokenStore {
    fun save(token: String)
    fun load(): String?
    fun clear()
}
