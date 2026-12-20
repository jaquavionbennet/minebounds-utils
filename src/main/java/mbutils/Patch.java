package mbutils;

import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.toml.TomlParser;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.apache.maven.artifact.versioning.ComparableVersion;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.apache.maven.artifact.versioning.VersionRange;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.sdl.SDL_DialogFileFilter;
import org.lwjgl.system.MemoryUtil;

/**
 * Loads a newer release into the running game. Until the next start: the jar in the mods folder isn't touched.
 * Nothing in a file runs unless GitHub says it's one of this project's releases, byte for byte.
 */
final class Patch {
    private static final String RELEASES = (MbUtils.DEV ? System.getProperty("mbutils.github", "https://api.github.com") : "https://api.github.com")
            + "/repos/jaquavionbennet/minebounds-utils/releases/tags/v";
    private static final int MAX_FILE = 8 << 20, MAX_UNPACKED = 32 << 20, MAX_ENTRIES = 2000;

    /** Shown in the menu. */
    static String status = "";
    static boolean busy, failed;

    /** Why a file isn't used, in words for the player. */
    private static final class Refused extends Exception {
        Refused(String why) {
            super(why);
        }
    }

    private record Update(String version, Map<String, byte[]> classes) {}

    // Never freed: the system calls back from a thread of its own, and may still be using them when the answer arrives.
    private static SDL_DialogFileFilter.Buffer jars;
    private static SDL_DialogFileCallback chosen;

    /** The system's own window for choosing a file. */
    static void choose() {
        if (chosen == null) {
            jars = SDL_DialogFileFilter.calloc(1);
            jars.get(0).name(MemoryUtil.memUTF8("Mod file")).pattern(MemoryUtil.memUTF8("jar"));
            chosen = SDL_DialogFileCallback.create((data, files, index) -> {
                // Files is null after an error, and its first entry is null if the player chose nothing.
                long first = files == 0 ? 0 : MemoryUtil.memGetAddress(files);
                if (first == 0) return;
                String path = MemoryUtil.memUTF8(first);
                Minecraft.getInstance().execute(() -> open(Path.of(path)));
            });
        }
        SDLDialog.SDL_ShowOpenFileDialog(chosen, 0, Minecraft.getInstance().getWindow().handle(), jars, (CharSequence) null, false);
    }

    static void open(Path file) {
        if (busy) return;
        busy = true;
        say("Checking " + file.getFileName() + "...", false);
        Thread t = new Thread(() -> {
            try {
                Update update = read(file);
                MbUtils.Code code = new MbUtils.Code(update.classes);
                code.check();
                Minecraft.getInstance().execute(() -> {
                    busy = false;
                    use(code, update.version);
                });
            } catch (Exception | LinkageError | OutOfMemoryError | StackOverflowError e) {
                if (!(e instanceof Refused)) MbUtils.LOG.warn("Could not read {}", file, e);
                String why = e instanceof Refused ? e.getMessage() : e instanceof IOException ? "That file can't be read." : "That version doesn't work with your game.";
                Minecraft.getInstance().execute(() -> {
                    busy = false;
                    say(why, true);
                });
            }
        }, "mbutils-patch");
        t.setDaemon(true);
        t.start();
    }

    private static void use(MbUtils.Code code, String version) {
        Minecraft mc = Minecraft.getInstance();
        boolean menu = mc.gui.screen() instanceof ModuleScreen;
        try {
            MbUtils.replace(code, version);
        } catch (MbUtils.NeedsRestart e) {
            say(version + " needs a restart. Put it in your mods folder.", true);
            return;
        } catch (Exception | LinkageError e) {
            MbUtils.LOG.error("Version {} did not start, still on {}", version, MbUtils.running(), e);
            say(version + " didn't start, so you're still on " + MbUtils.running() + ".", true);
            return;
        }
        Clicks.clear();
        MbUtils.LOG.info("Patched from {} to {}", MbUtils.installed(), version);
        // This screen is the old version's.
        if (menu) mc.gui.setScreen(null);
        mc.gui.hud.getChat().addClientSystemMessage(Component.literal("[MBU] Now running " + version + ", until you restart. Put the jar in your mods folder to keep it."));
    }

    private static void say(String text, boolean bad) {
        status = text;
        failed = bad;
    }

