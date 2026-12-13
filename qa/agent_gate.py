"""Installed provider-contract cases. The test APK can reach only a host loopback fixture."""
from contextlib import contextmanager
from datetime import date, timedelta
from http.server import ThreadingHTTPServer
from threading import Thread
import json
import re
import time
import xml.etree.ElementTree as ET

from provider import DUMMY, Service


@contextmanager
def study(device):
    port = "tcp:18742"
    if port in device.adb("reverse", "--list").decode():
        raise RuntimeError("Port reserved by another local run. Refusing to replace its tunnel.")
    with ThreadingHTTPServer(("127.0.0.1", 0), Service) as server:
        server.ledger = []
        Thread(target=server.serve_forever,daemon=True).start()
        try:
            device.adb("reverse", "--no-rebind", port, "tcp:" + str(server.server_port))
            device.ledger = server.ledger
            try:
                yield
            finally:
                device.adb("reverse", "--remove", port)
        finally:
            server.shutdown()
            (device.output / "calls.json").write_text(json.dumps(server.ledger,indent=2), encoding="utf-8")


def visible(device):
    raw = device.adb("exec-out", "uiautomator", "dump", "/dev/tty")
    tree = ET.fromstring(raw.split(b"</hierarchy>")[0]+b"</hierarchy>")
    return [node.get(k,"") for node in tree.iter("node") if node.get("package")=="app.tiho.health.smoke"
            for k in ("text","content-desc") if node.get(k)]


def send(device, words):
    device.tap(("Ask or leave a note", "Спросите или запишите"))
    device.shell("input","text",words.replace(" ","%s"))
    device.find(words)
    device.tap(("Send","Отправить"))
    device.find(("Saved on this device","Сохранено на телефоне"))


def expect_calls(device,count,action):
    if len(device.ledger)!=count:
        raise RuntimeError(f"Expected {count} calls after {action}, observed {len(device.ledger)}")
    device.log(f"PASS {action}, {count} provider calls total")


