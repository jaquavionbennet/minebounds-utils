package mbutils.modules;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import mbutils.event.InputEvent;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A rainbow box around every collectible the player hasn't claimed. Walls hide the boxes like they hide the collectibles: finding
 * them is the game. The server doesn't say what one gives, so that's worked out from what changes right after.
 */
public final class Collectibles extends Module {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("mbutils-collectibles.json");
    private static final String FOUND = "Found a new collectible.", AGAIN = "You have already claimed this collectible.", LABEL = "ᴄʟᴀɪᴍᴇᴅ";
    private static final int RANGE = 96, PARTS = 4, REWARD_TICKS = 20, EARLIER = 5, LABEL_RANGE = 5, OTHERS_RANGE = 6, LABEL_TICKS = 20, BARE_TICKS = 60, ANSWER_TICKS = 20, JOINED_TICKS = 200, AIMED_TICKS = 40;

    private static final Pattern GAIN = Pattern.compile("\\+[\\d,.]+[KMB]? (XP|Shards?|Gems?)");

    record Found(String name, Vec3 at) {
        String key() {
            return name + " " + Mth.floor(at.x) + " " + Mth.floor(at.y) + " " + Mth.floor(at.z);
        }
    }

    /** What the player owns, for comparing. Balances are in the HUD's own words, like 36.4K. */
    private record Owned(String gems, String shards, Component[] names, int[] counts, Set<String> lines) {
        /** Noted every tick, but only needed after a claim. */
        Map<String, Integer> items() {
            Map<String, Integer> items = new HashMap<>();
            for (int i = 0; i < names.length; i++) if (names[i] != null) items.merge(AutoUpgrade.visible(names[i].getString()).strip(), counts[i], Integer::sum);
            return items;
        }
    }

    /** True: definitely claimed, never gets a box again. False: guessed by a version before 0.7.1, and forgotten if its label turns out to be missing. */
    static Map<String, Boolean> claimed = new HashMap<>();
    /** In view of the game, not of the player. Nearest first. */
    static List<Found> open = List.of();
    private List<Found> all = List.of();
    /** The one last clicked or under the crosshair, and how many ticks ago. A clicked one stays for a moment, until the server has answered. */
    private Found aimed;
    private int since, waiting;
    /** For how many ticks in a row one next to the player has had its label, or as a negative number, hasn't. */
    private final Map<String, Integer> seen = new HashMap<>();
    private final List<Owned> recent = new ArrayList<>();
    private Owned before;
    /** What the HUD announced since the claim, like +12 XP. */
    private final Set<String> lines = new LinkedHashSet<>();
    private String name;
    private int left;

    public Collectibles() {
        super("Collectibles", "A glowing rainbow box around every collectible you haven't claimed yet and can see. Tells you what you got for each.", false);
        MbUtils.listen(InputEvent.InteractionKeyMappingTriggered.class, e -> {
            if (Modules.get("Collectibles") != this || mc.player == null || !aim()) return;
            waiting = ANSWER_TICKS;
        });
        try {
            if (Files.exists(FILE)) {
                String saved = Files.readString(FILE);
                if (saved.startsWith("[")) new Gson().fromJson(saved, new TypeToken<HashSet<String>>() {}).forEach(k -> claimed.put(k, false)); // From before there were two kinds.
                else claimed = new Gson().fromJson(saved, new TypeToken<HashMap<String, Boolean>>() {}.getType());
            }
        } catch (IOException | RuntimeException e) {
            MbUtils.LOG.error("Could not read {}", FILE, e);
        }
    }

