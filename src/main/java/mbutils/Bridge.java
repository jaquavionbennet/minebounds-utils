package mbutils;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;

/**
 * Development link used by tools/live.py: read game state, hot-reload modules, run probe classes.
 * Off unless "liveLink" is true in config/mbutils.json. It can run code, so it listens on loopback only and
 * needs the random token written to mbutils/link.json at each launch. Not part of the released jar, see build.gradle.
 */
final class Bridge {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final ArrayDeque<String> CHAT = new ArrayDeque<>();
    private static Path dir;
    private static String token;

    private interface Handler {
        String run(String body) throws Exception;
    }

    static void start() {
        try {
            dir = Minecraft.getInstance().gameDirectory.toPath().resolve("mbutils");
            Files.createDirectories(dir.resolve("menus"));
            byte[] secret = new byte[24];
            new java.security.SecureRandom().nextBytes(secret);
            token = HexFormat.of().formatHex(secret);

            // After a replacement: same server, new code behind it.
            boolean first = MbUtils.KEEP.get("link") == null;
            if (!first) token = (String) MbUtils.KEEP.get("token");
            HttpServer http = first ? HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0) : (HttpServer) MbUtils.KEEP.get("link");
            if (first) http.setExecutor(Executors.newSingleThreadExecutor(r -> Thread.ofPlatform().daemon().name("mbutils-link").unstarted(r)));
            route(http, "/state", body -> GSON.toJson(state(Minecraft.getInstance())));
            route(http, "/reload", Bridge::reload);
            route(http, "/press", Bridge::press);
            route(http, "/exec", Bridge::exec);
            if (!first) return;
            MbUtils.KEEP.put("link", http);
            MbUtils.KEEP.put("token", token);
            // Its thread is a daemon if the one that starts it is. Otherwise it keeps Java running after the game has closed, which is then reported as a crash.
            Thread starter = new Thread(http::start, "mbutils-link");
            starter.setDaemon(true);
            starter.start();

            JsonObject link = new JsonObject();
            link.addProperty("port", http.getAddress().getPort());
            link.addProperty("token", token);
            link.addProperty("pid", ProcessHandle.current().pid());
            Files.writeString(dir.resolve("link.json"), GSON.toJson(link));
            MbUtils.LOG.info("Live link on 127.0.0.1:{}", http.getAddress().getPort());
        } catch (IOException e) {
            MbUtils.LOG.error("Live link did not start", e);
        }
    }

    /** Every request runs on the render thread, where all client state lives. */
    private static void route(HttpServer http, String path, Handler handler) {
        try {
            http.removeContext(path);
        } catch (IllegalArgumentException e) {
            // The first time, there's none yet.
        }
        http.createContext(path, ex -> {
            int code = 200;
            String out;
            try {
                String sent = ex.getRequestHeaders().getFirst("X-Token");
                if (sent == null || !MessageDigest.isEqual(sent.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8))) {
                    reply(ex, 403, "bad token");
                    return;
                }
                String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                out = Minecraft.getInstance().submit(() -> {
                    // Nobody touches the keyboard of the dev client. In the real game only the player counts as input.
                    if (MbUtils.DEV) Modules.lastInput = System.currentTimeMillis();
                    try {
                        return handler.run(body);
                    } catch (Exception | LinkageError | AssertionError e) {
                        StringWriter trace = new StringWriter();
                        e.printStackTrace(new PrintWriter(trace));
                        return "ERROR " + trace;
                    }
                }).get(30, TimeUnit.SECONDS);
                if (out.startsWith("ERROR ")) code = 500;
            } catch (Exception e) {
                code = 500;
                out = "ERROR " + e;
            }
            reply(ex, code, out);
        });
    }

    private static void reply(HttpExchange ex, int code, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(code, bytes.length == 0 ? -1 : bytes.length);
        try (var os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String press(String name) {
        Module m = Modules.get(name);
        if (m == null) return "ERROR no module " + name;
        if (!Modules.allowedHere()) return "ERROR modules only run on MineBounds or in singleplayer";
        if (Modules.idle()) return "ERROR player is idle";
        Modules.guarded(m, Module::onPress);
        return "Pressed " + m.name + ", " + Clicks.pending() + " clicks queued";
    }

    /** Body: a folder with freshly compiled classes, all but MbUtils. */
    private static String reload(String folder) throws Exception {
        Map<String, byte[]> classes = new HashMap<>();
        Path root = Path.of(folder);
        try (var files = Files.walk(root)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".class")).toList()) {
                String name = root.relativize(p).toString();
                classes.put(name.substring(0, name.length() - 6).replace(File.separatorChar, '.'), Files.readAllBytes(p));
            }
        }
        ClassLoader next = new Code(classes);
        // If the new code doesn't start, the old carries on as if nothing happened.
        Runnable putBack = MbUtils.unlistenAll();
        try {
            Class.forName("mbutils.App", true, next).getMethod("start").invoke(null);
        } catch (Exception | LinkageError e) {
            putBack.run();
            throw e;
        }
        MbUtils.KEEP.put("code", next);
        return String.valueOf(next.loadClass("mbutils.Modules").getMethod("names").invoke(null));
    }

    /** The classes of a replacement, by name. Never falls back to the installed copy of a class: mixing two versions would break in odd ways. */
    private static final class Code extends ClassLoader {
        private final Map<String, byte[]> classes;

        private Code(Map<String, byte[]> classes) {
            super(MbUtils.class.getClassLoader());
            this.classes = classes;
        }

        private static boolean stays(String name) {
            return name.equals("mbutils.MbUtils") || name.startsWith("mbutils.MbUtils$") || name.startsWith("mbutils.event.") || name.startsWith("mbutils.mixin.");
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith("mbutils.") || stays(name)) return super.loadClass(name, resolve);
            synchronized (getClassLoadingLock(name)) {
                Class<?> c = findLoadedClass(name);
                if (c == null) {
                    byte[] b = classes.get(name);
                    if (b == null) throw new ClassNotFoundException(name);
                    c = defineClass(name, b, 0, b.length);
                }
                if (resolve) resolveClass(c);
                return c;
            }
        }
    }

    /** Body: classes folder, newline, class name with a static run(Minecraft) method. */
    private static String exec(String body) throws Exception {
        String[] parts = body.split("\n");
        try (var probe = new URLClassLoader(new URL[] {new File(parts[0]).toURI().toURL()},
                (ClassLoader) MbUtils.KEEP.getOrDefault("code", MbUtils.class.getClassLoader()))) {
            return String.valueOf(probe.loadClass(parts[1]).getMethod("run", Minecraft.class).invoke(null, Minecraft.getInstance()));
        }
    }

    static void remember(String line) {
        if (token == null) return;
        if (CHAT.size() >= 100) CHAT.removeFirst();
        CHAT.addLast(line);
    }

    /** Keeps the latest copy of every server menu the player opens, so modules can be written without reopening them. */
    static void record(Minecraft mc, AbstractContainerScreen<?> s) {
        if (token == null || mc.hasSingleplayerServer() && !MbUtils.DEV) return;
        String title = s.getTitle().getString();
        String file = title.replaceAll("[^A-Za-z0-9 _-]", "").strip();
        // MineBounds titles are custom glyphs: name those files by the glyphs' code, so menus don't overwrite each other.
        if (file.isEmpty()) file = "glyph-" + Integer.toHexString(title.hashCode());
        if (file.length() > 60) file = file.substring(0, 60);
        try {
            Files.writeString(dir.resolve("menus").resolve(file + ".json"), GSON.toJson(menu(mc, s, false)));
        } catch (IOException e) {
            MbUtils.LOG.warn("Could not record menu {}", file, e);
        }
    }

    private static JsonObject state(Minecraft mc) {
        JsonObject o = new JsonObject();
        o.addProperty("screen", mc.gui.screen() == null ? null : mc.gui.screen().getClass().getSimpleName());
        o.addProperty("server", mc.getCurrentServer() == null ? null : mc.getCurrentServer().ip);
        o.addProperty("modulesAllowed", Modules.allowedHere());
        o.addProperty("idle", Modules.idle());
        o.addProperty("clicksQueued", Clicks.pending());
        JsonArray mods = new JsonArray();
        for (Module m : Modules.all()) mods.add(m.name + (m.enabled ? " on" : " off"));
        o.add("modules", mods);
        if (mc.player != null && mc.level != null) {
            o.addProperty("position", mc.player.blockPosition().toShortString());
            o.addProperty("dimension", mc.level.dimension().identifier().toString());
            o.addProperty("health", mc.player.getHealth());
            o.add("sidebar", sidebar(mc));
            if (mc.gui.screen() instanceof AbstractContainerScreen<?> s) o.add("menu", menu(mc, s, true));
            else {
                JsonArray items = new JsonArray();
                var inv = mc.player.getInventory();
                for (int i = 0; i < inv.getContainerSize(); i++) if (!inv.getItem(i).isEmpty()) items.add(item(mc, i, inv.getItem(i)));
                o.add("inventory", items);
            }
        }
        JsonArray chat = new JsonArray();
        CHAT.forEach(chat::add);
        o.add("chat", chat);
        return o;
    }

    private static JsonArray sidebar(Minecraft mc) {
        JsonArray lines = new JsonArray();
        var board = mc.level.getScoreboard();
        var objective = board.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (objective == null) return lines;
        lines.add(objective.getDisplayName().getString());
        board.listPlayerScores(objective).stream().filter(e -> !e.isHidden())
                .sorted(Comparator.comparingInt(PlayerScoreEntry::value).reversed())
                .forEach(e -> lines.add(PlayerTeam.formatNameForTeam(board.getPlayersTeam(e.owner()), e.ownerName()).getString()
                        + " | " + e.formatValue(objective.numberFormatOrDefault(StyledFormat.NO_STYLE)).getString()));
        return lines;
    }

    private static JsonObject menu(Minecraft mc, AbstractContainerScreen<?> s, boolean withPlayer) {
        JsonObject o = new JsonObject();
        o.addProperty("title", s.getTitle().getString());
        o.addProperty("type", s.getMenu().getClass().getSimpleName());
        o.addProperty("containerId", s.getMenu().containerId);
        o.add("cursor", item(mc, -1, s.getMenu().getCarried()));
        JsonArray server = new JsonArray(), own = new JsonArray();
        for (Slot slot : s.getMenu().slots) {
            if (!slot.hasItem()) continue;
            (slot.container == mc.player.getInventory() ? own : server).add(item(mc, slot.index, slot.getItem()));
        }
        o.add("items", server);
        if (withPlayer) o.add("playerItems", own);
        return o;
    }

    private static JsonObject item(Minecraft mc, int slot, ItemStack stack) {
        JsonObject o = new JsonObject();
        if (stack.isEmpty()) return o;
        o.addProperty("slot", slot);
        o.addProperty("id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        o.addProperty("count", stack.getCount());
        JsonArray lore = new JsonArray();
        for (Component line : stack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL)) lore.add(line.getString());
        o.add("tooltip", lore);
        if (stack.has(DataComponents.CUSTOM_DATA)) o.addProperty("customData", stack.get(DataComponents.CUSTOM_DATA).toString());
        return o;
    }
}
