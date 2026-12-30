package dev.onething.app.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.onething.app.BoardViewModel
import dev.onething.app.Brand
import java.util.UUID
import kotlinx.coroutines.launch

/**
 * The Board to look at: Inbox, Next, Doing and Done side by side, every group together. Cards open their details;
 * nothing moves from here (the phone, the computer or an agent does that).
 */
@Composable
fun TvBoard(vm: BoardViewModel, onOpen: (TvCard) -> Unit) {
    val board = vm.scope.board
    val columns = remember(vm.version, board) { TvColumn.all(board, vm.now) }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        columns.forEach { column ->
            Column(Modifier.weight(1f)) {
                Row(Modifier.padding(start = 6.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(column.title, Modifier.alignByBaseline(), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("${column.cards.size}", Modifier.alignByBaseline(), color = quiet(0.55f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                if (column.cards.isEmpty()) Text("Nothing here", Modifier.padding(start = 6.dp, top = 10.dp), color = quiet(0.5f), fontSize = 14.sp)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = TvBrand.listTop, bottom = TvBrand.listBottom)) {
                    items(column.cards, key = { it.id }) { card -> TvCardView(card, { onOpen(card) }, Modifier.fillMaxWidth(), titleSize = 15.sp) }
                }
            }
        }
    }
}

/** What got done: today's count, big, with a cheer, and the tasks themselves (today, then the last two weeks). */
@Composable
fun TvDone(vm: BoardViewModel, screen: TvScreen, onOpen: (TvCard) -> Unit) {
    val board = vm.scope.board
    val recent = remember(vm.version, board) {
        val today = screen.done.map { it.id }.toSet()
        TvColumn.all(board, vm.now).last().cards.filter { it.id !in today }
    }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
        Column(Modifier.width(290.dp).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Done today", color = quiet(), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text("${screen.doneToday}", fontSize = 130.sp, lineHeight = 136.sp, fontWeight = FontWeight.ExtraBold, style = TextStyle(brush = Brand.gradient))
            Text(
                screen.cheer ?: "Nothing yet today. The first one is the hardest, and it’s right there on Now.",
                color = quiet(0.85f), fontSize = 18.sp, lineHeight = 25.sp, fontWeight = FontWeight.Medium,
            )
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = TvBrand.listTop, bottom = TvBrand.listBottom)) {
            if (screen.done.isNotEmpty()) {
                item { TvHeading("Today") }
                items(screen.done, key = { it.id }) { DoneRow(it) { onOpen(it) } }
            }
            if (recent.isNotEmpty()) {
                item { TvHeading("Last two weeks", Modifier.padding(top = 6.dp)) }
                items(recent, key = { it.id }) { DoneRow(it) { onOpen(it) } }
            }
            if (screen.done.isEmpty() && recent.isEmpty()) item { Text("Finished tasks show up here.", color = quiet(0.55f), fontSize = 15.sp) }
        }
    }
}

@Composable
private fun DoneRow(card: TvCard, onClick: () -> Unit) {
    TvSelectable(onClick, Modifier.fillMaxWidth(), growth = 1.02f) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Color(0xFFC084FC), modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                card.parentTitle?.let { Text(it, color = quiet(0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Text(card.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            card.group?.let { Text(it, color = quiet(0.6f), fontSize = 13.sp, maxLines = 1) }
        }
    }
}

/**
 * A task's details, to read from the sofa: its group, when it's due, its description, steps, reminders and notes. Back
 * closes it. From Up next it can be marked done (after asking).
 */
@Composable
fun TvDetailsScreen(vm: BoardViewModel, id: UUID, canMarkDone: Boolean, onMediaKey: (TvMediaKey) -> Unit, onClose: () -> Unit) {
    var confirming by remember(id) { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    val pane = remember { FocusRequester() }
    TvDialog(onClose, onMediaKey) {
        // The version moves with every redraw of the board: the details follow it.
        val item = remember(vm.version, id) { vm.itemOf(id) }
        val details = remember(vm.version, id) { item?.let { TvDetails.of(it, vm.scope.board, vm.now) } }
        val offersDone = canMarkDone && details?.card?.isDone == false
        val hasLists = details != null && (details.isLong || details.steps.isNotEmpty() || details.notes.isNotEmpty() || details.reminders.isNotEmpty())
        // The buttons are at the bottom and the lists at the top right: up or right gets there, left or down back.
        val toPane = if (hasLists) pane else FocusRequester.Default
        Box(Modifier.fillMaxSize().tvBackdrop()) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = TvBrand.overscanX, vertical = TvBrand.overscanY + 8.dp),
                horizontalArrangement = Arrangement.spacedBy(36.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (details == null) Text("This task isn’t here any more.", color = Color.White, fontSize = 24.sp) else Facts(details)
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (offersDone) TvButton("Mark done", { confirming = true }, Modifier.focusRequester(first).focusProperties { up = toPane }, Icons.Filled.Check)
                        TvButton("Close", onClose, (if (offersDone) Modifier else Modifier.focusRequester(first)).focusProperties {
                            up = toPane
                            right = toPane
                        })
                    }
                }
                if (details != null && hasLists) {
                    ScrollPane(
                        Modifier.width(370.dp).focusRequester(pane).focusProperties {
                            left = first
                            down = first
                        },
                    ) { Lists(details) }
                }
            }
            TvToast(vm.status?.let(TvWords::of), Modifier.align(Alignment.BottomCenter)) { vm.status = null }
        }
        LaunchedEffect(id, offersDone) { first.tryFocus() }
        if (confirming && item != null) {
            val question = TvDoneQuestion.of(item)
            TvQuestion(
                question.title, question.message, question.button, "Not yet",
                onConfirm = {
                    confirming = false
                    // If the board refuses it, the details stay open and say why.
                    if (vm.complete(id)) onClose()
                },
                onCancel = { confirming = false },
            )
        }
    }
}

