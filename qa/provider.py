"""A deterministic service double for the disposable .study build. No outbound connections."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from datetime import date, timedelta
import argparse
import json
import time

DUMMY = "tiho-emulator-only"


def decision(**kwargs):
    answer = dict(mode="quiet", title="", detail="", category="journal", widget="none",
                  page=0, sources=[], action="none", label="", request="", reviewOn="",
                  resolves=[], remember="", replaces="", mealName="", lower=0, upper=0,
                  portion=0, target="", plannedDay="", plannedTime="")
    answer.update(kwargs)
    return answer


def text_message(view):
    return {"type": "message", "content": [{"type": "output_text", "text": json.dumps(view, ensure_ascii=False)}]}


def reply(req):
    assert req.get("store") is False
    items = req["input"]
    if req.get("text",{}).get("format",{}).get("name") == "calendar_visits":
        rows = json.loads(items)
        assert all(set(row)=={"index","title"} for row in rows)
        assert 0 < len(rows) <= 40
        return [text_message({"visits":[row["index"] for row in rows if row["title"]=="Bluebird appointment"]})]
    if req.get("tools") and req["tools"][0].get("type") == "web_search":
        assert req["max_tool_calls"] == 1 and isinstance(items,str) and items == "Dental practices, Example Park"
        content = dict(type="output_text", text="Fictional practice · Example Park (source)",
                       annotations=[dict(type="url_citation",url="https://example.org/fictional",start_index=35,end_index=41)])
        return [{"type":"web_search_call","status":"completed"},{"type":"message","content":[content]}]
    if req.get("instructions", "").startswith("Extract only visible text"):
        assert len(items)==1 and len(items[0]["content"])==2
        assert items[0]["content"][1]["type"]=="input_image"
        return [{"type":"message","content":[{"type":"output_text","text":
                 "Памятка перед встречей. Взять с собой синюю папку. Ландыш. Дата исследования: 12.12.2026. Вымышленный пример."}]}]
    if isinstance(items, str) or "text" not in req:
        return [text_message("OK")]
    content = items[0]["content"]
    if isinstance(content, list):
        content = content[0]["text"]
    turn = json.loads(content)
    msg = turn.get("message", "")
    scope = turn.get("scope", "")
    names = [t["name"] for t in req.get("tools", []) if t.get("type") == "function"]
    if scope == "priority":
        assert set(turn) == {"scope","today","priority"} and not msg
        if turn["priority"] != "LUNCH":
            return [text_message(decision())]
        if len(items) == 1:
            assert names == ["read_journal"]
            available = req["tools"][0]["parameters"]["properties"]["sources"]["items"]["enum"]
            assert set(available) <= {"meals","calendar"}
            if "meals" not in available:
                return [text_message(decision())]
            return [{"type":"function_call","name":"read_journal","call_id":"goal_meal",
                     "arguments":json.dumps({"sources":["meals"]})}]
        result = json.loads(items[-1]["output"])
        assert set(result) == {"meals"} and all(set(x) == {"ref","date","title"} for x in result["meals"])
        meal = result["meals"][0]
        return [text_message(decision(action="repeat",request=meal["title"],label="Plan this lunch",
                                      target=meal["ref"],sources=["meals"]))]
    if msg == "Offer an impossible slot":
        if len(items)==1:
            return [{"type":"function_call","name":"read_journal","call_id":"impossible",
                     "arguments":json.dumps({"sources":["calendar"]})}]
        days_later = (date.fromisoformat(turn["today"])+timedelta(days=14)).isoformat()
        return [text_message(decision(action="reminder",label="Use invented slot",request="Unavailable slot",
                                      plannedDay=days_later,plannedTime="14:00",sources=["calendar"]))]
    if scope in ("document", "summary"):
        assert not names and not turn.get("previous") and not turn.get("open")
        assert all(k not in turn for k in ("memory", "meals", "steps", "calendar", "sleep"))
        if turn.get("totalPages") == 1:
            assert len(turn["untrustedPages"])==1
            assert "синюю папку" in turn["untrustedPages"][0]["text"]
            return [text_message(decision(mode="answer",title="A note for your visit",
                                          detail="Bring the blue folder.",widget="document",page=1))]
        if msg == "Out of scope":
            return [{"type": "function_call", "name": "read_journal", "call_id": "call_1",
                     "arguments": json.dumps({"sources": ["memory"]})}]
        if msg == "Wrong page":
            return [text_message(decision(mode="answer", title="Invalid page", widget="document", page=80))]
        return [text_message(decision(mode="answer", title="Preparing for your visit",
                                      detail="Bring the blue folder and put your questions inside it.",
                                      widget="document", page=2))]
    if scope == "event":
        return [text_message(decision(mode="answer", title="You wanted to revisit this plan.",
                                      action="reminder", label="Choose a time", request="Check the visit plan"))]
    if msg == "Network interruption":
        raise ConnectionError
    if msg == "Slow answer":
        time.sleep(8)
        return [text_message(decision(mode="answer", title="Cancelled answer must not appear"))]
    if msg == "Bring lunch tomorrow":
        return [text_message(decision(action="reminder",request="Pack lunch",label="Choose a time",
                                      plannedDay=(date.fromisoformat(turn["today"])+timedelta(days=1)).isoformat()))]
    if msg == "Call the clinic at nine tomorrow":
        return [text_message(decision(mode="answer",title="Call the clinic",action="reminder",
                                      request="Call the clinic",label="Set reminder",plannedTime="09:00",
                                      plannedDay=(date.fromisoformat(turn["today"])+timedelta(days=1)).isoformat()))]
    if msg == "Permission check":
        raise PermissionError()
    if msg == "Find my folder":
        return [text_message(decision(mode="answer",title="Search this device",action="find_file",request="Harbor"))]
    if msg == "Repeat my lunch":
        if len(items)==1:
            return [{"type":"function_call","name":"read_journal","call_id":"call_meal",
                     "arguments":json.dumps({"sources":["meals"]})}]
        meal = json.loads(items[-1]["output"])["meals"][0]
        return [text_message(decision(action="repeat",request=meal["title"],label="Make a lunch plan",
                                      target=meal["ref"],sources=["meals"]))]
    if msg == "I need to book a routine visit":
        return [text_message(decision(category="care", action="reminder",
                                      label="Remind me to book", request="Book a routine visit"))]
    if msg == "My doctor ordered a blood test":
        return [text_message(decision(category="care", action="reminder",
                                      label="Remind me about the test", request="Follow up on the requested test"))]
    if msg in ("I no longer plan to book a routine visit", "I no longer need to take the blood test"):
        previous = "My doctor ordered a blood test" if "blood test" in msg else "I need to book a routine visit"
        affected = [i["ref"] for i in turn["open"] if i["original"] == previous]
        assert len(affected) == 1
        return [text_message(decision(resolves=affected))]
    if msg == "Please remember I like early walks":
        return [text_message(decision(remember="I like early walks"))]
    if msg == "Show my steps" or msg == "What do I like":
        source = "steps" if msg == "Show my steps" else "memory"
        if len(items) == 1:
            return [{"type": "function_call", "name": "read_journal", "call_id": "call_1",
                     "arguments": json.dumps({"sources": [source]})}]
        data = json.loads(items[-1]["output"])
        if not data[source]:
            return [text_message(decision(mode="answer", title="No readings available"))]
        if source == "steps":
            return [text_message(decision(mode="answer", title="Your recorded steps", widget="steps", sources=["steps"]))]
        return [text_message(decision(mode="answer", title="You prefer early walks", sources=["memory"]))]
    if msg == "Remind me in six months":
        return [text_message(decision(action="reminder", label="Review this intention",
                                      request="Review the plan", reviewOn=(date.today()+timedelta(days=180)).isoformat()))]
    if msg == "What is closer":
        assert turn.get("previous")
        return [text_message(decision(mode="answer", title="The river walk is closer"))]
    if msg in ("Find a short walk", "Spoken question about a walk"):
        return [text_message(decision(mode="answer", title="Try a walk by the river", category="movement"))]
    if msg == "Find a nearby clinic":
        return [text_message(decision(action="search", label="Find a clinic", request="Dental practices, Example Park"))]
    if msg == "Bad citation":
        return [text_message(decision(mode="answer", title="This must be rejected", sources=["sleep"]))]
    if msg == "Half of that":
        return [text_message(decision(action="portion", target=turn["previous"][-1]["ref"], portion=50))]
    if msg == "Today I had steamed vegetables" or (
        isinstance(items[0]["content"], list) and any(c["type"] == "input_image" for c in items[0]["content"])
    ):
        return [text_message(decision(mode="answer", title="Lunch with vegetables", mealName="Vegetables",
                                      lower=450, upper=600, portion=100, category="food", widget="meal"))]
    return [text_message(decision())]


class Service(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def body(self):
        if self.headers.get("Transfer-Encoding") == "chunked":
            chunks = []
            while True:
                size = int(self.rfile.readline(), 16)
                if size == 0:
                    self.rfile.readline()
                    return b"".join(chunks)
                chunks.append(self.rfile.read(size))
                self.rfile.readline()
        return self.rfile.read(int(self.headers.get("Content-Length", "0")))

    def send_json(self, response, status=200):
        data = json.dumps(response, ensure_ascii=False).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        if self.headers.get("Authorization") == "Bearer " + DUMMY and self.path == "/v1/models":
            self.send_json({"data": []})
        else:
            self.send_json({"error": {"code": "invalid_api_key"}}, 401)

    def do_POST(self):
        if self.headers.get("Authorization") != "Bearer " + DUMMY:
            self.send_json({}, 401)
            return
        raw = self.body()
        record = dict(time=time.time(), path=self.path, bytes=len(raw))
        if hasattr(self.server,"ledger"):
            self.server.ledger.append(record)
        print(json.dumps(record), flush=True)
        if self.path == "/v1/audio/transcriptions":
            time.sleep(1)
            self.send_json({"text": "Spoken question about a walk"})
            return
        try:
            response = reply(json.loads(raw))
        except PermissionError:
            self.send_json({"error":{"code":"missing_scope","message":"Private diagnostic string"}},403)
            return
        except ConnectionError:
            self.send_json({}, 503)
            return
        self.send_json({"output": response, "status": "completed"})


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--local-study", required=True, action="store_true")
    parser.parse_args()
    ThreadingHTTPServer(("127.0.0.1", 18739), Service).serve_forever()
