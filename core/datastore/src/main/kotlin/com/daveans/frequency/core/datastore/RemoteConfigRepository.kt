package com.daveans.frequency.core.datastore

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * Keeps the remote config: built-in defaults, then the last good copy on disk, refreshed at most
 * once a day. Until the GitHub Pages site exists (phase 4b) it is read straight from the file in
 * the repository, which is the same static file.
 */
class RemoteConfigRepository(
    context: Context,
    private val http: OkHttpClient,
    private val url: String = DEFAULT_URL,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val file = File(context.filesDir, "remote-config.json")
    private val _config = MutableStateFlow(readCached() ?: RemoteConfig.Default)
    val config: StateFlow<RemoteConfig> = _config.asStateFlow()

    /** Fetches a fresh copy when the cached one is older than a day. Never throws. */
    suspend fun refreshIfStale() = withContext(Dispatchers.IO) {
        if (file.exists() && now() - file.lastModified() < MAX_AGE_MS) return@withContext
        runCatching {
            http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@use
                val text = response.body?.string() ?: return@use
                // Parse against an impossible fallback to tell a real file from a rejected one.
                val parsed = RemoteConfigParser.parse(text, fallback = REJECTED)
                if (parsed !== REJECTED) {
                    file.writeText(text)
                    _config.value = parsed
                }
            }
        }
    }

    private fun readCached(): RemoteConfig? = runCatching {
        if (!file.exists()) return null
        RemoteConfigParser.parse(file.readText(), fallback = REJECTED).takeUnless { it === REJECTED }
    }.getOrNull()

    companion object {
        const val DEFAULT_URL = "https://raw.githubusercontent.com/daveans1/frequency/main/site/remote-config/v1.json"
        private const val MAX_AGE_MS = 24 * 60 * 60 * 1000L
        private val REJECTED = RemoteConfig(schemaVersion = -1)
    }
}
