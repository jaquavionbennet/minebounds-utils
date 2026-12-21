package mbutils.modules;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.DialogConnectionAccess;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.body.PlainMessage;

/**
 * Shows the server's leaderboard, four rows a page, as one long list. It is still the server's menu: every page is asked for
 * with its own buttons, the next one only once the last has arrived.
 */
public final class Leaderboard extends Module {
    /** "3. NeedFood (Lv 1)", then "| Guild Level: 0". */
    private static final Pattern ROW = Pattern.compile("^(\\d+)\\. (.+?)\\s*\\n\\s*\\|\\s*.+?: *(.+)\\n");
    /** Compared with {@link #label}: the server wrote these in small caps until 2026-12-20, then in capitals. */
    private static final String CHANGE = "CHANGE LEADERBOARD", ALL_TIME = "ALL TIME", WEEKLY = "WEEKLY", DOWN = "SCROLL DOWN", SHOWING = "SHOWING", VIEW = "TO VIEW";
    private static final List<String> SCOPES = List.of("Players", "Guilds", "My Guild");

    /** A screen that takes the pages while it's open. */
    interface Reader {
        void show(Page page);
    }

    record Row(int place, String name, String value, ClickEvent.Custom open) {}

    /** A button of the server's. Without a click it is the one that's chosen, or not available. */
    record Choice(String name, boolean chosen, ClickEvent.Custom click) {}

    /** One answer from the server: rows of a board, or, if rows is null, the list of boards in choices. */
    record Page(String board, int scope, boolean weekly, List<Row> rows, List<Choice> choices, ClickEvent.Custom change, ClickEvent.Custom period, ClickEvent.Custom down, DialogConnectionAccess connection) {
        boolean sameBoard(Page o) {
            return o != null && rows != null && o.rows != null && board.equals(o.board) && scope == o.scope && weekly == o.weekly;
        }
    }

    public Leaderboard() {
        super("Leaderboard", "Shows the server's leaderboards as one long list instead of 4 rows at a time. The key opens the guild board.", false);
        key = InputConstants.getKey("key.keyboard.j");
        MbUtils.listen(mbutils.event.ScreenEvent.Opening.class, e -> {
            boolean asked = e.getCurrentScreen() instanceof GuildMembersScreen;
            if (Modules.get(name) != this || !(enabled || asked) || !Modules.allowedHere()) return;
            Page page = read(e.getNewScreen());
            if (page == null) return;
            if (e.getCurrentScreen() instanceof Reader open) {
                open.show(page);
                e.setCanceled(true);
            } else {
                e.setNewScreen(new LeaderboardScreen(page));
            }
        });
    }

    @Override
    public void onPress() {
        if (mc.gui.screen() == null) mc.player.connection.sendCommand("leaderboard guilds");
    }

    /** The leaderboard page on this screen, or null if it is anything else. */
    private static Page read(Screen screen) {
        if (!(screen instanceof DialogScreen<?> s)) return null;
        for (var body : ((Dialog) AutoUpgrade.get(DialogScreen.class, s, "dialog")).common().body()) {
            if (!(body instanceof PlainMessage text)) continue;
            Page page = parse(text.contents(), (DialogConnectionAccess) AutoUpgrade.get(DialogScreen.class, s, "connectionAccess"));
            if (page != null) return page;
        }
        return null;
    }

    private static Page parse(Component menu, DialogConnectionAccess connection) {
        // Every button is several text parts with the same tooltip.
        Map<String, Optional<ClickEvent.Custom>> tips = new LinkedHashMap<>();
        menu.visit((style, part) -> {
            if (style.getFont().toString().contains("leaderboard_dialog") && style.getHoverEvent() instanceof HoverEvent.ShowText(var tip))
                tips.putIfAbsent(AutoUpgrade.visible(tip.getString()).strip() + "\n", Optional.ofNullable(style.getClickEvent() instanceof ClickEvent.Custom c ? c : null));
            return Optional.empty();
        }, Optional.empty(), Style.EMPTY);

        ClickEvent.Custom change = click(tips, CHANGE);
        if (change == null) {
            List<Choice> boards = new ArrayList<>();
            boolean any = false;
            for (var t : tips.entrySet()) {
                boolean chosen = t.getKey().lines().anyMatch(l -> label(l).equals(SHOWING));
                any |= chosen || label(t.getKey().strip().lines().reduce((a, b) -> b).orElse("")).endsWith(VIEW);
                String first = plain(t.getKey().lines().findFirst().orElse(""));
                if (!first.equals("Close") && (chosen || t.getValue().isPresent())) boards.add(new Choice(first, chosen, t.getValue().orElse(null)));
            }
            return any ? new Page("", -1, false, null, boards, null, null, null, connection) : null;
        }

        List<Row> rows = new ArrayList<>();
        List<Choice> scopes = new ArrayList<>();
        String board = plain(tips.keySet().iterator().next());
        tips.forEach((tip, click) -> {
            Matcher m = ROW.matcher(tip);
            if (m.find()) rows.add(new Row(Integer.parseInt(m.group(1)), m.group(2), m.group(3).strip(), click.orElse(null)));
        });
        int scope = -1;
        for (int i = 0; i < SCOPES.size(); i++) {
            String name = SCOPES.get(i), none = label("This board has no " + name + " view");
            ClickEvent.Custom c = click(tips, name);
            boolean missing = tips.keySet().stream().anyMatch(k -> label(k).equals(none)), chosen = c == null && !missing;
            if (chosen) scope = i;
            scopes.add(new Choice(name, chosen, c));
        }
        ClickEvent.Custom toAllTime = click(tips, WEEKLY), toWeekly = click(tips, ALL_TIME);
        return new Page(board, scope, toAllTime != null, rows, scopes, change, toAllTime != null ? toAllTime : toWeekly, click(tips, DOWN), connection);
    }

    private static ClickEvent.Custom click(Map<String, Optional<ClickEvent.Custom>> tips, String firstLine) {
        String want = label(firstLine);
        return tips.entrySet().stream().filter(t -> label(t.getKey().lines().findFirst().orElse("")).equals(want)).findFirst().flatMap(Map.Entry::getValue).orElse(null);
    }

    /** Ordinary letters, without the icon in front: "ɢᴜɪʟᴅ xᴘ" and "GUILD xP" are both "Guild Xp". */
    private static String plain(String s) {
        return BuildStats.normal(s.toLowerCase(java.util.Locale.ROOT)).replaceAll("[^ -~]", "").strip();
    }

    /** A button's text, the same whether the server writes it in small caps or capitals. */
    private static String label(String s) {
        return plain(s).toUpperCase(java.util.Locale.ROOT);
    }
}
