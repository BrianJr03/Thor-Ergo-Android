package jr.brian.thorkbm.feature.panel

import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import jr.brian.thorkbm.core.injection.PanelPower
import jr.brian.thorkbm.core.injection.accessibility.AccessibilityBridge
import jr.brian.thorkbm.core.keyboard.layout.LayoutEngine
import jr.brian.thorkbm.core.keyboard.output.OutputRouter
import jr.brian.thorkbm.core.model.HardwareKeyAction
import jr.brian.thorkbm.core.model.Language
import jr.brian.thorkbm.core.model.PanelView
import jr.brian.thorkbm.core.model.Settings
import jr.brian.thorkbm.core.pinyin.PinyinComposer
import jr.brian.thorkbm.core.pinyin.PinyinDictionary
import jr.brian.thorkbm.core.swipe.SwipeDecoder
import jr.brian.thorkbm.core.swipe.SwipeLexicon
import jr.brian.thorkbm.core.testing.FakeAppUpdater
import jr.brian.thorkbm.core.testing.FakeDisplayRepository
import jr.brian.thorkbm.core.testing.FakeInputInjector
import jr.brian.thorkbm.core.testing.FakePanelPowerController
import jr.brian.thorkbm.core.testing.FakePointerModeConfig
import jr.brian.thorkbm.core.testing.FakeSettingsRepository
import jr.brian.thorkbm.core.testing.MainDispatcherRule
import jr.brian.thorkbm.feature.panel.di.MonotonicClock
import jr.brian.thorkbm.feature.panel.input.CursorController
import jr.brian.thorkbm.feature.panel.plugin.PluginMode
import jr.brian.thorkbm.feature.settings.AppActions
import jr.brian.thorkbm.feature.settings.SettingsIntent
import jr.brian.thorkbm.feature.settings.SettingsStateHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

private object NoAppActions : AppActions {
    override fun openSetup() = Unit

    override fun stopPanel() = Unit
}

private class FakePluginMode : PluginMode {
    override val active = MutableStateFlow(false)
    var closedByUser = 0

