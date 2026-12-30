package dev.onething.app.tv

import android.view.KeyEvent
import dev.onething.core.Actor
import dev.onething.core.ActorKind
import dev.onething.core.Agenda
import dev.onething.core.NewTask
import dev.onething.core.PomodoroTimer
import dev.onething.core.Stage
import dev.onething.core.TaskBoard
import dev.onething.core.setStage
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the TV shows on its Now screen, its Board and Done, and what the remote's buttons do (as TVScreenTests in Swift). */
class TvScreenTest {
    private val now = Instant.ofEpochSecond(1_800_000_000)
    private val utc = ZoneId.of("UTC")

    private fun ago(seconds: Long) = now.minusSeconds(seconds)

    private fun board(vararg titles: String) = TaskBoard().also { b -> titles.forEach { b.addTask(NewTask(it), now = ago(3600)) } }

    private fun screen(board: TaskBoard) = TvScreen.build(board, now, utc)

    @Test
    fun `the hero is the one thing to do now and Up next is what follows`() {
        val board = board("One", "Two", "Three")
        val expected = Agenda.build(board, now)
        val screen = screen(board)
        assertEquals(expected.focus?.item?.id, screen.hero?.id)
        assertEquals(expected.now.map { it.item.title }.filter { it != screen.hero?.card?.title }, screen.upNext.map { it.title })
        assertFalse("the hero isn't repeated in Up next", screen.upNext.any { it.id == screen.hero?.id })
    }

    @Test
    fun `Up next shows at most five tasks`() {
        val board = board(*(1..9).map { "Task $it" }.toTypedArray())
        assertEquals(5, screen(board).upNext.size)
        assertEquals(3, TvScreen.build(board, now, utc, upNextLimit = 3).upNext.size)
    }

    @Test
    fun `the hero says its group and color`() {
        val board = TaskBoard()
        val group = board.addGroup("Garden", "#10b981", now = now)
        board.addTask(NewTask("Water the tomatoes", groupId = group.id), now = now)
        val card = screen(board).hero!!.card
        assertEquals("Garden", card.group)
        assertEquals("#10b981", card.groupColor)
    }

    @Test
    fun `the hero says when it's due or overdue`() {
        val board = TaskBoard()
        board.addTask(NewTask("Send the invoice", deadline = now.plusSeconds(3 * 3600)), now = now)
        assertEquals(TvWhen("Due in 3h", urgent = false), screen(board).hero?.card?.due)
        val late = TaskBoard()
        late.addTask(NewTask("Pay the bill", deadline = ago(2 * 3600)), now = ago(86_400))
        assertEquals(TvWhen("Overdue · 2h ago", urgent = true), screen(late).hero?.card?.due)
        val soon = TaskBoard()
        soon.addTask(NewTask("Join the call", deadline = now.plusSeconds(1800)), now = now)
        assertEquals(TvWhen("Due in 30m", urgent = true), screen(soon).hero?.card?.due)
    }

    @Test
    fun `a due reminder is said on the hero`() {
        val board = TaskBoard()
        val task = board.addTask(NewTask("Reply to the review"), now = now)
        board.addReminder(task.id, ago(60), "Review closes at 5 pm", now = ago(120))
        assertEquals("Review closes at 5 pm", screen(board).hero?.reminder)
    }

    @Test
    fun `nothing to do shows no task`() {
        val screen = screen(TaskBoard())
        assertNull(screen.hero)
        assertTrue(screen.upNext.isEmpty())
        assertEquals("Nothing needs you right now. Enjoy it.", TvScreen.EMPTY)
    }

    @Test
    fun `done today counts and cheers`() {
        val board = board("One", "Two", "Three")
        assertEquals(0, screen(board).doneToday)
        assertNull(screen(board).cheer)
        board.complete(board.items[0].id, now = ago(60))
        board.complete(board.items[1].id, now = ago(30))
        val screen = screen(board)
        assertEquals(2, screen.doneToday)
        assertEquals(Agenda.cheer(2), screen.cheer)
        assertEquals("newest first", listOf("Two", "One"), screen.done.map { it.title })
    }

    @Test
    fun `the focus timer shows while it runs and when paused`() {
        val board = board("Write the report")
        assertNull("no timer shown when it isn't on", TvFocusClock.of(board, now))
        board.startFocus(board.items[0].id, now = ago(5 * 60))
        val running = TvFocusClock.of(board, now)!!
        assertEquals("20:00", running.time)
        assertEquals("Focus", running.label)
        assertEquals("Write the report", running.taskTitle)
        assertFalse(running.isPaused)
        assertEquals(0.2f, running.fraction, 0.001f)
        board.pauseFocus(Actor.USER, now)
        val paused = TvFocusClock.of(board, now.plusSeconds(600))!!
        assertTrue(paused.isPaused)
        assertEquals("paused: the time stands still", "20:00", paused.time)
    }

