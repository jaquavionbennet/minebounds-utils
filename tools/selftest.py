"""End-to-end check against the dev client. Start it first: ./gradlew runClient

It has two halves that don't need each other. Both at once, each with its own game:
  ./gradlew runClient                  and  python tools/selftest.py 1
  ./gradlew runClient -PrunDir=run2    and  MBUTILS_RUN=run2 python tools/selftest.py 2
Or name the ones to run, like: python tools/selftest.py patch gold
"""
import hashlib, json, subprocess, sys, tempfile, threading, time, urllib.error, urllib.request, zipfile
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

import live as livelink

ROOT = Path(__file__).resolve().parent.parent
RUN = livelink.RUN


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


link = json.loads((RUN / "mbutils/link.json").read_text())
try:
    urllib.request.urlopen(urllib.request.Request(f"http://127.0.0.1:{link['port']}/state", headers={"X-Token": "wrong"}))
    raise AssertionError("bad token accepted")
except urllib.error.HTTPError as e:
    assert e.code == 403

probe("tools/selftest/FreeMouse.java")
if "position" not in state():
    probe("tools/probes/TestWorld.java")
else:
    probe("tools/probes/CloseScreen.java")  # left open by an earlier run
until(lambda s: "position" in s and s.get("screen") is None or "menu" in s, "test world")
time.sleep(1)
assert probe("tools/selftest/FreeMouse.java") == "in use by the game: true, cursor held: false"
print("ok: the test game leaves the mouse cursor alone")

def modules():
    try:
        live("reload", str(ROOT / "tools/selftest"))
        assert state()["modules"] == ["Grab on", "Thrower on", "Auto off"], state()["modules"]

        menu = open_chest()["menu"]
        assert menu["title"] == "Test: Shop/1" and menu["items"][0]["tooltip"][0] == "Test gem 0", menu
        print(probe("tools/probes/Key.java"))
        s = until(lambda s: not s["menu"]["items"] and s["clicksQueued"] == 0, "chest emptied by the key press")
        assert sum(i["count"] for i in s["menu"]["playerItems"]) == 60
        print("ok: key press -> queued clicks -> items moved")

        assert (RUN / "mbutils/menus/Test Shop1.json").exists(), "menu was not recorded"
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

def hidden_players():
    r = crowd()
    assert r == "drawn=3 npc= | drawn=2 npc=attacked interacted | after drawn=3", r
    print("ok: hidden players are not drawn and clicks reach the NPC behind them")


def enchants():
    probe("tools/selftest/Enchants.java")
    until_done = time.time() + 110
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
        # Magnetic goes first although it has the highest level, and again once it's cheaper than the rest
        "cheapest: magnetic modify upgrades BUY(magnetic 1250) vein vein modify upgrades BUY(vein 1350) magnetic magnetic modify upgrades BUY(magnetic 1400) [on] left 1000 [lowest price first]",
        "level again: []",
        "loaded with the menu open: /enchants vein modify upgrades BUY(vein 1350) [on]",
    ], r
    print("ok: auto-upgrade buys the lowest level or lowest price with the menu open or hidden, waits when short, stops when refused or maxed")


def leaderboard():
    probe("tools/probes/CloseScreen.java")
    probe("tools/selftest/FakeBoards.java")
    until_done = time.time() + 50
    while (r := probe("tools/selftest/FakeBoardsResult.java")) == "running" and time.time() < until_done:
        time.sleep(1)
    lines = r.splitlines()
    assert lines[0].startswith("Gems ") and lines[0].endswith("more, only what fits, 5 buttons"), r
    assert lines[1:3] == ["Gems 90 rows to Player_90=865,000, end", "Guild Level 7 rows to Guild 7 (Lv 1)=989,500, end"], r
    assert int(lines[3].split()[0]) > 30, r
    assert lines[4] == lines[2], r  # a tab clicked while rows are still coming in
    assert lines[5].startswith("Gems ") and lines[5].endswith("end, The server didn't answer. Close this and open it again."), r
    assert lines[6] == "guilds change xp guilds change xp silence", r  # never two questions at once
    print("ok: leaderboards are read page by page into one list, as far as it's scrolled, for players and guilds")


