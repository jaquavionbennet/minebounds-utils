"""End-to-end check against the dev client. Start it first: ./gradlew runClient"""
import json, subprocess, sys, threading, time, urllib.error, urllib.request
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def live(*args, ok=True):
    r = subprocess.run([sys.executable, ROOT / "tools/live.py", *args, "--dev"], capture_output=True, text=True, encoding="utf-8")
    assert (r.returncode == 0) == ok, r.stdout + r.stderr
    return (r.stdout + r.stderr).strip()


def state():
    return json.loads(live("state"))


def until(test, what):
    for _ in range(40):
        s = state()
        if test(s):
            return s
        time.sleep(0.25)
    raise AssertionError(f"Timed out waiting for {what}: {json.dumps(s)[:1500]}")


def probe(name):
    return live("exec", str(ROOT / name))


def open_chest():
    probe("tools/probes/OpenChest.java")
    return until(lambda s: len(s.get("menu", {}).get("items", [])) == 5, "chest with 5 stacks")


link = json.loads((ROOT / "run/mbutils/link.json").read_text())
try:
    urllib.request.urlopen(urllib.request.Request(f"http://127.0.0.1:{link['port']}/state", headers={"X-Token": "wrong"}))
    raise AssertionError("bad token accepted")
except urllib.error.HTTPError as e:
    assert e.code == 403

if "position" not in state():
    probe("tools/probes/TestWorld.java")
until(lambda s: "position" in s and s.get("screen") is None or "menu" in s, "test world")

try:
    live("reload", str(ROOT / "tools/selftest"))
    assert state()["modules"] == ["Grab on", "Thrower on", "Auto off"], state()["modules"]

    menu = open_chest()["menu"]
    assert menu["title"] == "Test: Shop/1" and menu["items"][0]["tooltip"][0] == "Test gem 0", menu
    print(probe("tools/probes/Key.java"))
    s = until(lambda s: not s["menu"]["items"] and s["clicksQueued"] == 0, "chest emptied by the key press")
    assert sum(i["count"] for i in s["menu"]["playerItems"]) == 60
    print("ok: key press -> queued clicks -> items moved")

    assert (ROOT / "run/mbutils/menus/Test Shop1.json").exists(), "menu was not recorded"
    open_chest()
    time.sleep(0.5)
    assert len(state()["menu"]["items"]) == 5, "reactive module ran while off"
    probe("tools/selftest/EnableAuto.java")
    probe("tools/probes/OpenChest.java")
    until(lambda s: len(s.get("menu", {}).get("items", [])) == 4, "reactive module taking one stack by itself")
    probe("tools/selftest/EnableAuto.java")
    print("ok: menu recorded, reactive module off by default and works once enabled")

    open_chest()
    assert probe("tools/selftest/QueueThenClose.java") == "5"
    s = until(lambda s: s["clicksQueued"] == 0, "queue dropped")
    assert not s.get("inventory"), s
    print("ok: queue dropped when the menu closes")

    open_chest()
    assert probe("tools/selftest/QueueThenIdle.java") == "5"
    time.sleep(0.5)
    s = state()
    assert len(s["menu"]["items"]) == 5 and s["clicksQueued"] == 0, "clicked while the player was idle"
    print("ok: nothing is clicked while the player is idle")

    live("press", "Thrower")
    assert "Thrower off" in state()["modules"]
    print("ok: failing module switched off, game still running")

    live("reload", str(ROOT / "tools/probes"), ok=False)
    assert len(state()["modules"]) == 3
    print("ok: failed reload keeps the old modules")
finally:
    print(live("reload"))

def crowd():
    """1 = the player in front is drawn, 2 = the fake-player NPC is drawn."""
    probe("tools/probes/CloseScreen.java")
    probe("tools/selftest/Crowd.java")
    for _ in range(40):
        r = probe("tools/selftest/CrowdResult.java")
        if r != "running":
            return r
        time.sleep(0.5)
    raise AssertionError("crowd test never finished")

r = crowd()
assert r == "drawn=3 npc= | drawn=2 npc=attacked interacted | after drawn=3", r
print("ok: hidden players are not drawn and clicks reach the NPC behind them")


