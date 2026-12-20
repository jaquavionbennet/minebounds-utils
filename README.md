# MineBounds Utils

A client-side mod that takes the busywork out of the MineBounds server: menus, inventories and information. Unofficial, not made or approved by MineBounds.

## What it does

| Module | Key | |
| --- | --- | --- |
| Hide players | H | Hides other players, and your clicks reach the NPC behind them. |
| Map finder | M | An instant, searchable list of the places you've seen on `/worldmap`, with directions. |
| Auto-upgrade | U | Keeps buying your lowest pickaxe enchant until you're out of shards or maxed. The numbered buttons in the enchant menu switch slots on and off. **It spends your shards.** |
| Backpack overlay | | What's in your backpack, beside the hotbar. The barrier is the space left. |
| Mine integrity | | How much is left of the mines around you, checked once a minute. |
| NPC trails | N | Small colored crumbs on the ground at spawn, leading to every NPC you can walk to. New NPCs are learned as you pass them. |
| Build stats | K | Your XP, shards and gems per minute of mining, and a leaderboard of the best builds from everyone who shares theirs. |
| Discord status | | Shows MineBounds on your Discord profile while you play, with your prestige, gems and guild (open `/guild` once so it knows yours). On from the start; switch it off in the mod's menu (right Shift). |
| Queue alert | | A button on the server's queue screen: a Windows notification when you're in, or if you lose your place. On other systems the game only asks for attention. |
| Auto-rejoin | | A button in the server list that retries the selected server every 10 seconds. |

Right Shift opens the list of modules, where you can turn each one on or off and change its key.
Auto-upgrade is off until you turn it on there.

## Install

1. Install [NeoForge](https://neoforged.net) 26.4.0.34-beta or newer for Minecraft 26.4.
2. Download `mbutils-….jar` from this repository's releases page and put it in your `mods` folder.

### Updating without a restart

Download the newer `mbutils-….jar` from the releases page, press right Shift in the game, click "Patch" in the top right and choose the file (or drop it on that screen). The new version runs right away, until you close the game. The menu then shows both versions: the patched one that's running, and the installed one in your `mods` folder. To keep the new version, also replace the jar in `mods`.

Only newer releases from this page for your Minecraft version are accepted: the mod asks GitHub for the file's fingerprint and refuses anything that differs. Damaged files are refused before any of it runs, and if a new version doesn't start, the old one carries on. Some releases still need a restart; the mod says so.

Versions before 0.6.0 don't have this button, so update those in the `mods` folder.

## The line it doesn't cross

Every module does something you could do by hand, only faster. Nothing here mines, moves, aims, fights or plays while you're away, and nothing tries to get around the anti-cheat. Contributions that do won't be merged.
Modules that act by themselves stop after a minute without keyboard or mouse input, and modules only run on MineBounds and in singleplayer.

The server decides what it allows. Read its rules, and use this at your own risk.

## Build stats and fairness

- Only time spent mining counts: a pause of more than 5 seconds doesn't.
- Percentages compare a build with others at the same mine and the same enchant level, so a low-level player isn't compared with a maxed one.
- The leaderboard has each player's best result, after 5 minutes of mining at one mine with one build. "My level" ranks only players with enchants about as high as yours.
- The effect of an enchant is shown once 2 players have it, and the middle player's result counts, not the average.
- Results over 10 times what's normal at that mine and level are left out. That limits made-up results, but can't rule them out: anyone can change an open-source mod. Names can't be faked.
- Boosters are only visible to the mod when you open `/boosters`, and count for the next 30 minutes. Open it after starting one, and again when it runs out.
- Pets and turbo aren't recorded yet, so results with them look better than the enchants alone.

## Privacy

Sharing your build stats is **off until you turn it on** (K, then "Share mine"). If you do, the mod sends this every 5 minutes of mining, under a random number:

- your pickaxe's name, its enchants and their levels, your boosters, your prestige and the mine's letter;
- how long you mined, how many blocks you broke, and the XP, shards and gems you got, by source.

Your best results are then on the leaderboard for everyone to see, as "Miner" and four random characters. Your Minecraft name is only sent and shown if you also turn on "Name". To prove it's yours, the mod then sends your signed Minecraft profile and the public half of your chat key, and the server keeps only the name.

It never sends your chat, position or anything else. Turning sharing off deletes what you sent, your name too, and anything not updated for 3 weeks is deleted too. The server uses your IP address to limit how often it can be used, and doesn't store it. Opening the Build stats screen downloads the shared results, also if you don't share yours.

"Discord status" hands your prestige, gems and guild's name to the Discord app on your computer, which shows them to whoever can see your activity. Nothing is sent if Discord isn't running or the feature is off.

When you choose a file with "Patch", the mod asks GitHub whether it's a real release. That request only has the version in it.

Apart from that, the mod sends nothing except ordinary clicks and commands to the server you're playing on. Its files stay in your game folder (`config/mbutils*`).

## Bugs and ideas

[Open an issue](https://github.com/jaquavionbennet/minebounds-utils/issues/new/choose) to report a bug or suggest a feature.

## Building and contributing

You need JDK 25. `./gradlew build` puts two jars in `build/libs`:

- `mbutils-<version>.jar` is the mod.
- `mbutils-<version>-dev.jar` also has the development link, which lets `tools/live.py` reload the mod and run code in a running game. It only listens on your own computer, needs a random token, and stays off until `"liveLink": true` is in `config/mbutils.json`. Don't hand this jar to players.

`server/` is the shared statistics server, a Cloudflare Worker with a D1 database, made to fit the free plan. `npm install`, then `npm test` there; `npx wrangler dev --local --port 8799` runs it on your computer, which is where the test game looks for it.

A module is one class in `src/main/java/mbutils/modules`, listed in `All.java`. Use `MbUtils.listen` for events, not the event bus itself, or a patch can't replace the module. `MbUtils` is the only class a patch can't replace: when its public parts change, or a release needs new assets, raise `HOST` there. `./gradlew runClient` starts a test game; `python tools/selftest.py` then checks everything in it (Windows only for now).

## License

[MIT](LICENSE)
