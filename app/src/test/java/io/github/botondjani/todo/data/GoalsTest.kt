package io.github.botondjani.todo.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GoalsTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .allowMainThreadQueries().build()
    private val dao = db.dao()
    private val today = LocalDate.of(2026, 11, 30)

    @After fun close() = db.close()

    @Test fun progressCountsMilestonesAndTodos() {
        val ms = listOf(Milestone(1, 1, completedAt = Instant.EPOCH), Milestone(2, 1))
        val items = listOf(Item(title = "a", status = ItemStatus.DONE), Item(title = "b"))
        assertEquals(0.5f, goalProgress(ms, items))
        assertEquals(0f, goalProgress(emptyList(), emptyList()))
    }

    @Test fun completedGoalGoesToTrophyWall() = runBlocking {
        val goal = Goal(id = 1, title = "Balatonman 2027")
        dao.upsert(goal)
        dao.completeGoal(goal, Instant.now(), today)
        assertEquals(emptyList<Goal>(), dao.openGoals().first())
        val trophy = dao.achievements().first().single()
        assertEquals("Balatonman 2027" to today, trophy.title to trophy.date)
    }

    @Test fun deletingGoalKeepsTodosUnlinked() = runBlocking {
        dao.upsert(Goal(id = 1, title = "Cél"))
        dao.upsert(Milestone(id = 5, goalId = 1, title = "Lépés"))
        val itemId = dao.insert(Item(title = "Teendő", goalId = 1, milestoneId = 5))
        dao.delete(Goal(id = 1, title = "Cél"))
        val item = dao.item(itemId)!!
        assertNull(item.goalId)
        assertNull(item.milestoneId)
        assertEquals(emptyList<Milestone>(), dao.milestones().first())
    }

    @Test fun deletingPlaceKeepsTodo() = runBlocking {
        val placeId = dao.insert(Place(name = "bolt", latitude = 47.5, longitude = 19.0))
        val itemId = dao.insert(Item(title = "Tej", placeId = placeId))
        assertEquals(listOf(itemId), dao.openTodosAt(placeId).map { it.id })
        dao.delete(dao.places().first().single())
        assertNull(dao.item(itemId)!!.placeId)
    }

    @Test fun deletingMilestoneKeepsTodoOnGoal() = runBlocking {
        dao.upsert(Goal(id = 1, title = "Cél"))
        val milestone = Milestone(id = 5, goalId = 1, title = "Lépés")
        dao.upsert(milestone)
        val itemId = dao.insert(Item(title = "Teendő", goalId = 1, milestoneId = 5))
        dao.delete(milestone)
        assertEquals(1L to null, dao.item(itemId)!!.let { it.goalId to it.milestoneId })
    }
}
