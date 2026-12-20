package mbutils.modules;

import java.math.BigDecimal;
import java.util.List;
import java.util.TreeMap;
import mbutils.modules.Leaderboard.Choice;
import mbutils.modules.Leaderboard.Page;
import mbutils.modules.Leaderboard.Row;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

/** The rows read so far in as many columns as fit, or the list of boards to choose from. Reads on while there's room or the player scrolls. */
final class LeaderboardScreen extends Screen implements Leaderboard.Reader {
    private static final int LINE = 12, TOP = 50, ANSWER_MS = 5_000, PAUSE_MS = 150;
    private static final int[] MEDALS = {0xFFFFD700, 0xFFC0C0C0, 0xFFCD7F32};

    private Page page;
    private final TreeMap<Integer, Row> rows = new TreeMap<>();
    private int scroll;
    /** Whether an answer is due, and whether it's the next page of this board. One thing is asked for at a time. */
    private boolean waiting, more;
    private ClickEvent.Custom next;
    private long sentAt;
    private String note = "";

    LeaderboardScreen(Page first) {
        super(Component.literal("Leaderboard"));
        show(first);
    }

    /** An answer from the server. */
    @Override
    public void show(Page p) {
        int had = rows.size();
        boolean goesOn = more && p.sameBoard(page);
        if (!goesOn) {
            rows.clear();
            scroll = 0;
        }
        if (p.rows() != null) p.rows().forEach(r -> rows.put(r.place(), r));
        // Without new rows this is the end, whatever its buttons say.
        page = goesOn && rows.size() == had ? new Page(p.board(), p.scope(), p.weekly(), p.rows(), p.choices(), p.change(), p.period(), null, p.connection()) : p;
        waiting = more = false;
        note = "";
        if (width > 0 && !goesOn) rebuildWidgets(); // Not before it's on screen.
    }

    private void ask(ClickEvent.Custom click) {
        if (waiting) {
            next = click; // After the answer that's due.
            return;
        }
        waiting = true;
        sentAt = System.currentTimeMillis();
        page.connection().sendCustomAction(click.id(), click.payload());
    }

    @Override
    public void tick() {
        long since = System.currentTimeMillis() - sentAt;
        if (waiting) {
            if (since < ANSWER_MS) return;
            waiting = more = false;
            next = null;
            note = "The server didn't answer. Close this and open it again.";
            page = new Page(page.board(), page.scope(), page.weekly(), page.rows(), page.choices(), page.change(), page.period(), null, page.connection());
        } else if (next != null) {
            ClickEvent.Custom click = next;
            next = null;
            ask(click);
        } else if (page.down() != null && since > PAUSE_MS && rows.size() < scroll + (columns() + 1) * lines()) {
            ask(page.down());
            more = true;
        }
    }

    private int columns() {
        return Math.max(1, (width - 12) / 200);
    }

    private int lines() {
        return Math.max(1, (height - TOP - 18) / LINE);
    }

    @Override
    protected void init() {
        if (page.rows() == null) {
            int fit = Math.max(1, (height - 44) / 20), across = (page.choices().size() + fit - 1) / fit, w = Math.min(150, (width - 8) / Math.max(1, across));
            for (int i = 0; i < page.choices().size(); i++)
                choice(page.choices().get(i), width / 2 - across * w / 2 + i / fit * w, 24 + i % fit * 20, w - 2, 18);
            return;
        }
        int x = width / 2 - 197;
        for (Choice c : page.choices()) {
            choice(c, x, 22, 70, 20);
            x += 72;
        }
        x += 6;
        choice(new Choice(page.weekly() ? "This week" : "All time", false, page.period()), x, 22, 70, 20);
        choice(new Choice("Other boards", false, page.change()), x + 72, 22, 100, 20);
    }

