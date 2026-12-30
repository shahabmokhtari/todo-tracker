package dev.onething.app.tv

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.onething.app.BoardViewModel
import dev.onething.app.Brand
import dev.onething.app.SyncHub
import dev.onething.app.syncAgo
import dev.onething.core.sync.SyncSettings

/**
 * Sync on the TV: the same private GitHub gist your phones and computers sync through. Set up with the remote: scan the
 * code on your phone to make a token, then type or paste it here.
 */
@Composable
fun TvSync(vm: BoardViewModel) {
    val first = remember { FocusRequester() }
    // Signing in again (the token ran out, or can't be read any more) is setting it up again.
    val signIn = vm.syncOn && vm.syncBackend?.token != null && (vm.syncNeedsSignIn || vm.syncStatus.lastError?.contains("Sign in") == true || vm.syncStatus.lastError?.contains("sign-in") == true)
    val showsStatus = vm.syncOn && !signIn
    if (showsStatus) Status(vm, first) else SetUp(vm, first)
    // Connected, or turned off: what was selected is gone, and the focus goes to what's there now.
    var shown by remember { mutableStateOf(showsStatus) }
    LaunchedEffect(showsStatus) {
        if (showsStatus != shown) first.tryFocus()
        shown = showsStatus
    }
}

/** Not set up yet: the steps, a code to scan for the token page, and the token and library fields. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SetUp(vm: BoardViewModel, first: FocusRequester) {
    // Not saveable: the token never goes into the saved screen state.
    var token by remember { mutableStateOf("") }
    var library by rememberSaveable(vm.syncLibrary) { mutableStateOf(vm.syncLibrary) }
    var problem by remember { mutableStateOf<String?>(null) }
    val note = if (vm.demo) "This is a made-up board for screenshots: nothing here is saved or synced." else (vm.syncMessage ?: vm.syncStatus.lastError?.takeIf { vm.syncOn })?.let(TvWords::of)

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
        // Coming down from the tabs starts at the token.
        Column(Modifier.weight(1f).focusProperties { enter = { first } }.focusGroup().verticalScroll(rememberScrollState()).padding(end = 6.dp, bottom = TvBrand.listBottom), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Sync with your other devices", color = Color.White, fontSize = 28.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold)
            Text(
                "This TV shows the tasks your phones and computers sync through a private GitHub gist. What you mark done here is done there too.",
                color = quiet(0.8f), fontSize = 15.sp, lineHeight = 21.sp,
            )
            TvPairing.steps.forEachIndexed { index, step ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(26.dp).background(Brand.gradient, CircleShape), contentAlignment = Alignment.Center) {
                        Text("${index + 1}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(step, color = Color.White, fontSize = 15.sp, lineHeight = 21.sp)
                }
            }
            Row(Modifier.padding(top = 4.dp, start = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TvField("GitHub token", token, Modifier.weight(1.4f).focusRequester(first), secret = true) { token = it }
                TvField("Library", library, Modifier.weight(1f)) { library = it }
            }
            Row(Modifier.padding(start = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                TvButton("Connect", {
                    when (val check = TvPairing.check(token)) {
                        is TvPairing.Check.Problem -> problem = check.why
                        is TvPairing.Check.Ok -> {
                            problem = null
                            if (!vm.demo) {
                                vm.turnOnSync(SyncSettings.GIST, check.token, library)
                                token = ""
                            }
                        }
                    }
                })
                // Test builds: a folder on the TV, to try sync without a GitHub account (as on the phone).
                vm.syncBackends.firstOrNull { it.token == null }?.let { folder -> TvButton("Use ${folder.name}", { vm.turnOnSync(folder.id, null, library) }) }
                if (vm.syncOn) TvButton("Turn off sync", { vm.turnOffSync() })
            }
            (problem ?: note)?.let { Text(it, Modifier.padding(start = 6.dp), color = TvBrand.warning, fontSize = 15.sp, lineHeight = 21.sp) }
        }
        Column(Modifier.width(210.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            QrCode(SyncHub.NEW_TOKEN_URL)
            Text("Scan with your phone to make a token", color = Color.White, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text("github.com › Settings › Tokens, with only “gist” ticked", color = quiet(), fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center)
        }
    }
}

/** Set up: where it syncs, when it last did, the other devices, and Sync now / Turn off. */
@Composable
private fun Status(vm: BoardViewModel, first: FocusRequester) {
    var turningOff by remember { mutableStateOf(false) }
    val status = vm.syncStatus
    Row(Modifier.fillMaxSize().padding(bottom = TvBrand.overscanY), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Text("Syncing", color = Color.White, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
            Line("Through", vm.syncBackend?.name?.replaceFirstChar { it.uppercase() } ?: "A place this version doesn’t know")
            Line("Library", vm.syncLibrary)
            Line("Last synced", status.lastSync?.let { syncAgo(it, vm.now) } ?: if (vm.syncBusy) "Syncing now…" else "Not yet")
            (vm.syncMessage ?: status.lastError ?: vm.syncNotice)?.let { Text(TvWords.of(it), color = TvBrand.warning, fontSize = 15.sp, lineHeight = 21.sp) }
            Text(
                "It syncs when you open the app, a few seconds after a change, every minute while it’s open, and now and then when it’s closed.",
                color = quiet(0.65f), fontSize = 14.sp, lineHeight = 20.sp,
            )
            Row(Modifier.padding(start = 6.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                // Not switched off while it syncs (it would lose the focus): a press does nothing then.
                TvButton(if (vm.syncBusy) "Syncing…" else "Sync now", { vm.syncNow() }, Modifier.focusRequester(first))
                TvButton("Turn off sync", { turningOff = true })
            }
        }
        Column(Modifier.width(280.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TvHeading("Other devices")
            if (status.devices.isEmpty()) Text("None yet", color = quiet(0.6f), fontSize = 15.sp)
            status.devices.forEach { device ->
                Column {
                    Text(device.name.ifBlank { "A device" }, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Synced ${syncAgo(device.at, vm.now)}", color = quiet(0.6f), fontSize = 13.sp)
                }
            }
        }
    }
    if (turningOff) {
        TvQuestion(
            "Turn off sync on this TV?", "Your tasks stay here and on your other devices; they just stop syncing. The token is forgotten on this TV.",
            confirm = "Turn off", cancel = "Cancel", careful = true,
            onConfirm = { turningOff = false; vm.turnOffSync() }, onCancel = { turningOff = false },
        )
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.width(120.dp), color = quiet(0.6f), fontSize = 16.sp)
        Text(value, color = Color.White, fontSize = 16.sp)
    }
}

/**
 * A field to fill in with the remote: it shows what's in it, and Select opens a box with the TV's keyboard. (The
 * keyboard would otherwise pop up, and take the arrows, just from passing over it.)
 */
@Composable
private fun TvField(label: String, value: String, modifier: Modifier, secret: Boolean = false, onChange: (String) -> Unit) {
    var typing by remember { mutableStateOf(false) }
    TvSelectable({ typing = true }, modifier, growth = 1.02f, clickLabel = "Type it") {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text(label, color = quiet(0.7f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (value.isEmpty()) "Select to type it" else if (secret) "•".repeat(value.length.coerceAtMost(24)) else value,
                color = if (value.isEmpty()) quiet(0.55f) else Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (typing) {
        val box = remember { FocusRequester() }
        val ok = remember { FocusRequester() }
        TvDialog({ typing = false }) {
            val keyboard = LocalSoftwareKeyboardController.current
            // At the top: the TV's keyboard comes up from the bottom.
            Box(Modifier.fillMaxSize().tvBackdrop().padding(horizontal = TvBrand.overscanX, vertical = TvBrand.overscanY), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(label, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value, onChange, Modifier.fillMaxWidth().focusRequester(box).semantics { contentDescription = label }
                            // The keyboard was closed with Back: the box would keep the arrows and Select to itself.
                            .onPreviewKeyEvent { event ->
                                val ours = event.key == Key.DirectionDown || event.key == Key.DirectionCenter
                                if (ours && event.type == KeyEventType.KeyDown) if (event.key == Key.DirectionDown) ok.tryFocus() else keyboard?.show()
                                ours
                            },
                        textStyle = TextStyle(fontSize = 18.sp), singleLine = true,
                        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                        keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { typing = false }),
                    )
                    Text(if (secret) "Kept encrypted on this TV, and sent only to GitHub." else "Devices with the same library name sync together.", color = quiet(), fontSize = 14.sp)
                    TvButton("OK", { typing = false }, Modifier.focusRequester(ok))
                }
            }
            LaunchedEffect(Unit) { box.tryFocus() }
        }
    }
}

/** A QR code on white (with the quiet edge scanners need), crisp at any size. */
@Composable
private fun QrCode(text: String) {
    val code = remember(text) { TvQrCode.of(text) } ?: return
    Box(Modifier.background(Color.White, RoundedCornerShape(16.dp)).padding(16.dp)) {
        Canvas(Modifier.size(178.dp).semantics { contentDescription = "A QR code that opens GitHub’s page for a new token" }) {
            // Whole pixels, so no hairlines show between the squares.
            val square = kotlin.math.floor(size.width / code.size)
            val edge = (size.width - square * code.size) / 2
            for (y in 0 until code.size) for (x in 0 until code.size) {
                if (code.isDark(x, y)) drawRect(Color.Black, Offset(edge + x * square, edge + y * square), Size(square, square))
            }
        }
    }
}
