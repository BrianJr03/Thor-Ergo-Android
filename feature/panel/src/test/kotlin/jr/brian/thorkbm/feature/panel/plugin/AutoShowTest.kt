package jr.brian.thorkbm.feature.panel.plugin

import com.google.common.truth.Truth.assertThat
import jr.brian.thorkbm.core.injection.accessibility.EditorFocus
import jr.brian.thorkbm.feature.panel.plugin.AutoShow.Companion.DEBOUNCE_MS
import jr.brian.thorkbm.feature.panel.plugin.AutoShow.Companion.HOP_MS
import jr.brian.thorkbm.feature.panel.plugin.AutoShow.Companion.MATCH_MS
import org.junit.Test

/** Auto-open's decisions: when to ask Command Panel for the lower screen and when to hand it back. */
class AutoShowTest {
    /** Virtual time: [advance] runs what is due, in order. */
    private class FakeScheduler : Scheduler {
        var time = 0L
        private val tasks = mutableListOf<Pair<Long, () -> Unit>>()

        override fun schedule(delayMs: Long, action: () -> Unit): Cancellable {
            val task = time + delayMs to action
            tasks += task
            return Cancellable { tasks.remove(task) }
        }

        fun advance(ms: Long) {
            val until = time + ms
            while (true) {
                val next = tasks.filter { it.first <= until }.minByOrNull { it.first } ?: break
                tasks.remove(next)
                time = next.first
                next.second()
            }
            time = until
        }
    }

    private val scheduler = FakeScheduler()
    private val effects = mutableListOf<String>()
    private val autoShow: AutoShow = AutoShow(
        scheduler,
        { scheduler.time },
        object : AutoShow.Effects {
            override fun requestShow() {
                effects += REQUEST
            }

            override fun closeInputDone() {
                effects += CLOSE
                autoShow.sessionEnded()
            }
        },
    )

    private fun focus(field: EditorFocus = FIELD_A) {
        autoShow.editorStarted(field)
        scheduler.advance(DEBOUNCE_MS)
    }

    private fun leave() {
        autoShow.editorFinished()
        scheduler.advance(HOP_MS)
    }

    /** Watching, a field focused, and Command Panel answered the request with a session. */
    private fun autoSession(version: Int = 2) {
        autoShow.setWatching(true)
        focus()
        autoShow.sessionStarted(version)
        effects.clear()
    }

    @Test
    fun `a focused field asks once after the debounce`() {
        autoShow.setWatching(true)
        autoShow.editorStarted(FIELD_A)
        scheduler.advance(DEBOUNCE_MS - 1)
        assertThat(effects).isEmpty()
        scheduler.advance(1)
        assertThat(effects).containsExactly(REQUEST)
        autoShow.editorStarted(FIELD_A) // restarted input, same field
        scheduler.advance(DEBOUNCE_MS)
        assertThat(effects).containsExactly(REQUEST)
    }

    @Test
    fun `a field that only flashes past is skipped`() {
        autoShow.setWatching(true)
        autoShow.editorStarted(FIELD_A)
        scheduler.advance(DEBOUNCE_MS / 2)
        autoShow.editorFinished()
        scheduler.advance(HOP_MS)
        assertThat(effects).isEmpty()
    }

    @Test
    fun `nothing is asked without watching`() {
        focus()
        assertThat(effects).isEmpty()
    }

    @Test
    fun `the field already focused when watching starts doesn't ask`() {
        autoShow.editorStarted(FIELD_A)
        autoShow.setWatching(true)
        scheduler.advance(DEBOUNCE_MS)
        assertThat(effects).isEmpty()
        focus(FIELD_B)
        assertThat(effects).containsExactly(REQUEST)
    }

    @Test
    fun `stopping the watch cancels a pending request`() {
        autoShow.setWatching(true)
        autoShow.editorStarted(FIELD_A)
        autoShow.setWatching(false)
        scheduler.advance(DEBOUNCE_MS)
        assertThat(effects).isEmpty()
    }

