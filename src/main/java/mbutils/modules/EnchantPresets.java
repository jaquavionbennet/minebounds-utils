package mbutils.modules;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.DialogConnectionAccess;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * Any number of named sets of pickaxe enchants, left of the server's enchant menu. Putting one on takes the steps a
 * player would: /enchants, then each enchant that has to go and Unequip, then each that's missing and Equip, each once
 * the server has answered the last. If the menu isn't open, its pages are read without being shown. One preset can be
 * chosen for Turbo: it's put on when Turbo starts, and what was on before comes back when it ends.
 */
public final class EnchantPresets extends Module {
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("mbutils-presets.json");
    private static final long ANSWER_MS = 3_000;
    /** More than any swap takes: 8 slots, 2 steps to empty and 2 to fill each. */
    private static final int MAX_STEPS = 40, MAX_FAILURES = 3;
    private static final int BUTTON = 20, ROW = BUTTON + 2, MAX_ROWS = 10, MAX_NAME = 24;

    static final class Preset {
        String name;
        Set<String> enchants = new TreeSet<>();
        /** Put on when Turbo starts. */
        boolean turbo;
        /** The one the Turbo button shows, also while that is off. */
        boolean chosen;

        Preset() {}

        Preset(String name, Set<String> enchants) {
            this.name = name;
            this.enchants.addAll(enchants);
        }
    }

    /** An enchant in the menu. Only an owned one may ever be clicked: a click on any other buys it. */
    private record Entry(boolean equipped, boolean owned, boolean tooHeavy, boolean selected, ClickEvent click) {}

    private record Page(Map<String, Entry> enchants, ClickEvent equip, ClickEvent unequip, DialogConnectionAccess server) {
        Set<String> equipped() {
            Set<String> on = new TreeSet<>();
            enchants.forEach((name, e) -> { if (e.equipped) on.add(name); });
            return on;
        }
    }

    private List<Preset> presets = new ArrayList<>();

    /** The set being put on, or null. */
    private Preset want;
    /** What to put back on when Turbo ends, or null. */
    private Preset before;
    private Page page;
    private boolean waiting, fresh;
    private long sentAt;
    private int steps, failures;
    private final List<String> left = new ArrayList<>();

    private boolean turbo;

    private Preset renaming, deleting;
    private EditBox box;
    private long deleteUntil;
    private int scroll;

    public EnchantPresets() {
        super("Enchant presets", "Save as many sets of enchants as you like, on the left of the enchant menu. The key puts on the next one. One of them can be put on by itself while Turbo lasts.", true);
        enabled = true; // Nothing happens by itself until a preset is chosen for Turbo.
        key = InputConstants.getKey("key.keyboard.right");
        try {
            if (Files.exists(FILE)) presets = new Gson().fromJson(Files.readString(FILE), new TypeToken<ArrayList<Preset>>() {}.getType());
        } catch (IOException | RuntimeException e) {
            MbUtils.LOG.error("Could not read {}", FILE, e);
        }
        if (presets == null) presets = new ArrayList<>();
        presets.removeIf(p -> p == null || p.name == null || p.enchants == null);
        MbUtils.listen(ScreenEvent.Opening.class, e -> {
            if (Modules.get(name) != this || !Modules.allowedHere()) return;
            Page p = read(e.getNewScreen());
            if (p == null) return;
            boolean ours = waiting && !fresh && System.currentTimeMillis() - sentAt < ANSWER_MS;
            page = p;
            fresh = true;
            if (ours && read(e.getCurrentScreen()) == null) e.setCanceled(true);
        });
        // Events come before the menu's own widgets, which may lie over ours.
        MbUtils.listen(ScreenEvent.Render.Post.class, e -> {
            if (shows(e.getScreen())) draw(e.getGuiGraphics(), e.getScreen());
        });
        MbUtils.listen(ScreenEvent.MouseButtonPressed.Pre.class, e -> {
            if (shows(e.getScreen()) && click(e.getScreen(), e.getMouseX(), e.getMouseY(), e.getButton(), e.getMouseButtonEvent().hasShiftDown())) e.setCanceled(true);
        });
        MbUtils.listen(ScreenEvent.MouseScrolled.Pre.class, e -> {
            Screen s = e.getScreen();
            if (!shows(s) || e.getMouseX() >= left(s) + width(s)) return;
            int by = -(int) Math.signum(e.getScrollDeltaY());
            if (row(s, e.getMouseX(), e.getMouseY()) != rows(s) + 1) scroll += by;
            else if (by != 0 && !presets.isEmpty()) {
                Preset now = forTurbo();
                turbo(presets.get(Math.floorMod(presets.indexOf(now) + by, presets.size())), now.turbo);
            }
            e.setCanceled(true);
        });
        MbUtils.listen(ScreenEvent.KeyPressed.Pre.class, e -> {
            if (!shows(e.getScreen()) || renaming == null) return;
            if (e.getKeyEvent().isConfirmation()) rename();
            else if (e.getKeyEvent().isEscape()) renaming = null;
            else box.keyPressed(e.getKeyEvent());
            e.setCanceled(true);
        });
        MbUtils.listen(ScreenEvent.CharacterTyped.Pre.class, e -> {
            if (!shows(e.getScreen()) || renaming == null) return;
            box.charTyped(e.getCharacterEvent());
            e.setCanceled(true);
        });
    }

