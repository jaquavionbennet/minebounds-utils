package mbutils.modules;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import mbutils.modules.BuildStats.Run;
import mbutils.modules.BuildStats.Shared;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The player's own rates, who has the best build, what each enchant adds and where it all comes from, for XP, shards or gems. */
final class BuildStatsScreen extends Screen {
    private static final String[] NAMES = {"XP", "Shards", "Gems"};
    private static final int LINE = 11, TOP = 62;
    private static final int[] MEDALS = {0xFFFFD700, 0xFFC0C0C0, 0xFFCD7F32};
    private static int unit;
    private static boolean myLevel;

    BuildStatsScreen() {
        super(Component.literal("Build stats"));
    }

    @Override
    protected void init() {
        int x = width / 2 - 190;
        for (int i = 0; i < 3; i++) {
            int chosen = i;
            addRenderableWidget(Button.builder(Component.literal(NAMES[i]), b -> {
                unit = chosen;
                rebuildWidgets();
            }).bounds(x + i * 46, 20, 44, 20).build()).active = unit != i;
        }
        addRenderableWidget(Button.builder(Component.literal(myLevel ? "My level" : "All levels"), b -> {
            myLevel = !myLevel;
            rebuildWidgets();
        }).bounds(x + 142, 20, 64, 20).tooltip(Tooltip.create(Component.literal("Rank everyone, or only those with enchants about as high as yours."))).build());
        Button share = Button.builder(Component.literal("Share mine: " + (BuildStats.settings.share ? "ON" : "OFF")), b -> {
            BuildStats.share(!BuildStats.settings.share);
            rebuildWidgets();
        }).bounds(x + 208, 20, 88, 20).build();
        share.setTooltip(Tooltip.create(Component.literal("Puts your best results on the leaderboard. Sends your pickaxe, enchants, boosters, prestige, mine and what you gain while mining, under a random number. Turning it off deletes what you sent.")));
        share.active = !BuildStats.SERVER.isEmpty();
        addRenderableWidget(share);
        Button name = Button.builder(Component.literal("Name: " + (BuildStats.settings.showName ? "shown" : "hidden")), b -> {
            BuildStats.showName(!BuildStats.settings.showName);
            rebuildWidgets();
        }).bounds(x + 298, 20, 82, 20).build();
        name.setTooltip(Tooltip.create(Component.literal("Show your Minecraft name on the leaderboard, for everyone with the mod to see. While hidden, you're listed as \"Miner " + BuildStats.tag().substring(0, 4) + "\". Changes show within 10 minutes.")));
        name.active = BuildStats.settings.share && !BuildStats.SERVER.isEmpty();
        addRenderableWidget(name);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        g.centeredText(font, title, width / 2, 6, 0xFFFFFFFF);
        int left = width / 2 - 190, right = width / 2 + 62, bottom = height - 14;
        Run me = BuildStats.current;
        g.text(font, me.build == null ? "Mine with an enchanted pickaxe to see your own rates."
                : "You: " + amount(me.perMinute(unit)) + " " + NAMES[unit] + " a minute, over " + minutes(me.secs / 60) + " of mining at Mine " + me.build.mine(), left, 46, 0xFFFFD36B, true);

        Shared all = BuildStats.shared;
        if (all == null || all.players == 0) {
            String why = !BuildStats.status.isEmpty() ? BuildStats.status : all == null ? "Loading..." : "Nobody has shared results yet.";
            g.text(font, why, left, TOP, 0xFFAAAAAA, true);
        } else {
            board(g, all, me, left, right - 10, bottom);
            parts(g, all, right, bottom - 6 * LINE);
            sources(g, all.sources, "Where " + NAMES[unit] + " come" + (unit == 0 ? "s" : "") + " from", right, bottom - 6 * LINE + 4);
            fit(g, all.players + " players, " + minutes(all.minutes) + " of mining. Results count after 5 minutes at one mine. % is against others at the same mine and enchant level.", left, height - 12, 380);
        }
    }

    /** Everyone's best result, best first. */
    private static List<Shared.Entry> ranking(Shared all, int bracket) {
        Set<String> seen = new HashSet<>();
        return all.board.stream().filter(b -> bracket < 0 || b.lvl == bracket).sorted(Comparator.comparingDouble(b -> -b.rate[unit])).filter(b -> b.rate[unit] > 0 && seen.add(b.tag)).toList();
    }

