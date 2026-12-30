package dev.onething.app.tv

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.onething.app.BoardViewModel
import dev.onething.app.Brand
import dev.onething.app.greetingAt
import dev.onething.app.parseColor
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The living-room screen: the one thing to do now in huge type, the focus timer and time tracker when they run, a short
 * Up next row and how much got done today. Select on the task marks it done (after asking); Play/Pause, or the timer's
 * own button for remotes without one, starts, pauses and resumes the focus timer.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvNow(vm: BoardViewModel, screen: TvScreen, first: FocusRequester, onOpen: (TvCard) -> Unit, onSync: () -> Unit, onTimer: () -> Unit, takesSelect: () -> Boolean, onCelebrate: (String) -> Unit) {
    val board = vm.scope.board
    val focus = remember(vm.now, vm.version) { TvFocusClock.of(board, vm.now) }
    val tracker = remember(vm.now, vm.version) { TvTracker.of(board, vm.now) }
    // Not set up to sync yet (and not the made-up board): this screen offers it.
    val needsSetup = !vm.demo && !vm.syncOn && vm.syncBackends.isNotEmpty()
    var confirming by remember { mutableStateOf<TvHero?>(null) }
    // Down from the task goes past the timer's button (else nobody without Play/Pause finds it), then to the next task.
    val timerButton = remember { FocusRequester() }
    val nextTask = remember { FocusRequester() }
    val upNext = rememberLazyListState()
    var doneBefore by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(screen.doneToday) {
        val celebrate = TvCelebration.shouldCelebrate(doneBefore, screen.doneToday)
        doneBefore = screen.doneToday
        if (celebrate) onCelebrate(screen.cheer.orEmpty())
    }

    Column(Modifier.padding(bottom = TvBrand.overscanY), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(greetingAt(vm.now, ZoneId.systemDefault()), color = quiet(), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            tracker?.let { TvChip("⏱ ${it.title} · ${it.elapsed}", Modifier.widthIn(max = 420.dp), tint = Brand.indigoOnDark) }
            Spacer(Modifier.weight(1f))
            DoneBadge(screen.doneToday)
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                when (val hero = screen.hero) {
                    null -> AllClear(screen, needsSetup, first, onSync)
                    else -> HeroCard(hero, Modifier.focusRequester(first).focusProperties { down = timerButton }) { if (takesSelect()) confirming = hero }
                }
            }
            focus?.let { FocusDial(it) }
        }
        val showTimer = screen.hero != null || focus != null
        if (showTimer || screen.upNext.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (screen.upNext.isNotEmpty()) Text("Up next", color = quiet(), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                if (showTimer) TimerButton(TvRemote.label(vm.focusTimer), if (screen.hero == null) Modifier.focusRequester(first) else Modifier.focusRequester(timerButton).focusProperties { up = first }, onTimer)
            }
        }
        if (screen.upNext.isNotEmpty()) {
            // As wide as the TV: cards slide off its edge, not off an invisible one.
            LazyRow(
                Modifier.requiredWidth(LocalConfiguration.current.screenWidthDp.dp)
                    .focusProperties { enter = { if (upNext.firstVisibleItemIndex == 0) nextTask else FocusRequester.Default } }.focusGroup(),
                state = upNext,
                horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(horizontal = TvBrand.overscanX, vertical = 4.dp),
            ) {
                items(screen.upNext, key = { it.id }) { card ->
                    val isNext = card.id == screen.upNext.first().id
                    TvCardView(card, { onOpen(card) }, (if (isNext) Modifier.focusRequester(nextTask) else Modifier).width(212.dp).focusProperties { if (showTimer) up = if (screen.hero == null) first else timerButton }, minHeight = 104.dp)
                }
            }
        }
    }

    confirming?.let { hero ->
        val item = vm.itemOf(hero.id)
        if (item == null || item.isDone) {
            LaunchedEffect(Unit) { confirming = null }
        } else {
            val question = TvDoneQuestion.of(item)
            // Why it didn't work, if it didn't, shows along the bottom (vm.status).
            TvQuestion(question.title, question.message, question.button, "Not yet", onConfirm = { confirming = null; vm.complete(hero.id) }, onCancel = { confirming = null })
        }
    }
}

/** The task to do now, as big as it gets: its group, its title and when it's due. */
@Composable
private fun HeroCard(hero: TvHero, modifier: Modifier, onClick: () -> Unit) {
    val gradient = Brand.gradient
    TvSelectable(onClick, modifier.fillMaxWidth(), RoundedCornerShape(20.dp), fill = gradient, focusedFill = gradient, growth = 1.02f, clickLabel = "Mark done, after asking") {
        Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(14.dp).background(quiet(0.8f), CircleShape).padding(2.dp).background(parseColor(hero.card.groupColor) ?: Color.White, CircleShape))
                Text(
                    listOfNotNull(hero.card.group?.uppercase() ?: "DO THIS NOW", hero.step?.uppercase()).joinToString("  ·  "),
                    color = quiet(0.9f), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            hero.card.parentTitle?.let { Text(it, color = quiet(0.85f), fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            BigTitle(hero.card.title, Modifier.weight(1f, fill = false))
            if (hero.card.due != null || hero.reminder != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    hero.card.due?.let { TvChip(it.text, icon = it.icon, fill = if (it.urgent) Color(0xFF9F1239) else Color.Black.copy(alpha = 0.25f)) }
                    hero.reminder?.let { TvChip(it, icon = Icons.Filled.Notifications, fill = Color.Black.copy(alpha = 0.25f)) }
                }
            }
        }
    }
}

