package mbutils;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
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
 * The entry point, and the part that stays for as long as the game runs. Everything else, starting at {@link App}, can be
 * replaced while playing by the development link (docs/live-link.md). The replacement has its own copy of every other class,
 * so it can only use what's public in this one.
 */
@Mod(value = "mbutils", dist = Dist.CLIENT)
public final class MbUtils {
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
    private static String version;

    public MbUtils(IEventBus modBus, ModContainer mod) {
        version = mod.getModInfo().getVersion().toString();
        modBus.addListener(RegisterKeyMappingsEvent.class, e -> e.register(MENU));
        // Minecraft.getInstance() is still null in this constructor.
        modBus.addListener(FMLClientSetupEvent.class, e -> e.enqueueWork(App::start));
    }

    public static String version() {
        return version;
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

    /** For the development link: takes every listener away, and returns what puts them back. */
    public static Runnable unlistenAll() {
        List<Listener<?>> before = listeners;
        before.forEach(Listener::remove);
        listeners = new ArrayList<>();
        return () -> {
            listeners.forEach(Listener::remove);
            listeners = before;
            before.forEach(Listener::add);
        };
    }
}
