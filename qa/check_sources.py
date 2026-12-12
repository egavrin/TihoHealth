"""Check fictional exported records before and after the provider actions in calendar_fixture.py."""
import argparse
from datetime import datetime
from zoneinfo import ZoneInfo
from check_log import snapshot


def main():
    cli = argparse.ArgumentParser()
    cli.add_argument("first")
    cli.add_argument("changed")
    cli.add_argument("again")
    cli.add_argument("--calendar", action="store_true")
    cli.add_argument("--health", action="store_true")
    args = cli.parse_args()
    assert args.calendar or args.health
    initial, updated, retry = [snapshot(p)[0] for p in (args.first, args.changed, args.again)]

    def imported(rows, prefix):
        return {k: r for k, r in rows.items() if k.startswith(prefix)}

    if args.calendar:
        before, after, once_more = [imported(x, "calendar-") for x in (initial, updated, retry)]
        assert len(before) == 1
        k, visit = next(iter(before.items()))
        assert visit["title"] == "Demo clinic · Cedar"
        assert after[k]["title"] == visit["title"]
        assert after[k]["visitAt"] != visit["visitAt"]
        assert datetime.fromtimestamp(after[k]["visitAt"] / 1000, ZoneInfo(after[k]["visitZone"])).hour == 15
        assert all(v["title"] in ("Demo clinic · Cedar", "Demo clinic · Lake") for v in after.values())
        assert len(after) == len({v["calendarKey"] for v in after.values()})
        assert not any(marker in str(after) for marker in ("DESCRIPTION_ONLY", "PLACE_ONLY"))
        assert after == once_more, "A repeated refresh rewrote calendar entries"
        print("PASS same visit moved, scope respected, unchanged on repeated refresh")
    if args.health:
        before, after, once_more = [imported(x, "hc-") for x in (initial, updated, retry)]
        assert before
        assert not any(v["title"] == "Demo nap" for v in before.values())
        assert len([v for v in after.values() if v["title"] == "Demo nap"]) == 1
        assert after == once_more, "A repeated refresh rewrote Health Connect entries"
        assert all(v == after[k] for k, v in before.items())
        print("PASS late session added once, earlier readings unchanged")


if __name__ == "__main__":
    main()
