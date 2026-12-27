package ai.roleplay.data.provider

import ai.roleplay.data.db.dao.ProviderDao
import ai.roleplay.data.db.entity.ModelConfigEntity
import ai.roleplay.data.db.entity.ProviderEntity
import ai.roleplay.data.security.SecretCipher
import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderRouterTest {

    private class FakeProviderDao(val providers: Map<String, ProviderEntity>, val configs: Map<String, ModelConfigEntity>) : ProviderDao {
        override fun upsertProvider(entity: ProviderEntity) {}
        override fun updateProvider(entity: ProviderEntity) {}
        override fun getProvider(id: String): ProviderEntity? = providers[id]
        override fun allProviders(): List<ProviderEntity> = providers.values.toList()
        override fun deleteProvider(id: String) {}
        override fun upsertModelConfig(entity: ModelConfigEntity) {}
        override fun getModelConfig(id: String): ModelConfigEntity? = configs[id]
        override fun modelConfigsOf(pid: String): List<ModelConfigEntity> = configs.values.filter { it.providerId == pid }
        override fun allModelConfigs(): List<ModelConfigEntity> = configs.values.toList()
        override fun deleteModelConfig(id: String) {}
        override fun updateSortOrder(id: String, order: Int) {}
    }

    private val cipher = object : SecretCipher {
        override fun encrypt(plain: String): String = "enc:$plain"
        override fun decrypt(encoded: String): String = encoded.removePrefix("enc:")
        override fun mask(encodedOrPlain: String, isEncrypted: Boolean): String = "***"
    }

    private fun provider(id: String, enabled: Boolean = true) = ProviderEntity(
        id = id, name = id, baseUrl = "https://$id.example/v1", protocol = "openai_compat",
        apiKeyEnc = "enc:key-$id", defaultModel = null, enabled = enabled,
    )

    private fun config(id: String, providerId: String, model: String, fallback: String? = null) = ModelConfigEntity(
        id = id, name = id, providerId = providerId, model = model,
        fallbackConfigId = fallback,
    )

    @Test
    fun resolveChain_followsFallback_andSkipsDisabledProviders() {
        val dao = FakeProviderDao(
            providers = mapOf(
                "p1" to provider("p1"), "p2" to provider("p2", enabled = false), "p3" to provider("p3"),
            ),
            configs = mapOf(
                "m1" to config("m1", "p1", "model-a", fallback = "m2"),
                "m2" to config("m2", "p2", "model-b", fallback = "m3"),
                "m3" to config("m3", "p3", "model-c"),
            ),
        )
        val chain = ProviderRouter(dao, cipher).resolveChain("m1")
        assertEquals(listOf("m1", "m3"), chain.map { it.configId })
        assertEquals("key-p1", chain[0].resolved.apiKey)
        assertEquals("model-c", chain[1].resolved.model)
    }

    @Test
    fun resolveChain_stopsOnCycle() {
        val dao = FakeProviderDao(
            providers = mapOf("p1" to provider("p1")),
            configs = mapOf(
                "m1" to config("m1", "p1", "a", fallback = "m2"),
                "m2" to config("m2", "p1", "b", fallback = "m1"),
            ),
        )
        val chain = ProviderRouter(dao, cipher).resolveChain("m1", maxHops = 10)
        assertEquals(listOf("m1", "m2"), chain.map { it.configId })
    }
}
