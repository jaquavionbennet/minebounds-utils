package mbutils.modules;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import mbutils.event.ItemTooltipEvent;
import mbutils.event.PlayerInteractEvent;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The number of blocks on treasure maps that only show a percentage. The server writes "1,224 / 14,579" on maps with a
 * long objective, and leaves it out of short ones like "Mine Blocks", where the total isn't sent at all. Every map has
 * its own total, so it's measured: how many blocks the player mines for each step of the progress bar, whose color goes
 * from 0 to 255 red. Only blocks mined by hand move it, not those of Arc.
 */
public final class TreasureMaps extends Module {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("mbutils-treasure.json");
    private static final String BAR = "ꥩ";
    /** The end of a map's objective, like "ᴍɪɴᴇ ᴄᴏᴘᴘᴇʀ ᴏʀᴇ0%". */
    private static final Pattern GOAL = Pattern.compile("\\d+%$");
    private static final Pattern SHORT = Pattern.compile("^ ?(\\d+)% ?(.+?) ?" + BAR);
    /** Enough of the map seen to know its total within about 2%: some 9% of it. */
    private static final double ENOUGH = 0.015;

    private record Progress(String map, String kind, double done) {}

    /** Sums for the line through (done, mined): its slope is the total. Kept, so a restart continues the measurement. */
    private static final class Fit {
        double both, done;

        /** 0 if not known yet. */
        double total() {
            return done < ENOUGH ? 0 : both / done;
        }
    }

    /** Samples without a gap in between. */
    private static final class Streak {
        double last, meanDone, meanMined;
        int n;
    }

    /** What an inventory slot had in it. The server sends a new item for every change, so it needn't be read again before that. */
    private record Looked(Object lore, Object data, Progress progress) {}

    private static final class Saved {
        Map<String, Fit> maps = new TreeMap<>();
        /** The last total measured for each kind of map. */
        Map<String, Double> usual = new TreeMap<>();
    }

    private Saved saved = new Saved();
    private final Map<String, Streak> streaks = new HashMap<>();
    private final Map<Integer, Looked> looked = new HashMap<>();
    private int mined, tick, aimTick;
    private BlockPos aim;

    public TreasureMaps() {
        super("Treasure maps", "Shows the number of blocks on treasure maps that only have a percentage. The server hides those totals, so they're measured while you mine and marked with ~.", false);
        try {
            if (Files.exists(FILE)) saved = new Gson().fromJson(Files.readString(FILE), Saved.class);
        } catch (IOException | RuntimeException e) {
            MbUtils.LOG.error("Could not read {}", FILE, e);
        }
        if (saved == null || saved.maps == null || saved.usual == null) saved = new Saved();
        MbUtils.listen(PlayerInteractEvent.LeftClickBlock.class, e -> {
            if (Modules.get(name) != this || e.getEntity() != mc.player || mc.level.getBlockState(e.getPos()).isAir()) return;
            countBreak(); // In turbo the next click can come in the same tick.
            aim = e.getPos().immutable();
            aimTick = tick;
        });
        MbUtils.listen(ItemTooltipEvent.class, e -> {
            if (Modules.get(name) != this || !enabled || !Modules.allowedHere()) return;
            addNumbers(e.getItemStack(), e.getToolTip());
            addMines(e.getItemStack(), e.getToolTip());
        });
    }

