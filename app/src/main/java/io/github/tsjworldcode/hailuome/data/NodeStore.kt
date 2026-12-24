package io.github.tsjworldcode.hailuome.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.hailuoNodeDataStore by preferencesDataStore(name = "hailuo_nodes")

/**
 * 最近使用的节点列表（本机存储）。
 * 只保存规范化后的节点 origin 与最近用户名；绝不保存密码。
 */
class NodeStore(private val context: Context) {
    private val recentKey = stringPreferencesKey("recent_nodes_v2")
    private val resumeKey = stringPreferencesKey("resume_origin")

    val recentNodes: Flow<List<RecentNode>> = context.hailuoNodeDataStore.data.map { prefs ->
        parseRecent(prefs[recentKey])
    }

    /** 冷启动自动恢复的节点 origin；为空表示回到首屏。 */
    suspend fun getResumeOrigin(): String? {
        val raw = context.hailuoNodeDataStore.data.first()[resumeKey]?.trim().orEmpty()
        return raw.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    }

    suspend fun setResumeOrigin(origin: String?) {
        context.hailuoNodeDataStore.edit { prefs ->
            if (origin.isNullOrBlank()) prefs.remove(resumeKey) else prefs[resumeKey] = origin
        }
    }

    suspend fun addRecent(origin: String, username: String) {
        context.hailuoNodeDataStore.edit { prefs ->
            val cleanUser = sanitizeField(username)
            val next = (
                listOf(RecentNode(origin, cleanUser)) +
                    parseRecent(prefs[recentKey]).filterNot { it.origin == origin }
                ).take(MAX_RECENT)
            prefs[recentKey] = next.joinToString("\n") { node ->
                "${node.origin}\t${sanitizeField(node.username)}"
            }
        }
    }

    suspend fun removeRecent(origin: String) {
        context.hailuoNodeDataStore.edit { prefs ->
            val next = parseRecent(prefs[recentKey]).filterNot { it.origin == origin }
            prefs[recentKey] = next.joinToString("\n") { node ->
                "${node.origin}\t${sanitizeField(node.username)}"
            }
        }
    }

    private fun parseRecent(raw: String?): List<RecentNode> =
        raw.orEmpty()
            .split('\n')
            .mapNotNull { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                val parts = trimmed.split('\t', limit = 2)
                val origin = parts[0].trim()
                if (!origin.startsWith("https://") && !origin.startsWith("http://")) {
                    return@mapNotNull null
                }
                RecentNode(origin = origin, username = parts.getOrElse(1) { "" }.trim())
            }

    private fun sanitizeField(value: String): String =
        value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    private companion object {
        const val MAX_RECENT = 8
    }
}
