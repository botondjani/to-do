package io.github.botondjani.todo.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate

/** Long-term goal: milestones and linked todos, all added by hand. Done → trophy wall. */
@Entity(tableName = "goals")
data class Goal(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String = "",
    val targetDate: LocalDate? = null,
    val createdAt: Instant = Instant.now(),
    val completedAt: Instant? = null,
)

@Entity(tableName = "milestones", indices = [Index("goalId")])
data class Milestone(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val goalId: Long,
    val title: String = "",
    val targetDate: LocalDate? = null,
    val completedAt: Instant? = null,
)

enum class AchievementType { GOAL, RECORD }

@Entity(tableName = "achievements")
data class Achievement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: AchievementType,
    val date: LocalDate,
    val title: String,
    val goalId: Long? = null,
)

/** Share of finished milestones and linked todos, 0..1. */
fun goalProgress(milestones: List<Milestone>, items: List<Item>): Float {
    val total = milestones.size + items.size
    if (total == 0) return 0f
    val done = milestones.count { it.completedAt != null } + items.count { it.status == ItemStatus.DONE }
    return done.toFloat() / total
}
