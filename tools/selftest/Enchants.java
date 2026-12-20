import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.*;
import net.minecraft.core.Holder;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.*;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.ServerLinks;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent;

/** A pretend enchant server using the recorded MineBounds pages. Each case starts with a balance; the click log is the result. */
public class Enchants implements DialogConnectionAccess {
    static final Map<String, String> IDS = Map.of("1", "blast", "2", "magnetic", "3", "speculator", "4", "surge", "5", "vein",
            "10", "modify", "11", "UNEQUIP", "12", "upgrades", "13", "BUY", "14", "BUY6");
    static final Map<String, String> NAMES = Map.of("blast", "ʙʟᴀꜱᴛ", "magnetic", "ᴍᴀɢɴᴇᴛɪᴄ", "speculator", "ꜱᴘᴇᴄᴜʟᴀᴛᴏʀ", "surge", "ꜱᴜʀɢᴇ", "vein", "ᴠᴇɪɴ ᴍɪɴᴇ");
    static final Path DATA = Path.of(System.getProperty("user.dir")).resolve("../tools/selftest/data");

    final Minecraft mc;
    final Map<String, Integer> level = new TreeMap<>(Map.of("blast", 2, "magnetic", 3, "speculator", 2, "surge", 3, "vein", 1));
    final boolean refuse;
    final ServerBossEvent hud = new ServerBossEvent(UUID.randomUUID(), Component.empty(), BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.PROGRESS);
    final StringBuilder log = new StringBuilder();
    long shards;
    /** Page on display (list, popup, modify, upgrade) and the enchant it is about. */
    String page = "list", open;

    Enchants(Minecraft mc, long shards, boolean refuse, boolean menu) {
        this.mc = mc; this.shards = shards; this.refuse = refuse;
        showShards(true);
        if (menu) show();
    }

    long price(String e) {
        return Map.of("blast", 2000, "magnetic", 800, "speculator", 1350, "surge", 2450, "vein", 1200).get(e) + 150L * level.get(e);
    }

    static String commas(long n) { return String.format(Locale.ROOT, "%,d", n); }

    void showShards(boolean add) {
        FontDescription font = new FontDescription.Resource(Identifier.parse("minebounds:hud_text_plain_h6_am611500"));
        MutableComponent name = Component.empty();
        String shown = shards >= 1000 ? java.math.BigDecimal.valueOf(shards, 3).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "K" : "" + shards;
        for (String s : List.of("9.99M", shown, "0")) name.append(Component.literal(s).withStyle(x -> x.withFont(font)));
        hud.setName(name);
        mc.gui.hud.getBossOverlay().update(add ? ClientboundBossEventPacket.createAddPacket(hud) : ClientboundBossEventPacket.createUpdateNamePacket(hud));
    }