    @Override
    public void onTick() {
        tick++;
        countBreak();
        for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            Object lore = s.is(Items.PAPER) ? s.get(DataComponents.LORE) : null, data = s.get(DataComponents.CUSTOM_DATA);
            Looked l = looked.get(i);
            if (l == null || l.lore != lore || l.data != data) looked.put(i, l = new Looked(lore, data, read(s)));
            Progress p = l.progress;
            if (p != null) sample(p);
        }
    }

    private void countBreak() {
        if (aim == null || !mc.level.getBlockState(aim).isAir()) return;
        if (tick - aimTick <= 3) mined++;
        aim = null;
    }

    private void sample(Progress p) {
        Streak s = streaks.get(p.map);
        if (s == null) {
            // How long it has been at this step isn't known, so the first sample is the next step.
            streaks.put(p.map, s = new Streak());
            s.last = p.done;
        }
        if (p.done == s.last) return;
        s.last = p.done;
        // Only one map fills up at a time: what's mined for this one doesn't count for the others.
        streaks.keySet().removeIf(k -> !k.equals(p.map));
        s.n++;
        double done = p.done - s.meanDone, blocks = mined - s.meanMined;
        s.meanDone += done / s.n;
        s.meanMined += blocks / s.n;
        Fit f = saved.maps.computeIfAbsent(p.map, k -> new Fit());
        f.done += done * (p.done - s.meanDone);
        f.both += done * (mined - s.meanMined);
        if (f.total() > 0) saved.usual.put(p.kind, f.total());
        try {
            Files.writeString(FILE, new Gson().toJson(saved));
        } catch (IOException e) {
            MbUtils.LOG.error("Could not save {}", FILE, e);
        }
    }

    /** Null if it's not a treasure map, or one that shows its numbers. */
    private static Progress read(ItemStack s) {
        var data = s.get(DataComponents.CUSTOM_DATA);
        var lore = s.get(DataComponents.LORE);
        if (!s.is(Items.PAPER) || data == null || lore == null) return null;
        var tag = data.copyTag();
        String id = tag.getStringOr("treasure-id", "");
        if (id.isEmpty()) return null;
        for (Component line : lore.lines()) {
            Matcher m = SHORT.matcher(plain(line));
            if (!m.find()) continue;
            double percent = Integer.parseInt(m.group(1)) / 100.0;
            double bar = line.visit((style, part) -> part.contains(BAR) && style.getColor() != null
                    ? Optional.of((style.getColor().getValue() >> 16 & 255) / 255.0) : Optional.<Double>empty(), percent, Style.EMPTY).orElse(percent);
            return new Progress(tag.getStringOr("treasure-uuid", "") + " " + tag.getLongOr("treasure-started-at", 0), id + " " + m.group(2),
                    Math.abs(bar - percent) < 0.01 ? bar : percent);
        }
        return null;
    }

    private static String plain(Component line) {
        return line.getString().replaceAll("[\\uE000-\\uF8FF]+", " ");
    }

    private void addNumbers(ItemStack stack, List<Component> tooltip) {
        Progress p = read(stack);
        if (p == null) return;
        Fit f = saved.maps.get(p.map);
        double own = f == null ? 0 : f.total(), total = own > 0 ? own : saved.usual.getOrDefault(p.kind, 0.0);
        Component line = total <= 0 ? Component.literal("Number of blocks not measured yet").withStyle(ChatFormatting.GRAY)
                : Component.literal("~" + tens(p.done * total)).withStyle(ChatFormatting.WHITE)
                .append(Component.literal(" / ~" + tens(total) + (own > 0 ? " blocks" : " blocks, usually")).withStyle(ChatFormatting.GRAY));
        for (int i = 0; i < tooltip.size(); i++) {
            if (!SHORT.matcher(plain(tooltip.get(i))).find()) continue;
            tooltip.add(i + 1, line);
            return;
        }
    }

    /** Under an objective that names a block, the icons of the mines the player has seen it in. */
    private static void addMines(ItemStack stack, List<Component> tooltip) {
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.copyTag().getStringOr("treasure-id", "").isEmpty()) return;
        for (int i = 0; i < tooltip.size(); i++) {
            String text = tooltip.get(i).getString();
            Matcher m = GOAL.matcher(text);
            String goal = m.find() ? BuildStats.normal(text.substring(0, m.start())) : "";
            if (!goal.startsWith("Mine ")) continue;
            String block = goal.substring(5).strip().toLowerCase(java.util.Locale.ROOT).replace(' ', '_').replace("'", "");
            if (!BuiltInRegistries.BLOCK.containsKey(Identifier.withDefaultNamespace(block))) return; // "Mine Blocks": any will do.
            MutableComponent row = Component.empty();
            MineIntegrity.blocks.forEach((letter, in) -> {
                if (in.contains(block)) row.append(MapFinder.mineIcon(letter.charAt(0))).append(" ");
            });
            tooltip.add(i + 1, row.getSiblings().isEmpty() ? Component.literal("Not seen in your mines yet").withStyle(ChatFormatting.GRAY) : row);
            return;
        }
    }

    private static String tens(double n) {
        return String.format(java.util.Locale.ROOT, "%,d", Math.round(n / 10) * 10);
    }
}
