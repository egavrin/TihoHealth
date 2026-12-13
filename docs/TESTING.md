# Test an installed Android app

For the current build use [the local smoke command](../CONTRIBUTING.md#run-the-installed-app-check), [0.12 candidate evidence](VERIFICATION-0.12.md), [prior signed release](VERIFICATION-0.11.md) and the [manual checklist](ANDROID17.md).

## Emulator troubleshooting

On one local API 37 setup a legacy command-line tool wrote an AVD target of `android-0`. Taking a screenshot or an Android task snapshot could restart the system server. Reproduce on an empty emulator first. Check the SDK image, command-line tools and AVD target. Generate a fresh API 37.0 profile with matching tools. Keep the previous data image intact. The corrected profile completed native captures, backgrounding and the installed-app check with an unchanged system server PID. An interrupted emulator run cannot establish a product result. See the [related emulator report](https://github.com/actions/runner-images/issues/14484).

# Synthetic acceptance · 0.1.1 (archived)

Use the v0.1.1 tag for the historical API 35 / API 30 procedure below.
The 0.2 series targets Android 17 and requires Android 16 or newer.

The tested APK is identified by SHA-256
`968505df198bc5975382e39e75715b2405b2acfdc192a41646b7cae0493fa4bd`.
Baseline was a local signed development build 0.1.0 (code 1),
`0336e50f6579402faf1b23cccf91eb8139bcd736f8af022210e08e3a3cdca7a9`.
Use disposable emulators only. Never attach real exports to an issue.

## Results

| Check | Expected and observed |
| --- | --- |
| Build | JDK 17, SDK 35. Debug, lint and unsigned release succeeded. 0 lint errors and 13 warnings. Signed APK passed apksigner v3 verification. |
| API 35 Google APIs, sideload | Declining Health Connect returned to manual use. Granted Exercise, Sleep and Steps in the system UI. After revocation Android asked again for Steps. |
| Health Connect | Two synthetic packages inserted 18 and 7 records. Initial import showed sleep without steps. A manual reimport after Android showed both sources produced six completed days inside the seven-day window, 6 sleep sessions, 3 walks and 6 daily step totals. December 11 was 4,100, not 8,200. Both package IDs appeared in each aggregate. |
| Diary | Saved a 4/5 note and repeated one meal. The timeline and ZIP contained one mood and two meal records. |
| Care | Android showed one visit alarm for December 14 at 09:00. After editing it showed December 16 at 09:00 with no December 14 alarm. Opened the editable brief. |
| Recap | Injected synthetic Russian speech through the emulator microphone, attached a synthetic JPEG with blurred date and manually entered the recap. Approved a waiting task. The linked source opened with both attachment controls. Export contained a 7.936-second AAC recording and a JPEG. No due date appeared. |
| Calendar | Denied, then allowed access. An empty calendar list returned to manual use. Chose one calendar and only Clinic from two in-range events. Cinema and an out-of-range event were absent from the export. Revoked access. |
| AI | No-key workflow stayed local. A deliberately invalid credential produced HTTP 401 without saving a key. No successful paid request was made. |
| Upgrade | Killed the background process and reopened. Installed signed code 2 over code 1. All 22 JSON records and both media entries were byte-identical. Both pending alarms remained on December 16 and 24. |
| Return after a week | Moved emulator time from December 12 to 19. Today asked about the unfinished visit, showed the waiting task without a deadline and marked old readings with dates and an empty current week. [Screenshot](screens/week.png). |
| Completion and deletion | Marking the task complete reduced the waiting count from one to zero. With only food enabled, Today showed meals. After deletion and process restart the timeline was empty and no active app alarms remained. |
| Layout | Inspected installed phone and 2100 × 2100 wide-window captures. These are emulated configurations. |
| API 30 AOSP | With no Health Connect and the calendar provider disabled, the baseline showed an unavailable Health Connect dialog and returned from calendar access to manual entry. |

**Physical devices:** none tested. No commercial account, wearable, real patient
record or successful cloud transcription/vision response was used. Actual
alert delivery under manufacturer power management, speech synthesis and
physical folding remain open. These checks span the signed baseline and the
upgrade. They do not imply that every flow was repeated on every build.

## Repeat the workflow

Run the README build command. For a two-version test build the baseline from
the same checkout with `bash gradlew assembleRelease -PversionCode=1 -PversionName=0.1.0`,
save and sign it with a disposable identity, then build and sign the default
release with the same identity. Use the actual release signing identity only
in the maintainer procedure. Set ANDROID_SERIAL to an isolated API 35 emulator.
Set its date to December 12, 2026 after 13:00 in Europe/Moscow for these inputs.

```sh
adb install --no-incremental old.apk
bash qa/writers.sh
adb shell am start -n app.tiho.health/.MainActivity
adb exec-out uiautomator dump /dev/tty
adb exec-out screencap -p > phone.png
```

Use Settings → Health Connect to deny, grant and import. Inspect Android's
data sources and priority. Reimport if Android has not yet populated its daily
aggregate. Enter the diary and visit cases above. Check alarms after each edit.
Use the synthetic statement «Повторный приём после получения результата.
Срок не указан». Attach a test document with an illegible date. Save the source
and approve exactly one waiting task. In one local calendar create Clinic and
Cinema on December 24 and Outside on March 10, 2027. Import only Clinic from
the default range. Export to Downloads as baseline.zip.

```sh
adb shell dumpsys alarm | grep -A2 'origWhen .*app.tiho.health'
adb shell pm revoke app.tiho.health android.permission.READ_CALENDAR
adb shell pm revoke app.tiho.health android.permission.health.READ_STEPS
adb shell input keyevent 3
adb shell am kill app.tiho.health
adb install --no-incremental -r Tiho-0.1.1.apk
adb shell am start -n app.tiho.health/.MainActivity
adb shell dumpsys alarm | grep -A2 'origWhen .*app.tiho.health'
```

Export again as after.zip before making any changes. Then run the following.

```sh
adb pull /sdcard/Download/baseline.zip
adb pull /sdcard/Download/after.zip
python3 qa/check_week.py baseline.zip after.zip
adb shell wm density 380
adb shell wm size 2100x2100
adb exec-out screencap -p > wide.png
adb shell wm size reset
adb shell cmd time_detector set_auto_detection_enabled false
adb shell cmd alarm set-time 1797674400000
adb shell am force-stop app.tiho.health
adb shell am start -n app.tiho.health/.MainActivity
```

Inspect Today and open the linked source. Mark the task done. Hide domains,
clear data from Settings and verify an empty timeline after restart. Discard
the emulator or restore automatic time and display density. Force-stop can
suppress alarms, so perform the alarm checks before this final step.
