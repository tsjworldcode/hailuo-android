package io.github.tsjworldcode.hailuome.data

/** 最近使用的节点（只保存 origin；username 字段仅兼容旧版本本地记录，不再展示或新写入）。 */
data class RecentNode(
    val origin: String,
    val username: String = "",
)