def fake(name):
    probe("tools/probes/CloseScreen.java")
    probe(f"tools/selftest/Fake{name}.java")
    end = time.time() + 40
    while (r := probe(f"tools/selftest/Fake{name}Result.java")) == "running" and time.time() < end:
        time.sleep(1)
    return r


def guild():
    r = fake("Guild")
    lines = r.splitlines()
    row = "{}|{}|19 Dec 2026|0|{}|{}|{};"
    assert lines[0] == "".join(row.format(n, "Owner" if n == "Player_2" else "Member", v, v, {"ME": "85,000", "Player_3": "-500"}.get(n, 0)) for n, v in
                               [("ME", 994), ("Player_2", 995), ("Player_3", 996), ("Player_4", 997), ("Player_5", 998), ("Player_6", 999)]), r
    assert lines[1] == "guild guild members leaderboard myguild down change Gems mine down change Xp mine down guild logs deposit1 deposit2 withdraw1", r
    assert lines[3] == "away: 60 0", r  # standing still for long asks for nothing
    assert lines[4] == "guild guild members, screen null", r  # read without showing the menus
    assert lines[5] == "said Player_4 is online.|Player_7 joined the guild.|Player_2 left the guild.|vault +500 gems, now 356,615.|", r
    assert lines[6] == "asked 2", r
    assert lines[7].startswith("refused: ME|Member|19 Dec 2026|-|-|-|- The guild log didn't open") and lines[8] == "asked for the log 1", r
    print("ok: the guild table joins the members menu with three boards and the vault's log, and changes in the guild are told once")


def chat():
    r = fake("Chat")
    assert r.splitlines() == [
        "2000 kept: {global=2100, guild=61, mod=1, other=1, private=2}",
        "guild: {guild=60}",
        "bar 7cf5c4 text #7CF5C4 #7CF5C4 #FF0000",  # a color of the server's own stays
        "scrolled 5, 5, 6, top stays true",
        "steps [13, 9, 13, 9, 9]",  # 4 more where someone else starts
        "in turns [" + ", ".join(["13"] * 13) + "], 14 lines",
        "all the way up 104 = 104",
        "personal: {private=2}",
        "utils: {mod=1}, gold 1",
        "global: {global=1890, guild=1}",  # someone whose guild's tag is GUILD
        'ctrl+tab true keeps "typed", focus on box true',
        "without history 100 and 100",
        "to all|/gc to guild|/msg Player_3 to the last one|/msg Player_3 still to them|/msg Player_2 to the other|/spawn|/fly|to everyone|to everyone again",
    ], r
    print("ok: chat keeps 2,000 messages, shows only the chosen tab's and sends to where the tab says")


def map_finder():
    saved = RUN / "config/mbutils-places.json"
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
        "full: [stone=130, copper_ore=67, granite=7, Rare Map=1, dirt=704] free 0",  # Reforge added a granite
        "chat: [stone=130, copper_ore=67, granite=7, Rare Map=1, dirt=704] free 0",
        "sold: [Rare Map=1] free 17",
    ], r
    print("ok: backpack overlay counts mining, enchants and sales, and ignores other players")


def mines():
    probe("tools/selftest/FakeMines.java")
    until_done = time.time() + 15
    while not (r := probe("tools/selftest/FakeMinesResult.java")).endswith("in a minute") and time.time() < until_done:
        time.sleep(0.5)
    time.sleep(1)  # the check runs beside the game
    r = probe("tools/selftest/FakeMinesResult.java")
    assert r == "[0% Old Man's Grotto, 20% Mine G 2, 30% Mine G, 50% Mine G, open for 1:02:05 1:01 true] next in a minute", r  # not the one with a gap, nor the one full of note blocks
    print("ok: closed mines are measured once a minute and named, also when they share a wall; light blocks count as empty; a timed one has its name and time left")


def npcs():
    probe("tools/selftest/FakeNpcs.java")
    want = "known [Alice - Pet Trainer, Bob - Tailor, Carl - Ghost] overlaps 0 of 18 rows up to 6 aside in town 16 trails 2 ok true past the wall true steps true"
    until_done = time.time() + 12
    while (r := probe("tools/selftest/FakeNpcsResult.java")) != want and time.time() < until_done:
        time.sleep(0.5)
    assert r == want, r
    print("ok: trails lead to every NPC that can be reached on foot, around walls and up steps, and their names never overlap")


