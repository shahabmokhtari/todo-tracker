package dev.onething.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dev.onething.BuildConfig
import dev.onething.core.Actor
import dev.onething.core.Agenda
import dev.onething.core.BoardColumn
import dev.onething.core.BoardColumns
import dev.onething.core.BoardScope
import dev.onething.core.NewTaskPlace
import dev.onething.core.Outline
import dev.onething.core.OutlineLevel
import dev.onething.core.OutlineMoves
import dev.onething.core.OutlineOptions
import dev.onething.core.OutlinePathPart
import dev.onething.core.OutlineRow
import dev.onething.core.OutlineShow
import dev.onething.core.PlanDays
import dev.onething.core.PlanSettings
import dev.onething.core.PlannedMove
import dev.onething.core.Stage
import dev.onething.core.TimeReport
import dev.onething.core.addInPlace
import dev.onething.core.applyPlanned
import dev.onething.core.applyMove
import dev.onething.core.deleteLabel
import dev.onething.core.setColor
import dev.onething.core.setIcon
import dev.onething.core.labelsAdding
import dev.onething.core.setLabels
import dev.onething.core.setTags
import dev.onething.core.updateLabel
import dev.onething.core.plan
import dev.onething.core.unplan
import dev.onething.core.timeline
import dev.onething.core.BoardException
import dev.onething.core.Dashboard
import dev.onething.core.Energy
import dev.onething.core.NewTask
import dev.onething.core.BreakPrompt
import dev.onething.core.Breaks
import dev.onething.core.PhaseEnd
import dev.onething.core.PomodoroEventKind
import dev.onething.core.PomodoroPhase
import dev.onething.core.QuickCaptureParser
import dev.onething.core.Priority
import dev.onething.core.PomodoroSettings
import dev.onething.core.Reminders
import dev.onething.core.RunningTimer
import dev.onething.core.Snooze
import dev.onething.core.SnoozeChoice
import dev.onething.core.TaskBoard
import dev.onething.core.TaskChanges
import dev.onething.core.TaskLinks
import dev.onething.core.TaskSearch
import dev.onething.core.WorkItem
import dev.onething.core.LocalBoard
import dev.onething.core.sync.PhoneSync
import dev.onething.core.sync.PhoneSyncOutcome
import dev.onething.core.sync.SyncBackend
import dev.onething.core.sync.SyncSchedule
import dev.onething.core.sync.SyncSettings
import dev.onething.core.sync.SyncStatus
import dev.onething.core.vault.VaultStore
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Something just done that can be taken back (shown with an Undo button). */
data class Undoable(val message: String, val undo: () -> Unit)

/** The focus timer as the screen shows it. */
data class FocusState(
    val phase: PomodoroPhase = PomodoroPhase.IDLE,
    val running: Boolean = false,
    val endsAt: Instant? = null,
    val remaining: java.time.Duration = java.time.Duration.ZERO,
    val itemTitle: String? = null,
    val completed: Int = 0,
)

/**
 * The board on this phone: its tasks folder (the one store, [BoardHub.store]). A change shows at once and is saved
 * there right away, off the screen's thread. While the app is on screen ([whileOnScreen]) the lists follow the clock
 * (waiting tasks come back) and, syncing, the phone syncs on launch and resume, 5 s after a change and every minute;
 * with the app closed, WorkManager syncs (SyncHub).
 */
class BoardViewModel(application: Application, private val savedState: SavedStateHandle) : AndroidViewModel(application), BoardHub.LiveBoard {
    // The tasks folder, opened off the screen's thread (the first time, board.json moves in): null until then.
    private var opened: LocalBoard.Opened? = null
    private val store: VaultStore? get() = opened?.store

    /** While the tasks move from the old board file into the tasks folder (the first start): what to say. */
    var moving: String? by mutableStateOf(
        if (LocalBoard.needsMove(application.filesDir)) "Moving your tasks into a tasks folder on this phone…" else null,
    )
        private set
    private val prefs = application.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
    private var board: TaskBoard

    var dashboard: Dashboard by mutableStateOf(Dashboard(null, emptyList(), emptyList(), emptyMap()))
        private set

    /** Today's energy line ("⚡ 3 of 10 planned today."), when there's something to say. */
    var energyToday: String? by mutableStateOf(null)
        private set

    /** Today's plan takes more energy than there is in a day (the line is a warning then). */
    var energyOver: Boolean by mutableStateOf(false)
        private set

    /** How much energy there is in a day. */
    var dailyEnergy: Int by mutableStateOf(Energy.DEFAULT_PER_DAY)
        private set

    /** Goes up with every redraw of the lists, so what shows a task (its details) redraws too. */
    var version: Int by mutableIntStateOf(0)
        private set

    /** What's typed in the search box ("" shows the lists as usual). */
    var query: String by mutableStateOf("")
        private set

    /** The tasks the search finds: open ones first, then done ones (null: not searching). */
    var searchResults: List<WorkItem>? by mutableStateOf(null)
        private set

    /** Light, dark, or as the phone is ("system"); kept on this phone. */
    var theme: String by mutableStateOf(prefs.getString("theme", "system") ?: "system")
        private set

    /** Shaking the phone opens Send feedback (on unless switched off in Settings); kept on this phone. */
    var shakeToFeedback: Boolean by mutableStateOf(prefs.getBoolean("shake-to-feedback", true))
        private set

    fun chooseShakeToFeedback(on: Boolean) {
        shakeToFeedback = on
        prefs.edit().putBoolean("shake-to-feedback", on).apply()
    }

    /** How long focus sessions and breaks last. */
    val focusSettings: PomodoroSettings get() = board.pomodoro.settings

    /** Each group's color (#rrggbb), or null. */
    var groupColors: Map<UUID, String?> by mutableStateOf(emptyMap())
        private set

    // The reminder alarm set last (set again when it changes, and back in the app).
    private var scheduledReminder: Instant? = null
    private var reminderSet = false

    /** What got done today (newest first): something to look back on. */
    var doneToday: List<WorkItem> by mutableStateOf(emptyList())
        private set
    var groups: List<Pair<UUID, String>> by mutableStateOf(emptyList())
        private set
    var selectedGroup: UUID? by mutableStateOf(null)
        private set
    var status: String? by mutableStateOf(null)
    var undoable: Undoable? by mutableStateOf(null)
    var readOnly: Boolean by mutableStateOf(false)
        private set

    /** The clock the screen shows (moves every second: the focus timer, the task timer, the break). */
    var now: Instant by mutableStateOf(Instant.now())
        private set

    /** The focus timer as it is now (a copy, so the screen redraws when it changes). */
    var focus: FocusState by mutableStateOf(FocusState())
        private set

    /** The task being timed, and since when (null: no timer runs). */
    var timer: RunningTimer? by mutableStateOf(null)
        private set

    /** The break to show full screen now (or "Break's over"), or null. */
    var breakPrompt: BreakPrompt? by mutableStateOf(null)
        private set

    /** Whether the app is on screen (off screen, a change from a notification or a widget syncs through WorkManager). */
    var appVisible: Boolean = true

