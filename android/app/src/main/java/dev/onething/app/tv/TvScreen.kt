package dev.onething.app.tv

import dev.onething.core.Agenda
import dev.onething.core.BoardColumn
import dev.onething.core.BoardColumns
import dev.onething.core.PomodoroPhase
import dev.onething.core.PomodoroTimer
import dev.onething.core.RelativeTime
import dev.onething.core.TaskBoard
import dev.onething.core.WorkItem
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

// What the TV screens show and what the remote does: the same as the Apple TV's (OneThingTV/TVScreen.swift).

/** When a task is due, as the TV says it ("Due in 3h", "Overdue · 2h ago"); [urgent] shows it in the warning color. */
data class TvWhen(val text: String, val urgent: Boolean) {
    companion object {
        /** Null for a task without a deadline (or one that's done). */
        fun of(item: WorkItem, now: Instant): TvWhen? {
            val due = item.deadline?.takeIf { !item.isDone } ?: return null
            val at = RelativeTime.format(due, now)
            return if (due.isBefore(now)) TvWhen("Overdue · $at", urgent = true) else TvWhen("Due $at", urgent = Duration.between(now, due) < Duration.ofHours(1))
        }
    }
}

/** A task on a card (Up next, the Board): its title, group and when it's due. */
data class TvCard(
    val id: UUID,
    val title: String,
    /** The group's name and color (`#rrggbb`, null: none set). */
    val group: String?,
    val groupColor: String?,
    val due: TvWhen?,
    /** "1 of 3 done" for a task with steps. */
    val progress: String?,
    /** The task a step belongs to ("Ship v2.4 release"), null for a top-level task. */
    val parentTitle: String?,
    val isDone: Boolean,
) {
    companion object {
        fun of(item: WorkItem, board: TaskBoard, now: Instant): TvCard {
            val group = board.groups.firstOrNull { it.id == item.groupId }
            val steps = item.selfAndDescendants.drop(1)
            return TvCard(
                id = item.id,
                title = titleOf(item),
                group = group?.name,
                groupColor = item.root.color ?: group?.color,
                due = TvWhen.of(item, now),
                progress = if (steps.isEmpty()) null else "${steps.count { it.isDone }} of ${steps.size} done",
                parentTitle = item.parent?.title,
                isDone = item.isDone,
            )
        }

        /** The title with its icon in front (an emoji set in the other apps). */
        fun titleOf(item: WorkItem): String = item.icon?.takeIf { it.isNotEmpty() }?.let { "$it ${item.title}" } ?: item.title
    }
}

/** The task to do now, as big as the TV can make it. */
data class TvHero(
    val card: TvCard,
    /** A reminder that's gone off ("Review closes at 5 pm"), null when none. */
    val reminder: String?,
    /** "Step 2 of 3" for a step of a task done in order. */
    val step: String?,
) {
    val id: UUID get() = card.id
}

/** The focus timer (🍅), shown big while it runs or is paused. */
data class TvFocusClock(
    /** "Focus", "Short break", "Long break". */
    val label: String,
    /** Time left, "24:59". */
    val time: String,
    /** How much of this phase has gone (0 to 1). */
    val fraction: Float,
    val isPaused: Boolean,
    val isBreak: Boolean,
    /** The task this session is for. */
    val taskTitle: String?,
) {
    companion object {
        /** Null when the timer is off. */
        fun of(board: TaskBoard, now: Instant): TvFocusClock? {
            val timer = board.pomodoro
            if (timer.phase == PomodoroPhase.IDLE || (!timer.isRunning && timer.pausedRemaining == null)) return null
            val total = timer.settings.durationOf(timer.phase).toMillis()
            val left = timer.remaining(now).toMillis()
            val seconds = (left + 999) / 1000
            return TvFocusClock(
                label = when (timer.phase) {
                    PomodoroPhase.SHORT_BREAK -> "Short break"
                    PomodoroPhase.LONG_BREAK -> "Long break"
                    else -> "Focus"
                },
                time = String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60),
                fraction = if (total > 0) (1f - left.toFloat() / total).coerceIn(0f, 1f) else 0f,
                isPaused = !timer.isRunning,
                isBreak = timer.phase.isBreak,
                taskTitle = timer.itemId?.let { board.find(it) }?.let { TvCard.titleOf(it) },
            )
        }
    }
}

