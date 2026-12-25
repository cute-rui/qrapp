#!/usr/bin/env bash
set -euo pipefail
mkdir -p evidence
trap 'adb logcat -d > evidence/logcat.txt' EXIT
app=io.github.cute_rui.qrapp
adb install -g apk/debug/app-debug.apk
adb install -g apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w "$app.test/androidx.test.runner.AndroidJUnitRunner" | tee evidence/instrumentation.txt
grep -Eq '^OK \([1-9][0-9]* tests?\)' evidence/instrumentation.txt
adb uninstall "$app.test"
adb uninstall "$app"
adb install -g apk/release/app-release.apk
adb logcat -d -s QRappTest:I
python3 ci/smoke.py
