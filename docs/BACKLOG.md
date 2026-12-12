# Product queue

The [open issues](https://github.com/egavrin/TihoHealth/issues) and [open PRs](https://github.com/egavrin/TihoHealth/pulls) are the working queue. The [0.11 journey matrix](JOURNEYS.md) records what was actually exercised and what the emulators cannot establish. The work below is proposed. A ranking, issue body or link is never an execution or publication grant.

## Next three

1. **Verify the foldable and accessibility path on hardware.** [First-use observations](JOURNEYS.md#first-use-investigation) and [Android adaptive layout guidance](https://developer.android.com/develop/ui/views/layout/canonical-layouts) motivate the test. With a separate fictional installation and permission for the test, use a screen reader to dictate from a filtered list on the cover. Open the device, correct the draft, fold, send once and return to the same selection. Check one scheduled reminder under normal manufacturer power management. Record the actual first tap, focus, time, alert delivery and any installation prompt. Keep private installations untouched.
2. **Recover a journal after losing a device.** A [readable export](LABS.md#storage-and-removal) cannot currently restore one. Define a portable, encrypted backup with an explicit recovery secret and no provider credentials. Restore a fictional message, audio, PDF, task and local preference to a fresh installation. A wrong secret or damaged file must leave all current records and alarms unchanged. Preview duplicate handling before applying anything. Review the design against [Android storage guidance](https://developer.android.com/privacy-and-security/security-tips#storing-data) first.
3. **Help readers navigate long mixed scans.** [Issue 11](https://github.com/egavrin/TihoHealth/issues/11) and the [illustrated-cover check](JOURNEYS.md) show why page-level status matters. A twelve-page PDF with a scan on page 11 should identify the unread page, open the original and offer a bounded retry on that page only. With cloud access off the owner should still be able to add a searchable local caption. No other page should leave the phone. Keep a visible cost and source boundary before extending the current eight-page limit.

## Other candidates

| Source | One acceptance check |
| --- | --- |
| [One suggestion at a time · #8](https://github.com/egavrin/TihoHealth/issues/8) | With two unrelated booking intents, distinguish the person’s correction of just one without reactivating a dismissed offer or changing an alarm. The current local rule deals in broad kinds of intent. |
| [Source updates · #3](https://github.com/egavrin/TihoHealth/issues/3) | With a real authorized test calendar and a synthetic recurring series, cancel one occurrence and move another. Verify one relevant reminder and the original linked note after an unattended refresh. |
| [Update setup · #5](https://github.com/egavrin/TihoHealth/issues/5) | On a vendor build that requires system confirmation, decline once, retry and verify that the old note and alarm survive and automatic installation remains off after a refusal. |
| [International identity · #9](https://github.com/egavrin/TihoHealth/issues/9) | Ask first-time English and Russian speakers to find the correct publisher and Share target from the spoken name. Record confusing matches before proposing a rename. |
| [UX review · #13](https://github.com/egavrin/TihoHealth/issues/13) | Repeat the [simulated first minute](JOURNEYS.md#first-use-investigation) with an uncoached human participant. Compare the time to a saved note, the first attempt to share, the quote and the return path. |
| [Local runner proposal](LOCAL-RUNNER-PROPOSAL.md) | With an empty queue observe zero model starts. With one approved issue and two concurrent invocations observe one worktree, one draft PR and no access to signing credentials. |

## Taking work

For maintenance, choose one owner-approved [agent-ready issue](https://github.com/egavrin/TihoHealth/issues?q=is%3Aissue+is%3Aopen+label%3Aagent-ready) without competing work. If none is eligible, stop. A reproducible data-loss or disclosure regression takes priority. Reproduce on the exact published build, research that specific problem, update the [single matrix](JOURNEYS.md), make one coherent change and run the [installed checks](../CONTRIBUTING.md). Compare both layouts and include failure and return evidence in a linked draft PR. Recheck the queue. An issue worker stops there. Signing and release are a separate authorized [maintainer operation](RELEASE.md).