    @Test
    fun `the time tracker shows the task being timed`() {
        val board = board("Fix the login")
        assertNull(TvTracker.of(board, now))
        board.startTimer(board.items[0].id, now = ago(40 * 60 + 5))
        assertEquals(TvTracker("Fix the login", "40:05"), TvTracker.of(board, now))
        assertEquals("1:02:09", TvTracker.of(board, now.plusSeconds(22 * 60 + 4))?.elapsed)
    }

    @Test
    fun `Play Pause starts, pauses and resumes the focus timer`() {
        val board = board("One")
        val hero = board.items[0].id
        fun press() = TvRemote.action(TvMediaKey.PLAY_PAUSE, board.pomodoro, hero)
        assertEquals(TvRemoteAction.Start(hero), press())
        assertEquals("Start a 25-minute focus session", TvRemote.label(board.pomodoro))
        board.startFocus(hero, now = now)
        assertEquals(TvRemoteAction.Pause, press())
        assertEquals("Pause the timer", TvRemote.label(board.pomodoro))
        board.pauseFocus(Actor.USER, now)
        assertEquals(TvRemoteAction.Resume, press())
        assertEquals("Carry on", TvRemote.label(board.pomodoro))
        assertEquals("nothing to do: a focus session on its own", TvRemoteAction.Start(null), TvRemote.action(TvMediaKey.PLAY_PAUSE, PomodoroTimer(), null))
    }

    @Test
    fun `a Play button never pauses and a Pause button never starts`() {
        val board = board("One")
        val hero = board.items[0].id
        assertNull(TvRemote.action(TvMediaKey.PAUSE, board.pomodoro, hero))
        assertEquals(TvRemoteAction.Start(hero), TvRemote.action(TvMediaKey.PLAY, board.pomodoro, hero))
        board.startFocus(hero, now = now)
        assertNull(TvRemote.action(TvMediaKey.PLAY, board.pomodoro, hero))
        assertEquals(TvRemoteAction.Pause, TvRemote.action(TvMediaKey.PAUSE, board.pomodoro, hero))
        board.pauseFocus(Actor.USER, now)
        assertNull(TvRemote.action(TvMediaKey.PAUSE, board.pomodoro, hero))
        assertEquals(TvRemoteAction.Resume, TvRemote.action(TvMediaKey.PLAY, board.pomodoro, hero))
    }