    /** Called when the focus timer's coming ends change (the app sets alarms for them); told at once when set. */
    var onPhaseEnds: (List<PhaseEnd>) -> Unit = {}
        set(value) {
            field = value
            scheduled?.let { value(it) }
        }

    // The break this app saw (shown, or hidden with "I'm taking it"), and the ones answered.
    private var seenBreak: Instant? = null
    private var dismissedBreak: Instant? = null
    private var dismissedOver: Instant? = null
    private var scheduled: List<PhaseEnd>? = null

    // Changes on their way to the tasks folder: until the last is saved, the board on screen shows them already.
    private var writing = 0

    // Reminders being told and marked in the tasks folder right now.
    private var delivering = false

    // ---- Sync with your other devices: its state (the actions are at the end) ----

    private var phoneSync: PhoneSync? = null
    private val syncSchedule = SyncSchedule()

    var syncOn: Boolean by mutableStateOf(false)
        private set
    var syncBusy: Boolean by mutableStateOf(false)
        private set
    var syncStatus: SyncStatus by mutableStateOf(SyncStatus.EMPTY)
        private set

    /** Something to say about the last sync that isn't an error ("hasn't arrived yet"). */
    var syncNotice: String? by mutableStateOf(null)
        private set

    /** Why turning sync on (or Sync now) didn't work. */
    var syncMessage: String? by mutableStateOf(null)
        private set
    var syncLibrary: String by mutableStateOf(SyncSettings.DEFAULT_LIBRARY)
        private set

    /** The ways this phone can sync (Settings › Sync offers them), the first one first. */
    var syncBackends: List<SyncBackend> by mutableStateOf(emptyList())
        private set

    /** The one it syncs through (null: sync is off). */
    var syncBackend: SyncBackend? by mutableStateOf(null)
        private set

    /** This phone has synced with the others once (everything came in, its own went out). */
    var syncJoined: Boolean by mutableStateOf(false)
        private set

    /** The backend's token can't be read any more (restored to another phone): sign in again. */
    var syncNeedsSignIn: Boolean by mutableStateOf(false)
        private set

    /**
     * A made-up board (DemoBoard), for screenshots: a debug build started with `--ez demo true`. It lives in a folder
     * of its own, cleared on every start; the person's tasks, sync, widgets and alarms are left alone.
     */
    var demo: Boolean by mutableStateOf(DemoMode.wanted(BuildConfig.DEBUG, savedState.get<Boolean>(DemoBoard.EXTRA)))
        private set

    // Goes up when the board shown switches (into or out of the demo): what was on its way to the other one is dropped.
    private var generation = 0
    private var opening: kotlinx.coroutines.Job? = null

    init {
        // Shown once the tasks folder is open (just below); changes wait until then.
        board = TaskBoard()
        readOnly = true
        open()
        refresh()
    }

    /**
     * An intent came (the app opened again, from the launcher or a link): the demo board is left unless this one asks
     * for it too (and taken up when it does), so your own tasks never go into the demo's folder.
     */
    fun useIntent(demoExtra: Boolean?) {
        val next = DemoMode.next(demo, BuildConfig.DEBUG, demoExtra) ?: return
        demo = next
        savedState[DemoBoard.EXTRA] = next
        generation++
        if (BoardHub.live === this) BoardHub.live = null
        opened = null
        phoneSync = null
        board = TaskBoard()
        readOnly = true
        openTaskId = null
        requestedTaskId = null
        selectedGroup = null
        undoable = null
        status = null
        scheduled = null
        reminderSet = false
        open()
        refresh()
    }

    /** Leaves the demo board for your own tasks (the banner's button). */
    fun leaveDemo() = useIntent(null)

    /** Opens the tasks folder (or the demo's), off the screen's thread, then shows it. */
    private fun open() {
        val application = getApplication<Application>()
        val asDemo = demo
        val gen = generation
        opening?.cancel()
        opening = viewModelScope.launch {
            val local = withContext(Dispatchers.IO) { if (asDemo) openDemo(application) else BoardHub.local(application) }
            val sync = if (asDemo) null else withContext(Dispatchers.IO) { SyncHub.get(application) }
            val loaded = withContext(Dispatchers.IO) { runCatching { local.store?.snapshot() }.getOrNull() }
            if (gen != generation) return@launch
            opened = local
            phoneSync = sync
            moving = null
            showDeviceBoard(loaded)
            // From now on alarms and notification buttons change the tasks through this screen (the same store).
            if (!asDemo) BoardHub.live = this@BoardViewModel
            readSyncStatus { if (syncOn) SyncHub.startBackground(application) }
            reminderSet = false
            refresh()
            // A link that opened the app (a notification, a widget) waited for the tasks: it opens now.
            pendingLink?.let {
                pendingLink = null
                openLink(it)
            }
        }
    }

    /**
     * While the app is on screen (MainActivity runs it while started, and it stops when the app leaves the screen):
     * every second the clocks move and the focus timer moves on, every 30 s the lists follow the clock, and sync runs
     * when its schedule says so (5 s after a change, every minute). With the app closed, WorkManager syncs instead.
     */
    suspend fun whileOnScreen() {
        var seconds = 0
        while (true) {
            delay(1_000)
            tick(lists = ++seconds % 30 == 0)
            if (syncOn && !syncBusy && syncSchedule.due(Instant.now())) syncNow(asked = false)
        }
    }

    /** This phone's own board, as its tasks folder holds it (a board.json from a newer app: changes are off, nothing is overwritten). */
    private fun showDeviceBoard(snapshot: TaskBoard?) {
        val o = opened ?: return
        val s = o.store
        if (s == null || snapshot == null) {
            readOnly = true
            status = o.problem
            board = TaskBoard()
            return
        }
        readOnly = false
        o.problem?.let { status = it }
        s.problems.firstOrNull()?.let { status = "“${it.path}” couldn't be read (${it.message}). It's kept as it is." }
        board = snapshot
    }

    /** Back in the app: the alarms are set again (allowing exact alarms meanwhile makes them ring on time). */
    fun resume() {
        scheduled = null
        reminderSet = false
        refresh()
        reloadLocal()
        syncSchedule.soon()
    }

    override fun onCleared() {
        if (BoardHub.live === this) BoardHub.live = null
        super.onCleared()
    }