def collectibles():
    """After npcs(), and before anything else changes the HUD or the inventory."""
    (RUN / "config/mbutils-collectibles.json").unlink(missing_ok=True)
    live("reload")
    probe("tools/selftest/FakeCollectibles.java")
    end = time.time() + 15
    while not (r := probe("tools/selftest/FakeCollectiblesResult.java")).startswith("done") and time.time() < end:
        time.sleep(0.3)
    # One of four has a box: the others are claimed, plain furniture, and a name without anything to click.
    assert r.splitlines() == ["done", "before [Red Frog]", "after []", "[MBU] Red Frog claimed: about +200 gems, 3x Golden Carrot.", "[MBU] Red Frog claimed: about +200 gems.",
                              "[MBU] Red Frog claimed: less than your rounded balance can show.", "[MBU] Red Frog claimed: +200 Gems, +50 XP."], r
    print("ok: only unclaimed collectibles get a box, and claiming one says what it gave")

def singles():
    r = probe("tools/selftest/CollectibleOwner.java")
    assert r == "crowd {}; alone 19 {}; alone 20 {A=true}; bare 59 {A=false}; bare 60 {}; chat {B=true}; nothing clicked {}; stays {B=true}; old file {A=false}", r
    print("ok: a label that stays with nobody else there counts for good, and so does what the server says about the one that was clicked")


    r = probe("tools/selftest/BreakParticles.java")
    assert r == "on 65, off 1 saved true and read true, module disabled 65, on 65 saved false", r
    print("ok: block particles can be switched off, others stay")

    r = probe("tools/selftest/TreasureMap.java")
    assert r == "new 4 [Number of blocks not measured yet]; half 4 [~560 / ~1,120 blocks]; other 4 [~1,510 / ~3,000 blocks]; friend 4 [~0 / ~1,120 blocks, usually]; exact 5 [C ]; restarted 4 [~560 / ~1,120 blocks]", r
    print("ok: treasure maps without numbers get them measured")

    probe("tools/selftest/Presets.java")
    until_done = time.time() + 60
    while (r := probe("tools/selftest/PresetsResult.java")) == "running" and time.time() < until_done:
        time.sleep(1)
    assert r.splitlines() == [
        "saved: [{name:Preset 1,enchants:[Arc,Blast],turbo:false,chosen:false},{name:Preset 2,enchants:[Fortune,Surge,X Mine],turbo:false,chosen:false}]",
        "named: [{name:Mining,enchants:[Arc,Blast],turbo:false,chosen:false},{name:Burst,enchants:[Fortune,Surge,X Mine],turbo:true,chosen:true}]",
        "turbo off: [{name:Mining,enchants:[Arc,Blast],turbo:false,chosen:false},{name:Burst,enchants:[Fortune,Surge,X Mine],turbo:false,chosen:true}]",
        "turbo on, round the list: [{name:Mining,enchants:[Arc,Blast],turbo:false,chosen:false},{name:Burst,enchants:[Fortune,Surge,X Mine],turbo:true,chosen:true}]",
        "clicked: . -Fortune IX . -Surge 13 . -X Mine 3 . +Arc 65 . +Blast 14 => [Blast 14, Arc 65]",
        "next: / . -Arc 65 . -Blast 14 . +Fortune IX . +Surge 13 . +X Mine 3 => [X Mine 3, Fortune IX, Surge 13] shown 0",
        "previous: / . -Fortune IX . -Surge 13 . -X Mine 3 . +Arc 65 . +Blast 14 => [Blast 14, Arc 65] shown 0",
        "turbo: / . -Arc 65 . -Blast 14 . +Fortune IX . +Surge 13 . +X Mine 3 => [X Mine 3, Fortune IX, Surge 13] shown 0",
        "over: / . -Fortune IX . -Surge 13 . -X Mine 3 . +Arc 65 . +Blast 14 => [Blast 14, Arc 65] shown 0",
        "short: / . => [Blast 14, Arc 65] shown 0",
        "three presses: / . -Arc 65 . -Blast 14 . +Fortune IX . +Surge 13 . +X Mine 3 => [X Mine 3, Fortune IX, Surge 13] shown 0",
        "replaced: [{name:Mining,enchants:[Fortune,Surge,X Mine],turbo:false,chosen:false},{name:Burst,enchants:[Fortune,Surge,X Mine],turbo:true,chosen:true}]",
        "asked: true",
        "deleted: [{name:Burst,enchants:[Fortune,Surge,X Mine],turbo:true,chosen:true}]",
        "rows 10 from 2, wheel up 1",
        "not owned: / . -Fortune IX . -Surge 13 . -X Mine 3 . +Arc 65 => [Arc 65] shown 0",
        "no answer: / / / => [Blast 14] shown 0 busy false",
    ]
    print("ok: enchant presets are saved, renamed, swapped without the menu, used during Turbo, and never buy anything")


