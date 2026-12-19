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
| Auto-rejoin | | A button in the server list that retries the selected server every 10 seconds. |

Right Shift opens the list of modules, where you can turn each one on or off and change its key.
Auto-upgrade is off until you turn it on there.

## Install

1. Install [NeoForge](https://neoforged.net) 26.4.0.34-beta or newer for Minecraft 26.4.
2. Download `mbutils-….jar` from this repository's releases page and put it in your `mods` folder.

## The line it doesn't cross

Every module does something you could do by hand, only faster. Nothing here mines, moves, aims, fights or plays while you're away, and nothing tries to get around the anti-cheat. Contributions that do won't be merged.
Modules that act by themselves stop after a minute without keyboard or mouse input, and modules only run on MineBounds and in singleplayer.

The server decides what it allows. Read its rules, and use this at your own risk.

## Privacy

The mod sends nothing anywhere except ordinary clicks and commands to the server you're playing on. Its files stay in your game folder (`config/mbutils*`).

## Building and contributing

You need JDK 25. `./gradlew build` puts two jars in `build/libs`:

- `mbutils-<version>.jar` is the mod.
- `mbutils-<version>-dev.jar` also has the development link, which lets `tools/live.py` reload modules and run code in a running game. It only listens on your own computer, needs a random token, and stays off until `"liveLink": true` is in `config/mbutils.json`. Don't hand this jar to players.

A module is one class in `src/main/java/mbutils/modules`, listed in `All.java`. `./gradlew runClient` starts a test game; `python tools/selftest.py` then checks everything in it (Windows only for now).

## License

[MIT](LICENSE)
