#!/usr/bin/env bash
# The emulator runner executes individual script lines in separate shells.
# Preserve the actual test result while collecting live diagnostics.
set -uo pipefail
result=0
timeout --kill-after=30s 18m ./gradlew connectedDebugAndroidTest --stacktrace 2>&1 | tee instrumentation-output.txt || result=$?
timeout --kill-after=5s 30s adb logcat -d -t 5000 > emulator-logcat.txt 2>&1 || true
exit "$result"
