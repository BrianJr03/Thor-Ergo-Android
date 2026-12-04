package jr.brian.thorkbm.feature.panel.plugin

import jr.brian.thorkbm.core.injection.accessibility.EditorFocus

/** Runs an action later on the caller's thread. */
fun interface Scheduler {
    fun schedule(delayMs: Long, action: () -> Unit): Cancellable
}

fun interface Cancellable {
    fun cancel()
}

/**
 * Auto-open (contract version 2): asks Command Panel for the lower screen when a text field gets focus, and hands it
 * back when typing is done. Pure Kotlin and single-threaded; [PluginAutoShow] feeds it from the main thread.
 *
 * - While watching ([setWatching]) and no session is up, each new editor focus sends one request, after
 *   [DEBOUNCE_MS] so a field that only flashes past is skipped.
 * - A session counts as auto-opened when Command Panel marks it as the answer to a request (EXTRA_REQUESTED), at
 *   version 2 or later, with the field still focused. Without the mark, a start within [MATCH_MS] of a request
 *   counts instead. Only those close themselves: when input finishes and no editor follows within [HOP_MS]
 *   (focus hopping between fields keeps it open). Sessions opened from Command Panel's tile never auto-close.
 * - An editor focus gets one chance. If it already had a session (asked for or not), it isn't asked again when that
 *   session ends, so hiding the panel with the field still focused keeps it hidden. Moving to another field, or
 *   leaving fields for longer than [HOP_MS], starts over.
 */
class AutoShow(
    private val scheduler: Scheduler,
    private val now: () -> Long,
    private val effects: Effects,
) {
    interface Effects {
        /** Send MSG_REQUEST_SHOW to Command Panel. */
        fun requestShow()

        /** Close the running session with CLOSED_INPUT_DONE. */
        fun closeInputDone()
    }

    private enum class Session { NONE, MANUAL, AUTO }

    private var watching = false
    private var session = Session.NONE
    private var editor: EditorFocus? = null

    /** The editor focus that already had its chance: a request, or a session while it was focused. */
    private var handled: EditorFocus? = null
    private var requestedAt: Long? = null
    private var pendingRequest: Cancellable? = null
    private var pendingSettle: Cancellable? = null

    /** Command Panel started (MSG_WATCH 1) or stopped (MSG_WATCH 0, unbind, death) watching. */
    fun setWatching(on: Boolean) {
        if (on == watching) return
        watching = on
        if (on) {
            // Only fields focused from now on count; the one already focused doesn't pop the keyboard up.
            editor?.let { handled = it }
        } else {
            cancelRequest()
            requestedAt = null
        }
    }

    fun editorStarted(focus: EditorFocus) {
        cancelSettle()
        editor = focus
        if (focus == handled) return
        cancelRequest()
        if (session != Session.NONE) {
            // The lower screen is already ours; this field doesn't need to ask after the session.
            handled = focus
            return
        }
        if (!watching) return
        pendingRequest = scheduler.schedule(DEBOUNCE_MS) {
            pendingRequest = null
            request()
        }
    }

    fun editorFinished() {
        if (editor == null) return
        editor = null
        cancelRequest()
        cancelSettle()
        pendingSettle = scheduler.schedule(HOP_MS) {
            pendingSettle = null
            settled()
        }
    }

    /**
     * A session started (MSG_SHOW) with contract [version]. [requested] is MSG_SHOW's EXTRA_REQUESTED, or null when
     * Command Panel didn't send it.
     */
    fun sessionStarted(version: Int, requested: Boolean? = null) {
        val asked = requested ?: (requestedAt?.let { now() - it <= MATCH_MS } == true)
        requestedAt = null
        cancelRequest()
        session = when {
            asked && version >= 2 && editor != null -> Session.AUTO
            // A repeated MSG_SHOW keeps what the session already was.
            session == Session.AUTO -> Session.AUTO
            else -> Session.MANUAL
        }
        editor?.let { handled = it }
    }

    /** The session left ACTIVE: closed by either side, hidden, or Command Panel died. */
    fun sessionEnded() {
        session = Session.NONE
    }

    private fun request() {
        val focus = editor ?: return
        if (!watching || session != Session.NONE || focus == handled) return
        handled = focus
        requestedAt = now()
        effects.requestShow()
    }

    /** Input finished and no editor came back within [HOP_MS]: the user left the text fields. */
    private fun settled() {
        if (editor != null) return
        handled = null
        requestedAt = null
        if (session == Session.AUTO) effects.closeInputDone()
    }

    private fun cancelRequest() {
        pendingRequest?.cancel()
        pendingRequest = null
    }

    private fun cancelSettle() {
        pendingSettle?.cancel()
        pendingSettle = null
    }

    companion object {
        const val DEBOUNCE_MS = 150L
        const val HOP_MS = 500L

        /** Without EXTRA_REQUESTED: how long after a request a MSG_SHOW still counts as its answer. */
        const val MATCH_MS = PanelPluginContract.SHOWN_TIMEOUT_MS
    }
}
