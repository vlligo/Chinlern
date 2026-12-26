#!/usr/bin/env bash
set -euo pipefail

serial=${1:?Supply the ADB serial for the disposable emulator}
if [[ "$serial" != emulator-* ]]; then
    echo "Quiz fixtures require a disposable emulator." >&2
    exit 1
fi

./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb -s "$serial" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$serial" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
# Use a phone-sized layout with fewer pixels for the emulator's software GPU.
adb -s "$serial" shell wm size 720x1280
adb -s "$serial" shell wm density 280

checks=(
    'com.example.chinlern.QuizReturnPerformanceTest#submittingAnAnswerShowsFeedbackOnTheNextFrameWithManyPacks'
    'com.example.chinlern.ProfileStorageTest#packUpdatesReopenWithFeedbackAndAreClearedByAFullSaveOrReset'
    'com.example.chinlern.AccidentalAnswerTest#mixedPackRollbackRestoresBothCountersWithoutTouchingOtherWords'
    'com.example.chinlern.SharedWordsStoreTest#singlePackAnswersReachUncheckedHiddenCopiesAndUndoRestoresEveryCopyAfterReload'
)
classes=$(IFS=,; echo "${checks[*]}")
result=$(mktemp)
trap 'rm -f "$result"' EXIT

adb -s "$serial" shell am instrument -w -e class "$classes" \
    org.example.chinlearn.test/com.example.chinlern.SafeTestRunner | tee "$result"
adb -s "$serial" logcat -d -s QuizReturnPerformance:I TestRunner:I AndroidRuntime:E
grep -qF "OK (${#checks[@]} tests)" "$result"
