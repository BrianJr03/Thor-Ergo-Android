package jr.brian.thorkbm.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import jr.brian.thorkbm.core.designsystem.R
import jr.brian.thorkbm.core.designsystem.component.ErgoButton
import jr.brian.thorkbm.core.designsystem.component.ErgoTabs
import jr.brian.thorkbm.core.designsystem.component.KeyTone
import jr.brian.thorkbm.core.designsystem.component.StepperRow
import jr.brian.thorkbm.core.designsystem.component.ValueRow
import jr.brian.thorkbm.core.designsystem.theme.ErgoTheme
import jr.brian.thorkbm.core.model.HardwareKeyAction
import jr.brian.thorkbm.core.model.Language
import jr.brian.thorkbm.core.model.NumericSetting
import jr.brian.thorkbm.core.model.Settings
import jr.brian.thorkbm.core.model.ToggleSetting
import jr.brian.thorkbm.core.update.CheckStatus
import jr.brian.thorkbm.core.update.UpdateAction

/**
 * The settings tabs. Hosts add their own actions in [footer]: the panel offers
 * "Back to keyboard" and "Release all inputs".
 */
@Composable
fun SettingsContent(
    state: SettingsUiState,
    onIntent: (SettingsIntent) -> Unit,
    modifier: Modifier = Modifier,
    footer: @Composable ColumnScope.() -> Unit = {},
) {
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.titleLarge, color = ErgoTheme.colors.text)
        ErgoTabs(SettingsTab.entries, state.tab, { it.label() }, { onIntent(SettingsIntent.SelectTab(it)) })
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val picker = state.picker
            if (picker != null) {
                LanguagePickerList(picker, state.settings, onIntent)
            } else {
                when (state.tab) {
                    SettingsTab.LANGUAGES -> LanguagesTab(state.settings, onIntent)
                    SettingsTab.KEYBOARD -> KeyboardTab(state.settings, onIntent)
                    SettingsTab.MOUSE -> MouseTab(state, onIntent)
                    SettingsTab.SCREEN -> ScreenTab(state, onIntent)
                    SettingsTab.SETUP -> SetupTab(onIntent)
                    SettingsTab.ABOUT -> AboutTab(state, onIntent)
                }
            }
            state.note?.takeIf { it != SettingsNote.KEY_IN_USE }?.let { Hint(stringResource(it.message())) }
        }
        footer()
    }
}

@Composable
private fun LanguagesTab(settings: Settings, onIntent: (SettingsIntent) -> Unit) {
    ValueRow(stringResource(R.string.setting_keyboard_language), settings.language.displayName, { onIntent(SettingsIntent.OpenPicker(LanguagePicker.KEYBOARD)) })
    ValueRow(
        stringResource(R.string.setting_ui_language),
        settings.uiLanguage?.displayName ?: stringResource(R.string.follow_keyboard),
        { onIntent(SettingsIntent.OpenPicker(LanguagePicker.INTERFACE)) },
    )
    Hint(stringResource(R.string.languages_hint_immediate))
    Hint(stringResource(R.string.languages_hint_menus))
    Hint(stringResource(R.string.languages_hint_app_only))
    when {
        settings.language.usesPhysicalKeys -> Hint(stringResource(R.string.languages_hint_us))
        settings.language.usesPinyin -> {
            Hint(stringResource(R.string.languages_hint_pinyin))
            Hint(stringResource(R.string.languages_hint_no_learning))
        }
    }
}

@Composable
private fun LanguagePickerList(picker: LanguagePicker, settings: Settings, onIntent: (SettingsIntent) -> Unit) {
    val selected = if (picker == LanguagePicker.KEYBOARD) settings.language else settings.uiLanguage
    val choices: List<Language?> = (if (picker == LanguagePicker.INTERFACE) listOf(null) else emptyList<Language?>()) + Language.entries
    for (language in choices) {
        ErgoButton(
            text = language?.displayName ?: stringResource(R.string.follow_keyboard),
            onClick = { onIntent(SettingsIntent.ChooseLanguage(language)) },
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
            tone = if (language == selected) KeyTone.ACCENT else KeyTone.NORMAL,
        )
    }
}

