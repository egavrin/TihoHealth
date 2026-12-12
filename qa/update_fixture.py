"""Build two test-only apps and stage simulated release bytes for an isolated SDK emulator."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "build" / "upgrade-fixture"
PACKAGE = "app.tiho.health.upgradeqa"
CASES = ("good", "slow", "interrupted", "damage", "signature", "old", "wrong-package",
         "untrusted", "prerelease", "current")
NOTES = """### Notes after a week away

• Look back at **recent entries** and revisit the source of a document even after you leave the conversation and restart the app.
• Keep a lunch plan separate from your food log.
• A pending result stays open until you decide.

### In this build

- Ask a question about a document.
- Review the original on the cited page.
- See [verification](https://github.com/egavrin/TihoHealth/tree/main/docs).

[Untrusted test](https://example.invalid/)"""


def command(*args, **kwargs):
    return subprocess.check_output(list(map(str, args)), **kwargs)


def digest(data):
    return hashlib.sha256(data).hexdigest()


def prepare():
    # Deliberately generate a disposable copy. Never change a production source set or keystore.
    feed = Path("app/src/main/java/app/tiho/health/ReleaseFeed.kt")
    assert (ROOT / feed).is_file()
    with tempfile.TemporaryDirectory(dir=OUT) as temp:
        project = Path(temp)
        for name in ("gradlew", "gradlew.bat", "gradle.properties", "build.gradle.kts",
                     "settings.gradle.kts", "app/build.gradle.kts"):
            (project / name).parent.mkdir(exist_ok=True)
            shutil.copyfile(ROOT / name, project / name)
        for name in ("gradle/wrapper", "app/src/main"):
            shutil.copytree(ROOT / name, project / name)
        shutil.copyfile(ROOT / "qa/FixtureFeed.kt", project / feed)
        config = project / "app/build.gradle.kts"
        source = config.read_text(encoding="utf-8")
        assert source.count('applicationId = "app.tiho.health"') == 1
        for name, code, version in [("base", 612, "0.10.0"), ("good", 613, "0.11.0"),
                                    ("wrong-package", 613, "0.11.0")]:
            app = PACKAGE + (".other" if name == "wrong-package" else "")
            config.write_text(source.replace('applicationId = "app.tiho.health"',
                                             f'applicationId = "{app}"'), encoding="utf-8")
            args = (["gradlew.bat"] if os.name == "nt" else ["bash", "gradlew"]) + [
                ":app:assembleDebug", f"-PversionCode={code}", f"-PversionName={version}"]
            with (OUT / f"{name}.log").open("wb") as f:
                subprocess.run(args, cwd=project, stdout=f, stderr=subprocess.STDOUT, check=True)
            folder = project / "app/build/outputs/apk/debug"
            output = json.loads((folder / "output-metadata.json").read_text(encoding="utf-8"))
            assert output["applicationId"] == app
            assert output["elements"][0]["versionCode"] == code
            shutil.copyfile(folder / output["elements"][0]["outputFile"], OUT / f"{name}.apk")
        key = project / "untrusted-test.p12"
        command("keytool", "-genkeypair", "-alias", "fixture", "-keyalg", "RSA", "-keystore", key,
                "-storepass", "disposable", "-dname", "CN=Untrusted test", "-validity", "1")
        command("apksigner.bat" if os.name == "nt" else "apksigner", "sign", "--ks", key,
                "--ks-pass", "pass:disposable", "--out", OUT / "signature.apk", OUT / "good.apk")
    print("Prepared debug fixtures", OUT)


def main():
    global PACKAGE, OUT
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("build", "install", "inspect", *CASES))
    parser.add_argument("--serial")
    parser.add_argument("--second", action="store_true", help="Use a second disposable installation")
    args = parser.parse_args()
    if args.second:
        PACKAGE += ".second"
        OUT = OUT / "second"
    OUT.mkdir(parents=True, exist_ok=True)
    if args.action == "build":
        return prepare()
    if not re.fullmatch("emulator-[0-9]+", args.serial or ""):
        raise RuntimeError("Use --serial with a disposable SDK emulator")

    def adb(*cmd, **kwargs):
        return command("adb", "-s", args.serial, *cmd, **kwargs)

    def stage(name, data):
        adb("shell", "-T", "run-as", PACKAGE, "sh", "-c",
            f"'mkdir -p files/feed && cat > files/feed/{name}'", input=data)
        observed = adb("exec-out", "run-as", PACKAGE, "cat", "files/feed/" + name)
        assert digest(observed) == digest(data), "Fixture staging failed"

    assert adb("shell", "-n", "getprop", "ro.kernel.qemu").strip() == b"1"
    revision = command("git", "rev-parse", "HEAD", cwd=ROOT).decode().strip()
    report = OUT / (args.serial + ".log")

    def log(*parts):
        with report.open("a", encoding="utf-8") as out:
            print(datetime.now(timezone.utc).isoformat(), revision, *parts, file=out)
        print(*parts)

    log("python qa/update_fixture.py", args.action, "--serial", args.serial)
    packages = adb("shell", "-n", "pm", "list", "packages", "-u", PACKAGE).decode().splitlines()
    if args.action == "install":
        assert "package:" + PACKAGE not in packages, "Refusing to replace an existing installation"
        base = OUT / "base.apk"
        meta = command("aapt2", "dump", "badging", base).decode().splitlines()[0]
        assert "name='" + PACKAGE + "'" in meta and "versionCode='612'" in meta
        assert b"Success" in adb("install", "--no-incremental", base)
        log("Installed isolated base 612", digest(base.read_bytes()))
        return
    assert "package:" + PACKAGE in packages
    if args.action == "inspect":
        package = adb("shell", "-n", "dumpsys", "package", PACKAGE).decode()
        lines = [line.strip() for line in package.splitlines() if "versionCode=" in line]
        assert lines
        # Only read the debug fixture. Never export preferences, notes or credentials.
        raw = adb("exec-out", "run-as", PACKAGE, "cat", "shared_prefs/appUpdates.xml")
        fields = {"state", "failure", "wifi", "automatic", "install", "manual", "version", "progress"}
        state = {n.get("name"): n.text or n.get("value") for n in ET.fromstring(raw)
                 if n.get("name") in fields} if raw.startswith(b"<?xml") else {}
        log("Installed", lines, "Updater", state)
        for path in ["files/records.json", "cache/updates/verified.apk"]:
            data = adb("exec-out", "run-as", PACKAGE, "cat", path)
            if data.startswith((b"{", b"PK")):
                log(path, "sha256", digest(data))
        return
    case = args.action
    candidate = ("base" if case == "old" else
                 case if case in ("signature", "wrong-package") else "good")
    data = (OUT / (candidate + ".apk")).read_bytes()
    sha = digest(data)
    url = "https://github.com/egavrin/TihoHealth/releases/download/v0.11.0/Tiho-0.11.0.apk"
    if case == "untrusted":
        url = url.replace("github.com", "example.invalid")
    release = dict(tag_name="v0.10.0" if case == "current" else "v0.11.0", draft=False,
                   prerelease=case == "prerelease", body=NOTES, assets=[dict(name="Tiho-0.11.0.apk",
                   size=len(data), digest="sha256:"+sha, browser_download_url=url)])
    if case == "damage":
        data = data[:-1] + bytes([data[-1] ^ 1])
    stage("candidate.apk", data)
    stage("case.txt", case.encode())
    stage("release.json", json.dumps(release).encode())
    log("Staged", case, "bytes", len(data), "sha256", digest(data))


if __name__ == "__main__":
    main()
