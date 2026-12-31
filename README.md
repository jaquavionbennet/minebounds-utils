# NO LONGER IN DEVELOPMENT
Modules are all working as of 12/22/26 but they might not in the future and will probably not be fixed.

# MineBounds Utils

A client-side mod that takes the busywork out of the MineBounds server: menus, inventories and information. Unofficial, not made or approved by MineBounds.

## What it does

| Module | Key | |
| --- | --- | --- |
| Hide players | H | Hides other players, and your clicks reach the NPC behind them. |
| Block particles | V | Switches the particles of breaking blocks off or on, for enchants that break a lot at once. It stays that way until you press it again. |
| Map finder | M | An instant, searchable list of the places you've seen on `/worldmap`, with directions. |
| Auto-upgrade | U | Keeps buying your lowest level pickaxe enchant, or the cheapest one, until you're out of shards or maxed. The buttons in the enchant menu choose between the two and switch slots on and off. **It spends your shards.** |
| Enchant presets | → and ← | As many sets of enchants as you like, in a list on the left of `/enchants`. Click one to put it on, right-click to rename it, shift-click to replace it with what you have on, `x` twice to delete it. The arrow keys put on the next or previous one without opening the menu. The Turbo button below the list puts one on when Turbo starts and brings back what you had on when it ends: click it to turn that on or off, scroll on it to choose the preset. A swap takes the same steps you would, about 0.3 seconds for each enchant that changes. It only uses enchants you own and never buys any, and Auto-upgrade waits until it's done. |
| Backpack overlay | | What's in your backpack, beside the hotbar. The barrier is the space left. |
| Mine integrity | | How much is left of the mines around you, checked once a minute. Mines that are only open for a while also show the time left. |
| NPC trails | N | Small colored crumbs on the ground at spawn, leading to every NPC you can walk to, and all their names in a circle around you, each in the right direction. N switches between both, only the names, and nothing. New NPCs are learned as you pass them. |
| Collectibles | | A glowing rainbow box around every collectible you haven't claimed yet. Walls still hide them: finding them is up to you. When you claim one, a message says what you got, and it's stored so that it never gets a box again. |
| Pickaxe looks | O | Free looks for your pickaxe, made with shaders: 14 coatings, 5 effects and 12 colors to mix, from armament haki with black lightning to a hologram. Only on your own pickaxes. Other players see it if they have this mod and you turn on "Others can see it". |
| Treasure maps | | Adds the number of blocks to treasure maps that only show a percentage, like `~560 / ~1,120 blocks`. The server doesn't send those totals, and every map has its own, so they're measured while you mine: after about 10% of a map it's known to about 2%. Until then you see the last total of the same kind of map. Maps that already show exact numbers stay as they are. A map that asks for one block, like *Mine Copper Ore*, also shows the icons of the mines you've seen that block in. |
| Build stats | K | Your XP, shards and gems per minute of mining, and a leaderboard of the best builds from everyone who shares theirs. |
| Leaderboard | J | The server's leaderboards as one long list instead of 4 rows at a time: players, guilds or your guild, all time or weekly. Your own row is highlighted. |
| Guild members | B | Everyone in your guild in one table: online or not, rank, joining date, guild XP, gems, XP and contributions: gems put into the vault minus gems taken out, from the guild log (if your rank may open it). Click a column to sort by it, or a name to message them. |
| Guild alerts | | A chat message when a guild member comes online, joins or leaves, and when the vault changes. It looks in the guild menu at most every 2 minutes, when you stop for a second, and not while you're away. Off until you turn it on. |
| Chat history | | Keeps the last 2,000 chat messages instead of 100. |
| Chat tabs | | All, Global, Guild, Personal and Utils tabs above the chat box. You only see and write what belongs to the chosen tab; Utils has this mod's own messages. In the Guild tab, there's some room where someone else starts talking. Ctrl+Tab switches. |
| Chat colors | | Guild messages in green and private messages in pink, with a bar in front. This mod's own messages are always gold. |
| Discord status | | Shows MineBounds on your Discord profile while you play, with your prestige, gems and guild (open `/guild` once so it knows yours). On from the start; switch it off in the mod's menu (right Shift). |
| Queue alert | | A button on the server's queue screen: a Windows notification when you're in, or if you lose your place. On other systems the game only asks for attention. |
| Toggle mining | | Left-click once with a pickaxe to keep mining as if you held the button, and left-click again to stop. The game still does the mining, with its own reach and breaking time; you still aim and move. It lets go when you switch items, open a screen, tab out, or don't touch the keyboard or mouse for a minute. Off until you turn it on. Not on the server's list of allowed mods, so ask staff before you use it. |
| Auto-rejoin | | A button in the server list that retries the selected server every 10 seconds. |