def enchants():
    probe("tools/selftest/Enchants.java")
    until_done = time.time() + 85
    while (r := probe("tools/selftest/EnchantsResult.java")) == "running" and time.time() < until_done:
        time.sleep(1)
    buys = "vein modify upgrades BUY(vein 1350) BUY(vein 1500) speculator speculator modify upgrades BUY(speculator 1650) [on] left 500"
    assert r.splitlines() == [
        "off:  [off]",
        "menu: " + buys,  # the next lowest (Blast, 2,300) is too expensive: wait
        f"hidden: /enchants {buys} shown 0",
        "earned: /enchants blast modify upgrades BUY(blast 2300) magnetic magnetic modify upgrades BUY(magnetic 1250) [on] left 450 shown 0",
        "refused: " + "/enchants vein modify upgrades BUY(vein 1350) " * 3 + "[off]",  # reads the menu again before each retry, then gives up
        "short: /enchants [on]",  # 1,345 shows as 1.35K, the price is 1,350
        "maxed: /enchants [off]",
        "slot 5 off: speculator modify upgrades BUY(speculator 1650) blast blast modify upgrades BUY(blast 2300) [on] left 1050",
        "all slots off:  [off] [ʙʟᴀꜱᴛ, ᴍᴀɢɴᴇᴛɪᴄ, ᴠᴇɪɴ ᴍɪɴᴇ, ꜱᴘᴇᴄᴜʟᴀᴛᴏʀ, ꜱᴜʀɢᴇ]",
        "all back on: []",
    ], r
    print("ok: auto-upgrade buys the lowest enchant with the menu open or hidden, waits when short, stops when refused or maxed")


enchants()


def map_finder():
    saved = ROOT / "run/config/mbutils-places.json"
    saved.write_text("[]", encoding="utf-8")
    live("reload")
    probe("tools/selftest/FakeMap.java")
    until_done = time.time() + 20
    while (r := probe("tools/selftest/FakeMapResult.java")) == "running" and time.time() < until_done:
        time.sleep(0.5)
    # Undiscovered mine, hovered camp with its name; the one-off and the parked icon are not kept.
    assert r.splitlines() == ["first [?:null@0][\uaaad:Bear Cave@0][][]", "discovered [\ua8f2:null@0]", "saved true"], r
    saved.write_text(json.dumps([{"icon": "?", "x": -234, "z": 96}, {"icon": "\ua8f0", "x": 10, "z": 10}]), encoding="utf-8")
    live("reload")
    r = probe("tools/selftest/FinderClicks.java")
    assert r.startswith("candidates shown true, target B icon ? at -234,96, closed true"), r
    assert '"label":"B"' in saved.read_text(encoding="utf-8")
    print("ok: map icons are recorded, unknown mines can be labelled and found by letter")


map_finder()


def backpack():
    probe("tools/selftest/FakeBackpack.java")
    until_done = time.time() + 20
    while (r := probe("tools/selftest/FakeBackpackResult.java")) == "running" and time.time() < until_done:
        time.sleep(0.5)
    assert r.splitlines() == [
        "first opening: [stone=128, copper_ore=63, Rare Map=1] free 14",
        "first opening: [stone=128, copper_ore=63, Rare Map=1] free 14",
        "opened: [stone=128, copper_ore=63, Rare Map=1] free 14",
        "mined: [stone=128, copper_ore=65, Rare Map=1, coal_block=1] free 12",  # two breaks in one tick, then one more
        "popups: [stone=128, copper_ore=68, Rare Map=1] free 13",
        "area: [stone=128, copper_ore=68, Rare Map=1, granite=3] free 12",
        "someone else: [stone=128, copper_ore=68, Rare Map=1, granite=3] free 12",
        "before refusal: [stone=129, copper_ore=68, Rare Map=1, granite=3] free 11",
        "refused: [stone=128, copper_ore=68, Rare Map=1, granite=3] free 12",
        "refine: [stone=128, copper_ore=68, Rare Map=1] free 13",  # a running total, 1 then 3
        "refine again: [stone=128, copper_ore=67, Rare Map=1] free 13",
        "lag: [stone=129, copper_ore=67, Rare Map=1] free 12",
        "blast: [stone=129, copper_ore=67, Rare Map=1] free 12",  # Blast and Scholar give nothing
        "learned: [stone=129, copper_ore=67, granite=3, Rare Map=1] free 11",  # the backpack shows Blast did
        "blast now gives drops: [stone=130, copper_ore=67, granite=6, Rare Map=1] free 11",
        "full: [stone=130, copper_ore=67, granite=6, Rare Map=1, dirt=704] free 0",
        "chat: [stone=130, copper_ore=67, granite=6, Rare Map=1, dirt=704] free 0",
        "sold: [Rare Map=1] free 17",
    ], r
    print("ok: backpack overlay counts mining, enchants and sales, and ignores other players")


