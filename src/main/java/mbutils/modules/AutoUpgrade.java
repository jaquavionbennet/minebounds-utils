package mbutils.modules;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import mbutils.event.ScreenEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.DialogConnectionAccess;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.world.item.ItemStack;

/**
 * While switched on (U), keeps buying one level at a time of the equipped pickaxe enchant with the lowest level, or the
 * lowest price if the menu's order button says so, until all are maxed. If that level is too expensive it waits for more shards instead of buying a higher one. It takes the same steps as a player: /enchants, the enchant,
 * Modify, Upgrades, Upgrade, each once the server has answered the last. If the menu isn't open, its pages are read
 * without being shown.
 */
public final class AutoUpgrade extends Module {
    private static final long ANSWER_MS = 5_000;
    private static final int MAX_FAILURES = 3;
    private static final Pattern LEVEL = Pattern.compile("ᴄᴜʀʀᴇɴᴛ ʟᴇᴠᴇʟ: (\\d+)"), PRICE = Pattern.compile("ᴘʀɪᴄᴇ: ꑝ([\\d,]+)"),
            AMOUNT = Pattern.compile("([\\d,]+(?:\\.\\d+)?)([KMBT]?)");

    private enum Step { NONE, OPEN, OPTIONS, MODIFY, UPGRADES, BUY }

    private record Enchant(String name, int level, String price, ClickEvent options) {
        long cost() {
            return Long.parseLong(price.replace(",", ""));
        }
    }

    /** What a page of the menu shows: names by slot, the equipped enchants that aren't maxed, and buttons. The buttons are null when the page doesn't have them. */
    private record Page(List<String> slots, List<Enchant> equipped, String text, ClickEvent modify, ClickEvent upgrades, ClickEvent upgrade) {
        boolean isFor(Enchant e) {
            return upgrade != null && text.contains(e.name) && text.contains("ʟᴇᴠᴇʟ " + e.level + " → " + (e.level + 1)) && text.contains(e.price);
        }
    }

    /** Enchants not to upgrade. Kept by name, because equipping another enchant can move the rest to other slots. */
    private final Set<String> skipped = new TreeSet<>();
    /** Kept among the skipped names, so it is saved with them: buy the lowest price first instead of the lowest level. */
    private static final String BY_PRICE = "lowest price first";
    private static final Comparator<Enchant> LEVEL_FIRST = Comparator.comparingInt(Enchant::level).thenComparingLong(Enchant::cost),
            PRICE_FIRST = Comparator.comparingLong(Enchant::cost).thenComparingInt(Enchant::level);
    private final Path skippedFile = mc.gameDirectory.toPath().resolve("config/mbutils-no-upgrade.txt");

    private boolean on;
    private Button button;
    /** The last page the server sent, shown or not, and whether it came after our last step. */
    private Page page;
    private DialogConnectionAccess connection;
    private boolean fresh = true;
    /** The step the server still has to answer, or the last one it answered. */
    private Step step = Step.NONE;
    private boolean waiting;
    /** Steps in a row that got no useful answer. */
    private int failures;
    private Enchant target;
    private long sentAt, shardsBefore = -1;