Right Shift opens the list of modules, where you can turn each one on or off and change its key.
Auto-upgrade and Toggle mining are off until you turn them on there.

## Install

This mod is for Fabric since 1.0.0. The last version for NeoForge is [0.8.0](https://github.com/jaquavionbennet/minebounds-utils/releases/tag/v0.8.0).

1. Install [Fabric Loader](https://fabricmc.net/use/installer/) 0.20.1 or newer for Minecraft 26.4.
2. Put [Fabric API](https://modrinth.com/mod/fabric-api) for 26.4 in your `mods` folder.
3. Download `mbutils-fabric-….jar` from this repository's releases page and put it there too.

Coming from the NeoForge version? Copy `config/mbutils*` from its game folder to the new one. Everything carries over: switches, keys, presets, places, collectibles and statistics.

### Updating without a restart

Download the newer `mbutils-fabric-….jar` from the releases page, press right Shift in the game, click "Patch" in the top right and choose the file (or drop it on that screen). The new version runs right away, until you close the game. The menu then shows both versions: the patched one that's running, and the installed one in your `mods` folder. To keep the new version, also replace the jar in `mods`.

Only newer releases from this page for your Minecraft version are accepted: the mod asks GitHub for the file's fingerprint and refuses anything that differs. Damaged files are refused before any of it runs, and if a new version doesn't start, the old one carries on. Some releases still need a restart; the mod says so.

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

Your pickaxe's look is only sent if you turn on "Others can see it" (O). The mod then sends the look's name and your signed Minecraft profile, as above, and the server keeps your account's id and the look, not linked to your build stats. Everyone with the mod can download that list. Turning it off deletes yours, and so do 3 weeks without playing. While "Pickaxe looks" is on, the mod downloads the list every 5 minutes, without saying who you are or who you see.

"Discord status" hands your prestige, gems and guild's name to the Discord app on your computer, which shows them to whoever can see your activity. Nothing is sent if Discord isn't running or the feature is off.

When you choose a file with "Patch", the mod asks GitHub whether it's a real release. That request only has the version in it.

Apart from that, the mod sends nothing except ordinary clicks and commands to the server you're playing on. Its files stay in your game folder (`config/mbutils*`).

## Bugs and ideas

[Open an issue](https://github.com/jaquavionbennet/minebounds-utils/issues/new/choose) to report a bug or suggest a feature.

## Building and contributing

You need JDK 25. `./gradlew build` puts two jars in `build/libs`:

- `mbutils-fabric-<version>.jar` is the mod.
- `mbutils-fabric-<version>-dev.jar` also has the development link, which lets `tools/live.py` reload the mod and run code in a running game. It only listens on your own computer, needs a random token, and stays off until `"liveLink": true` is in `config/mbutils.json`. Don't hand this jar to players.

`server/` is the shared statistics server, a Cloudflare Worker with a D1 database, made to fit the free plan. `npm install`, then `npm test` there; `npx wrangler dev --local --port 8799` runs it on your computer, which is where the test game looks for it.

A module is one class in `src/main/java/mbutils/modules`, listed in `All.java`. Use `MbUtils.listen` for events, not Fabric's own, or a patch can't replace the module. The events are in `mbutils.event`, and what Fabric has none for comes from `mbutils.mixin`. `MbUtils` and those two packages are all a patch can't replace: when their public parts change, or a release needs new assets, raise `HOST` there. `./gradlew runClient` starts a test game; `python tools/selftest.py` then checks everything in it (Windows only for now). Its first lines say how to run both halves at once, or one test. `./gradlew prodClient` starts the packaged jar the way players have it.

## License

[MIT](LICENSE)