    /** Everything that can be wrong with a file, before any of it runs. Read once, so it can't change in between. */
    private static Update read(Path file) throws Exception {
        if (!Files.isRegularFile(file)) throw new Refused("That isn't a file.");
        byte[] jar;
        try (InputStream in = Files.newInputStream(file)) {
            jar = in.readNBytes(MAX_FILE + 1);
        }
        if (jar.length > MAX_FILE) throw new Refused("That file is too big to be MineBounds Utils.");

        Map<String, byte[]> entries = unpack(jar);
        byte[] about = entries.get("META-INF/neoforge.mods.toml");
        if (about == null) throw new Refused("That isn't a NeoForge mod.");
        String version = version(new String(about, StandardCharsets.UTF_8));
        int newer = new ComparableVersion(version).compareTo(new ComparableVersion(MbUtils.running()));
        if (newer == 0) throw new Refused("You're already running " + version + ".");
        if (newer < 0) throw new Refused(version + " is older than the " + MbUtils.running() + " you're running.");
        if (!entries.containsKey("mbutils/App.class")) throw new Refused("That file is incomplete.");
        published(version, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(jar)));

        Map<String, byte[]> classes = new HashMap<>();
        entries.forEach((name, b) -> {
            if (name.startsWith("mbutils/") && name.endsWith(".class")) classes.put(name.substring(0, name.length() - 6).replace('/', '.'), b);
        });
        return new Update(version, classes);
    }

    private static Map<String, byte[]> unpack(byte[] jar) throws Refused {
        Map<String, byte[]> entries = new HashMap<>();
        int left = MAX_UNPACKED;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                byte[] b = zip.readNBytes(left + 1);
                left -= b.length;
                if (left < 0 || entries.size() >= MAX_ENTRIES) throw new Refused("That file is too big to be MineBounds Utils.");
                if (entries.put(e.getName(), b) != null) throw new Refused("That file is damaged.");
            }
        } catch (IOException | IllegalArgumentException e) {
            throw new Refused("That file is damaged. Try downloading it again.");
        }
        if (entries.isEmpty()) throw new Refused("That isn't a jar file, or it's damaged.");
        return entries;
    }

    /** The version, if this is MineBounds Utils for this version of Minecraft. */
    private static String version(String toml) throws Refused {
        try {
            Config about = new TomlParser().parse(toml);
            Config mod = about.<List<Config>>get("mods").getFirst();
            if (!"mbutils".equals(mod.get("modId"))) throw new Refused("That's another mod, not MineBounds Utils.");
            for (Config d : about.<List<Config>>get("dependencies.mbutils")) {
                String game = SharedConstants.getCurrentVersion().id();
                if ("minecraft".equals(d.get("modId")) && !VersionRange.createFromVersionSpec(d.get("versionRange")).containsVersion(new DefaultArtifactVersion(game)))
                    throw new Refused("That version is for another Minecraft, not " + game + ".");
            }
            String version = mod.get("version");
            if (version.matches("\\d{1,4}(\\.\\d{1,4}){1,3}")) return version;
        } catch (Refused e) {
            throw e;
        } catch (Exception e) {
            MbUtils.LOG.warn("Could not read what the file is", e);
        }
        throw new Refused("That file is damaged. Try downloading it again.");
    }

    private static void published(String version, String sha256) throws Refused, InterruptedException {
        try (HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()) {
            HttpRequest ask = HttpRequest.newBuilder(URI.create(RELEASES + version)).timeout(Duration.ofSeconds(15)).header("User-Agent", "mbutils").build();
            HttpResponse<String> r = http.send(ask, HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() == 404) throw new Refused("There's no release " + version + " on GitHub, so it wasn't loaded.");
            if (r.statusCode() != 200) throw new IOException("status " + r.statusCode());
            for (var asset : JsonParser.parseString(r.body()).getAsJsonObject().getAsJsonArray("assets"))
                if (asset instanceof JsonObject a && a.has("digest") && ("\"sha256:" + sha256 + "\"").equals(a.get("digest").toString())) return;
        } catch (IOException | RuntimeException e) {
            MbUtils.LOG.warn("Could not ask GitHub about {}", version, e);
            throw new Refused("Couldn't check the file with GitHub. Try again later.");
        }
        throw new Refused("That isn't the " + version + " from our GitHub page. Download it there.");
    }
}
