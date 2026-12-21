package mbutils.modules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import mbutils.modules.GuildMenu.Guild;
import mbutils.modules.GuildMenu.Member;
import mbutils.modules.Leaderboard.Choice;
import mbutils.modules.Leaderboard.Page;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.DialogConnectionAccess;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.action.Action;
import net.minecraft.server.dialog.body.PlainMessage;

/** The guild menu, the server's "my guild" boards and what the guild log says about the vault side by side. Asks for one thing at a time, and shows what it has meanwhile. */
final class GuildMembersScreen extends Screen implements Leaderboard.Reader {
    private static final int LINE = 12, TOP = 58, WIDTH = 452, PAUSE_MS = 150, ANSWER_MS = 5_000, MAX_STEPS = 80;
    private static final List<String> BOARDS = List.of("Guild Xp", "Gems", "Xp"), HEADS = List.of("Name", "Rank", "Joined", "Guild XP", "Gems", "XP", "Contributions");
    /** The step after the boards, and the one after that. */
    private static final int LOG = BOARDS.size(), DONE = LOG + 1;
    private static final Pattern VAULT = Pattern.compile("(?m)^.*? (Deposits|Withdrawals) +(\\S+) .*?([\\d,]+)\\.$");
    /** Where each column's button starts, and the end of the last. Texts go left in the first three and right in the numbers. */
    private static final int[] X = {0, 110, 162, 230, 282, 332, 380, WIDTH};
    /** By board, then by name. Kept, so that opening this again shows the last numbers while new ones come in. */
    private static final Map<String, Map<String, String>> values = new HashMap<>();
    private static int sort = 3;
    /** The player's rank when the guild log didn't open. With the same rank it isn't asked for again. */
    private static String refused;

    /** The board being read: -1 while the guild menu is, then LOG and DONE. */
    private int board = -1;
    private int steps, read, scroll;
    private ClickEvent.Custom next;
    private DialogConnectionAccess connection;
    /** What the guild log is being filtered by: null before its first page is in. */
    private String filter;
    private final Map<String, Long> given = new HashMap<>();
    private long sentAt;
    private boolean waiting;
    private String note = "";
    /** Boards the server doesn't have any more, and whether the list of boards is being looked through backwards. */
    private final List<String> missing = new ArrayList<>();
    private boolean back;

    GuildMembersScreen() {
        super(Component.literal("Guild members"));
        GuildMenu.read();
    }

    @Override
    protected void init() {
        for (int i = 0; i < HEADS.size(); i++) {
            int column = i;
            addRenderableWidget(Button.builder(Component.literal(HEADS.get(i)).withColor(sort == i ? 0xFFD36B : 0xFFFFFF), b -> {
                sort = column;
                rebuildWidgets();
            }).bounds(x(i), 36, x(i + 1) - x(i) - 2, 16).tooltip(i < HEADS.size() - 1 ? null : Tooltip.create(Component.literal("Gems put into the vault minus gems taken out, from the guild log"))).build());
        }
    }

    /** Where a column starts. In a narrow window they all get a little smaller. */
    private int x(int column) {
        int w = Math.min(width, WIDTH);
        return width / 2 - w / 2 + X[column] * w / WIDTH;
    }

    @Override
    public void tick() {
        long since = System.currentTimeMillis() - sentAt;
        if (board < 0) {
            if (GuildMenu.busy()) return;
            if (GuildMenu.last == null) {
                note = "The server showed no guild menu. Are you in a guild?";
                return;
            }
            board = 0;
            sent();
            minecraft.player.connection.sendCommand("leaderboard myguild");
        } else if (waiting) {
            if (since > ANSWER_MS) stop();
        } else if (next != null && since > PAUSE_MS) {
            ClickEvent.Custom click = next;
            next = null;
            sent();
            connection.sendCustomAction(click.id(), click.payload());
        } else if (board == LOG && since > PAUSE_MS) {
            steps = 0;
            if (rank().equals(refused)) {
                stop();
                return;
            }
            sent();
            minecraft.player.connection.sendCommand("guild logs");
        }
    }

    private void sent() {
        waiting = true;
        sentAt = System.currentTimeMillis();
    }

