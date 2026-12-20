import com.google.gson.*;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.serialization.JsonOps;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.*;
import net.minecraft.client.input.*;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.ServerLinks;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemLore;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/** A pretend enchant menu that answers like MineBounds: options, then Equip or Unequip. A click on an enchant that isn't owned is logged as BUY. */
public class Presets implements DialogConnectionAccess {
    static final List<String> OWNED = List.of("ᴀʀᴄ", "ʙʟᴀꜱᴛ", "ꜰᴏʀᴛᴜɴᴇ", "ꜱᴜʀɢᴇ", "x ᴍɪɴᴇ"), ALL = List.of("ᴀʀᴄ", "ʙʟᴀꜱᴛ", "ꜰᴏʀᴛᴜɴᴇ", "ꜱᴜʀɢᴇ", "x ᴍɪɴᴇ", "ᴘᴜʟꜱᴇ");
    static final Map<String, String> SHOWN = Map.of("ᴀʀᴄ", "Arc 65", "ʙʟᴀꜱᴛ", "Blast 14", "ꜰᴏʀᴛᴜɴᴇ", "Fortune IX", "ꜱᴜʀɢᴇ", "Surge 13", "x ᴍɪɴᴇ", "X Mine 3");
    static final int LEFT = InputConstants.MOUSE_BUTTON_LEFT, RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;
    final Minecraft mc;
    final Set<String> on = new TreeSet<>(Set.of("ᴀʀᴄ", "ʙʟᴀꜱᴛ"));
    final StringBuilder log = new StringBuilder();
    String selected;
    boolean silent;

    Presets(Minecraft mc) { this.mc = mc; pickaxe(); }

