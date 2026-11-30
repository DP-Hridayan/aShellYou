package `in`.hridayan.ashell.ai.data.remote.catalog

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import `in`.hridayan.ashell.core.common.domain.model.ai.LlmModel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val KEY_SNAPSHOT = "snapshot"
private const val TAG = "ProviderCatalogCache"

internal class ProviderCatalogCache(
    context: Context,
    prefsName: String,
) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    fun read(): CachedRoster? {
        val raw = prefs.getString(KEY_SNAPSHOT, null) ?: return null
        return try {
            json.decodeFromString<CachedRoster>(raw)
        } catch (expected: Exception) {
            Log.w(TAG, "Unreadable cached roster; it will be fetched again", expected)
            null
        }
    }

    fun write(roster: CachedRoster) {
        prefs.edit { putString(KEY_SNAPSHOT, json.encodeToString(roster)) }
    }

    suspend fun resolve(
        ttlMillis: Long,
        seed: () -> CachedRoster,
        fetch: suspend () -> CachedRoster?,
    ): CachedRoster = mutex.withLock {
        val cached = read()
        if (cached != null && !cached.isExpired(ttlMillis)) return cached

        val fetched = runCatching { fetch() }
            .onFailure { Log.w(TAG, "Catalog fetch failed, falling back", it) }
            .getOrNull()

        when {
            fetched != null -> fetched.also(::write)
            cached != null -> cached
            else -> seed()
        }
    }

    private fun CachedRoster.isExpired(ttlMillis: Long): Boolean =
        System.currentTimeMillis() - fetchedAt > ttlMillis

    @Serializable
    data class CachedRoster(
        val fetchedAt: Long,
        val models: List<LlmModel>,
        val contextLengths: Map<String, Long> = emptyMap(),
        val createdTimestamps: Map<String, Long> = emptyMap(),
    )
}