/** The time tracker (⏱) running on a task. */
data class TvTracker(
    val title: String,
    /** Time so far, "40:05" or "1:02:09". */
    val elapsed: String,
) {
    companion object {
        /** Null when no task is being timed. */
        fun of(board: TaskBoard, now: Instant): TvTracker? {
            val running = board.runningTimer(now) ?: return null
            val s = Duration.between(running.entry.start, now).seconds.coerceAtLeast(0)
            val clock = if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60) else String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
            return TvTracker(TvCard.titleOf(running.item), clock)
        }
    }
}

/** What the Now and Done screens show: the one thing, Up next and what's done today (the clocks are [TvFocusClock] and [TvTracker]). */
data class TvScreen(
    val hero: TvHero?,
    val upNext: List<TvCard>,
    /** What got done today, newest first. */
    val done: List<TvCard>,
    /** A line to feel good about it (null until something is done). */
    val cheer: String?,
    /** How many tasks wait until later (said under an empty screen). */
    val waitingCount: Int,
) {
    val doneToday: Int get() = done.size

    companion object {
        const val UP_NEXT = 5

        /** Shown when there's nothing to do now. */
        const val EMPTY = "Nothing needs you right now. Enjoy it."

        fun build(board: TaskBoard, now: Instant, zone: ZoneId = ZoneId.systemDefault(), upNextLimit: Int = UP_NEXT): TvScreen {
            val dashboard = Agenda.build(board, now)
            val hero = dashboard.focus?.let { entry ->
                TvHero(TvCard.of(entry.item, board, now), entry.dueReminder?.message?.takeIf { entry.needsAttention }, entry.stepLabel)
            }
            val done = Agenda.doneToday(board, now, zone)
            return TvScreen(
                hero = hero,
                upNext = dashboard.now.filter { it.item.id != hero?.id }.take(upNextLimit.coerceAtLeast(0)).map { TvCard.of(it.item, board, now) },
                done = done.map { TvCard.of(it, board, now) },
                cheer = Agenda.cheer(done.size),
                waitingCount = dashboard.waiting.size,
            )
        }
    }
}

/** What a button of the remote does to the focus timer. */
sealed interface TvRemoteAction {
    /** A focus session on this task (null: on its own). */
    data class Start(val id: UUID?) : TvRemoteAction

    data object Pause : TvRemoteAction

    data object Resume : TvRemoteAction
}

/** The remote's media buttons. Most remotes have one Play/Pause; some have a Play and a Pause. */
enum class TvMediaKey {
    PLAY_PAUSE, PLAY, PAUSE;

    companion object {
        /** The button with this key code (android.view.KeyEvent), or null when it isn't one of them. */
        fun of(keyCode: Int): TvMediaKey? = when (keyCode) {
            android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> PLAY_PAUSE
            android.view.KeyEvent.KEYCODE_MEDIA_PLAY -> PLAY
            android.view.KeyEvent.KEYCODE_MEDIA_PAUSE -> PAUSE
            else -> null
        }
    }
}

object TvRemote {
    /**
     * Off: a session starts on the task shown. Running: it pauses. Paused: it goes on. A Play button on its own never
     * pauses, and a Pause button never starts (null: nothing to do).
     */
    fun action(key: TvMediaKey, timer: PomodoroTimer, hero: UUID?): TvRemoteAction? = when {
        timer.isRunning -> TvRemoteAction.Pause.takeIf { key != TvMediaKey.PLAY }
        key == TvMediaKey.PAUSE -> null
        timer.phase != PomodoroPhase.IDLE && timer.pausedRemaining != null -> TvRemoteAction.Resume
        else -> TvRemoteAction.Start(hero)
    }

