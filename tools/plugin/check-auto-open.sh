#!/usr/bin/env bash
# Checks auto-open (contract v2, command-panel #148) on a device, without Command Panel.
#
# Needs a DEBUG build (jr.brian.thorkbm.debug), set up (overlay permission granted) and with the ThorKBM
# accessibility service enabled: it's what notices text fields. PluginDebugReceiver stands in for Command Panel
# (PLUGIN_WATCH) and answers each MSG_REQUEST_SHOW with a version 2 MSG_SHOW, as Command Panel does. Everything is
# read from logcat under ThorKBM-Plugin.
#
#   tools/plugin/check-auto-open.sh [path/to/app-debug.apk]
#   DISPLAY_ID=4 SERIAL=<adb serial> FIELD_ACTION=<intent action> tools/plugin/check-auto-open.sh
#
# FIELD_ACTION opens a screen on display 0 whose text field takes focus by itself (default: Settings search).
#
# Covers: the accessibility service is enabled; a focused field sends MSG_REQUEST_SHOW once; the answered session
# draws the panel on DISPLAY_ID; leaving the field sends MSG_CLOSED(input done, 3) and the panel goes; a field with
# no watch sends nothing. Not covered (needs eyes or a screen with two fields): hopping between fields without a
# flicker, and the setup screen's auto-open line.
set -uo pipefail

PKG=jr.brian.thorkbm.debug
RECEIVER=$PKG/jr.brian.thorkbm.feature.panel.plugin.PluginDebugReceiver
A11Y=$PKG/jr.brian.thorkbm.core.injection.accessibility.ErgoAccessibilityService
DISPLAY_ID=${DISPLAY_ID:-4}
FIELD_ACTION=${FIELD_ACTION:-com.android.settings.action.SETTINGS_SEARCH}
ADB=(adb ${SERIAL:+-s "$SERIAL"})
failures=0

pass() { echo "PASS  $*"; }
fail() { echo "FAIL  $*"; failures=$((failures + 1)); }

fake_cp() { "${ADB[@]}" shell am broadcast -n "$RECEIVER" "$@" >/dev/null; }
plugin_log() { "${ADB[@]}" logcat -d -s ThorKBM-Plugin:I; }
count_log() { plugin_log | grep -c "$1"; }

wait_log() {
    local deadline=$((SECONDS + $2))
    while ((SECONDS < deadline)); do
        plugin_log | grep -q "$1" && return 0
        sleep 0.2
    done
    return 1
}

panel_display() {
    "${ADB[@]}" shell dumpsys window windows | awk '
        /Window\{[^}]* ThorKbmPanel\}:/ { inside = 1; next }
        inside && /Window #/ { exit }
        inside && match($0, /mDisplayId=[0-9]+/) { print substr($0, RSTART + 11, RLENGTH - 11); exit }'
}

# Package of the focused window on display 0, so a key never lands in the wrong app.
focused_package() {
    "${ADB[@]}" shell dumpsys window displays | awk '
        /^  Display: mDisplayId=/ { on0 = ($2 == "mDisplayId=0") }
        on0 && /mCurrentFocus=/ { if (match($0, / [a-zA-Z0-9_.]+\//)) print substr($0, RSTART + 1, RLENGTH - 2); exit }'
}

open_field() {
    "${ADB[@]}" shell am start -W --display 0 -a "$FIELD_ACTION" >/dev/null
    sleep 1
    field_pkg=$(focused_package)
    echo "      text field screen: $field_pkg"
}

# Back out of the field's screen, only if it is still the one in front.
leave_field() {
    local now
    now=$(focused_package)
    if [[ $now != "$field_pkg" ]]; then
        fail "focus moved to '$now' before leaving the field; no key sent"
        return 1
    fi
    "${ADB[@]}" shell input -d 0 keyevent KEYCODE_BACK
    [[ $(focused_package) == "$field_pkg" ]] && "${ADB[@]}" shell input -d 0 keyevent KEYCODE_BACK
    return 0
}

"${ADB[@]}" get-state >/dev/null 2>&1 || { echo "No device"; exit 2; }
if [[ $# -ge 1 ]]; then "${ADB[@]}" install -r "$1" >/dev/null && pass "installed $1" || { fail "install $1"; exit 1; }; fi

echo "== accessibility service"
if "${ADB[@]}" shell settings get secure enabled_accessibility_services | grep -q "$A11Y"; then
    pass "ThorKBM accessibility service enabled"
else
    fail "ThorKBM accessibility service is off; enable it in Settings > Accessibility, then run again"
    exit 1
fi

echo "== not watching: nothing is asked"
"${ADB[@]}" logcat -c
fake_cp -a jr.brian.thorkbm.debug.PLUGIN_WATCH --ez on false
open_field
sleep 1
[[ $(count_log "sent MSG_REQUEST_SHOW") == 0 ]] && pass "no request without MSG_WATCH" || fail "request sent without MSG_WATCH"
leave_field
sleep 1

echo "== watching: focus asks, leaving closes as done"
"${ADB[@]}" logcat -c
fake_cp -a jr.brian.thorkbm.debug.PLUGIN_WATCH --ez on true --ei display "$DISPLAY_ID"
wait_log "Watching for text fields" 2 && pass "watch started" || fail "watch did not start"
open_field
if wait_log "fake CP got MSG_REQUEST_SHOW" 3; then pass "MSG_REQUEST_SHOW sent on focus"; else fail "no MSG_REQUEST_SHOW"; plugin_log | tail -5; fi
wait_log "fake CP got MSG_SHOWN" 3 && pass "auto-opened session drew the panel" || fail "no MSG_SHOWN for the auto-opened session"
shown=$(panel_display)
[[ $shown == "$DISPLAY_ID" ]] && pass "panel on display $DISPLAY_ID" || fail "panel on display '${shown:-none}', expected $DISPLAY_ID"
sleep 1
n=$(count_log "sent MSG_REQUEST_SHOW")
[[ $n == 1 ]] && pass "asked once for one focus" || fail "asked $n times for one focus"
leave_field
if wait_log "fake CP got MSG_CLOSED reason=3" 3; then pass "leaving the field sent MSG_CLOSED(input done)"; else fail "no MSG_CLOSED(input done)"; plugin_log | tail -5; fi
# No real Command Panel answers with MSG_HIDE, so the panel goes after the 1 s fallback.
sleep 2
[[ -z $(panel_display) ]] && pass "panel gone after input done" || fail "panel still up after input done"

fake_cp -a jr.brian.thorkbm.debug.PLUGIN_WATCH --ez on false
echo
((failures == 0)) && echo "All checks passed." || echo "$failures check(s) failed."
exit $((failures > 0))