    void show() {
        try {
            String s = Files.readString(DATA.resolve("enchants-" + page + ".json"));
            for (String e : level.keySet()) s = (level.get(e) == 100 ? s.replace("@" + e + ".price@", "-") : s).replace("@" + e + ".level@", "" + level.get(e)).replace("@" + e + ".price@", commas(price(e)));
            if (open != null) s = s.replace("@name@", NAMES.get(open)).replace("@price@", commas(price(open))).replace("@level@", "" + level.get(open)).replace("@next@", "" + (level.get(open) + 1));
            Dialog d = Dialog.DIRECT_CODEC.parse(mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(s)).getOrThrow();
            mc.gui.setScreen(DialogScreens.createFromData(d, null, this));
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
    }

    @Override public void sendCustomAction(Identifier id, Optional<Tag> payload) {
        String key = payload.get().toString().replaceAll("^\\D*?(-?\\d+).*", "$1"), what = IDS.getOrDefault(key, "?" + payload.get());
        log.append(what).append(what.startsWith("BUY") ? "(" + open + " " + price(open) + ") " : " ");
        // Answer later, like a real server.
        java.util.concurrent.CompletableFuture.delayedExecutor(300, java.util.concurrent.TimeUnit.MILLISECONDS).execute(() -> mc.execute(() -> {
            // As on the real server: from an enchant's own page, clicking an enchant only goes back to the list.
            if (NAMES.containsKey(what)) { boolean back = page.equals("upgrade"); open = what; page = back ? "list" : "popup"; }
            else if (what.equals("modify")) page = "modify";
            else if (what.equals("upgrades")) page = "upgrade";
            else if (what.equals("BUY") && !refuse && price(open) <= shards) { shards -= price(open); level.merge(open, 1, Integer::sum); showShards(false); }
            show();
        }));
    }
    @Override public void disconnect(Component m) {}
    @Override public void runCommand(String c, Screen s) {}
    @Override public void openDialog(Holder<Dialog> d, Screen s) {}
    @Override public ServerLinks serverLinks() { return ServerLinks.EMPTY; }

    static Enchants server;
    static int tick, shown;

    /** What /enchants does on the real server. */
    static void command(Minecraft mc) throws Exception {
        var f = net.minecraft.network.Connection.class.getDeclaredField("channel");
        f.setAccessible(true);
        ((io.netty.channel.Channel) f.get(mc.getConnection().getConnection())).pipeline().addBefore("packet_handler", "enchants_test" + System.nanoTime(), new io.netty.channel.ChannelOutboundHandlerAdapter() {
            @Override public void write(io.netty.channel.ChannelHandlerContext ctx, Object msg, io.netty.channel.ChannelPromise p) throws Exception {
                if (msg instanceof net.minecraft.network.protocol.game.ServerboundChatCommandPacket c && c.command().equals("enchants"))
                    mc.execute(() -> { server.log.append("/enchants "); server.page = "list"; server.show(); });
                else super.write(ctx, msg, p);
            }
        });
    }

    static boolean on() {
        try {
            var m = mbutils.Modules.get("Auto-upgrade");
            var f = m.getClass().getDeclaredField("on");
            f.setAccessible(true);
            return f.getBoolean(m);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    static void on(boolean want) { if (on()) mbutils.Modules.get("Auto-upgrade").onPress(); if (want) mbutils.Modules.get("Auto-upgrade").onPress(); }

    static void begin(Minecraft mc, long shards, boolean refuse, boolean on, boolean menu) {
        mc.gui.hud.getBossOverlay().reset();
        mc.gui.setScreen(null);
        on(on);
        shown = 0;
        server = new Enchants(mc, shards, refuse, menu);
    }

    /** As in a version of the mod that was loaded while the menu was open. */
    static void forget() {
        try {
            var m = mbutils.Modules.get("Auto-upgrade");
            var f = m.getClass().getDeclaredField("page");
            f.setAccessible(true);
            f.set(m, null);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /** Clicks the toggle of this slot. */
    static void slot(Minecraft mc, int n) { button(mc, "" + n); }
    static void button(Minecraft mc, String label) {
        for (var c : mc.gui.screen().children())
            if (c instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().equals(label)) { b.onPress(null); return; }
        throw new IllegalStateException("no button " + label);
    }
    static String saved(Minecraft mc) {
        try { return Files.readAllLines(mc.gameDirectory.toPath().resolve("config/mbutils-no-upgrade.txt")).toString(); } catch (java.io.IOException e) { return "" + e; }
    }

    static String end() {
        return server.log.toString().strip() + (on() ? " [on]" : " [off]");
    }

    /** Runs every case in about 75 s, then puts the click logs in the mbutils.enchants property. */
    public static Object run(Minecraft mc) throws Exception {
        System.setProperty("mbutils.enchants", "running");
        command(mc);
        List<String> results = new ArrayList<>();
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.client.event.ClientTickEvent.Pre.class, e -> {
            if (mc.gui.screen() instanceof DialogScreen<?>) shown++;
            switch (tick++) {
                case 0 -> begin(mc, 9000, false, false, true);
                case 30 -> { results.add("off: " + end()); begin(mc, 5000, false, true, true); }
                case 170 -> { results.add("menu: " + end() + " left " + server.shards); begin(mc, 5000, false, true, false); }
                case 320 -> { results.add("hidden: " + end() + " left " + server.shards + " shown " + shown); server.log.setLength(0); server.shards = 4000; server.showShards(false); }
                case 440 -> { results.add("earned: " + end() + " left " + server.shards + " shown " + shown); begin(mc, 5000, true, true, false); }
                case 950 -> { results.add("refused: " + end()); begin(mc, 1345, false, true, false); }
                case 990 -> { results.add("short: " + end()); begin(mc, 5000, false, true, false); server.level.replaceAll((k, v) -> 100); }
                case 1030 -> { results.add("maxed: " + end()); begin(mc, 5000, false, false, true); server.level.put("surge", 100); server.show(); }
                case 1035 -> { slot(mc, 5); on(true); } // Without Vein Mine
                case 1200 -> { results.add("slot 5 off: " + end() + " left " + server.shards); begin(mc, 5000, false, false, true); }
                case 1205 -> { for (int i = 1; i <= 4; i++) slot(mc, i); on(true); }
                case 1225 -> { results.add("all slots off: " + end() + " " + saved(mc)); for (int i = 1; i <= 5; i++) slot(mc, i); results.add("all back on: " + saved(mc)); begin(mc, 5000, false, false, true); }
                case 1230 -> { button(mc, "Lowest level first"); on(true); }
                case 1430 -> { results.add("cheapest: " + end() + " left " + server.shards + " " + saved(mc)); server.show(); button(mc, "Lowest price first"); results.add("level again: " + saved(mc)); begin(mc, 1400, false, true, true); forget(); }
                case 1540 -> { results.add("loaded with the menu open: " + end());
                    mc.gui.setScreen(null); mc.gui.hud.getBossOverlay().reset(); on(false); System.setProperty("mbutils.enchants", String.join("\n", results)); }
                default -> {}
            }
        });
        return "started";
    }
}