    /** What the focus timer's own button says (for remotes without Play/Pause, and to say what Play/Pause does). */
    fun label(timer: PomodoroTimer): String = when (action(TvMediaKey.PLAY_PAUSE, timer, null)) {
        TvRemoteAction.Pause -> "Pause the timer"
        TvRemoteAction.Resume -> "Carry on"
        else -> "Start a ${timer.settings.focusMinutes}-minute focus session"
    }
}

/** What the TV asks before marking a task done. */
data class TvDoneQuestion(val title: String, val message: String, val button: String) {
    companion object {
        /** A task with open subtasks says they're marked done with it (as on the phone); any other task, that it moves on. */
        fun of(item: WorkItem): TvDoneQuestion {
            val open = item.children.count { !it.isDone }
            if (open == 0) return TvDoneQuestion("Mark “${item.title}” done?", "It moves to Done, and the next thing comes up.", "Mark done")
            val which = if (open == 1) "1 open subtask. It’s" else "$open open subtasks. They’re"
            return TvDoneQuestion("Also mark the open subtasks as done?", "“${item.title}” has $which marked done with it.", "Mark all done")
        }
    }
}

/** A column of the Board on the TV (read only). */
data class TvColumn(val title: String, val cards: List<TvCard>) {
    companion object {
        /** Inbox, Next, Doing and Done (the last two weeks), every group together, in the order the other apps show them. */
        fun all(board: TaskBoard, now: Instant): List<TvColumn> {
            val columns = BoardColumns.of(board.items.filter { it.archivedAt == null }, now)
            return listOf(BoardColumn.INBOX to "Inbox", BoardColumn.NEXT to "Next", BoardColumn.DOING to "Doing", BoardColumn.DONE to "Done")
                .map { (column, title) -> TvColumn(title, columns[column].orEmpty().map { TvCard.of(it, board, now) }) }
        }
    }
}

/** A task's details on the TV: what it is, its steps, reminders and notes. */
data class TvDetails(val card: TvCard, val details: String?, val steps: List<Step>, val notes: List<NoteLine>, val reminders: List<String>) {
    /** A description too long to stand beside the lists: it goes where the remote can scroll it. */
    val isLong: Boolean get() = details != null && (details.length > 220 || details.lines().size > 4)

    data class Step(val title: String, val isDone: Boolean, val depth: Int)

    /** [meta]: who wrote it and when ("You · 2h ago"). */
    data class NoteLine(val text: String, val meta: String)

    companion object {
        fun of(item: WorkItem, board: TaskBoard, now: Instant): TvDetails {
            fun rows(children: List<WorkItem>, depth: Int): List<Step> =
                children.flatMap { listOf(Step(TvCard.titleOf(it), it.isDone, depth)) + rows(it.children, depth + 1) }
            return TvDetails(
                card = TvCard.of(item, board, now),
                details = item.details?.trim()?.ifEmpty { null },
                steps = rows(item.children, 0),
                notes = item.notes.sortedByDescending { it.at }.map { NoteLine(it.text, "${it.author.displayName} · ${RelativeTime.format(it.at, now)}") },
                reminders = item.reminders.filter { it.isPending }.sortedBy { it.dueAt }.map { "${it.message} · ${RelativeTime.format(it.dueAt, now)}" },
            )
        }
    }
}

object TvCelebration {
    /** Only when the count went up while the screen was showing (not at launch, not when a task was reopened). */
    fun shouldCelebrate(previous: Int?, current: Int): Boolean = previous != null && current > previous

    /** Not while the [cheer] covers the screen: a quick second press would act on the next task, which nobody has read yet. */
    fun takesSelect(cheer: String?): Boolean = cheer == null
}

/** How a list follows the remote: what's in focus stays clear of the list's edges, which the TV may cut off. */
object TvScroll {
    /** How far to scroll (negative: back up) so that what's [size] tall at [offset] shows whole, [top] and [bottom] clear of the edges. */
    fun distance(offset: Float, size: Float, height: Float, top: Float, bottom: Float): Float {
        val above = offset - top
        val below = offset + size - (height - bottom)
        return when {
            // Taller than the room there is: its top shows.
            above < 0 || size > height - top - bottom -> above
            below > 0 -> below
            else -> 0f
        }
    }
}
