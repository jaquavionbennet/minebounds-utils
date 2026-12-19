package mbutils;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.loading.FMLPaths;

/** Holds the live module list: loading, hot reload, saved settings, and safe dispatch. */
public final class Modules {
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("mbutils.json");
    private static final long IDLE_MS = 60_000;

    private static List<Module> modules = List.of();
    private static JsonObject saved = new JsonObject();
    static ClassLoader loader = Modules.class.getClassLoader();
    static long lastInput = System.currentTimeMillis();

    public static List<Module> all() {
        return modules;
    }

    public static Module get(String name) {
        return modules.stream().filter(m -> m.name.equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    /** No keyboard or mouse input for a minute: nothing in the mod may act. */
    public static boolean idle() {
        return System.currentTimeMillis() - lastInput > IDLE_MS;
    }

    /** Modules only run on MineBounds, plus singleplayer for testing. */
    public static boolean allowedHere() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.hasSingleplayerServer()) return true;
        var server = mc.getCurrentServer();
        return server != null && server.ip.toLowerCase().split(":")[0].endsWith("minebounds.com");
    }

    static boolean liveLink() {
        return MbUtils.DEV || (saved.has("liveLink") && saved.get("liveLink").getAsBoolean());
    }

    static void init() {
        try {
            if (Files.exists(FILE)) saved = new GsonBuilder().create().fromJson(Files.readString(FILE), JsonObject.class);
        } catch (IOException | RuntimeException e) {
            MbUtils.LOG.error("Could not read {}, using defaults", FILE, e);
        }
        if (saved == null) saved = new JsonObject();
        install(mbutils.modules.All.modules());
    }

    private static void install(List<Module> next) {
        for (Module m : next) {
            if (!(saved.get("modules") instanceof JsonObject all) || !(all.get(m.name) instanceof JsonObject s)) continue;
            m.enabled = s.get("enabled").getAsBoolean();
            m.key = InputConstants.getKey(s.get("key").getAsString());
        }
        modules = List.copyOf(next);
    }

    static void save() {
        JsonObject all = saved.get("modules") instanceof JsonObject o ? o : new JsonObject();
        for (Module m : modules) {
            JsonObject s = new JsonObject();
            s.addProperty("enabled", m.enabled);
            s.addProperty("key", m.key.getName());
            all.add(m.name, s);
        }
        saved.add("modules", all);
        try {
            Files.writeString(FILE, new GsonBuilder().setPrettyPrinting().create().toJson(saved));
        } catch (IOException e) {
            MbUtils.LOG.error("Could not save {}", FILE, e);
        }
    }

    /** Swaps in freshly compiled modules from a classes folder. Keeps the old ones if anything fails to load. */
    @SuppressWarnings("unchecked")
    static String reload(File classes) throws Exception {
        ClassLoader next = new URLClassLoader(new URL[] {classes.toURI().toURL()}, Modules.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!name.startsWith("mbutils.modules.")) return super.loadClass(name, resolve);
                synchronized (getClassLoadingLock(name)) {
                    Class<?> c = findLoadedClass(name);
                    return c != null ? c : findClass(name);
                }
            }
        };
        var list = (List<Module>) next.loadClass("mbutils.modules.All").getMethod("modules").invoke(null);
        Clicks.clear();
        install(list);
        loader = next;
        return "Loaded " + list.size() + " modules: " + list.stream().map(m -> m.name).toList();
    }

    /** Runs a hook on every enabled module. A module that throws is switched off instead of crashing the game. */
    static void each(Consumer<Module> hook) {
        if (!allowedHere()) return;
        for (Module m : modules) {
            if (m.enabled && !(m.reactive && idle())) guarded(m, hook);
        }
    }

    static void guarded(Module m, Consumer<Module> hook) {
        try {
            hook.accept(m);
        } catch (Exception | LinkageError e) {
            m.enabled = false;
            Clicks.clear();
            MbUtils.LOG.error("Module {} failed and was switched off", m.name, e);
            say(m.name + " hit an error and was switched off.");
        }
    }

    public static void say(String text) {
        Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(Component.literal("[MBU] " + text));
    }
}
