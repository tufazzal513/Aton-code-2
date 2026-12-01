package com.example

import com.atoncode.app.core.database.ApiKeyMetadataDao
import com.atoncode.app.core.database.ApiKeyMetadataEntity
import com.atoncode.app.core.database.ModelEntity
import com.atoncode.app.core.database.ProviderDao
import com.atoncode.app.core.database.ProviderEntity
import com.atoncode.app.core.security.SecureKeyStore
import com.atoncode.app.data.preferences.FallbackModelTarget
import com.atoncode.app.data.repository.AtonRepository
import com.atoncode.app.domain.model.ApiProtocol
import com.atoncode.app.domain.model.ConnectionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class ProviderBackupKeysTest {

    private class InMemorySecureKeyStore : SecureKeyStore(null) {
        val secrets = ConcurrentHashMap<String, String>()
        override fun storeSecret(keyId: String, rawSecret: String, tier: AuthenticationTier): Boolean {
            secrets[keyId] = rawSecret.trim()
            return true
        }
        override fun retrieveSecret(keyId: String, tier: AuthenticationTier): String = secrets[keyId].orEmpty()
        override fun deleteSecret(keyId: String) {
            secrets.remove(keyId)
        }
    }

    private class InMemoryProviderDao : ProviderDao {
        private val map = ConcurrentHashMap<String, ProviderEntity>()
        private val flow = MutableStateFlow<List<ProviderEntity>>(emptyList())
        private fun refresh() { flow.value = map.values.toList() }
        override fun observeAll(): Flow<List<ProviderEntity>> = flow
        override fun observeById(id: String): Flow<ProviderEntity?> = flow.map { map[id] }
        override suspend fun getById(id: String): ProviderEntity? = map[id]
        override suspend fun count(): Int = map.size
        override suspend fun upsert(provider: ProviderEntity) { map[provider.id] = provider; refresh() }
        override suspend fun insertAllIgnore(providers: List<ProviderEntity>) {
            providers.forEach { map.putIfAbsent(it.id, it) }; refresh()
        }
        override suspend fun deleteById(id: String) { map.remove(id); refresh() }
        override suspend fun deleteCustomById(id: String) {
            if (map[id]?.isCustom == true) map.remove(id); refresh()
        }
    }

    private class InMemoryApiKeyMetadataDao : ApiKeyMetadataDao {
        private val map = ConcurrentHashMap<String, ApiKeyMetadataEntity>()
        private val flow = MutableStateFlow<List<ApiKeyMetadataEntity>>(emptyList())
        private fun refresh() { flow.value = map.values.toList() }
        override fun observeAll(): Flow<List<ApiKeyMetadataEntity>> = flow
        override fun observeForProvider(providerId: String): Flow<List<ApiKeyMetadataEntity>> =
            flow.map { list -> list.filter { it.providerId == providerId } }
        override suspend fun getById(id: String): ApiKeyMetadataEntity? = map[id]
        override suspend fun getEnabledForProvider(providerId: String): List<ApiKeyMetadataEntity> =
            map.values.filter { it.providerId == providerId && it.isEnabled }
        override suspend fun upsert(apiKey: ApiKeyMetadataEntity) { map[apiKey.id] = apiKey; refresh() }
        override suspend fun upsertAll(apiKeys: List<ApiKeyMetadataEntity>) {
            apiKeys.forEach { map[it.id] = it }
            refresh()
        }
        override suspend fun setDefaultKey(providerId: String, keyId: String) {
            map.entries.forEach { (k, v) ->
                if (v.providerId == providerId) map[k] = v.copy(isDefault = v.id == keyId)
            }
            refresh()
        }
        override suspend fun deleteById(id: String) { map.remove(id); refresh() }
        override suspend fun deleteForProvider(providerId: String) {
            map.entries.removeIf { it.value.providerId == providerId }; refresh()
        }
    }

    @Test
    fun `default export omits plaintext keys while export with keys writes keys and import restores them`() = runBlocking {
        val keyStore = InMemorySecureKeyStore()
        val provider = ProviderEntity(
            id = "openai",
            name = "OpenAI",
            category = "Cloud",
            baseUrl = "https://api.openai.com/v1",
            protocol = ApiProtocol.OPENAI_CHAT_COMPLETIONS.name,
            defaultModelId = "gpt-5",
            isEnabled = true,
            connectionStatus = ConnectionStatus.CONFIGURED.name
        )
        val rawSecret = "sk-test-secret-value-987654"
        keyStore.storeSecret("key_1", rawSecret)
        val keyMeta = ApiKeyMetadataEntity(
            id = "key_1",
            providerId = "openai",
            label = "Primary Key",
            maskedPreview = keyStore.maskKey(rawSecret),
            isEnabled = true,
            isDefault = true
        )
        val model = ModelEntity(
            id = "openai_gpt-5",
            providerId = "openai",
            modelId = "gpt-5",
            displayName = "gpt-5",
            isCustom = true,
            isDefault = true
        )
        val fallback = listOf(FallbackModelTarget("openai", "OpenAI", "gpt-5"))

        // 1. Default export excludes plaintext API key
        val keylessJson = AtonRepository.buildBackupJsonInternal(
            allProviders = listOf(provider),
            allKeys = listOf(keyMeta),
            allModels = listOf(model),
            keyStore = keyStore,
            fallbackOrder = fallback,
            includeKeys = false
        )
        assertFalse(keylessJson.contains(rawSecret))
        assertTrue(keylessJson.contains(keyMeta.maskedPreview))

        // 2. Export with keys writes plaintext API key
        val keyedJson = AtonRepository.buildBackupJsonInternal(
            allProviders = listOf(provider),
            allKeys = listOf(keyMeta),
            allModels = listOf(model),
            keyStore = keyStore,
            fallbackOrder = fallback,
            includeKeys = true
        )
        assertTrue(keyedJson.contains(rawSecret))

        // 3. Import accepts both keyless & keyed backups and writes imported keys into secure storage
        val targetProviderDao = InMemoryProviderDao()
        val targetKeyDao = InMemoryApiKeyMetadataDao()
        val targetKeyStore = InMemorySecureKeyStore()
        val targetModels = mutableListOf<Pair<String, String>>()

        suspend fun addKey(pid: String, label: String, rawKey: String, isDefault: Boolean) {
            val id = UUID.randomUUID().toString()
            targetKeyStore.storeSecret(id, rawKey)
            targetKeyDao.upsert(
                ApiKeyMetadataEntity(
                    id = id,
                    providerId = pid,
                    label = label,
                    maskedPreview = targetKeyStore.maskKey(rawKey),
                    isEnabled = true,
                    isDefault = isDefault
                )
            )
        }

        val keylessImport = AtonRepository.importBackupJsonInternal(
            rawJson = keylessJson,
            providerDao = targetProviderDao,
            apiKeyDao = targetKeyDao,
            keyStore = targetKeyStore,
            addApiKeyFn = ::addKey,
            addManualModelFn = { pid, mid, _ -> targetModels.add(pid to mid) }
        ).getOrThrow()
        assertEquals(1, keylessImport.first)
        assertTrue(targetKeyStore.secrets.isEmpty())

        val keyedImport = AtonRepository.importBackupJsonInternal(
            rawJson = keyedJson,
            providerDao = targetProviderDao,
            apiKeyDao = targetKeyDao,
            keyStore = targetKeyStore,
            addApiKeyFn = ::addKey,
            addManualModelFn = { pid, mid, _ -> targetModels.add(pid to mid) }
        ).getOrThrow()
        assertEquals(1, keyedImport.first)
        assertEquals(fallback, keyedImport.second)
        assertEquals(listOf(rawSecret), targetKeyStore.secrets.values.toList())
        assertEquals(1, targetKeyDao.getEnabledForProvider("openai").size)

        // Re-importing the same keyed backup deduplicates existing keys
        AtonRepository.importBackupJsonInternal(
            rawJson = keyedJson,
            providerDao = targetProviderDao,
            apiKeyDao = targetKeyDao,
            keyStore = targetKeyStore,
            addApiKeyFn = ::addKey,
            addManualModelFn = { pid, mid, _ -> targetModels.add(pid to mid) }
        ).getOrThrow()
        assertEquals(1, targetKeyDao.getEnabledForProvider("openai").size)
    }
}