@Composable
private fun KeyboardTab(settings: Settings, onIntent: (SettingsIntent) -> Unit) {
    Stepper(NumericSetting.LONG_PRESS_MS, settings, onIntent)
    Toggle(ToggleSetting.REPEAT_ENABLED, settings, onIntent)
    Stepper(NumericSetting.REPEAT_DELAY_MS, settings, onIntent)
    Stepper(NumericSetting.REPEAT_INTERVAL_MS, settings, onIntent)
    Stepper(NumericSetting.CAPS_WINDOW_MS, settings, onIntent)
    Toggle(ToggleSetting.HAPTICS, settings, onIntent)
    Toggle(ToggleSetting.SWIPE_TYPING, settings, onIntent)
    Toggle(ToggleSetting.SHOW_RESTORE_BUTTON, settings, onIntent)
    if (settings.showRestoreButton) {
        ValueRow(stringResource(R.string.setting_restore_button_corner), settings.restoreButtonCorner.label(), { onIntent(SettingsIntent.CycleRestoreCorner) })
    } else {
        Hint(stringResource(R.string.restore_button_hint))
    }
    Hint(stringResource(R.string.keyboard_hint_accents))
    Hint(stringResource(R.string.keyboard_hint_shift))
    Hint(stringResource(R.string.keyboard_hint_arrows))
    Hint(stringResource(R.string.keyboard_hint_swipe))
}

@Composable
private fun MouseTab(state: SettingsUiState, onIntent: (SettingsIntent) -> Unit) {
    val settings = state.settings
    Stepper(NumericSetting.SENSITIVITY, settings, onIntent)
    Stepper(NumericSetting.SCROLL_SPEED, settings, onIntent)
    Stepper(NumericSetting.SCROLL_SCALE, settings, onIntent)
    Toggle(ToggleSetting.TAP_TO_CLICK, settings, onIntent)
    Toggle(ToggleSetting.GLIDE, settings, onIntent)
    Stepper(NumericSetting.FRICTION, settings, onIntent)
    Toggle(ToggleSetting.POINTER_AS_TOUCH, settings, onIntent)
    Toggle(ToggleSetting.AUTO_HIDE_POINTER, settings, onIntent)
    KeyBindingRow(stringResource(R.string.setting_left_click_key), HardwareKeyAction.LEFT_CLICK, state, onIntent)
    KeyBindingRow(stringResource(R.string.setting_right_click_key), HardwareKeyAction.RIGHT_CLICK, state, onIntent)
    KeyInUseNote(state)
    Hint(stringResource(R.string.mouse_hint_click_keys))
    Hint(stringResource(R.string.key_hint_system_buttons))
    if (!state.canBindKey) Hint(stringResource(R.string.screen_hint_accessibility))
}

@Composable
private fun ScreenTab(state: SettingsUiState, onIntent: (SettingsIntent) -> Unit) {
    val settings = state.settings
    if (state.powerOwnedElsewhere) {
        Hint(stringResource(R.string.screen_hint_command_panel))
    } else {
        ErgoButton(stringResource(R.string.screen_turn_off), { onIntent(SettingsIntent.TurnScreenOff) }, Modifier.fillMaxWidth(), tone = KeyTone.ACCENT)
    }
    Toggle(ToggleSetting.OLED_BLACK, settings, onIntent)
    ValueRow(
        ToggleSetting.SCREEN_TOGGLE.label(),
        onOff(settings.screenToggleEnabled),
        { onIntent(SettingsIntent.Toggle(ToggleSetting.SCREEN_TOGGLE)) },
        enabled = state.canBindKey,
    )
    KeyBindingRow(stringResource(R.string.setting_screen_key), HardwareKeyAction.SCREEN_TOGGLE, state, onIntent)
    KeyInUseNote(state)
    Hint(stringResource(R.string.screen_hint_keeps_running))
    Hint(stringResource(R.string.screen_hint_wake))
    if (!state.canPowerOff) Hint(stringResource(R.string.screen_hint_shizuku))
    if (!state.canBindKey) Hint(stringResource(R.string.screen_hint_accessibility))
}

/** Shows the key bound to [action]: tap to learn one, tap again to clear it. */
@Composable
private fun KeyBindingRow(label: String, action: HardwareKeyAction, state: SettingsUiState, onIntent: (SettingsIntent) -> Unit) {
    val learning = state.learningKey == action
    val key = state.settings.keyCode(action)
    ValueRow(
        label,
        when {
            learning -> stringResource(R.string.screen_key_learn)
            key != null -> keyName(key)
            else -> stringResource(R.string.screen_key_none)
        },
        { onIntent(if (key != null && !learning) SettingsIntent.ClearKey(action) else SettingsIntent.LearnKey(action)) },
        enabled = state.canBindKey,
        tone = if (learning) KeyTone.ACCENT else KeyTone.NORMAL,
    )
}

