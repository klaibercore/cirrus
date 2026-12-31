package dev.klaiber.cirrus.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.klaiber.cirrus.data.mcp.McpClient
import dev.klaiber.cirrus.data.mcp.McpServerConfig
import dev.klaiber.cirrus.data.mcp.SseMcpTransport
import dev.klaiber.cirrus.data.mcp.StreamableHttpMcpTransport
import dev.klaiber.cirrus.data.prefs.SecretCipher
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class McpCredentialStorageTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun changingOneConnectionPreservesUnreadableTokensAndFailedSavesDoNotReplaceThem() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = scope) {
            folder.root.resolve("test.preferences_pb")
        }
        val servers = stringPreferencesKey("mcp_servers")
        val json = Json { ignoreUnknownKeys = true }
        val http = OkHttpClient.Builder().addInterceptor { error("Unexpected network request") }.build()
        val client = McpClient(StreamableHttpMcpTransport(http), SseMcpTransport(http, json), json)
        try {
            // A plain JVM has no Android Keystore. Neither encrypt nor decrypt can succeed.
            store.edit {
                it[servers] = """{"servers":[{"id":"locked","label":"Original","url":"https://example.org","encryptedToken":"protected","enabled":false}]}"""
            }
            val repo = McpServerRepository(store, SecretCipher(), client, json, scope)
            assertTrue(repo.servers.first().single().credentialUnavailable)
            repo.upsert(McpServerConfig("second", "Another", "https://example.com", enabled = false))
            repo.remove("second")
            val before = requireNotNull(store.data.first()[servers])
            assertTrue(before.contains("protected"))
            val failure = runCatching {
                repo.upsert(McpServerConfig("locked", "Updated", "https://example.org", "replacement", enabled = false))
            }.exceptionOrNull()
            assertTrue(failure is IllegalStateException)
            assertEquals(before, store.data.first()[servers])
            assertEquals("Original", repo.servers.first().single().label)
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
        }
    }
}
