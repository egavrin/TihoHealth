"""Build the single offline walkthrough from the same fictional material as the Android checks."""
import argparse
import base64
from hashlib import sha256
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DEMO = ROOT / "docs/demo"


def b64(data):
    return base64.b64encode(data).decode("ascii")


def bundle():
    html = (DEMO / "index.html").read_text(encoding="utf-8")
    css = (DEMO / "demo.css").read_text(encoding="utf-8")
    js = (DEMO / "demo.js").read_text(encoding="utf-8")
    allowed = {
        "visit-en.mp3": "audio/mpeg",
        "visit-ru.mp3": "audio/mpeg",
        "../../app/src/main/res/drawable-nodpi/lake.webp": "image/webp",
        **{f"{name}-{page}.jpg": "image/jpeg" for name in ("harbor", "mayak") for page in (1, 2)},
    }
    for name, mime in allowed.items():
        if js.count("'" + name + "'") != 1:
            raise ValueError("Expected one explicit local reference to " + name)
        body = (DEMO / name).read_bytes()
        js = js.replace("'" + name + "'", "'data:" + mime + ";base64," + b64(body) + "'")

    if "</script" in js.lower() or "</style" in css.lower():
        raise ValueError("Unsafe inline content")
    script = "sha256-" + b64(sha256(js.encode()).digest())
    style = "sha256-" + b64(sha256(css.encode()).digest())
    html = html.replace("img-src 'self' data:; media-src 'self' data:", "img-src data:; media-src data:")
    html = html.replace("script-src 'self'", f"script-src '{script}'").replace("style-src 'self'", f"style-src '{style}'")
    html = html.replace('<link rel="stylesheet" href="demo.css">', "<style>" + css + "</style>")
    html = html.replace('<script defer src="demo.js"></script>', "")
    html = html.replace("</body>", "<script>" + js + "</script>\n</body>")
    if "'self'" in html or '<script src=' in html or "connect-src 'none'" not in html:
        raise ValueError("Expected a self-contained demo with network connections disabled")
    return html.encode("utf-8")


if __name__ == "__main__":
    command = argparse.ArgumentParser(description=__doc__)
    command.add_argument("output", type=Path, help="Path for the standalone HTML file")
    target = command.parse_args().output
    if target.suffix.lower() != ".html" or target.resolve() == (DEMO / "index.html").resolve():
        command.error("Choose a separate output .html file")
    content = bundle()
    target.write_bytes(content)
    print(f"{target.name} · {len(content)} bytes · SHA-256 {sha256(content).hexdigest()}")
