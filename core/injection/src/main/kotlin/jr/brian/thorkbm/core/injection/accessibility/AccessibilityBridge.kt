package jr.brian.thorkbm.core.injection.accessibility

import jr.brian.thorkbm.core.model.HardwareKeyAction
import jr.brian.thorkbm.core.model.MouseButton
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** What the Accessibility backend can do while the user has the service enabled. */
interface AccessibilityActions {
    /** Commits text through the accessibility input method into the focused editor. */
    fun commitText(text: String): Boolean

    fun sendKey(keyCode: Int, metaState: Int, down: Boolean): Boolean

    /** Dispatches a short tap gesture at (x, y) on [displayId]. */
    fun tap(displayId: Int, x: Float, y: Float, longPress: Boolean = false): Boolean
}

/** A bound click key went down or up; the panel presses or releases [button] at its pointer. */
data class ClickKey(val button: MouseButton, val down: Boolean)

/**
 * Connects the system-bound accessibility service to the rest of the app,
 * and decides which hardware keys the service should swallow.
 */
@Singleton
class AccessibilityBridge @Inject constructor() {
    private val _actions = MutableStateFlow<AccessibilityActions?>(null)
    val actions: StateFlow<AccessibilityActions?> = _actions.asStateFlow()

    private val _toggleKeys = MutableSharedFlow<Unit>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val _clickKeys = MutableSharedFlow<ClickKey>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val _learnedKeys = MutableSharedFlow<Int>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Presses of the bound lower-screen toggle key. */
    val toggleKeys: SharedFlow<Unit> = _toggleKeys.asSharedFlow()

    /** Presses and releases of the bound click keys. */
    val clickKeys: SharedFlow<ClickKey> = _clickKeys.asSharedFlow()

    /** The key captured after [startLearning]. */
    val learnedKeys: SharedFlow<Int> = _learnedKeys.asSharedFlow()

    /** Key code to action; set by the panel from settings, empty while it isn't running. */
    @Volatile
    var bindings: Map<Int, HardwareKeyAction> = emptyMap()

    /** Click keys act only while the panel shows its pointer; otherwise they reach apps as usual. */
    @Volatile
    var clicksActive: Boolean = false

    @Volatile
    private var learning: Boolean = false

    /** Click keys that went down here, so their release is swallowed and delivered even after a rebind. */
    private val heldClicks = HashMap<Int, MouseButton>()

    /** The key just learned: its release must not reach apps either. */
    private var learnedKey: Int? = null

    /** Captures the next hardware key press instead of passing it to apps. */
    fun startLearning() {
        learning = true
    }

    fun stopLearning() {
        learning = false
    }

    internal fun attach(actions: AccessibilityActions) {
        _actions.value = actions
    }

    internal fun detach(actions: AccessibilityActions) {
        _actions.compareAndSet(actions, null)
    }

    /**
     * Called on the service's main thread for every hardware key event; returns true to consume it.
     * Only the first down acts: auto-repeats of an owned key are swallowed.
     */
    @Synchronized
    fun onHardwareKey(keyCode: Int, down: Boolean = true, repeat: Boolean = false): Boolean {
        if (!down) return onKeyUp(keyCode)
        if (repeat) return owns(keyCode)
        if (learning) {
            learning = false
            learnedKey = keyCode
            _learnedKeys.tryEmit(keyCode)
            return true
        }
        val action = bindings[keyCode] ?: return false
        val button = action.button
        return when {
            button == null -> _toggleKeys.tryEmit(Unit)
            !clicksActive -> false
            else -> {
                heldClicks[keyCode] = button
                _clickKeys.tryEmit(ClickKey(button, down = true))
            }
        }
    }

    private fun onKeyUp(keyCode: Int): Boolean {
        heldClicks.remove(keyCode)?.let { button -> return _clickKeys.tryEmit(ClickKey(button, down = false)) }
        if (learnedKey == keyCode) {
            learnedKey = null
            return true
        }
        return bindings[keyCode] == HardwareKeyAction.SCREEN_TOGGLE
    }

    /** Whether repeats and other non-press events of this key should be swallowed too. */
    @Synchronized
    internal fun owns(keyCode: Int): Boolean = keyCode in heldClicks || keyCode == learnedKey || bindings[keyCode] == HardwareKeyAction.SCREEN_TOGGLE
}
