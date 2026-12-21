import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.*;
import net.minecraft.core.Holder;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.ServerLinks;
import net.minecraft.server.dialog.Dialog;

/** A pretend leaderboard server using recorded MineBounds pages. Results go into the mbutils.boards property after about 20 s. */
public class FakeBoards implements DialogConnectionAccess {
    static final Path DATA = Path.of(System.getProperty("user.dir")).resolve("../tools/selftest/data");
    static final Map<String, String> IDS = Map.of("368357357", "change", "581110603", "change", "84848860", "guilds", "1967615111", "down", "1836005327", "down", "-1208512064", "xp", "742243315", "open 2", "-427664775", "silence");
    static final int PLAYERS = 90, GUILDS = 7;
    static final String SMALL = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘꞯʀꜱᴛᴜᴠᴡʏᴢ", CAPITALS = "ABCDEFGHIJKLMNOPQRSTUVWYZ";

    final Minecraft mc;
    final StringBuilder log = new StringBuilder();
    String kind = "players";
    int at, due;
    FakeBoards(Minecraft mc) { this.mc = mc; }

    void show() {
        try {
            String s = Files.readString(DATA.resolve("leaderboard-" + kind + ".json"));
            int n = kind.equals("guilds") ? GUILDS : PLAYERS;
            for (int i = 1; i <= 4; i++) {
                int place = at + i;
                // The last page has fewer rows: take the pattern out of the spare tooltips.
                s = s.replace("@r" + i + "@.", place > n ? "-" : place + ".").replace("@n" + i + "@", kind.equals("guilds") ? "Guild " + place : place == 3 ? mc.player.getScoreboardName() : "Player_" + place).replace("@v" + i + "@", String.format(Locale.ROOT, "%,d", 1_000_000 - 1500 * place));
            }
            if (at + 4 >= n) s = s.replace("ꜱᴄʀᴏʟʟ ᴅᴏᴡɴ", "-");
            // Recorded in small caps; since 2026-12-20 the server writes them as capitals, but leaves x as it was.
            for (int i = 0; i < SMALL.length(); i++) s = s.replace(SMALL.charAt(i), CAPITALS.charAt(i));
            Dialog d = Dialog.DIRECT_CODEC.parse(mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(s)).getOrThrow();
            mc.gui.setScreen(DialogScreens.createFromData(d, null, this));
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
    }

    @Override public void sendCustomAction(Identifier id, Optional<Tag> payload) {
        String key = payload.get().toString().replaceAll("^\\D*?(-?\\d+).*", "$1"), what = IDS.getOrDefault(key, "?" + key);
        if (!what.equals("down")) log.append(what).append(" ");
        if (due++ > 0) log.append("TWO AT ONCE ");
        java.util.concurrent.CompletableFuture.delayedExecutor(100, java.util.concurrent.TimeUnit.MILLISECONDS).execute(() -> mc.execute(() -> {
            due--;
            if (what.equals("silence") || what.startsWith("open")) return;
            if (what.equals("down")) at += 4;
            else { at = 0; kind = what.equals("change") ? "boards" : what.equals("guilds") ? "guilds" : "players"; }
            show();
        }));
    }
    @Override public void disconnect(Component m) {}
    @Override public void runCommand(String c, Screen s) {}
    @Override public void openDialog(Holder<Dialog> d, Screen s) {}
    @Override public ServerLinks serverLinks() { return ServerLinks.EMPTY; }

    static Object field(Object o, String name) throws Exception { var f = o.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(o); }
    static Object call(Object o, String name) throws Exception { var m = o.getClass().getDeclaredMethod(name); m.setAccessible(true); return m.invoke(o); }
    static String look(Minecraft mc) throws Exception {
        Screen s = mc.gui.screen();
        if (s == null || !s.getClass().getSimpleName().equals("LeaderboardScreen")) return "screen " + s;
        var rows = (TreeMap<?, ?>) field(s, "rows");
        Object page = field(s, "page");
        int room = (int) call(s, "columns") * (int) call(s, "lines");
        return call(page, "board") + " " + rows.size() + " rows" + (rows.isEmpty() ? "" : " to " + call(rows.lastEntry().getValue(), "name") + "=" + call(rows.lastEntry().getValue(), "value"))
                + (call(page, "down") == null ? ", end" : ", more, " + (rows.size() >= room && rows.size() < 2 * room + 8 ? "only what fits" : "WRONG NUMBER for " + room)) + (field(s, "note").equals("") ? "" : ", " + field(s, "note"));
    }
    static void button(Minecraft mc, String label) {
        for (var c : mc.gui.screen().children()) if (c instanceof Button b && b.getMessage().getString().equals(label)) { b.onPress(null); return; }
        throw new IllegalStateException("no button " + label);
    }

    static int tick;
    public static Object run(Minecraft mc) {
        System.setProperty("mbutils.boards", "running");
        FakeBoards server = new FakeBoards(mc);
        List<String> r = new ArrayList<>();
        server.show();
        ClientTickEvents.END_CLIENT_TICK.register(e -> {
            if (r.size() == 99) return;
            try {
                switch (tick++) {
                    case 120 -> r.add(look(mc) + ", " + mc.gui.screen().children().size() + " buttons");
                    case 290 -> { r.add(look(mc)); button(mc, "Guilds"); }
                    case 330 -> { r.add(look(mc)); button(mc, "Other boards"); }
                    case 345 -> { Object page = field(mc.gui.screen(), "page"); r.add(((List<?>) call(page, "choices")).size() + " boards"); button(mc, "Xp"); }
                    case 355 -> button(mc, "Guilds"); // While rows are still being read.
                    case 390 -> { r.add(look(mc)); button(mc, "Other boards"); }
                    case 400 -> button(mc, "Xp");
                    case 460 -> button(mc, "All time");
                    case 580 -> { r.add(look(mc)); r.add(server.log.toString().strip()); mc.gui.setScreen(null); System.setProperty("mbutils.boards", String.join("\n", r)); while (r.size() < 99) r.add(""); }
                    default -> { if (tick > 125 && tick < 285) mc.gui.screen().mouseScrolled(50, 80, 0, -1); }
                }
            } catch (Exception x) { System.setProperty("mbutils.boards", r + "\nat " + tick + " " + x); while (r.size() < 99) r.add(""); }
        });
        return "started";
    }
}
