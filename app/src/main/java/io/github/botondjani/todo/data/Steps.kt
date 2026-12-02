package io.github.botondjani.todo.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A small step inside a todo ("tej", "kenyér" for "Bevásárlás"); goes with its todo. */
@Entity(
    tableName = "steps",
    indices = [Index("itemId")],
    foreignKeys = [ForeignKey(entity = Item::class, parentColumns = ["id"], childColumns = ["itemId"], onDelete = ForeignKey.CASCADE)],
)
data class Step(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: Long,
    val title: String,
    val done: Boolean = false,
)
