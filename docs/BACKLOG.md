# Next issues

Pick the first open item you can reproduce. For a new Astra session, read
AGENTS.md and docs/TESTING.md, check the current release and open issues, then
take exactly one item. Record the failing workflow with fictional data, agree
on the acceptance condition, submit one small PR and leave evidence and any
remaining risk in that PR. Stop before merge or release.

1. **P0 · Hardware acceptance.** Test a stock foldable, both displays, hinge
   transitions with an unfinished draft, system font scaling and battery limits.
   Capture a reminder arriving and the signed upgrade on the device.
2. **P0 · Live opt-in AI.** With a maintainer-controlled test key and synthetic
   inputs, verify key replacement, revocation, Russian audio, uncertain dates in
   photos, omission, spoken review, cancellation and interruption. Verify no
   key or unapproved media in export. Never post the key or request logs.
3. **P1 · Import clarity.** Check first-run provider initialization and delayed
   steps, partial permissions, app-friendly names, large histories and actual
   wearable exports. Review SDK compatibility before moving off the pinned
   Health Connect preview. Preserve user priority and missing values.
4. **P1 · Continuity.** Support exact visit times, time-zone changes and a
   dedicated edit history. Review alarm behavior after force-stop. Distinguish
   visit date from change date for legacy records with no modification time.
5. **P1 · Record recovery.** Design encrypted export and validated restore,
   with explicit conflicts, media limits and a rollback test.
6. **P2 · UI and accessibility.** Center captions beneath navigation icons,
   improve chart accessibility, move strings into language resources, add
   English, and split the activity by workflow. Verify narrow dialogs and
   preservation of drafts across configuration changes.
