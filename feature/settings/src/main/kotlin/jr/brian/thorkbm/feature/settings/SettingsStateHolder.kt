package jr.brian.thorkbm.feature.settings

import jr.brian.thorkbm.core.data.SettingsRepository
import jr.brian.thorkbm.core.injection.InputInjector
import jr.brian.thorkbm.core.injection.PanelPowerController
import jr.brian.thorkbm.core.injection.accessibility.AccessibilityBridge
import jr.brian.thorkbm.core.model.HardwareKeyAction
import jr.brian.thorkbm.core.model.Settings
import jr.brian.thorkbm.core.update.AppUpdater
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Settings logic shared by the panel's in-place settings and the app's settings screen.
 * Owned by a ViewModel, which passes its scope.
 */
class SettingsStateHolder @AssistedInject constructor(
    @Assisted private val scope: CoroutineScope,
    private val repository: SettingsRepository,
    private val bridge: AccessibilityBridge,
    private val power: PanelPowerController,
    private val actions: AppActions,
    private val updater: AppUpdater,
    injector: InputInjector,
) {
    private data class Local(
        val tab: SettingsTab = SettingsTab.LANGUAGES,
        val picker: LanguagePicker? = null,
        val note: SettingsNote? = null,
        val learningKey: HardwareKeyAction? = null,
    )

    private val local = MutableStateFlow(Local())

    val state: StateFlow<SettingsUiState> = combine(repository.settings, local, injector.status, updater.state, power.ownedElsewhere) { settings, ui, status, update, ownedElsewhere ->
        SettingsUiState(
            settings = settings,
            tab = ui.tab,
            picker = ui.picker,
            note = ui.note,
            learningKey = ui.learningKey,
            canBindKey = status.accessibility,
            canPowerOff = status.canPowerOffPanel,
            powerOwnedElsewhere = ownedElsewhere,
            update = update,
        )
    }.stateIn(scope, SharingStarted.Eagerly, SettingsUiState())

    fun onIntent(intent: SettingsIntent) {
        when (intent) {
            is SettingsIntent.SelectTab -> local.update { it.copy(tab = intent.tab, picker = null, note = null) }
            is SettingsIntent.Step -> save { it.stepped(intent.setting, intent.direction) }
            is SettingsIntent.Toggle -> save { it.toggled(intent.setting) }
            SettingsIntent.CycleRestoreCorner -> save { it.copy(restoreButtonCorner = it.restoreButtonCorner.next()) }
            is SettingsIntent.OpenPicker -> local.update { it.copy(picker = intent.picker) }
            SettingsIntent.DismissPicker -> local.update { it.copy(picker = null) }
            is SettingsIntent.ChooseLanguage -> {
                val picker = local.value.picker ?: return
                local.update { it.copy(picker = null) }
                save { settings ->
                    when (picker) {
                        LanguagePicker.KEYBOARD -> intent.language?.let { settings.copy(language = it) } ?: settings
                        LanguagePicker.INTERFACE -> settings.copy(uiLanguage = intent.language)
                    }
                }
            }
            is SettingsIntent.LearnKey -> learnKey(intent.action)
            is SettingsIntent.ClearKey -> save { it.withKey(intent.action, null) }
            SettingsIntent.TurnScreenOff -> scope.launch { power.turnOff() }
            SettingsIntent.OpenSetup -> actions.openSetup()
            SettingsIntent.StopPanel -> actions.stopPanel()
            is SettingsIntent.Update -> updater.perform(intent.action)
        }
    }

    /** A key already bound to another action is refused with a note rather than moved silently. */
    private fun learnKey(action: HardwareKeyAction) {
        if (local.value.learningKey != null) return
        local.update { it.copy(learningKey = action, note = null) }
        bridge.startLearning()
        scope.launch {
            try {
                val code = bridge.learnedKeys.first()
                if (state.value.settings.keyConflict(action, code) != null) {
                    local.update { it.copy(note = SettingsNote.KEY_IN_USE) }
                } else {
                    save { it.withKey(action, code) }
                }
            } finally {
                bridge.stopLearning()
                local.update { it.copy(learningKey = null) }
            }
        }
    }

    /** A failed write keeps the previous value and says so, as the original panel did. */
    private fun save(transform: (Settings) -> Settings) {
        scope.launch {
            val result = repository.update(transform)
            local.update { it.copy(note = if (result.isSuccess) SettingsNote.SAVED else SettingsNote.SAVE_FAILED) }
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(scope: CoroutineScope): SettingsStateHolder
    }
}
