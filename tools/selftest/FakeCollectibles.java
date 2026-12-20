import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.*;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** A collectible, a claimed one, furniture, and one without a box to click. Then claims the first, and gets gems and an item for it. */
public class FakeCollectibles {
    static final ServerBossEvent hud = new ServerBossEvent(UUID.randomUUID(), Component.empty(), BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.PROGRESS);
    static int tick;
    static void gems(Minecraft mc, String n, String... lines) {
        MutableComponent name = Component.empty();
        for (String s : new String[] {n, "244", "0"}) name.append(Component.literal(s).withStyle(x -> x.withFont(new FontDescription.Resource(Identifier.parse("minebounds:hud_text_plain_h6_am611500")))));
        for (String s : lines) name.append(Component.literal("\uE001" + s.replace("_", "\u200A") + "\uE001"));
        hud.setName(name);
        mc.gui.hud.getBossOverlay().update(ClientboundBossEventPacket.createUpdateNamePacket(hud));
    }
    static void command(Minecraft mc, String c) {
        var server = mc.getSingleplayerServer();
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), c));
    }
    static void paper(Minecraft mc, int x, double z, String components) {
        command(mc, String.format(Locale.ROOT, "summon item_display %.1f %.1f %.1f {item:{id:\"minecraft:paper\",count:1,components:{%s}}}", mc.player.getX() + x, mc.player.getY() + 0.5, mc.player.getZ() + z, components));
    }
    static void box(Minecraft mc, int x, double z) {
        command(mc, String.format(Locale.ROOT, "summon interaction %.1f %.1f %.1f", mc.player.getX() + x, mc.player.getY(), mc.player.getZ() + z));
    }
    public static Object run(Minecraft mc) throws Exception {
        System.clearProperty("mbutils.collectibles");
        mc.gui.hud.getChat().clearMessages(true);
        mc.gui.hud.getBossOverlay().reset();
        mc.gui.hud.getBossOverlay().update(ClientboundBossEventPacket.createAddPacket(hud));
        gems(mc, "36K");
        command(mc, "clear @a");
        command(mc, "kill @e[type=item_display]");
        command(mc, "kill @e[type=interaction]");
        command(mc, "kill @e[type=text_display]");
        String frog = "\"minecraft:custom_name\":{text:\"Red Frog\",italic:false},\"minecraft:custom_model_data\":{floats:[1347f]}";
        paper(mc, 4, -2, frog);
        box(mc, 4, -2);
        paper(mc, 4, 0, frog);
        box(mc, 4, 0);
        command(mc, String.format(Locale.ROOT, "summon text_display %.1f %.1f %.1f {text:{text:\"ᴄʟᴀɪᴍᴇᴅ\",color:\"green\",bold:true}}", mc.player.getX() + 4, mc.player.getY() + 1, mc.player.getZ()));
        paper(mc, 4, 2, "\"minecraft:item_name\":{text:\"Horizontal TV\"},\"minecraft:custom_model_data\":{floats:[5f]},\"minecraft:custom_data\":{nexo:{furniture:1b}}");
        box(mc, 4, 2);
        paper(mc, 4, 4, frog);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, e -> {
            var m = mbutils.Modules.get("Collectibles");
            switch (tick++) {
                case 45 -> { System.setProperty("mbutils.collectibles", "before " + open(m)); gems(mc, "36.2K"); command(mc, "give @a golden_carrot 3"); } // The reward can come first.
                case 47 -> { aim(m); m.onChat("ꑕ Found a new collectible."); System.setProperty("mbutils.collectibles", System.getProperty("mbutils.collectibles") + "\nafter "); }
                case 49 -> System.setProperty("mbutils.collectibles", System.getProperty("mbutils.collectibles") + open(m));
                case 80 -> {
                    set(m);
                    m.onChat("ꑕ Found a new collectible.");
                }
                case 85 -> gems(mc, "36.4K"); // Or after.
                case 110 -> { gems(mc, "101K"); set(m); }
                case 120 -> { aim(m); m.onChat("ꑕ Found a new collectible."); } // Too rounded to show 200.
                case 150 -> { set(m); m.onChat("ꑕ Found a new collectible."); }
                case 155 -> gems(mc, "101K", "+200_Gems", "+50_XP"); // The server says it itself.
                case 180 -> { mc.gui.hud.getBossOverlay().reset(); System.setProperty("mbutils.collectibles", "done\n" + System.getProperty("mbutils.collectibles")); }
                default -> {}
            }
        });
        return "ok";
    }
    static java.lang.reflect.Field field(Object m, String n) throws Exception { var f = m.getClass().getDeclaredField(n); f.setAccessible(true); return f; }
    static String open(Object m) {
        try {
            List<String> names = new ArrayList<>();
            for (Object o : (List<?>) field(m, "open").get(null)) { var n = o.getClass().getDeclaredMethod("name"); n.setAccessible(true); names.add((String) n.invoke(o)); }
            return names.toString();
        } catch (Exception e) { return e.toString(); }
    }
    /** As if the one with a box was just clicked. */
    static void aim(Object m) {
        try { field(m, "aimed").set(m, ((List<?>) field(m, "open").get(null)).get(0)); field(m, "since").set(m, 0); } catch (Exception e) { throw new IllegalStateException(e); }
    }
    /** The claimed one again, as if it were a new one. */
    static void set(Object m) {
        try { ((Map<?, ?>) field(m, "claimed").get(null)).clear(); m.getClass().getMethod("onTick").invoke(m); aim(m); } catch (Exception e) { throw new IllegalStateException(e); }
    }
}
