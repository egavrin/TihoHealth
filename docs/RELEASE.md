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
