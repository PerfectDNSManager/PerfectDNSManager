#!/usr/bin/env bash
set -euo pipefail
mkdir -p build/audit "$HOME/.android"
export ANDROID_AVD_HOME="$HOME/.android/avd"
mkdir -p "$ANDROID_AVD_HOME"
bt="$ANDROID_HOME/build-tools/35.0.0"
gh release download v2.4.15-beta.1 --repo PerfectDNSManager/PerfectDNSManager --pattern 'PerfectDNSManager-v2.4.15-beta.1-release.apk' --dir build/audit
apk=build/audit/PerfectDNSManager-v2.4.15-beta.1-release.apk
printf '%s  %s\n' e0e4ef3e6a898760282a42af5f098c1358d4e019b92a1790ba89ed65d092b347 "$apk" | sha256sum -c -
"$bt/apksigner" verify --print-certs "$apk" > build/audit/production-signature.txt
keytool -genkeypair -keystore "$HOME/.android/debug.keystore" -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10 -dname 'CN=Android Debug,O=Android,C=US'
# Only this disposable copy is re-signed, so the framework test runner can attach.
"$bt/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android "$apk"
python3 tools/build_android_smoke.py
python3 tools/build_antidpi_probe.py
printf 'no\n' | avdmanager create avd --name pdmrecursive_remote_audit --package 'system-images;android-35;google_apis;x86_64' --force
sudo chmod 666 /dev/kvm
"$ANDROID_HOME/emulator/emulator" -avd pdmrecursive_remote_audit -port 5562 -no-window -no-audio -no-snapshot -no-boot-anim -gpu swiftshader_indirect -memory 2048 -cores 2 > build/audit/emulator.log 2>&1 &
emu_pid=$!
python3 tools/antidpi-probe/fixture.py > build/audit/fixture.log 2>&1 &
fixture_pid=$!
trap 'adb -s emulator-5562 emu kill || true; kill "$fixture_pid" "$emu_pid" 2>/dev/null || true; rm -f "$apk" "$apk.idsig"' EXIT
timeout 120 adb -s emulator-5562 wait-for-device
for attempt in $(seq 1 120); do
  [ "$(adb -s emulator-5562 shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break
  sleep 2
done
[ "$(adb -s emulator-5562 shell getprop sys.boot_completed | tr -d '\r')" = 1 ]
adb -s emulator-5562 install --no-incremental "$apk"
adb -s emulator-5562 install --no-incremental build/android-smoke/smoke.apk
adb -s emulator-5562 install --no-incremental build/antidpi-probe/probe.apk
adb -s emulator-5562 shell appops set app.perfectdnsmanager ACTIVATE_VPN allow
adb -s emulator-5562 shell pm grant app.perfectdnsmanager android.permission.POST_NOTIFICATIONS
adb -s emulator-5562 shell settings put global private_dns_mode off
adb -s emulator-5562 shell input keyevent 82
run_test() {
  name="$1"; shift
  adb -s emulator-5562 shell am instrument -w -e expectedPageSize 4096 "$@" app.perfectdnsmanager.smoke/.SmokeRunner | tee "build/audit/$name.log"
  grep -q 'ALL PASSED' "build/audit/$name.log"
}
run_test autonomous -e endpoint unbound://recursive -e unboundChecks true
run_test autonomous_antidpi -e mode network -e endpoint unbound://recursive -e antiDpiChecks true
run_test forwarding_control -e mode network -e endpoint unbound://one.one.one.one -e unboundChecks true
adb -s emulator-5562 logcat -d -s DnsVPN:V AndroidRuntime:E > build/audit/android-log.txt