backpack()


def mines():
    probe("tools/selftest/FakeMines.java")
    until_done = time.time() + 15
    while not (r := probe("tools/selftest/FakeMinesResult.java")).endswith("in a minute") and time.time() < until_done:
        time.sleep(0.5)
    time.sleep(1)  # the check runs beside the game
    r = probe("tools/selftest/FakeMinesResult.java")
    assert r == "[0% Mine G, 20% Mine G 2, 30% Mine G, 50% Mine G] next in a minute", r  # not the one with a gap, nor the one full of note blocks
    print("ok: closed mines are measured once a minute and named, also when they share a wall; light blocks count as empty")


mines()


def npcs():
    probe("tools/selftest/FakeNpcs.java")
    want = "known [Alice - Pet Trainer, Bob - Tailor, Carl - Ghost] tags [Alice - Pet Trainer, Bob - Tailor] trails 2 ok true past the wall true steps true"
    until_done = time.time() + 12
    while (r := probe("tools/selftest/FakeNpcsResult.java")) != want and time.time() < until_done:
        time.sleep(0.5)
    assert r == want, r
    print("ok: trails lead to every NPC that can be reached on foot, around walls and up steps")


npcs()


def stats():
    got = []

    class Server(BaseHTTPRequestHandler):
        def answer(self):
            got.append((self.command, json.loads(self.rfile.read(int(self.headers["Content-Length"])))))
            self.send_response(200)
            self.end_headers()
            self.wfile.write(b'{"v":1,"at":1,"players":7,"minutes":10,"builds":[],"parts":[],"sources":{}}')
        do_POST = do_DELETE = answer
        log_message = lambda *a: None

    server = HTTPServer(("127.0.0.1", 0), Server)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    (ROOT / "run/stats-port.txt").write_text(str(server.server_port))
    (ROOT / "run/config/mbutils-stats.json").unlink(missing_ok=True)
    x, _, z = (int(n) for n in state()["position"].split(", "))
    (ROOT / "run/config/mbutils-places.json").write_text(json.dumps([{"icon": "\ua8f6", "x": x, "z": z}]), encoding="utf-8")
    probe("tools/selftest/StatsServer.java")
    live("reload")
    probe("tools/selftest/FakeMining.java")
    until_done = time.time() + 20
    while not got and time.time() < until_done:
        time.sleep(0.25)
    time.sleep(0.5)
    r = probe("tools/selftest/StatsResult.java")
    assert r == "mined 2.5 players 7 status ''", r
    time.sleep(0.5)
    (_, sent), (method, deleted) = got
    me = sent.pop("id")
    # The same report the server's tests use. Gains before mining don't count, named ones are part of the plain ones, and stored XP comes later.
    assert sent == json.loads((ROOT / "tools/selftest/data/report.json").read_text()), sent
    assert method == "DELETE" and deleted == {"id": me} and len(me) == 32, deleted
    print("ok: gains are counted by source only while mining, sent under a random id, and deleted on request")


stats()


def discord():
    """After stats(), so the HUD still shows prestige 1 and 38.6K gems."""
    (ROOT / "run/config/mbutils-guild.txt").unlink(missing_ok=True)
    probe("tools/selftest/FakeDiscord.java")
    live("reload")
    until_done = time.time() + 45  # Updates are 15 seconds apart, and it lets go 10 seconds after the world or module is gone.
    while (r := probe("tools/selftest/FakeDiscordResult.java")).count("\n") < 3 and time.time() < until_done:
        time.sleep(0.5)
    hello, first, second, end = r.splitlines()
    assert json.loads(hello[2:]) == {"v": 1, "client_id": "123"} and hello[0] == "0", hello
    sent = json.loads(first[2:])
    card = sent["args"]["activity"]
    assert first[0] == "1" and sent["cmd"] == "SET_ACTIVITY", first
    assert (card["details"], card["state"]) == ("Prestige 1 | Gems: 38.6K | No Guild", "Using MineBounds Utils"), card
    assert card["buttons"] == [{"label": "Get MineBounds Utils", "url": "https://github.com/jaquavionbennet/minebounds-utils"}], card
    assert json.loads(second[2:])["args"]["activity"]["details"] == "Prestige 1 | Gems: 38.6K | The_Best 1", second
    assert end == "closed", end
    print("ok: Discord gets a card with prestige, gems and guild, and it goes away when switched off")


discord()
print("ALL OK")
