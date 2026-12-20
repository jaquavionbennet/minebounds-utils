import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import mbutils.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.*;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.ServerLinks;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.world.*;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemLore;

/** A pretend server with /guild, /guild members and the "my guild" boards. The result goes into the mbutils.guild property. */
public class FakeGuild implements DialogConnectionAccess {
    static final Path DATA = Path.of(System.getProperty("user.dir")).resolve("../tools/selftest/data");
    static final Map<String, String> IDS = Map.of("368357357", "change", "202828836", "Gems", "-1208512064", "Xp", "958112846", "mine", "1967615111", "down");
    static final Map<String, String> SMALL = Map.of("Guild Xp", "ɢᴜɪʟᴅ xᴘ", "Gems", "ɢᴇᴍꜱ", "Xp", "xᴘ");
    final Minecraft mc;
    final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    volatile List<String> members;
    volatile String online = "1,2,3", vault = "356,115";
    String board = "Guild Xp";
    boolean mine = true, logOpens = true;
    int at;
    volatile boolean done;
    FakeGuild(Minecraft mc) { this.mc = mc; members = List.of(mc.player.getScoreboardName(), "Player_2", "Player_3", "Player_4", "Player_5", "Player_6"); }

    static ItemStack item(String name, String... lore) {
        var s = new ItemStack(Items.PLAYER_HEAD);
        s.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        s.set(DataComponents.LORE, new ItemLore(Arrays.stream(lore).map(l -> (Component) Component.literal(l)).toList()));
        return s;
    }

    void command(String c) {
        asked.add(c);
        if (c.startsWith("leaderboard")) { mc.execute(this::show); return; }
        if (c.equals("guild logs")) { if (logOpens) mc.execute(() -> showLog("all", 1)); return; }
        var box = new SimpleContainer(54);
        if (c.equals("guild")) box.setItem(4, item("Test Guild", "ᴏᴡɴᴇʀ:Player_2", "ᴍᴇᴍʙᴇʀꜱ:6/20", "ᴠᴀᴜʟᴛ:ꑛ" + vault, "ʏᴏᴜʀ ʀᴀɴᴋ:Recruit"));
        else {
            for (int i = 0; i < members.size(); i++) box.setItem(i, item(members.get(i), "ꥪ", "ʀᴀɴᴋ:" + (i == 1 ? "Owner" : "Member"), "ᴊᴏɪɴᴇᴅ:19 Dec 2026", "ꜱᴛᴀᴛᴜꜱ:" + (online.contains("" + (i + 1)) ? "Online" : "Offline")));
            box.setItem(40, item("ᴍᴇᴍʙᴇʀꜱ", "ᴍᴇᴍʙᴇʀꜱ:6/20"));
        }
        mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst().openMenu(new SimpleMenuProvider((id, inv, pl) -> ChestMenu.sixRows(id, inv, box), Component.literal("x")));
    }

    /** The log like the server's: a filter, and older pages until there are none. A page shows the 2 newest entries left. */
    void showLog(String filter, int page) {
        String me = mc.player.getScoreboardName();
        List<String> all = List.of("Rank changes  Player_2 set " + me + " to Member", "Deposits  " + me + " deposited \uA45B85,000", "Withdrawals  Player_3 withdrew \uA45B1,500", "Deposits  Player_3 deposited \uA45B1,000",
                "Deposits  " + me + " deposited \uA45B50", "Deposits  Gone_1 deposited \uA45B9,999", "Withdrawals  " + me + " withdrew \uA45B50", "Upgrades  Player_2 raised the size to 25 for \uA45B250,000");
        List<String> rows = all.stream().filter(l -> filter.equals("all") || l.startsWith(filter.equals("deposit") ? "Deposits" : "Withdrawals")).toList();
        var text = new StringBuilder();
        for (String l : rows.subList(page * 2 - 2, Math.min(rows.size(), page * 2))) text.append(text.isEmpty() ? "" : "\n").append("20 Dec 11:04  ").append(l).append(".");
        String button = "{'label':'%s','action':{'type':'minecraft:dynamic/custom','id':'paper:dialog_click_callback','additions':{'to':'%s'}}}";
        String json = ("{'type':'minecraft:multi_action','title':'Guild Logs','after_action':'none','pause':false,'body':[{'type':'minecraft:plain_message','contents':'Showing x'},{'type':'minecraft:plain_message','contents':'" + text.toString().replace("\n", "\\n")
                + "'}],'actions':[" + button.formatted("Apply filter", "1") + (page * 2 < rows.size() ? "," + button.formatted("Older \u2192", "" + (page + 1)) : "") + "]}").replace('\'', '"');
        mc.gui.setScreen(DialogScreens.createFromData(Dialog.DIRECT_CODEC.parse(mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(json)).getOrThrow(), null, this));
    }

