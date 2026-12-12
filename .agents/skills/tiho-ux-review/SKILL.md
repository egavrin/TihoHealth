---
name: tiho-ux-review
description: Evaluate a Tiho Android journey on installed builds, measure unaided discovery and recovery, and connect evidence to the release matrix. Use for user-visible changes and release review.
---

# Review a Tiho journey

## Prepare the environment

Read the affected row of [JOURNEYS](../../../docs/JOURNEYS.md) and the conventions in [DESIGN](../../../docs/DESIGN.md). Identify the issue, the exact public APK and the candidate revision. Compare the same fictional situation on both. Use a disposable Android 16 or 17 AVD and an explicit serial from `adb devices -l`. Follow the [Android Emulator QA skill](https://github.com/openai/plugins/blob/main/plugins/test-android-apps/skills/android-emulator-qa/SKILL.md) where available. The [Windows gate](../../../CONTRIBUTING.md#run-the-installed-app-check) covers deterministic interaction separately.

Check a relevant [Android quality guideline](https://developer.android.com/docs/quality-guidelines/core-app-quality) or [Android skill](https://github.com/android/skills) for this particular change. Keep the native Views workflow. For a substantive redesign, compare two visual concepts from ImageGen before choosing a layout. Label them as concepts and compare with actual installed captures at the same size.

## Test discovery separately

Give a person, or an independent agent when authorized, just a goal and fictional inputs. Supply the test environment and safety boundaries. Withhold the checklist, navigation clues, code and annotated screenshots. Never show credentials, real records or personal device screens. A fresh agent is a **simulation**. If independence is unavailable, report a coached check separately.

Possible prompts for the reviewer, to be given individually as needed

- “I prefer Russian. Start using this without a paid account. Later switch to English.”
- “I saw a red tram by the river. Keep that thought. Find it after reopening and ask about my week.”
- “This fictional two-page memo arrived in mail. Leave immediately after sending it to Tiho. Later, find the colour of the folder and show the original page.”

Measure from the first visible frame to a useful result. Record the first attempted action, every wrong turn or unclear phrase, taps including system dialogs, typing and scrolling separately, wall time and what survives restart. Mark automation overhead. A prompted recovery is a failure of unaided discovery. Retain the initial failure when repeating after a fix.

## Inspect and report

Exercise a clean installation and an upgrade. On cover and expanded screens, inspect the open keyboard, larger type, accessible names, touch targets, source links and Back. Interrupt a draft by resizing. Try a relevant denial or interruption, then recover. Confirm whether anything was sent, saved or scheduled, and exactly how often. For hardware use only the specifically authorized test profile and serial. There is no permission here to replace or clear a personal installation.

Before marking a user-facing change ready, add a short report to the [existing journey matrix](../../../docs/JOURNEYS.md) and linked verification record. Include the build hash, fixture, entry, command, expected and observed outcome, discovery measurements, before and after evidence, fix and rerun, and the remaining limits. Keep checks on a device, emulator, live service, simulated service and simulated reviewer distinct.