    public AutoUpgrade() {
        super("Auto-upgrade", "Press the key to start or stop buying your lowest level or cheapest pickaxe enchant, over and over. Spends shards!", true);
        enabled = true; // Nothing is bought until the key or the menu button switches it on.
        key = InputConstants.getKey("key.keyboard.u");
        try {
            if (Files.exists(skippedFile)) skipped.addAll(Files.readAllLines(skippedFile));
        } catch (IOException e) {
            MbUtils.LOG.error("Can't read {}", skippedFile, e);
        }
        MbUtils.listen(ScreenEvent.Opening.class, e -> {
            if (Modules.get(name) != this || !Modules.allowedHere()) return;
            Page p = read(e.getNewScreen());
            if (p == null) return;
            boolean ours = !fresh && System.currentTimeMillis() - sentAt < ANSWER_MS;
            page = p;
            fresh = true;
            connection = (DialogConnectionAccess) get(DialogScreen.class, e.getNewScreen(), "connectionAccess");
            // Keep answers to our own steps off the screen, unless the player has this menu open.
            // ponytail: also hides the menu if the player opens it in that same moment; opening it again shows it.
            if (ours && read(e.getCurrentScreen()) == null) e.setCanceled(true);
        });
        MbUtils.listen(ScreenEvent.Init.Post.class, e -> {
            if (Modules.get(name) != this || !Modules.allowedHere() || read(e.getScreen()) == null) return;
            button = Button.builder(label(null), b -> {
                onPress();
            }).bounds(e.getScreen().width / 2 - 130, e.getScreen().height - 26, 260, 20).build();
            e.addListener(button);
            List<String> slots = read(e.getScreen()).slots;
            int left = e.getScreen().width / 2 - (slots.size() * 24 + 112) / 2;
            e.addListener(Button.builder(order(), b -> {
                if (!skipped.remove(BY_PRICE)) skipped.add(BY_PRICE);
                save();
                b.setMessage(order());
            }).bounds(left + slots.size() * 24 + 2, e.getScreen().height - 48, 110, 20)
                    .tooltip(Tooltip.create(Component.literal("What auto-upgrade buys next. Click to switch between the lowest level and the lowest price."))).build());
            for (int i = 0; i < slots.size(); i++) {
                String enchant = slots.get(i);
                int slot = i + 1;
                Button toggle = Button.builder(Component.empty(), b -> {
                    if (!skipped.remove(enchant)) skipped.add(enchant);
                    save();
                    showSlot(b, slot, enchant);
                }).bounds(left + i * 24, e.getScreen().height - 48, 22, 20).build();
                showSlot(toggle, slot, enchant);
                e.addListener(toggle);
            }
        });
    }

    private Component order() {
        return Component.literal(skipped.contains(BY_PRICE) ? "Lowest price first" : "Lowest level first");
    }

    private void showSlot(Button toggle, int slot, String enchant) {
        boolean off = skipped.contains(enchant);
        toggle.setMessage(Component.literal("" + slot).withStyle(off ? ChatFormatting.RED : ChatFormatting.GREEN, off ? ChatFormatting.STRIKETHROUGH : ChatFormatting.BOLD));
        toggle.setTooltip(Tooltip.create(Component.literal(enchant + (off ? ": not auto-upgraded" : ": auto-upgraded"))));
    }

    private void save() {
        try {
            Files.write(skippedFile, skipped);
        } catch (IOException e) {
            MbUtils.LOG.error("Can't save {}", skippedFile, e);
            Modules.say(name + ": couldn't save your choice, so it'll be gone after a restart.");
        }
    }

    @Override
    public void onPress() {
        on = !on;
        failures = 0;
        reset();
        if (read(mc.gui.screen()) == null) page = null; // Read the enchants afresh.
        if (button != null) button.setMessage(label(null));
        Modules.say(name + (on ? " on, " + order().getString().toLowerCase(Locale.ROOT) + "." : " off."));
    }