    override fun closeByUser() {
        closedByUser++
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PanelViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val repository = FakeSettingsRepository(Settings(language = Language.PT_PT, haptics = false))
    private val injector = FakeInputInjector()
    private val power = FakePanelPowerController()
    private val bridge = AccessibilityBridge()
    private val cursor = CursorController()
    private val pointerMode = FakePointerModeConfig()
    private val plugin = FakePluginMode()
    private var nextPointer = 0L

    private fun TestScope.viewModel() = PanelViewModel(
        repository = repository,
        injector = injector,
        pointerMode = pointerMode,
        power = power,
        bridge = bridge,
        cursor = cursor,
        clock = MonotonicClock { currentTime },
        dictionary = PinyinDictionary(emptyMap(), emptyMap()),
        swipeDecoder = SwipeDecoder(SwipeLexicon(listOf("hello" to 10L, "help" to 5L))),
        plugin = plugin,
        displays = FakeDisplayRepository(),
        router = OutputRouter(PinyinComposer(PinyinDictionary(emptyMap(), emptyMap()))),
        settingsFactory = object : SettingsStateHolder.Factory {
            override fun create(scope: CoroutineScope) = SettingsStateHolder(scope, repository, bridge, power, NoAppActions, FakeAppUpdater(), injector)
        },
        background = main.dispatcher,
    ).also {
        runCurrent()
        // Loading the stored layout resets input once; tests start after that.
        injector.calls.clear()
    }

    private fun PanelViewModel.tapKey(id: String) {
        val key = state.value.keyboard.activeKeys.first { it.id == id }
        val pointer = nextPointer++
        onIntent(PanelIntent.Touch(PanelTouch.Down(pointer, key.rect.centerX, key.rect.centerY, 0)))
        onIntent(PanelIntent.Touch(PanelTouch.Up(pointer, 10)))
    }

    private val pad = LayoutEngine.PAD_COMBINED

    @Test
    fun `typing a portuguese letter commits it as text`() = runTest(main.dispatcher) {
        val vm = viewModel()
        vm.tapKey("char:ç")
        runCurrent()
        assertThat(injector.calls).containsExactly("text:ç")
    }

    @Test
    fun `a swipe across the letters types the decoded word`() = runTest(main.dispatcher) {
        repository.update { it.copy(language = Language.EN_US, swipeTyping = true) }
        val vm = viewModel()
        val keys = vm.state.value.keyboard.layout
        val path = "helo".map { keys.find("char:$it")!!.rect }
        vm.onIntent(PanelIntent.Touch(PanelTouch.Down(1, path[0].centerX, path[0].centerY, 0)))
        path.drop(1).forEachIndexed { i, r -> vm.onIntent(PanelIntent.Touch(PanelTouch.Move(1, r.centerX, r.centerY, 20L * (i + 1)))) }
        vm.onIntent(PanelIntent.Touch(PanelTouch.Up(1, 100)))
        runCurrent()
        assertThat(injector.calls).containsExactly("H", "E", "L", "L", "O").inOrder()
        assertThat(vm.state.value.keyboard.stripCandidateAt(0)).isEqualTo("hello")
    }

    @Test
    fun `dragging on the pad moves the cursor and the pointer`() = runTest(main.dispatcher) {
        val vm = viewModel()
        val start = cursor.cursor.value
        vm.onIntent(PanelIntent.Touch(PanelTouch.Down(1, pad.x + 50, pad.y + 50, 0)))
        vm.onIntent(PanelIntent.Touch(PanelTouch.Move(1, pad.x + 150, pad.y + 50, 40)))
        runCurrent()
        assertThat(cursor.cursor.value.x).isGreaterThan(start.x)
        assertThat(injector.calls.single()).startsWith("move:")
    }

    @Test
    fun `tapping the pad clicks`() = runTest(main.dispatcher) {
        val vm = viewModel()
        vm.onIntent(PanelIntent.Touch(PanelTouch.Down(1, pad.centerX, pad.centerY, 0)))
        vm.onIntent(PanelIntent.Touch(PanelTouch.Up(1, 80)))
        advanceTimeBy(50)
        assertThat(injector.calls).containsExactly("left:down", "left:up").inOrder()
    }

    @Test
    fun `holding the header button drags instead of clicking`() = runTest(main.dispatcher) {
        val vm = viewModel()
        val left = vm.state.value.keyboard.activeKeys.first { it.id == "mouse:left" }
        vm.onIntent(PanelIntent.Touch(PanelTouch.Down(1, left.rect.centerX, left.rect.centerY, 0)))
        vm.onIntent(PanelIntent.Touch(PanelTouch.Down(2, pad.centerX, pad.centerY, 0)))
        vm.onIntent(PanelIntent.Touch(PanelTouch.Up(2, 80)))
        vm.onIntent(PanelIntent.Touch(PanelTouch.Up(1, 100)))
        advanceTimeBy(50)
        assertThat(injector.calls).containsExactly("left:down", "left:up").inOrder()
    }

    @Test
    fun `hide collapses the panel and releases input`() = runTest(main.dispatcher) {
        val vm = viewModel()
        vm.tapKey("header:hide")
        runCurrent()
        assertThat(vm.state.value.collapsed).isTrue()
        assertThat(injector.calls).contains("releaseAll")
        vm.onIntent(PanelIntent.Expand)
        assertThat(vm.state.value.collapsed).isFalse()
    }

    @Test
    fun `shown by Command Panel, hide ends the session instead of collapsing`() = runTest(main.dispatcher) {
        plugin.active.value = true
        val vm = viewModel()
        assertThat(vm.state.value.pluginMode).isTrue()
        vm.tapKey("header:hide")
        runCurrent()
        assertThat(plugin.closedByUser).isEqualTo(1)
        assertThat(vm.state.value.collapsed).isFalse()
    }

    @Test
    fun `shown by Command Panel, the lower screen can't be turned off`() = runTest(main.dispatcher) {
        repository.update { it.copy(screenToggleEnabled = true, screenToggleKeyCode = 131) }
        power.setOwnedElsewhere(true)
        val vm = viewModel()
        vm.onIntent(PanelIntent.TurnScreenOff)
        vm.onIntent(PanelIntent.Settings(SettingsIntent.TurnScreenOff))
        bridge.onHardwareKey(131)
        runCurrent()
        assertThat(vm.state.value.power).isEqualTo(PanelPower.ON)
        assertThat(vm.state.value.settings.powerOwnedElsewhere).isTrue()
    }

    @Test
    fun `a touch on the dark panel only wakes it`() = runTest(main.dispatcher) {
        val vm = viewModel()
        vm.onIntent(PanelIntent.TurnScreenOff)
        runCurrent()
        assertThat(vm.state.value.power).isEqualTo(PanelPower.OFF)
        injector.calls.clear()
        vm.tapKey("char:a")
        runCurrent()
        assertThat(vm.state.value.power).isEqualTo(PanelPower.ON)
        assertThat(injector.calls.filter { it.startsWith("text:") }).isEmpty()
    }

    @Test
    fun `the bound hardware key toggles the lower screen when enabled`() = runTest(main.dispatcher) {
        repository.update { it.copy(screenToggleEnabled = true, screenToggleKeyCode = 131) }
        viewModel()
        assertThat(bridge.bindings).containsExactly(131, HardwareKeyAction.SCREEN_TOGGLE)
        bridge.onHardwareKey(131)
        runCurrent()
        assertThat(power.power.value).isEqualTo(PanelPower.OFF)
    }

    @Test
    fun `click keys press and release their button at the pointer`() = runTest(main.dispatcher) {
        repository.update { it.copy(leftClickKeyCode = 102, rightClickKeyCode = 103) }
        viewModel()
        assertThat(bridge.onHardwareKey(102, down = true)).isTrue()
        assertThat(bridge.onHardwareKey(102, down = true, repeat = true)).isTrue()
        assertThat(bridge.onHardwareKey(102, down = false)).isTrue()
        bridge.onHardwareKey(103, down = true)
        bridge.onHardwareKey(103, down = false)
        runCurrent()
        assertThat(injector.calls).containsExactly("left:down", "left:up", "right:down", "right:up").inOrder()
    }

    @Test
    fun `holding a click key while moving on the pad drags`() = runTest(main.dispatcher) {
        repository.update { it.copy(leftClickKeyCode = 102, glide = false) }
        val vm = viewModel()
        bridge.onHardwareKey(102, down = true)
        runCurrent()
        vm.onIntent(PanelIntent.Touch(PanelTouch.Down(1, pad.x + 50, pad.y + 50, 0)))
        vm.onIntent(PanelIntent.Touch(PanelTouch.Move(1, pad.x + 150, pad.y + 50, 40)))
        vm.onIntent(PanelIntent.Touch(PanelTouch.Up(1, 80)))
        bridge.onHardwareKey(102, down = false)
        advanceTimeBy(50)
        assertThat(injector.calls.first()).isEqualTo("left:down")
        assertThat(injector.calls.last()).isEqualTo("left:up")
        assertThat(injector.calls.count { it.startsWith("left:") }).isEqualTo(2)
        assertThat(injector.calls.any { it.startsWith("move:") }).isTrue()
    }

    @Test
    fun `a held click key is released when the lower screen turns off`() = runTest(main.dispatcher) {
        repository.update { it.copy(leftClickKeyCode = 102) }
        val vm = viewModel()
        bridge.onHardwareKey(102, down = true)
        runCurrent()
        vm.onIntent(PanelIntent.TurnScreenOff)
        runCurrent()
        assertThat(injector.calls).containsAtLeast("left:down", "left:up").inOrder()
        injector.calls.clear()
        assertThat(bridge.onHardwareKey(102, down = false)).isTrue()
        assertThat(bridge.onHardwareKey(102, down = true)).isFalse()
        runCurrent()
        assertThat(injector.calls.filter { it.startsWith("left:") }).isEmpty()
    }

    @Test
    fun `click keys reach apps while the pointer is hidden`() = runTest(main.dispatcher) {
        repository.update { it.copy(leftClickKeyCode = 102) }
        val vm = viewModel()
        vm.onIntent(PanelIntent.SelectView(PanelView.KEYBOARD))
        runCurrent()
        assertThat(bridge.onHardwareKey(102, down = true)).isFalse()
        assertThat(bridge.onHardwareKey(102, down = false)).isFalse()
        runCurrent()
        assertThat(injector.calls.filter { it.startsWith("left:") }).isEmpty()
    }

    @Test
    fun `click keys and the header button share one press`() = runTest(main.dispatcher) {
        repository.update { it.copy(leftClickKeyCode = 102) }
        val vm = viewModel()
        val left = vm.state.value.keyboard.activeKeys.first { it.id == "mouse:left" }
        vm.onIntent(PanelIntent.Touch(PanelTouch.Down(1, left.rect.centerX, left.rect.centerY, 0)))
        bridge.onHardwareKey(102, down = true)
        bridge.onHardwareKey(102, down = false)
        runCurrent()
        assertThat(injector.calls).containsExactly("left:down")
        vm.onIntent(PanelIntent.Touch(PanelTouch.Up(1, 100)))
        runCurrent()
        assertThat(injector.calls).containsExactly("left:down", "left:up").inOrder()
    }

    @Test
    fun `the panel unbinds its keys when it goes away`() = runTest(main.dispatcher) {
        repository.update { it.copy(leftClickKeyCode = 102) }
        val vm = viewModel()
        assertThat(bridge.clicksActive).isTrue()
        ViewModelStore().apply { put("panel", vm) }.clear()
        assertThat(bridge.bindings).isEmpty()
        assertThat(bridge.clicksActive).isFalse()
    }

    @Test
    fun `choosing a view persists it`() = runTest(main.dispatcher) {
        val vm = viewModel()
        vm.onIntent(PanelIntent.SelectView(PanelView.PAD))
        runCurrent()
        assertThat(repository.current.view).isEqualTo(PanelView.PAD)
        assertThat(vm.state.value.keyboard.layout.pad).isEqualTo(LayoutEngine.PAD_FULL)
    }

    @Test
    fun `the pointer fades after three idle seconds when auto-hide is on`() = runTest(main.dispatcher) {
        repository.update { it.copy(autoHidePointer = true) }
        val vm = viewModel()
        vm.onIntent(PanelIntent.Touch(PanelTouch.Down(1, pad.x + 50, pad.y + 50, 0)))
        vm.onIntent(PanelIntent.Touch(PanelTouch.Move(1, pad.x + 150, pad.y + 50, 40)))
        advanceTimeBy(PanelViewModel.POINTER_IDLE_MS - 100)
        assertThat(cursor.cursor.value.idle).isFalse()
        advanceTimeBy(200)
        assertThat(cursor.cursor.value.idle).isTrue()
        vm.onIntent(PanelIntent.Touch(PanelTouch.Move(1, pad.x + 250, pad.y + 50, 4000)))
        assertThat(cursor.cursor.value.idle).isFalse()
    }

    @Test
    fun `the pointer never fades with auto-hide off`() = runTest(main.dispatcher) {
        val vm = viewModel()
        vm.onIntent(PanelIntent.Touch(PanelTouch.Down(1, pad.x + 50, pad.y + 50, 0)))
        vm.onIntent(PanelIntent.Touch(PanelTouch.Move(1, pad.x + 150, pad.y + 50, 40)))
        advanceTimeBy(10_000)
        assertThat(cursor.cursor.value.idle).isFalse()
    }

    @Test
    fun `the panel waits for stored settings before drawing`() = runTest(main.dispatcher) {
        val vm = viewModel()
        runCurrent()
        assertThat(vm.state.value.settingsLoaded).isTrue()
        assertThat(vm.state.value.keyboard.settings.language).isEqualTo(Language.PT_PT)
    }

    @Test
    fun `touch mode follows the setting`() = runTest(main.dispatcher) {
        viewModel()
        repository.update { it.copy(pointerAsTouch = true) }
        runCurrent()
        assertThat(pointerMode.pointerAsTouch).isTrue()
    }
}