    @Override
    public void onTick() {
        all = new ArrayList<>();
        List<Vec3> boxes = new ArrayList<>();
        List<Display.TextDisplay> labels = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof Interaction) boxes.add(e.position());
            else if (e instanceof Display.TextDisplay t && t.textRenderState() != null) labels.add(t);
            else if (e instanceof Display.ItemDisplay d && d.itemRenderState() != null) {
                ItemStack item = d.itemRenderState().itemStack();
                // Other furniture has a model of its own, and no name that was given to it.
                if (item.is(Items.PAPER) && item.has(DataComponents.CUSTOM_NAME) && item.has(DataComponents.CUSTOM_MODEL_DATA) && Items.PAPER.components().get(DataComponents.ITEM_MODEL).equals(item.get(DataComponents.ITEM_MODEL)))
                    all.add(new Found(item.getHoverName().getString(), e.position()));
            }
        }
        all.removeIf(f -> boxes.stream().noneMatch(b -> near(b, f.at)));
        since++;
        if (waiting > 0) waiting--;
        else aim();
        boolean news = false;
        for (Found f : all) news |= label(f, labels.stream().anyMatch(l -> near(l.position(), f.at) && l.textRenderState().text().getString().equals(LABEL)));
        if (news) save();
        Vec3 eye = mc.player.getEyePosition();
        all.sort((a, b) -> Double.compare(a.at.distanceToSqr(eye), b.at.distanceToSqr(eye)));
        open = all.stream().filter(f -> !claimed.containsKey(f.key())).toList();
        for (Found f : open) if (f.at.distanceTo(eye) < RANGE) box(f.at);

        Owned now = owned();
        if (left > 0) {
            now.lines.stream().filter(l -> !before.lines.contains(l)).forEach(lines::add);
            if (--left == 0) tell();
        }
        recent.add(now);
        if (recent.size() > EARLIER) recent.removeFirst();
    }

    private boolean aim() {
        if (!(mc.hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof Interaction)) return false;
        for (Found f : all) if (near(hit.getEntity().position(), f.at)) {
            aimed = f;
            since = 0;
            return true;
        }
        return false;
    }

    /**
     * The server shows a label on a claimed one within about 4 blocks. Once, after rejoining, there was one on a collectible that could still be claimed.
     * So it only counts a while after joining, if it stays, and when there's nobody else it could be about. Then it counts for good.
     */
    private boolean label(Found f, boolean there) {
        if (mc.player.tickCount < JOINED_TICKS || mc.player.position().distanceTo(f.at) > LABEL_RANGE || mc.level.players().stream().anyMatch(p -> p != mc.player && p.position().distanceTo(f.at) < OTHERS_RANGE)) {
            seen.remove(f.key());
            return false;
        }
        if (claimed.getOrDefault(f.key(), false)) return false;
        if (there) return seen.merge(f.key(), 1, (n, one) -> Math.max(n, 0) + 1) >= LABEL_TICKS && claimed.put(f.key(), true) != Boolean.TRUE;
        if (mc.player.position().distanceTo(f.at) > LABEL_RANGE / 2.0 || !claimed.containsKey(f.key()) || seen.merge(f.key(), -1, (n, one) -> Math.min(n, 0) - 1) > -BARE_TICKS) return false;
        seen.remove(f.key());
        claimed.remove(f.key());
        return true;
    }

    private static boolean near(Vec3 a, Vec3 b) {
        return Math.abs(a.x - b.x) < 0.8 && Math.abs(a.z - b.z) < 0.8 && Math.abs(a.y - b.y) < 2;
    }

    /** Every edge in a few pieces, so that the colors run along it: wide faint lines for the glow, and a thin bright one. */
    private static void box(Vec3 at) {
        float time = System.currentTimeMillis() % 4_000 / 4_000f;
        for (int edge = 0; edge < 12; edge++) {
            int along = edge / 4;
            double a = edge % 2 - 0.5, b = edge % 4 / 2 - 0.5;
            for (int i = 0; i < PARTS; i++) {
                Vec3 from = corner(at, along, (double) i / PARTS - 0.5, a, b), to = corner(at, along, (i + 1.0) / PARTS - 0.5, a, b);
                Vec3 mid = from.add(to).scale(0.5).subtract(at);
                int color = Mth.hsvToRgb(Mth.positiveModulo((float) (mid.x + mid.y + mid.z) / 3 + time, 1), 0.85f, 1) & 0xFFFFFF;
                Gizmos.line(from, to, 0x38000000 | color, 17);
                Gizmos.line(from, to, 0x60000000 | color, 9);
                Gizmos.line(from, to, 0xFF000000 | color, 3);
            }
        }
    }

    private static Vec3 corner(Vec3 at, int along, double t, double a, double b) {
        return along == 0 ? at.add(t, a, b) : along == 1 ? at.add(a, t, b) : at.add(a, b, t);
    }

    @Override
    public void onChat(String text) {
        if (!text.endsWith(FOUND) && !text.endsWith(AGAIN) || Chat.kind(text) != Chat.Kind.OTHER && Chat.kind(text) != Chat.Kind.NOTICE) return;
        waiting = 0;
        Found f = since < AIMED_TICKS ? aimed : null; // Not the nearest one: what's stored here is never asked about again.
        if (f != null) {
            claimed.put(f.key(), true);
            save();
        }
        if (text.endsWith(AGAIN)) return;
        if (left > 0) tell(); // Two within a second.
        name = f == null ? "Collectible" : f.name;
        before = recent.isEmpty() ? owned() : recent.getFirst();
        lines.clear();
        left = REWARD_TICKS;
    }

    private static Set<String> shown = Set.of();
    private static int hud = -1;

    private static Owned owned() {
        var inventory = mc.player.getInventory();
        Component[] names = new Component[inventory.getContainerSize()];
        int[] counts = new int[names.length];
        for (int i = 0; i < names.length; i++) {
            ItemStack s = inventory.getItem(i);
            if (s.isEmpty()) continue;
            names[i] = s.getHoverName();
            counts[i] = s.getCount();
        }
        if (hud != Hud.version()) {
            hud = Hud.version();
            shown = new LinkedHashSet<>();
            for (List<String> bar : Hud.texts()) for (String s : bar) if (GAIN.matcher(s).matches()) shown.add(s);
        }
        return new Owned(AutoUpgrade.shown(0), AutoUpgrade.shown(1), names, counts, shown);
    }

    private void tell() {
        left = 0;
        Owned now = owned();
        List<String> got = new ArrayList<>(lines);
        boolean hidden = more(got, before.gems, now.gems, "Gem") | more(got, before.shards, now.shards, "Shard");
        Map<String, Integer> had = before.items();
        now.items().forEach((item, n) -> {
            int more = n - had.getOrDefault(item, 0);
            if (more > 0) got.add(more + "x " + item);
        });
        Modules.say(name + " claimed: " + (!got.isEmpty() ? String.join(", ", got) + "." : hidden ? "less than your rounded balance can show." : "no reward showed up on your screen."));
    }

    /** The HUD rounds: 101K can hide a few hundred. @return whether it could have hidden a gain */
    private static boolean more(List<String> got, String was, String is, String unit) {
        if (was == null || is == null || got.stream().anyMatch(l -> l.contains(unit))) return false;
        long gain = Math.round(amount(is) - amount(was));
        String what = " " + unit.toLowerCase(Locale.ROOT) + "s";
        if (is.matches("[\\d,]+") && was.matches("[\\d,]+")) {
            if (gain > 0) got.add(String.format(Locale.ROOT, "+%,d", gain) + what);
            return false;
        }
        String digits = is.substring(0, is.length() - 1);
        long step = Math.round(amount("1" + is.charAt(is.length() - 1)) / Math.pow(10, digits.contains(".") ? digits.length() - digits.indexOf('.') - 1 : 0));
        if (gain > 0) got.add(step > 100 && gain < step * 5 ? String.format(Locale.ROOT, "up to %,d", gain + step) + what : String.format(Locale.ROOT, "about +%,d", gain) + what);
        return gain <= 0 && step >= 100;
    }

    private static double amount(String shown) {
        int unit = "KMBT".indexOf(shown.charAt(shown.length() - 1)) + 1;
        return Double.parseDouble((unit == 0 ? shown : shown.substring(0, shown.length() - 1)).replace(",", "")) * Math.pow(1000, unit);
    }

    private static void save() {
        try {
            Path part = FILE.resolveSibling(FILE.getFileName() + ".part"); // So that a crash can't leave half a list.
            Files.writeString(part, new Gson().toJson(claimed));
            Files.move(part, FILE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            MbUtils.LOG.error("Could not save {}", FILE, e);
        }
    }
}
