package mbutils.modules;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import mbutils.event.ExtractLevelRenderStateEvent;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The names of every NPC in the spawn area in a circle around the player, each in its NPC's direction.
 * NPCs are learned from the labels above them, which the server only sends when they're near.
 */
public final class NpcNames extends Module {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("mbutils-npcs.json");
    /** The middle of Wardenfall, the town the player spawns in, and how far it reaches. */
    static Vec3 center = new Vec3(21, 116, 283);
    private static final int RADIUS = 160;
    /** The circle of names, in blocks: how far away, how high above the eyes, and from one row to the next. */
    private static final double CIRCLE = 6, ABOVE = 0.9, ROW = 0.32, GAP = 0.25;
    private static final int ROWS = 6;
    private static final float SCALE = 0.4f;
    /** "Tessa" over "Guide". Signs, pets and price boards have numbers, more lines or the server's own letters. */
    private static final Pattern LABEL = Pattern.compile("^([A-Za-z?][A-Za-z?' .-]{1,20})\n([A-Za-z][A-Za-z' &-]{2,24})$");
    private static final List<Npc> KNOWN = List.of(
            new Npc("Presteve", "Prestige", 21.5, 118.1, 260.0), new Npc("Tessa", "Guide", 26.5, 123.5, 314.4),
            new Npc("Avery", "Flight Master", 5.9, 119.2, 295.1), new Npc("Hubert", "Chemist", -16.8, 121.2, 328.9),
            new Npc("Wumpus", "Discord", 61.6, 119.0, 312.1), new Npc("???????", "Black Market", 3.6, 119.2, 237.4),
            new Npc("Hela", "Tailor", -45.7, 119.6, 286.8), new Npc("Sawyer", "Furnisher", 50.4, 119.9, 199.5),
            new Npc("Ol'dur", "Construct", -46.7, 122.9, 255.1), new Npc("Bjorn", "Blacksmith", 76.3, 120.3, 252.4),
            new Npc("Reginald", "Stock Market", 90.6, 119.8, 292.8), new Npc("Orin", "Architect", 118.0, 119.6, 253.5),
            new Npc("Skeeves", "Collector", 86.8, 120.9, 309.9),
            new Npc("Jasper", "Pets", 112.8, 119.8, 175.3), new Npc("Percy", "Pack Warden", 136.0, 117.7, 249.0),
            new Npc("Vellius", "Scavenger", 136.5, 117.9, 285.4), new Npc("Ruth", "Trapper", -9.3, 122.3, 194.6),
            new Npc("Boomer", "MineBombs", -42.5, 119.8, 332.6));

    /** The position is the label's, about two blocks above the NPC's feet. */
    record Npc(String name, String role, double x, double y, double z) {
        String title() {
            return name.startsWith("?") ? role : name + " - " + role;
        }

        boolean same(Npc o) {
            return Math.hypot(x - o.x, z - o.z) < 2 || name.equals(o.name) && role.equals(o.role);
        }
    }

    /** A name in the circle: its direction and width as angles, how far it's pushed aside, and the row it's in, from the bottom. */
    record Tag(int npc, double angle, double width, double aside, int row) {}

    static List<Npc> npcs = new ArrayList<>(KNOWN);
    private boolean shown = true;
    /** How high and how far aside each name is right now, so that it glides to another place. */
    private final Map<String, Vec3> places = new HashMap<>();
    private long drawnAt;
    /** Stays the same while the player stands still. */
    private static List<Tag> circle = List.of();
    private static Vec3 circledFrom;

    public NpcNames() {
        super("NPC names", "The names of every NPC in the spawn area in a circle around you, each in its direction. The key hides or shows them.", false);
        key = InputConstants.getKey("key.keyboard.n");
        MbUtils.listen(ExtractLevelRenderStateEvent.class, e -> {
            if (Modules.get(name) != this || !enabled || !shown || mc.player == null || !here()) return;
            try (var now = mc.levelRenderer.collectPerFrameRenderThreadGizmos()) {
                names(e.getCamera().position());
            }
        });
        try {
            if (Files.exists(FILE)) {
                List<Npc> learned = new Gson().fromJson(Files.readString(FILE), new TypeToken<ArrayList<Npc>>() {}.getType());
                learned.forEach(NpcNames::learn);
            }
        } catch (IOException | RuntimeException e) {
            MbUtils.LOG.error("Could not read {}", FILE, e);
        }
    }

    @Override
    public void onPress() {
        shown = !shown;
        Modules.say(shown ? "NPC names shown." : "NPC names hidden.");
    }