def looks():
    r = probe("tools/selftest/PickaxeLook.java")
    assert r == "coatings 14 bad 0; mine haki 2; menu haki 2; shop plain 1; friend frost 1; stranger plain 1; off plain 1; read 1", r
    print("ok: looks are on the player's own pickaxe and on those of others who share one, not on a shop's")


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
    (RUN / "stats-port.txt").write_text(str(server.server_port))
    (RUN / "config/mbutils-stats.json").unlink(missing_ok=True)
    x, _, z = (int(n) for n in state()["position"].split(", "))
    (RUN / "config/mbutils-places.json").write_text(json.dumps([{"icon": "\ua8f6", "x": x, "z": z}]), encoding="utf-8")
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


def discord():
    """After stats(), so the HUD still shows prestige 1 and 38.6K gems."""
    (RUN / "config/mbutils-guild.txt").unlink(missing_ok=True)
    probe("tools/selftest/FakeDiscord.java")
    live("reload")
    until_done = time.time() + 60  # Updates are 15 seconds apart, and it lets go 10 seconds after the world or module is gone.
    while (r := probe("tools/selftest/FakeDiscordResult.java")).count("\n") < 4 and time.time() < until_done:
        time.sleep(0.5)
    hello, first, second, again, end = r.splitlines()
    assert json.loads(hello[2:]) == {"v": 1, "client_id": "123"} and hello[0] == "0", hello
    sent = json.loads(first[2:])
    card = sent["args"]["activity"]
    assert first[0] == "1" and sent["cmd"] == "SET_ACTIVITY", first
    assert (card["details"], card["state"]) == ("Prestige 1 | Gems: 38.6K | No Guild", "Using MineBounds Utils"), card
    assert card["buttons"] == [{"label": "Get MineBounds Utils", "url": "https://github.com/jaquavionbennet/minebounds-utils"}], card
    assert json.loads(second[2:])["args"]["activity"]["details"] == "Prestige 1 | Gems: 38.6K | The_Best 1", second
    assert json.loads(again[2:])["args"] == json.loads(second[2:])["args"], "the card isn't repeated, so it stays away once Discord drops it"
    assert end == "closed", end
    print("ok: Discord gets a card with prestige, gems and guild, and it goes away when switched off")


def queue():
    probe("tools/probes/CloseScreen.java")
    live("reload")
    if "Queue alert on" in state()["modules"]:
        probe("tools/selftest/Queue.java")
        probe("tools/probes/CloseScreen.java")
    before = int(probe("tools/selftest/Notified.java"))
    on = probe("tools/selftest/Queue.java")
    assert on == "Notify me when in: OFF > Notify me when in: ON", on
    time.sleep(0.3)
    assert int(probe("tools/selftest/Notified.java")) == before, "notified while still waiting"
    probe("tools/probes/CloseScreen.java")  # through the queue: in a world, without the screen
    time.sleep(0.3)
    assert int(probe("tools/selftest/Notified.java")) == before + 1, "no notification"
    off = probe("tools/selftest/Queue.java")
    assert off == "Notify me when in: ON > Notify me when in: OFF", off
    probe("tools/probes/CloseScreen.java")
    time.sleep(0.3)
    assert int(probe("tools/selftest/Notified.java")) == before + 1, "notified while off"
    print("ok: the button on the queue screen sends one notification when the player is in, and none when off")


