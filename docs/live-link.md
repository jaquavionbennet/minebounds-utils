# Live link

For developers. It lets you change the mod while the game is running: reload it, read the game's state, press a module's key and run your own code in the game.

**The released jar doesn't have it.** You build it yourself. It can run any code in your game, so never give the `-dev` jar to players. It only listens on your own computer (127.0.0.1) and needs a random token that changes every launch.

## What you need

- JDK 25 and Python 3.
- Windows: `tools/live.py` only looks for `javac.exe`, in `~/.gradle/jdks` and `C:\Program Files\*\zulu-25`.

## Set up

From the repository folder, once, and again after a dependency changes:

```powershell
./gradlew build writeClasspath
```

Then pick one of the two.

### A test game

```powershell
./gradlew runClient
```

The link is already on. Add `--dev` to every `live.py` command. `./gradlew runClient -Pworld=Test` goes straight into the singleplayer world `Test`.

### Your own game

1. `live.py` looks for the game one folder above the repository, so clone it into your instance's `minecraft` folder (the one that has `mods` and `config`).
2. Put `build/libs/mbutils-fabric-<version>-dev.jar` in `mods` in place of the released jar.
3. Start the game once, close it, and add `"liveLink": true` to the top level of `config/mbutils.json` (create the file as `{"liveLink": true}` if there isn't one).
4. Start the game again. The log says `Live link on 127.0.0.1:<port>`.

## Commands

| Command | |
| --- | --- |
| `python tools/live.py state` | The game's state as JSON: menu, items, sidebar, chat. |
| `python tools/live.py reload` | Compile and swap in the new code. |
| `python tools/live.py press "Map finder"` | The same as pressing that module's key. |
| `python tools/live.py exec tools/probes/Hud.java` | Compile a class and run its `run(Minecraft)` in the game. |

A copy of each server menu you open is saved in `mbutils/menus/` in the game folder, so you can write a module without opening it again.

## What a reload can't change

`MbUtils.java`, `mbutils.event`, `mbutils.mixin`, `fabric.mod.json` and assets stay as they were when the game started. Restart for those.

For your module to reload cleanly, listen with `MbUtils.listen`, not Fabric's own events: those can't be taken away again. Keep what has to outlive a reload in `MbUtils.KEEP`.

## Tests

With a test game running, `python tools/selftest.py` checks everything through the link. The first lines of that file say how to run it in two halves at once, or one test.
