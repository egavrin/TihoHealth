#!/usr/bin/env bash
# Run from repository root. This writes synthetic records to an isolated emulator.
set -eu
[[ "${ANDROID_SERIAL:-}" == emulator-* ]] || { echo "Set ANDROID_SERIAL to your disposable emulator"; exit 1; }
[[ "$(adb shell -n getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || exit 2
export PATH="$ANDROID_HOME/build-tools/36.0.0:$PATH"
jar="$ANDROID_HOME/platforms/android-37.0/android.jar"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir "$tmp/classes"
javac --release 17 -classpath "$jar" -d "$tmp/classes" qa/Writer.java
d8 --min-api 36 --lib "$jar" --output "$tmp" "$tmp"/classes/qa/tiho/*.class
keytool -genkeypair -alias qa -keyalg RSA -keystore "$tmp/key" -storepass disposable -dname CN=Fixture -validity 1
for origin in alpha beta; do
  pkg=qa.tiho.$origin
  cat >"$tmp/AndroidManifest.xml" <<XML
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$pkg">
 <uses-sdk android:minSdkVersion="36" android:targetSdkVersion="37"/>
 <uses-permission android:name="android.permission.health.WRITE_STEPS"/>
 <uses-permission android:name="android.permission.health.WRITE_SLEEP"/>
 <uses-permission android:name="android.permission.health.WRITE_EXERCISE"/>
 <application android:label="Fixture $origin">
  <activity android:name="qa.tiho.Writer" android:exported="true"/>
  <activity-alias android:name=".Rationale" android:targetActivity="qa.tiho.Writer" android:exported="true" android:permission="android.permission.START_VIEW_PERMISSION_USAGE">
   <intent-filter><action android:name="android.intent.action.VIEW_PERMISSION_USAGE"/><category android:name="android.intent.category.HEALTH_PERMISSIONS"/></intent-filter>
  </activity-alias>
 </application>
</manifest>
XML
  aapt2 link -I "$jar" --manifest "$tmp/AndroidManifest.xml" -o "$tmp/app.apk"
  (cd "$tmp"; jar uf app.apk classes.dex)
  apksigner sign --ks "$tmp/key" --ks-pass pass:disposable "$tmp/app.apk"
  if adb shell -n pm path "$pkg" | grep -q '^package:'; then
    echo "Existing fixture package. Use a fresh disposable emulator." >&2
    exit 1
  fi
  adb install --no-incremental -g "$tmp/app.apk"
  adb shell -n am start -W -n "$pkg/qa.tiho.Writer"
  sleep 2
  adb exec-out uiautomator dump /dev/tty | grep -o 'text="[^"]*"' | head
done
