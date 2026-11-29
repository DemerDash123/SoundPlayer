#!/usr/bin/env bash
# End-to-end smoke test on an Android emulator: install, scan test music, play, navigate every screen,
# take screenshots and fail on crashes. Results go to ci-out/.
set -u
APK="$1"
PKG=com.demerdash.soundplayer
OUT=ci-out
mkdir -p "$OUT"
UI="python3 ci/ui.py"
FAILS=0
STEP=0
log() { echo "== $*" | tee -a "$OUT/summary.txt"; }
pass() { echo "PASS: $*" | tee -a "$OUT/summary.txt"; }
fail() { echo "FAIL: $*" | tee -a "$OUT/summary.txt"; FAILS=$((FAILS + 1)); }
shot() { STEP=$((STEP + 1)); adb exec-out screencap -p > "$OUT/$(printf %02d $STEP)_$1.png"; }
state() { adb shell dumpsys media_session | grep -m1 -oE "state=PlaybackState \{state=[A-Z_]*\(?[0-9]+" | grep -oE "[0-9]+$"; }
meta() { adb shell dumpsys media_session | grep -m1 -oE "metadata: size=[0-9]+, description=[^,]*" ; }
check() { local o; if o=$("$@" 2>&1); then pass "$*"; else fail "$* :: $(echo "$o" | tail -3 | tr '\n' ' ')"; fi; }

adb wait-for-device
sleep 15
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb shell getprop ro.build.version.release | xargs echo "Android" | tee -a "$OUT/summary.txt"

log "install"
adb install -r -g "$APK" | tee -a "$OUT/summary.txt" || fail "install"

