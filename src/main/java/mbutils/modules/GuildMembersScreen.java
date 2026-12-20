package mbutils.modules;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import mbutils.modules.GuildMenu.Guild;
import mbutils.modules.GuildMenu.Member;
import mbutils.modules.Leaderboard.Choice;
import mbutils.modules.Leaderboard.Page;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

/** The guild menu and the server's "my guild" boards side by side. Asks for one thing at a time, and shows what it has meanwhile. */
final class GuildMembersScreen extends Screen implements Leaderboard.Reader {
    private static final int LINE = 12, TOP = 58, WIDTH = 400, PAUSE_MS = 150, ANSWER_MS = 5_000, MAX_STEPS = 80;
    private static final List<String> BOARDS = List.of("Guild Xp", "Gems", "Xp"), HEADS = List.of("Name", "Rank", "Joined", "Guild XP", "Gems", "XP");
    /** Where each column's button starts, and the end of the last. Texts go left in the first three and right in the numbers. */
    private static final int[] X = {0, 116, 174, 246, 304, 352, 400};
    /** By board, then by name. Kept, so that opening this again shows the last numbers while new ones come in. */
    private static final Map<String, Map<String, String>> values = new HashMap<>();
    private static int sort = 3;

    /** The board being read: -1 while the guild menu is, or past the last one. */
    private int board = -1;
    private int steps, read, scroll;
    private ClickEvent.Custom next;
    private Page page;
    private long sentAt;
    private boolean waiting;
    private String note = "";

    GuildMembersScreen() {
        super(Component.literal("Guild members"));
        GuildMenu.read();
    }

    @Override
    protected void init() {
        int left = width / 2 - WIDTH / 2;
        for (int i = 0; i < HEADS.size(); i++) {
            int column = i;
            addRenderableWidget(Button.builder(Component.literal(HEADS.get(i)).withColor(sort == i ? 0xFFD36B : 0xFFFFFF), b -> {
                sort = column;
                rebuildWidgets();
            }).bounds(left + X[i], 36, X[i + 1] - X[i] - 2, 16).build());
        }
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
            page.connection().sendCustomAction(click.id(), click.payload());
        }
    }

    private void sent() {
        waiting = true;
        sentAt = System.currentTimeMillis();
    }

    private void stop() {
        board = BOARDS.size();
        next = null;
        waiting = false;
        note = "The server's leaderboards stopped answering, so some numbers may be missing or old.";
    }

    /** One of the server's leaderboard pages: take its rows, then work out the next click. */
    @Override
    public void show(Page p) {
        waiting = false;
        page = p;
        if (board < 0 || board >= BOARDS.size()) return;
        if (++steps > MAX_STEPS) {
            stop();
            return;
        }
        String wanted = BOARDS.get(board);
        if (p.rows() == null) {
            next = p.choices().stream().filter(c -> c.name().equals(wanted)).findFirst().map(Choice::click).orElse(null);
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
                if (++board == BOARDS.size()) {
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
            default -> values.getOrDefault(BOARDS.get(column - 3), Map.of()).getOrDefault(m.name(), "-");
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
        int left = width / 2 - WIDTH / 2;
        g.centeredText(font, guild.name(), width / 2, 8, 0xFFFFFFFF);
        g.centeredText(font, guild.members().stream().filter(Member::online).count() + " of " + guild.members().size() + " online   Vault: " + String.format(Locale.ROOT, "%,d", guild.vault()) + " gems", width / 2, 21, 0xFF9BF5A6);
        List<Member> members = sorted(guild);
        int hovered = at(minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()), minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()));
        for (int i = scroll; i < Math.min(members.size(), scroll + lines()); i++) {
            Member m = members.get(i);
            int y = TOP + (i - scroll) * LINE;
            if (i == hovered) g.fill(left, y - 2, left + WIDTH, y + LINE - 2, 0x40FFFFFF);
            g.fill(left + 4, y + 1, left + 9, y + 6, m.online() ? 0xFF55DD55 : 0xFF666666);
            for (int c = 0; c < HEADS.size(); c++) {
                String text = value(m, c);
                int color = c == 0 ? m.name().equals(minecraft.player.getScoreboardName()) ? 0xFFFFD36B : m.online() ? 0xFFFFFFFF : 0xFF999999 : c < 3 ? 0xFFAAAAAA : 0xFF9BF5A6;
                g.text(font, text, left + (c == 0 ? 14 : c < 3 ? X[c] + 4 : X[c + 1] - 6 - font.width(text)), y, color, true);
            }
        }
        String doing = board < 0 ? "Reading the guild menu..." : board < BOARDS.size() ? "Reading " + HEADS.get(board + 3) + "..." : "Click a name to message them.";
        g.centeredText(font, note.isEmpty() ? doing : note, width / 2, height - 12, 0xFFAAAAAA);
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
