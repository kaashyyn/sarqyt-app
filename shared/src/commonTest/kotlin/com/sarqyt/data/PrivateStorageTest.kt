package com.sarqyt.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.sarqyt.model.UserProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.FileSystem
import kotlin.random.Random
import kotlin.test.*

class PrivateStorageTest {
    private var protected: String? = null
    private fun cache() = PrivateAccountCache({ protected }, { protected = it }, { protected = null })
    private val profile = UserProfile(firstName = "Private Person", email = "private@example.invalid", phone = "+77009990000")

    @Test fun cachedProfileIsBoundToSessionAndCorruptionDoesNotRestorePersonalData() {
        cache().save("first", profile, emptyList())
        assertEquals(profile, cache().load("first")?.user)
        assertNull(cache().load("second"))
        assertNull(protected)
        protected = "{damaged"
        assertNull(cache().load("first"))
        cache().save("first", profile, emptyList())
        assertNull(cache().load(""))
        assertNull(protected)
    }

    @Test fun lockedKeychainDoesNotFallBackToUnprotectedData() {
        val store = PrivateAccountCache(read = { error("Device locked") }, write = {}, remove = {})
        assertFailsWith<IllegalStateException> { store.load("first") }
    }

    @Test fun legacyDraftsMigrateOnlyAfterSuccessfulProtectedWrite() {
        val legacy = mutableMapOf("consumer.profile" to "private phone", "partner.item" to "description")
        var disk: String? = null
        var failWrite = true
        val drafts = ProtectedFormDrafts({ legacy.toMap() }, { legacy.clear() }, { disk }, {
            if (failWrite) error("Storage unavailable")
            disk = it
        })
        assertFailsWith<IllegalStateException> { drafts.load("consumer.profile") }
        assertEquals(2, legacy.size)
        failWrite = false
        assertEquals("private phone", drafts.load("consumer.profile"))
        assertTrue(legacy.isEmpty())
        drafts.clear("consumer.")
        assertNull(drafts.load("consumer.profile"))
        assertEquals("description", drafts.load("partner.item"))
    }

    @Test fun dataStoreMigrationRemovesPersonalFieldsAndLogoutErasesProtectedCache() = runTest {
        val path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "sarqyt-private-${Random.nextLong()}.preferences_pb"
        var token: String? = null
        val oldJob = SupervisorJob()
        val oldStore = PreferenceDataStoreFactory.createWithPath(scope = CoroutineScope(Dispatchers.Default + oldJob), produceFile = { path })
        oldStore.edit {
            it[booleanPreferencesKey("signed_in")] = true
            it[stringPreferencesKey("token")] = "legacy-token"
            it[stringPreferencesKey("user")] = Json.encodeToString(profile)
            it[stringPreferencesKey("orders")] = "[]"
        }
        oldJob.cancel(); oldJob.join()
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val store = SarqytStore(path.toString(), cache(), { token }, { token = it }, { token = null }, { false }, scope)
        try {
            val restored = store.load()
            assertEquals(profile, restored.user)
            assertEquals("legacy-token", restored.token)
            store.save(restored.copy(signedIn = true))
            val ordinaryFile = FileSystem.SYSTEM.read(path) { readUtf8() }
            assertFalse(ordinaryFile.contains(profile.email))
            assertFalse(ordinaryFile.contains(profile.phone))
            assertFalse(ordinaryFile.contains("legacy-token"))
            assertEquals(profile, cache().load("legacy-token")?.user)
            store.clear()
            assertNull(token)
            assertNull(protected)
        } finally { scope.cancel(); FileSystem.SYSTEM.delete(path, mustExist = false) }
    }

    @Test fun stalePersistenceAfterLogoutCannotRestoreCredentialOrProfile() = runTest {
        val path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "sarqyt-rejected-${Random.nextLong()}.preferences_pb"
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        var token: String? = "old"
        var rejected = false
        val store = SarqytStore(path.toString(), cache(), { token }, { token = it }, { token = null }, { rejected && it == "old" }, scope)
        try {
            store.save(PersistedState(signedIn = true, token = "old", user = profile))
            rejected = true
            assertEquals("", store.load().token)
            assertNull(token)
            store.save(PersistedState(signedIn = true, token = "old", user = profile))
            assertNull(token)
            assertNull(protected)
        } finally { scope.cancel(); FileSystem.SYSTEM.delete(path, mustExist = false) }
    }
    @Test fun reinstallWithoutLocalSessionDoesNotRestoreKeychainAccount() = runTest {
        val path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "sarqyt-reinstall-${Random.nextLong()}.preferences_pb"
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        var token: String? = "previous-install"
        val store = SarqytStore(path.toString(), cache(), { token }, { token = it }, { token = null }, { false }, scope)
        try {
            cache().save("previous-install", profile, emptyList())
            val fresh = store.load()
            assertEquals("", fresh.token)
            assertEquals(UserProfile(), fresh.user)
            assertNull(token)
            assertNull(protected)
        } finally { scope.cancel(); FileSystem.SYSTEM.delete(path, mustExist = false) }
    }

}