def connect(device):
    expect_calls(device,0,"offline notes, PDF and cold launch")
    device.tap(("Menu","Меню"))
    device.tap(("Settings","Настройки"))
    device.tap(("Connect AI","Подключить ИИ"))
    device.find(("Paste your OpenAI key","Вставьте ключ OpenAI"))
    raw = device.adb("exec-out","uiautomator","dump","/dev/tty")
    tree = ET.fromstring(raw.split(b"</hierarchy>")[0]+b"</hierarchy>")
    password, = [n for n in tree.iter("node") if n.get("package")=="app.tiho.health.smoke" and n.get("password")=="true"]
    x,y,right,bottom = map(int,re.findall(r"\d+",password.get("bounds")))
    device.shell("input","tap",(x+right)//2,(y+bottom)//2)
    time.sleep(.5)
    device.shell("input","text",DUMMY)
    device.shell("input","keyevent","KEYCODE_ENTER")
    device.find(("OpenAI connected","OpenAI подключён"))
    device.tap(("Back","Назад"))
    expect_calls(device,0,"key check without a journal upload")


def suggestion(device):
    connect(device)
    plan = "I need to book a routine visit"
    send(device,plan)
    device.find("Remind me to book")
    device.tap("Menu")
    device.tap("Today")
    device.find("Book a routine visit")
    device.find("Last 7 days")
    device.screenshot("daily-review","Book a routine visit")
    device.shell("input","keyevent","KEYCODE_BACK")
    expect_calls(device,1,"opening and closing the day uses the existing answer")
    device.tap(("Why now","Почему сейчас"))
    device.find(plan)
    date = device.find((" · Conversation"," · Диалог"),contains=True)
    label = date.get("text")
    if not label.split(" · ")[0].strip():
        raise RuntimeError("Missing source date")
    device.screenshot("why-now",label)
    device.shell("input","keyevent","KEYCODE_BACK")
    device.tap("Remind me to book")
    device.find("Book a routine visit")
    device.find(("Choose reminder time","Выбрать время напоминания"))
    device.tap(("Cancel","Отмена"))
    device.find("Remind me to book")
    expect_calls(device,1,"dated suggestion, inspect, cancel draft, no re-send")


def changed_plans(device):
    booking,test="Remind me to book","Remind me about the test"
    device.find(booking)
    send(device,"I booked a hotel")
    device.find(booking)
    send(device,"My doctor ordered a blood test")
    device.find(test)
    send(device,"I no longer need to take the blood test")
    device.find(booking)
    send(device,"I no longer plan to book a routine visit")
    for name in ("changed-plan","changed-plan-restarted"):
        device.screenshot(name,"Ask or leave a note")
        labels = visible(device)
        if booking in labels or test in labels or "Menu" not in labels:
            raise RuntimeError("Obsolete hint in " + name)
        device.log("PASS no obsolete suggestion in " + name)
        if name=="changed-plan":
            device.shell("am","force-stop","app.tiho.health.smoke")
            device.launch()
    device.tap("Search journal")
    device.find("I no longer plan to book a routine visit")
    device.find("I no longer need to take the blood test")
    device.tap("Back")
    expect_calls(device,5,"two independent withdrawals, originals and restart")


def recover(device):
    send(device,"Find a short walk")
    device.find("Try a walk by the river")
    send(device,"What is closer")
    device.screenshot("answer","The river walk is closer")
    send(device,"Bad citation")
    device.find("Couldn’t verify the answer.",contains=True)
    if "This must be rejected" in visible(device):
        raise RuntimeError("A fabricated source was displayed")
    send(device,"Slow answer")
    device.tap("Stop processing")
    device.find("Stopped. The original is here.")
    time.sleep(8)
    if "Cancelled answer must not appear" in visible(device):
        raise RuntimeError("A late reply escaped cancellation")
    send(device,"Network interruption")
    device.find("OpenAI is unavailable.",contains=True)
    device.shell("am","force-stop","app.tiho.health.smoke")
    device.launch()
    device.screenshot("provider-recovery","Network interruption")
    labels = visible(device)
    if labels.count("Network interruption") != 1 or "Retry request" not in labels:
        raise RuntimeError("Lost or duplicated the original after a provider failure")
    expect_calls(device,10,"follow-up, fabricated source, stop, failure and cold start")


def choices(device):
    send(device, "Permission check")
    device.find("HTTP 403", contains=True)
    device.find("permissions", contains=True)
    if any("Private diagnostic" in t for t in visible(device)):
        raise RuntimeError("The provider diagnostic was rendered")
    send(device, "Bring lunch tomorrow")
    device.tap("Choose a time")
    tomorrow = date.fromisoformat(device.shell("date", "+%F")) + timedelta(days=1)
    device.screenshot("date-preview",tomorrow.isoformat())
    device.find("Choose reminder time")
    device.tap("Cancel")
    device.find("Choose a time")
    device.tap("Dismiss")
    device.find("Suggestion dismissed")
    device.shell("am","force-stop","app.tiho.health.smoke")
    device.launch()
    if "Choose a time" in visible(device):
        raise RuntimeError("A dismissed preview returned")
    expect_calls(device,12,"sanitized provider error, model date preview, cancel, dismiss and restart")


def routine(device):
    send(device,"Today I had steamed vegetables")
    device.find("Lunch with vegetables")
    device.tap("Menu")
    device.tap("Settings")
    device.tap("Assistant and memory")
    device.tap("Readings and routine")
    device.tap("Current · No priority")
    device.tap("Plan lunches from my meals")
    device.screenshot("lunch-goal","Plan this lunch")
    device.tap("Why now")
    device.find("Priority · Plan lunches from my meals")
    device.tap("Vegetables · ",contains=True)
    device.find("Edit portion and ingredients")
    device.shell("input","keyevent","KEYCODE_BACK")
    device.tap("Plan this lunch")
    device.find("No food will be logged.",contains=True)
    device.tap("Tomorrow")
    device.tap("Save")
    device.find("Saved")
    device.shell("am","force-stop","app.tiho.health.smoke")
    device.launch()
    device.tap("Menu")
    device.tap("Today")
    device.screenshot("lunch-plan","Planned")
    if "Plan this lunch" in visible(device):
        raise RuntimeError("Offered an already planned meal")
    device.tap("Close")
    if "Plan this lunch" in visible(device):
        raise RuntimeError("Offered a second copy of the plan")
    expect_calls(device,15,"a meal, a changed priority, a bounded source call and a single saved plan")


def timed_action(device):
    # This isolated package owns no other alarms. Exercise the already-granted case.
    device.shell("pm","grant","app.tiho.health.smoke","android.permission.POST_NOTIFICATIONS")
    send(device,"Call the clinic at nine tomorrow")
    device.find("Set reminder")
    if visible(device).count("Call the clinic") != 1:
        raise RuntimeError("One model reply should have exactly one action headline")
    device.tap("Edit reminder")
    device.find("Remind around 09:00")
    device.tap("Cancel")
    device.find("Set reminder")
    device.tap("Set reminder")
    device.screenshot("immediate-reminder","Reminder created")
    device.tap("Undo")
    device.find("Set reminder")
    device.tap("Set reminder")
    device.find("Reminder created")
    device.shell("am","force-stop","app.tiho.health.smoke")
    device.launch()
    device.tap("Menu")
    device.tap("Today")
    device.find("09:00",contains=True)
    if sum("09:00" in line for line in visible(device)) != 1:
        raise RuntimeError("A single reminder must survive restart")
    device.tap("Close")
    expect_calls(device,16,"one titled preview, edit/cancel, approve, undo, approve and restart")
