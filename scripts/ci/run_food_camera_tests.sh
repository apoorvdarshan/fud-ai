#!/bin/bash
# Run after the regular suite: the smaller heap takes effect when Android restarts.
# Only use a disposable Google APIs emulator with the EAN fixture as its rear camera.
set -euo pipefail
cd "$(dirname "$0")/../../android"

serial=$(adb get-serialno)
if [[ ! "$serial" =~ ^emulator-[0-9]+$ ]] || [[ $(adb -s "$serial" shell getprop ro.kernel.qemu) != 1 ]]; then
  echo "Set ANDROID_SERIAL to a disposable Android emulator." >&2
  exit 1
fi
export ANDROID_SERIAL="$serial"

adb root
adb wait-for-device
adb shell 'stop && setprop dalvik.vm.heapgrowthlimit 128m && setprop sys.boot_completed 0 && start'
deadline=$((SECONDS + 180))
until [[ $(adb shell getprop sys.boot_completed) == 1 ]]; do
  if (( SECONDS >= deadline )); then
    echo "Android did not restart with the test heap." >&2
    exit 1
  fi
  sleep 1
done
bash ../scripts/ci/wait_for_emulator_idle.sh
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard

adb install -t -r app/build/outputs/apk/debug/app-debug.apk
adb install -t -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
package=com.apoorvdarshan.calorietracker
# am instrument can return success for a crash, failed assertion or empty suite.
result=$(adb shell am instrument -w -e class "$package.ui.home.FoodCameraRegressionTest" \
  "$package.debug.test/$package.testing.FudAITestRunner")
printf '%s\n' "$result"
grep -Fxq 'OK (2 tests)' <<< "$result"