    private void stop() {
        next = null;
        waiting = false;
        if (board == LOG) {
            if (filter == null) refused = rank();
            note = filter == null ? "The guild log didn't open, so contributions are missing. Your rank may not be allowed to see it." : "The guild log stopped answering, so contributions may be missing or old.";
            board = DONE;
        } else {
            note = "The server's leaderboards stopped answering, so some numbers may be missing or old.";
            board = LOG;
        }
    }

    private static Optional<Choice> choice(Page p, String name) {
        return p.choices().stream().filter(c -> c.name().equals(name) && c.click() != null).findFirst();
    }

    private String rank() {
        return GuildMenu.last.members().stream().filter(m -> m.name().equals(minecraft.player.getScoreboardName())).map(Member::rank).findFirst().orElse("");
    }

    /**
     * A page of the server's guild log: all deposits first, then all withdrawals.
     * ponytail: read from the start every time, 50 entries a page. Remember the totals and the newest entry if guilds outgrow MAX_STEPS pages.
     */
    void log(Dialog d, DialogConnectionAccess from) {
        if (board != LOG || !waiting) return;
        waiting = false;
        connection = from;
        if (filter == null) {
            filter = "deposit";
            press(d, "Apply filter");
            return;
        }
        for (var body : d.common().body()) {
            if (!(body instanceof PlainMessage text)) continue;
            Matcher m = VAULT.matcher(text.contents().getString());
            while (m.find()) {
                long gems = Long.parseLong(m.group(3).replace(",", ""));
                if (m.group(1).equals("Deposits") == filter.equals("deposit")) given.merge(m.group(2), filter.equals("deposit") ? gems : -gems, Long::sum);
            }
        }
        if (++steps > MAX_STEPS) {
            stop();
        } else if (press(d, "Older")) {
            return;
        } else if (filter.equals("deposit")) {
            filter = "withdraw";
            press(d, "Apply filter");
        } else {
            Map<String, String> shown = new HashMap<>();
            GuildMenu.last.members().forEach(m -> shown.put(m.name(), String.format(Locale.ROOT, "%,d", given.getOrDefault(m.name(), 0L))));
            values.put(HEADS.getLast(), shown);
            board = DONE;
        }
    }

    /** Lines up a click on the log's button that starts with this. False if it isn't there, like Older on the last page. */
    private boolean press(Dialog d, String label) {
        next = !(d instanceof MultiActionDialog menu) ? null : menu.actions().stream().filter(b -> b.button().label().getString().startsWith(label)).findFirst()
                .flatMap(ActionButton::action).flatMap(a -> a.createAction(Map.of("filter", Action.ValueGetter.of(filter)))).map(c -> c instanceof ClickEvent.Custom x ? x : null).orElse(null);
        sentAt = System.currentTimeMillis();
        if (next == null && !label.equals("Older")) stop();
        return next != null;
    }

    /** One of the server's leaderboard pages: take its rows, then work out the next click. */
    @Override
    public void show(Page p) {
        waiting = false;
        connection = p.connection();
        if (board < 0 || board >= LOG) return;
        if (++steps > MAX_STEPS) {
            stop();
            return;
        }
        String wanted = BOARDS.get(board);
        if (p.rows() == null) {
            // Since 2026-12-20 the list has pages: look through them forwards, then back to the first. A board that isn't on any is skipped.
            // The board last shown has no button there, but Back leads to it.
            Optional<Choice> on = p.choices().stream().filter(c -> c.name().equals(wanted) && c.chosen()).findFirst().isPresent() ? choice(p, "Back") : choice(p, wanted);
            if (on.isEmpty()) {
                on = back ? choice(p, "Previous Page") : choice(p, "Next Page");
                if (on.isEmpty() && !back) {
                    back = true;
                    on = choice(p, "Previous Page");
                }
                if (on.isEmpty()) {
                    back = false;
                    missing.add(wanted);
                    if (++board == LOG) {
                        next = null;
                        return;
                    }
                    show(p);
                    return;
                }
            } else {
                back = false;
            }
            next = on.get().click();
        } else if (!p.board().equals(wanted)) {
            next = p.change();
        } else if (p.scope() != 2) {
            next = p.choices().get(2).click();
        } else {
            Map<String, String> known = values.computeIfAbsent(wanted, k -> new HashMap<>());
            p.rows().forEach(r -> known.put(r.name(), r.value()));
            read += p.rows().size();
            next = p.down();
            // A page too many would otherwise be possible if the server ever let its last page lead to itself.
            if (next == null || read > 2 * GuildMenu.last.members().size() + 4) {
                read = 0;
                if (++board == LOG) {
                    next = null;
                    return;
                }
                next = p.change();
            }
        }
        if (next == null) stop();
    }