    private boolean shows(Screen s) {
        return Modules.get(name) == this && enabled && Modules.allowedHere() && read(s) != null;
    }

    @Override
    public void onPress() {
        cycle(1);
    }

    void cycle(int by) {
        if (presets.isEmpty()) {
            Modules.say("You have no enchant presets yet. Open /enchants and save one on the left.");
            return;
        }
        int at = want != null ? presets.indexOf(want) : active(loadout());
        choose(presets.get(at < 0 ? by > 0 ? 0 : presets.size() - 1 : Math.floorMod(at + by, presets.size())));
    }

    /** The player wants this one, also once Turbo has ended. */
    private void choose(Preset p) {
        before = null;
        put(p);
    }

    private void put(Preset p) {
        // In the middle of another swap the next step just goes toward the new set.
        if (want == null) {
            page = read(mc.gui.screen());
            waiting = false;
        }
        want = p;
        steps = failures = 0;
        left.clear();
        show("→ " + p.name);
    }

    /** Enchants are being swapped, or Turbo's are on. */
    boolean busy() {
        return enabled && (want != null || before != null);
    }

    private void show(String text) {
        mc.gui.hud.setOverlayMessage(Component.literal(text), false);
    }

    @Override
    public void onTick() {
        watchTurbo();
        if (want == null) return;
        if (waiting) {
            if (!fresh) {
                if (System.currentTimeMillis() - sentAt < ANSWER_MS) return;
                if (++failures >= MAX_FAILURES) {
                    stop("the enchant menu didn't answer, so " + want.name + " isn't fully on.");
                    return;
                }
                page = null; // Read the menu again: the step may have worked after all.
            }
            waiting = false;
        }
        if (mc.gui.screen() instanceof AbstractContainerScreen<?> || Modules.get("Auto-upgrade") instanceof AutoUpgrade a && a.enabled && a.busy()) return;
        step();
    }

    private void step() {
        if (++steps > MAX_STEPS) {
            stop("the enchant menu didn't do what I expected, so " + want.name + " isn't fully on.");
            return;
        }
        if (page == null) {
            open();
            return;
        }
        for (var e : page.enchants.entrySet()) {
            if (!e.getValue().equipped || want.enchants.contains(e.getKey())) continue;
            click(e.getValue().selected ? page.unequip : e.getValue().click);
            return;
        }
        for (String name : want.enchants) {
            Entry e = page.enchants.get(name);
            if (e != null && e.equipped || left.contains(name)) continue;
            if (page.enchants.values().stream().allMatch(Entry::equipped)) { // An enchant's own page, without the list.
                open();
                return;
            }
            if (e == null || !e.owned || e.tooHeavy || e.selected && page.equip == null) {
                left.add(name);
                continue;
            }
            click(e.selected ? page.equip : e.click);
            return;
        }
        if (left.isEmpty()) show(want.name + " is on");
        else Modules.say(name + ": " + want.name + " is on without " + String.join(", ", left) + ". You don't have it, it's too heavy, or the menu's filter hides it.");
        want = null;
    }

