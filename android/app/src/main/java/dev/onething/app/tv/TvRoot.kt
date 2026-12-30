package dev.onething.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.onething.app.BoardViewModel
import kotlinx.coroutines.delay
import java.util.UUID

/** The tabs along the top. */
enum class TvTab(val title: String) { NOW("Now"), BOARD("Board"), DONE("Done"), SYNC("Sync") }

/**
 * The TV app: four tabs and the screen of the one chosen (moving onto a tab shows it). Back goes from a screen to the
 * tabs, then out of the app. [onMediaKeys] takes what the remote's media buttons do (null: not here).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvRoot(vm: BoardViewModel, onMediaKeys: (((TvMediaKey) -> Unit)?) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(TvTab.NOW) }
    // A card on the Board or Done opens to read only; the Now screen's (and a link) can be marked done from there.
    var lookOnly by rememberSaveable { mutableStateOf(false) }
    val tabs = remember { TvTab.entries.associateWith { FocusRequester() } }
    // What the Now screen starts on: the task (Select marks it done), or what's there instead.
    val first = remember { FocusRequester() }
    var inTabs by remember { mutableStateOf(false) }
    var focusSomewhere by remember { mutableStateOf(false) }

    // The celebration on screen, and what it says (kept while it fades out).
    var party by remember { mutableStateOf<String?>(null) }
    var cheer by remember { mutableStateOf("") }
    LaunchedEffect(party) {
        cheer = party ?: return@LaunchedEffect
        delay(2_800)
        party = null
    }

    val board = vm.scope.board
    // Built again when the board changes and every 30 s (the version moves then); the clocks below, every second.
    val screen = remember(vm.version, board) { TvScreen.build(board, vm.now) }
    val isLoaded = remember(vm.version) { vm.loaded }

    fun open(card: TvCard, onlyLook: Boolean) {
        lookOnly = onlyLook
        vm.openTask(card.id)
    }

    // On the Now screen the timer shows up big: no need to say what it did, too. Over a task's [details] it is said.
    fun run(key: TvMediaKey, task: UUID?, details: Boolean) {
        val said = when (val action = TvRemote.action(key, vm.focusTimer, task)) {
            is TvRemoteAction.Start -> "Focus started".takeIf { vm.startFocus(action.id) }
            TvRemoteAction.Pause -> "Timer paused".takeIf { vm.pauseFocus() }
            TvRemoteAction.Resume -> "The timer goes on".takeIf { vm.resumeFocus() }
            null -> null
        }
        if (said != null) vm.status = said.takeIf { details }
    }
    val press by rememberUpdatedState { key: TvMediaKey -> run(key, screen.hero?.id, details = false) }
    DisposableEffect(tab) {
        onMediaKeys(if (tab == TvTab.NOW) ({ press(it) }) else null)
        onDispose { onMediaKeys(null) }
    }

    BackHandler(enabled = focusSomewhere && !inTabs) { tabs.getValue(tab).tryFocus() }

    Box(Modifier.fillMaxSize().tvBackdrop().onFocusChanged { focusSomewhere = it.hasFocus }) {
        Column(
            // Each screen keeps clear of the bottom by itself: the lists run on to the edge.
            Modifier.fillMaxSize().padding(start = TvBrand.overscanX, end = TvBrand.overscanX, top = TvBrand.overscanY),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                Modifier.align(Alignment.CenterHorizontally)
                    .background(Color.White.copy(alpha = 0.06f), CircleShape).padding(3.dp)
                    .onFocusChanged { inTabs = it.hasFocus }
                    // Coming up from a screen always lands on its own tab, whichever is nearest.
                    .focusProperties { enter = { tabs.getValue(tab) } }
                    .focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TvTab.entries.forEach { t ->
                    TvSelectable(
                        onClick = { tab = t },
                        modifier = Modifier.focusRequester(tabs.getValue(t)).onFocusChanged { if (it.isFocused) tab = t }.semantics { selected = t == tab },
                        shape = CircleShape,
                        fill = SolidColor(if (t == tab) Color.White.copy(alpha = 0.18f) else Color.Transparent),
                        focusedFill = SolidColor(Color.White),
                        growth = 1f,
                        role = Role.Tab,
                    ) { focused ->
                        Text(
                            t.title, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                            color = if (focused) TvBrand.night else if (t == tab) Color.White else Color.White.copy(alpha = 0.65f),
                        )
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val problem = vm.openProblem
                val moving = vm.moving
                when {
                    moving != null -> TvMessage("One moment", TvWords.of(moving))
                    !isLoaded -> TvMessage("One moment", "Your tasks are opening.")
                    problem != null -> TvMessage("Your tasks can’t be shown", TvWords.of(problem))
                    tab == TvTab.NOW -> TvNow(vm, screen, first, onOpen = { open(it, onlyLook = false) }, onSync = { tab = TvTab.SYNC; tabs.getValue(TvTab.SYNC).tryFocus() }, onTimer = { press(TvMediaKey.PLAY_PAUSE) }, takesSelect = { TvCelebration.takesSelect(party) }, onCelebrate = { party = it })
                    tab == TvTab.BOARD -> TvListScroll { TvBoard(vm) { open(it, onlyLook = true) } }
                    tab == TvTab.DONE -> TvListScroll { TvDone(vm, screen) { open(it, onlyLook = true) } }
                    else -> TvSync(vm)
                }
            }
        }
        AnimatedVisibility(party != null, enter = fadeIn(), exit = fadeOut(tween(600))) { TvCelebrationView(cheer) }
        TvToast(vm.status?.let(TvWords::of), Modifier.align(Alignment.BottomCenter)) { vm.status = null }
    }

    // The focus starts on the task to do now. It's put back when what had it left the screen (the last task was done,
    // say): the remote always has somewhere to go from.
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(isLoaded, focusSomewhere, tab) {
        if (!isLoaded || (started && focusSomewhere)) return@LaunchedEffect
        delay(50)
        if (tab == TvTab.NOW) first.tryFocus()
        started = true
        delay(50)
        if (!focusSomewhere) tabs.getValue(tab).tryFocus()
    }

    // A link to another task while one is open: nothing is typed on a TV, so it simply shows that one.
    LaunchedEffect(vm.requestedTaskId) {
        vm.requestedTaskId?.let {
            lookOnly = false
            vm.openTaskId = it
            vm.requestedTaskId = null
        }
    }
    vm.openTaskId?.takeIf { isLoaded }?.let { id ->
        // Play/Pause is for the task that's open here (a done one: the task to do now).
        val timed = vm.itemOf(id)?.takeIf { !it.isDone }?.id ?: screen.hero?.id
        TvDetailsScreen(vm, id, canMarkDone = !lookOnly, onMediaKey = { if (tab == TvTab.NOW) run(it, timed, details = true) }) {
            vm.openTaskId = null
            lookOnly = false
        }
    }
}

/** A few words in the middle of an otherwise empty screen. */
@Composable
private fun TvMessage(title: String, text: String) {
    Column(Modifier.widthIn(max = 640.dp).padding(top = 60.dp, bottom = TvBrand.overscanY), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, color = Color.White, fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.Bold)
        Text(text, color = quiet(), fontSize = 18.sp, lineHeight = 25.sp)
    }
}

/** What the app has to say ("Couldn't save…"), along the bottom for a few seconds. */
@Composable
fun TvToast(message: String?, modifier: Modifier = Modifier, onGone: () -> Unit) {
    // Kept while it fades out.
    var last by remember { mutableStateOf("") }
    LaunchedEffect(message) {
        if (message == null) return@LaunchedEffect
        last = message
        delay(6_000)
        onGone()
    }
    AnimatedVisibility(message != null, modifier.padding(bottom = TvBrand.overscanY), enter = fadeIn(), exit = fadeOut()) {
        Text(
            message ?: last,
            Modifier.widthIn(max = 700.dp).background(Color(0xFF312E5C), RoundedCornerShape(14.dp)).padding(horizontal = 20.dp, vertical = 12.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            color = Color.White, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium,
        )
    }
}