    @Test
    fun `leaving the field closes the session it opened`() {
        autoSession()
        autoShow.editorFinished()
        scheduler.advance(HOP_MS - 1)
        assertThat(effects).isEmpty()
        scheduler.advance(1)
        assertThat(effects).containsExactly(CLOSE)
    }

    @Test
    fun `hopping between fields keeps the session open`() {
        autoSession()
        autoShow.editorFinished()
        scheduler.advance(HOP_MS / 2)
        focus(FIELD_B)
        scheduler.advance(HOP_MS * 2)
        assertThat(effects).isEmpty()
        leave()
        assertThat(effects).containsExactly(CLOSE)
    }

    @Test
    fun `a session opened from the tile never closes itself`() {
        autoShow.setWatching(true)
        autoShow.sessionStarted(2)
        focus()
        leave()
        assertThat(effects).isEmpty()
    }

    @Test
    fun `a session long after the request counts as opened from the tile`() {
        autoShow.setWatching(true)
        focus()
        scheduler.advance(MATCH_MS + 1)
        autoShow.sessionStarted(2)
        effects.clear()
        leave()
        assertThat(effects).isEmpty()
    }

    @Test
    fun `a session marked as requested is auto-opened even when it comes late`() {
        autoShow.setWatching(true)
        focus()
        scheduler.advance(MATCH_MS * 2)
        autoShow.sessionStarted(2, requested = true)
        effects.clear()
        leave()
        assertThat(effects).containsExactly(CLOSE)
    }

    @Test
    fun `a session marked as not requested is the tile's, even right after a request`() {
        autoShow.setWatching(true)
        focus()
        autoShow.sessionStarted(2, requested = false)
        effects.clear()
        leave()
        assertThat(effects).isEmpty()
    }

    @Test
    fun `a requested mark needs version 2 and a focused field`() {
        autoShow.setWatching(true)
        focus()
        autoShow.sessionStarted(1, requested = true)
        effects.clear()
        leave()
        assertThat(effects).isEmpty()

        autoShow.sessionEnded()
        autoShow.sessionStarted(2, requested = true) // no field focused
        focus(FIELD_B)
        leave()
        assertThat(effects).isEmpty()
    }

    @Test
    fun `a version 1 session never closes itself`() {
        autoSession(version = 1)
        leave()
        assertThat(effects).isEmpty()
    }

    @Test
    fun `hidden by the user with the field still focused, it doesn't ask again`() {
        autoSession()
        autoShow.sessionEnded()
        autoShow.editorStarted(FIELD_A)
        scheduler.advance(HOP_MS)
        assertThat(effects).isEmpty()
        // A different field asks again.
        focus(FIELD_B)
        assertThat(effects).containsExactly(REQUEST)
    }

    @Test
    fun `hidden by the user, leaving fields and coming back asks again`() {
        autoSession()
        autoShow.sessionEnded()
        leave()
        assertThat(effects).isEmpty()
        focus(FIELD_A)
        assertThat(effects).containsExactly(REQUEST)
    }

    @Test
    fun `a field focused during a tile session doesn't ask once it ends`() {
        autoShow.setWatching(true)
        autoShow.sessionStarted(2)
        focus()
        autoShow.sessionEnded()
        scheduler.advance(HOP_MS)
        assertThat(effects).isEmpty()
    }

    @Test
    fun `Command Panel ignoring the request isn't asked again for the same field`() {
        autoShow.setWatching(true)
        focus()
        scheduler.advance(MATCH_MS * 2)
        autoShow.editorStarted(FIELD_A)
        scheduler.advance(DEBOUNCE_MS)
        assertThat(effects).containsExactly(REQUEST)
    }

    @Test
    fun `after closing as done, the next field asks again`() {
        autoSession()
        leave()
        assertThat(effects).containsExactly(CLOSE)
        focus(FIELD_B)
        assertThat(effects).containsExactly(CLOSE, REQUEST).inOrder()
    }

    private companion object {
        const val REQUEST = "request"
        const val CLOSE = "close"
        val FIELD_A = EditorFocus("com.example.game", 1, "name")
        val FIELD_B = EditorFocus("com.example.game", 2, "chat")
    }
}