    fun refresh(deliver: Boolean = true) {
        now = Instant.now()
        // Reminders due now are told (once): with the app open, closed, or the phone locked. Told and marked as told
        // in the tasks folder, off the screen's thread (the redraw after it doesn't try again).
        if (deliver && !demo && !readOnly && !delivering && opened != null && Reminders.due(board, now).isNotEmpty()) {
            delivering = true
            val app = getApplication<Application>()
            val canNotify = ReminderAlarm.canNotify(app)
            // Marked in the tasks folder first (the change may be made again if a file changed underneath); told once saved.
            save(changed = false, at = now, mutate = { b, at -> ReminderAlarm.mark(b, at, canNotify) }) { result ->
                delivering = false
                result.getOrNull()?.takeIf { it.isNotEmpty() }?.let { told ->
                    ReminderAlarm.post(app, told)
                    syncSchedule.changed(Instant.now())
                    if (!appVisible) SyncHub.soonInBackground(app)
                }
                refresh(deliver = false)
            }
        }
        if (selectedGroup != null && board.groups.none { it.id == selectedGroup }) selectedGroup = null
        groups = board.groups.map { it.id to it.name }
        groupColors = board.groups.associate { it.id to it.color }
        dashboard = Agenda.build(board, now, selectedGroup)
        doneToday = Agenda.doneToday(board, now, ZoneId.systemDefault(), selectedGroup)
        energyToday = Energy.today(board, now, ZoneId.systemDefault())
        energyOver = Energy.overToday(board, now, ZoneId.systemDefault())
        dailyEnergy = board.dailyEnergy
        searchResults = TaskSearch.parse(query).takeIf { !it.isEmpty }?.let { search ->
            search.apply(board).filter { selectedGroup == null || it.groupId == selectedGroup }.sortedBy { it.isDone }
        }
        val nextReminder = if (readOnly) null else Reminders.nextAt(board, now)
        // While the tasks folder opens, the alarm set before stays as it is (the board shown is only a placeholder).
        if ((nextReminder != scheduledReminder || !reminderSet) && opened != null && !demo) {
            scheduledReminder = nextReminder
            reminderSet = true
            ReminderAlarm.schedule(getApplication(), nextReminder)
        }
        version++
        showTimers()
        if (!demo) updateWidgets()
    }

    /** The made-up board, in a folder of its own in the cache (made again on every start). */
    private fun openDemo(application: Application): LocalBoard.Opened {
        val root = java.io.File(application.cacheDir, "demo-vault")
        root.deleteRecursively()
        val zone = ZoneId.systemDefault()
        return LocalBoard.Opened(VaultStore.open(root, zone, legacyBoard = DemoBoard.board(Instant.now(), zone)), null, null)
    }

    // What the widgets were last told about (the board, its changes and order), and when.
    private var widgetKey = ""
    private var widgetsAt = Instant.EPOCH

    /** The board changed (or a while went by): the home-screen widgets show it again. */
    private fun updateWidgets() {
        val key = "${System.identityHashCode(board)}|${board.activity.size}|${board.activity.lastOrNull()?.at}|${board.nowOrder}|${board.nowArrangedAt}"
        if (key == widgetKey && Duration.between(widgetsAt, now) < Duration.ofMinutes(15)) return
        widgetKey = key
        widgetsAt = now
        Widgets.update(getApplication())
    }

    /** Searches as you type: words in the title or details, is:done, is:archived, group:work, #tag… */
    fun search(text: String) {
        query = text
        refresh()
    }

    /** An alarm, a notification button or a widget changes the board while the app runs: shown at once, then saved. */
    override fun applyOutside(action: (TaskBoard, Instant) -> Unit, done: (Result<Unit>) -> Unit) {
        if (opened == null || readOnly) {
            return done(Result.failure(BoardException(opened?.problem ?: "Your board is from a newer version of the app, so changes are off to protect it.")))
        }
        val at = Instant.now()
        try {
            action(board, at)
        } catch (e: BoardException) {
            refresh()
            return done(Result.failure(e))
        }
        refresh()
        save(at = at, mutate = action) { result ->
            // Off screen (a notification's button, a widget) the screen's sync schedule doesn't run: WorkManager syncs.
            if (result.isSuccess && !appVisible) SyncHub.soonInBackground(getApplication())
            refresh()
            done(result)
        }
    }

    /** How much energy a task takes per hour (1 to 3; null: not said). */
    fun setEnergy(id: UUID, level: Int?) =
        change(if (level == null) "Energy: not said" else "Energy: ${"⚡".repeat(level)} an hour") { b, now -> b.setEnergy(id, level, now = now) }

    /** How much energy there is in a day (every app uses it). */
    fun setDailyEnergy(perDay: Int?) = change("Energy in a day: ${perDay ?: Energy.DEFAULT_PER_DAY}") { b, now -> b.setEnergyPerDay(perDay, Actor.USER, now) }

    /** Not done after all (from Done today): back in Do now. */
    fun reopen(id: UUID) { change(null) { b, now -> b.reopen(id, now = now) } }

    /** Every second: the clocks move; the focus timer moves on (saved); every 30 s the lists follow the clock too. */
    private fun tick(lists: Boolean) {
        now = Instant.now()
        val events = if (readOnly) emptyList() else board.tickPomodoro(now)
        // A timer left running for half a day was forgotten: it ends (at 12 hours), so the task can be timed again.
        val closed = if (readOnly) 0 else board.closeForgottenTimers(now)
        if (events.isNotEmpty() || closed > 0) {
            // Shown at once; the same is done to the tasks folder (off the screen's thread).
            save(at = now, mutate = { b, at ->
                b.tickPomodoro(at)
                b.closeForgottenTimers(at)
            }) { result ->
                result.onFailure { e -> status = "Couldn't save (${e.message}). It's tried again." }
                refresh()
            }
            // Off screen this doesn't run (whileOnScreen stops): the alarms FocusAlarm set say when a phase ends.
            refresh()
        } else if (lists) {
            refresh()
        } else {
            showTimers()
        }
    }

    private fun showTimers() {
        val p = board.pomodoro
        focus = FocusState(p.phase, p.isRunning, p.endsAt, p.remaining(now), p.itemId?.let { board.find(it)?.title }, p.completedFocusCount)
        timer = board.runningTimer(now)
        val due = Breaks.due(p, now)
        if (due != null && due.until != seenBreak) seenBreak = due.until
        // A break that ran out while the app was asleep (the phone said so): back in the app, it asks about the next one.
        if (due == null && seenBreak == null && p.phase == PomodoroPhase.IDLE) seenBreak = p.breakEndedAt
        breakPrompt = when {
            due != null && due.until != dismissedBreak -> due
            due == null && Breaks.over(p.phase, p.isRunning, p.endsAt, p.breakEndedAt, now, seenBreak, dismissedOver) -> BreakPrompt(seenBreak!!, isLong = false, isOver = true)
            else -> null
        }
        // Tell the phone when the phases end, so it can say so with the app closed: a focus session, and the break that
        // follows it (the app may be asleep when the break starts), or a break.
        val next = Breaks.phaseEnds(p)
        if (next != scheduled) {
            scheduled = next
            onPhaseEnds(next)
        }
    }

    /** How long the focus timer's current phase lasts in all. */
    fun focusTotal(): java.time.Duration = board.pomodoro.settings.durationOf(board.pomodoro.phase)

    /** The focus timer itself (the TV's remote decides what a press does from it). */
    val focusTimer: dev.onething.core.PomodoroTimer get() = board.pomodoro

    /** What "Start next focus" picks up (null: no task). */
    val nextFocusTitle: String? get() = (board.nextFocusItem() ?: dashboard.focus?.item)?.title

    // ---- Focus timer and task timer ----

    fun startFocus(id: UUID?): Boolean {
        val on = id ?: dashboard.focus?.item?.id
        return change("Focus started") { b, now -> b.startFocus(on, now = now) }
    }

    fun pauseFocus() = change(null) { b, now -> b.pauseFocus(Actor.USER, now) }

    fun resumeFocus() = change(null) { b, now -> b.resumeFocus(Actor.USER, now) }