    @Override
    public void onTick() {
        if (!on) return;
        if (waiting) {
            if (!fresh || !answered()) {
                if (System.currentTimeMillis() - sentAt < ANSWER_MS) return;
                // Read the menu again before trying anything else: the step may have worked after all.
                if (!failed()) open();
                return;
            }
            waiting = false;
            if (step == Step.BUY) failures = 0;
            if (step == Step.OPTIONS && page.modify == null && failed()) return;
            if (step == Step.BUY) {
                Modules.say(name + ": " + target.name + " " + target.level + " → " + (target.level + 1) + " for " + target.price + " shards.");
                step = Step.UPGRADES; // This enchant's own page is still open.
            }
        }
        if (Modules.get("Enchant presets") instanceof EnchantPresets p && p.busy()) { // Other enchants are equipped for a moment. Don't spend shards on them.
            target = null;
            return;
        }
        long shards = balance(1);
        // The balance on screen can lag behind the purchase.
        if (shardsBefore >= 0 && shards >= shardsBefore && System.currentTimeMillis() - sentAt < 2000) return;
        shardsBefore = -1;

        boolean menuOpen = read(mc.gui.screen()) != null;
        if (page != null) {
            Enchant next = page.equipped.stream().filter(e -> !skipped.contains(e.name)).min(skipped.contains(BY_PRICE) ? PRICE_FIRST : LEVEL_FIRST).orElse(null);
            if (next == null) {
                stop(page.equipped.isEmpty() ? "everything you have equipped is maxed." : "every slot you left on is maxed.");
                return;
            }
            if (button != null) button.setMessage(label(shards < 0 ? "can't read your shards" : shards < next.cost() ? next.name + " needs " + next.price : "buying " + next.name));
            if (shards < next.cost()) {
                reset();
                return;
            }
            if (target == null || !target.name.equals(next.name)) step = step == Step.NONE ? Step.NONE : Step.OPEN;
            target = next;
        }
        if (step == Step.NONE && (!menuOpen || page == null)) { // No page with the menu open: it was opened before this version of the mod was loaded.
            if (!menuOpen && mc.gui.screen() != null) return; // The player is busy in another menu.
            open();
            return;
        }
        if (page.isFor(target)) click(Step.BUY, page.upgrade, shards);
        else if (step == Step.OPTIONS && page.modify != null) click(Step.MODIFY, page.modify, shards);
        else if (step == Step.MODIFY) click(Step.UPGRADES, page.upgrades, shards);
        else click(Step.OPTIONS, target.options, shards); // From another enchant's page this only goes back to the list, so it can take two.
    }

    /** A step of ours is still to be answered. */
    boolean busy() {
        return on && waiting;
    }

    /** Counts a step that didn't work and switches off after a few in a row. */
    private boolean failed() {
        if (++failures < MAX_FAILURES) return false;
        stop("the enchant menu didn't respond as expected " + MAX_FAILURES + " times in a row, so I stopped.");
        return true;
    }

    private boolean answered() {
        return switch (step) {
            case MODIFY -> page.upgrades != null;
            case UPGRADES -> page.isFor(target);
            case BUY -> page.equipped.stream().noneMatch(e -> e.name.equals(target.name) && e.level <= target.level);
            default -> true;
        };
    }

    private void open() {
        sent(Step.OPEN);
        mc.player.connection.sendCommand("enchants");
    }

    private void click(Step next, ClickEvent event, long shards) {
        if (!(event instanceof ClickEvent.Custom c)) {
            stop("the enchant menu has changed, so I stopped.");
            return;
        }
        sent(next);
        if (next == Step.BUY) shardsBefore = shards;
        connection.sendCustomAction(c.id(), c.payload());
    }

    private void sent(Step next) {
        step = next;
        waiting = true;
        fresh = false;
        sentAt = System.currentTimeMillis();
    }

    private void reset() {
        step = Step.NONE;
        waiting = false;
        target = null;
        shardsBefore = -1;
    }

    private void stop(String why) {
        on = false;
        reset();
        if (button != null) button.setMessage(label(null));
        Modules.say(name + ": " + why);
    }

    private Component label(String status) {
        return Component.literal("Auto-upgrade: " + (on ? "ON" : "OFF") + (status == null ? "" : " (" + status + ")"));
    }

    private Screen readScreen;
    private Page readPage;

    /** The enchant menu page on this screen, or null if it is anything else. */
    private Page read(Screen screen) {
        if (screen == readScreen) return readPage;
        Page found = null;
        if (screen instanceof DialogScreen<?> s) {
            for (var body : ((Dialog) get(DialogScreen.class, s, "dialog")).common().body()) {
                if (body instanceof ItemBody item && item.description().isPresent()) {
                    Page p = parse(item.description().get().contents());
                    if (p.text.contains("WEIGHT") && p.text.contains("ᴘʀᴇꜱᴇᴛ")) found = p;
                }
            }
        }
        readScreen = screen;
        return readPage = found;
    }

