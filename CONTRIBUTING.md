# Contributing to Tiho

Use the [open issues](https://github.com/egavrin/TihoHealth/issues) and [pull requests](https://github.com/egavrin/TihoHealth/pulls) to find related work before starting. The [ranked backlog](docs/BACKLOG.md) gives context. For an automated maintenance run, take one owner-approved issue labelled `agent-ready`. With no eligible issue, stop. Contributors can agree on a new scope through a bug report or proposal.

## Start with a reproducible story

Install the [latest signed APK](https://github.com/egavrin/TihoHealth/releases/latest) on a disposable emulator. Record the entry point, synthetic inputs, current result, intended result and the most important cancellation or failure. Check how a relevant product or Android itself handles this problem. Link the source and explain the decision. See [journeys](docs/JOURNEYS.md) and [design](docs/DESIGN.md).

Use a local branch from current main. Prefer the existing flow and remove code your change makes redundant. Explain any new dependency, permission, storage change or network destination. Never share real records, screenshots with private information, API keys, signing files or unfiltered logs. Report vulnerabilities [privately](SECURITY.md).

Use the [Tiho UX review skill](.agents/skills/tiho-ux-review/SKILL.md) for a separate uncoached pass on user-facing changes. Include who reviewed, the first move, wrong turns, taps, time, recovery and what survived a restart. Label simulated participants explicitly. Report all limitations in the existing [journey matrix](docs/JOURNEYS.md).

## Run the installed app check

Install JDK 17, Python 3.10+, Android SDK platform 37.0, Build Tools 36.0.0, platform-tools and a disposable API 36 or 37 emulator. Set `ANDROID_HOME` and put `adb`, Java and Git on PATH. Start the emulator and use its serial from `adb devices`. Run from the repository root in Windows PowerShell.

```powershell
py -3 qa/smoke.py --serial emulator-5554
```

In a local WSL checkout use `python3 qa/smoke.py --serial emulator-5554` with the Linux SDK. The command builds a separate debug application with [an init script](qa/smoke.gradle). It refuses a physical device or an existing smoke installation. It temporarily resizes the emulator, enters a fictional note in the shared composer, expands, returns, saves, undoes, restarts and saves again. It sends a second message from search, then checks the original return path. It restores the size and removes its own installation. A missing expected result exits nonzero. Find the report, build log and screenshots in `build/smoke/<UTC timestamp>/`. Copy evidence outside build directories before running clean.

For composer, source, suggestion or release changes, also run `py -3 qa/smoke.py --serial emulator-5554 --extended`. At the standard font scale the extended run first checks the one-line name and both 48 dp setup choices on a 320 × 720 dp screen. It also changes text to 200% on this disposable emulator, checks the Russian title and actions and restores the original font setting in a finally block. Repeat manually with the keyboard and TalkBack. The run uses the stock Android Files picker, queries a [fictional guide](qa/samples/harbor.pdf), opens the original pages, checks a missing answer, revisits an earlier turn after restart, and inspects an opt-in suggestion. It switches languages, withdraws one intention at a time, checks an [illustrated cover](qa/samples/island.pdf) and cancels a removal. Run on a fresh disposable AVD with Files at Recent or Downloads. The script removes only its temporary media row and its isolated smoke package. The [Russian version](qa/samples/mayak.pdf) is available for the separate first-use pass.

The fast path is keyless. The extended path first checks that offline capture and PDF search made zero provider calls. It then uses a [loopback fixture](qa/provider.py) only in the [test application](qa/study.gradle), through an emulator reverse port. The [installed contracts](qa/agent_gate.py) cover consent, errors, cancellation, stale suggestions, source access, priority changes and explicit reminder approval. Never substitute a working API key. A fixture can test what the app sends and accepts, but cannot establish model quality, signed migration, physical audio or keyboard accessibility. Test those separately when affected. Keep personal devices out of this workflow.

For a local manual preview, build with `bash gradlew --no-daemon -I qa/preview.gradle :app:assembleDebug` or the corresponding Gradle wrapper on Windows. Check that the package is `app.tiho.health.preview` before installing on a disposable test profile. It has an independent data directory and a debug signer. It uses the normal client. Stick to fictional records and leave the key unset for local testing. Keep preview packages out of releases.

## Full build and workflow evidence

```powershell
.\gradlew.bat --no-daemon clean assembleDebug lintDebug assembleRelease
```

In WSL run `bash gradlew --no-daemon clean assembleDebug lintDebug assembleRelease`. This restores the ordinary debug variant after the isolated smoke build. The release output is unsigned. Ordinary debug and signed releases share an application ID and use different signers. Use separate installations. Do not uninstall a real app to resolve a signing mismatch.

Re-run the triggering story on an installed build, including denial, interrupted input, restart and offline behavior as relevant. For navigation or layout, exercise cover and expanded windows, switch while editing, inspect the keyboard and increase the font size. For migrations verify IDs, original files, settings and alarms across an in-place upgrade. [Checklist](docs/ANDROID17.md) · [Latest evidence](docs/VERIFICATION-0.12.md) · [Provider fixtures](docs/SOURCES.md).

## Submit the change

1. Compare the final diff to the issue. Check reused and removed paths, unrelated edits, privacy, permissions, dependencies and lifecycle effects. Update the relevant guides.
2. Open one draft PR linked to the issue. Give the revision, exact commands, synthetic inputs, expected and observed outcomes, before/after captures or a reproduction test and explicit gaps. Separate emulator results from device results. Put other work in the backlog and check for new issues or conflicting PRs.
3. Flag security, deletion, scheduling, migration and signing risks for maintainer review. Keep signing and publication in a [separate local release run](docs/RELEASE.md). CI verifies the build with read-only repository permissions. It receives no release credentials.