    fun skipFocus() = change(null) { b, now -> b.skipFocus(Actor.USER, now) }

    fun resetFocus() = change(null) { b, now -> b.resetFocus(Actor.USER, now) }

    /** "I'm taking it" (the break goes on), or "Not now" when the break is over. */
    fun takeBreak() {
        if (breakPrompt?.isOver == true) dismissedOver = seenBreak else dismissedBreak = Breaks.due(board.pomodoro, Instant.now())?.until ?: dismissedBreak
        showTimers()
    }

    /** Back to work now: the break ends. */
    fun skipBreak() {
        dismissedBreak = Breaks.due(board.pomodoro, Instant.now())?.until ?: dismissedBreak
        skipFocus()
    }

    /** The next focus session now (during the break, or when it's over): on the last task, else today's top one. */
    fun startNextFocus() {
        dismissedBreak = Breaks.due(board.pomodoro, Instant.now())?.until ?: dismissedBreak
        dismissedOver = seenBreak
        val fallback = dashboard.focus?.item?.id
        change("Focus started") { b, now -> b.startNextFocus(fallback, now = now) }
    }

    /** Times the task (any other timer stops), or stops it when it's the one timing. */
    fun toggleTimer(id: UUID) {
        if (board.runningTimer(Instant.now())?.item?.id == id) {
            change("Timer stopped") { b, now -> b.stopTimer(Actor.USER, now) }
        } else {
            change("Timing “${titleOf(id).orEmpty()}”") { b, now -> b.startTimer(id, now = now) }
        }
    }

    fun stopTimer() = change("Timer stopped") { b, now -> b.stopTimer(Actor.USER, now) }

    fun select(group: UUID?) {
        selectedGroup = group
        refresh()
    }

    fun count(group: UUID?): Int =
        if (group == null) dashboard.groupCounts.values.sumOf { it.now } else dashboard.groupCounts[group]?.now ?: 0

    fun titleOf(id: UUID): String? = board.find(id)?.title

    /** Ctrl+N on a keyboard: AppShell opens quick add (and sets it back). */
    var addRequested: Boolean by mutableStateOf(false)

    /** Ctrl+F on a keyboard: goes up by one each time, and the view on screen opens its search. */
    var searchRequests: Int by mutableIntStateOf(0)
        private set

    fun requestSearch() {
        searchRequests++
    }

    /** The task whose details are open (shown over Today until closed); kept when the phone stops the app meanwhile. */
    var openTaskId: UUID?
        get() = openTask
        set(value) {
            openTask = value
            savedState[OPEN_TASK] = value?.toString()
        }
    private var openTask: UUID? by mutableStateOf(savedState.get<String>(OPEN_TASK)?.let { runCatching { UUID.fromString(it) }.getOrNull() })

    /** Whether the tasks folder is open (until then the board shown is a placeholder: a task can't be found yet). */
    val loaded: Boolean get() = opened != null

    /** Why the tasks can't be shown (their folder couldn't be opened), or null. */
    val openProblem: String? get() = opened?.takeIf { it.store == null }?.problem

    /**
     * Another task a link or a notification asks to open while one is open: the open one saves what's typed first (or
     * asks), then switches.
     */
    var requestedTaskId: UUID? by mutableStateOf(null)

    // A link that came before the tasks folder was open: it's followed once it is.
    private var pendingLink: String? = null

    /** A clicked onething://task/<id> link: that task opens (anything else is ignored). */
    fun openLink(link: String?) {
        val target = TaskLinks.target(link)
        if (target is TaskLinks.Target.Task) {
            when {
                opened == null -> pendingLink = link
                board.find(target.id) == null -> status = "That task isn't on this phone"
                else -> openTask(target.id)
            }
        }
    }

    /**
     * Opens a task. When another one is open (beside the view on a tablet), that one saves what's typed first (or
     * asks), then switches: nothing typed is lost.
     */
    fun openTask(id: UUID) {
        when (TaskOpening.route(openTaskId, id)) {
            TaskOpening.OPEN -> openTaskId = id
            TaskOpening.REQUEST -> requestedTaskId = id
        }
    }

    fun itemOf(id: UUID): WorkItem? = board.find(id)

    /** When it was done (a repeating task that moved on: when its last time was). */
    fun doneAt(item: WorkItem): Instant? = Agenda.doneAt(board, item)

    /** Quick capture: "Call mum @tomorrow !high due:3d #family". True when it was added. */
    fun capture(text: String): Boolean {
        val group = selectedGroup
        // Read once, with one id: the change is made on the screen's board and again on the tasks folder, the same.
        val capture = try {
            QuickCaptureParser.parse(text, Instant.now(), ZoneId.systemDefault())
        } catch (e: BoardException) {
            status = e.message
            return false
        }
        val id = UUID.randomUUID()
        return change("Added") { b, now ->
            val item = b.addTask(NewTask(capture.title, groupId = group, priority = capture.priority, deadline = capture.deadline, id = id, tags = capture.tags), now = now)
            capture.nextActionAt?.let { b.scheduleNextAction(item.id, it, notify = true, now = now) }
        }
    }

    /** Done, with a way back (a mis-tap shouldn't lose a task). False (with why in [status]) when the board refused it. */
    fun complete(id: UUID): Boolean {
        val title = titleOf(id) ?: return false
        if (!change(null) { b, now -> b.complete(id, now = now) }) return false
        undoable = Undoable("Done: $title") { change(null) { b, now -> b.reopen(id, now = now) } }
        return true
    }

    /** The quick snooze choices right now (the same in every app). */
    fun snoozeChoices(): List<SnoozeChoice> = Snooze.choices(Instant.now(), ZoneId.systemDefault())

    /** "today 17:00", "Fri 14:30", "Mon 12 Jan, 9:00". */
    fun describe(at: Instant): String = Snooze.describe(at, Instant.now(), ZoneId.systemDefault())

    /** Snoozes until a time: a quick choice or one picked on the calendar (refused when it's already past). */
    fun snoozeUntil(id: UUID, at: Instant) {
        val undo = snoozeUndo(id)
        if (change(null) { b, now ->
                if (!at.isAfter(now)) throw BoardException("That time has passed. Pick a later one.")
                b.scheduleNextAction(id, at, notify = true, now = now)
            }
        ) {
            undoable = Undoable("Snoozed until ${describe(at)}", undo)
        }
    }

    /** Snoozes until another task is done; it comes back with a reminder then. */
    fun waitFor(id: UUID, afterId: UUID) {
        val undo = snoozeUndo(id)
        if (change(null) { b, now -> b.waitFor(id, afterId, now = now) }) undoable = Undoable("Waiting for “${titleOf(afterId)}”", undo)
    }

    /** Puts the task's snooze back as it was before (Undo on "Snoozed until…"): its wait, or back in Do now. */
    private fun snoozeUndo(id: UUID): () -> Unit {
        val item = board.find(id)
        val before = item?.nextActionAt
        val after = item?.afterId
        val reminded = before != null && item.reminders.any { it.kind == dev.onething.core.ReminderKind.NEXT_ACTION && it.dueAt == before && it.dismissedAt == null }
        return {
            val waitFor = after?.takeIf { board.canWaitFor(id, it) }
            val until = before?.takeIf { it.isAfter(Instant.now()) }
            change(null) { b, now ->
                when {
                    waitFor != null -> b.waitFor(id, waitFor, now = now)
                    until != null -> b.scheduleNextAction(id, until, notify = reminded, now = now)
                    else -> b.clearNextAction(id, now = now)
                }
            }
        }
    }

