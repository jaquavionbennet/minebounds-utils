"""Talk to a running client that has the live link on.

  python tools/live.py state                 game state as JSON: menu, items, sidebar, chat
  python tools/live.py reload [folder]       compile and hot-swap everything but MbUtils.java
  python tools/live.py press "<module>"      same as pressing that module's key
  python tools/live.py exec tools/probes/X.java   compile and run X.run(Minecraft) in the game
  python tools/live.py inject mbutils.X      load a new core class into a game started without it, until restart

Add --dev to target the Gradle dev client (run/) instead of the Prism instance.
"""
import glob, json, os, subprocess, sys, tempfile, urllib.error, urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RUN = ROOT / os.environ.get("MBUTILS_RUN", "run")
sys.stdout.reconfigure(encoding="utf-8")


def javac(sources, out):
    homes = glob.glob(str(Path.home() / ".gradle/jdks/*25*/bin/javac.exe")) + glob.glob("C:/Program Files/*/zulu-25/bin/javac.exe")
    if not homes:
        sys.exit("No JDK 25 found")
    classpath = (ROOT / "build/classpath.txt").read_text() + os.pathsep + str(ROOT / "build/classes/java/main")
    args = Path(out) / "args.txt"
    quote = lambda s: '"' + str(s).replace("\\", "/") + '"'
    args.write_text("\n".join(["-nowarn", "-proc:none", "-encoding UTF-8", "-d", quote(out), "-cp", quote(classpath), *map(quote, sources)]))
    if subprocess.run([homes[0], f"@{args}"]).returncode:
        sys.exit("Compile failed, the game was not touched")


def call(dev, path, body=""):
    link = json.loads(((RUN if dev else ROOT.parent) / "mbutils/link.json").read_text())
    req = urllib.request.Request(f"http://127.0.0.1:{link['port']}{path}", body.encode(), {"X-Token": link["token"]})
    try:
        return urllib.request.urlopen(req, timeout=35).read().decode()
    except urllib.error.HTTPError as e:
        sys.exit(e.read().decode())
    except urllib.error.URLError as e:
        sys.exit(f"The game is not reachable, is it running? ({e.reason})")


def main():
    args = [a for a in sys.argv[1:] if a != "--dev"]
    dev = "--dev" in sys.argv
    if not args:
        sys.exit(__doc__)
    cmd, rest = args[0], args[1:]
    if cmd == "state":
        print(call(dev, "/state"))
    elif cmd == "press":
        print(call(dev, "/press", rest[0]))
    elif cmd == "reload":
        folder = Path(rest[0]) if rest else ROOT / "src/main/java/mbutils/modules"
        core = [f for f in (ROOT / "src/main/java/mbutils").glob("*.java") if f.name != "MbUtils.java"]
        with tempfile.TemporaryDirectory(prefix="reload-", dir=ROOT / "build") as out:
            javac(core + [f for f in folder.resolve().glob("*.java") if "package mbutils.modules;" in f.read_text("utf-8")], out)
            print(call(dev, "/reload", out))
    elif cmd == "inject":
        print(call(dev, "/exec", f"{ROOT / 'build/classes/java/main'}\n{rest[0]}"))
    elif cmd == "exec":
        with tempfile.TemporaryDirectory(dir=ROOT / "build") as out:
            javac([Path(rest[0]).resolve()], out)
            print(call(dev, "/exec", f"{out}\n{Path(rest[0]).stem}"))
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main()
