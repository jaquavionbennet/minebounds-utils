import java.util.*;
import mbutils.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.*;

/** Feeds the chat made-up messages in the server's formats and writes from every tab. The result goes into the mbutils.chat property. */
public class FakeChat {
    static void get(Minecraft mc, Component c) { mc.gui.chatListener().handleSystemMessage(c, true); }
    static void get(Minecraft mc, String s) { get(mc, Component.literal(s)); }
    static Object field(Object o, String name) throws Exception { var f = (o instanceof ChatComponent ? ChatComponent.class : o.getClass()).getDeclaredField(name); f.setAccessible(true); return f.get(o); }
    static String seen(Minecraft mc) throws Exception {
        Map<String, Integer> n = new TreeMap<>();
        for (Object l : (List<?>) field(mc.gui.hud.getChat(), "trimmedMessages")) {
            String s = ((GuiMessage.Line) l).parent().content().getString();
            n.merge(s.startsWith("GUILD") ? "guild" : s.startsWith("<") ? "private" : s.contains(": hi") ? "global" : s.startsWith("[MBU]") ? "mod" : "other", 1, Integer::sum);
        }
        return n.toString();
    }
    /** Lines on display with a character in this font of the mod's. */
    static int count(Minecraft mc, String font) throws Exception {
        int[] n = {0};
        for (Object l : (List<?>) field(mc.gui.hud.getChat(), "trimmedMessages"))
            ((GuiMessage.Line) l).content().accept((i, s, c) -> { if (!s.getFont().toString().contains("mbutils:" + font)) return true; n[0]++; return false; });
        return n[0];
    }
    /** The step from each line of text that can be clicked to the next, from the bottom up. */
    static List<Integer> steps(Minecraft mc) {
        List<Integer> y = new ArrayList<>(), steps = new ArrayList<>();
        var all = new ActiveTextCollector() {
            Parameters p = new Parameters(new org.joml.Matrix3x2f());
            public Parameters defaultParameters() { return p; }
            public void defaultParameters(Parameters now) { p = now; }
            public void accept(net.minecraft.client.gui.TextAlignment a, int x, int top, Parameters now, net.minecraft.util.FormattedCharSequence s) { y.add(top); }
            public void acceptScrolling(Component c, int a, int b, int d, int e, int f, Parameters now) {}
        };
        mc.gui.hud.getChat().captureClickableText(all, 400, 0, ChatComponent.DisplayMode.FOREGROUND);
        for (int i = y.size() - 1; i > 0; i--) steps.add(y.get(i) - y.get(i - 1));
        return steps;
    }
    static void click(Minecraft mc, String label) {
        for (var c : mc.gui.screen().children()) if (c instanceof AbstractWidget w && w.getMessage().getString().startsWith(label)) { w.onClick(null, false); return; }
        throw new IllegalStateException("no tab " + label);
    }
    static void write(Minecraft mc, String text) { ((ChatScreen) mc.gui.screen()).handleChatInput(text, false); }
    static EditBox box(Minecraft mc) { return (EditBox) mc.gui.screen().children().stream().filter(EditBox.class::isInstance).findFirst().get(); }

