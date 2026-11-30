package io.github.botondjani.todo.data

import java.time.Duration
import java.time.LocalDateTime

const val DEFAULT_MINUTES = 30

data class Suggestion(val item: Item, val from: LocalDateTime, val to: LocalDateTime)

/**
 * "Ma jól megcsinálható": up to 3 todos that fit into today's free time (now → [dayEnd], minus [busy]),
 * highest displayed priority first. Each pick reserves its duration so picks don't overlap.
 */
fun suggest(
    items: List<Item>,
    busy: List<ClosedRange<LocalDateTime>>,
    now: LocalDateTime,
    dayEnd: LocalDateTime,
    limit: Int = 3,
): List<Suggestion> {
    val gaps = freeGaps(busy, now, dayEnd).toMutableList()
    val candidates = items.filter { it.scheduledAt == null && !isForToday(it, now) }.sortedForDisplay(now)
    val picks = mutableListOf<Suggestion>()
    for (item in candidates) {
        if (picks.size == limit) break
        val minutes = (item.durationMinutes ?: DEFAULT_MINUTES).toLong()
        val i = gaps.indexOfFirst { Duration.between(it.start, it.endInclusive).toMinutes() >= minutes }
        if (i < 0) continue
        val gap = gaps[i]
        picks += Suggestion(item, gap.start, gap.endInclusive)
        gaps[i] = gap.start.plusMinutes(minutes)..gap.endInclusive
    }
    return picks
}

fun freeGaps(busy: List<ClosedRange<LocalDateTime>>, from: LocalDateTime, to: LocalDateTime): List<ClosedRange<LocalDateTime>> {
    val gaps = mutableListOf<ClosedRange<LocalDateTime>>()
    var cursor = from
    for (b in busy.sortedBy { it.start }) {
        if (b.endInclusive <= cursor) continue
        if (b.start >= to) break
        if (b.start > cursor) gaps += cursor..b.start
        cursor = maxOf(cursor, b.endInclusive)
    }
    if (cursor < to) gaps += cursor..to
    return gaps
}