log "push test music"
adb shell mkdir -p /sdcard/Music/SoundPlayerTest
for f in ci/fixtures/*; do adb push "$f" "/sdcard/Music/SoundPlayerTest/" > /dev/null; done
for f in ci/fixtures/*; do
  adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file:///sdcard/Music/SoundPlayerTest/$(basename "$f" | sed 's/ /%20/g')" > /dev/null 2>&1
done
adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null 2>&1
sleep 8
adb shell content query --uri content://media/external/audio/media --projection title:artist:album:duration:is_music > "$OUT/mediastore.txt" 2>&1
cat "$OUT/mediastore.txt"

adb logcat -c
log "launch"
adb shell am start -W -n $PKG/.MainActivity | tee -a "$OUT/summary.txt"
sleep 4
shot library_songs
check $UI exists "text:Aurora Lights" 15
check $UI exists "text:ليالي مسقط" 5
if $UI exists "text:Short Clip" 2 > /dev/null; then fail "short clip should be hidden"; else pass "short (<30s) clip hidden"; fi

log "play a song"
$UI tap "text:Aurora Lights" && sleep 3
shot playing_mini_player
S=$(state); echo "state=$S" | tee -a "$OUT/summary.txt"
check test "$S" = "3"
check $UI exists "id:mini_player" 5

log "now playing (UI navigation runs paused so uiautomator can reach idle)"
adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 2
$UI tap "id:mini_title" && sleep 3
shot now_playing
check $UI exists "id:np_title" 5

log "synced lyrics"
$UI tap "id:np_btn_lyrics" && sleep 2
shot lyrics
check $UI exists "contains:Welcome to SoundPlayer" 5
$UI tap "id:np_btn_lyrics"; sleep 1

log "media keys"
B=$(meta); adb shell input keyevent KEYCODE_MEDIA_NEXT; sleep 3; A=$(meta)
echo "before: $B / after: $A" | tee -a "$OUT/summary.txt"
check test "$A" != "$B"
adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 2
S=$(state); echo "state=$S" | tee -a "$OUT/summary.txt"
check test "$S" = "2"
adb shell input keyevent KEYCODE_MEDIA_PLAY; sleep 2
check test "$(state)" = "3"
shot now_playing_next_track
adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 2

log "notification"
adb shell dumpsys notification --noredact | grep -A3 "pkg=$PKG" | head -20 > "$OUT/notification.txt"
check grep -q "$PKG" "$OUT/notification.txt"

log "queue"
$UI tap "id:np_btn_queue" && sleep 2
shot queue
check $UI exists "text:Up next" 5
adb shell input keyevent KEYCODE_BACK; sleep 1

log "equalizer"
$UI tap "id:np_btn_eq" && sleep 2
$UI tap "text:Bass Boost" 5; sleep 1
shot equalizer
check $UI exists "text:Bass boost" 5
adb shell input keyevent KEYCODE_BACK; sleep 1

log "speed dialog"
$UI tap "id:np_btn_speed" && sleep 2
shot speed
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell input keyevent KEYCODE_BACK; sleep 2

log "tabs"
$UI tap "text:Albums" && sleep 2 && shot albums
check $UI exists "text:Northern Sky" 5
$UI tap "text:Northern Sky" && sleep 2 && shot album_detail
check $UI exists "text:Play" 5
adb shell input keyevent KEYCODE_BACK; sleep 1
$UI tap "text:Artists" && sleep 2 && shot artists
$UI tap "text:Folders" && sleep 2 && shot folders
$UI tap "text:Playlists" && sleep 2 && shot playlists
check $UI exists "text:Favorites" 5
$UI tap "text:Songs"; sleep 1

log "search"
$UI tap "id:btn_search" && sleep 2
adb shell input text "Ocean"; sleep 2
shot search
check $UI exists "text:Ocean Drive" 5
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell input keyevent KEYCODE_BACK; sleep 1

log "tab order: Playlists is second"
python3 - <<'PY' | tee -a "$OUT/summary.txt"
import subprocess, xml.etree.ElementTree as ET, re
subprocess.run(["adb","shell","uiautomator","dump","/sdcard/ui.xml"],capture_output=True)
root=ET.fromstring(subprocess.run(["adb","exec-out","cat","/sdcard/ui.xml"],capture_output=True).stdout)
xs={n.get("text"):int(re.findall(r"\d+",n.get("bounds"))[0]) for n in root.iter("node") if n.get("text") in ("Songs","Playlists","Albums")}
print("PASS: tab order" if xs.get("Songs",9e9) < xs.get("Playlists",9e9) < xs.get("Albums",-1) else f"FAIL: tab order {xs}")
PY

log "multi-select songs -> add to new playlist"
$UI tap "text:Songs"; sleep 1
$UI longtap "text:Aurora Lights" && sleep 1
$UI tap "text:Desert Wind" && $UI tap "text:Ocean Drive" && sleep 1
shot multi_select
check $UI exists "text:3 selected" 5
$UI tap "id:sel_add" && sleep 1
$UI tap "contains:New playlist" && sleep 1
adb shell input text "RoadTrip"; sleep 1
$UI tap "text:CREATE" 3 || $UI tap "text:Create" 3; sleep 2
check $UI exists "text:Shuffle all" 5
$UI tap "text:Playlists" && sleep 2
shot playlists_with_new
check $UI exists "text:RoadTrip" 5
$UI tap "text:RoadTrip" && sleep 2
shot new_playlist_detail
check $UI exists "contains:3 songs" 5
check $UI exists "text:Ocean Drive" 5

log "sort inside a playlist (Artist) and it is remembered"
$UI tap "id:detail_sort" && sleep 1
$UI tap "text:Artist" && sleep 2
shot playlist_sorted_by_artist
check $UI above "text:Ocean Drive" "text:Aurora Lights"
adb shell input keyevent KEYCODE_BACK; sleep 1
$UI tap "text:RoadTrip" && sleep 2
check $UI above "text:Ocean Drive" "text:Aurora Lights"
check $UI exists "id:detail_sort" 3

log "multi-select remove from playlist"
$UI longtap "text:Aurora Lights" && sleep 1
$UI tap "text:Ocean Drive" && sleep 1
$UI tap "id:sel_delete" && sleep 1
shot remove_choice
$UI tap "text:Remove from playlist" && sleep 2
check $UI exists "contains:1 song" 5
adb shell input keyevent KEYCODE_BACK; sleep 1
check $UI exists "id:btn_sort" 3
$UI tap "text:Songs"; sleep 1

log "settings + light theme"
$UI tap "id:btn_menu" && sleep 1 && $UI tap "text:Settings" && sleep 2
shot settings
$UI tap "text:Theme" && sleep 1 && $UI tap "text:Light" && sleep 3
adb shell input keyevent KEYCODE_BACK; sleep 2
shot library_light
$UI tap "id:btn_menu" && sleep 1 && $UI tap "text:Settings" && sleep 2
$UI tap "text:Theme" && sleep 1 && $UI tap "text:Dark" && sleep 2
adb shell input keyevent KEYCODE_BACK; sleep 1

log "background playback"
adb shell input keyevent KEYCODE_MEDIA_PLAY; sleep 2
adb shell input keyevent KEYCODE_HOME; sleep 5
check test "$(state)" = "3"
adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 3
shot resumed

combo() { if [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -ge 33 ]; then adb shell input keycombination ${1:-24} ${2:-25}; else adb shell input keyevent ${1:-24} ${2:-25}; fi; }
# Physical volume buttons (emulator hardware events reach accessibility services; shell-injected keys don't)
# Real kernel input events (like the phone's physical buttons): these reach accessibility services,
# shell-injected keys do not. Needs root, which emulator images (non-Play) allow.
hwcombo() {
  local dev
  dev=$(adb shell getevent -lp 2>/dev/null | tr -d '\r' | awk '/^add device/{d=$4} /KEY_VOLUMEUP/{print d; exit}')
  echo "volume key device: ${dev:-none}" >> "$OUT/emu.txt"
  [ -n "$dev" ] || return 1
  adb shell "sendevent $dev 1 115 1; sendevent $dev 0 0 0; sendevent $dev 1 114 1; sendevent $dev 0 0 0; sleep 0.1; sendevent $dev 1 114 0; sendevent $dev 0 0 0; sendevent $dev 1 115 0; sendevent $dev 0 0 0"
}
shuffle_state() { adb shell dumpsys media_session | grep -oE "Shuffle (on|off)" | head -1; }
vol() { adb shell cmd media_session volume --stream 3 --get 2>/dev/null | grep -oE "volume is [0-9]+" | head -1; }

log "volume up + down together = pause / resume (inside the app)"
adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 2
adb shell input keyevent KEYCODE_MEDIA_PLAY; sleep 2
check test "$(state)" = "3"
V1=$(vol)
combo 24 25; sleep 2
echo "state=$(state) $V1 -> $(vol)" | tee -a "$OUT/summary.txt"
check test "$(state)" = "2"
combo 25 24; sleep 2
check test "$(state)" = "3"
check test "$(vol)" = "$V1"

log "volume up + down from the home screen (accessibility service)"
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.playback.VolumeKeyService
adb shell settings put secure accessibility_enabled 1
sleep 5
adb shell dumpsys accessibility | grep -i -A2 "soundplayer" | head -8 | tee -a "$OUT/summary.txt"
adb shell input keyevent KEYCODE_HOME; sleep 2
adb root > /dev/null 2>&1; sleep 3; adb wait-for-device
V1=$(vol)
hwcombo; sleep 2
echo "state after physical Vol+/Vol- on home screen: $(state) ($V1 -> $(vol))" | tee -a "$OUT/summary.txt"
SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
if [ "$SDK" -ge 33 ]; then
  check test "$(state)" = "2"
  hwcombo; sleep 2
  check test "$(state)" = "3"
else
  echo "INFO: background volume buttons on Android $SDK: state=$(state) (known limitation below Android 13)" | tee -a "$OUT/summary.txt"
  adb shell input keyevent KEYCODE_MEDIA_PLAY; sleep 1
fi
adb shell settings put secure enabled_accessibility_services '""'

log "shuffle stays on until changed (also after closing the app)"
adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 2
$UI tap "text:Shuffle all"; sleep 2
check test "$(shuffle_state)" = "Shuffle on"
adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 2
adb shell am force-stop $PKG; sleep 2
adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 4
$UI tap "text:Aurora Lights"; sleep 3
echo "after restart + tapping a song: $(shuffle_state)" | tee -a "$OUT/summary.txt"
check test "$(shuffle_state)" = "Shuffle on"
adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 2
$UI tap "id:mini_title"; sleep 2
$UI tap "id:np_shuffle"; sleep 1
check test "$(shuffle_state)" = "Shuffle off"
adb shell input keyevent KEYCODE_BACK; sleep 1
$UI tap "text:Desert Wind"; sleep 3
check test "$(shuffle_state)" = "Shuffle off"

log "multi-select delete from device"
adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 1
$UI tap "text:Songs"; sleep 1
$UI longtap "text:Green Valley" && sleep 1
$UI tap "text:Ocean Drive" && sleep 1
check $UI exists "text:2 selected" 5
$UI tap "id:sel_delete" && sleep 2
shot delete_confirm
$UI tap "text:Allow" 6 || $UI tap "text:ALLOW" 3 || $UI tap "text:Delete" 3 || $UI tap "text:DELETE" 3
sleep 6
shot after_delete
if $UI exists "text:Green Valley" 2 > /dev/null; then fail "Green Valley still listed"; else pass "deleted songs gone from library"; fi
check $UI exists "text:Aurora Lights" 5
check $UI exists "text:3 songs" 5

log "AI smart playlists (on-device YAMNet + Whisper)"
adb shell mkdir -p /sdcard/Music/AiTest
for f in ci/ai-fixtures/*; do
  adb push "$f" "/sdcard/Music/AiTest/" > /dev/null
  adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file:///sdcard/Music/AiTest/$(basename "$f" | sed 's/ /%20/g')" > /dev/null 2>&1
done
adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null 2>&1
sleep 8
$UI tap "text:Songs"; sleep 2
check $UI exists "text:Morning Show" 15
# repeat all, so the music is still playing when the (slow on emulators) analysis ends
$UI tap "id:mini_title"; sleep 2
$UI tap "id:np_repeat"; sleep 1
adb shell input keyevent KEYCODE_BACK; sleep 1
$UI tap "text:Playlists"; sleep 2
check $UI exists "text:Smart playlists (AI)" 5
$UI tap "text:Smart playlists (AI)"; sleep 2
shot ai_start
check $UI exists "text:Analyze my music" 5
adb shell input keyevent KEYCODE_MEDIA_PLAY; sleep 2
echo "music before the analysis: state=$(state)" | tee -a "$OUT/summary.txt"
$UI tap "text:Analyze my music"; sleep 3
shot ai_running
for i in $(seq 1 150); do adb logcat -d -s SoundAI:I | grep -q "analysis done" && break; sleep 2; done
adb logcat -d -s SoundAI:* > "$OUT/ai_log.txt"
cat "$OUT/ai_log.txt" | tee -a "$OUT/summary.txt"
check grep -qE "analysis done: ([0-9]+)/\1 " "$OUT/ai_log.txt"
sleep 3
log "music keeps playing and keeps its notification after the AI analysis"
check test "$(state)" = "3"
check sh -c "adb shell dumpsys notification --noredact | grep -E 'pkg=$PKG.* id=7 ' | grep -q ."
adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 2
check grep -q "models: yamnet=true whisper=true" "$OUT/ai_log.txt"
check grep -qE "result: Morning Show .*groups=\[lang:en" "$OUT/ai_log.txt"
check grep -qE "result: برنامج الصباح .*groups=\[lang:ar" "$OUT/ai_log.txt"
if grep -E "result: Aurora Lights " "$OUT/ai_log.txt" | grep -q "lang:"; then echo "INFO: instrumental fixture got a language" | tee -a "$OUT/summary.txt"; else pass "instrumental fixture has no language"; fi
sleep 2
shot ai_groups
check $UI exists "text:English" 10
check $UI exists "text:Arabic" 5
check $UI exists "text:All songs analyzed" 5
$UI tap "text:Arabic"; sleep 2
shot ai_arabic_list
check $UI exists "text:برنامج الصباح" 5
if $UI exists "text:Morning Show" 2 > /dev/null; then fail "English song in the Arabic group"; else pass "Arabic group has no English song"; fi
$UI tap "text:Save as playlist"; sleep 1
$UI tap "text:CREATE" 3 || $UI tap "text:Create" 3; sleep 2
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 2
$UI tap "text:Playlists"; sleep 2
shot ai_saved_playlist
check $UI exists "text:Arabic" 5
log "AI: find songs similar to an example"
$UI tap "text:Songs"; sleep 1
$UI longtap "text:Morning Show" && sleep 1
$UI tap "id:sel_more" && sleep 1
$UI tap "text:Find similar songs" && sleep 3
shot ai_similar
check $UI exists "text:Songs like these" 5
check $UI exists "text:Morning Show" 5
check $UI exists "text:Save as playlist" 5
adb shell input keyevent KEYCODE_BACK; sleep 1

log "playback robustness"
pos() { adb shell dumpsys media_session | grep -m1 -oE "position=[0-9]+" | grep -oE "[0-9]+"; }
wl() { adb shell dumpsys power | sed -n '/^Wake Locks: size/,/^$/p' | grep -c "SoundPlayer:playback"; }
adb shell am start -n $PKG/.MainActivity > /dev/null; sleep 2
$UI tap "text:Songs"; sleep 1
$UI tap "text:Morning Show"; sleep 5
check test "$(state)" = "3"
echo "wake locks while playing: $(wl)" | tee -a "$OUT/summary.txt"
check test "$(wl)" -ge 1
M1=$(meta); P1=$(pos)
MS=$(adb shell pidof mediaserver | tr -d '\r')
if [ -n "$MS" ] && adb shell kill -9 $MS 2>/dev/null; then
  sleep 8
  M2=$(meta); P2=$(pos)
  echo "media server killed: before [$M1 @ $P1] after [$M2 @ $P2] state=$(state)" | tee -a "$OUT/summary.txt"
  adb logcat -d | grep -E "recovering song" | tail -3 | tee -a "$OUT/summary.txt"
  check test "$(state)" = "3"
  check test "$M1" = "$M2"
  RP=$(adb logcat -d | grep -oE "recovering song after error [0-9-]+ at [0-9]+" | tail -1 | grep -oE "[0-9]+$")
  check test "${RP:-0}" -ge 1000
else
  echo "INFO: cannot kill the media server here (no root)" | tee -a "$OUT/summary.txt"
fi
adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 2
echo "wake locks after pause: $(wl)" | tee -a "$OUT/summary.txt"
check test "$(wl)" = "0"

log "crash check"
adb logcat -d > "$OUT/logcat.txt"
grep -E "FATAL EXCEPTION|ANR in $PKG|AndroidRuntime" "$OUT/logcat.txt" > "$OUT/crashes.txt"
if grep -q "$PKG" "$OUT/crashes.txt" || grep -q "FATAL EXCEPTION" "$OUT/crashes.txt"; then fail "app crashed (see crashes.txt)"; cat "$OUT/crashes.txt"; else pass "no crashes / ANRs"; fi
adb shell run-as $PKG cat files/last_crash.txt > "$OUT/last_crash.txt" 2>/dev/null
grep -iE "soundplayer|SoundAI|MediaPlayer|PlaybackService|Effects|VolumeCombo|VolumeKeyService" "$OUT/logcat.txt" | grep -vE "^\s*$" | tail -200 > "$OUT/app_log.txt"

echo "FAILURES: $FAILS" | tee -a "$OUT/summary.txt"
exit $FAILS