    private static boolean here() {
        return Modules.allowedHere() && mc.level.dimension() == Level.OVERWORLD && !MapFinder.mapOpen() && mc.player.position().subtract(center).horizontalDistance() <= RADIUS;
    }

    @Override
    public void onTick() {
        if (here() && mc.player.tickCount % 20 == 0) readLabels();
    }

    private void names(Vec3 eye) {
        long now = System.nanoTime();
        double step = Math.min(1, (now - drawnAt) / 150_000_000.0);
        drawnAt = now;
        if (!eye.equals(circledFrom)) {
            circle = circle(eye, npcs);
            circledFrom = eye;
        }
        for (Tag t : circle) {
            String title = npcs.get(t.npc).title();
            Vec3 place = places.merge(title, new Vec3(t.aside, t.row * ROW, 0), (was, to) -> was.lerp(to, step));
            double angle = t.angle + place.x;
            Gizmos.billboardText(title, eye.add(Math.cos(angle) * CIRCLE, ABOVE + place.y, Math.sin(angle) * CIRCLE),
                    TextGizmo.Style.forColorAndCentered(0xFF000000 | color(t.npc)).withScale(SCALE)).setAlwaysOnTop();
        }
    }

    /** Everyone in their own direction. The nearest get the bottom row, and whoever would overlap goes a row up, or aside once the rows are full. */
    static List<Tag> circle(Vec3 eye, List<Npc> npcs) {
        List<Tag> tags = new ArrayList<>();
        IntStream.range(0, npcs.size()).boxed().sorted(Comparator.comparingDouble(i -> Math.hypot(npcs.get(i).x - eye.x, npcs.get(i).z - eye.z))).forEach(i -> {
            Npc n = npcs.get(i);
            double angle = Math.atan2(n.z - eye.z, n.x - eye.x), width = (mc.font.width(n.title()) * SCALE / 16 + GAP) / CIRCLE;
            for (int j = 0; ; j++) { // 0, then a degree to one side, to the other, 2 degrees...
                double aside = Math.toRadians(j % 2 == 0 ? j / 2 : -(j + 1) / 2);
                int row = 0;
                while (row < ROWS && taken(tags, row, angle + aside, width)) row++;
                // ponytail: past half a turn the circle is full, at about 80 names, and they'd overlap.
                if (row == ROWS && j < 360) continue;
                tags.add(new Tag(i, angle, width, aside, row % ROWS));
                break;
            }
        });
        return tags;
    }

    private static boolean taken(List<Tag> tags, int row, double angle, double width) {
        for (Tag t : tags) if (t.row == row && Math.abs(Math.IEEEremainder(t.angle + t.aside - angle, 2 * Math.PI)) < (t.width + width) / 2) return true;
        return false;
    }

    private void readLabels() {
        boolean changed = false;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Display.TextDisplay t) || t.textRenderState() == null || e.position().subtract(center).horizontalDistance() > RADIUS) continue;
            Matcher label = LABEL.matcher(clean(t.textRenderState().text().getString()));
            if (label.matches()) changed |= learn(new Npc(once(label.group(1)), label.group(2), e.getX(), e.getY(), e.getZ()));
        }
        if (!changed) return;
        try {
            Files.writeString(FILE, new Gson().toJson(npcs));
        } catch (IOException e) {
            MbUtils.LOG.error("Could not save {}", FILE, e);
        }
    }

    private static String clean(String label) {
        return String.join("\n", label.replaceAll("[\\uE000-\\uF8FF]", "").lines().map(String::strip).filter(l -> !l.isEmpty()).toList());
    }

    /** Orin's label says "OrinOrin". */
    private static String once(String name) {
        String half = name.substring(0, name.length() / 2);
        return half.length() > 1 && name.equals(half + half) ? half : name;
    }

    /** Keeps the place in the list, and with it the color. */
    private static boolean learn(Npc npc) {
        circledFrom = null;
        for (int i = 0; i < npcs.size(); i++) {
            Npc o = npcs.get(i);
            if (!o.same(npc)) continue;
            boolean moved = Math.hypot(o.x - npc.x, o.z - npc.z) > 1 || !o.title().equals(npc.title());
            if (moved) npcs.set(i, npc);
            return moved;
        }
        return npcs.add(npc);
    }

    static int color(int npc) {
        return Mth.hsvToRgb(npc * 0.618f % 1, 0.65f, 1) & 0xFFFFFF;
    }
}
