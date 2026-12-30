package dev.onething.app.tv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.onething.app.Brand
import dev.onething.app.parseColor

/**
 * The TV's look, the Apple TV's: dark and calm, the brand gradient where the eye should go, and type to read from the
 * sofa. A TV is 960 x 540 dp whatever its pixels, so sizes here are half the Apple TV's points, and never under 12 sp.
 */
object TvBrand {
    val night = Color(0xFF0B0A1F)
    val warning = Color(0xFFFBBF24)
    val danger = Color(0xFFFB7185)
    val green = Color(0xFF34D399)

    /** A card's quiet fill on the dark background. */
    val card = Color.White.copy(alpha = 0.08f)

    /** TVs may cut off the picture's edges: nothing to read or select goes nearer to them (5 %). */
    val overscanX = 48.dp
    val overscanY = 27.dp

    /** Around a list that runs to the bottom of the screen (room for the focused item to grow, and the overscan). */
    val listTop = 8.dp
    val listBottom = overscanY + 8.dp
}

/** Quieter text on the dark background. */
fun quiet(alpha: Float = 0.7f) = Color.White.copy(alpha = alpha)

/** The background of every screen: the night color with two soft brand glows, edge to edge. */
fun Modifier.tvBackdrop(): Modifier = background(TvBrand.night).drawBehind {
    drawRect(Brush.radialGradient(listOf(Brand.indigo.copy(alpha = 0.45f), Color.Transparent), Offset.Zero, size.width * 0.57f))
    drawRect(Brush.radialGradient(listOf(Brand.pink.copy(alpha = 0.22f), Color.Transparent), Offset(size.width, size.height), size.width * 0.52f))
}

/** Something the remote can select. In focus it grows a little and gets a white edge, so it's always clear where you are. */
@Composable
fun TvSelectable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    fill: Brush = SolidColor(TvBrand.card),
    focusedFill: Brush = SolidColor(Color.White.copy(alpha = 0.2f)),
    growth: Float = 1.05f,
    role: Role = Role.Button,
    clickLabel: String? = null,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) growth else 1f, label = "focus")
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(if (focused) focusedFill else fill)
            .border(BorderStroke(if (focused) 3.dp else 1.dp, if (focused) Color.White else quiet(0.06f)), shape)
            .clickable(interaction, indication = null, onClickLabel = clickLabel, role = role, onClick = onClick),
    ) { content(focused) }
}

/** A button: white with dark text in focus. */
@Composable
fun TvButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, size: TextUnit = 15.sp) {
    TvSelectable(onClick, modifier, shape = CircleShape, fill = SolidColor(quiet(0.14f)), focusedFill = SolidColor(Color.White)) { focused ->
        val color = if (focused) TvBrand.night else Color.White
        Row(Modifier.padding(horizontal = 20.dp, vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            icon?.let { Icon(it, contentDescription = null, tint = color, modifier = Modifier.size(18.dp)) }
            Text(text, color = color, fontSize = size, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** A short label ("Due in 3h", "Overdue · 2h ago"). */
@Composable
fun TvChip(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, tint: Color = Color.White, fill: Color = tint.copy(alpha = 0.16f)) {
    Row(
        modifier.background(fill, CircleShape).padding(horizontal = 11.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(it, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp)) }
        Text(text, color = tint, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TABULAR)
    }
}

/** Digits all the same width: a clock doesn't wobble as it counts. */
val TABULAR = TextStyle(fontFeatureSettings = "tnum")

val TvWhen.tint: Color get() = if (urgent) TvBrand.danger else TvBrand.warning
val TvWhen.icon: ImageVector get() = if (urgent) Icons.Filled.Warning else Icons.Filled.DateRange

/** "STEPS", "TODAY": a small heading over a list. */
@Composable
fun TvHeading(text: String, modifier: Modifier = Modifier) =
    Text(text.uppercase(), modifier, color = quiet(0.55f), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)

/** The colored dot of a group. */
@Composable
fun TvDot(hex: String?, size: Dp) = Box(Modifier.size(size).background(parseColor(hex) ?: Brand.violet, CircleShape))

/** A task on a card: its group's color down the side, its title, when it's due and how far along it is. */
@Composable
fun TvCardView(card: TvCard, onClick: () -> Unit, modifier: Modifier = Modifier, minHeight: Dp = 80.dp, titleSize: TextUnit = 16.sp) {
    TvSelectable(onClick, modifier) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(5.dp).fillMaxHeight().background(parseColor(card.groupColor) ?: Brand.violet))
            Column(Modifier.fillMaxWidth().heightIn(min = minHeight).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                // The group, and for a step the task it belongs to.
                val caption = listOfNotNull(card.group?.uppercase(), card.parentTitle).joinToString("  ·  ")
                if (caption.isNotEmpty()) {
                    Text(caption, color = quiet(0.6f), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    card.title, color = if (card.isDone) quiet(0.65f) else Color.White, fontSize = titleSize, lineHeight = titleSize * 1.25f, fontWeight = FontWeight.SemiBold,
                    textDecoration = if (card.isDone) TextDecoration.LineThrough else null, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (card.due != null || card.progress != null) {
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        card.due?.let { Text(it.text, color = it.tint, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
                        card.progress?.let { Text(it, color = quiet(0.65f), fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
    }
}

/**
 * A window over the whole screen: the remote stays in it, Back closes it, and the focus returns to where it was.
 * Play/Pause is [onMediaKey]'s, or does nothing: it never goes on to whatever last played music or a film.
 */
@Composable
fun TvDialog(onClose: () -> Unit, onMediaKey: (TvMediaKey) -> Unit = {}, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(
            Modifier.onPreviewKeyEvent { event ->
                val key = TvMediaKey.of(event.nativeKeyEvent.keyCode) ?: return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) onMediaKey(key)
                true
            },
        ) { content() }
    }
}

/** A list that runs to the bottom of the screen, its focused item clear of the edge the TV may cut off. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvListScroll(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val spec = remember(density) {
        val top = with(density) { TvBrand.listTop.toPx() }
        val bottom = with(density) { TvBrand.listBottom.toPx() }
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = TvScroll.distance(offset, size, containerSize, top, bottom)
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

/** Asks before something happens. The focus starts on [confirm], or on [cancel] when [careful]. Back is [cancel]. */
@Composable
fun TvQuestion(title: String, message: String, confirm: String, cancel: String, careful: Boolean = false, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val first = remember { FocusRequester() }
    TvDialog(onCancel) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
            Column(
                Modifier.widthIn(max = 520.dp).background(Color(0xFF1E1B3A), RoundedCornerShape(24.dp)).padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(title, color = Color.White, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(message, color = quiet(0.8f), fontSize = 16.sp, lineHeight = 22.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TvButton(confirm, onConfirm, if (careful) Modifier else Modifier.focusRequester(first))
                    TvButton(cancel, onCancel, if (careful) Modifier.focusRequester(first) else Modifier)
                }
            }
        }
        LaunchedEffect(Unit) { first.tryFocus() }
    }
}

/** Moves the focus here, if this is on screen. */
fun FocusRequester.tryFocus() {
    runCatching { requestFocus() }
}