    void turbo(boolean on) { mc.player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_BREAK_SPEED).setBaseValue(on ? 1001 : 1); }
    void pickaxe() {
        var s = new ItemStack(Items.DIAMOND_PICKAXE);
        s.set(DataComponents.LORE, new ItemLore(on.stream().map(e -> (Component) Component.literal(SHOWN.get(e))).toList()));
        mc.player.getInventory().setItem(mc.player.getInventory().getSelectedSlot(), s);
    }
    static JsonObject text(String t) { var o = new JsonObject(); o.addProperty("text", t); return o; }
    JsonObject button(String id, String t, String tip, List<String> lore) {
        var o = text(t);
        var payload = new JsonObject(); payload.addProperty("what", id);
        var c = new JsonObject(); c.addProperty("action", "custom"); c.addProperty("id", "paper:click_callback"); c.add("payload", payload);
        o.add("click_event", c);
        if (tip == null) return o;
        var lines = new JsonArray(); lore.forEach(l -> lines.add(text(l)));
        var parts = new JsonObject(); parts.add("minecraft:custom_name", text(tip)); parts.add("minecraft:lore", lines);
        var h = new JsonObject(); h.addProperty("action", "show_item"); h.addProperty("id", "minecraft:paper"); h.add("components", parts);
        o.add("hover_event", h);
        return o;
    }
    JsonObject icon(String e) {
        List<String> lore = new ArrayList<>();
        if (!OWNED.contains(e)) lore.add("→ ʟᴇꜰᴛ-ᴄʟɪᴄᴋ ᴛᴏ ʙᴜʏ ꜰᴏʀ ꑝ700");
        else {
            lore.add("ᴄᴜʀʀᴇɴᴛ ʟᴇᴠᴇʟ: 5");
            if (!on.contains(e) && on.size() >= 3) lore.add("ᴘᴜᴛꜱ ʏᴏᴜ ᴏᴠᴇʀ ᴛʜᴇ ᴡᴇɪɢʜᴛ ʟɪᴍɪᴛ");
            else lore.add(e.equals(selected) ? "→ ᴄʟɪᴄᴋ ᴛᴏ ᴅᴇꜱᴇʟᴇᴄᴛ" : "→ ᴄʟɪᴄᴋ ꜰᴏʀ ᴏᴘᴛɪᴏɴꜱ");
        }
        return button(e, "\uE000", "ᴛɪᴇʀ ɪɪ꒪ " + e, lore);
    }
    void show() {
        var menu = text(""); var extra = new JsonArray(); menu.add("extra", extra);
        for (String e : ALL) if (on.contains(e)) extra.add(icon(e));
        if (selected != null && on.contains(selected)) extra.add(button("UNEQUIP", "ᴜɴᴇǫᴜɪᴘ", null, null));
        extra.add(text("WEIGHT")); extra.add(text("ᴘʀᴇꜱᴇᴛ 1"));
        for (String e : ALL) if (!on.contains(e)) extra.add(icon(e));
        if (selected != null && !on.contains(selected)) extra.add(button("EQUIP", "ᴇǫᴜɪᴘ", null, null));
        try {
            JsonObject d = JsonParser.parseString(Files.readString(Path.of(System.getProperty("user.dir")).resolve("../tools/selftest/data/enchants-list.json"))).getAsJsonObject();
            var body = d.get("body").isJsonArray() ? d.getAsJsonArray("body").get(0).getAsJsonObject() : d.getAsJsonObject("body");
            body.getAsJsonObject("description").add("contents", menu);
            mc.gui.setScreen(DialogScreens.createFromData(Dialog.DIRECT_CODEC.parse(mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE), d).getOrThrow(), null, this));
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
    }
    @Override public void sendCustomAction(Identifier id, Optional<Tag> payload) {
        String what = payload.get().toString().replaceAll("^.*?:\\s*[\"'](.*)[\"']}$", "$1");
        log.append(what.equals("EQUIP") ? "+" + SHOWN.get(selected) : what.equals("UNEQUIP") ? "-" + SHOWN.get(selected) : ALL.contains(what) && !OWNED.contains(what) ? "BUY" : ".").append(' ');
        if (silent) return;
        java.util.concurrent.CompletableFuture.delayedExecutor(100, java.util.concurrent.TimeUnit.MILLISECONDS).execute(() -> mc.execute(() -> {
            if (what.equals("EQUIP")) { on.add(selected); selected = null; }
            else if (what.equals("UNEQUIP")) { on.remove(selected); selected = null; }
            else selected = what.equals(selected) ? null : what;
            pickaxe();
            show();
        }));
    }
    @Override public void disconnect(Component m) {}
    @Override public void runCommand(String c, Screen s) {}
    @Override public void openDialog(Holder<Dialog> d, Screen s) {}
    @Override public ServerLinks serverLinks() { return ServerLinks.EMPTY; }

    static Presets server;
    static mbutils.Module m;
    static int tick, shown;
    static Object call(String name, Class<?>[] types, Object... args) {
        try { var x = m.getClass().getDeclaredMethod(name, types); x.setAccessible(true); return x.invoke(m, args); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    /** Clicks row n of the list, so many pixels from its left, or from its right if negative. */
    static void click(Minecraft mc, int row, int dx, int button, boolean shift) {
        Screen s = mc.gui.screen();
        Class<?>[] t = {Screen.class};
        int x = (int) call("left", t, s), w = (int) call("width", t, s), y = (int) call("top", t, s);
        var e = new ScreenEvent.MouseButtonPressed.Pre(s, new MouseButtonEvent(dx < 0 ? x + w + dx : x + dx, y + row * 22 + 5, new MouseButtonInfo(button, shift ? InputConstants.MOD_SHIFT : 0)), false);
        NeoForge.EVENT_BUS.post(e);
        if (!e.isCanceled()) throw new IllegalStateException("click on row " + row + " not taken");
    }
    static String saved() {
        try { return Files.readString(Path.of("config/mbutils-presets.json")).replace("\"", ""); } catch (java.io.IOException e) { return "none"; }
    }
    static String state() {
        String r = server.log.toString().strip() + " => " + server.on.stream().map(SHOWN::get).toList() + " shown " + shown;
        server.log.setLength(0); shown = 0;
        return r;
    }

    /** Takes about 25 s. The result goes in the mbutils.presets property. */
    public static Object run(Minecraft mc) throws Exception {
        System.setProperty("mbutils.presets", "running");
        Files.deleteIfExists(Path.of("config/mbutils-presets.json"));
        mc.gui.setScreen(null);
        var list = mbutils.Modules.class.getDeclaredField("modules"); list.setAccessible(true);
        var before = list.get(null);
        m = (mbutils.Module) mbutils.Modules.get("Enchant presets").getClass().getConstructor().newInstance();
        var previous = mbutils.Modules.get("Previous preset");
        list.set(null, List.of(m, previous));
        server = new Presets(mc);
        var channel = net.minecraft.network.Connection.class.getDeclaredField("channel"); channel.setAccessible(true);
        var pipe = ((io.netty.channel.Channel) channel.get(mc.getConnection().getConnection())).pipeline();
        pipe.addBefore("packet_handler", "presets_test", new io.netty.channel.ChannelOutboundHandlerAdapter() {
            @Override public void write(io.netty.channel.ChannelHandlerContext ctx, Object msg, io.netty.channel.ChannelPromise p) throws Exception {
                if (msg instanceof ServerboundChatCommandPacket c && c.command().equals("enchants")) mc.execute(() -> { server.log.append("/ "); if (!server.silent) { server.selected = null; server.show(); } });
                else super.write(ctx, msg, p);
            }
        });
        List<String> r = new ArrayList<>();
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.client.event.ClientTickEvent.Pre.class, e -> {
            if (tick > 1000) return;
            if (mc.gui.screen() instanceof DialogScreen<?>) shown++;
            try { switch (tick++) {
                case 0 -> server.show();
                case 5 -> { click(mc, 0, 5, LEFT, false); server.on.clear(); server.on.addAll(Set.of("ꜰᴏʀᴛᴜɴᴇ", "ꜱᴜʀɢᴇ", "x ᴍɪɴᴇ")); server.pickaxe(); server.show(); click(mc, 1, 5, LEFT, false); r.add("saved: " + saved()); }
                case 8 -> { click(mc, 0, 5, RIGHT, false); type(mc, "Mining"); click(mc, 1, 5, RIGHT, false); type(mc, "Burst"); key(mc, InputConstants.KEY_RETURN); click(mc, 0, 5, RIGHT, false); type(mc, "No"); key(mc, InputConstants.KEY_ESCAPE); click(mc, 3, 5, LEFT, false); wheel(mc, 3, -1); r.add("named: " + saved()); click(mc, 3, 5, LEFT, false); r.add("turbo off: " + saved()); click(mc, 3, 5, LEFT, false); wheel(mc, 3, 1); wheel(mc, 3, 1); r.add("turbo on, round the list: " + saved()); click(mc, 0, 5, LEFT, false); state(); }
                case 50 -> { String s = state(); r.add("clicked: " + s.substring(0, s.indexOf(" shown"))); mc.gui.setScreen(null); shown = 0; m.onPress(); }
                case 100 -> { r.add("next: " + state()); previous.onPress(); }
                case 150 -> { r.add("previous: " + state()); server.turbo(true); }
                case 200 -> { r.add("turbo: " + state()); server.turbo(false); }
                case 260 -> { r.add("over: " + state()); server.turbo(true); }
                case 264 -> server.turbo(false); // Over before the swap is.
                case 320 -> { r.add("short: " + state()); m.onPress(); m.onPress(); m.onPress(); }
                case 370 -> { r.add("three presses: " + state()); server.on.remove("ᴀʀᴄ"); server.pickaxe(); server.show(); click(mc, 0, 5, LEFT, true); r.add("replaced: " + saved()); click(mc, 0, -5, LEFT, false); r.add("asked: " + saved().contains("Mining")); click(mc, 0, -5, LEFT, false); r.add("deleted: " + saved());
                    Screen s = mc.gui.screen(); int w = s.width, h = s.height; s.width = 853; s.height = 456; // A window with room for them all.
                    for (int i = 1; i < 12; i++) click(mc, Math.min(i, 10), 5, LEFT, false);
                    var at = m.getClass().getDeclaredField("scroll"); at.setAccessible(true); call("clampScroll", new Class<?>[] {Screen.class}, s); String rows = "rows " + call("rows", new Class<?>[] {Screen.class}, s) + " from " + at.get(m); wheel(mc, 0, 1); r.add(rows + ", wheel up " + at.get(m));
                    s.width = w; s.height = h; mc.gui.setScreen(null);
                    Files.writeString(Path.of("config/mbutils-presets.json"), "[{\"name\":\"Other\",\"enchants\":[\"Arc\",\"Pulse\"]}]"); m = (mbutils.Module) m.getClass().getConstructor().newInstance(); list.set(null, List.of(m, previous)); state(); m.onPress(); }
                case 420 -> { r.add("not owned: " + state()); server.silent = true; server.on.clear(); server.on.add("ʙʟᴀꜱᴛ"); server.pickaxe(); m.onPress(); }
                case 640 -> { r.add("no answer: " + state() + " busy " + call("busy", new Class<?>[0])); tick = 2000; end(mc, list, before, pipe); System.setProperty("mbutils.presets", String.join("\n", r)); }
                default -> {}
            } } catch (Throwable x) { tick = 2000; end(mc, list, before, pipe); System.setProperty("mbutils.presets", String.join("\n", r) + "\nERR " + x + Arrays.toString(x.getStackTrace()).substring(0, 400)); }
        });
        return "started";
    }
    static void wheel(Minecraft mc, int row, int up) {
        Screen s = mc.gui.screen();
        Class<?>[] t = {Screen.class};
        var e = new ScreenEvent.MouseScrolled.Pre(s, (int) call("left", t, s) + 5, (int) call("top", t, s) + row * 22 + 5, 0, up);
        NeoForge.EVENT_BUS.post(e);
        if (!e.isCanceled()) throw new IllegalStateException("wheel on row " + row + " not taken");
    }
    static void type(Minecraft mc, String text) { for (char c : text.toCharArray()) NeoForge.EVENT_BUS.post(new ScreenEvent.CharacterTyped.Pre(mc.gui.screen(), new CharacterEvent(c))); }
    static void key(Minecraft mc, int key) {
        var e = new ScreenEvent.KeyPressed.Pre(mc.gui.screen(), new KeyEvent(key, 0, 0, false));
        NeoForge.EVENT_BUS.post(e);
        if (!e.isCanceled()) throw new IllegalStateException("key " + key + " not taken");
    }
    static void end(Minecraft mc, java.lang.reflect.Field list, Object before, io.netty.channel.ChannelPipeline pipe) {
        try { list.set(null, before); pipe.remove("presets_test"); Files.deleteIfExists(Path.of("config/mbutils-presets.json")); } catch (Exception e) { throw new IllegalStateException(e); }
        mc.gui.setScreen(null); server.turbo(false); mc.player.getInventory().setItem(mc.player.getInventory().getSelectedSlot(), ItemStack.EMPTY);
    }
}
