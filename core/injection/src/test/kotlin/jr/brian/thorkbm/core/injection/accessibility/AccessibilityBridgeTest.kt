package jr.brian.thorkbm.core.injection.accessibility

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import jr.brian.thorkbm.core.model.HardwareKeyAction
import jr.brian.thorkbm.core.model.MouseButton
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AccessibilityBridgeTest {
    private val bridge = AccessibilityBridge().apply {
        bindings = mapOf(
            131 to HardwareKeyAction.SCREEN_TOGGLE,
            102 to HardwareKeyAction.LEFT_CLICK,
            103 to HardwareKeyAction.RIGHT_CLICK,
        )
        clicksActive = true
    }

    @Test
    fun `click keys report both down and up`() = runTest {
        bridge.clickKeys.test {
            assertThat(bridge.onHardwareKey(102, down = true)).isTrue()
            assertThat(awaitItem()).isEqualTo(ClickKey(MouseButton.LEFT, down = true))
            assertThat(bridge.onHardwareKey(102, down = false)).isTrue()
            assertThat(awaitItem()).isEqualTo(ClickKey(MouseButton.LEFT, down = false))
            bridge.onHardwareKey(103, down = true)
            assertThat(awaitItem()).isEqualTo(ClickKey(MouseButton.RIGHT, down = true))
        }
    }

    @Test
    fun `repeats are swallowed without acting`() = runTest {
        bridge.clickKeys.test {
            bridge.onHardwareKey(102, down = true)
            awaitItem()
            assertThat(bridge.onHardwareKey(102, down = true, repeat = true)).isTrue()
            assertThat(bridge.onHardwareKey(131, down = true, repeat = true)).isTrue()
            expectNoEvents()
        }
    }

    @Test
    fun `the screen key acts on its first press only`() = runTest {
        bridge.toggleKeys.test {
            assertThat(bridge.onHardwareKey(131, down = true)).isTrue()
            awaitItem()
            assertThat(bridge.onHardwareKey(131, down = false)).isTrue()
            expectNoEvents()
        }
    }

    @Test
    fun `unbound keys pass through`() {
        assertThat(bridge.onHardwareKey(104, down = true)).isFalse()
        assertThat(bridge.onHardwareKey(104, down = true, repeat = true)).isFalse()
        assertThat(bridge.onHardwareKey(104, down = false)).isFalse()
    }

    @Test
    fun `inactive click keys pass through`() {
        bridge.clicksActive = false
        assertThat(bridge.onHardwareKey(102, down = true)).isFalse()
        assertThat(bridge.onHardwareKey(102, down = false)).isFalse()
    }

    @Test
    fun `a held click key still releases after it is rebound`() = runTest {
        bridge.clickKeys.test {
            bridge.onHardwareKey(102, down = true)
            awaitItem()
            bridge.bindings = emptyMap()
            bridge.clicksActive = false
            assertThat(bridge.onHardwareKey(102, down = false)).isTrue()
            assertThat(awaitItem()).isEqualTo(ClickKey(MouseButton.LEFT, down = false))
        }
    }

    @Test
    fun `learning captures the next press and its release instead of acting`() = runTest {
        bridge.clickKeys.test {
            bridge.startLearning()
            assertThat(bridge.onHardwareKey(102, down = true)).isTrue()
            expectNoEvents()
            assertThat(bridge.onHardwareKey(102, down = false)).isTrue()
            expectNoEvents()
        }
    }

    @Test
    fun `the learned key is reported`() = runTest {
        bridge.learnedKeys.test {
            bridge.startLearning()
            bridge.onHardwareKey(200, down = true)
            assertThat(awaitItem()).isEqualTo(200)
            assertThat(bridge.onHardwareKey(200, down = false)).isTrue()
            assertThat(bridge.onHardwareKey(200, down = true)).isFalse()
        }
    }
}
