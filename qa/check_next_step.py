"""Compare synthetic exports before preview and after a single user-approved action."""
import argparse
from check_log import snapshot


def single(rows, pred):
    selected = [r for r in rows if pred(r)]
    assert len(selected) == 1, f"Expected one matching row, got {len(selected)}"
    return selected[0]


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("action", choices=("unchanged", "brief", "reminder", "lunch"))
    cli.add_argument("before")
    cli.add_argument("after")
    cli.add_argument("--visit")
    cli.add_argument("--file")
    cli.add_argument("--source")
    args = cli.parse_args()
    first, media = snapshot(args.before)
    after, later = snapshot(args.after)
    assert first and media == later, "An original attachment was lost, added or modified"
    assert first.keys() <= after.keys()
    assert all(after[key] == value for key, value in first.items()), "Existing record mutated"
    added = [r for key, r in after.items() if key not in first]
    if args.action == "unchanged":
        assert first == after
        print("PASS opening, cancelling or dismissing changed no records or media")
        return
    row = single(added, lambda r: True)
    if args.action == "brief":
        assert args.visit and args.file
        visits = [r for r in first.values() if r["kind"] == "visit"]
        assert len(visits) > 1, "Exercise ambiguity with two real choices"
        visit = single(visits, lambda r: r["title"] == args.visit)
        doc = single(first.values(), lambda r: r["kind"] == "labSource" and r["title"] == args.file)
        task = single(first.values(), lambda r:
                      r.get("state") == "waiting" and doc["id"] in r.get("resultIds", []) and
                      r.get("upcomingVisitId") == visit["id"])
        assert row.get("careBrief") and row["visitId"] == visit["id"]
        assert set(row["relatedIds"]) == {doc["id"], task["id"], visit["id"]}
        assert args.file in row["note"] and args.visit in row["note"]
        assert all(v["title"] not in row["note"] for v in visits if v != visit)
        assert not row.get("remindAt")
        print("PASS one scoped brief references exactly one visit, waiting item and original")
    else:
        origin = first[row["sourceId"]]
        assert args.source
        if args.action == "reminder":
            assert origin["originalText"] == args.source
            assert row["kind"] == "task" and row.get("state") == "planned" and row["remindAt"] > 0
            print("PASS one planned reminder linked to the original message")
        else:
            assert origin["kind"] == "meal" and origin["title"] == args.source
            assert row["kind"] == "routine" and not row.get("remindAt")
            assert not row.get("calendarKey")
            print("PASS one plan from a past meal, no intake, alarm or calendar entry")


if __name__ == "__main__":
    main()
