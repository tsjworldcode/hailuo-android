package io.github.tsjworldcode.hailuome.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.hailuoNodeDataStore by preferencesDataStore(name = "hailuo_nodes")

/**
 * 最近使用的节点列表（本机存储）。
 * 只保存规范化后的 HTTPS origin，不保存密码等敏感信息。
 */
class NodeStore(private val context: Context) {
    private val recentKey = stringPreferencesKey("recent_origins")

    val recentNodes: Flow<List<String>> = context.hailuoNodeDataStore.data.map { prefs ->
        parseOrigins(prefs[recentKey])
    }

    suspend fun addRecent(origin: String) {
        context.hailuoNodeDataStore.edit { prefs ->
            val next = (listOf(origin) + parseOrigins(prefs[recentKey]).filterNot { it == origin })
                .take(MAX_RECENT)
            prefs[recentKey] = next.joinToString("\n")
        }
    }

    suspend fun removeRecent(origin: String) {
        context.hailuoNodeDataStore.edit { prefs ->
            val next = parseOrigins(prefs[recentKey]).filterNot { it == origin }
            prefs[recentKey] = next.joinToString("\n")
        }
    }

    private fun parseOrigins(raw: String?): List<String> =
        raw.orEmpty()
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    private companion object {
        const val MAX_RECENT = 8
    }
}