    static int tick;
    static boolean done;
    public static Object run(Minecraft mc) {
        System.setProperty("mbutils.chat", "running");
        List<String> sent = Collections.synchronizedList(new ArrayList<>()), r = new ArrayList<>();
        var bus = net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
        bus.addListener(net.neoforged.neoforge.event.CommandEvent.class, e -> { if (!done) { sent.add("/" + e.getParseResults().commandString()); e.setCanceled(true); } });
        bus.addListener(net.neoforged.neoforge.event.ServerChatEvent.class, e -> { if (!done) { sent.add(e.getRawText()); e.setCanceled(true); } });
        var chat = mc.gui.hud.getChat();
        mc.gui.setScreen(null);
        chat.clearMessages(false);
        steps(mc); // Loads its class now: the file is gone by the time the rest runs.
        for (String m : List.of("Chat history", "Chat tabs", "Chat colors")) Modules.get(m).enabled = true;
        bus.addListener(net.neoforged.neoforge.client.event.ClientTickEvent.Post.class, e -> {
            if (done) return;
            try {
                switch (tick++) {
                    case 2 -> {
                        for (int i = 0; i < 2100; i++) get(mc, (i % 2 == 0 ? "TAG " : "") + "\uA8F5 \uA8ED [Long_Player_Name head] Long_Player_Name: hi " + i);
                        for (int i = 0; i < 60; i++) get(mc, Component.literal("GUILD [Player_1 head] Player_1: ").append(Component.literal("hi " + i).withColor(0xFF0000)));
                        get(mc, "GUILD \uA8F5 \uA8ED [Player_1 head] Player_1: hi, my tag is GUILD");
                        get(mc, Component.literal("<  ").append(Component.literal("Nick").withStyle(s -> s.withClickEvent(new ClickEvent.SuggestCommand("/msg Player_2 ")))).append(" » me > hi"));
                        get(mc, "< me » [Player_3 head] Nick Name > hi [Player_5 head] > ho"); // A nickname, and the real name with the face.
                        get(mc, "\uA49A  Player_4 reached Prestige 2");
                        Modules.say("hello");
                        r.add(((List<?>) field(chat, "allMessages")).size() + " kept: " + seen(mc));
                        mc.gui.setScreen(new ChatScreen("", false));
                    }
                    case 5 -> { write(mc, "to all"); click(mc, "Guild"); }
                    case 8 -> {
                        r.add("guild: " + seen(mc));
                        var line = (GuiMessage.Line) ((List<?>) field(chat, "trimmedMessages")).getFirst();
                        StringBuilder colors = new StringBuilder();
                        line.content().accept((i, s, c) -> { if (c == 'G' || c == 'h') colors.append(s.getColor()).append(" "); return true; });
                        r.add("bar " + Integer.toHexString(line.tag().indicatorColor()) + " text " + colors.toString().strip());
                        write(mc, "to guild");
                        chat.scrollChat(5);
                        get(mc, "\uA8F5 \uA8ED [Player_9 head] Player_9: hi");
                        int hidden = (int) field(chat, "chatScrollbarPos");
                        get(mc, "GUILD [Player_1 head] Player_1: hi");
                        int shown = (int) field(chat, "chatScrollbarPos");
                        chat.scrollChat(1000);
                        int top = (int) field(chat, "chatScrollbarPos");
                        get(mc, "\uA8F5 \uA8ED [Player_9 head] Player_9: hi");
                        r.add("scrolled 5, " + hidden + ", " + shown + ", top stays " + (top == (int) field(chat, "chatScrollbarPos")));
                        for (String m : List.of("7: one", "7: two", "1: three")) get(mc, "GUILD [Player_" + m.charAt(0) + " head] Player_" + m);
                        chat.resetChatScroll();
                        r.add("steps " + steps(mc).subList(0, 5));
                        for (int i = 0; i < 40; i++) get(mc, "GUILD [Player_" + i % 2 + " head] Player_" + i % 2 + ": in turns");
                        r.add("in turns " + steps(mc) + ", " + chat.getLinesPerPage() + " lines");
                        chat.scrollChat(1000);
                        r.add("all the way up " + ((List<?>) field(chat, "trimmedMessages")).size() + " = " + ((int) field(chat, "chatScrollbarPos") + steps(mc).size() + 1));
                        click(mc, "Personal");
                    }
                    case 11 -> {
                        r.add("personal: " + seen(mc));
                        write(mc, "to the last one");
                        get(mc, Component.literal("<  ").append(Component.literal("Nick").withStyle(s -> s.withClickEvent(new ClickEvent.SuggestCommand("/msg Player_2 ")))).append(" » me > hi"));
                        write(mc, "still to them");
                        click(mc, "To ");
                        write(mc, "to the other");
                        write(mc, "/spawn");
                        click(mc, "Utils");
                    }
                    case 13 -> {
                        r.add("utils: " + seen(mc) + ", gold " + count(mc, "gold"));
                        write(mc, "to nobody");
                        write(mc, "/fly");
                        click(mc, "Global");
                    }
                    case 15 -> {
                        r.add("global: " + seen(mc));
                        write(mc, "to everyone");
                        get(mc, "\uA455 Guild chat Enabled");
                        write(mc, "not to the guild");
                        get(mc, "\uA455 Guild chat Disabled");
                        write(mc, "to everyone again");
                        click(mc, "All");
                        box(mc).setValue("typed");
                        // Ctrl+Tab, then the other way round.
                        var ctrlTab = new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_TAB, 0, com.mojang.blaze3d.platform.InputConstants.MOD_CONTROL, false);
                        boolean taken = net.neoforged.neoforge.client.ClientHooks.onScreenKeyPressedPre(mc.gui.screen(), ctrlTab);
                        r.add("ctrl+tab " + taken + " keeps \"" + box(mc).getValue() + "\", focus on box " + (mc.gui.screen().getFocused() == box(mc)));
                        click(mc, "All");
                        Modules.get("Chat history").enabled = false;
                    }
                    case 18 -> { get(mc, "last"); r.add("without history " + ((List<?>) field(chat, "allMessages")).size() + " and " + ((List<?>) field(chat, "trimmedMessages")).size()); }
                    case 30 -> { r.add(String.join("|", sent)); end(mc, String.join("\n", r)); }
                    default -> {}
                }
            } catch (Exception x) { end(mc, r + "\nat " + tick + " " + x); }
        });
        return "started";
    }
    static void end(Minecraft mc, String result) {
        done = true;
        Modules.get("Chat history").enabled = true;
        mc.gui.setScreen(null);
        mc.gui.hud.getChat().clearMessages(false);
        System.setProperty("mbutils.chat", result);
    }
}
