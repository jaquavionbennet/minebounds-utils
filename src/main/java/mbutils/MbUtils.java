package mbutils;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.ClassEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * The part that stays for as long as the game runs. Everything else, starting at {@link App}, can be replaced while playing:
 * by {@link Patch} with a newer release, and by tools/live.py. The replacement has its own copy of every other class here,
 * so it can only use what's public in this one.
 */
@Mod(value = "mbutils", dist = Dist.CLIENT)
public final class MbUtils {
    /** Raise this when something public here changes, or a release needs new assets or key mappings. Such a release can't be patched in. */
    public static final int HOST = 1;
    public static final Logger LOG = LogUtils.getLogger();
    /** Set only by the Gradle dev client. */
    public static final boolean DEV = Boolean.getBoolean("mbutils.dev");
    public static final KeyMapping MENU = new KeyMapping("key.mbutils.menu", InputConstants.KEY_RSHIFT, KeyMapping.Category.MISC);
    /** For what has to outlive a replacement. */
    public static final Map<String, Object> KEEP = new ConcurrentHashMap<>();

    private record Listener<E extends Event>(Class<E> type, Consumer<E> run) {
        void add() {
            NeoForge.EVENT_BUS.addListener(type, run);
        }

        void remove() {
            NeoForge.EVENT_BUS.unregister(run);
        }
    }

    private static List<Listener<?>> listeners = new ArrayList<>();
    private static ClassLoader code = MbUtils.class.getClassLoader();
    private static String installed, running;

    public MbUtils(IEventBus modBus, ModContainer mod) {
        installed = running = mod.getModInfo().getVersion().toString();
        modBus.addListener(RegisterKeyMappingsEvent.class, e -> e.register(MENU));
        // Minecraft.getInstance() is still null in this constructor.
        modBus.addListener(FMLClientSetupEvent.class, e -> e.enqueueWork(App::start));
    }

    /** The version in the mods folder. */
    public static String installed() {
        return installed;
    }

    /** The version that's running: newer than the installed one after a patch. */
    public static String running() {
        return running;
    }

    public static ClassLoader code() {
        return code;
    }

    /** Use this for every event, so that a replacement can take the listener away. One that fails is removed instead of crashing the game. */
    public static <E extends Event> void listen(Class<E> type, Consumer<E> run) {
        List<Listener<?>> owner = listeners;
        Object[] self = new Object[1];
        Listener<E> l = new Listener<>(type, e -> {
            try {
                run.accept(e);
            } catch (Exception | LinkageError x) {
                LOG.error("A listener for {} failed and was removed", type.getName(), x);
                ((Listener<?>) self[0]).remove();
                owner.remove(self[0]);
            }
        });
        self[0] = l;
        owner.add(l);
        l.add();
    }

    /** Replaces everything but this class. If the new code doesn't start, the old carries on as if nothing happened. Render thread only. */
    public static void replace(Code next, String version) throws Exception {
        Class<?> app = Class.forName("mbutils.App", true, next);
        if (app.getField("NEEDS").getInt(null) > HOST) throw new NeedsRestart();

        List<Listener<?>> before = listeners;
        ClassLoader oldCode = code;
        String oldVersion = running;
        before.forEach(Listener::remove);
        listeners = new ArrayList<>();
        code = next;
        running = version;
        try {
            app.getMethod("start").invoke(null);
        } catch (Exception | LinkageError e) {
            listeners.forEach(Listener::remove);
            listeners = before;
            code = oldCode;
            running = oldVersion;
            before.forEach(Listener::add);
            throw e;
        }
    }

    public static final class NeedsRestart extends Exception {}

    /** The classes of a replacement, by name. Never falls back to the installed copy of a class: mixing two versions would break in odd ways. */
    public static final class Code extends ClassLoader {
        private final Map<String, byte[]> classes;

        public Code(Map<String, byte[]> classes) {
            super(MbUtils.class.getClassLoader());
            this.classes = classes;
        }

        /** Has Java check every class, so damaged or unsuitable ones are found before anything runs. */
        public void check() throws ClassNotFoundException {
            for (var c : classes.entrySet()) {
                if (stays(c.getKey())) continue;
                loadClass(c.getKey(), true);
                // Java itself only misses a class once it's needed, which could be much later.
                for (var entry : ClassFile.of().parse(c.getValue()).constantPool()) {
                    if (!(entry instanceof ClassEntry used)) continue;
                    String name = used.asInternalName().replace('/', '.');
                    // Releases don't have the development link, and App looks before using it.
                    if (name.startsWith("mbutils.") && !name.startsWith("mbutils.Bridge")) loadClass(name, false);
                }
            }
        }

        private static boolean stays(String name) {
            return name.equals("mbutils.MbUtils") || name.startsWith("mbutils.MbUtils$");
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
}