    // ---- A task's details ----

    /** Saves what the details changed (a bad value is refused with why, and nothing changes). */
    fun edit(id: UUID, changes: TaskChanges, message: String? = "Saved"): Boolean = change(message) { b, now -> b.update(id, changes, now = now) }

    fun setPriority(id: UUID, priority: Priority) = edit(id, TaskChanges(priority = priority), "Priority: ${priority.wire}")

    fun setDeadline(id: UUID, at: Instant?) = edit(id, if (at == null) TaskChanges(clearDeadline = true) else TaskChanges(deadline = at), if (at == null) "No deadline" else "Due ${describe(at)}")

    /** A repeat rule in words ("every weekday"); empty stops it repeating. */
    fun setRepeat(id: UUID, rule: String) = edit(id, TaskChanges(repeat = rule.trim()), if (rule.isBlank()) "Doesn't repeat any more" else "Repeats ${rule.trim()}")

    fun setSequential(id: UUID, inOrder: Boolean) = edit(id, TaskChanges(sequential = inOrder), if (inOrder) "Steps in order" else "Steps in any order")

    /** Hours between steps (null or 0: none). */
    fun setStepDelay(id: UUID, hours: Double?) =
        edit(id, if (hours == null || hours <= 0) TaskChanges(clearStepDelay = true) else TaskChanges(stepDelay = Duration.ofMinutes(Math.round(hours * 60))), "Saved")

    fun addSubtask(parentId: UUID, title: String): Boolean {
        val id = UUID.randomUUID()
        return change("Added") { b, now -> b.addTask(NewTask(title, parentId = parentId, id = id), now = now) }
    }

    /** Steps done one after another, [hours] apart (one per line). */
    fun addSteps(parentId: UUID, lines: String, hours: Double?): Boolean {
        val titles = lines.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val delay = hours?.takeIf { it > 0 }?.let { Duration.ofMinutes(Math.round(it * 60)) }
        val ids = titles.map { UUID.randomUUID() }
        return change("Added ${titles.size} step${if (titles.size == 1) "" else "s"}") { b, now -> b.addSteps(parentId, titles, delay, now = now, ids = ids) }
    }

    /** A reminder at a time (the task stays where it is). */
    fun addReminder(id: UUID, at: Instant, message: String?): Boolean {
        val reminderId = UUID.randomUUID()
        return change("Reminder set for ${describe(at)}") { b, now ->
            if (!at.isAfter(now)) throw BoardException("That time has passed. Pick a later one.")
            b.addReminder(id, at, message, now = now, reminderId = reminderId)
        }
    }

    fun archive(id: UUID) {
        val title = titleOf(id) ?: return
        if (change(null) { b, now -> b.archive(id, now = now) }) {
            undoable = Undoable("Archived: $title") { change(null) { b, now -> b.unarchive(id, now = now) } }
        }
    }

    fun unarchive(id: UUID) = change("Back in Done") { b, now -> b.unarchive(id, now = now) }

    /** Deletes the task and its subtasks for good (asked first, on screen). */
    fun delete(id: UUID) {
        val title = titleOf(id) ?: return
        if (openTaskId == id) openTaskId = board.find(id)?.parent?.id
        change("Deleted “$title”") { b, now -> b.delete(id, now = now) }
    }

    fun moveToGroup(id: UUID, groupId: UUID) =
        change("Moved to ${board.groups.firstOrNull { it.id == groupId }?.name}") { b, now -> b.moveToGroup(id, groupId, now = now) }

    fun groupOf(id: UUID): UUID? = board.find(id)?.groupId

    fun groupName(id: UUID): String? = board.groups.firstOrNull { it.id == id }?.name

    // ---- Groups ----

    fun updateGroup(id: UUID, name: String, color: String?) = change("Saved") { b, now -> b.updateGroup(id, name, color, now = now) }

    /** Deletes a group; its tasks move to [moveTo] (none are lost). */
    fun deleteGroup(id: UUID, moveTo: UUID): Boolean {
        val name = groupName(id)
        return change("Deleted “$name”; its tasks are in ${groupName(moveTo)}") { b, now -> b.deleteGroup(id, moveTo, now = now) }
    }

    // ---- Settings ----

    fun chooseTheme(value: String) {
        theme = if (value == "light" || value == "dark") value else "system"
        prefs.edit().putString("theme", theme).apply()
    }

    fun setFocusLengths(focus: Int, shortBreak: Int, longBreak: Int, sessions: Int) =
        change("Saved") { b, now -> b.setFocusLengths(focus, shortBreak, longBreak, sessions, Actor.USER, now) }

    /** Tasks it can wait for: the open ones shown (to do now, then waiting), not itself, its subtasks or parents, or what waits for it. */
    fun waitCandidates(id: UUID): List<Pair<UUID, String>> =
        (dashboard.now + dashboard.waiting).map { it.item }.distinctBy { it.id }.filter { board.canWaitFor(id, it.id) }.map { it.id to it.title }

    fun bringBack(id: UUID) = change(null) { b, now -> b.clearNextAction(id, now = now) }

    fun dismissReminder(id: UUID, reminderId: UUID) = change(null) { b, now -> b.dismissReminder(id, reminderId, now = now) }

    /** Do something else first: the task moves one down Do now (the next one becomes the focus). */
    fun skip(id: UUID) {
        val ids = dashboard.now.map { it.item.id }.toMutableList()
        val i = ids.indexOf(id)
        if (i < 0 || i + 1 >= ids.size) return
        java.util.Collections.swap(ids, i, i + 1)
        val order = ids.toList()
        change(null) { b, now -> b.arrangeNow(order, Actor.USER, now) }
    }

    fun addNote(id: UUID, text: String): Boolean {
        val noteId = UUID.randomUUID()
        return change("Note saved") { b, now -> b.addNote(id, text, now = now, noteId = noteId) }
    }

    /** A new group, shown once it's saved. */
    fun addGroup(name: String): Boolean {
        val id = UUID.randomUUID()
        return change(null, saved = { group: UUID -> selectedGroup = group }) { b, now -> b.addGroup(name, now = now, id = id).id }
    }

    // ---- Board, Tasks, Done (every change goes through the board, as you: Actor.USER) ----

    /** What the views show: the group on screen and the search (read [version] to redraw when the board changes). */
    val scope: BoardScope get() = BoardScope(board, selectedGroup, query)

    /** What happened to a task and its subtasks, newest first. */
    fun timelineOf(id: UUID): List<dev.onething.core.ActivityEntry> = if (board.find(id) == null) emptyList() else board.timeline(id)

    /** Every group (for colors and the Move menu). */
    val boardGroups: List<dev.onething.core.TaskGroup> get() = board.groups

