package mbutils.modules;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.InputConstants;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import mbutils.event.ExtractLevelRenderStateEvent;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.CircleGizmo;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * Colored crumbs on the ground from the player to every NPC in the spawn area, along ground you can walk.
 * Trails that share a way take turns with their crumbs. The names stand in a circle around the player, each in its NPC's direction.
 * NPCs are learned from the labels above them, which the server only sends when they're near.
 */
public final class NpcTrails extends Module {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("mbutils-npcs.json");
    /** The middle of Wardenfall, the town the player spawns in, and how far it reaches. */
    static Vec3 center = new Vec3(21, 116, 283);
    private static final int RADIUS = 160;
    /** Crumbs fade out between these distances, and lie this many steps apart. */
    private static final int FADE = 22, VISIBLE = 40, EVERY = 3;
    private static final int MAX_STEPS = 300_000;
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

    /** A crumb. */
    record Mark(Vec3 at, int color) {}

    /** A name in the circle: its direction and width as angles, how far it's pushed aside, and the row it's in, from the bottom. */
    record Tag(int npc, double angle, double width, double aside, int row) {}

    private enum Shown { ALL, NAMES, NONE }

    static List<Npc> npcs = new ArrayList<>(KNOWN);
    private volatile List<Mark> marks = List.of();
    private volatile boolean searching;
    private Vec3 from;
    private long searchedAt;
    private ClientLevel level;
    private Shown shown = Shown.ALL;
    /** How high and how far aside each name is right now, so that it glides to another place. */
    private final Map<String, Vec3> places = new HashMap<>();
    private long drawnAt;
    /** Stays the same while the player stands still. */
    private static List<Tag> circle = List.of();
    private static Vec3 circledFrom;

    public NpcTrails() {
        super("NPC trails", "Colored trails to every NPC in the spawn area, and their names in a circle around you. The key switches between both, only the names, and nothing.", false);
        key = InputConstants.getKey("key.keyboard.n");
        MbUtils.listen(ExtractLevelRenderStateEvent.class, e -> {
            if (Modules.get(name) != this || !enabled || shown == Shown.NONE || mc.player == null || !here()) return;
            try (var now = mc.levelRenderer.collectPerFrameRenderThreadGizmos()) {
                names(e.getCamera().position());
            }
        });
        try {
            if (Files.exists(FILE)) {
                List<Npc> learned = new Gson().fromJson(Files.readString(FILE), new TypeToken<ArrayList<Npc>>() {}.getType());
                learned.forEach(NpcTrails::learn);
            }
        } catch (IOException | RuntimeException e) {
            MbUtils.LOG.error("Could not read {}", FILE, e);
        }
    }

    @Override
    public void onPress() {
        shown = Shown.values()[(shown.ordinal() + 1) % Shown.values().length];
        Modules.say(shown == Shown.ALL ? "NPC trails and names shown." : shown == Shown.NAMES ? "Only NPC names shown." : "NPC trails and names hidden.");
    }

    private static boolean here() {
        return Modules.allowedHere() && mc.level.dimension() == Level.OVERWORLD && !MapFinder.mapOpen() && mc.player.position().subtract(center).horizontalDistance() <= RADIUS;
    }

    @Override
    public void onTick() {
        if (level != mc.level) {
            level = mc.level;
            marks = List.of();
            from = null;
        }
        Vec3 me = mc.player.position();
        if (!here()) return;
        if (mc.player.tickCount % 20 == 0) readLabels();
        if (shown != Shown.ALL) return;
        draw(me);
        long now = System.currentTimeMillis();
        if (searching || now - searchedAt < 500 || from != null && from.distanceTo(me) < 3 && now - searchedAt < 10_000) return;
        searching = true;
        searchedAt = now;
        from = me;
        Long2ObjectMap<LevelChunk> chunks = new Long2ObjectOpenHashMap<>();
        for (int x = (int) center.x - RADIUS >> 4; x <= (int) center.x + RADIUS >> 4; x++) {
            for (int z = (int) center.z - RADIUS >> 4; z <= (int) center.z + RADIUS >> 4; z++) {
                LevelChunk c = mc.level.getChunkSource().getChunk(x, z, false);
                if (c != null) chunks.put(ChunkPos.pack(x, z), c);
            }
        }
        List<Npc> goals = List.copyOf(npcs);
        Level searched = level;
        CompletableFuture.supplyAsync(() -> new Search(chunks).trails(me, goals)).whenCompleteAsync((found, error) -> {
            searching = false;
            // Reading chunks while the game changes them can fail. The next search tries again.
            if (error != null) MbUtils.LOG.warn("Trail search failed", error);
            else if (found != null && searched == level) marks = found;
        }, mc);
    }

