package com.veritas.musicplayer.stats

data class EntityTotals(
    val entityId: Long, val name: String, val sortKey: String,
    val listenedMs: Long, val plays: Long,
)

data class EntityAllTime(
    val listenedMs: Long, val plays: Long,
    val timeRank: Int, val playsRank: Int,
)

/** null = no listens, shown as "Not ranked yet". */
fun allTimeFor(entityId: Long, all: List<EntityTotals>): EntityAllTime? {
    val me = all.firstOrNull { it.entityId == entityId } ?: return null
    fun rank(value: (EntityTotals) -> Long): Int = 1 + all.count { o ->
        o.entityId != me.entityId && (
                value(o) > value(me) ||
                        (value(o) == value(me) && (o.sortKey < me.sortKey ||
                                (o.sortKey == me.sortKey && o.entityId < me.entityId)))
                )
    }
    return EntityAllTime(me.listenedMs, me.plays, rank { it.listenedMs }, rank { it.plays })
}