def patch():
    modules = len(state()["modules"])
    files, published = ROOT / "build/patches", {}
    files.mkdir(exist_ok=True)

    class GitHub(BaseHTTPRequestHandler):
        def do_GET(self):
            version = self.path.rsplit("/v", 1)[1]
            self.send_response(200 if version in published else 500 if version == "99.5.0" else 404)
            self.end_headers()
            self.wfile.write(json.dumps({"assets": [{"name": "other.jar", "digest": None}, {"name": "x.jar", "digest": "sha256:" + published.get(version, "")}]}).encode())
        log_message = lambda *a: None

    server = HTTPServer(("127.0.0.1", 0), GitHub)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    (RUN / "github-port.txt").write_text(str(server.server_port))
    compiled = {str(f.relative_to(ROOT / "build/classes/java/main")).replace("\\", "/"): f.read_bytes() for f in (ROOT / "build/classes/java/main").rglob("*.class") if not f.name.startswith("Bridge")}  # as in a release
    about = (ROOT / "build/resources/main/fabric.mod.json").read_text()
    number = json.loads(about)["version"]

    def jar(version, publish=True, change={}, edit=lambda t: t):
        path = files / f"{version}.jar"
        with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
            z.writestr("fabric.mod.json", edit(about.replace(f'"version": "{number}"', f'"version": "{version}"')))
            for name, data in {**compiled, **change}.items():
                if data is not None:
                    z.writestr(name, data)
        if publish:
            published[version] = hashlib.sha256(path.read_bytes()).hexdigest()
        return path

    def variant(file, old, new, others=()):
        """One class compiled from changed source, against the real rest."""
        with tempfile.TemporaryDirectory(dir=ROOT / "build") as out:
            source = Path(out) / file
            text = (ROOT / "src/main/java/mbutils" / file).read_text("utf-8")
            assert old in text
            source.write_text(text.replace(old, new), "utf-8")
            livelink.javac([source], out)
            return {"mbutils/" + f.name: f.read_bytes() for f in (Path(out) / "mbutils").glob("*.class")}

    good = jar("99.0.0")
    with zipfile.ZipFile(good) as z:  # Between two files, the damage would only show in the fingerprint.
        inside = max(z.infolist(), key=lambda i: i.compress_size).header_offset + 2_000

    def broken(name, data):
        (files / name).write_bytes(data)
        return files / name

    cases = [
        (broken("text.jar", b"hello"), "isn't a jar file"),
        (broken("empty.jar", b""), "isn't a jar file"),
        (broken("cut.jar", good.read_bytes()[:inside]), "damaged"),
        (broken("flipped.jar", good.read_bytes()[:inside] + b"\0" * 50 + good.read_bytes()[inside + 50:]), "damaged"),
        (broken("big.jar", b"PK" * (5 << 20)), "too big"),
        (jar("99.1.0", change={"zeros": bytes(40 << 20)}), "too big"),  # small on disk
        (jar("99.1.1", edit=lambda t: t.replace('"id": "mbutils"', '"id": "jei"')), "another mod"),
        (jar("99.1.2", edit=lambda t: t.replace('"minecraft": "26.4"', '"minecraft": ["26.5", "~26.6"]')), "another Minecraft"),
        (jar("99.1.3", edit=lambda t: t.replace("{", "", 1)), "damaged"),
        (jar("99.1.4", change={"mbutils/App.class": None}), "incomplete"),
        (jar("0.1.0"), "older than"),
        (jar(number), "already running"),
        (jar("99.2.0", publish=False), "no release 99.2.0"),
        (jar("99.5.0", publish=False), "Couldn't check"),
        (jar("99.3.0", change={"mbutils/modules/Discord.class": compiled["mbutils/modules/Discord.class"][:-900] + bytes(900)}), "doesn't work with your game"),
        (jar("99.3.1", change={"mbutils/Clicks.class": None}), "doesn't work with your game"),  # only noticed when it's needed
        (jar("99.3.2", change=variant("App.java", "        link = Modules", '        if (true) throw new IllegalStateException("test");\n        link = Modules')), "didn't start"),
        (jar("99.3.3", change=variant("App.java", "NEEDS = MbUtils.HOST", "NEEDS = MbUtils.HOST + 1")), "needs a restart"),
    ]
    with zipfile.ZipFile(files / "neoforge.jar", "w") as z:
        z.writestr("META-INF/neoforge.mods.toml", 'modId="mbutils"')
    cases.append((files / "neoforge.jar", "isn't a Fabric mod"))
    tampered = files / "tampered.jar"
    tampered.write_bytes(good.read_bytes() + b"x")
    cases.append((tampered, "isn't the 99.0.0 from our GitHub page"))

    livelink.javac([ROOT / "tools/selftest/PatchOpen.java"], files)
    livelink.javac([ROOT / "tools/selftest/PatchResult.java"], files)
    run = lambda name: str(livelink.call(True, "/exec", f"{files}\n{name}")).strip()

    def result():
        until_done = time.time() + 15
        while (r := run("PatchResult")).startswith("busy") and time.time() < until_done:
            time.sleep(0.1)
        return r

    def use(path):
        (RUN / "patch-file.txt").write_text(str(path), "utf-8")
        run("PatchOpen")
        return result()

    probe("tools/selftest/FakeGitHub.java")
    live("reload")
    before = result()  # version | installed | number of listeners | ticking | message
    version, installed, listeners, ticking, _ = before.split(" | ", 4)
    assert (version, installed, ticking) == (number, number, "true"), before
    for path, why in cases:
        r = use(path)
        assert why in r and r.startswith(" | ".join([number, number, listeners, "true"])), f"{path.name}: {r}"
    print(f"ok: {len(cases)} damaged, fake, old or unsuitable files are refused, and the game carries on as before")

    r = use(good)
    assert r.startswith(" | ".join(["99.0.0", number, listeners, "true"])), r
    assert len(state()["modules"]) == modules
    live("reload")
    assert result().startswith(" | ".join([number, number, listeners, "true"]))
    print("ok: a published release replaces the running one, and the live link still works after it")