    private void open() {
        sent();
        mc.player.connection.sendCommand("enchants");
    }

    private void click(ClickEvent event) {
        if (!(event instanceof ClickEvent.Custom c)) {
            stop("the enchant menu has changed, so I stopped.");
            return;
        }
        sent();
        page.server.sendCustomAction(c.id(), c.payload());
    }

    private void sent() {
        waiting = true;
        fresh = false;
        sentAt = System.currentTimeMillis();
    }

    private void stop(String why) {
        want = null;
        waiting = false;
        Modules.say(name + ": " + why);
    }

    /** Turbo starts by itself when its bar is full. For as long as it lasts, the server sets the player's mining speed to 1,001. */
    private void watchTurbo() {
        boolean was = turbo;
        turbo = mc.player.getAttributeValue(Attributes.BLOCK_BREAK_SPEED) > 100;
        if (turbo == was) return;
        if (turbo) {
            Preset p = presets.stream().filter(x -> x.turbo).findFirst().orElse(null);
            Set<String> on = loadout();
            if (p == null || on.isEmpty() || on.equals(p.enchants) && want == null) return;
            int known = active(on);
            before = want != null ? want : known >= 0 ? presets.get(known) : new Preset("your enchants", on);
            put(p);
        } else if (before != null) {
            Preset p = before;
            before = null;
            put(p);
        }
    }

    /** What's equipped, as the pickaxe in the player's hand or inventory says. */
    private static Set<String> loadout() {
        Set<String> held = BuildStats.enchants(mc.player.getMainHandItem()).keySet();
        for (int i = 0; held.isEmpty() && i < mc.player.getInventory().getContainerSize(); i++) held = BuildStats.enchants(mc.player.getInventory().getItem(i)).keySet();
        return held;
    }

    private int active(Set<String> on) {
        for (int i = 0; i < presets.size(); i++) if (presets.get(i).enchants.equals(on)) return i;
        return -1;
    }

    private void save() {
        try {
            Files.writeString(FILE, new Gson().toJson(presets));
        } catch (IOException e) {
            MbUtils.LOG.error("Could not save {}", FILE, e);
            Modules.say(name + ": couldn't save your presets, so this change will be gone after a restart.");
        }
    }

    private Screen readScreen;
    private Page readPage;

    /** The enchant menu on this screen, or null if it is anything else. */
    private Page read(Screen screen) {
        if (screen == readScreen) return readPage;
        Page found = null;
        if (screen instanceof DialogScreen<?> s)
            for (var body : ((Dialog) AutoUpgrade.get(DialogScreen.class, s, "dialog")).common().body())
                if (found == null && body instanceof ItemBody item && item.description().isPresent())
                    found = parse(item.description().get().contents(), (DialogConnectionAccess) AutoUpgrade.get(DialogScreen.class, s, "connectionAccess"));
        readScreen = screen;
        return readPage = found;
    }