    void show() {
        try {
            String s = Files.readString(DATA.resolve("leaderboard-" + (at < 0 ? "boards" : "players") + ".json"));
            if (at < 0) {
                if (!board.equals("Gems")) s = s.replace("ɢᴇᴍꜱᴛᴏɴᴇ", "@s").replace("ɢᴇᴍꜱ", "@g").replace("ɢᴜɪʟᴅ xᴘ", "ɢᴇᴍꜱ").replace("@g", "ɢᴜɪʟᴅ xᴘ").replace("@s", "ɢᴇᴍꜱᴛᴏɴᴇ");
            } else {
                s = s.replace("ɢᴇᴍꜱ", SMALL.get(board));
                if (mine) s = s.replace("ᴍʏ ɢᴜɪʟᴅ", "ᴘʟᴀʏᴇʀꜱ");
                int n = mine ? members.size() : 90;
                for (int i = 1; i <= 4; i++) {
                    int p = at + i;
                    s = s.replace("@r" + i + "@.", p > n ? "-" : p + ".").replace("@n" + i + "@", !mine ? "Stranger_" + p : p > n ? "" : members.get(n - p)).replace("@v" + i + "@", "" + (board.equals("Guild Xp") ? 0 : 1000 - p));
                }
                if (at + 4 >= n) s = s.replace("ꜱᴄʀᴏʟʟ ᴅᴏᴡɴ", "-");
            }
            Dialog d = Dialog.DIRECT_CODEC.parse(mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(s)).getOrThrow();
            mc.gui.setScreen(DialogScreens.createFromData(d, null, this));
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
    }

    @Override public void sendCustomAction(Identifier id, Optional<Tag> payload) {
        if (payload.get() instanceof net.minecraft.nbt.CompoundTag t && t.contains("filter")) {
            String filter = t.getStringOr("filter", ""), to = t.getStringOr("to", "");
            asked.add(filter + to);
            CompletableFuture.delayedExecutor(50, TimeUnit.MILLISECONDS).execute(() -> mc.execute(() -> showLog(filter, Integer.parseInt(to))));
            return;
        }
        String key = payload.get().toString().replaceAll("^\\D*?(-?\\d+).*", "$1"), what = IDS.getOrDefault(key, "?" + key);
        asked.add(what);
        CompletableFuture.delayedExecutor(50, TimeUnit.MILLISECONDS).execute(() -> mc.execute(() -> {
            switch (what) {
                case "down" -> at += 4;
                case "change" -> at = -1;
                case "mine" -> { mine = true; at = 0; }
                default -> { board = what; mine = false; at = 0; }
            }
            show();
        }));
    }
    @Override public void disconnect(Component m) {}
    @Override public void runCommand(String c, Screen s) {}
    @Override public void openDialog(Holder<Dialog> d, Screen s) {}
    @Override public ServerLinks serverLinks() { return ServerLinks.EMPTY; }

    static Object get(Class<?> c, Object o, String name) throws Exception { var f = c.getDeclaredField(name); f.setAccessible(true); return f.get(o); }
    static void set(Object o, String name, Object v) throws Exception { var f = o.getClass().getDeclaredField(name); f.setAccessible(true); f.set(o, v); }
    static String table(Minecraft mc) throws Exception {
        Screen s = mc.gui.screen();
        if (s == null || !s.getClass().getSimpleName().equals("GuildMembersScreen")) return "screen " + s;
        var sorted = s.getClass().getDeclaredMethod("sorted", Class.forName("mbutils.modules.GuildMenu$Guild", true, s.getClass().getClassLoader()));
        sorted.setAccessible(true);
        StringBuilder o = new StringBuilder();
        for (Object m : (List<?>) sorted.invoke(null, get(Class.forName("mbutils.modules.GuildMenu", true, s.getClass().getClassLoader()), null, "last"))) {
            var value = s.getClass().getDeclaredMethod("value", m.getClass(), int.class);
            value.setAccessible(true);
            for (int c = 0; c < 7; c++) o.append(value.invoke(null, m, c)).append(c < 6 ? "|" : ";");
        }
        return o.toString().replace(mc.player.getScoreboardName(), "ME") + get(s.getClass(), s, "note");
    }
    static String said(Minecraft mc) throws Exception {
        StringBuilder o = new StringBuilder();
        for (Object m : (List<?>) get(net.minecraft.client.gui.components.ChatComponent.class, mc.gui.hud.getChat(), "allMessages")) {
            String t = ((net.minecraft.client.multiplayer.chat.GuiMessage) m).content().getString();
            if (t.startsWith("[MBU] Guild: ")) o.insert(0, t.substring(13) + "|");
        }
        return o.toString();
    }

    static int step, wait;
    static Object oldGuild;
    static boolean oldOn;
    public static Object run(Minecraft mc) throws Exception {
        System.setProperty("mbutils.guild", "running");
        FakeGuild g = new FakeGuild(mc);
        List<String> r = new ArrayList<>();
        mbutils.Module table = Modules.get("Guild members"), alerts = Modules.get("Guild alerts"), discord = Modules.get("Discord status");
        oldGuild = get(discord.getClass(), discord, "guild");
        oldOn = alerts.enabled;
        alerts.enabled = true;
        mc.gui.hud.getChat().clearMessages(false);
        ClientSendMessageEvents.ALLOW_COMMAND.register(c -> {
            if (g.done || !c.startsWith("guild") && !c.startsWith("leaderboard")) return true;
            mc.getSingleplayerServer().execute(() -> g.command(c));
            return false;
        });
        table.onPress();
        ClientTickEvents.END_CLIENT_TICK.register(e -> {
            if (g.done) return;
            try {
                wait++;
                boolean read = mc.gui.screen() != null && mc.gui.screen().getClass().getSimpleName().equals("GuildMembersScreen") && (int) get(mc.gui.screen().getClass(), mc.gui.screen(), "board") == 4;
                if (step == 0 && read) {
                    r.add(table(mc));
                    r.add(String.join(" ", g.asked));
                    r.add("said " + said(mc));
                    // Player_2 leaves, Player_7 joins, Player_4 comes online, and the vault gets 500 more.
                    g.members = List.of(mc.player.getScoreboardName(), "Player_3", "Player_4", "Player_5", "Player_6", "Player_7");
                    g.online = "1,2,3";
                    g.vault = "356,615";
                    g.asked.clear();
                    mc.gui.setScreen(null);
                    set(discord, "guild", "Test Guild");
                    set(alerts, "lookedAt", 0L);
                    set(alerts, "moved", false);
                    for (int i = 0; i < 60; i++) alerts.onTick();
                    r.add("away: " + get(alerts.getClass(), alerts, "still") + " " + get(alerts.getClass(), alerts, "lookedAt"));
                    set(alerts, "moved", true);
                    alerts.onTick();
                    step++; wait = 0;
                } else if (step == 1 && wait == 60) {
                    r.add(String.join(" ", g.asked) + ", screen " + mc.gui.screen());
                    r.add("said " + said(mc));
                    set(alerts, "moved", true);
                    for (int i = 0; i < 60; i++) alerts.onTick(); // Too soon to look again.
                    step++; wait = 0;
                } else if (step == 2 && wait == 20) {
                    r.add("asked " + g.asked.size());
                    // A rank that can't open the log: no numbers, a note, and no second try.
                    var c = Class.forName("mbutils.modules.GuildMembersScreen", true, table.getClass().getClassLoader());
                    ((Map<?, ?>) get(c, null, "values")).clear();
                    g.logOpens = false;
                    g.asked.clear();
                    table.onPress();
                    step++;
                } else if (step == 3 && read) {
                    r.add("refused: " + table(mc).split(";")[0] + " " + get(mc.gui.screen().getClass(), mc.gui.screen(), "note"));
                    mc.gui.setScreen(null);
                    table.onPress();
                    step++;
                } else if (step == 4 && read) {
                    r.add("asked for the log " + Collections.frequency(g.asked, "guild logs"));
                    mc.gui.setScreen(null);
                    g.end(String.join("\n", r), alerts, discord);
                } else if (wait > 900) g.end(r + "\nstuck at " + step + " " + table(mc) + g.asked, alerts, discord);
            } catch (Exception x) { g.end(r + "\nstep " + step + " " + x, alerts, discord); }
        });
        return "started";
    }
    void end(String result, mbutils.Module alerts, mbutils.Module discord) {
        done = true;
        try { var f = Class.forName("mbutils.modules.GuildMembersScreen", true, alerts.getClass().getClassLoader()).getDeclaredField("refused"); f.setAccessible(true); f.set(null, null); } catch (Exception x) { result += x; }
        alerts.enabled = oldOn;
        try { set(discord, "guild", oldGuild); } catch (Exception x) { result += x; }
        System.setProperty("mbutils.guild", result);
    }
}