    private static Page parse(Component menu) {
        List<String> slots = new ArrayList<>();
        List<Enchant> equipped = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        ClickEvent[] buttons = new ClickEvent[3];
        menu.visit((style, part) -> {
            String word = visible(part).strip();
            text.append(visible(part));
            if (word.equals("ᴍᴏᴅɪꜰʏ")) buttons[0] = style.getClickEvent();
            if (word.equals("ᴜᴘɢʀᴀᴅᴇꜱ")) buttons[1] = style.getClickEvent();
            if (style.getClickEvent() == null || !(style.getHoverEvent() instanceof HoverEvent.ShowItem(var template))) return Optional.empty();
            ItemStack tip = template.create();
            var lore = tip.get(DataComponents.LORE);
            int nextLevel = text.indexOf("ɴᴇxᴛ ʟᴇᴠᴇʟ");
            if (lore == null || lore.lines().isEmpty()) {
                // The page's buttons have no tooltip: back, then Upgrade under "next level", then "Upgrade N levels".
                if (buttons[2] == null && nextLevel >= 0 && text.indexOf("ʟᴇᴠᴇʟꜱ", nextLevel) < 0) buttons[2] = style.getClickEvent();
            } else if (text.indexOf("WEIGHT") < 0) { // Equipped enchants sit above the weight line, the full list below it.
                String lines = visible(String.join("\n", lore.lines().stream().map(Component::getString).toList()));
                Matcher level = LEVEL.matcher(lines), price = PRICE.matcher(lines);
                String name = visible(tip.getHoverName().getString()).replaceFirst("^ᴛɪᴇʀ \\S+ ", "");
                // Each icon is several text parts, so it turns up more than once. A maxed enchant has no price.
                if (!level.find() || slots.contains(name)) return Optional.empty();
                slots.add(name);
                if (price.find())
                    equipped.add(new Enchant(name, Integer.parseInt(level.group(1)), price.group(1), style.getClickEvent()));
            }
            return Optional.empty();
        }, Optional.empty(), Style.EMPTY);
        return new Page(slots, equipped, text.toString(), buttons[0], buttons[1], buttons[2]);
    }

    private static final Pattern IMAGES = Pattern.compile("[\\uE000-\\uF8FF]");

    /** Without the private-use characters the server uses as images and spacing. */
    static String visible(String s) {
        return IMAGES.matcher(s).replaceAll("");
    }

    /** The HUD's gems, shards and money are text in a boss bar, in that order. -1 if they aren't there. */
    /** What the HUD shows: 0 is gems, 1 shards, 2 money. Less than 0 if it can't be read. */
    static long balance(int currency) {
        String shown = shown(currency);
        return shown == null ? -1 : atLeast(shown);
    }

    private static List<String> amounts;
    private static int hud = -1;

    /** The same as the HUD writes it, like 36.4K, or null. */
    static String shown(int currency) {
        if (hud != Hud.version()) {
            hud = Hud.version();
            amounts = amounts();
        }
        return amounts == null ? null : amounts.get(currency);
    }

    private static List<String> amounts() {
        for (Component bar : Hud.names()) {
            List<String> amounts = new ArrayList<>();
            bar.visit((style, part) -> {
                if (style.getFont().toString().contains("hud_text_plain_h6") && AMOUNT.matcher(part).matches()) amounts.add(part);
                return Optional.empty();
            }, Optional.empty(), Style.EMPTY);
            if (amounts.size() == 3) return amounts;
        }
        return null;
    }

    /** The lowest balance a rounded display like 3.52K can stand for: 3,515. */
    private static long atLeast(String shown) {
        Matcher m = AMOUNT.matcher(shown);
        if (!m.matches()) return -1;
        BigDecimal n = new BigDecimal(m.group(1).replace(",", ""));
        int power = 3 * " KMBT".indexOf(m.group(2).isEmpty() ? " " : m.group(2));
        if (power > 0) n = n.subtract(BigDecimal.valueOf(5, n.scale() + 1));
        return n.movePointRight(power).longValue();
    }

    static Object get(Class<?> owner, Object from, String field) {
        try {
            Field f = owner.getDeclaredField(field);
            f.setAccessible(true);
            return f.get(from);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
