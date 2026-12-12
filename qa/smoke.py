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
import uuid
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

    def find(self, expected, *, contains=False, picker=False):
        end = time.monotonic() + 15
        while time.monotonic() < end:
            try:
                raw = self.adb("exec-out", "uiautomator", "dump", "/dev/tty")
                tree = ET.fromstring(raw.split(b"</hierarchy>")[0] + b"</hierarchy>")
                for node in tree.iter("node"):
                    owner = node.get("package", "")
                    if owner not in ({"com.google.android.documentsui", "com.android.documentsui"}
                                     if picker else {APP}):
                        continue
                    alternatives = expected if isinstance(expected, tuple) else (expected,)
                    labels = [node.get(key) or "" for key in ("text", "content-desc", "hint")]
                    if any((value in text if contains else value == text)
                           for value in alternatives for text in labels):
                        self.log(f"PASS expected and observed {expected!r}")
                        return node
            except ET.ParseError:
                pass
            time.sleep(0.25)
        raise RuntimeError(f"Expected {expected!r} in {APP}, missing from the visible UI")

    def tap(self, label, *, picker=False, contains=False):
        bounds = self.find(label, picker=picker, contains=contains).get("bounds")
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

    def pick_sample(self, stem, status):
        # Exercise the same system picker a person sees. Never grant broad storage access.
        guide = ROOT / "qa/samples" / (stem + ".pdf")
        name = stem.capitalize() + "-" + uuid.uuid4().hex[:10] + ".pdf"
        root = "content://media/external/downloads"
        self.log(f"Picker input {name} from qa/samples/{stem}.pdf, SHA-256 {sha256(guide.read_bytes()).hexdigest()}")
        self.shell("content", "insert", "--uri", root, "--bind", "_display_name:s:" + name,
                   "--bind", "mime_type:s:application/pdf")
        row = self.shell(f"""content query --uri {root} --projection _id --where "_display_name='{name}'" """)
        ids = re.findall(r"_id=(\d+)", row)
        require(len(ids) == 1, "Missing or ambiguous test file")
        uri = root + "/" + ids[0]
        try:
            subprocess.run(["adb", "-s", self.serial, "shell", "-T", "content", "write", "--uri", uri],
                           input=guide.read_bytes(), timeout=30, check=True)
            self.tap(("Attach a file", "Прикрепить файл"))
            self.tap(name, picker=True)
            self.find(status)
            self.find(name)
        finally:
            self.shell("content", "delete", "--uri", uri)
        return name

    def illustrated_cover(self):
        self.pick_sample("island", ("Partly read", "Прочитано частично"))
        self.screenshot("cover-excerpt", ("EXCERPT · PAGE 2", "ФРАГМЕНТ · СТР. 2"))
        action = ("Original · page 2 of 2", "Оригинал · стр. 2 из 2")
        self.find(action)
        passage = self.find("Meet by the copper bell", contains=True).get("text")
        require(passage.endswith("Bring the green notebook. …"),
                "The preview must end at a word boundary and indicate omitted text")
        self.tap(action)
        self.screenshot("cover-original", ("Page 2 of 2", "Страница 2 из 2"))
        self.shell("input", "keyevent", "KEYCODE_BACK")
        self.tap(("Ask about this document", "Спросить о документе"))
        self.shell("input", "text", "Where")
        self.tap(("Send", "Отправить"))
        self.find(("No match in the text", "В прочитанной части совпадения нет"), contains=True)
        self.log("PASS a cover is skipped and an ambiguous question returns no arbitrary passage")
        self.tap("File options")
        self.find("1 linked entry. Original stored on this device.")
        self.tap("Delete original")
        self.find("Delete the original and 1 linked entry from this device?")
        self.tap("Cancel")
        self.find("Ask another question")
        self.log("PASS cancelling removal of the one linked entry keeps the file and conversation")

    def guide(self):
        name = self.pick_sample("harbor", ("Review ready", "Разбор готов"))
        # The app must have its own private original by this point.
        self.shell("input", "keyevent", "KEYCODE_HOME")
        self.shell("am", "start", "-W", "-n", ACTIVITY)
        self.tap(("Ask about this document", "Спросить о документе"))
        for i, (question, answer) in enumerate([
            ("What should I bring", "Bring the blue folder."),
            ("Where do we meet", "Meet in the South Room."),
            ("Where is the telescope", ("No match in the text", "В прочитанной части совпадения нет")),
        ]):
            if i:
                self.tap(("Ask another question", "Задать ещё вопрос"))
            self.shell("input", "text", question.replace(" ", "%s"))
            self.find(question)
            if i == 0:
                self.tap(("Back", "Назад"))
                self.shell("am", "force-stop", APP)
                self.launch()
                self.find(question)
                self.screenshot("attached-draft", ("Remove document from question · " + name,
                                                    "Отвязать документ от вопроса · " + name))
            self.tap(("Send", "Отправить"))
            self.find(answer, contains=True)
            if i < 2:
                page = 2 - i
                label = (f"Original · page {page} of 2", f"Оригинал · стр. {page} из 2")
                self.screenshot(f"quote-{page}", label)
                self.tap(label)
                self.screenshot(f"original-{page}", (f"Page {page} of 2", f"Страница {page} из 2"))
                self.shell("input", "keyevent", "KEYCODE_BACK")
        self.shell("am", "force-stop", APP)
        self.launch()
        self.tap(("Timeline", "Лента"))
        self.tap("What should I bring")
        self.tap(("Open in conversation", "Открыть в диалоге"))
        self.find("Bring the blue folder.", contains=True)
        self.screenshot("earlier-answer", ("Original · page 2 of 2", "Оригинал · стр. 2 из 2"))
        self.log("PASS local file, exact quotes, original pages, missing evidence and earlier turn after restart")

    def suggestion(self):
        self.shell("am", "force-stop", APP)
        self.launch()
        self.screenshot("fresh-after-document", ("Ask or leave a note", "Спросите или запишите"))
        # A killed conversation has no close callback. Keep real drafts, never an empty file scope.
        raw = self.adb("exec-out", "uiautomator", "dump", "/dev/tty")
        tree = ET.fromstring(raw.split(b"</hierarchy>")[0] + b"</hierarchy>")
        app_nodes = [node for node in tree.iter("node") if node.get("package") == APP]
        require(any(node.get("class") == "android.widget.EditText" for node in app_nodes),
                "Could not inspect the visible composer")
        require(not any((node.get("content-desc") or "").startswith(
            ("Remove document from question", "Отвязать документ от вопроса")) for node in app_nodes),
            "A finished document question captured the next unrelated note after restart")
        self.log("PASS the finished file conversation does not capture a new note after restart")
        self.tap(("Ask or leave a note", "Спросите или запишите"))
        plan = "I need to book a routine visit"
        self.shell("input", "text", plan.replace(" ", "%s"))
        self.find(plan)
        self.tap(("Send", "Отправить"))
        self.tap(("Suggest reminders on Today", "Предлагать напоминания на «Сегодня»"))
        self.tap(("Back", "Назад"))
        self.tap(("Today", "Сегодня"))
        self.find(("A reminder to book the visit?", "Напомнить записаться на приём?"))
        self.tap(("Why now", "Почему сейчас"))
        self.find(("There’s no reminder linked", "Связанного напоминания"), contains=True)
        source = self.find(plan + " · ", contains=True)
        label = source.get("text") or source.get("content-desc")
        require(label.startswith(plan + " · ") and len(label) > len(plan) + 3, "Expected plan and source date")
        self.screenshot("why-now", label)
        self.log("PASS the user can inspect an opt-in suggestion without granting notification access")

    def large_cover(self, resize, density):
        previous = self.shell("settings", "get", "system", "font_scale")
        try:
            resize(320, 720)
            self.shell("settings", "put", "system", "font_scale", "2.0")
            time.sleep(1)
            self.tap("Сегодня")
            self.screenshot("russian-large", "Тихо")
            _, top, _, bottom = map(int, re.findall(r"\d+", self.find("Тихо").get("bounds")))
            height = round((bottom - top) * 160 / density)
            self.log(f"Russian Today at 320 dp and 200% text. Name height {height} dp")
            require(height <= 64, "Russian app name wrapped beside the four shortcuts")
            for action in ("Диалог", "Документы", "Мои блюда", "Фото еды", "Записать голос", "Отправить"):
                self.find(action)
            self.log("PASS Russian name, shortcuts and composer visible at 200%")
        finally:
            if previous == "null":
                self.shell("settings", "delete", "system", "font_scale")
            else:
                self.shell("settings", "put", "system", "font_scale", previous)
            resize(380, 820)

    def languages(self, resize, density):
        self.shell("input", "keyevent", "KEYCODE_BACK")
        for choice, language, history, origin, suffix in (
            ("Русский", "Язык · Русский", "Лента", "Диалог", "ru"),
            ("English", "Language · English", "Timeline", "Conversation", "en"),
        ):
            self.tap(("Settings", "Настройки"))
            self.tap(("Language · ", "Язык · "), contains=True)
            self.tap(choice)
            self.find(language)
            self.tap(history)
            self.find("I need to book a routine visit")
            self.screenshot("language-" + suffix, origin)
            if suffix == "ru":
                self.large_cover(resize, density)
        self.log("PASS translated provenance, unchanged user words, no second welcome")

    def changed_plans(self):
        self.tap("Today")
        booking, test = "A reminder to book the visit?", "A reminder to follow up?"

        def send(words):
            self.tap("Ask or leave a note")
            self.shell("input", "text", words.replace(" ", "%s"))
            self.find(words)
            self.tap("Send")
            self.find("Saved on this device")
            self.tap("Back")
            self.tap("Today")

        def no_hint(name):
            self.screenshot(name, "Ask or leave a note")
            raw = self.adb("exec-out", "uiautomator", "dump", "/dev/tty")
            tree = ET.fromstring(raw.split(b"</hierarchy>")[0] + b"</hierarchy>")
            labels = [node.get("text") for node in tree.iter("node") if node.get("package") == APP]
            require("Today" in labels, "Expected Today")
            require(booking not in labels and test not in labels, f"Stale hint in {name}")
            self.log("PASS no obsolete booking or test suggestion in " + name)

        self.find(booking)
        send("I booked a hotel")
        self.find(booking)
        send("My doctor ordered a blood test")
        self.find(test)
        send("I no longer need to take the blood test")
        self.find(booking)
        send("I no longer plan to book a routine visit")
        no_hint("changed-plan")
        self.shell("am", "force-stop", APP)
        self.launch()
        no_hint("changed-plan-restarted")
        self.tap("Timeline")
        self.find("I no longer plan to book a routine visit")
        self.find("I no longer need to take the blood test")
        self.log("PASS independent changes of mind and original statements kept")

    def journey(self, extended):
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
            if extended:
                resize(320, 720)
                self.screenshot("welcome-compact", ("Start without AI", "Начать без ИИ"))

                def visible_height(label):
                    bounds = self.find(label).get("bounds")
                    _, top, _, bottom = map(int, re.findall(r"\d+", bounds))
                    height = round((bottom - top) * 160 / density)
                    self.log(f"Visible height {label!r} at 320 dp: {height} dp")
                    return height

                # Standard text. Exercise enlarged type separately, where scrolling is expected.
                font = self.shell("settings", "get", "system", "font_scale")
                if font == "null" or float(font) <= 1:
                    brand = visible_height(("Tiho", "Тихо"))
                    offline = visible_height(("Start without AI", "Начать без ИИ"))
                    connect = visible_height(("Connect AI", "Подключить ИИ"))
                    require(brand <= 48 and min(offline, connect) >= 48,
                            "Keep the brand on one line and both setup choices clear of the dock")
                    self.log("PASS 320 dp welcome has a single-line name and two full targets")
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
            if extended:
                self.guide()
                resize(800, 800)
                preview = ("Enlarge original · page 2 of 2", "Увеличить оригинал · стр. 2 из 2")
                self.screenshot("side-by-side", preview)
                self.find("Bring the blue folder.", contains=True)
                self.tap(preview)
                self.find(("Page 2 of 2", "Страница 2 из 2"))
                self.shell("input", "keyevent", "KEYCODE_BACK")
                resize(380, 820)
                self.screenshot("folded-again", ("Original · page 2 of 2", "Оригинал · стр. 2 из 2"))
                self.find("Bring the blue folder.", contains=True)
                self.suggestion()
                self.languages(resize, density)
                self.changed_plans()
                self.illustrated_cover()
        finally:
            self.shell("wm", "size", override.group(1) if override else "reset")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--extended", action="store_true", help="Also exercise the system PDF picker and local suggestion")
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
        log(f"python qa/smoke.py --serial {args.serial}" + (" --extended" if args.extended else "") + f" · input {NOTE}")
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
            device.journey(args.extended)
        finally:
            require(b"Success" in device.adb("uninstall", APP), "Smoke cleanup failed")
    except Exception as error:
        log(f"FAIL {error}")
        return 1
    log("PASS installed app gate")
    return 0


if __name__ == "__main__":
    sys.exit(main())
