# 0.12.0 · candidate verification

**13 December 2026.** Application and installed-check revision `707035aa0abe6b80b2c2b0638cb73d91379f2dad`. The review branch also contains documentation, demo packaging and presentation commits. All Android interactions used fictional records in disposable local emulators. The host checkout is on Windows, with its Linux Android SDK, JDK 17 and Gradle wrapper invoked in WSL. GitHub supplied the queue and published baseline.

[Journey matrix](JOURNEYS.md) · [Before and after](DESIGN.md#from-concept-to-android) · [Film](demo/Tiho-0.12.mp4) · [Interactive demo](demo/README.md) · [Scope of provider access](ASSISTANT.md#what-can-leave-the-device)

## Which builds

| Artifact | Identity and observation | SHA-256 |
| --- | --- | --- |
| [Public v0.11.0](https://github.com/egavrin/TihoHealth/releases/tag/v0.11.0) | Main `7793c47e0860152d13e6b947ed389bf0a2c3a516`. The digest of the installed APK on API 37 matched the GitHub asset. | `e9fdda1c8fa286f37f35e7231217f4fc43f74db1977f11b7f70b2ec03e37e721` |
| Local preview | `app.tiho.health.preview`, Android Debug signer. The delivered APK matched the installed package on API 37 byte for byte. Separate storage and normal networking. | `8c15090354d62ff4c05957ef130fbda1324a0aa941b124bfa86fe75b849d3a3d` |
| Clean release output | `app.tiho.health`, unsigned. Code 14, name 0.12.0, minimum API 36, target 37. Cannot update an existing installation as delivered. | `8fb4f94476bb1a7b8571d81271b61a52cbb6c930eb0de90166577fc622ea58fc` |

No production signing or distribution was performed. The preview is for fictional test data. Separate debug builds for the controlled provider, synthetic live requests, recording and upgrades do not share a data directory with the preview or public app. Package checks found no test transport, fixture token, calendar write or broad storage permission in the two deliverables. A clean build can produce different DEX bytes from an incremental build. The listed release hash is the clean build.

## Installed gates

Commands were run from the worktree. Both emulators were dedicated to this exercise. Use your own disposable emulator serial. See [setup](../CONTRIBUTING.md#run-the-installed-app-check).

```sh
python3 qa/smoke.py --serial emulator-5584
python3 qa/smoke.py --serial emulator-5580 --extended
bash gradlew --offline --max-workers=4 --no-daemon clean assembleDebug lintDebug assembleRelease :app:testDebugUnitTest
```

| Run | Expectation and observation |
| --- | --- |
| API 37 · `20261213T134001745987Z` | Passed. A keyless `RiverWalk2026` draft survived 380 × 820 → 800 × 800 dp, return, Send, Undo, restart and resend. `BlueUmbrella` sent from the search list appeared in the same journal. Back returned to the originating list. |
| API 36 · `20261213T134044135201Z` | Passed. Also checked 320 dp, 200% text, Russian and English, text PDFs, precise pages, a missing passage, an illustrated cover, duplicate prevention and cancelled deletion. The initial local sequence made zero provider calls. The separate loopback fixture then counted 16 controlled requests across follow-ups, adverse responses, priority changes and reminders. No paid key in the fixture. |
| Clean build after both gates | Successful in 2m 42s. 94 actionable tasks. Lint reported 0 errors and 152 warnings, including 102 UseKtx and 26 ApplySharedPref. The viewer's single and double tap callbacks delegate to performClick. TalkBack was not exercised. The unit-test task reported NO-SOURCE. The installed runs provide the behavior evidence. |

Each gate writes its own revision, command, observed labels, APK digest and captures under `build/smoke/<UTC timestamp>/`. They were copied outside the build before clean. The local evidence archive contains both reports. [Transport](../qa/study.gradle) · [Assertions](../qa/agent_gate.py) · [Fictional replies](../qa/provider.py).

To build the isolated preview use `bash gradlew --offline --max-workers=4 --no-daemon -I qa/preview.gradle :app:assembleDebug`. Confirm the suffix before installing. The release manifest and dependencies did not change. The standalone HTML packager has a separate [check](demo/README.md#check-and-package).

## Finding the first action

The observer was a deterministic accessibility-label simulation. It received the goal and sample words, without the tap path or screen coordinates. It ranked visible controls by literal word overlap, normalized for label length. This measures discoverable labels. It cannot judge the visual emphasis, dexterity or understanding of a person. Timing includes input and hierarchy inspection. No independent human or fresh model participant took part in this pass.

| Revision and goal | First action, wrong turns and observed result |
| --- | --- |
| `5bbd869` · save “Morning ferry” | **Ask or leave a note**, then Send. Two taps, 15.75 s, no wrong tap. The note survived a cold launch. A new search goal stalled because the icon said Timeline. |
| `bb32036` · recover “Morning” | **Search journal**, then Search entries. Two taps, 9.54 s, no wrong tap. A duplicate search heading was removed in a later pass. |
| `707035a` · save “Harbor ferry”, restart, find “Harbor” | **Ask or leave a note**, then Send. Two taps, 9.36 s. The note was visible after restart. **Search journal**, then Search entries. Two taps, 7.87 s. No wrong tap or duplicate. The starting point was the ready journal, excluding setup. |

The exact public APK and the final preview also received the same two notes. Compare [cover](screens/conversation/before-cover.webp) and [expanded](screens/conversation/before-expanded.webp). A denied mic left [typing available](screens/conversation/draft.webp). The preview held text and an actual microphone draft across resizes and a cold start. Send, undo, send and another restart produced one searchable recording. The host mic was disabled.

## Actual requests with synthetic inputs

A test-only host bridge allowed listed synthetic inputs and supplied the provider credential outside Android. The normal preview has no bridge. These examples check the installed flow with real responses. They cannot establish accuracy, latency on another network, charges for a different project, or clinical validity.

- [Russian speech](screens/conversation/speech-ru.webp) at `707035a` used a stock synthetic voice and the emulator's microphone input. Two clipped local takes were discarded before upload. The reviewed 7.68 s recording included silence. “Хочу записаться на плановый приём” returned in 2.138 s, equivalent after case, punctuation and е/ё normalization. A question about which specialist followed in 2.651 s. Restart retained one original, playback, correction and the answer. No appointment or reminder was created.
- [English speech and reminder](screens/conversation/note.webp) used “Remind me tomorrow at nine in the morning to call the clinic.” Transcription took 1.783 s and the reply 3.052 s. An early preview repeated the title and required a form. The revised one showed 14 December, 09:00 and a direct approval. [Why now](screens/conversation/reminder.webp) showed the note. Edit and cancel, notification denial, undo, grant and re-approval left one linked task after restart. Scheduled state is distinct from OS delivery.
- The [two-page guide](../qa/samples/harbor.pdf) arrived from Android Share. A live summary took 2.953 s. “What should I bring?” took 3.661 s and led to [the blue folder on page 2](screens/conversation/source.webp). A Russian question opened the same page. A file turn used only the chosen document and the current question.
- An earlier series of 24 bounded Responses requests used 35,791 reported tokens, including tool continuations. It exercised Russian follow-ups, a quiet note, a changed plan, memory correction and recall, a [seven-day chart](screens/conversation/week.webp), missing sleep evidence, a mixed note and [a fictional meal](screens/conversation/food.webp). A half-portion correction changed one estimate from 350–550 to 175–275 kcal after approval. No nutritional accuracy is inferred from this example.
- Across these series the host recorded 28 Responses calls and two transcriptions. Speech synthesis for the film and test phrases was separate. The numbers are observations, not automatic recurring usage. See the [bounds](ASSISTANT.md#what-can-leave-the-device).

## Additional installed probes

These targeted checks span development builds. Only the final gates and preview observations above are attributed to the exact candidate. The host logs for each series include the installed binary hash. When a working tree was still being edited, the recorded Git base alone does not identify an intermediate binary.

| Case | Expected and observed |
| --- | --- |
| Reader after repeated resizing | Search for “Что взять с собой” in a conversation containing a chart, a summary on page 1, an answer on page 2 and a later photo. At `6c24dc7`, two cycles displaced the message by 378.75 dp and enlargement opened page 1. At `707035a`, four cycles and the full reader passed 10/10 checkpoints. Expanded offset was 0 dp, compact offset 19.58 dp, tolerance 36 dp. A later intentional scroll established a new anchor. [Before and after](screens/conversation/reader.webp). |
| Withheld information and failures | The fixture rejected an invented source, page 80 of a short guide, an unapproved tool and an out-of-range calendar slot. A cancelled late answer and an HTTP 503 kept the original. Reopening did not replay a paid turn. A single-file disclosure cancelled with zero new requests. Revoking later access retained the local summary. A public lookup sent only the edited query to a fixture. No live web search. |
| Share a scan and leave | A separate sender shared an image-only PDF. The app continued while away, opened [the original page](screens/conversation/scanned.webp) and reused it on a second share. OCR and the reply used fixtures. Local PDF reading, sharing, indexing and rendering ran on Android. |
| Waiting for a result | Choose one of two plausible visits tomorrow. Link the expected letter and its original. [The preview](screens/conversation/care.webp) used only those three records. Cancelling did not close the waiting item. Unlinking withdrew the suggestion immediately and after restart. |
| Routine and plans | With allowed routine sources, choosing a lunch priority produced [a linked meal suggestion](screens/conversation/goal.webp) without a chat prompt. The transport fixture checked the fields. Changing the source withdrew it after restart. Saving a plan kept one consumed meal. A duplicate suggestion observed earlier was fixed and retested. Two booking intentions could be withdrawn separately. |
| Calendar, steps and check-ins | Deny, grant, select calendars, move the same event from 10:00 to 17:00. One visit remained. Classification used fictional titles and a fixture. A local Health Connect writer supplied four days out of seven. After Android produced aggregates, the UI read 3,775 steps on average and showed the gaps. Revocation removed the values. Check-ins of 3 and 4 in one minute survived restart and displayed 3.5 for that day. |
| Media and memory | A photo draft survived resize and restart. An actual QR image linked to a fictional meal. A preference entered memory only after confirmation. Changing the stored wording from morning to evening changed the live follow-up after a cold start. Camera optics and scanning a retail product were not checked. |
| In-place migration | API 37, same isolated package and test signer, archived 0.11.0 → candidate development build. SHA-256 of the records and PDF remained identical. Reminder, draft, memory and dummy key survived. Automatic replies stayed off. On API 36 the original and the distinct edited text from an unfinished review were recoverable through two starts without another journal entry. No production-signed upgrade in this pass. |

## Presentation and limits

The [film](demo/Tiho-0.12.mp4) is 58.17 s, 1920 × 1080, with an English audio mix and [captions](demo/Tiho-0.12.vtt). Native emulator recordings were cut for time. Framing, typography outside the device, transitions and separately recorded stock speech are editorial. The chart mock and illustrative clinic map are [design material](DESIGN.md), absent from the filmed workflow.

The [offline demo](demo/README.md) uses captured screens and fictional choices. Windows Edge 160 with Playwright 1.62.1 ran 38 checks per viewport at 1440 × 940, 1024 × 768, 390 × 844 and 320 × 720. The small-screen primary action initially fell below the fold. After adjustment, the route, audio, Back, reset, both languages, original and expanded page passed. The run had zero external requests, missing images, browser errors or warnings. It neither requested permissions nor ran a model.

No physical phone was attached. Physical hinge, microphone quality, TalkBack order, camera, manufacturer background behavior, alarm delivery, account-specific sync, long-term reminder delivery, actual web results, live scan OCR and an update over the production-signed package remain unverified. Use the [hardware checklist](ANDROID17.md) and [ranked queue](BACKLOG.md). The [0.11 report](VERIFICATION-0.11.md) describes earlier signed checks only.
