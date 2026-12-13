# Android 16 and 17 verification · 0.12.0 candidate

Start with the [local installed-app gate](../CONTRIBUTING.md#run-the-installed-app-check), [current results](VERIFICATION-0.12.md) and [journey matrix](JOURNEYS.md). Historical cases below use the labels and assumptions from the versions in their headings. Use disposable SDK emulators with an explicit serial and only synthetic data. Keep readable exports private.

1. **Installation and language.** Open a fresh installation in both supported system languages. Choose Start without AI and open the composer from the journal. Connect a key, cancel, reject a fake key, lose connectivity, then restart with an unsent message. Switch English, Russian and System in Settings. Check stored words, source labels, calendar and notification copy. The key field and private exports never appear in test evidence.
2. **Reach and return.** From each main destination tap the mic once with permission and cancel. Deny the mic and type. Start a draft, resize from 380 × 820 to 800 × 800 dp and back, open the keyboard at 165% and 200%, then force-stop and reopen. Verify one Send, an Undo and a second Send. Check the actual count with Search journal and an export. A forced stop during capture can lose a segment the recorder has not finalized.
3. **Voice.** Inject fictional speech with the host mic disconnected. Compare local replay, manual transcription and Transcribe on Stop. Interrupt the network, retry and cancel. Correct the words, save a correction locally, then request a new answer. A plain Send requires no separate fact review. One original must play. An approved task needs its own time. Backgrounding alone must not transcribe.
4. **Files.** Attach the [guide](../qa/samples/harbor.pdf), send it through Android Share and leave. Reopen, ask for the folder and the room, then ask about a telescope. Read pages 2 and 1, a gap and an earlier turn. Repeat with the [Russian guide](../qa/samples/mayak.pdf), [illustrated cover](../qa/samples/island.pdf), a synthetic scan, a locked PDF and a long file. Check progress, interrupted review, cancellation, no key, no network, one explicit cloud read and a duplicate. Verify exactly one original per distinct file. Do not pay to process earlier or unrelated files.
5. **Sources.** Use the [writer and calendar fixtures](SOURCES.md). Inspect a missing step total, partial grants and a move of the same event. Check a second refresh and revoke access. Check the scheduled read separately with Tiho in the background and enough time for Android to run it. Never equate a foreground refresh with a completed periodic job.
6. **Next action.** Give the same waiting item two plausible visits. Link only one and confirm exactly that PDF appears beside tomorrow’s appointment. Opening and closing a brief must not change records. Move, cancel, unlink and revoke access. Repeat the meal and reminder checks in [Care](CARE.md) and the [matrix](JOURNEYS.md). Test dismissal, pause, withdrawal and the same-day priority. Verify alarms separately from scheduled records.
7. **Upgrade.** For a separately authorized signed test, start from the signed 0.11.0 APK and create a future reminder and a waiting item. Rehearse locally first with the same isolated ID and test signer on both builds. Keep a saved note, file, unsent text or voice, local preference and a test key. Export before and after an in-place install with the same signer. Compare using `python3 qa/check_log.py after.zip --before before.zip` and inspect drafts, key state, linked sources and OS alarms separately. See the [trusted update rehearsal](RELEASE.md) for corrupt assets and confirmation paths.

Run an additional [uncoached pass](../.agents/skills/tiho-ux-review/SKILL.md). Check the actual screen in compact and expanded layouts, including a folded draft with the keyboard visible. Emulator resizing cannot establish a hinge posture, hardware audio route, TalkBack navigation or manufacturer alarm delivery.

# Android 16 and 17 verification · 0.10.0

Use [the local installed-app check](../CONTRIBUTING.md#run-the-installed-app-check). Check the [recorded results and limits](VERIFICATION-0.10.md). Older sections below are historical regression cases. Use the tag in their heading for old control names.

1. On a disposable installation of 0.9.0 create a future visit with an alarm, a source-linked waiting item and an accepted PDF. Add four sleep entries, a local memory hint and both audio and typed drafts. Export a ZIP. Upgrade in place to the signed new APK, with networking off. Check settings, attachments, date, alarm, memory, playback and typed words before editing anything. Export again.
2. From each main screen open the mic and cancel. In Timeline leave a text draft, start voice from the bottom bar and cancel. Expect the filtered list, then the same draft. Start voice inside the editor and cancel. Expect the editor instead. Deny the microphone and keep the text path. Leave the foreground during a recording and verify the mic stops without upload.
3. Add the fictional text «Гулял у реки. Обед пропустил. Пришёл бланк.» to the draft. Correct «реки» to «причала», deselect lunch, fold and unfold. Tap save twice quickly. Expect two notes once and no change to waiting items. Export, undo and export again. From the project root run the following against your four fictional exports.

```sh
python3 qa/check_journal.py old.zip upgraded.zip two-notes.zip undone.zip
```

4. Ask about a week with four recorded nights, then an empty one. Inspect dates, gaps, source corrections and hidden sections. Ask to talk without saving. Combine a question and a reminder. A missing time is a question, an exact future time is an actionable preview. Cancel and compare scheduled alarm IDs and times. Approve once, then undo.
5. Use an isolated synthetic audio source only. Check no key, manual opt-in, rejected permission, unavailable network, explicit retry, cancellation and no automatic retry after a connection returns. For a consented test, verify automatic transcription only on a deliberate stop, then turn it off and remove the test key. Never commit a key, audio from a person, raw request or private export.
6. Share original, duplicate, unreadable, scanned and multipage PDFs. Search a term on page eleven, open the match, resize, swipe and jump by number. Expect an honest partial-result notice. Recheck the photo, food, calendar and Health Connect workflows below as affected.

# Android 16 and 17 verification · 0.9.0

Upgrade from signed 0.8.0 with a text-only meal, a visit alarm, an attachment and a waiting task. Check IDs, dates, attachment digests and the alarm after installation. Offline, enter 180–220 kcal, 12.5 g protein, 0 g fat and no carbohydrate value. Correct a reversed range. Choose half, then repeat the meal. Expect 180–220 kcal, 12.5 g protein, 0 g fat and unknown carbohydrate in total. Move one entry to yesterday and confirm both days. Edit, clear and delete a repeated meal without modifying its original.

With a fictional label listing 110 kcal and 4 / 3 / 17 g per 100 g, check a 200 g portion and a half portion. The unapproved photo must stay out of the totals. Reopen the draft, save and verify a single record with unchanged photo bytes. Repeat an attached QR offline. Test voice, text with partial nutrition, no key, explicit transmission only and ZIP contents. Check the day total in [Meals](ASSISTANT.md#meals).

Test narrowing an unfolded window with a partially filled editor. Check both directions on an open meal list, results list and chart. Width-dependent views measure their own available space. The activity handles orientation, screen size, smallest width and screen layout in place. Density, theme, language changes and process death are separate lifecycle cases. See [Android configuration changes](https://developer.android.com/guide/topics/resources/runtime-changes).

# Android 16 and 17 verification · 0.8.0

Start from a signed 0.7.0 with fictional calendar entries. Include one timed visit on the 14th, a date-only manual record, declined and cancelled events, hidden and out-of-range sources and a series. Move the first visit to the 16th in the same provider. Verify a single refresh keeps the same local ID, updates its time and replaces its alarm. Run the search again. Confirm no unrelated events, locations or descriptions in the ZIP. Preserve local corrections, individual deletions, completed visits and links. Check a missing event without inferring its cancellation.

Check a manual visit with time, reminder lead, no clock and no reminder. Inspect the receiving calendar intent with a test-only handler. Verify UTC boundaries for the whole-day event, one exact instant for a timed visit, and no personal note. Test arrival, neutral wording and tap destination of a notification. In two time zones compare the displayed day and alarm epoch before and after a zone switch. After force-stop reopen the app. Test a narrow, expanded and folded-back care section. See [calendar sources](SOURCES.md) and [visit times](CARE.md).

# Android 16 and 17 verification · 0.7.0

Upgrade the signed 0.6.0 APK without clearing data. Check a waiting task, its transcript and an existing visit reminder. Share two fictional documents and link just one to a task. Keep the original, the new result and task state distinct. Restart, open both sources, remove the link, attach it again, complete and reopen the task. Delete the attached document and verify the original message and task remain. Check the exported IDs and hashes. See [care history](CARE.md).

Check the first action with a visit tomorrow, an unconfirmed past visit, waiting tasks and a more distant appointment. Exercise a seven-day gap. Compare two periods including a manual override, a measured zero, a missing day, repeated self-ratings, future records, equal values and sparse pairs. Verify the daily sources. Resize the same open section between narrow and wide, without a navigation tap. Exercise diary search and scrolling on a large fictional history. Report device, app variant and the exact fixture separately from real provider data. See [observations](ASSISTANT.md).

# Android 16 and 17 verification · 0.6.0

Use fictional inputs only. Install 0.6.0 over a signed 0.5.0 with an unfinished message, a saved preference, a document and an active reminder. Check [assistant behavior](ASSISTANT.md). The old message belongs to the chat only. Save a meal and check chat text and preferences survive. Automatic inclusion of preferences is off initially.

1. In airplane mode try “Мои анализы”, “Моя неделя” and “Запомни, что мне удобны списки”. Check duplicate handling, editing, deletion and startup without a key.
2. Enable memory, omit both memory and prior messages, enter a draft, resize and relaunch. Verify that the omission and unsent text survive. Compare a narrow and expanded layout.
3. On an opted-in test device speak a fictional Russian note. Cancel recording once, then send a fresh recording. Check the transcript, suggested records and lack of an invented deadline. Only the review action can approve a record.
4. Ask a follow-up with and without selected context, start a new chat, resume the previous one, then clear it. Exercise a transport failure without losing the draft. Export the diary and check that private chat markers, key and preferences are absent. Revoke the key and restart.
5. Repeat the share and appointment checks below. Test actual hardware separately.

# Android 16 and 17 verification · 0.5.0

Install the signed APK over 0.4.0. Verify a pre-existing visit, reminder and older brief. Use fictional documents only. From Android Sharesheet share a PDF with two text rows, a scan, a two-file group and a repeat. Cover cold and warm launches, offline mode, unknown sender, cancellation and an unreadable attachment. Verify no additional storage permission. Confirm that only accepted values appear after restart, a manually edited value survives a window resize, a birthday is never used as the measurement date, and the selected source is the correct file. Verify exported links and removal. Use [document behavior](LABS.md) as the checklist. Physical folding and third-party mail apps require device testing.

# Android 16 and 17 verification · 0.4.0

Build with `bash gradlew --no-daemon assembleDebug lintDebug assembleRelease`. Install the signed release over 0.3.1 with `adb install --no-incremental -r Tiho-0.4.0.apk`. Check that previous notes and alarms survive. On API 36 exercise voice, gallery, local code matching and PDF review using synthetic fixtures. On API 37 check wide layout and camera handoff without a key. See [assistant](ASSISTANT.md) for expected behavior.

# Android 16 and 17 verification · 0.3.0

The minimum is Android 16 (API 36). Compile and target Android 17 (API 37).
Use JDK 17, Android Gradle Plugin 9.1.1, Gradle 9.3.1 and the stable Health
Connect 1.1.0 client. The older release and its historical test report remain
available under the v0.2.0 tag.

## Build and compatibility

```sh
sdkmanager "platforms;android-37.0" "build-tools;36.0.0" "platform-tools"
bash gradlew --no-daemon assembleDebug lintDebug assembleRelease
aapt dump badging Tiho-0.3.0.apk
apksigner verify --verbose --print-certs Tiho-0.3.0.apk
```

Use disposable guests with synthetic records only. Select each with
ANDROID_SERIAL. Use matching test signatures for both builds or download
the two signed release assets. Never request a release key from a contributor.

1. On API 35 run `adb install --no-incremental -r Tiho-0.3.0.apk` with 0.2.0
   already installed. Expect INSTALL_FAILED_OLDER_SDK, leaving 0.2.0 intact.
2. On API 36 install 0.2.0. Create a fictional check-in and a future visit.
   Inspect `adb shell dumpsys alarm` for the app's ReminderReceiver. Install
   0.3.0 with -r, then check the timeline and alarm. Check for updates from
   Settings. A current version should not download itself.
3. On API 37 install 0.3.0. Launch with
   `adb shell am start -n app.tiho.health/.MainActivity`. Test narrow and wide
   layouts using `adb shell wm size 2100x2100` and `adb shell wm size reset`.
   Use `bash qa/writers.sh` on an isolated emulator for duplicate sources.
   Open Health Connect from Settings, grant the three read permissions and
   compare daily totals to the Android data sources screen.

## Everyday flows

- Tap 4 then 3 on Today. Expect a single quick score of 3, independent of other journal entries.
  Save a meal, then tap My meals and its name. Expect one new copy for today.
  Use the date picker to move a fictional appointment.
- In two visible calendars create a dentist appointment, «Приём у кардиолога»,
  a team meeting and a birthday. Add a hidden calendar and a visit 45 days away.
  Confirm the default search. Expect just the first two visits. Repeat with one tap.
  Verify no duplicates. Complete one, refresh and confirm it stays done.
  Bulk cleanup should leave manual, completed and edited visits intact.
  Revoke calendar access, decline a request and check that manual visits still work.
- With a fictional recap open, start a draft without a key. Cancel connection
  and verify the text survives. A failed check must leave the masked field available
  for retry. A successful one must still ask for consent before sending a draft.
  Never publish credentials or screenshots of a populated key field.

## Optional live test

Skip this section unless the credential owner explicitly authorizes paid
requests. Never use a real medical record. Enter a dedicated credential in
the app's masked field, never in code, CI, screenshots or command arguments.
Use a disposable phone or emulator. No development key belongs in the APK.

- Record the fictional phrase «Врач попросил записаться на повторный приём
  после получения результата. Срок не указан». Test with a short synthetic
  recording and a second voice. Live recognition is nondeterministic. Compare
  the words, condition and absence of a deadline, not punctuation.
- Write a separate observation before requesting transcription. Inspect the
  audio consent dialog. Cancel a returned transcript and check the observation
  remains unchanged. On a second pass edit the transcript and append it to
  the observation. Listen to the local recording before accepting the words.
- Attach a synthetic instruction sheet with an illegible date. Verify the photo
  opt-in is off initially. Generate a text-only draft first, cancel, then
  explicitly include the photo and try again. Review the source, uncertainty
  and lack of an invented deadline. Only approval should add a waiting task.
- Follow the link from the task to the original source. Open the attachment
  and play audio inside the app. Export a ZIP to a private test directory and
  verify that it contains only records and approved attachments.
- Remove the credential, restart and confirm the disconnected state. Destroy
  the disposable profile. Do not attach raw logs, API responses or exports to
  public issues. Report any inaccuracies separately from transport failures.