@Composable
private fun Facts(details: TvDetails) {
    val card = details.card
    card.group?.let {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TvDot(card.groupColor, 11.dp)
            Text(it.uppercase(), color = quiet(), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        }
    }
    card.parentTitle?.let { Text(it, color = quiet(0.65f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    val size = if (card.title.length > 60) 26.sp else 36.sp
    Text(card.title, color = Color.White, fontSize = size, lineHeight = size * 1.17f, fontWeight = FontWeight.Bold, maxLines = 4, overflow = TextOverflow.Ellipsis)
    if (card.isDone || card.due != null || card.progress != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (card.isDone) TvChip("Done", icon = Icons.Filled.CheckCircle, tint = TvBrand.green)
            card.due?.let { TvChip(it.text, icon = it.icon, tint = it.tint) }
            card.progress?.let { TvChip(it) }
        }
    }
    details.details?.takeIf { !details.isLong }?.let { Text(it, color = quiet(0.88f), fontSize = 16.sp, lineHeight = 23.sp) }
}

@Composable
private fun Lists(details: TvDetails) {
    details.details?.takeIf { details.isLong }?.let {
        TvHeading("Details")
        Text(it, color = Color.White, fontSize = 15.sp, lineHeight = 22.sp)
    }
    if (details.steps.isNotEmpty()) {
        TvHeading("Steps", Modifier.padding(top = if (details.isLong) 8.dp else 0.dp))
        details.steps.forEach { step ->
            Row(Modifier.padding(start = 20.dp * step.depth), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (step.isDone) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = "Done", tint = Color(0xFFC084FC), modifier = Modifier.size(20.dp))
                } else {
                    Box(Modifier.size(20.dp).padding(2.dp).border(1.5.dp, quiet(0.5f), RoundedCornerShape(50)))
                }
                Text(step.title, color = if (step.isDone) quiet(0.55f) else Color.White, fontSize = 15.sp, lineHeight = 20.sp, textDecoration = if (step.isDone) TextDecoration.LineThrough else null)
            }
        }
    }
    if (details.reminders.isNotEmpty()) {
        TvHeading("Reminders", Modifier.padding(top = 8.dp))
        details.reminders.forEach {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Filled.Notifications, contentDescription = null, tint = TvBrand.warning, modifier = Modifier.size(18.dp))
                Text(it, color = Color.White, fontSize = 15.sp, lineHeight = 20.sp)
            }
        }
    }
    if (details.notes.isNotEmpty()) {
        TvHeading("Notes", Modifier.padding(top = 8.dp))
        details.notes.forEach { note ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(note.text, color = Color.White, fontSize = 15.sp, lineHeight = 20.sp)
                Text(note.meta, color = quiet(0.6f), fontSize = 12.sp)
            }
        }
    }
}

/** Something to read that may be longer than the screen: in focus, up and down on the remote scroll it. */
@Composable
private fun ScrollPane(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { 120.dp.toPx() }
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .background(quiet(if (focused) 0.12f else 0.06f), shape)
            .border(if (focused) 3.dp else 1.dp, if (focused) Color.White else Color.Transparent, shape)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { event ->
                val by = when (event.key) {
                    Key.DirectionDown -> if (scroll.canScrollForward) step else 0f
                    Key.DirectionUp -> if (scroll.canScrollBackward) -step else 0f
                    else -> 0f
                }
                if (by != 0f && event.type == KeyEventType.KeyDown) scope.launch { scroll.animateScrollBy(by) }
                by != 0f
            }
            .focusable()
            .verticalScroll(scroll)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
        content = content,
    )
}
