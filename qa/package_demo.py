"""Build the single offline walkthrough from the same fictional material as the Android checks."""
import argparse
import base64
import json
import re
from hashlib import sha256
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DEMO = ROOT / "docs/demo"


def b64(data):
    return base64.b64encode(data).decode("ascii")


def previous_demo():
    """Rebuild the interactive text sandbox paired with the public 0.11 release."""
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


def bundle():
    """Validate the offline walkthrough as committed, including its exact inline CSP hashes."""
    html = (DEMO / "conversation.html").read_text(encoding="utf-8")
    for tag, directive in (("script", "script-src"), ("style", "style-src")):
        block = html.split(f"<{tag}>", 1)[1].split(f"</{tag}>", 1)[0].encode()
        if f"{directive} 'sha256-{b64(sha256(block).digest())}'" not in html:
            raise ValueError(f"Check the reviewed {tag} block and content policy")
    if any(rule not in html for rule in ("default-src 'none'", "connect-src 'none'", "img-src data:",
                                         "media-src data:", "form-action 'none'")):
        raise ValueError("Expected an offline content policy")
    if re.search(r'<(?:iframe|input|form)\b|<script\s+[^>]*src=', html, re.I):
        raise ValueError("Unexpected input, page or script")

    def data(name):
        return json.loads(html.split(f'id="{name}">', 1)[1].split("</script>", 1)[0])

    sample = data("journey")
    states = sample["states"]
    assets = data("assets")
    reached, queue = set(), ["start"]
    while queue:
        name = queue.pop()
        if name in reached:
            continue
        reached.add(name)
        state = states[name]
        if len(sample["russian"][name]) != len(state["links"]) + 2:
            raise ValueError(f"Missing translation in {name}")
        queue.extend(link[1] for link in state["links"])
    if reached != set(states) or {s["shot"] for s in states.values()} | {"voice"} != set(assets):
        raise ValueError("Unreachable scenes or missing files")
    for name, uri in assets.items():
        prefix = "data:audio/mpeg;base64," if name == "voice" else "data:image/webp;base64,"
        if not uri.startswith(prefix) or not base64.b64decode(uri[len(prefix):], validate=True):
            raise ValueError(f"Invalid embedded sample {name}")
    return html.encode("utf-8")


if __name__ == "__main__":
    command = argparse.ArgumentParser(description=__doc__)
    command.add_argument("output", type=Path, help="Path for the standalone HTML file")
    command.add_argument("--legacy", action="store_true", help="Rebuild the older 0.11 demo")
    args = command.parse_args()
    target = args.output
    if target.suffix.lower() != ".html" or target.resolve() in {
        (DEMO / name).resolve() for name in ("index.html", "conversation.html")
    }:
        command.error("Choose a separate output .html file")
    content = previous_demo() if args.legacy else bundle()
    target.write_bytes(content)
    print(f"{target.name} · {len(content)} bytes · SHA-256 {sha256(content).hexdigest()}")
