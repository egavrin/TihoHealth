"""Black-box acceptance check for the synthetic journey in docs/ANDROID17.md.

python3 qa/check_journal.py old.zip upgraded.zip two-notes.zip undone.zip
All ZIPs must be app exports, never a private database. No JSON modifications.
"""
import json
import sys
from hashlib import sha256
from zipfile import ZipFile


def read(path):
    with ZipFile(path) as archive:
        assert len(archive.namelist()) == len(set(archive.namelist()))
        data = json.loads(archive.read("records.json"))
        media = {
            name: sha256(archive.read(name)).digest()
            for name in archive.namelist()
            if name != "records.json"
        }
        rows = {r["id"]: r for r in data["records"]}
        assert len(rows) == len(data["records"]), "duplicate record ids"
        return data, rows, media


def check(paths):
    assert len(paths) in (2, 4), "supply 2 or 4 fictional exports"
    (original, rows, media), upgraded = map(read, paths[:2])
    assert rows and media, "an empty installation cannot test this upgrade"
    assert original == upgraded[0] and media == upgraded[2], "upgrade mutated user data"
    assert any(r["kind"] == "visit" for r in rows.values())
    assert any(r["kind"] == "labSource" for r in rows.values())
    assert any(r["kind"] == "task" and r.get("state") == "waiting"
               and r.get("sourceId") in rows for r in rows.values())
    print(f"PASS upgrade · {len(rows)} records and {len(media)} files identical")
    if len(paths) == 2:
        return
    (_, saved, saved_media), (_, undone, after_media) = map(read, paths[2:])
    assert all(saved.get(i) == row for i, row in rows.items()), "pre-existing record changed"
    added = [r for i, r in saved.items() if i not in rows]
    assert len(added) == 2, "save two of three once, even after a double tap"
    assert all(r["kind"] == "journal" and not r.get("sourceId") for r in added)
    assert {r["note"] for r in added} == {"Гулял у причала", "Пришёл бланк"}
    assert media == saved_media == after_media, "unapproved attachment or original changed"
    assert rows == undone, "undo did not restore original records"
    print("PASS partial save and undo · original waiting items untouched")


if __name__ == "__main__":
    check(sys.argv[1:])
