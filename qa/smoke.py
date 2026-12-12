"""Small installed-app gate. Run from the checkout with a disposable SDK emulator."""
import argparse
from datetime import datetime, timezone
from hashlib import sha256
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
APP = "app.tiho.health.smoke"
ACTIVITY = APP + "/app.tiho.health.MainActivity"
NOTE = "RiverWalk2026"


def run(*args):
    return subprocess.check_output(args, cwd=ROOT, timeout=90)


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


class Emulator:
    def __init__(self, serial, output, log):
        self.serial, self.output, self.log = serial, output, log

    def adb(self, *args):
        return run("adb", "-s", self.serial, *map(str, args))

    def shell(self, *args):
        return self.adb("shell", "-n", *args).decode().strip()

    def ready(self):
        require(re.fullmatch("emulator-[0-9]+", self.serial), "Use a disposable SDK emulator")
        require(self.shell("getprop", "ro.kernel.qemu") == "1", "Refusing a physical device")
        api = int(self.shell("getprop", "ro.build.version.sdk"))
        require(api >= 36, "Requires API 36 or higher")
        packages = self.shell("pm", "list", "packages", "-u", APP).splitlines()
        require("package:" + APP not in packages, "A smoke installation already exists, refusing to replace it")
        self.log(f"Emulator API {api}. No existing smoke installation.")

    def launch(self):
        result = self.shell("am", "start", "-W", "-n", ACTIVITY)
        require("Status: ok" in result, "Cannot start the installed activity")
        self.find(("Today", "Сегодня"))

    def find(self, expected):
        end = time.monotonic() + 15
        while time.monotonic() < end:
            try:
                raw = self.adb("exec-out", "uiautomator", "dump", "/dev/tty")
                tree = ET.fromstring(raw.split(b"</hierarchy>")[0] + b"</hierarchy>")
                for node in tree.iter("node"):
                    if node.get("package") != APP:
                        continue
                    alternatives = expected if isinstance(expected, tuple) else (expected,)
                    if any(value in (node.get("text"), node.get("content-desc"), node.get("hint"))
                           for value in alternatives):
                        self.log(f"PASS expected and observed {expected!r}")
                        return node
            except ET.ParseError:
                pass
            time.sleep(0.25)
        raise RuntimeError(f"Expected {expected!r} in {APP}, missing from the visible UI")

    def tap(self, label):
        bounds = self.find(label).get("bounds")
        x, y, right, bottom = map(int, re.findall(r"\d+", bounds))
        self.shell("input", "tap", (x + right) // 2, (y + bottom) // 2)
        time.sleep(0.35)

    def screenshot(self, name, label):
        self.find(label)
        target = self.output / (name + ".png")
        png = self.adb("exec-out", "screencap", "-p")
        require(b"hasReadColorBufferDma" not in png,
                "Bad API 37 AVD graphics. Check the target and recreate with current SDK tools.")
        require(png.startswith(b"\x89PNG\r\n"), "Invalid screenshot")
        target.write_bytes(png)

    def journey(self):
        # Use physical densities so that 380dp and 800dp are repeatable across AVD profiles.
        size = self.shell("wm", "size")
        density = int(re.findall(r"density:\s*(\d+)", self.shell("wm", "density"))[-1])
        override = re.search(r"Override size:\s*(\d+x\d+)", size)

        def resize(width, height):
            w, h = round(width * density / 160), round(height * density / 160)
            self.shell("wm", "size", f"{w}x{h}")
            self.log(f"Window {w}x{h} at {density} dpi")
            time.sleep(0.7)

        try:
            self.launch()
            resize(380, 820)
            self.find(("Start without AI", "Начать без ИИ"))
            self.tap(("Start without AI", "Начать без ИИ"))
            self.tap(("Timeline", "Лента"))
            self.tap(("Ask or leave a note", "Спросите или запишите"))
            self.shell("input", "text", NOTE)
            self.find(NOTE)
            self.screenshot("cover", ("Send", "Отправить"))
            resize(800, 800)
            self.screenshot("unfolded", NOTE)
            self.shell("am", "force-stop", APP)
            self.launch()
            self.find(NOTE)
            self.tap(("Send", "Отправить"))
            self.find(("Saved on this device", "Сохранено на телефоне"))
            self.screenshot("committed", NOTE)
            self.tap(("Undo", "Отменить"))
            self.find(NOTE)
            self.shell("am", "force-stop", APP)
            resize(380, 820)
            self.launch()
            self.find(NOTE)
            self.tap(("Send", "Отправить"))
            self.tap(("Back", "Назад"))
            self.tap(("Timeline", "Лента"))
            self.screenshot("returned", NOTE)
            self.shell("am", "force-stop", APP)
            self.launch()
            self.tap(("Timeline", "Лента"))
            self.screenshot("restarted", NOTE)
            self.log("PASS keyless send, resize, draft recovery, undo, restart and timeline retrieval")
        finally:
            self.shell("wm", "size", override.group(1) if override else "reset")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    args = parser.parse_args()
    name = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S%fZ")
    output = ROOT / "build" / "smoke" / name
    output.mkdir(parents=True)
    print(f"Evidence: {output}")

    def log(line):
        with (output / "report.txt").open("a", encoding="utf-8") as report:
            print(line, file=report)
        print(line, flush=True)

    device = Emulator(args.serial, output, log)
    try:
        log("Revision " + run("git", "rev-parse", "HEAD").decode().strip())
        log("Changes " + (run("git", "status", "--short", "--", "app", "qa").decode().strip() or "none"))
        log(f"python qa/smoke.py --serial {args.serial} · input {NOTE}")
        log("Physical device, providers and live OpenAI: NOT RUN in this gate")
        device.ready()
        cmd = (["gradlew.bat"] if os.name == "nt" else ["bash", "gradlew"]) + [
            "--no-daemon", "-I", "qa/smoke.gradle", ":app:assembleDebug"
        ]
        log(" ".join(cmd))
        with (output / "gradle.log").open("wb") as f:
            subprocess.run(cmd, cwd=ROOT, stdout=f, stderr=subprocess.STDOUT, check=True)
        folder = ROOT / "app/build/outputs/apk/debug"
        metadata = json.loads((folder / "output-metadata.json").read_text(encoding="utf-8"))
        require(metadata["applicationId"] == APP, "Build was not isolated")
        apk = folder / metadata["elements"][0]["outputFile"]
        log("PASS debug build. APK SHA-256 " + sha256(apk.read_bytes()).hexdigest())
        log("Lint and unsigned release: separate full build gate")
        device.ready()
        result = device.adb("install", "--no-incremental", str(apk))
        require(b"Success" in result, "Install failed")
        try:
            device.journey()
        finally:
            require(b"Success" in device.adb("uninstall", APP), "Smoke cleanup failed")
    except Exception as error:
        log(f"FAIL {error}")
        return 1
    log("PASS installed app gate")
    return 0


if __name__ == "__main__":
    sys.exit(main())