    private static Page parse(Component menu, DialogConnectionAccess server) {
        Map<String, Entry> enchants = new LinkedHashMap<>();
        StringBuilder text = new StringBuilder();
        ClickEvent[] buttons = new ClickEvent[2];
        menu.visit((style, part) -> {
            String word = AutoUpgrade.visible(part).strip();
            text.append(word);
            if (word.equals("ᴇǫᴜɪᴘ")) buttons[0] = style.getClickEvent();
            if (word.equals("ᴜɴᴇǫᴜɪᴘ")) buttons[1] = style.getClickEvent();
            if (style.getClickEvent() == null || !(style.getHoverEvent() instanceof HoverEvent.ShowItem(var template))) return Optional.empty();
            ItemStack tip = template.create();
            var lore = tip.get(DataComponents.LORE);
            if (lore == null || lore.lines().isEmpty()) return Optional.empty();
            String lines = AutoUpgrade.visible(String.join("\n", lore.lines().stream().map(Component::getString).toList()));
            String name = BuildStats.normal(AutoUpgrade.visible(tip.getHoverName().getString()).replaceFirst("^ᴛɪᴇʀ \\S+ ", ""));
            // Each icon is several text parts, so it turns up more than once. Equipped enchants sit above the weight line, the rest below it.
            enchants.putIfAbsent(name, new Entry(text.indexOf("WEIGHT") < 0, lines.contains("ᴄᴜʀʀᴇɴᴛ ʟᴇᴠᴇʟ") && !lines.contains("ʙᴜʏ") && !lines.contains("ʟᴏᴄᴋᴇᴅ"),
                    lines.contains("ᴏᴠᴇʀ ᴛʜᴇ ᴡᴇɪɢʜᴛ"), lines.contains("ᴅᴇꜱᴇʟᴇᴄᴛ"), style.getClickEvent()));
            return Optional.empty();
        }, Optional.empty(), Style.EMPTY);
        return text.indexOf("WEIGHT") >= 0 && text.indexOf("ᴘʀᴇꜱᴇᴛ") >= 0 ? new Page(enchants, buttons[0], buttons[1], server) : null;
    }

    // The list. The server's menu is about 370 wide, in the middle.

    private static int width(Screen s) {
        return Math.clamp(s.width / 2 - 216, 80, 150);
    }

    private static int left(Screen s) {
        return Math.max(4, s.width / 2 - 208 - width(s));
    }

    private static int top(Screen s) {
        return Math.max(24, s.height / 2 - 150);
    }

    /** How many presets are shown. Under them come the buttons to save one and for Turbo. */
    private int rows(Screen s) {
        return Math.min(presets.size(), Math.clamp((s.height - 60 - top(s)) / ROW - 2, 1, MAX_ROWS));
    }

    /** The row at this point, or -1. */
    private int row(Screen s, double mx, double my) {
        int y = (int) my - top(s), row = Math.floorDiv(y, ROW);
        return mx >= left(s) && mx < left(s) + width(s) && y >= 0 && y % ROW < BUTTON && row < rows(s) + 2 ? row : -1;
    }

    private void clampScroll(Screen s) {
        scroll = Math.clamp(scroll, 0, presets.size() - rows(s));
    }

    /** The preset on the Turbo button, or null if there are none. */
    private Preset forTurbo() {
        return presets.stream().filter(p -> p.chosen || p.turbo).findFirst().orElse(presets.isEmpty() ? null : presets.getFirst());
    }

    private void turbo(Preset chosen, boolean on) {
        for (Preset p : presets) {
            p.chosen = p == chosen;
            p.turbo = p.chosen && on;
        }
        save();
    }

    private static void button(GuiGraphicsExtractor g, int x, int y, int width, String text, int color) {
        Button.builder(Component.literal(text).withColor(color), b -> {}).bounds(x, y, width, BUTTON).build().extractRenderState(g);
    }

