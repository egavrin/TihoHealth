# Working on Тихо

Read README and CONTRIBUTING first. Pick one scoped issue from docs/BACKLOG.md.
Reproduce with synthetic data on a disposable emulator. Read docs/ANDROID17.md
before behavior changes, docs/SOURCES.md for integrations and docs/RELEASE.md
for packaging. Run `bash gradlew --no-daemon assembleDebug lintDebug assembleRelease`
with JDK 17 and SDK 37.0 (Build Tools 36.0.0). Record the revision, inputs, commands, expected and
observed results. Inspect both narrow and expanded layouts after UI edits.

Keep records and scheduling local. Only explicit user actions may cross a
provider boundary. Keep AI output untrusted and separate from writes. Never
infer a date, dose, diagnosis or action. Keep missing values distinct from zero.
Never upload health data, handle real credentials, edit release credentials or
publish private traces. Use fictional fixtures and redacted evidence only.

Require maintainer review for permissions, dependencies, network destinations,
storage migrations, deletion, reminders, signing and updater changes. Never
expand access incidentally, auto-merge, tag or release. Update relevant docs
with every behavior, permission, build or release change in the same PR.
