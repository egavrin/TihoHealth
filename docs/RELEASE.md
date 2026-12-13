# Maintainer release checklist

Follow the [installed-app and discovery review](../.agents/skills/tiho-ux-review/SKILL.md) before release. Check the [current matrix](JOURNEYS.md) for missing goals, device coverage and outstanding regressions.

Signing and publishing belong to a separate, trusted local maintainer run. A maintainer may explicitly delegate merge and release authority in advance and review the result afterwards. The issue label alone grants neither. Never sign or publish from a contributor workflow or a background issue worker.
Keep one protected signing identity and an independently secured recovery copy.
Loss of that identity prevents upgrading existing installations.

The read-only Android checks use the Gradle cache in actions/setup-java to
reuse wrapper and dependency downloads. The release is built and signed
locally. Never put signing files, environment files or test records in a
workflow cache. If Maven Central returns HTTP 429 on a cold runner, inspect
the failing URLs, allow the limit to expire and verify the build again.

1. Review the diff, merged manifest, dependencies, screenshots and docs.
   Run the commands in CONTRIBUTING.md and complete docs/ANDROID17.md.
2. Increment both version fields in app/build.gradle.kts. Build on a clean
   checkout with JDK 17 and SDK 37.0 (Build Tools 36.0.0) using `bash gradlew clean assembleRelease`.
3. With Android Build Tools on PATH, run the following locally. Use an interactive
   password prompt or a protected secret provider. Never put passwords on the
   command line, in source, in an artifact or in CI logs.

```sh
apksigner sign --ks "$PRIVATE_KEYSTORE" --out Tiho.apk app/build/outputs/apk/release/app-release-unsigned.apk
apksigner verify --verbose --print-certs Tiho.apk
sha256sum Tiho.apk
adb install -r Tiho.apk
```

4. Compare the signer to the previous release, verify a higher version code,
   and check existing records, attachments and scheduled alarms. Test the
   download and Android install confirmation on a disposable device.
5. Open a linked draft PR and check the exact reviewed head. Merge only with
   delegated authority or maintainer approval. Verify the resulting main commit,
   successful read-only checks and that the tested application tree is unchanged.
   Under the same release authorization, create a tag on that commit and a GitHub Release with
   one signed APK, SHA-256 and concise changes and limitations. Verify a fresh
   download. The updater uses GitHub's latest stable release endpoint.
   Never push signing material, local paths, raw logs or private test data.

From 0.3.1 the update dialog renders CommonMark using Markwon core 4.6.2
(Apache 2.0). Use headings, lists, emphasis and inline code. Link to HTTPS
pages in this GitHub repository. Avoid remote images, HTML and tables.
Separate short list items with blank lines. Check their rendering in the previous signed installer. Keep notes under 12,000 characters. For older installations use plain text
where possible. Test the v0.2.0 and v0.3.0 bodies in narrow and expanded
windows. Scroll to the end and verify links, checksums, installed version
and the fixed close/download controls. The notes do not select the APK.

## Check the 0.12 candidate materials

Review the [draft release notes](NOTES-0.12.md) in the previous signed app. The [recorded checks](VERIFICATION-0.12.md) cover a side-by-side preview and unsigned output. Neither is a release asset. The [last stable evidence](VERIFICATION-0.11.md) remains separate. The candidate already uses code 14. Verify the next code against the public APK before a separately authorized signing run. Test a signed in-place upgrade from 0.11.0 before distribution. Keep exactly one APK and its checksum in the release. The other three assets are `Tiho-demo.html`, `Tiho-trailer.mp4` and `Tiho-trailer.vtt`. Rebuild the [offline demo](demo/README.md) and compare it with the reviewed HTML. Check the full film for fictional content, audio and captions. Keep recordings and the sample simulation clearly identified.

Before switching a draft to latest, compare all five asset names, sizes and digests with the local files. Download them again after publication. Use a previous signed installation on a disposable device to check the real feed, note formatting and upgrade. Confirm the installed APK digest and reopen an old record. Inspect the rendered repository and release on desktop and mobile, including a pass without images.

## Stable update behavior since 0.11

**Settings → Check for updates** displays the latest notes. A manual download continues into the Android installer once verified. Close the sheet, deny permission or cancel installation to keep the verified file for later. If Android evicts the cache, download again.

**Download automatically** schedules a check about every 12 hours when connected. Android controls timing. Wi-Fi only is the default for automatic downloads. The metadata check sends no journal, key or account. A manual download may use the current connection. Cancelling a transfer skips that release until a manual request.

**Install automatically** separately requires install-source permission. It waits for Tiho to leave the foreground without an open form, text, recording, meal, visit draft or file transfer. The worker never launches a prompt. If Android requires confirmation, return to Settings and tap Install. Device policy may prevent installation or show other system UI. Both options start off.

Only stable three-part versions at the fixed GitHub endpoint qualify. Require the official asset name and HTTPS path, allowed GitHub redirect hosts, bounded transfer, exact size, published digest when present, application ID, signer set, matching version name and higher version code. Recheck bytes before committing the [installer session](https://developer.android.com/reference/android/content/pm/PackageInstaller.SessionParams#setRequireUserAction(int)). Handle [pending system actions](https://developer.android.com/reference/android/content/pm/PackageInstaller#STATUS_PENDING_USER_ACTION).

### Rehearse without publishing

Use a disposable SDK emulator with Android tools on PATH. The helper copies current sources into a temporary project, substitutes a file transport for HTTPS only there and builds versions 612 and 613 with a separate ID and debug signature. It refuses to replace an existing app. Package checks, workers and Android installer run unchanged. Replace the serial with the chosen emulator.

```powershell
python qa/update_fixture.py build
python qa/update_fixture.py install --serial emulator-5594
python qa/update_fixture.py slow --serial emulator-5594
python qa/update_fixture.py inspect --serial emulator-5594
```

1. Launch the fixture, send a fictional note and inspect the record hash. Open Updates. Compare the [old](screens/log/before-notes.png) and [new](screens/log/after-notes.png) lists. Cancel a download in progress. Expect code 612 and no staged APK.
2. Stage `interrupted`, then `damage`, `wrong-package`, `signature`, `old`, `untrusted` and `prerelease` one by one instead of `slow`. Retry each time. Expect a [failure](screens/log/rejected.png), no installation and the original record hash.
3. Stage `good`, enable downloads, allow the current network if needed and inspect the APK hash. Enable automatic installation separately. Grant Android permission on this disposable profile, leave [a voice draft](screens/log/update-hold.png) and go Home. Expect 612. Send the draft and close the form. Go Home again. Expect 613 or system confirmation. Reopen and check the note and audio.
4. Repeat on a clean emulator or add `--second` to every command for another isolated package. Test manual download. Cancel once in Android and retry Install. Check [Android 16](screens/log/confirm-16.png) and [Android 17](screens/log/confirm-17.png). Evidence lives in `build/upgrade-fixture`. Perform the signed release upgrade separately.