    /** A label's color (#rrggbb), or null. */
    fun labelColor(name: String): String? = board.findLabel(name)?.color

    /** The board's labels (name and color), in the order they were made (read [version] to redraw). */
    val boardLabels: List<dev.onething.core.LabelDefinition> get() = board.labels.toList()

    /** How many tasks have the label (Settings says it before removing it). */
    fun labelTaskCount(name: String): Int = board.allItems.count { item -> item.labels.any { it.equals(name, ignoreCase = true) } }

    /** Renames a label: every task with it gets the new name. */
    fun renameLabel(name: String, newName: String): Boolean {
        val label = board.findLabel(name) ?: return false
        val clean = newName.trim()
        if (clean.isEmpty() || clean == label.name) return false
        val color = label.color
        return change("Renamed") { b, now -> b.updateLabel(name, clean, color, now = now) }
    }

    /** A label's color (tasks without a color of their own show it). */
    fun recolorLabel(name: String, color: String): Boolean {
        val label = board.findLabel(name) ?: return false
        if (label.color.equals(color, ignoreCase = true)) return false
        val current = label.name
        return change("$current: new color") { b, now -> b.updateLabel(current, current, color, now = now) }
    }

    /** Takes a label off every task and out of the list (the tasks stay). */
    fun removeLabel(name: String): Boolean = change("Removed the label “$name”") { b, now -> b.deleteLabel(name, now = now) }

    /** Adds tags typed in a box ("#deep work, errands"): what's there stays. */
    fun addTags(id: UUID, typed: String): Boolean {
        val item = board.find(id) ?: return false
        val new = typed.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (new.isEmpty()) return false
        val tags = item.tags + new
        return change("Tags saved") { b, now -> b.setTags(id, tags, now = now) }
    }

    fun removeTag(id: UUID, tag: String): Boolean {
        val item = board.find(id) ?: return false
        val tags = item.tags.filter { !it.equals(tag, ignoreCase = true) }
        return change(if (tags.isEmpty()) "No tags" else "Tags saved") { b, now -> b.setTags(id, tags, now = now) }
    }

    /**
     * A label typed under "New label": on the task (a new name makes a new label, with the next color). One it has
     * already (any case) stays on; true means the field can be cleared.
     */
    fun addLabel(id: UUID, name: String): Boolean {
        val item = board.find(id) ?: return false
        val next = labelsAdding(item.labels, name) ?: return name.isNotBlank()
        return change("Label on") { b, now -> b.setLabels(id, next, now = now) }
    }

    /** A label on or off a task (a new name makes a new label, with the next color). */
    fun toggleLabel(id: UUID, name: String): Boolean {
        val item = board.find(id) ?: return false
        val has = item.labels.any { it.equals(name, ignoreCase = true) }
        val next = if (has) item.labels.filter { !it.equals(name, ignoreCase = true) } else item.labels + name.trim()
        return change(if (has) "Label off" else "Label on") { b, now -> b.setLabels(id, next, now = now) }
    }

    /** An emoji before the title (null or blank: none). */
    fun setIcon(id: UUID, icon: String?): Boolean =
        change(if (icon.isNullOrBlank()) "No icon" else "Icon set") { b, now -> b.setIcon(id, icon, now = now) }

    /** The task's own color, #rrggbb (null: none; it shows its first label's). */
    fun setColor(id: UUID, color: String?): Boolean =
        change(if (color == null) "No color of its own" else "Color set") { b, now -> b.setColor(id, color, now = now) }

    /** Where Move… can put a task in a group: on its own, or under any open task there (not itself or its subtasks). */
    fun moveTargets(id: UUID, groupId: UUID, query: String = ""): List<dev.onething.core.MoveTarget> =
        board.find(id)?.let { dev.onething.core.MoveTargets.options(board, it, groupId, query) } ?: emptyList()

    /** Move…: on its own in [groupId], or under [parentId]. */
    fun moveTo(id: UUID, groupId: UUID, parentId: UUID?): Boolean {
        val item = board.find(id) ?: return false
        val move = dev.onething.core.MoveTargets.move(item, groupId, parentId) ?: return false
        val message = if (groupId == item.groupId || parentId != null) "Moved" else "Moved to ${groupName(groupId) ?: "the group"}"
        return change(message) { b, now -> b.applyMove(move, now = now) }
    }

    /** How much energy there is in a day (the Plan's days say what their blocks take against it). */
    val energyPerDay: Int get() = board.dailyEnergy

    /** Makes a move worked out from the board on screen (refused with why, or nothing when there's nothing to do). */
    private fun perform(build: (BoardScope) -> PlannedMove?): Boolean {
        val planned = try {
            build(scope)
        } catch (e: BoardException) {
            status = e.message
            return false
        }
        if (planned == null || planned.moves.isEmpty()) return false
        return change(planned.message) { b, now -> b.applyPlanned(planned, Actor.USER, now) }
    }

    /** A card to a column (Done finishes it; out of Done opens it again), before [before] (a card there). */
    fun moveCard(id: UUID, column: BoardColumn, before: UUID? = null) = perform { it.moveCard(id, column, before, Instant.now()) }

    /** A card one column left or right, or one place up or down. */
    fun moveCard(id: UUID, direction: BoardColumns.Direction) = perform { it.moveCard(id, direction, Instant.now()) }

    /** Into the task above it in the tree. */
    fun indent(id: UUID) = perform { it.indent(id, outlineKeeps()) }

    /** Out one level, right after its parent. */
    fun outdent(id: UUID) = perform { it.outdent(id) }

    fun canIndent(id: UUID): Boolean = scope.indent(id, outlineKeeps()) != null

    fun canOutdent(id: UUID): Boolean = scope.outdent(id) != null

    /** Up (-1) or down (1) past the task above or below in the tree. */
    fun step(id: UUID, delta: Int) = perform { it.step(id, delta, outlineKeeps()) }

    /** A task dropped on a group's row in the tree: to the top of that group. */
    fun dropOnGroup(dragged: UUID, groupId: UUID): Boolean = perform { it.dropOnGroup(dragged, groupId) }

    /** A task dropped before, after or into another. False when it can't go there (into itself). */
    fun drop(dragged: UUID, target: UUID, zone: OutlineMoves.Zone): Boolean {
        if (scope.drop(dragged, target, zone) == null) {
            if (dragged != target) status = "A task can't go inside itself."
            return false
        }
        return perform { it.drop(dragged, target, zone) }
    }

    /** A task (or a subtask: it becomes a task of its own) to another group. */
    fun moveToGroupAnywhere(id: UUID, groupId: UUID) = perform { it.toGroup(id, groupId) }

    /**
     * Adds a task where it was typed: under [parentId] (first, or right after [after]), or at the top level of [groupId]
     * (the group on screen; in [stage], right after [after] when given, else last, or first when [first]). Its id, or
     * null when it wasn't added.
     */
    fun addTask(title: String, parentId: UUID? = null, after: UUID? = null, stage: Stage? = null, groupId: UUID? = selectedGroup, first: Boolean = false): UUID? {
        if (title.isBlank()) return null
        val id = UUID.randomUUID()
        return if (change("Added") { b, now -> b.addInPlace(title, parentId, after, stage, groupId, id, Actor.USER, now, first) }) id else null
    }

