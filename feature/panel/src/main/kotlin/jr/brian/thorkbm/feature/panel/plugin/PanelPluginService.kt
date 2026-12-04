package jr.brian.thorkbm.feature.panel.plugin

import android.app.Service
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.util.Log
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The panel as a Command Panel plugin: Command Panel binds this service and sends MSG_SHOW and
 * MSG_HIDE (see [PanelPluginContract]). The panel itself still runs in PanelService, which stays
 * private; this service only drives it through [PluginSession].
 */
@AndroidEntryPoint
class PanelPluginService : Service() {
    @Inject lateinit var session: PluginSession
    @Inject lateinit var autoShow: PluginAutoShow

    private val messenger by lazy {
        val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        Messenger(Handler(Looper.getMainLooper(), PluginMessages(CommandPanelCaller(packageManager, anySigner = debuggable), session, autoShow)))
    }

    override fun onBind(intent: Intent): IBinder = messenger.binder

    /**
     * Command Panel unbound or died: its panel is back, or it is gone and can't be told anything. Its standby bind
     * (auto-open) and its session binds use the same Intent, so this only comes once all of them are gone.
     */
    override fun onUnbind(intent: Intent): Boolean {
        session.hide()
        autoShow.stop()
        return false
    }
}

/** Checks every message's sender, then hands MSG_SHOW and MSG_HIDE to the session and MSG_WATCH to auto-open. */
internal class PluginMessages(
    private val caller: CallerCheck,
    private val session: PluginSession,
    private val watcher: PluginWatcher? = null,
) : Handler.Callback {
    override fun handleMessage(msg: Message): Boolean {
        if (!caller.isCommandPanel(msg.sendingUid)) {
            Log.w(PluginSession.TAG, "Ignored message ${msg.what} from uid ${msg.sendingUid}, not Command Panel")
            return true
        }
        when (msg.what) {
            PanelPluginContract.MSG_SHOW -> session.show(msg.arg1, msg.arg2, msg.replyTo, msg.requested())
            PanelPluginContract.MSG_HIDE -> session.hide()
            PanelPluginContract.MSG_WATCH -> watcher?.watch(msg.arg1 == 1, msg.replyTo) ?: return false
            else -> return false
        }
        return true
    }

    /** EXTRA_REQUESTED from MSG_SHOW's Bundle, or null when Command Panel didn't send one. */
    private fun Message.requested(): Boolean? {
        val data = peekData() ?: return null
        return try {
            if (data.containsKey(PanelPluginContract.EXTRA_REQUESTED)) data.getBoolean(PanelPluginContract.EXTRA_REQUESTED) else null
        } catch (_: RuntimeException) {
            // A Bundle that doesn't unparcel: treat it as unmarked.
            null
        }
    }
}