    private void board(GuiGraphicsExtractor g, Shared all, Run me, int x, int end, int bottom) {
        List<Shared.Entry> best = ranking(all, myLevel && me.build != null ? me.build.bracket() : -1);
        g.text(font, "Most " + NAMES[unit] + " a minute", x, TOP, 0xFFFFFFFF, true);
        if (best.isEmpty()) g.text(font, "No results here yet.", x, TOP + LINE, 0xFFAAAAAA, true);
        String tag = BuildStats.tag();
        int y = TOP + LINE + 2, fit = Math.max(1, (bottom - y) / (2 * LINE + 2)), mine = -1;
        for (int i = 0; i < best.size(); i++) if (best.get(i).tag.equals(tag)) mine = i;
        for (int i = 0; i < Math.min(fit, best.size()); i++) {
            int place = i == fit - 1 && mine >= fit ? mine : i; // The player always sees their own place.
            Shared.Entry b = best.get(place);
            g.text(font, "#" + (place + 1), x, y, place < 3 ? MEDALS[place] : 0xFFFFFFFF, true);
            String rate = amount(b.rate[unit]);
            g.text(font, font.plainSubstrByWidth(b.name == null ? "Miner " + b.tag.substring(0, 4) : b.name, end - x - 30 - font.width(rate)), x + 24, y, place == mine ? 0xFFFFD36B : 0xFFFFFFFF, true);
            g.text(font, rate, end - font.width(rate), y, 0xFF9BF5A6, true);
            fit(g, "Mine " + b.mine + ", level " + b.lvl + "+: " + String.join(", ", b.parts).replace(" Pickaxe", "").replace("Booster: ", ""), x + 24, y + LINE - 1, end - x - 24);
            y += 2 * LINE + 2;
        }
    }

    private void parts(GuiGraphicsExtractor g, Shared all, int x, int bottom) {
        g.text(font, "With this, on average", x, TOP, 0xFFFFFFFF, true);
        int y = TOP + LINE + 2;
        for (Shared.Entry p : all.parts.stream().sorted(Comparator.comparingDouble(p -> -p.index[unit])).toList()) {
            if (y + LINE > bottom) return;
            g.text(font, percent(p.index[unit]), x, y, color(p.index[unit]), true);
            g.text(font, font.plainSubstrByWidth(p.name.replace("Booster: ", ""), 92), x + 36, y, 0xFFFFFFFF, true);
            y += LINE;
        }
    }

    private void sources(GuiGraphicsExtractor g, Map<String, Double> all, String title, int x, int y) {
        String prefix = BuildStats.UNITS.get(unit) + ":";
        Map<String, Double> ours = all.entrySet().stream().filter(e -> e.getKey().startsWith(prefix)).collect(Collectors.toMap(e -> e.getKey().substring(prefix.length()), Map.Entry::getValue));
        double sum = ours.values().stream().mapToDouble(n -> n).sum();
        if (sum <= 0) return;
        g.text(font, title, x, y, 0xFFFFFFFF, true);
        for (var e : ours.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed()).limit(4).toList()) {
            y += LINE;
            g.text(font, Math.round(e.getValue() * 100 / sum) + "%", x, y, 0xFFFFD36B, true);
            g.text(font, e.getKey(), x + 36, y, 0xFFFFFFFF, true);
        }
    }

    /** Grey text, smaller if it has to be. */
    private void fit(GuiGraphicsExtractor g, String text, int x, int y, int space) {
        float scale = Math.min(1, space / (float) font.width(text));
        g.pose().pushMatrix();
        g.pose().translate(x, y + 4 * (1 - scale));
        g.pose().scale(scale, scale);
        g.text(font, text, 0, 0, 0xFFAAAAAA, true);
        g.pose().popMatrix();
    }

    private static String percent(double index) {
        long p = Math.round(index * 100 - 100);
        return (p > 0 ? "+" : "") + p + "%";
    }

    private static int color(double index) {
        return index > 1.02 ? 0xFF9BF5A6 : index < 0.98 ? 0xFFFF8080 : 0xFFFFFFFF;
    }

    static String amount(double n) {
        if (n < 10_000) return String.format(java.util.Locale.ROOT, "%,d", Math.round(n));
        int power = (int) Math.min(4, Math.log10(n) / 3);
        return String.format(java.util.Locale.ROOT, "%.1f%c", n / Math.pow(1000, power), " KMBT".charAt(power));
    }

    private static String minutes(double n) {
        return n < 120 ? Math.round(n) + " min" : Math.round(n / 60) + " hours";
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