    /** Renames a task (blank, or the same: nothing changes). */
    fun rename(id: UUID, title: String) {
        val clean = title.trim()
        if (clean.isEmpty() || board.find(id)?.title == clean) return
        edit(id, TaskChanges(title = clean), null)
    }

    /** Done, or open again. */
    fun toggleDone(id: UUID) {
        val item = board.find(id) ?: return
        if (item.isDone) reopen(id) else complete(id)
    }

    // ---- Plan and Reports ----

    /** Plans a block of work on a task from [start] ([minutes] null: what it had, else 30). */
    fun plan(id: UUID, start: Instant, minutes: Int? = null): Boolean {
        val title = titleOf(id) ?: return false
        return change("Planned “$title” ${planWhen(start)}") { b, now -> b.plan(id, start, minutes, Actor.USER, now) }
    }

    /** Takes a task off the plan. */
    fun unplan(id: UUID) {
        val title = titleOf(id) ?: return
        change("Took “$title” off the plan") { b, now -> b.unplan(id, Actor.USER, now) }
    }

    /** What the Plan view shows for some days, in this phone's time zone. */
    fun planDays(first: java.time.LocalDate, days: Int): PlanDays =
        PlanDays.build(board, first, days, ZoneId.systemDefault(), Instant.now(), selectedGroup)

    /** Where the time went between two local dates (inclusive), for the group on screen. */
    fun report(from: java.time.LocalDate, to: java.time.LocalDate): TimeReport =
        TimeReport.build(board, from, to, ZoneId.systemDefault(), Instant.now(), selectedGroup)

    /** The Plan's settings for the group on screen (each group keeps its own, on this phone). */
    fun planSettings(): PlanSettings = PlanSettings.decode(prefs.getString(planKey(), null))

    fun setPlanSettings(settings: PlanSettings) {
        if (settings.problem != null) return
        prefs.edit().putString(planKey(), settings.encode()).apply()
        version++
    }

    private fun planKey() = "plan.settings.${selectedGroup?.toString() ?: "all"}"