    private void draw(Vec3 me) {
        for (Mark m : marks) {
            double d = m.at.distanceTo(me);
            if (d < 1.5 || d > VISIBLE) continue;
            int alpha = (int) (255 * Math.min(1, (VISIBLE - d) / (VISIBLE - FADE)));
            Gizmos.circle(m.at, 0.13f, GizmoStyle.fill(alpha * 4 / 5 << 24 | m.color));
        }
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
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof Display.TextDisplay t) || t.textRenderState() == null || e.position().subtract(center).horizontalDistance() > RADIUS) continue;
            Matcher label = LABEL.matcher(clean(t.textRenderState().text().getString()));
            if (label.matches()) changed |= learn(new Npc(once(label.group(1)), label.group(2), e.getX(), e.getY(), e.getZ()));
        }
        if (!changed) return;
        from = null;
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

    /** One walk over the ground outwards from the player finds the way to everyone. Runs beside the game. */
    private static final class Search {
        private static final Map<BlockState, Double> TOPS = new ConcurrentHashMap<>();
        private final Long2ObjectMap<LevelChunk> chunks;
        private final Long2IntOpenHashMap cost = new Long2IntOpenHashMap();
        private final Long2LongOpenHashMap before = new Long2LongOpenHashMap();

        private Search(Long2ObjectMap<LevelChunk> chunks) {
            this.chunks = chunks;
            cost.defaultReturnValue(Integer.MAX_VALUE);
        }

        /** Height of the part you bump into or stand on: 0 is free, 1 a full block, more a fence. Not loaded counts as a wall. */
        private double top(long p) {
            int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
            LevelChunk c = chunks.get(ChunkPos.pack(x >> 4, z >> 4));
            if (c == null) return 2;
            int section = c.getSectionIndex(y);
            if (section < 0 || section >= c.getSections().length) return 0;
            return TOPS.computeIfAbsent(c.getSections()[section].getBlockState(x & 15, y & 15, z & 15), b -> b.getBlock() instanceof DoorBlock ? 0
                    : Math.max(0, b.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).max(Direction.Axis.Y)));
        }

        /** A player's feet can be in this block. */
        private boolean stands(long p) {
            double here = top(p), below = top(BlockPos.offset(p, Direction.DOWN));
            return here < 0.6 && (here > 0 || below >= 0.8 && below <= 1) && top(BlockPos.offset(p, Direction.UP)) == 0;
        }

        /** Where a step sideways ends: the same height, up a block, or down at most three. */
        private long step(long p, int dx, int dz) {
            long side = BlockPos.offset(p, dx, 0, dz);
            if (stands(side)) return side;
            long up = BlockPos.offset(side, Direction.UP);
            if (stands(up) && top(BlockPos.offset(p, 0, 2, 0)) == 0) return up;
            if (top(side) != 0 || top(up) != 0) return p;
            for (int i = 1; i <= 3; i++) {
                long down = BlockPos.offset(side, 0, -i, 0);
                if (stands(down)) return down;
                if (top(down) != 0) return p;
            }
            return p;
        }

        private void walk(long start) {
            record Next(int cost, long at) {}
            PriorityQueue<Next> open = new PriorityQueue<>(Comparator.comparingInt(Next::cost));
            cost.put(start, 0);
            open.add(new Next(0, start));
            for (int i = 0; i < MAX_STEPS && !open.isEmpty(); i++) {
                Next n = open.poll();
                if (n.cost > cost.get(n.at)) continue;
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dz == 0) continue;
                        long to;
                        if (dx != 0 && dz != 0) {
                            to = BlockPos.offset(n.at, dx, 0, dz);
                            // No cutting corners.
                            if (!stands(to) || !stands(BlockPos.offset(n.at, dx, 0, 0)) || !stands(BlockPos.offset(n.at, 0, 0, dz))) continue;
                        } else {
                            to = step(n.at, dx, dz);
                            if (to == n.at) continue;
                        }
                        int climb = Math.abs(BlockPos.getY(to) - BlockPos.getY(n.at));
                        int c = n.cost + (dx != 0 && dz != 0 ? 7 : 5) + climb * 2;
                        if (c >= cost.get(to)) continue;
                        cost.put(to, c);
                        before.put(to, n.at);
                        open.add(new Next(c, to));
                    }
                }
            }
        }

        /** The reached spot closest to the NPC, or null if there's no way. */
        private Long goal(Npc npc) {
            Long best = null;
            double bestDistance = 5;
            for (long p : around(npc)) {
                if (!cost.containsKey(p)) continue;
                double d = middle(p).distanceTo(new Vec3(npc.x, npc.y - 2.1, npc.z));
                if (d < bestDistance) {
                    bestDistance = d;
                    best = p;
                }
            }
            return best;
        }

        private static long[] around(Npc npc) {
            return BlockPos.betweenClosedStream(Mth.floor(npc.x) - 4, Mth.floor(npc.y) - 5, Mth.floor(npc.z) - 4, Mth.floor(npc.x) + 4, Mth.floor(npc.y), Mth.floor(npc.z) + 4)
                    .mapToLong(BlockPos::asLong).toArray();
        }

        private Vec3 middle(long p) {
            return new Vec3(BlockPos.getX(p) + 0.5, BlockPos.getY(p) + top(p) + 0.04, BlockPos.getZ(p) + 0.5);
        }

        /** Null when the player isn't standing on anything yet. */
        private List<Mark> trails(Vec3 me, List<Npc> npcs) {
            long start = BlockPos.containing(me.x, me.y + 0.1, me.z).asLong();
            for (int i = 0; i < 6 && !stands(start); i++) start = BlockPos.offset(start, Direction.DOWN);
            if (!stands(start)) return null;
            walk(start);
            List<List<Long>> ways = new ArrayList<>();
            Long2ObjectMap<List<Integer>> users = new Long2ObjectOpenHashMap<>();
            Long2IntOpenHashMap left = new Long2IntOpenHashMap();
            left.defaultReturnValue(Integer.MAX_VALUE);
            for (int i = 0; i < npcs.size(); i++) {
                List<Long> way = new ArrayList<>();
                Long goal = goal(npcs.get(i));
                if (goal != null) for (long p = goal; ; p = before.get(p)) {
                    users.computeIfAbsent(p, k -> new ArrayList<>()).add(i);
                    // Counted from the NPC's end, so the crumbs stay where they are while the player walks.
                    left.put(p, Math.min(left.get(p), way.size()));
                    way.add(p);
                    if (p == start) break;
                }
                ways.add(way.reversed());
            }
            List<Mark> marks = new ArrayList<>();
            for (int i = 0; i < ways.size(); i++) {
                List<Long> way = ways.get(i);
                for (int j = 0; j < way.size(); j++) {
                    long p = way.get(j);
                    List<Integer> sharing = users.get(p);
                    int n = left.get(p);
                    if (n < 2 || n % EVERY != 0 || sharing.get(n / EVERY % sharing.size()) != i) continue;
                    // Between its neighbors, so corners look round.
                    Vec3 at = middle(p), next = middle(way.get(Math.min(j + 1, way.size() - 1))), last = middle(way.get(Math.max(j - 1, 0)));
                    marks.add(new Mark(new Vec3((at.x * 2 + next.x + last.x) / 4, at.y, (at.z * 2 + next.z + last.z) / 4), color(i)));
                }
            }
            return marks;
        }
    }
}