    private void draw(GuiGraphicsExtractor g, Screen s) {
        int x = left(s), y = top(s), w = width(s), mx = (int) mc.mouseHandler.getScaledXPos(mc.getWindow()), my = (int) mc.mouseHandler.getScaledYPos(mc.getWindow());
        clampScroll(s);
        int rows = rows(s), over = row(s, mx, my), active = active(read(s).equipped());
        String title = "Custom Presets", range = scroll + 1 + "-" + (scroll + rows) + " of " + presets.size();
        g.text(mc.font, title, x + 2, y - 11, 0xFFFFAA00);
        if (presets.size() > rows && mc.font.width(title + range) + 8 < w) g.text(mc.font, range, x + w - 2 - mc.font.width(range), y - 11, 0xFFAAAAAA);
        String tip = null;
        for (int i = 0; i < rows; i++, y += ROW) {
            Preset p = presets.get(i + scroll);
            boolean sure = p == deleting && System.currentTimeMillis() < deleteUntil;
            if (p == renaming) {
                box.setX(x);
                box.setY(y);
                box.extractRenderState(g);
            } else button(g, x, y, w - BUTTON, p.name, p == want ? 0xFFFF55 : i + scroll == active ? 0x55FF55 : 0xFFFFFF);
            button(g, x + w - BUTTON, y, BUTTON, sure ? "?" : "x", 0xFF5555);
            if (i != over) continue;
            if (mx >= x + w - BUTTON) tip = sure ? "Click again to delete " + p.name : "Delete";
            else if (p != renaming) tip = String.join(", ", p.enchants) + "\n\nClick: put on\nRight-click: rename\nShift-click: replace with what you have on now";
        }
        button(g, x, y, w, "+ Save as new preset", 0xFFFFFF);
        if (over == rows) tip = "Saves the enchants you have on now";
        Preset t = forTurbo();
        button(g, x, y + ROW, w, t == null ? "Turbo swap: OFF" : "Turbo swap: " + (t.turbo ? "ON" : "OFF") + " (" + t.name + ")", t != null && t.turbo ? 0x55FF55 : 0xFFFFFF);
        if (over == rows + 1) tip = t == null ? "Save a preset first" : "Puts on " + t.name + " when Turbo starts. What you had on comes back when it ends.\n\nClick: turn on or off\nScroll: choose another preset";
        if (tip != null) g.setTooltipForNextFrame(mc.font.split(Component.literal(tip), 190), mx, my);
    }

    /** True if the click was on the list. */
    private boolean click(Screen s, double mx, double my, int button, boolean shift) {
        if (renaming != null) rename(); // Like Enter, wherever the click goes.
        clampScroll(s);
        int row = row(s, mx, my);
        if (row < 0) return false;
        boolean leftButton = button == InputConstants.MOUSE_BUTTON_LEFT;
        if (leftButton) AbstractWidget.playButtonClickSound(mc.getSoundManager());
        if (row == rows(s) + 1) {
            if (leftButton && !presets.isEmpty()) turbo(forTurbo(), !forTurbo().turbo);
            return true;
        }
        if (row == rows(s)) {
            Set<String> on = read(s).equipped();
            if (!leftButton || on.isEmpty()) return true;
            int n = presets.size() + 1;
            while (named("Preset " + n)) n++;
            presets.add(new Preset("Preset " + n, on));
            scroll = presets.size();
            save();
            return true;
        }
        Preset p = presets.get(row + scroll);
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            renaming = p;
            box = new EditBox(mc.font, width(s) - BUTTON, BUTTON, Component.literal("Name"));
            box.setMaxLength(MAX_NAME);
            box.setValue(p.name);
            box.setFocused(true);
            box.setHighlightPos(0); // Typing replaces the old name.
        } else if (!leftButton) return true;
        else if (mx >= left(s) + width(s) - BUTTON) {
            if (p == deleting && System.currentTimeMillis() < deleteUntil) {
                presets.remove(p);
                save();
            }
            deleting = p;
            deleteUntil = System.currentTimeMillis() + 3000;
        } else if (shift) {
            Set<String> on = read(s).equipped();
            if (want != null || on.isEmpty()) return true;
            p.enchants = new TreeSet<>(on);
            save();
            show(p.name + " replaced");
        } else choose(p);
        return true;
    }

    private boolean named(String n) {
        return presets.stream().anyMatch(p -> p.name.equals(n));
    }

    private void rename() {
        if (!box.getValue().isBlank()) renaming.name = box.getValue().strip();
        renaming = null;
        save();
    }
}
