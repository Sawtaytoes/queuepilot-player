#!/usr/bin/env bash
# The emulator checks, run inside the QueuePilot Test environment by
# `queuepilot-test run`, which holds the lock, installs the checkout's APK, starts the
# fixture server and restores the person's session afterward. Never run it by itself.
set -euo pipefail
source_directory=${QUEUEPILOT_TEST_SOURCE:?Run this through queuepilot-test run --source <checkout>}
fixtures=${FIXTURE_ROOT:?Run this through queuepilot-test run}
# Google TV's recommendations service puts promotions over the app ("Free live TV channels",
# "Buy and rent movies on your TV"). Disable it for this run only: the run's snapshot restore
# returns the owner's emulator session as it was. The first line shows that the last run's
# restore did that.
echo "Disabled packages before this run: $(adb -s emulator-5554 shell pm list packages -d | tr -d '\r' | tr '\n' ' ')"
adb -s emulator-5554 shell pm disable-user --user 0 com.google.android.tvrecommendations
# The emulator's clock falls behind across snapshot loads, and the fixture server dates its
# invented history with this container's clock. When the two fall on different days, History
# names the wrong day. Set the emulator to this container's time for this run (the shell holds
# SET_TIME on this image); the run's snapshot restore returns the owner's session afterward.
echo "Emulator clock before this run: $(adb -s emulator-5554 shell date -u | tr -d '\r'); container: $(date -u)"
adb -s emulator-5554 shell cmd alarm set-time "$(date +%s%3N)"
echo "Emulator clock now: $(adb -s emulator-5554 shell date -u | tr -d '\r')"
# The launcher still shows its promotions with that package disabled, and this emulator image
# lets neither the shell nor adbd as root disable the launcher's dialog activity
# (docs/testing.md). smoke.screen() answers the launcher instead.
python3 -u "$source_directory/tools/theme_check.py"
bash "$source_directory/tools/ui-inspector/build.sh" "$fixtures/inspector-build"
adb -s emulator-5554 install -r --force-queryable "$fixtures/inspector-build/inspector.apk"
# Every check runs, even after one fails, so one run shows every failure. A check that fails
# can leave the app in a state that makes later ones fail too; fix the first failure first.
failed=()
check() { python3 -u "$source_directory/tools/$1" "${@:2}" || failed+=("$*"); }
check smoke.py
check native_smoke.py
check panels_smoke.py
check markers_smoke.py
check labels_smoke.py
check display_smoke.py
check display_smoke.py --density-320
check rail_smoke.py
check rail_smoke.py --density-320
check details_smoke.py
check queue_history_smoke.py
check household_smoke.py
# Right after household_smoke.py, which leaves the fixture QueuePilot connected. layout_smoke.py
# clears the app's data and opens the demo, so this check cannot run after it.
check cold_start_smoke.py
# After cold_start_smoke.py, which leaves the fixture QueuePilot connected.
check remote_start_smoke.py
# A queue start that the server's closing kept connection dropped is sent again (the same state).
check kept_connection_smoke.py
# Who's watching at a cold start, with the fixture QueuePilot connected; it ends on Everyone.
check who_watching_smoke.py
# The guide Home, walked with the remote, right after who_watching_smoke.py leaves Everyone.
check guide_home_smoke.py
# The guide's words again with the system text 1.3 times larger; it sets the font scale back.
check guide_home_smoke.py --font-scale-1.3
check restyle_smoke.py
check library_smoke.py
check lazy_focus_smoke.py
check title_smoke.py
check library_views_smoke.py
check playback_smoke.py
check conversion_smoke.py
check play_again_smoke.py
check layout_smoke.py
check layout_smoke.py --density-320
# Last, so it covers every check's Plex reads and writes.
check plex_mark_check.py
if ((${#failed[@]})); then
  printf 'FAILED: %s\n' "${failed[@]}"
  exit 1
fi
echo "PASS: every emulator check"