/** The title in the biggest type that fits in two lines (three in the smallest). */
@Composable
private fun BigTitle(title: String, modifier: Modifier) {
    var size by remember(title) { mutableFloatStateOf(54f) }
    val smallest = 30f
    Text(
        title, modifier, color = Color.White, fontSize = size.sp, lineHeight = (size * 1.15f).sp, fontWeight = FontWeight.Bold,
        maxLines = if (size <= smallest) 3 else 2, overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (it.hasVisualOverflow && size > smallest) size = (size - 4f).coerceAtLeast(smallest) },
    )
}

@Composable
private fun AllClear(screen: TvScreen, needsSetup: Boolean, first: FocusRequester, onSync: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(if (needsSetup) "Your one thing shows up here" else "All clear ✨", color = Color.White, fontSize = 46.sp, lineHeight = 52.sp, fontWeight = FontWeight.Bold)
        Text(if (needsSetup) "Set up sync to bring in the tasks from your phone or computer." else TvScreen.EMPTY, color = quiet(), fontSize = 20.sp, lineHeight = 27.sp)
        if (needsSetup) {
            TvButton("Set up sync", onSync, Modifier.focusRequester(first))
        } else if (screen.waitingCount > 0) {
            Text("${screen.waitingCount} waiting until later.", color = quiet(0.55f), fontSize = 16.sp)
        }
    }
}

/** What Play/Pause does now. It's a button too: many Google TV remotes have no Play/Pause. */
@Composable
private fun TimerButton(text: String, modifier: Modifier, onClick: () -> Unit) {
    TvSelectable(onClick, modifier, shape = CircleShape, fill = SolidColor(quiet(0.08f)), focusedFill = SolidColor(Color.White), growth = 1f) { focused ->
        val color = if (focused) TvBrand.night else quiet(0.75f)
        Row(Modifier.padding(horizontal = 14.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(width = 18.dp, height = 11.dp)) {
                val bar = size.width * 0.13f
                drawPath(Path().apply { moveTo(0f, 0f); lineTo(size.width * 0.52f, size.height / 2); lineTo(0f, size.height); close() }, color)
                drawRect(color, Offset(size.width * 0.62f, 0f), Size(bar, size.height))
                drawRect(color, Offset(size.width - bar, 0f), Size(bar, size.height))
            }
            Text(text, color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/** The focus timer: a ring that fills as the session goes, with the time left in big, steady digits. */
@Composable
private fun FocusDial(clock: TvFocusClock) {
    val gone by animateFloatAsState(clock.fraction, tween(1_000, easing = LinearEasing), label = "timer")
    val gradient = Brand.gradient
    Box(
        Modifier.size(212.dp).alpha(if (clock.isPaused) 0.8f else 1f).clearAndSetSemantics {
            contentDescription = "${clock.label}${if (clock.isPaused) ", paused" else ""}, ${clock.time} left"
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(6.dp)) {
            val stroke = Stroke(11.dp.toPx(), cap = StrokeCap.Round)
            drawArc(quiet(0.1f), 0f, 360f, useCenter = false, style = stroke)
            if (gone > 0f) {
                val brush = if (clock.isBreak) SolidColor(TvBrand.green) else gradient
                drawArc(brush, -90f, 360f * gone, useCenter = false, style = stroke)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (clock.isPaused) "Paused" else clock.label, color = if (clock.isPaused) TvBrand.warning else quiet(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(clock.time, color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Bold, style = TABULAR)
            clock.taskTitle?.takeIf { !clock.isBreak }?.let {
                Text(it, Modifier.widthIn(max = 140.dp), color = quiet(0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** "4 done today" at the top right. */
@Composable
private fun DoneBadge(count: Int) {
    Row(Modifier.background(quiet(0.08f), CircleShape).padding(horizontal = 14.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = if (count > 0) Color(0xFFC084FC) else quiet(0.4f), modifier = Modifier.size(18.dp))
        Text("$count", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("done today", color = quiet(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** A burst of brand-colored confetti and a cheer when a task gets done. */
@Composable
fun TvCelebrationView(text: String) {
    val burst = remember { Animatable(0f) }
    LaunchedEffect(Unit) { burst.animateTo(1f, tween(1_800, easing = LinearOutSlowInEasing)) }
    val colors = remember { listOf(Brand.indigo, Brand.violet, Brand.pink, TvBrand.warning, TvBrand.green, Color.White) }
    Box(Modifier.fillMaxSize().background(TvBrand.night.copy(alpha = 0.82f)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val t = burst.value
            repeat(48) { i ->
                val angle = i / 48.0 * 2 * PI + i % 5 * 0.11
                val far = (190 + i * 37 % 130).dp.toPx() * t
                val at = Offset(center.x + (cos(angle) * far).toFloat(), center.y + (sin(angle) * far * 0.7).toFloat() + 60.dp.toPx() * t)
                val piece = if (i % 3 == 0) Size(7.dp.toPx(), 15.dp.toPx()) else Size(11.dp.toPx(), 7.dp.toPx())
                rotate(i * 47f * t, at) { drawRoundRect(colors[i % colors.size], at, piece, CornerRadius(2.dp.toPx()), alpha = 1f - t) }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("🎉", fontSize = 64.sp)
            Text("Done!", color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.ExtraBold)
            Text(text, color = quiet(0.85f), fontSize = 20.sp, fontWeight = FontWeight.Medium)
        }
    }
}