    @Test
    fun `only the media buttons run the timer`() {
        assertEquals(TvMediaKey.PLAY_PAUSE, TvMediaKey.of(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertEquals(TvMediaKey.PLAY, TvMediaKey.of(KeyEvent.KEYCODE_MEDIA_PLAY))
        assertEquals(TvMediaKey.PAUSE, TvMediaKey.of(KeyEvent.KEYCODE_MEDIA_PAUSE))
        assertNull(TvMediaKey.of(KeyEvent.KEYCODE_DPAD_CENTER))
        assertNull(TvMediaKey.of(KeyEvent.KEYCODE_BACK))
    }

    @Test
    fun `the Board has four columns in order, without archived tasks`() {
        val board = board("Inbox task", "Next task", "Doing task", "Done task", "Old task")
        board.setStage(board.items[0].id, Stage.INBOX, now = now)
        board.setStage(board.items[1].id, Stage.NEXT, now = now)
        board.setStage(board.items[2].id, Stage.DOING, now = now)
        board.complete(board.items[3].id, now = now)
        board.complete(board.items[4].id, now = now)
        board.archive(board.items[4].id, now = now)
        val columns = TvColumn.all(board, now)
        assertEquals(listOf("Inbox", "Next", "Doing", "Done"), columns.map { it.title })
        assertEquals(listOf(listOf("Inbox task"), listOf("Next task"), listOf("Doing task"), listOf("Done task")), columns.map { c -> c.cards.map { it.title } })
    }

    @Test
    fun `a Board card says its progress and when it's due`() {
        val board = TaskBoard()
        val parent = board.addTask(NewTask("Move house", deadline = now.plusSeconds(2 * 86_400 + 60)), now = now)
        val steps = board.addSteps(parent.id, listOf("Pack", "Drive"), null, now = now)
        board.complete(steps[0].id, now = now)
        val card = TvColumn.all(board, now).flatMap { it.cards }.first { it.title == "Move house" }
        assertEquals("1 of 2 done", card.progress)
        assertEquals(TvWhen("Due in 2d", urgent = false), card.due)
    }

    @Test
    fun `details list steps, and notes newest first`() {
        val board = TaskBoard()
        val task = board.addTask(NewTask("Plan the trip"), now = now)
        val steps = board.addSteps(task.id, listOf("Book flights", "Find a hotel"), null, now = now)
        board.addSteps(steps[0].id, listOf("Compare prices"), null, now = now)
        board.addNote(task.id, "Ask Sam about dates", now = ago(600))
        board.addNote(task.id, "Budget is 2000", Actor(ActorKind.AGENT, "claude"), ago(60))
        val details = TvDetails.of(board.items[0], board, now)
        assertEquals(listOf("Book flights" to 0, "Compare prices" to 1, "Find a hotel" to 0), details.steps.map { it.title to it.depth })
        assertEquals(listOf("Budget is 2000", "Ask Sam about dates"), details.notes.map { it.text })
        assertEquals("Agent: claude · 1m ago", details.notes.first().meta)
    }

    @Test
    fun `a long description goes where the remote can scroll it`() {
        val board = TaskBoard()
        fun details(text: String?) = TvDetails.of(board.addTask(NewTask("Plan the trip", details = text), now = now), board, now)
        assertFalse(details(null).isLong)
        assertFalse(details("Two weeks in June.").isLong)
        assertTrue(details("Two weeks in June. ".repeat(20)).isLong)
        assertTrue(details("One\nTwo\nThree\nFour\nFive").isLong)
    }

    @Test
    fun `marking a parent done asks about its open subtasks first`() {
        val board = TaskBoard()
        val trip = board.addTask(NewTask("Plan the trip"), now = now)
        val steps = board.addSteps(trip.id, listOf("Book flights", "Find a hotel"), null, now = now)
        assertEquals(
            TvDoneQuestion("Also mark the open subtasks as done?", "“Plan the trip” has 2 open subtasks. They’re marked done with it.", "Mark all done"),
            TvDoneQuestion.of(board.get(trip.id)),
        )
        val step = TvDoneQuestion.of(board.get(steps[0].id))
        assertEquals("Mark “Book flights” done?", step.title)
        assertEquals("Mark done", step.button)
        board.complete(steps[0].id, now = now)
        assertEquals("“Plan the trip” has 1 open subtask. It’s marked done with it.", TvDoneQuestion.of(board.get(trip.id)).message)
    }

    @Test
    fun `a celebration is only for newly done tasks`() {
        assertTrue(TvCelebration.shouldCelebrate(2, 3))
        assertFalse(TvCelebration.shouldCelebrate(3, 3))
        assertFalse("reopened: nothing to celebrate", TvCelebration.shouldCelebrate(3, 2))
        assertFalse("the first time the screen shows: no party", TvCelebration.shouldCelebrate(null, 4))
    }

    @Test
    fun `Select does nothing to the next task while the celebration shows`() {
        assertFalse(TvCelebration.takesSelect("4 done today. Keep it going!"))
        assertFalse("without a cheer it's still a celebration", TvCelebration.takesSelect(""))
        assertTrue(TvCelebration.takesSelect(null))
    }

    @Test
    fun `a list scrolls until the focused item is clear of the edge the TV may cut off`() {
        fun scroll(offset: Float, size: Float = 80f) = TvScroll.distance(offset, size, height = 400f, top = 8f, bottom = 35f)
        assertEquals("in the clear already", 0f, scroll(100f))
        assertEquals("whole, but in the overscan", 15f, scroll(300f))
        assertEquals("below the screen", 135f, scroll(420f))
        assertEquals("above it", -58f, scroll(-50f))
        assertEquals("too tall to show whole: its top", 92f, scroll(100f, size = 500f))
    }

    @Test
    fun `the demo board fills the TV`() {
        val board = dev.onething.app.DemoBoard.board(now, utc)
        val screen = screen(board)
        assertEquals("Reply to the security review", screen.hero?.card?.title)
        assertNotNull(screen.hero?.reminder)
        assertEquals(5, screen.upNext.size)
        assertNotNull(TvTracker.of(board, now))
        assertTrue(TvColumn.all(board, now).all { it.cards.isNotEmpty() })
        assertTrue(Duration.between(board.runningTimer(now)!!.entry.start, now).toMinutes() == 40L)
    }
}
