#!/usr/bin/env bash
# Run only against an empty, disposable AVD. Never clear or replace an existing profile.
set -euo pipefail
cd "$(dirname "$0")/../.."
pkg=dev.klaiber.cirrus.debug
out=app/build/gallery
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || { echo "A fresh emulator is required."; exit 1; }
if adb shell pm path "$pkg" | grep -q '^package:'; then
    echo "Cirrus Debug is already installed. Use a fresh AVD."
    exit 1
fi

mkdir -p "$out"
adb shell wm size 1080x2160
adb shell wm density 400
adb shell settings put global sysui_demo_allowed 1
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@"; }
demo enter
demo clock -e hhmm 0941
demo battery -e level 100 -e plugged false
demo network -e wifi show -e level 4 -e mobile hide
demo notifications -e visible false
adb install app/build/outputs/apk/debug/app-debug.apk
adb install app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
adb shell am instrument -w -e showcase true -e class dev.klaiber.cirrus.GalleryTest \
    "$pkg.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/instrumentation.txt"
failed=0
for name in welcome providers conversations chat focus settings workspace; do
    if adb exec-out run-as "$pkg" cat "files/gallery/$name.png" > "$out/$name.tmp" &&
        [[ "$(head -c 4 "$out/$name.tmp" | tail -c 3)" == "PNG" ]]; then
        mv "$out/$name.tmp" "$out/$name.png"
    else
        echo "Missing capture: $name"
        failed=1
    fi
done
if ! grep -q '^OK (1 test)' "$out/instrumentation.txt" || (( failed )); then
    adb logcat -d -s AndroidRuntime:E TestRunner:E | tail -120
    exit 1
fi