/** Shown under the key rows, where the user just tried to bind, rather than at the bottom of the list. */
@Composable
private fun KeyInUseNote(state: SettingsUiState) {
    if (state.note == SettingsNote.KEY_IN_USE) Hint(stringResource(SettingsNote.KEY_IN_USE.message()))
}

@Composable
private fun SetupTab(onIntent: (SettingsIntent) -> Unit) {
    ErgoButton(stringResource(R.string.open_setup), { onIntent(SettingsIntent.OpenSetup) }, Modifier.fillMaxWidth(), tone = KeyTone.ACCENT)
    Hint(stringResource(R.string.setup_tab_hint))
    ErgoButton(stringResource(R.string.stop_panel), { onIntent(SettingsIntent.StopPanel) }, Modifier.fillMaxWidth().padding(top = 12.dp))
    Hint(stringResource(R.string.stop_panel_hint))
}

@Composable
private fun AboutTab(state: SettingsUiState, onIntent: (SettingsIntent) -> Unit) {
    UpdatesSection(state, onIntent)
    for (line in listOf(
        R.string.about_design, R.string.about_base, R.string.about_input,
        R.string.about_pinyin, R.string.about_swipe, R.string.about_android, R.string.about_independent,
    )) {
        Text(stringResource(line), style = MaterialTheme.typography.bodyLarge, color = ErgoTheme.colors.text, modifier = Modifier.padding(vertical = 6.dp))
    }
}

/** Installed version, the update check and its result, and the start-up check toggle. */
@Composable
private fun UpdatesSection(state: SettingsUiState, onIntent: (SettingsIntent) -> Unit) {
    val update = state.update
    val release = update.release
    Text(
        stringResource(R.string.about_version, update.installedVersion),
        style = MaterialTheme.typography.titleMedium,
        color = ErgoTheme.colors.text,
        modifier = Modifier.padding(vertical = 6.dp),
    )
    val available = update.check == CheckStatus.AVAILABLE && release != null
    ErgoButton(
        text = stringResource(
            when {
                update.check == CheckStatus.CHECKING -> R.string.update_checking
                available -> R.string.update_view
                else -> R.string.update_check
            },
        ),
        onClick = { onIntent(SettingsIntent.Update(if (available) UpdateAction.SHOW else UpdateAction.CHECK)) },
        modifier = Modifier.fillMaxWidth(),
        tone = KeyTone.ACCENT,
        enabled = update.check != CheckStatus.CHECKING,
    )
    when (update.check) {
        CheckStatus.UP_TO_DATE -> Hint(stringResource(R.string.update_up_to_date))
        CheckStatus.AVAILABLE -> release?.let { Hint(stringResource(R.string.update_available_hint, it.version)) }
        CheckStatus.FAILED -> Hint(stringResource(R.string.update_check_failed))
        CheckStatus.IDLE, CheckStatus.CHECKING -> Unit
    }
    Toggle(ToggleSetting.AUTO_CHECK_UPDATES, state.settings, onIntent)
    Hint(stringResource(R.string.update_auto_hint))
}

@Composable
private fun Stepper(setting: NumericSetting, settings: Settings, onIntent: (SettingsIntent) -> Unit) {
    val value = settings[setting]
    StepperRow(
        label = setting.label(),
        value = formatSetting(setting, value, currentLocale()),
        canDecrease = value > setting.min,
        canIncrease = value < setting.max,
        onDecrease = { onIntent(SettingsIntent.Step(setting, -1)) },
        onIncrease = { onIntent(SettingsIntent.Step(setting, 1)) },
    )
}

@Composable
private fun Toggle(setting: ToggleSetting, settings: Settings, onIntent: (SettingsIntent) -> Unit) {
    ValueRow(setting.label(), onOff(settings[setting]), { onIntent(SettingsIntent.Toggle(setting)) })
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = ErgoTheme.colors.textMuted, modifier = Modifier.padding(vertical = 2.dp))
}