    /** "today 14:30", "tomorrow 09:00", "Thu 29 Oct 09:00". */
    fun planWhen(at: Instant): String {
        val zone = ZoneId.systemDefault()
        val local = at.atZone(zone)
        val time = android.text.format.DateFormat.getTimeFormat(getApplication()).format(java.util.Date(at.toEpochMilli()))
        val today = Instant.now().atZone(zone).toLocalDate()
        return when (local.toLocalDate()) {
            today -> "today $time"
            today.plusDays(1) -> "tomorrow $time"
            else -> "${local.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM"))} $time"
        }
    }

    // ---- What the views remember on this phone ----

    // ---- The Tasks tree (docs/design/tasks-tree.md): what it remembers on this phone ----

    private val remembered = object : Remembered {
        override fun text(key: String): String? = runCatching { prefs.getString(key, null) }.getOrNull()
        override fun flag(key: String): Boolean? = if (prefs.contains(key)) runCatching { prefs.getBoolean(key, false) }.getOrNull() else null
        override fun put(key: String, value: String?) {
            prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
        }
    }

    /** The tree's open tasks, closed groups, Show choice and zoom. */
    var outline: OutlineMemory by mutableStateOf(OutlineMemory.read(remembered))
        private set

    private fun remember(next: OutlineMemory) {
        val before = outline
        // Tasks and groups that are gone are forgotten (not while the board is still opening: it's empty then).
        val kept = if (opened != null) next.keepingOnly(board) else next
        if (kept == before) return
        outline = kept
        kept.write(remembered, before)
    }

    /** How the tree is looked at now: the group picked, the search, and what it remembers. */
    val outlineOptions: OutlineOptions get() = outline.options(selectedGroup, query)

    /** The tree's rows (read [version] to redraw when the board changes). */
    fun outlineRows(options: OutlineOptions = outlineOptions): List<OutlineRow> = Outline.rows(board, options, now)

    /** The path above a zoomed tree (empty when not zoomed). */
    fun outlinePath(options: OutlineOptions = outlineOptions): List<OutlinePathPart> = Outline.path(board, options, now)

    /** The zoom the tree draws (the one kept; while a search leaves it out, its nearest parent the search keeps). */
    fun outlineZoom(options: OutlineOptions = outlineOptions): UUID? = Outline.resolveZoom(board, options, now)

    /** The zoom to keep: the one asked unless the task is really gone (a search or a Show choice only narrow it). */
    fun outlineRememberedZoom(options: OutlineOptions = outlineOptions): UUID? = Outline.rememberedZoom(board, options)

    /** Where New task adds: inside the zoom, else at the top of the group picked (all groups: the first). */
    fun outlineNewTaskPlace(): NewTaskPlace = Outline.newTaskPlace(board, outlineOptions, now)

    /** Whether a task is on screen in the tree (for Up, Down and Into the task above). */
    fun outlineKeeps(): (WorkItem) -> Boolean = Outline.keeps(board, outlineOptions, now)

    fun setExpanded(id: UUID, open: Boolean) = remember(outline.withOpen(id, open))

    fun setGroupOpen(id: UUID, open: Boolean) = remember(outline.withGroupOpen(id, open))

    fun chooseOutlineShow(show: OutlineShow) = remember(outline.choosing(show))

    /** Open to Groups, Tasks, Subtasks or All. */
    fun openOutlineTo(level: OutlineLevel) = remember(outline.openedTo(board, selectedGroup, query, level, now))

    /** Into a task's branch (null: out). */
    fun zoomOutline(id: UUID?) = remember(outline.zoomedTo(id))

    /** A row the tree should select and scroll to once (leaving a zoom, Show in tree); the tree sets it back. */
    var outlineReveal: UUID? by mutableStateOf(null)

    /** Back: up one level, to the zoomed task's parent (the task it came from picked); from the first level out. */
    fun outlineBack() {
        val from = outlineZoom() ?: return leaveOutlineZoom()
        val up = Outline.zoomUp(board, outlineOptions, now) ?: return leaveOutlineZoom()
        remember(outline.zoomedTo(up))
        outlineReveal = from
    }

    /** Out of the zoom to the whole tree, with the task that was zoomed into in sight and picked. */
    fun leaveOutlineZoom() {
        val from = outlineZoom() ?: outline.zoomId
        remember(outline.leavingZoom(board))
        outlineReveal = from
    }

    /** A view the app should go to (Show in tree: Tasks); AppShell goes there and sets it back. */
    var requestedView: AppView? by mutableStateOf(null)

    /**
     * Show in tree (from a task's details): Tasks, with the task's parents and group open, a zoom that doesn't hold it
     * left, and its row picked. The details close.
     */
    fun showInTree(id: UUID) {
        val reveal = outline.showingInTree(board, id, selectedGroup, query) ?: return
        if (reveal.clearSearch) {
            search("")
            status = "Cleared the search to show the task."
        }
        if (reveal.groupId != selectedGroup) reveal.groupId?.let { select(it) }
        remember(reveal.memory)
        outlineReveal = id
        openTaskId = null
        requestedView = AppView.TASKS
    }

    /** The Reports' range: "7", "28", "90", "365" days, or "custom". */
    var reportRange: String by mutableStateOf(prefs.getString("reports.range", "28") ?: "28")
        private set

    fun chooseReportRange(range: String) {
        reportRange = range
        prefs.edit().putString("reports.range", range).apply()
    }

    /**
     * Applies a change: it's checked and shown at once on the board on screen, then made again on the tasks folder (the
     * one store) off the screen's thread, where only the files it touched are written (all or nothing; a file changed
     * underneath is read again and the change made again). False (with the reason shown) when the board refused it.
     * [action] gets the board to change and the time, and must make the same change both times (ids it makes are
     * chosen before, not inside it); what it returns on the saved board goes to [saved].
     */
    private fun <T> change(message: String?, saved: (T) -> Unit = {}, action: (TaskBoard, Instant) -> T): Boolean {
        if (opened == null) {
            status = "Just a moment: your tasks are still opening."
            return false
        }
        if (readOnly) {
            status = opened?.problem ?: "Your board is from a newer version of the app, so changes are off to protect it."
            return false
        }
        val at = Instant.now()
        try {
            action(board, at)
        } catch (e: BoardException) {
            status = e.message
            refresh()
            return false
        }
        status = message
        refresh()
        save(at = at, mutate = action) { result ->
            result.onSuccess(saved)
            result.onFailure { e ->
                undoable = null
                status = if (e is BoardException) e.message else "Couldn't save your change (${e.message}). Nothing was changed; try again."
            }
            refresh()
        }
        return true
    }

    /**
     * Makes [mutate] on the tasks folder at [at], off the screen's thread (BoardHub.disk: one at a time and in order,
     * with the alarms' and widgets' changes, never waiting on the screen), then shows what's saved and tells [after]
     * (on the main thread). [changed]: sync goes out a few seconds later.
     */
    private fun <T> save(changed: Boolean = true, at: Instant, mutate: (TaskBoard, Instant) -> T, after: (Result<T>) -> Unit) {
        val s = store ?: return after(Result.failure(BoardException("Your board is from a newer version of the app, so changes are off to protect it.")))
        val gen = generation
        writing++
        BoardHub.disk.launch {
            val result = runCatching { s.update { mutate(it, at) } }
            val saved = runCatching { s.snapshot() }.getOrNull()
            withContext(Dispatchers.Main) {
                writing--
                // Saved to a board no longer shown (the demo was left meanwhile): not shown.
                if (gen == generation && saved != null && writing == 0) board = saved
                if (changed && result.isSuccess) syncSchedule.changed(Instant.now())
                after(result)
            }
        }
    }

    /** Sync (or another part of the app) changed the tasks folder: show it as it is now (read off the screen's thread). */
    override fun reloadLocal() {
        val s = store ?: return
        val gen = generation
        BoardHub.disk.launch {
            val saved = runCatching { s.snapshot() }.getOrNull()
            withContext(Dispatchers.Main) {
                if (gen != generation) return@withContext
                if (saved != null && writing == 0) board = saved
                reminderSet = false
                refresh()
            }
        }
    }

    // ---- Sync with your other devices (Settings) ----

    val canSync: Boolean get() = phoneSync != null

    /** What Settings › Sync shows, read together on the sync thread (it reads files and the Keystore). */
    private class SyncView(
        val on: Boolean,
        val backends: List<SyncBackend>,
        val backend: SyncBackend?,
        val library: String,
        val joined: Boolean,
        val notice: String?,
        val needsSignIn: Boolean,
        val status: SyncStatus,
    )

    /** Reads the sync status off the screen's thread, then shows it (and then [then] runs). */
    private fun readSyncStatus(then: () -> Unit = {}) {
        val p = phoneSync ?: return
        SyncHub.run({ SyncView(p.on, p.backends.all, p.backend, p.settings.library, p.settings.joined, p.settings.notice, p.needsSignIn, p.status()) }) { result ->
            result.getOrNull()?.let { v ->
                syncOn = v.on
                syncBackends = v.backends
                syncBackend = v.backend
                syncLibrary = v.library
                syncJoined = v.joined
                syncNotice = v.notice
                syncNeedsSignIn = v.needsSignIn
                syncStatus = v.status
            }
            then()
        }
    }

    /** Syncs now (off the screen's thread); what came in shows at once, reminders included. */
    fun syncNow(asked: Boolean = true) {
        val p = phoneSync ?: return
        if (!p.on || syncBusy) return
        syncBusy = true
        syncSchedule.started(Instant.now())
        if (asked) syncMessage = null
        SyncHub.run({ p.sync() }) { result -> synced(result, asked) }
    }

    private fun synced(result: Result<PhoneSyncOutcome>, asked: Boolean) {
        syncBusy = false
        result.onSuccess { if (it.changed) reloadLocal() }
        result.onFailure { e ->
            // A sync that failed part way may have brought some changes in already: show the tasks as they are.
            reloadLocal()
            if (asked) syncMessage = e.message ?: "Sync didn't work this time."
        }
        readSyncStatus()
    }

    /**
     * Turns on sync through the backend [place] names (a gist; in a debug build, a folder on the phone), signed in with
     * [token] when it asks for one; the first sync joins the library: everything from the other devices comes in
     * first, then this phone's tasks go out.
     */
    fun turnOnSync(place: String, token: String?, library: String) {
        val p = phoneSync ?: return
        val signIn = p.backends[place]?.token
        if (signIn != null && token.isNullOrBlank() && p.settings.token == null) {
            syncMessage = signIn.missing
            return
        }
        syncMessage = null
        SyncHub.run({ p.turnOn(place, token?.takeIf { it.isNotBlank() }, library) }) { result ->
            result.onFailure { e -> syncMessage = e.message }
            result.onSuccess {
                SyncHub.startBackground(getApplication())
                readSyncStatus { syncNow() }
            }
        }
    }

    fun changeSyncLibrary(library: String) {
        val p = phoneSync ?: return
        SyncHub.run({ p.changeLibrary(library) }) {
            readSyncStatus { syncNow() }
        }
    }

    /** Stops syncing; the tasks stay on this phone. */
    fun turnOffSync() {
        val p = phoneSync ?: return
        SyncHub.stopBackground(getApplication())
        SyncHub.run({ p.turnOff() }) {
            readSyncStatus()
            syncMessage = null
        }
    }

    fun forgetDevice(device: String) {
        val p = phoneSync ?: return
        SyncHub.run({ p.forget(device) }) { result ->
            result.onFailure { e -> syncMessage = "Couldn't forget it yet: ${e.message}" }
            readSyncStatus()
        }
    }

    fun dismissConflict(key: String) {
        val p = phoneSync ?: return
        SyncHub.run({ p.dismiss(key) }) { readSyncStatus() }
    }

    private companion object {
        const val OPEN_TASK = "open-task"
    }
}

/** How a task opens: straight away, or as a request the open task answers once it has saved what's typed. */
enum class TaskOpening {
    OPEN, REQUEST;

    companion object {
        fun route(open: UUID?, wanted: UUID): TaskOpening = if (open == null || open == wanted) OPEN else REQUEST
    }
}