    private static String value(Member m, int column) {
        return switch (column) {
            case 0 -> m.name();
            case 1 -> m.rank();
            case 2 -> m.joined() == null ? "" : m.joined();
            default -> values.getOrDefault(column - 3 < LOG ? BOARDS.get(column - 3) : HEADS.get(column), Map.of()).getOrDefault(m.name(), "-");
        };
    }

    private static BigDecimal number(Member m) {
        BigDecimal n = LeaderboardScreen.number(value(m, sort));
        return n == null ? BigDecimal.ONE.negate() : n;
    }

    /** The menu lists members by rank already, and that order stays for the rank and joined columns and between equals. */
    private static List<Member> sorted(Guild guild) {
        if (sort == 1 || sort == 2) return guild.members();
        return guild.members().stream().sorted(sort == 0 ? Comparator.comparing((Member m) -> m.name().toLowerCase(Locale.ROOT))
                : Comparator.comparing(GuildMembersScreen::number).reversed().thenComparing(m -> !m.online())).toList();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        Guild guild = GuildMenu.last;
        if (guild == null) {
            g.centeredText(font, note.isEmpty() ? "Reading your guild..." : note, width / 2, TOP, 0xFFAAAAAA);
            return;
        }
        int left = x(0);
        g.centeredText(font, guild.name(), width / 2, 8, 0xFFFFFFFF);
        g.centeredText(font, guild.members().stream().filter(Member::online).count() + " of " + guild.members().size() + " online   Vault: " + String.format(Locale.ROOT, "%,d", guild.vault()) + " gems", width / 2, 21, 0xFF9BF5A6);
        List<Member> members = sorted(guild);
        int hovered = at(minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()), minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()));
        for (int i = scroll; i < Math.min(members.size(), scroll + lines()); i++) {
            Member m = members.get(i);
            int y = TOP + (i - scroll) * LINE;
            if (i == hovered) g.fill(left, y - 2, x(HEADS.size()), y + LINE - 2, 0x40FFFFFF);
            g.fill(left + 4, y + 1, left + 9, y + 6, m.online() ? 0xFF55DD55 : 0xFF666666);
            for (int c = 0; c < HEADS.size(); c++) {
                String text = value(m, c);
                int color = c == 0 ? m.name().equals(minecraft.player.getScoreboardName()) ? 0xFFFFD36B : m.online() ? 0xFFFFFFFF : 0xFF999999 : c < 3 ? 0xFFAAAAAA : 0xFF9BF5A6;
                g.text(font, text, c == 0 ? left + 14 : c < 3 ? x(c) + 4 : x(c + 1) - 6 - font.width(text), y, color, true);
            }
        }
        String doing = board < 0 ? "Reading the guild menu..." : board < DONE ? "Reading " + HEADS.get(board + 3) + "..." : "Click a name to message them.";
        String told = note.isEmpty() && !missing.isEmpty() && board == DONE ? String.join(" and ", missing) + " isn't on the server's leaderboards any more." : note;
        g.centeredText(font, told.isEmpty() ? doing : told, width / 2, height - 12, 0xFFAAAAAA);
    }

    private int lines() {
        return Math.max(1, (height - TOP - 16) / LINE);
    }

    /** The row under the mouse, or -1. */
    private int at(double x, double y) {
        int line = (int) Math.floor((y - TOP + 2) / LINE), i = scroll + line;
        return GuildMenu.last == null || Math.abs(x - width / 2.0) > WIDTH / 2.0 || line < 0 || line >= lines() || i >= GuildMenu.last.members().size() ? -1 : i;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int i = at(event.x(), event.y());
        if (i < 0) return super.mouseClicked(event, doubleClick);
        minecraft.gui.setScreen(new ChatScreen("/msg " + sorted(GuildMenu.last).get(i).name() + " ", false));
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        int size = GuildMenu.last == null ? 0 : GuildMenu.last.members().size();
        scroll = Math.clamp(scroll - (int) Math.signum(dy) * 2, 0, Math.max(0, size - lines()));
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
