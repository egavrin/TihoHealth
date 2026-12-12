# Product queue

[Open issues](https://github.com/egavrin/TihoHealth/issues) are the working queue. The order below is the proposed priority for a maintainer. It does not grant a label or release authority. An automatic run selects one owner-approved [agent-ready issue](https://github.com/egavrin/TihoHealth/issues?q=is%3Aissue+is%3Aopen+label%3Aagent-ready) without an overlapping PR. Check reported behavior on the latest APK first. New privacy or data-loss regressions take priority.

## Next three

1. **[Keep connections current after one setup · #3](https://github.com/egavrin/TihoHealth/issues/3).** Reads are manual today. Delayed step totals and repeated permission screens make it easy to miss a change. See [source rules](SOURCES.md) and [Android aggregation](https://developer.android.com/health-and-fitness/health-connect/aggregate-data). **Accept** when a person enables refresh once, moves a synthetic visit and adds overlapping steps from two sources, then sees one updated visit, one correct alarm and one daily total without repeating setup. Repeating an unchanged import must also preserve the change date of a seven-hour sleep session. Revoke access and verify no further read.
2. **[A useful first minute · #1](https://github.com/egavrin/TihoHealth/issues/1).** The current app starts in Russian, and key setup can be hard to find. See the [entry story](JOURNEYS.md) and [voice reference](https://dayoneapp.com/guides/tips-and-tutorials/audio-recording/). **Accept** when a person starting offline can choose a supported language, skip all optional setup, keep a voice or text note and later find the cost and contents of a transcription request without losing the draft.
3. **[One well-supported follow-up · #8](https://github.com/egavrin/TihoHealth/issues/8).** Start with the [existing visit and document links](CARE.md) and [one recent change](https://support.ouraring.com/hc/en-us/articles/42987005571859-How-to-Use-the-Oura-App). **Accept** when two visits could match an incoming PDF and the person can inspect both originals, link one or dismiss, see no automatic completion and get no repeat prompt on reopening. Keep further proposals separately scoped.

## Other reports to verify

| Source | One user-visible acceptance check |
|---|---|
| [Update list spacing · #2](https://github.com/egavrin/TihoHealth/issues/2) | Load the reported release body in the installed updater. Tight and loose lists each have one readable item per line at both widths. Links and download controls remain reachable. |
| [Update convenience · #5](https://github.com/egavrin/TihoHealth/issues/5) | With separate opt-in, fetch one stable signed package and resume after the system permission step. A cancelled installation leaves the old data intact. With opt-in off, no automatic download occurs. |
| [Contributor checks · #6](https://github.com/egavrin/TihoHealth/issues/6) | Run the [local gate](../CONTRIBUTING.md) from a fresh Windows checkout. A broken return action must fail with useful evidence. The signed app must be unchanged. |
| [First impression on GitHub · #7](https://github.com/egavrin/TihoHealth/issues/7) | From phone and desktop, find the official download, read the first offline step even with images disabled and complete it on a clean installation. |
| [International identity · #9](https://github.com/egavrin/TihoHealth/issues/9) | Test whether a reader can find the correct package by a spoken name and recognize it in Android Share. Keep the existing app ID and update path. |
| [Physical foldable and accessibility](DESIGN.md) | With TalkBack and large text on a real foldable, switch displays during a draft, read the missing nights, cancel and return to the same filtered list. Verify a timed alert under manufacturer power management. |
| [Export recovery](../SECURITY.md) | On disposable installations export encrypted fictional records, restore with correct credentials, reject a damaged archive and retain the original data in both error cases. Currently the ZIP is readable and has no full restore. |
| [Local issue runner proposal](LOCAL-RUNNER-PROPOSAL.md) | With an empty queue observe zero model launches. With one approved issue and a second invocation observe exactly one isolated worktree and one draft PR, with no signing access. |
