# 0.10.0 · What was verified

12 December 2026. Executed locally on Windows with WSL, a local Android SDK and disposable x86_64 emulators. Inputs were fictional. [Real screens and generated concepts](DESIGN.md) · [Reproduction steps](ANDROID17.md) · [User stories](JOURNEYS.md)

## Build identity

| Item | Observed |
|---|---|
| Starting main | [60436d4](https://github.com/egavrin/TihoHealth/commit/60436d4a2ccc4e50b262fd0637c0f0c4631948e7) and the published [0.9.0 APK](https://github.com/egavrin/TihoHealth/releases/tag/v0.9.0) |
| Previous APK SHA-256 | `b5df5d5170603daa86bf36100633e47766b796d6a234bcfbd98c649612f76e6b` |
| Final application revision | [4b379f8](https://github.com/egavrin/TihoHealth/commit/4b379f8411a908d564645714176bc2abeff0e266), app tree `9354cbef49abbf18e43ced73c29f31cc599b00a6` |
| Signed APK SHA-256 | `1a7402d01c957585fee5c8714cbbf4bc83fc0c31d4a7937dd66d4c1891009430` |
| Identity | `app.tiho.health` · code 11 → 12 · minimum API 36 · target 37 |
| Signer SHA-256 on both APKs | `c70ca9d20864131b05f24f5599a4bd1210dc88482fe68ece58e509cc8ccaa97a` |
| Change in manifest permissions | None. No new runtime dependencies. |

Run with JDK 17, SDK 37.0, Build Tools 36.0.0 and the wrapper. Replace serials with your own isolated emulators. Keep the real signing identity in a separate maintainer process.

```sh
bash gradlew --no-daemon clean assembleDebug lintDebug assembleRelease
python3 qa/smoke.py --serial emulator-5586
python3 qa/smoke.py --serial emulator-5588
bash gradlew --no-daemon assembleDebug
apksigner verify --verbose --print-certs Tiho-0.10.0.apk
aapt dump badging Tiho-0.10.0.apk
aapt dump permissions Tiho-0.10.0.apk
sha256sum Tiho-0.10.0.apk
```

The clean build completed in 109 seconds. Lint reported **0 errors and 67 warnings**. These include 41 Kotlin extension suggestions, 11 localized text warnings, 6 custom view constructor warnings, 3 preference write suggestions, 5 dependency or plugin notices and one touch accessibility warning. The PDF gesture callbacks delegate taps to `performClick`. Real TalkBack behavior still needs verification. No lint checks were disabled.

The [isolated debug gate](../qa/smoke.py) passed on both API 36 and 37 with a clean application and QA tree at the final revision. It entered `RiverWalk2026` from Timeline, changed 380 × 820 dp to 800 × 800 dp, returned, saved, undid, force-stopped and saved again. Reports in `build/smoke/` record actual observations and screenshots. A development negative control with an intentionally absent UI label exited 1 and removed only the test package. The ordinary debug build was restored after testing.

## Signed builds

The following stages identify what actually ran. The first signed notebook build was [c4b9970](https://github.com/egavrin/TihoHealth/commit/c4b99702d16d4c084fbf1b266ae2a2f292118038). [4db2f5b](https://github.com/egavrin/TihoHealth/commit/4db2f5b456d1ea3f461538ed059c635f16103dd4) fixed the large-text toolbar. The final app fixed cancellation with a previously typed draft and completed local replies. The same signing identity was used throughout.

| Case | Expected and observed |
|---|---|
| Published 0.9.0 → first signed notebook, Android 16 | Offline `adb install --no-incremental -r` preserved first install time, ten rows, a three-page PDF and the original alarm. Local hint, unfinished words and audio were available immediately. Reopening showed playback and continuation, with replacement behind an explicit choice. |
| Later in-place replacements | Verified installed APK hashes. Three installations retained their original install times and the same sets of 1, 5 and 1 scheduled alarms. On the larger fixture all 44 original rows and 15 files survived. Undoing two additional notes added exactly two deletion IDs. After adding synthetic provider data, every unzipped byte for 59 rows and 15 files matched before and after the final installation. |
| [Today](screens/notebook/today.png) → [Talk](screens/notebook/listen.png) → [review](screens/notebook/choose.png) → [return](screens/notebook/rc3-saved.png) | Final signed build, Android 16. With no key, retained local audio after dismissing setup. Added text manually, corrected «у реки» to «у причала», deselected lunch, resized twice and tapped save twice quickly. Exactly two unlinked journal entries appeared. The pending result and the attachment stayed unchanged. Undo restored audio and corrected text. |
| [Week and sources](screens/notebook/week-wide.png) | Four nights on 6, 9, 10 and 12 December lasted 6:45, 7:30, 7:15 and 7:10. The display showed 7 h 10 min and three missing nights. A date led to its actual record. The visit brief exposed eight sources. Cancelling it created no entry. |
| All four entries on Android 17 | Final signed build. From Today, Timeline, Care and Settings we sent a separate fictional «Прогулка номер N» locally, tapped the mic once, injected the same three seconds of synthetic speech and stopped. Each clip could be played in the same conversation without a category prompt. Removing the unsaved audio returned to the original screen. The single pre-existing alarm stayed in place. UID counters stayed at zero. |
| [Cancel before](screens/notebook/rc2-return.png) → [after](screens/notebook/rc3-return.png) | With text already present, cancelling a mic tap from Timeline used to open the editor. In the final build it returns to Timeline and the words remain behind «Дописать». A tap from the editor returns to the editor. On a wide screen the previously selected one of two notes stays selected. A completed talk-only reply no longer blocks the next draft. |
| [Large text and IME](screens/notebook/rc3-max-editor.png) | Android 17, 320 dp, font 200%, animations off. The first build split the last letter of «Отправить». The corrected editor uses an accessible mic icon. The verb fits on one line above the keyboard. Text survives expansion and return. |
| [PDF search](screens/notebook/search.png) | Android 17, actual Share intent. Five repeated documents produced no duplicates. Two unreadable files and a textless scan were distinguished from no matches. «каштан» opened page 11 of 12. A resize retained it. Swipe reached page 12, page 13 was rejected and 2 opened. Closing restored the search. |
| Health Connect and calendar | Two local test writers inserted 18 and 7 records. Sleep and exercise appeared before Android returned aggregate steps. After checking Android priority and requesting another read, six daily totals ranged from 4,100 to 4,600 with both origins and no double count. Re-reading both providers kept 59 IDs, all substantive values and 15 files. The hidden calendar was absent from the chooser. Both visible calendars retained selection. |

For the capture test, use the four ZIPs described in the [checklist](ANDROID17.md) and run `python3 qa/check_journal.py old.zip upgraded.zip two-notes.zip undone.zip`. The repeated-save check requires the exact fictional text in the checklist. Calendar and Health Connect tests use [two synthetic writers](../qa/writers.sh) and Android's own UI. On reimport a whole-hour sleep value refreshed its `modifiedAt` metadata even though the number was unchanged. This did not occur on installation. Track it with [connection refresh](BACKLOG.md).

## Network, consent and limits

- On the first signed notebook build, real OpenAI requests used a protected test key and synthetic Russian speech from a local synthesizer. The emulator's host microphone was disabled before and after injection. Manual transcription, a corrected prefix plus one continuation, a one-question chat and explicit auto-transcription on Stop worked. The recorded journey reached Today with two approved notes in about 19.5 seconds. Latency varies. Live calls were not repeated on every revision.
- With that key saved, automatic transcription was initially off. Offline failure left a playable clip. Reconnection did not retry. With automatic transcription enabled, Cancel and leaving the foreground kept the network counters unchanged. A signed upgrade retained the protected credential. Removing it reset the opt-in and the setup action reappeared.
- For local flows, forced Android network-accounting polls and per-UID byte comparisons showed no new traffic across the final capture, cancellation, PDF and provider scenarios. One earlier install immediately following a live request saw 40 bytes in each direction. An idle repeat showed no increase. This measurement cannot identify individual network packets. No credentials were found by the local value scan in tracked files, tested packages, examined ZIPs or emulator logs.
- Development builds also exercised denied microphone and notification permissions, missing data, a denied local context, correction of one sleep record, an editable preference, a paused meal suggestion, a mixed question and reminder, denied and approved alarms, undo and interruption after a visit. A precise explicit reminder changed the alarm count from one to two and undo restored one. A missing or ambiguous time did not schedule anything. A bare note after a visit created no task.

No physical foldable, physical microphone, commercial wearable or calendar account, manufacturer notification scheduling, TalkBack session or complete English localization was certified. The live tests used fictional input and do not establish clinical accuracy or food estimates. No unattended runner, signing key in CI or background listening was added.
