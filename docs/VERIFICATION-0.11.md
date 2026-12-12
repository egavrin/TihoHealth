# Tiho 0.11.0 · release verification

13 December 2026. Windows workstation, local WSL, JDK 17, Android SDK 37.0 and Build Tools 36.0.0. All input was fictional. All Android observations below are on disposable x86_64 emulators. No physical foldable, real account calendar or wearable was inspected.

[Story matrix and discovery results](JOURNEYS.md) · [Design comparisons](DESIGN.md) · [Manual checks](ANDROID17.md) · [Reproducing the demo](demo/README.md)

## What was tested

| Build | Identity |
| --- | --- |
| Published baseline | [0.10.0](https://github.com/egavrin/TihoHealth/releases/tag/v0.10.0) at `0d6732550bf59c628d8870313e846c0dd7ed7405`, APK SHA-256 `1a7402d01c957585fee5c8714cbbf4bc83fc0c31d4a7937dd66d4c1891009430` |
| Application revision | [db6754f](https://github.com/egavrin/TihoHealth/commit/db6754fa26ae67dc55bd65f853b00c8312bfdf95), app tree `273836f07a0b850bb3c4cb677684f544add26b38` |
| Installed gate | `app.tiho.health.smoke`, APK SHA-256 `bd37a74c23aafc8202ef31c2bc8598b828a35c33eb37987bd2da0a57943c70be` |
| Stable application | `app.tiho.health`, code 12 → 13, minimum 36, target 37 |
| Signed APK SHA-256 | `e9fdda1c8fa286f37f35e7231217f4fc43f74db1977f11b7f70b2ec03e37e721` |
| Signer SHA-256 | `c70ca9d20864131b05f24f5599a4bd1210dc88482fe68ece58e509cc8ccaa97a` |

## Reproduce the gates

Run from the checkout on disposable SDK emulators with these serials replaced by your own. Use [the contributor instructions](../CONTRIBUTING.md) for Windows PowerShell. Copy each smoke report and its PNGs from `build/smoke` before cleaning.

```sh
python3 qa/smoke.py --serial emulator-5594
python3 qa/smoke.py --serial emulator-5594 --extended
python3 qa/smoke.py --serial emulator-5596 --extended
bash gradlew --no-daemon clean :app:assembleDebug :app:lintDebug :app:assembleRelease
```

All three runs passed on a clean tracked app and QA tree at `db6754f`. The fast run on Android 16 saved the keyless note `RiverWalk2026`, undid a save, changed window width with a draft, restarted and retrieved the entry. The Android 16 and 17 extended runs each also checked both languages, compact welcome, 200% Russian text, the two pages of the harbor guide, an illustrated cover, a missing answer, cancelled file removal, dated follow-up evidence and changed plans after a restart. Reports contain separate expected and observed steps. They saved 5, 23 and 23 screenshots respectively. No test changed the stable package.

For a negative control on API 37, keep the app and typed input unchanged. In a temporary in-memory copy of `qa/smoke.py` replace only the first `self.find(NOTE)` in the journey with `self.find("TihoDeliberatelyAbsent2026")`. The installed gate exited 1 with that exact missing label. It removed only the isolated smoke package. Reassembling normal debug succeeded and the unsigned release was byte-identical to the clean output.

The pre-implementation gate intentionally failed at the missing bilingual first-use control on the 0.10 sources. It exited nonzero instead of proceeding. Later runs caught two real errors. The first document answers sometimes returned a heading alone. The next iteration brought an empty file context into the next note after a cold start. Both reproductions are retained as assertions, along with a mixed PDF whose preview originally opened the wrong page.

An extra clean install at 320 × 720 dp exposed [a two-line brand and the clipped second action](screens/log/welcome-320-before.png). Running the extended gate at `4f15147` failed with 62 dp for the name and only 20 dp of the Connect AI button visible. [After the change](screens/log/welcome-320.png), the name occupied one line and each setup action had a visible height of 48 dp. At [200% text](screens/log/welcome-320-large.png) the first tap to write, record or start without AI remained available.

The clean build completed in 2 min 12 s. Debug and unsigned release assembled. Lint reported **0 errors and 129 warnings**. Of these, 83 suggest KTX equivalents, 16 suggest asynchronous preference writes, 10 are possible plurals, 7 concern view constructors, 7 concern assigning text in code and 4 flag dependency versions. The remaining two concern app-bundle language splits and click accessibility on the PDF view. This release is a universal APK. The PDF view implements `performClick` and also has separate page controls. Manual screen reader testing remains open. No lint rule was disabled for the release.

The merged manifest has backup and cleartext disabled. Compared with 0.10, the five additional permissions cover network state, foreground-service infrastructure and wake locks for scheduled work, conditional package updates and optional Health Connect background reads. There is no calendar or health write permission. The signed 13,378,158-byte APK passed v3 signature verification and `zipalign -c -P 16 -v 4`. Both language labels and SDK levels were checked directly in the APK.

On a separate emulator set to Russian at first launch, a clean install saved a fictional seagull note in airplane mode. The note returned in Timeline after a restart. Denying microphone access from Settings still allowed a second typed entry and a return to the same destination. [System locale](screens/log/system-ru.png) · [Return](screens/log/system-ru-retrieval.png) · [Typing after denial](screens/log/mic-declined.png). At 200% the Russian app name initially [wrapped after three letters](screens/log/wordmark-wrap.png). Repeating the same installed check moved the name from 92 dp to a [single 48 dp line](screens/log/wordmark-fit.png) with four shortcuts and the composer in place.

## Installed behavior

| Check | Expected and observed |
| --- | --- |
| First minute · #1, #4, #10, #12 | The installed 0.10 launcher opened in Russian on the English system. A sent thought could not be found in Timeline. In 0.11 one Send kept the words on the device. Undo, fold, process restart, filtering and return worked. [Welcome](screens/log/welcome.png) · [Filtered return](screens/log/filtered-return.png) |
| Independent discovery · #6, #13 | A simulated participant received goals only. Two taps plus typing saved a thought in about 25 seconds. Opening the Android share chooser took a second attempt. A repeat after the extraction fix gave the exact sentence and both original pages. Timings include remote interaction. [Full observations](JOURNEYS.md#first-use-investigation) |
| Voice and corrections | On Android 16, Cancel from [recording](screens/log/recording.png) returned to Care. Synthetic audio produced a live transcript, then one playable original and exactly two selected entries with no automatic reminder. A failed request left a playable local draft. [Offline state](screens/log/voice-offline.png) |
| Documents · #11 | Android Share, Home, return, re-delivery, reopen from Timeline, protected PDF, missing text, cancellation, local-only mode and a live synthetic scan. The guide gave the exact blue folder on page 2, the South Room on page 1 and a gap for an unrelated question. A screen change preserved the answer and the selected page. [Quote](screens/log/citation.png) · [Expanded](screens/log/source-wide.png) · [Scan](screens/log/scan.png) |
| Source reads · #3 | Android 16 Health Connect received sleep and late steps from two synthetic writers. Exactly seven sleep records and six non-duplicated step totals after the background read. Android 17 kept one moved visit with the same ID and a second new visit, with two active alarms. Both workers ran after about 61 minutes without reopening the app. A foreground refresh did not rewrite either set. Permission loss retained local copies. [Source limits](SOURCES.md) |
| Visit preparation · #8 | With two plausible visits, the waiting item and one original were explicitly linked to Lake. In airplane mode the proposal showed that file and visit. Preview added nothing. One approved brief referenced exactly three sources and preserved the waiting state. Dismissal, moving, unlinking, cancellation and access revocation retired the suggestion. [Reason](screens/log/why-now.png) · [Brief](screens/log/brief.png) |
| Routine and follow-through · #8 | An edited [lunch plan](screens/log/lunch.png) kept the saved meal without counting a new intake or writing a calendar event. Undo, changed priorities and removal suppressed stale suggestions. A direct clinician request became one reminder only after time selection and confirmation. A hotel booking did not resolve a medical visit. Withdrawing a test and then a visit removed only the respective suggestions. No stale prompt after restart. |
| Update rehearsal · #2, #5 | The isolated [fixture](RELEASE.md#rehearse-without-publishing) replaced only the feed transport. On both versions of Android it exercised 612 → 613, silent installation when allowed and system confirmation. Setup took four taps plus a Wi-Fi choice where needed. A routine automatic install took zero. A manual update after permission took two. Cancellation at 27%, interruption, wrong origin, wrong signer, wrong package, corrupted bytes, stale code and prerelease all left the installed version intact. [Android 16](screens/log/confirm-16.png) · [Android 17](screens/log/confirm-17.png) · [Draft held](screens/log/update-hold.png) |

The provider fixtures, update rehearsal, live OpenAI requests and simulated discovery were separate targeted passes during development. The installed gate has no API key. It makes no live provider call. Follow [the checklist](ANDROID17.md) for those separate tests. Historical screenshots are identified in the matrix.

## Signed first-use pass

On a third, empty Android 16 emulator, install the signed asset in airplane mode and choose **Start without AI**. For Today, Timeline, Care and Settings, type a different phrase in the composer, start recording once, cancel, send the retained text and go back. The first use required the Android permission prompt. Later recordings started with one tap. All four returns selected the original destination.

The first automation attempt on Timeline wrote its phrase into Search. Send correctly stayed disabled. Clearing that filter and targeting the field by its visible prompt completed the journey. After a restart there were four original texts, each exactly once, no attachments, no derived rows and no reminders. [First launch](screens/log/signed-start.png) · [Four notes](screens/log/signed-timeline.png)

1. Share [the visitor guide](../qa/samples/harbor.pdf) from a separate fixture app, press Home immediately after selection, then reopen. The Android chooser needed one upward swipe to show Tiho. The [returned conversation](screens/log/signed-review.png) held the original and both readable pages.
2. Ask “What should I bring?” and “Where do we meet?”. The [first answer](screens/log/signed-answer.png) opened [page 2](screens/log/signed-page.png) and the [second](screens/log/signed-second.png) opened page 1. Both linked questions remained attached to the same document.
3. On the next launch the completed PDF did not attach itself to a new note. Send “I need to book a routine visit”, choose **Suggest reminders on Today** and inspect [Why now](screens/log/signed-why.png). Dismiss it and restart. The note remained [with no pending suggestion](screens/log/signed-quiet.png).
4. Share the same guide again. The latest answer was still there. The export contained the four earlier notes unchanged, two attributed questions, one intention and one PDF with the exact sample digest. There was no alarm in the export or the system scheduler.

## Consent and privacy checks

- OpenAI was exercised only with synthetic material. A deliberately invalid key returned 401. An offline retry preserved the draft. A provider-side 403 was not observed. A restricted key's alternate verification still needs a real restricted project.
- With a working key, the [general question switch](screens/log/question-scope.png) began off. After enabling it, a test question about a rainbow received a reply. Stopping a second request kept the question without a late answer. A temporary question on Android 17 left the complete journal unchanged.
- On an Android 16 development install with a connected key and network, enter a fictional bird sighting, ask “Как прошла неделя?” and search for the sighting. The [week](screens/log/week-local.png) displayed six nights out of seven and an explicit gap. A forced `dumpsys netstats --poll` and per-UID `dumpsys netstats --uid` comparison measured 45,624 received and 512,655 transmitted bytes both before and after. This is evidence for that particular sequence. Counters cannot establish the contents of an encrypted request or guarantee all future behavior.
- Repeat on the signed Android 16 upgrade, with a connected key and network active. Send the recovered voice note locally. Save “В сквере распустилась сирень.”, ask “Как прошла неделя?” and then “Почему небо голубое?” with the per-question switch left off. The week cited both dated notes and explicitly lacked numeric readings. The UID remained at 6,512 bytes received and 1,522 sent. Removing the key was still reflected after a cold restart. [Local week](screens/log/signed-week.png) · [Provider off](screens/log/signed-off.png)
- Reading a document alone never commits measurements. A local document question does not authorize a general-purpose AI question. With a fresh key configuration, eligible new scans can be sent automatically. [Exact limits and exclusions](LABS.md#scan-settings) · [Separate voice and memory controls](ASSISTANT.md#optional-openai-use).

## Signed upgrade and rollback

Install the exact public 0.10.0 package. On Android 16 create a future visit with a reminder, a two-page PDF and an undated waiting task. Leave a fictional memory, a prior message, a connected key, a three-second recorded draft and its caption. On Android 17 keep a visit with a reminder, a PDF and a typed draft. Export through Settings first. Disable networking on the disposable emulators. Use `adb -s SERIAL install --no-incremental -r Tiho-0.11.0.apk`. Check installed bytes and alarms. Export again, then compare with `python3 qa/check_log.py after.zip --before before.zip --files 1` and `python3 qa/check_next_step.py unchanged before.zip after.zip`.

- Android 16 retained all three records, every original field and the only attachment. The waiting task stayed undated. The original recording replayed with its caption. Settings retained the preference, previous message and connected key. The earlier document choice remained on device. [After upgrade](screens/log/upgrade-16.png) · [Voice](screens/log/upgrade-draft.png) · [Scope](screens/log/upgrade-scope.png)
- Android 17 retained both records and the only attachment. The typed draft survived the upgrade, a change to Russian and a cold start. [Expanded](screens/log/upgrade-17.png) · [After restart](screens/log/upgrade-language.png)
- Both installations had code 12 before and 13 after. Each had exactly one scheduled reminder both times. All four PDF copies had SHA-256 `60df8cda3bec38d126063a26baf83d18669417fceaae4362a61a2fd7a2a9b9a1`. In-place installation made the earlier data available offline.

### Keyboard and resizing

On both signed builds the draft, Settings destination and Send action survived a 350 × 780 → 800 × 800 dp resize. On Android 16 the [keyboard stayed visible](screens/log/keyboard-16.png) even with all animation scales at zero. Android 17 with normal animations retained the keyboard [when narrow](screens/log/keyboard-17-cover.png) and [after expansion](screens/log/keyboard-17-open.png).

**Reproducible emulator limitation.** With all three animation scales set to zero, Android 17 sometimes left the [keyboard area blank](screens/log/keyboard-17-blank.png) on expansion. This reproduced in [Android Settings search](screens/log/keyboard-system.png) on the same emulator. The input method reported itself shown. Pressing Back to hide it and refocusing the field restored it without losing text. A control outside Tiho and a repeat with ordinary animation scales isolate this condition. They cannot establish how a hardware fold will behave. Keep reduced motion and the stock keyboard in the [hardware check](BACKLOG.md).

### Rollback

Keep the same signing identity and application ID. Stop a bad rollout by withdrawing the affected asset and preparing a corrected higher version code. Do not tell users to uninstall, discard files or force a downgrade. The readable export does not restore an entire installation.

## Trailer, demo and public presentation

The [walkthrough guide](demo/README.md) distinguishes the Android footage from a static browser simulation. The 56.3-second trailer contains actual Android 16 captures, fictional records, synthetic voices, audio and English captions. The full edit decodes to 1,689 frames at 30 fps. A standalone offline demo was exercised at eight window sizes in both languages in Edge 160. The pass included reading the cited pages, a gap, changing a time, cancelling, undoing, refreshing and checking for requests beyond the initial local HTML. Browser coverage does not imply an Android test. The [README](../README.md) keeps the user journey near the download, with technical history in the linked guides.

## Limits

There was no authorized physical device in the ADB inventory. Screen resizing covers layout and state, not a physical hinge or a particular manufacturer's keyboard, microphone, notification or update policy. TalkBack, a human first-use trial, other browser engines and delivery under vendor power management remain separate checks. OCR and approximate phrase matching can miss or misread content. No treatment or diagnostic decisions were tested or claimed.
