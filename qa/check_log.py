"""Black-box checks over fictional ZIP exports made through Settings on an installed app."""
import argparse
from hashlib import sha256
import json
from zipfile import ZipFile


def snapshot(path):
    with ZipFile(path) as archive:
        data = json.loads(archive.read("records.json"))
        rows = {row["id"]: row for row in data["records"]}
        assert len(rows) == len(data["records"]), "duplicate record id"
        media = {p: sha256(archive.read(p)).hexdigest() for p in archive.namelist()
                 if p.startswith("sources/")}
        for item in rows.values():
            for key in ("audio", "photo"):
                if item.get(key):
                    assert "sources/" + item[key] in media, "lost an original"
        return rows, media


def check(args):
    rows, media = snapshot(args.after)
    if args.before:
        old, files = snapshot(args.before)
        assert old and files
        for key, value in old.items():
            assert rows[key] == value, f"prior row {key} changed"
        assert files.items() <= media.items(), "prior media changed"
        print("PASS upgrade preserved", len(old), "rows and", len(files), "files")
    if args.text:
        matches = [r for r in rows.values() if r.get("originalText") == args.text]
        assert len(matches) == 1, "Send must retain exactly one original"
        message = matches[0]
        if args.voice:
            assert message.get("audio"), "missing replayable clip"
        derived = [r for r in rows.values() if r.get("sourceId") == message["id"]]
        if args.derived is not None:
            assert len(derived) == args.derived, "incorrect number of accepted proposals"
        print("PASS one original,", len(derived), "linked records")
    if args.files is not None:
        docs = [row for row in rows.values() if row["kind"] == "labSource"]
        assert len(docs) == args.files
        assert len({media["sources/" + doc["photo"]] for doc in docs}) == len(docs)
        print("PASS", len(docs), "distinct original documents")
    if args.no_reminder:
        assert not any(r.get("remindAt") for r in rows.values()), "unexpected reminder"
        print("PASS no reminder in export")


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("after")
    cli.add_argument("--before")
    cli.add_argument("--text")
    cli.add_argument("--voice", action="store_true")
    cli.add_argument("--derived", type=int)
    cli.add_argument("--files", type=int)
    cli.add_argument("--no-reminder", action="store_true")
    check(cli.parse_args())