    private void choice(Choice c, int x, int y, int w, int h) {
        Component label = Component.literal(c.name()).withColor(c.chosen() ? 0xFFD36B : 0xFFFFFF);
        addRenderableWidget(Button.builder(label, b -> ask(c.click())).bounds(x, y, w, h).build()).active = c.click() != null;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        if (page.rows() == null) {
            g.centeredText(font, "Choose a leaderboard", width / 2, 8, 0xFFFFFFFF);
            return;
        }
        g.centeredText(font, page.board(), width / 2, 8, 0xFFFFFFFF);
        if (rows.isEmpty()) g.centeredText(font, "Nobody is on this board yet.", width / 2, TOP + LINE, 0xFFAAAAAA);
        List<Row> all = List.copyOf(rows.values());
        int hovered = at(minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()), minecraft.mouseHandler.getScaledYPos(minecraft.getWindow())), columns = columns(), lines = lines(), w = (width - 12) / columns;
        for (int i = scroll; i < Math.min(all.size(), scroll + columns * lines); i++) {
            Row r = all.get(i);
            int x = 6 + (i - scroll) / lines * w, y = TOP + (i - scroll) % lines * LINE;
            if (i == hovered) g.fill(x, y - 2, x + w - 6, y + LINE - 2, 0x40FFFFFF);
            g.text(font, "" + r.place(), x + 2, y, r.place() <= 3 ? MEDALS[r.place() - 1] : 0xFFAAAAAA, true);
            g.text(font, font.plainSubstrByWidth(r.name(), w - 46 - font.width(r.value())), x + 30, y, own(r) ? 0xFFFFD36B : 0xFFFFFFFF, true);
            g.text(font, r.value(), x + w - 8 - font.width(r.value()), y, 0xFF9BF5A6, true);
        }
        g.centeredText(font, !note.isEmpty() ? note : hovered >= 0 ? compare(all, hovered) : summary(all), width / 2, height - 12, 0xFFAAAAAA);
    }

    private boolean own(Row r) {
        return page.scope() == 1 ? r.name().replaceFirst(" \\(Lv \\d+\\)$", "").equals(Discord.guild()) : r.name().equals(minecraft.player.getScoreboardName());
    }

    private String summary(List<Row> all) {
        String read = all.size() + " read" + (page.down() != null ? ", scroll for more" : "");
        BigDecimal sum = BigDecimal.ZERO;
        for (Row r : all) {
            BigDecimal n = number(r);
            if (n == null) return read;
            sum = sum.add(n);
        }
        return page.scope() == 2 && page.down() == null ? "Your guild together: " + commas(sum) : read;
    }

    /** How far this row is from its neighbors. */
    private static String compare(List<Row> all, int i) {
        Row r = all.get(i);
        String s = r.place() + ". " + r.name() + ": " + r.value();
        BigDecimal n = number(r), above = i > 0 ? number(all.get(i - 1)) : null, below = i + 1 < all.size() ? number(all.get(i + 1)) : null;
        if (n != null && above != null) s += ", " + commas(above.subtract(n)) + " behind " + all.get(i - 1).name();
        if (n != null && below != null) s += ", " + commas(n.subtract(below)) + " ahead of " + all.get(i + 1).name();
        return s;
    }

    private static BigDecimal number(Row r) {
        return number(r.value());
    }

    static BigDecimal number(String value) {
        try {
            return new BigDecimal(value.replace(",", ""));
        } catch (NumberFormatException e) {
            return null; // A time, or shortened.
        }
    }

    private static String commas(BigDecimal n) {
        return String.format(java.util.Locale.ROOT, "%,d", n.longValue());
    }

    /** The row under the mouse, or -1. */
    private int at(double x, double y) {
        int column = (int) ((x - 6) / ((width - 12) / columns())), line = (int) ((y - TOP + 2) / LINE), i = scroll + column * lines() + line;
        return page.rows() == null || x < 6 || y < TOP - 2 || column >= columns() || line >= lines() || i >= rows.size() ? -1 : i;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int i = at(event.x(), event.y());
        if (i < 0) return super.mouseClicked(event, doubleClick);
        Row r = List.copyOf(rows.values()).get(i);
        if (r.open() != null) ask(r.open()); // The server opens the profile or guild.
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        scroll = Math.clamp(scroll - (int) Math.signum(dy) * 4, 0, Math.max(0, rows.size() - columns() * lines()));
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
