"""Saves every distinct state of every menu the player opens (read only) to mbutils/watch/, until 15 s after the last one closes."""
import json, time, urllib.request
from pathlib import Path

GAME = Path(__file__).resolve().parent.parent.parent
out = GAME / "mbutils/watch"
out.mkdir(exist_ok=True)
seen, last, n, screen = set(), None, 0, None
end = time.time() + 3000
while time.time() < end:
    try:
        link = json.loads((GAME / "mbutils/link.json").read_text())
        req = urllib.request.Request(f"http://127.0.0.1:{link['port']}/state", headers={"X-Token": link["token"]})
        s = json.loads(urllib.request.urlopen(req, timeout=10).read())
    except (OSError, ValueError):
        time.sleep(3)
        continue
    if s.get("screen") != screen:
        screen = s.get("screen")
        print(time.strftime("%H:%M:%S"), "screen:", screen, flush=True)
    if s.get("menu"):
        last = time.time()
        key = json.dumps([s["menu"].get("title"), s["menu"].get("items")])
        if key not in seen:
            seen.add(key)
            n += 1
            (out / f"{int(last)}-{n:03}.json").write_text(json.dumps(s, ensure_ascii=False, indent=1), "utf-8")
    elif last and time.time() - last > 15:
        break
    time.sleep(0.3)
print(n, "menu states saved to", out)
