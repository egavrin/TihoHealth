"""Check two fictional ZIP exports from the documented upgrade scenario."""
import json
import sys
from collections import Counter
from zipfile import ZipFile

def contents(path):
    with ZipFile(path) as archive:
        return {name: archive.read(name) for name in archive.namelist()}

before, after = map(contents, sys.argv[1:3])
assert before == after, "Records or attachments changed during upgrade"
rows = json.loads(after["records.json"])["records"]
counts = Counter(row["kind"] for row in rows)
assert counts == dict(steps=6, sleep=6, activity=3, meal=2, mood=1, visit=2, source=1, task=1), counts
steps = [r for r in rows if r["kind"] == "steps"]
assert sorted(r["value"] for r in steps) == list(range(4100, 4700, 100))
assert all("qa.tiho.alpha" in r["source"] and "qa.tiho.beta" in r["source"] for r in steps)
assert {r["date"] for r in rows if r["kind"] == "visit"} == {"2026-12-16", "2026-12-24"}
assert not any(r["title"] in ("Cinema", "Outside") for r in rows)
assert len({r["id"] for r in rows}) == len(rows)
task = next(r for r in rows if r["kind"] == "task")
source = next(r for r in rows if r["id"] == task["sourceId"])
assert source["kind"] == "source" and task["state"] == "waiting"
assert not {"deadline", "due", "dueDate"}.intersection(task)
assert set(after) == {"records.json", "sources/" + source["audio"], "sources/" + source["photo"]}
assert all(after.values())
assert b"synthetic-invalid-value" not in after["records.json"]
print("PASS", len(rows), "records and two attachments identical across upgrade")
print("PASS", dict(counts))
print("PASS", sorted(r["value"] for r in steps), "two writers per daily aggregate")
print("PASS only selected calendar event, rescheduled visit, waiting task linked to photo and audio")
