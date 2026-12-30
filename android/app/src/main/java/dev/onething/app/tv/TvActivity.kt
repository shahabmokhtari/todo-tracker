package dev.onething.app.tv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.onething.app.BoardViewModel
import dev.onething.app.DemoBoard
import dev.onething.app.MainActivity
import dev.onething.app.OneThingTheme
import dev.onething.app.SyncHub
import dev.onething.app.isFromHistory
import dev.onething.app.isTv
import kotlinx.coroutines.launch

/**
 * One Thing on Android TV and Google TV: the same tasks, store and sync as on the phone ([BoardViewModel]), with
 * screens to read from the sofa and run with the remote (the Apple TV app's: Now, Board, Done, Sync).
 */
class TvActivity : ComponentActivity() {
    private val vm: BoardViewModel by viewModels()

    /** What the remote's media buttons do now (the Now screen sets it while it's showing). */
    private var onMediaKey: ((TvMediaKey) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Started on a phone (a launcher that lists every screen): the phone has its own. It asks isTv as well, so
        // the two never send you back and forth.
        if (!isTv(this)) {
            startActivity(handOver(this, MainActivity::class.java, intent))
            finish()
            return
        }
        setContent {
            OneThingTheme("dark") { TvRoot(vm) { onMediaKey = it } }
        }
        if (savedInstanceState == null && !intent.isFromHistory) vm.openLink(intent?.dataString)
        // The clocks, the lists and sync move on only while the app is on screen (WorkManager syncs when it isn't).
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { vm.whileOnScreen() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Opened again without asking for the demo board: back to your own tasks (as on the phone).
        vm.useIntent(if (intent.hasExtra(DemoBoard.EXTRA)) intent.getBooleanExtra(DemoBoard.EXTRA, false) else null)
        vm.openLink(intent.dataString)
    }

    /** Play/Pause runs the focus timer wherever the focus is on the Now screen (a held button counts once). */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val key = TvMediaKey.of(keyCode)
        val press = onMediaKey
        if (key == null || press == null) return super.onKeyDown(keyCode, event)
        if (event.repeatCount == 0) press(key)
        return true
    }

    // Else the release would go on to whatever last played music or a film.
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        (onMediaKey != null && TvMediaKey.of(keyCode) != null) || super.onKeyUp(keyCode, event)

    override fun onResume() {
        super.onResume()
        vm.resume()
    }

    override fun onStart() {
        super.onStart()
        vm.appVisible = true
    }

    override fun onStop() {
        super.onStop()
        vm.appVisible = false
        // Home was pressed: a change made just before still goes out (the screen's sync schedule stops here).
        if (vm.syncOn && !vm.demo && !isChangingConfigurations) SyncHub.soonInBackground(this)
    }

    companion object {
        /** Opens the TV's screens with what the phone's [intent] asked for: a task's link, the demo board. */
        fun from(context: Context, intent: Intent?): Intent = handOver(context, TvActivity::class.java, intent)

        private fun handOver(context: Context, to: Class<*>, intent: Intent?): Intent = Intent(context, to).apply {
            if (!intent.isFromHistory) data = intent?.dataString?.let(Uri::parse)
            if (intent?.hasExtra(DemoBoard.EXTRA) == true) putExtra(DemoBoard.EXTRA, intent.getBooleanExtra(DemoBoard.EXTRA, false))
        }
    }
}
