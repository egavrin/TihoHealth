# Tiho 0.11 · work plan and journey matrix

This is the single working plan. Update the status and evidence in the same change as the behavior. Only use **missing**, **partial**, **implemented**, **verified on emulator** or **verified on phone**. A working control alone is insufficient. Run each complete goal from the indicated start, then interrupt it and come back.

## Baseline and sequence

The public [0.10.0 APK](https://github.com/egavrin/TihoHealth/releases/tag/v0.10.0) has SHA-256 `1a7402d01c957585fee5c8714cbbf4bc83fc0c31d4a7937dd66d4c1891009430`. Main and tag match `0d67325`. Its [earlier checks](VERIFICATION-0.10.md) include signed upgrades. For this pass we installed it on two fresh local emulators, API 36 at 380 × 820 dp and API 37 at 800 × 800 dp. The API 37 AVD initially misidentified its own image. Setting its actual android-37.0 target fixed a system graphics crash before the app ran. All fixtures are fictional.

1. Reproduce the starting journeys, review [native design](DESIGN.md) and compare two new studies. Define black-box checks before application changes.
2. Deliver a durable first minute and return to the original screen. Verify on a clean installation before extending to files and connections.
3. Add document processing, automatic source refresh and grounded follow-ups. Prove cancellation, source invalidation, permission changes and recovery.
4. Measure discoverability separately, fix defects and repeat. Finish the update path, signed migration, recording, offline demo and release checks.

## Journeys

| Issue and goal | Start and 0.10 behavior | Target and acceptance test | Status for this pass | Evidence |
| --- | --- | --- | --- | --- |
| #1, #12 · Get started | [Launcher](screens/log/before-launch.png) on an English system opens Russian Today. [Settings](screens/log/before-settings.png) starts with priorities. | See language and immediate offline/AI choices. Save without a key. Switch system, English and Russian after restarting. Skip or replay the welcome. Failed key setup returns to the same draft. | missing | [Cover](screens/log/before-launch.png) · [expanded](screens/log/before-wide.png) |
| #4, #10, #12 · Leave a thought | From Timeline the Write button opens a separate editor. Send leaves the red tram note in a short conversation only. Timeline cannot find it. | Enter “I saw a red tram” and Send once. See it immediately and in search after restarting. Follow up in the same place. Back returns to the prior list and filter. Undo affects just this save. | partial | [After Send](screens/log/before-sent.png) |
| #4, #8 · Speak and correct | Mic is reachable from four destinations. An earlier recording can be replayed. The reviewed path has multiple save choices. | Deny mic, type instead. Grant permission, start in one tap, stop, correct and send. Fold mid-draft. Disconnect, cancel or edit while waiting. Protect every original from late results and double taps. Select two of three derived notes and undo. | partial | [Denied permission](screens/log/before-denied.png) · [prior audio](VERIFICATION-0.10.md) |
| #11 · Leave a PDF and return | Share opens [a receipt](screens/log/before-share-cover.png) or [modal review](screens/log/before-pdf-wide.png). Search finds a term on page 11. | Share a text PDF and scan, leave immediately, reopen. Find exactly one copy and one result per document. Ask a question and open the cited page. Retry a failed read, cancel another, check disabled cloud and unrelated data. | partial | [Search](screens/log/before-pdf-index.png) |
| #3, #8 · See fresh signals | Settings requires manual reads. Existing calendar reconciliation handles moved occurrences. | Enable sources independently. Add a session, delay totals and move a visit. Return to one updated event, one alarm and dated evidence. Re-reading changes nothing. Revoke one source and keep the other. | partial | [Source baseline](SOURCES.md) |
| #8 · Prepare for care | A result links to a waiting task. Choosing its upcoming visit is missing. | With two plausible visits choose one explicitly. Link its waiting result, open the exact PDF from tomorrow's proposal and preview the brief without writing. Dismiss, move, unlink or cancel and check again. Waiting stays open. | missing | [Prior care paths](CARE.md) |
| #8 · Keep a routine | A previously saved meal can be suggested with a nutrition priority. | Choose lunch preparation, see a relevant saved meal and why. Edit, dismiss or pause. Change the goal or remove the meal and observe silence. No automatic meal or calendar write. | partial | [Prior memory](ASSISTANT.md) |
| #8 · Follow through | Explicit reminder drafts exist. Unscheduled requests need a durable source. | Say a clinician asked for a test. Return to a source-linked offer, choose the missing time and approve once. Cancel another. A reflection alone creates no task. | partial | [Prior capture](VERIFICATION-0.10.md) |
| #2, #5 · Upgrade | The updater renders Markdown and requires a manual download. | Preserve separate literal and Markdown bullets on a small screen. Opt in to a trusted stable download. Cancel, resume, reject a corrupt APK, verify signature, upgrade and check media, memory, drafts and alarms. | partial | [Release checklist](RELEASE.md) |
| #6, #13 · Verify unaided | The existing fast gate knows the Russian button labels. | Prove a deliberately wrong expectation fails and the real path succeeds. A separate reviewer gets only goals and fixtures. Record first action, wrong turns, taps, time and persistence. | partial | [Gate](../CONTRIBUTING.md) |
| #7, #9 · Discover Tiho | English README, Russian launcher and release copy. | Identify the app at launch and in Share. Follow the Android download and first-use instructions at phone and desktop widths. Play a 45–60 s recording and try an offline, clearly labelled demo. | partial | [Existing design](DESIGN.md) |

## Invariants when exercising these paths

- A submitted thought has a stable original. An inferred label, a manually approved record and a reminder have different effects. “I just wanted to talk” produces no task. “I slept poorly” supplies no duration. “The result arrived” identifies no visit.
- “When did I last sleep well?” can show a dated duration and its source, or a gap. “How was the week?” exposes coverage, missing days and correction. Changing a goal or removing memory must change a later suggestion.
- Interrupted recording stops in the foreground. A draft, selection, scroll position and document page survive resize. A repeated callback, delivery or tap has no second effect.
- Cloud review applies only to the intended document. Imported instructions cannot trigger actions. No unrelated history travels with a question. Existing exclusions and revoked permissions win.
- A hardware check needs a distinct QA install, a specifically addressed authorized device and synthetic data. Record the actual environment with every result.
