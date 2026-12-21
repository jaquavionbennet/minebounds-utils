package mbutils.modules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import mbutils.event.InputEvent;
import mbutils.event.PlayerInteractEvent;
import mbutils.event.RenderHudEvent;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * The backpack's contents beside the hotbar. The server only sends them while the backpack is open, so in between they
 * are counted: blocks the player breaks, plus what the HUD announces (Fortune adds, Speculator sells, "N Blocks" mines
 * an area, Refine sells the mine's cheapest block, Reforge adds one of the block it names, Scholar mines an area for no drops). Opening the backpack corrects any difference.
 */
public final class BackpackOverlay extends Module {
    private static final int PAGE_SLOTS = 45, CELL = 18, WIDE = 22, AREA = 7, SIZE = 2 * AREA + 1;
    private static final Pattern PAGE = Pattern.compile("ᴘᴀɢᴇ (\\d+)"), SOLD = Pattern.compile("^[^A-Za-z]*Sold ([\\d,]+) items? for"),
            POPUP = Pattern.compile("ꜰᴏʀᴛᴜɴᴇ \\| ([A-Za-z' ]+?) x(\\d+)|ꜱᴘᴇᴄᴜʟᴀᴛᴏʀ \\| ([A-Za-z' ]+?) [\\d.,KMB]+ \\(|([^|\uE000-\uF8FF\\x{F0000}-\\x{10FFFF}]+) \\| ([\\d,]+) Blocks?|ʀᴇꜰɪɴᴇ \\| ([A-Za-z' ]+?) x(\\d+)|ʀᴇꜰᴏʀɢᴇ \\| ([A-Za-z' ]+)");

    private static final class Entry {
        final ItemStack icon;
        int count;

        Entry(ItemStack icon) {
            this.icon = icon;
        }

        int slots() {
            return Math.ceilDiv(count, icon.getMaxStackSize());
        }
    }

    /** An enchant that mined several blocks at once, and how many of them haven't been found yet. */
    private static final class Area {
        final String enchant;
        final long since;
        int left;

        Area(String enchant, int left, long since) {
            this.enchant = enchant;
            this.left = left;
            this.since = since;
        }
    }

    private record Broken(BlockPos pos, BlockState was, long tick) {}

    /** In backpack order, then in the order first mined. */
    private final Map<Object, Entry> contents = new LinkedHashMap<>();
    /** Unlocked slots on each page seen. Empty until the backpack has been opened once. */
    private final Map<Integer, Integer> unlocked = new TreeMap<>();
    private final Map<Integer, Map<Object, Integer>> pages = new HashMap<>();

    private long tick, usedAt = -100;
    /** The backpack's title is an image, which the server changed on 2026-12-20. So it's learned again whenever the player opens the backpack item. */
    private String title = "\uE105\uE102ꦇ";
    private BlockPos aim;
    private BlockState aimWas;
    private long aimTick = -100;
    private final List<Broken> mine = new ArrayList<>(), others = new ArrayList<>();
    private BlockPos lastBreak;
    private Map<String, Integer> popups = Map.of();
    /** The running totals Refine shows, by item name. */
    private Map<String, Integer> refined = Map.of();
    private final List<Area> areas = new ArrayList<>();
    /**
     * The share of an area enchant's blocks that end up in the backpack, if not all. Scholar says it gives none, Blast gave
     * none in three measured blasts, and Arc about a third on 2026-12-20. Corrected by {@link #learn} whenever the backpack is opened.
     */
    private final Map<String, Double> share = new HashMap<>(Map.of("ʙʟᴀꜱᴛ", 0.0, "ꜱᴄʜᴏʟᴀʀ", 0.0, "ᴀʀᴄ", 0.3));
    /** The part of a block each area enchant is owed, so a share of 0.3 adds every third or fourth block. */
    private final Map<String, Double> owed = new HashMap<>();
    /** Blocks each area enchant mined since the backpack was last seen. */
    private final Map<String, Map<Item, Integer>> mined = new HashMap<>();
    /** Around the player a tick ago, and the one before that to use again. */
    private BlockState[] area, spare = new BlockState[SIZE * SIZE * SIZE];
    private BlockPos areaCentre;
    /** What has been read of it. */
    private int hud = -1;

    public BackpackOverlay() {
        super("Backpack overlay", "Shows what's in your backpack beside the hotbar. The barrier is the space left.", false);
        MbUtils.listen(PlayerInteractEvent.LeftClickBlock.class, e -> {
            if (Modules.get(name) != this || e.getEntity() != mc.player) return;
            BlockState s = mc.level.getBlockState(e.getPos());
            if (s.isAir()) return;
            countBreak(); // In turbo a block breaks at once, and the next click can come in the same tick.
            aim = e.getPos().immutable();
            aimWas = s;
            aimTick = tick;
        });
        MbUtils.listen(InputEvent.InteractionKeyMappingTriggered.class, e -> {
            var data = mc.player.getMainHandItem().get(DataComponents.CUSTOM_DATA);
            if (Modules.get(name) == this && mc.options.keyUse.isDown() && data != null && data.copyTag().contains("backpack-item")) usedAt = tick;
        });
        MbUtils.listen(RenderHudEvent.Post.class, e -> {
            if (Modules.get(name) == this && enabled && mc.player != null && Modules.allowedHere()) draw(e.getGuiGraphics());
        });
    }

    @Override
    public void onTick() {
        tick++;
        if (unlocked.isEmpty()) {
            readPopups(); // Those already on screen are part of what the first opening shows.
            contents.clear();
            areas.clear();
        }
        if (mc.gui.screen() instanceof AbstractContainerScreen<?> s) {
            if (tick - usedAt < 40) title = s.getTitle().getString();
            if (s.getTitle().getString().equals(title)) sync(s.getMenu());
        }
        if (unlocked.isEmpty()) return;
        countBreak();
        watchArea();
        // The server can refuse a break and put the block back. With lag it's also back for a moment before the break counts.
        mine.removeIf(b -> {
            if (tick - b.tick < 40) return false;
            if (mc.level.getBlockState(b.pos) == b.was) add(b.was.getBlock().asItem(), -1);
            return true;
        });
        readPopups();
        others.removeIf(b -> tick - b.tick > 20);
        areas.removeIf(a -> a.left <= 0 || tick - a.since >= 10);
        if (areas.isEmpty() || lastBreak == null) return;
        others.sort(Comparator.comparingDouble(b -> b.pos.distSqr(lastBreak)));
        for (Area a : areas) {
            for (; a.left > 0 && !others.isEmpty(); a.left--) {
                Item item = others.removeFirst().was.getBlock().asItem();
                mined.computeIfAbsent(a.enchant, k -> new HashMap<>()).merge(item, 1, Integer::sum);
                double due = owed.merge(a.enchant, share.getOrDefault(a.enchant, 1.0), Double::sum);
                if (due >= 1) {
                    owed.put(a.enchant, due - 1);
                    add(item, 1);
                }
            }
        }
    }

    @Override
    public void onChat(String text) {
        Matcher m = SOLD.matcher(text);
        // Selling everything leaves only things that can't be sold, which aren't plain items.
        // ponytail: a sale of just a few items isn't tracked until the backpack is opened.
        if (m.find() && Integer.parseInt(m.group(1).replace(",", "")) >= total() * 0.8) {
            contents.keySet().removeIf(k -> k instanceof Item);
            mined.clear();
        }
    }

    /** Counts the block the player was just hitting if it's gone. */
    private void countBreak() {
        if (aim == null || unlocked.isEmpty() || !mc.level.getBlockState(aim).isAir()) return;
        if (tick - aimTick <= 3 && mine.stream().noneMatch(b -> b.pos.equals(aim))) {
            mine.add(new Broken(aim, aimWas, tick));
            lastBreak = aim;
            add(aimWas.getBlock().asItem(), 1);
        }
        aim = null;
    }

    private int total() {
        return contents.values().stream().mapToInt(e -> e.count).sum();
    }

    private int freeSlots() {
        return Math.max(0, unlocked.values().stream().mapToInt(i -> i).sum() - contents.values().stream().mapToInt(Entry::slots).sum());
    }

    private void add(Item item, int n) {
        if (item == Items.AIR) return;
        Entry e = contents.computeIfAbsent(item, k -> new Entry(new ItemStack(item)));
        int max = e.icon.getMaxStackSize(), room = e.slots() * max - e.count + freeSlots() * max;
        e.count += Math.min(n, room); // The rest drops on the ground.
        if (e.count <= 0) contents.remove(item);
    }

    /** Takes over what the open backpack page shows. */
    private void sync(AbstractContainerMenu menu) {
        if (menu.slots.size() < 54 + 36) return;
        int page = 1;
        boolean loaded = false;
        for (int i = PAGE_SLOTS; i < 54; i++) {
            ItemStack s = menu.getSlot(i).getItem();
            if (s.isEmpty()) continue;
            loaded = true;
            var lore = s.get(DataComponents.LORE);
            Matcher m = PAGE.matcher(lore == null ? "" : String.join("\n", lore.lines().stream().map(Component::getString).toList()));
            if (m.find()) page = Integer.parseInt(m.group(1)) + (s.getHoverName().getString().contains("ɴᴇxᴛ") ? -1 : 1);
        }
        if (!loaded) return;

        Map<Object, Integer> shown = new LinkedHashMap<>();
        Map<Object, ItemStack> icons = new HashMap<>();
        int open = 0;
        for (int i = 0; i < PAGE_SLOTS; i++) {
            ItemStack s = menu.getSlot(i).getItem();
            String label = s.getHoverName().getString().replaceAll("[\\uE000-\\uF8FF]", "");
            if (!s.isEmpty() && label.equals("ʟᴏᴄᴋᴇᴅ")) continue;
            open++;
            if (s.isEmpty()) continue;
            // The server's own items are all paper with another model and name.
            Object key = s.is(Items.PAPER) ? label : s.getItem();
            shown.merge(key, s.getCount(), Integer::sum);
            icons.putIfAbsent(key, s.copyWithCount(1));
        }
        if (open == 0) return;
        Map<Object, Integer> counted = new HashMap<>();
        contents.forEach((k, e) -> counted.put(k, e.count));
        boolean first = unlocked.isEmpty();
        unlocked.put(page, open);
        pages.put(page, shown);
        // ponytail: with several pages, what was mined since another page was last looked at is only right again once that page is opened too.
        Map<Object, Entry> old = new HashMap<>(contents);
        contents.clear();
        new TreeMap<>(pages).values().forEach(p -> p.forEach((k, n) -> contents.computeIfAbsent(k,
                x -> new Entry(icons.containsKey(k) ? icons.get(k) : old.containsKey(k) ? old.get(k).icon : new ItemStack(k instanceof Item i ? i : Items.PAPER))).count += n));
        Map<Object, Integer> real = new HashMap<>();
        contents.forEach((k, e) -> real.put(k, e.count));
        if (!first) learn(counted, real);
        if (!first && !real.equals(counted)) MbUtils.LOG.info("Backpack was counted as {}, is {}", counted, real);
    }

    /** Checks the guess about an area enchant against what really arrived. Only possible if it was the only one since last time. */
    private void learn(Map<Object, Integer> counted, Map<Object, Integer> real) {
        if (mined.size() == 1) mined.forEach((enchant, items) -> {
            int blocks = 0, extra = 0;
            for (var i : items.entrySet()) {
                blocks += i.getValue();
                extra += real.getOrDefault(i.getKey(), 0) - counted.getOrDefault(i.getKey(), 0);
            }
            // ponytail: the latest opening decides alone; average over several if a short spell between openings misleads it.
            double was = share.getOrDefault(enchant, 1.0), now = Math.clamp((blocks * was + extra) / blocks, 0, 1);
            if (blocks > 0 && Math.abs(now - was) > 0.05) {
                share.put(enchant, now);
                MbUtils.LOG.info("{} puts {}% of its blocks in the backpack", enchant, Math.round(now * 100));
            }
        });
        mined.clear();
    }

    /** Notes blocks around the player that vanish without being broken by hand. They only count if the HUD announces an area effect. */
    private void watchArea() {
        if (tick - aimTick > 60) {
            area = null;
            return;
        }
        BlockPos c = mc.player.blockPosition();
        BlockState[] now = spare;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        LevelChunk chunk = null;
        for (int i = 0; i < now.length; i++) {
            p.setWithOffset(c, i % SIZE - AREA, i / SIZE % SIZE - AREA, i / SIZE / SIZE - AREA);
            if (chunk == null || chunk.getPos().x() != p.getX() >> 4 || chunk.getPos().z() != p.getZ() >> 4) chunk = mc.level.getChunkAt(p);
            now[i] = chunk.getBlockState(p);
            if (area == null || !now[i].isAir()) continue;
            int x = p.getX() - areaCentre.getX() + AREA, y = p.getY() - areaCentre.getY() + AREA, z = p.getZ() - areaCentre.getZ() + AREA;
            if (x < 0 || y < 0 || z < 0 || x >= SIZE || y >= SIZE || z >= SIZE) continue;
            BlockState was = area[x + SIZE * (y + SIZE * z)];
            if (!was.isAir() && !p.equals(aim) && mine.stream().noneMatch(b -> b.pos.equals(p))) others.add(new Broken(p.immutable(), was, tick));
        }
        spare = area == null ? new BlockState[now.length] : area;
        area = now;
        areaCentre = c;
    }

    /** New enchant lines on the HUD, which is text in boss bars. A line stays up for a few seconds. */
    private void readPopups() {
        if (hud == Hud.version()) return;
        hud = Hud.version();
        Map<String, Integer> now = new HashMap<>(), totals = new HashMap<>();
        for (Component bar : Hud.names()) {
            Matcher m = POPUP.matcher(bar.getString());
            while (m.find()) {
                if (m.group(6) != null) {
                    // One line that counts up for as long as it's shown.
                    int n = Integer.parseInt(m.group(7)), before = refined.getOrDefault(m.group(6), 0);
                    totals.put(m.group(6), n);
                    if (n != before) add(item(m.group(6)), n > before ? before - n : -n);
                    continue;
                }
                now.merge(m.group(), 1, Integer::sum);
                if (now.get(m.group()) <= popups.getOrDefault(m.group(), 0)) continue;
                if (m.group(1) != null) add(item(m.group(1)), Integer.parseInt(m.group(2)));
                else if (m.group(3) != null) add(item(m.group(3)), -1);
                else if (m.group(8) != null) add(item(m.group(8)), 1);
                else areas.add(new Area(m.group(4).strip(), Integer.parseInt(m.group(5).replace(",", "")), tick));
            }
        }
        popups = now;
        refined = totals;
    }

    /** "Coal Block" is minecraft:coal_block. */
    private static Item item(String shown) {
        return BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(shown.strip().toLowerCase(java.util.Locale.ROOT).replace(' ', '_').replace("'", "")));
    }

    private void draw(GuiGraphicsExtractor g) {
        // Clear of the hotbar, the off-hand slot and the server's heart icon.
        int right = g.guiWidth() / 2 - 91 - (mc.player.getOffhandItem().isEmpty() ? 12 : 31);
        if (unlocked.isEmpty()) {
            String hint = "Open your backpack once";
            g.text(mc.font, hint, right - mc.font.width(hint), g.guiHeight() - 14, 0xFFAAAAAA);
            return;
        }
        List<Entry> shown = new ArrayList<>(contents.values());
        Entry space = new Entry(new ItemStack(Items.BARRIER));
        space.count = freeSlots() * 64;
        shown.add(space);
        int columns = Math.min(Math.max(1, right / WIDE), shown.size() <= 8 ? shown.size() : Math.max(8, Math.ceilDiv(shown.size(), 2)));
        for (int i = 0; i < shown.size(); i++) {
            // The last row ends at the hotbar, so the space left is always in the same place.
            int fromEnd = shown.size() - 1 - i;
            int x = right - WIDE * (fromEnd % columns + 1), y = g.guiHeight() - 1 - CELL * (fromEnd / columns + 1);
            Entry e = shown.get(i);
            g.item(e.icon, x + WIDE - 17, y + 1);
            String n = "" + e.count;
            float scale = Math.min(1, 17f / mc.font.width(n));
            g.pose().pushMatrix();
            g.pose().translate(x + WIDE - mc.font.width(n) * scale, y + CELL - 8 * scale);
            g.pose().scale(scale, scale);
            g.text(mc.font, n, 0, 0, e == space && e.count == 0 ? 0xFFFF5555 : 0xFFFFFFFF, true);
            g.pose().popMatrix();
        }
    }
}
