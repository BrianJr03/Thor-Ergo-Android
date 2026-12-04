package jr.brian.thorkbm.feature.panel.plugin

import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.os.SystemClock
import android.util.Log
import jr.brian.thorkbm.core.injection.accessibility.AccessibilityBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Takes MSG_WATCH from Command Panel. */
fun interface PluginWatcher {
    /** [on] is MSG_WATCH's `arg1 == 1`, [replyTo] the Messenger for MSG_REQUEST_SHOW. */
    fun watch(on: Boolean, replyTo: Messenger?)
}

/**
 * Auto-open's Android side: holds Command Panel's watch Messenger, feeds [AutoShow] with the accessibility service's
 * editor focus and the session's start and end, and carries out what it decides. Main thread only.
 *
 * The watch is separate from a session: dropping it (MSG_WATCH 0, Command Panel's death) never ends a session, and
 * a session ending never drops it. Only a full unbind ([stop]) does both, from [PanelPluginService.onUnbind].
 */
@Singleton
class PluginAutoShow @Inject constructor(
    private val session: PluginSession,
    bridge: AccessibilityBridge,
) : PluginWatcher, SessionObserver {
    private val handler = Handler(Looper.getMainLooper())
    private var watcher: Messenger? = null

    private val commandPanelDeath = IBinder.DeathRecipient { handler.post { if (watcher != null) stop() } }

    private val core = AutoShow(
        scheduler = { delayMs, action ->
            val runnable = Runnable(action)
            handler.postDelayed(runnable, delayMs)
            Cancellable { handler.removeCallbacks(runnable) }
        },
        now = SystemClock::uptimeMillis,
        effects = object : AutoShow.Effects {
            override fun requestShow() {
                val to = watcher ?: return
                try {
                    to.send(Message.obtain(null, PanelPluginContract.MSG_REQUEST_SHOW))
                    Log.i(PluginSession.TAG, "Text field focused: sent MSG_REQUEST_SHOW")
                } catch (e: RemoteException) {
                    Log.w(PluginSession.TAG, "Command Panel is gone; MSG_REQUEST_SHOW not delivered", e)
                }
            }

            override fun closeInputDone() {
                Log.i(PluginSession.TAG, "Text field left: closing with CLOSED_INPUT_DONE")
                session.closeInputDone()
            }
        },
    )

    init {
        session.observer = this
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            bridge.editorFocus.collect { focus -> if (focus != null) core.editorStarted(focus) else core.editorFinished() }
        }
    }

    override fun watch(on: Boolean, replyTo: Messenger?) {
        if (!on) return stop()
        if (replyTo == null) {
            Log.w(PluginSession.TAG, "MSG_WATCH without replyTo, ignored")
            return
        }
        if (replyTo == watcher) return
        unlink()
        try {
            replyTo.binder.linkToDeath(commandPanelDeath, 0)
        } catch (_: RemoteException) {
            return stop()
        }
        watcher = replyTo
        core.setWatching(true)
        Log.i(PluginSession.TAG, "Watching for text fields")
    }

    /** MSG_WATCH 0, Command Panel unbound, or it died. */
    fun stop() {
        val was = watcher != null
        unlink()
        watcher = null
        core.setWatching(false)
        if (was) Log.i(PluginSession.TAG, "Stopped watching for text fields")
    }

    override fun sessionStarted(version: Int, requested: Boolean?) = core.sessionStarted(version, requested)

    override fun sessionEnded() = core.sessionEnded()

    private fun unlink() {
        watcher?.binder?.let { runCatching { it.unlinkToDeath(commandPanelDeath, 0) } }
    }
}
