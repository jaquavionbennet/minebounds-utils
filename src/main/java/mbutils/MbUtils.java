package mbutils;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import mbutils.event.ClientChatEvent;
import mbutils.event.ClientChatReceivedEvent;
import mbutils.event.ClientTickEvent;
import mbutils.event.Event;
import mbutils.event.ExtractLevelRenderStateEvent;
import mbutils.event.ItemTooltipEvent;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

/**
 * The entry point, and the part that stays for as long as the game runs. Events reach everything else, starting at {@link App},
 * through here, so that the development link (docs/live-link.md) can replace it while playing. The replacement has its own
 * copy of every other class, so it can only use what's public in this one, mbutils.event and mbutils.mixin.
 */
public final class MbUtils implements ClientModInitializer {
    public static final Logger LOG = LogUtils.getLogger();
    /** Set only by the Gradle dev client. */
    public static final boolean DEV = Boolean.getBoolean("mbutils.dev");
    public static final KeyMapping MENU = new KeyMapping("key.mbutils.menu", InputConstants.KEY_RSHIFT, KeyMapping.Category.MISC);
    /** For what has to outlive a replacement. */
    public static final Map<String, Object> KEEP = new ConcurrentHashMap<>();

    private record Listener<E extends Event>(Class<E> type, Consumer<E> run) {
        void add() {
            BUS.computeIfAbsent(type, t -> new CopyOnWriteArrayList<>()).add(this);
        }

        void remove() {
            BUS.get(type).remove(this);
        }
    }

    /** Fabric's events can't be unregistered, so each is registered once, and what listens is kept here. */
    private static final Map<Class<?>, List<Listener<?>>> BUS = new ConcurrentHashMap<>();
    private static List<Listener<?>> listeners = new ArrayList<>();

    @Override
    public void onInitializeClient() {
        KeyMappingHelper.registerKeyMapping(MENU);
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> App.start());
        // Fabric has no event for the rest, see mbutils.mixin.
        ClientTickEvents.END_CLIENT_TICK.register(mc -> post(new ClientTickEvent.Post()));
        LevelExtractionEvents.END_EXTRACTION.register(c -> post(new ExtractLevelRenderStateEvent(c.levelState(), c.camera())));
        ItemTooltipCallback.EVENT.register((item, context, flag, lines) -> post(new ItemTooltipEvent(item, lines)));
        ClientReceiveMessageEvents.GAME.register((text, overlay) -> post(new ClientChatReceivedEvent.System(text, overlay)));
        ClientReceiveMessageEvents.CHAT.register((text, signed, sender, type, time) -> {
            if (signed == null) return; // Not from a player.
            boolean secure = Minecraft.getInstance().options.onlyShowSecureChat().get();
            post(new ClientChatReceivedEvent.Player(!signed.filterMask().isEmpty() ? text : (secure ? signed.removeUnsignedContent() : signed).decoratedContent()));
        });
        ClientSendMessageEvents.ALLOW_CHAT.register(text -> {
            var e = new ClientChatEvent(text);
            post(e);
            return !e.isCanceled();
        });
    }

    public static String version() {
        return FabricLoader.getInstance().getModContainer("mbutils").orElseThrow().getMetadata().getVersion().getFriendlyString();
    }

    /** Use this for every event, so that a replacement can take the listener away. One that fails is removed instead of crashing the game. */
    public static <E extends Event> void listen(Class<E> type, Consumer<E> run) {
        Listener<E> l = new Listener<>(type, run);
        listeners.add(l);
        l.add();
    }

    /** Only for this class and the mixins. */
    @SuppressWarnings("unchecked")
    public static <E extends Event> void post(E event) {
        List<Listener<?>> to = BUS.get(event.getClass());
        if (to == null) return;
        for (Listener<?> l : to) {
            try {
                ((Consumer<E>) l.run).accept(event);
            } catch (Exception | LinkageError x) {
                LOG.error("A listener for {} failed and was removed", l.type.getName(), x);
                l.remove();
                listeners.remove(l);
            }
            if (event.isCanceled()) return;
        }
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
