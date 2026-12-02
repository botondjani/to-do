package io.github.botondjani.todo.data

import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime

/** What "Mit csináljak most?" suggests, and why. */
class NowPick(val item: Item, val reason: String)

/**
 * One todo for right now: today's first, by priority (as the lists show them), the first that fits before the next
 * appointment (its estimate, or 30 minutes). Appointments themselves and [skip]ped ones aren't offered.
 */
fun whatNow(items: List<Item>, now: LocalDateTime, skip: Set<Long> = emptySet(), dayEnd: LocalTime = LocalTime.of(22, 0)): NowPick? {
    val open = items.filter { it.type == ItemType.TODO && it.status == ItemStatus.OPEN }
    val next = open.mapNotNull { it.scheduledAt }.filter { it > now }.minOrNull()
    val end = next ?: now.toLocalDate().atTime(dayEnd).takeIf { it > now } ?: now.plusHours(2)
    val free = Duration.between(now, end).toMinutes()
    val candidates = open.filter { it.scheduledAt == null && it.id !in skip }.sortedForDisplay(now)
    val pick = candidates.firstOrNull { (it.durationMinutes ?: DEFAULT_MINUTES) <= free } ?: candidates.firstOrNull() ?: return null
    val minutes = pick.durationMinutes ?: DEFAULT_MINUTES
    val reason = listOfNotNull(
        "mára szól".takeIf { isForToday(pick, now) },
        "P${displayedPriority(pick, now)}".takeIf { displayedPriority(pick, now) >= 4 },
        "≈$minutes perc",
        next?.let { "a következő időpontig ${free / 60} óra ${free % 60} perc van" },
    ).joinToString(" · ")
    return NowPick(pick, reason)
}