def failures():
    live("reload")
    assert not list((ROOT / "build").glob("reload-*")), "the reloaded classes are still on disk"
    probe("tools/probes/CloseScreen.java")
    probe("tools/selftest/BadListener.java")
    time.sleep(1)
    assert probe("tools/selftest/BadListener.java") == "1", "a failing display should run once and then be gone"
    assert "position" in state()
    print("ok: reloaded code doesn't need its files, and a display with a missing class is removed instead of crashing the game")


def gold():
    """Last, because the game itself crashes when it draws a player's face from before the resource packs were loaded again."""
    works, cache = probe("tools/selftest/GoldShader.java").split()
    assert works == "true", "the gold shader didn't compile"
    live("exec", str(ROOT / "tools/selftest/ReloadPacks.java"))
    end = time.time() + 40
    while (r := probe("tools/selftest/GoldShader.java").split())[1] == cache and time.time() < end:
        time.sleep(1)
    assert r[0] == "true" and r[1] != cache, r
    looks()
    print("ok: this mod's messages are gold, also after the resource packs are loaded again")


def toggle():
    probe("tools/selftest/ToggleMine.java")
    until_done = time.time() + 20
    while (r := probe("tools/selftest/ToggleMineResult.java")) == "running" and time.time() < until_done:
        time.sleep(0.5)
    assert r == "held true; mined true; next true; stopped false; left false; stick false; again true; screen false; after screen false; held true; idle false; off false", r
    print("ok: toggle mining holds attack after one click with a pickaxe, and lets go on the next click, another item, a screen or idling")


def hooks():
    """What the mod hears from the game, and what Fabric has no event for."""
    r = probe("tools/selftest/Hooks.java")
    live("reload")
    assert r.splitlines() == [
        "screen: open init init init",  # opened, widgets made anew, resized
        "input: key key unused game-key char mouse click scroll screen got kkcms",  # it uses the first key and not the second
        "canceled: key key char mouse click scroll open screen got nothing, still open true",
        "replaced: open init ChatScreen old got x",
        "back to the game: ",
        "creative: hit",
        "held for 4 ticks: hit hit hit hit",
        "startAttack: interact hit",
        "startUseItem: interact interact",  # once for each hand
        "pickBlockOrEntity: interact",
    ], r
    print("ok: every hook into the game reports once, and canceling works")


HALVES = [[hooks, modules, hidden_players, enchants, leaderboard, guild, chat, failures, queue, toggle],
          [map_finder, backpack, mines, npcs, collectibles, singles, looks, stats, discord, patch, gold]]
wanted = sys.argv[1:] or ["1", "2"]
for half, tests in enumerate(HALVES, 1):
    for test in tests:
        if str(half) in wanted or test.__name__ in wanted:
            test()
print("OK:", *wanted)
