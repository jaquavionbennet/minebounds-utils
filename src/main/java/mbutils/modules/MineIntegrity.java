package mbutils.modules;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import mbutils.event.RenderHudEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.waypoints.TrackedWaypoint;

/**
 * How much of each mine in render distance is left. A mine is a pit with a floor and walls of one kind of note block,
 * open at the top. Checked once a minute, away from the game's own thread so there's no stutter.
 */
public final class MineIntegrity extends Module {
    private static final long EVERY_MS = 60_000, AFTER_JOINING_MS = 10_000;
    /** Walls can have openings at the bottom, so they may start this far above the floor. */
    private static final int OPENING = 20;
    private static final int MIN_FLOOR = 50, SHOWN = 6;
    /** The labels above the pits are written with the server's own letters: A to Z, then 0 to 9. */
    private static final char FONT_A = '\uAA69', FONT_0 = FONT_A + 26;
    private static final Pattern LABEL = Pattern.compile("^MINE\\W*(\\d+)$");
    /** Some mines are only open for a while. Their sign has the name in one line, and "OPEN FOR: 19:01" in the last. */
    private static final Pattern TIMER = Pattern.compile("([A-Z][A-Z ]*): ((?:\\d+:)?\\d+:\\d\\d)$");

    /** A mine's box, floor and wall top included, and the percentage of the space inside that still has blocks. */
    record Mine(int left, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, Set<String> blocks) {
        boolean contains(Vec3 p) {
            return p.x >= minX && p.x < maxX + 1 && p.z >= minZ && p.z < maxZ + 1 && p.y >= minY && p.y < maxY + 2;
        }

        long corner() {
            return BlockPos.asLong(minX, minY, minZ);
        }

        double x() {
            return (minX + maxX + 1) / 2.0;
        }

        double z() {
            return (minZ + maxZ + 1) / 2.0;
        }

        double distance(Vec3 p) {
            return Math.hypot(x() - p.x, z() - p.z);
        }
    }

    /** The numbers on the labels, by the corner of their pit. Kept, because labels are only sent when the player is near. */
    private final Map<Long, String> numbers = new HashMap<>();
    private final Map<Long, Letter> letters = new HashMap<>();
    private record Letter(String letter, double distance) {}
    /** What the signs of timed mines say, also by corner. They count on here when the sign is out of view. */
    private final Map<Long, Timer> timers = new HashMap<>();
    private record Timer(String name, String what, long end) {}

    private static final java.nio.file.Path FILE = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("mbutils-mines.json");
    /** The blocks seen in each mine the player has found, by its letter. Kept, for treasure maps that ask for a block. */
    static Map<String, Set<String>> blocks = new TreeMap<>();

    private volatile List<Mine> mines = List.of();
    private volatile long checkedAt;
    private long next;
    private ClientLevel level;

    public MineIntegrity() {
        super("Mine integrity", "Shows how much is left of the mines around you. Checked once a minute.", false);
        try {
            if (java.nio.file.Files.exists(FILE)) blocks = new com.google.gson.Gson().fromJson(java.nio.file.Files.readString(FILE), new com.google.gson.reflect.TypeToken<TreeMap<String, TreeSet<String>>>() {}.getType());
        } catch (java.io.IOException | RuntimeException e) {
            MbUtils.LOG.error("Could not read {}", FILE, e);
        }
        if (blocks == null) blocks = new TreeMap<>();
        MbUtils.listen(RenderHudEvent.Post.class, e -> {
            if (Modules.get(name) != this || !enabled || mc.player == null || mc.level != level || !Modules.allowedHere()) return;
            Vec3 me = mc.player.position();
            int y = 4;
            for (Mine m : mines.stream().sorted(Comparator.comparing((Mine m) -> !m.contains(me)).thenComparingDouble(m -> m.distance(me))).limit(SHOWN).toList()) {
                String where = m.contains(me) ? "you're here" : (int) m.distance(me) + "m " + MapFinder.way(m.x(), m.z(), me, mc.player.getYRot());
                String left = m.left + "% ";
                // Red when empty, green when full.
                e.getGuiGraphics().text(mc.font, left, 4, y, 0xFF000000 | Mth.hsvToRgb(m.left / 300f, 0.7f, 1), true);
                int x = 4 + mc.font.width("100% ");
                String text = title(m) + "  " + where;
                e.getGuiGraphics().text(mc.font, text, x, y, 0xFFFFFFFF, true);
                Timer timer = timers.get(m.corner());
                long seconds = timer == null ? 0 : Math.ceilDiv(timer.end - System.currentTimeMillis(), 1000);
                if (seconds > 0) e.getGuiGraphics().text(mc.font, timer.what + " " + time(seconds), x + mc.font.width(text + "  "), y, seconds <= 60 ? 0xFFFF6B6B : 0xFFFFD36B, true);
                y += 11;
            }
            if (y > 4) e.getGuiGraphics().text(mc.font, "checked " + (System.currentTimeMillis() - checkedAt) / 1000 + "s ago", 4, y, 0xFFAAAAAA, true);
        });
    }

    /** The letter of the mine the player is in, or else of the nearest one on the map, or null. */
    Character letterHere() {
        Vec3 me = mc.player.position();
        return mines.stream().filter(m -> m.contains(me)).map(this::title).filter(t -> t.matches("Mine [A-Z].*")).map(t -> t.charAt(5)).findFirst()
                .orElseGet(() -> MapFinder.places.stream().filter(MapFinder.Place::mine).filter(p -> MapFinder.distance(p, me) < 75)
                        .min(Comparator.comparingInt(p -> MapFinder.distance(p, me))).map(p -> p.title().charAt(5)).orElse(null));
    }

    /** Like "Mine G 2": the letter from the locator bar, or else from /worldmap, and the number on the pit's label. */
    private String title(Mine m) {
        if (timers.get(m.corner()) instanceof Timer t) return t.name;
        Letter letter = letters.get(m.corner());
        String mine = letter != null ? "Mine " + letter.letter : MapFinder.places.stream().filter(p -> p.mine() || p.label != null).filter(p -> Math.hypot(p.x - m.x(), p.z - m.z()) < 75)
                .min(Comparator.comparingDouble(p -> Math.hypot(p.x - m.x(), p.z - m.z()))).map(MapFinder.Place::title).orElse("Mine");
        return (mine + " " + numbers.getOrDefault(m.corner(), "")).strip();
    }

    /** Gives each mine the nearest letter on the locator bar. The server only sends nearby ones, so a nearer one can still turn up. */
    private void readLetters(List<Mine> found) {
        mc.player.connection.getWaypointManager().forEachWaypoint(mc.player, w -> {
            String style = w.icon().style.identifier().getPath();
            if (style.length() != 1 || !(position(w) instanceof Vec3i at)) return;
            for (Mine m : found) {
                double d = Math.hypot(at.getX() - m.x(), at.getZ() - m.z());
                if (d < 150) letters.merge(m.corner(), new Letter(style.toUpperCase(Locale.ROOT), d), (a, b) -> a.distance <= b.distance ? a : b);
            }
        });
    }

    /** Only some waypoints have an exact position; the others are just a direction. */
    private static Vec3i position(TrackedWaypoint w) {
        try {
            var f = w.getClass().getDeclaredField("vector");
            f.setAccessible(true);
            return (Vec3i) f.get(w);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** Reads the labels above the pits that are in view of the server's entity range. */
    private void readLabels(List<Mine> found) {
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof Display.TextDisplay t) || t.textRenderState() == null) continue;
            StringBuilder plain = new StringBuilder();
            for (char c : t.textRenderState().text().getString().toCharArray())
                plain.append(c >= FONT_A && c < FONT_0 ? (char) ('A' + c - FONT_A) : c >= FONT_0 && c < FONT_0 + 10 ? (char) ('0' + c - FONT_0) : ' ');
            Matcher label = LABEL.matcher(plain.toString().strip());
            if (!label.find()) continue;
            found.stream().filter(m -> e.getX() > m.minX - 5 && e.getX() < m.maxX + 6 && e.getZ() > m.minZ - 5 && e.getZ() < m.maxZ + 6)
                    .min(Comparator.comparingDouble(m -> m.distance(e.position()))).ifPresent(m -> numbers.put(m.corner(), label.group(1)));
        }
    }

    private void readTimers() {
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof Display.TextDisplay t) || t.textRenderState() == null) continue;
            String text = t.textRenderState().text().getString();
            Matcher timer = TIMER.matcher(text);
            String name = text.lines().map(l -> AutoUpgrade.visible(l).strip()).filter(l -> l.matches("[A-Za-z][A-Za-z' -]+")).findFirst().orElse(null);
            if (name == null || !timer.find()) continue;
            long seconds = 0;
            for (String part : timer.group(2).split(":")) seconds = seconds * 60 + Long.parseLong(part);
            long end = System.currentTimeMillis() + seconds * 1000;
            Timer now = new Timer(name, timer.group(1).toLowerCase(Locale.ROOT), end);
            mines.stream().filter(m -> e.getX() > m.minX && e.getX() < m.maxX + 1 && e.getZ() > m.minZ && e.getZ() < m.maxZ + 1).min(Comparator.comparingDouble(m -> m.distance(e.position())))
                    // The sign is up to a second behind. Keeping the old end while it still fits stops the time from jumping.
                    .ifPresent(m -> timers.merge(m.corner(), now, (a, b) -> a.what.equals(b.what) && Math.abs(a.end - b.end) < 2000 ? a : b));
        }
    }

    static String time(long seconds) {
        return seconds >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60) : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    @Override
    public void onTick() {
        long now = System.currentTimeMillis();
        if (level != mc.level) {
            level = mc.level;
            mines = List.of();
            numbers.clear();
            letters.clear();
            timers.clear();
            next = now + AFTER_JOINING_MS; // The chunks are still coming in.
        }
        if (mc.player.tickCount % 20 == 0 && Modules.allowedHere()) readTimers();
        if (now < next || !Modules.allowedHere()) return;
        next = now + EVERY_MS;
        Long2ObjectMap<LevelChunk> chunks = new Long2ObjectOpenHashMap<>();
        ChunkPos at = mc.player.chunkPosition();
        int r = mc.options.getEffectiveRenderDistance();
        for (int x = at.x() - r; x <= at.x() + r; x++) {
            for (int z = at.z() - r; z <= at.z() + r; z++) {
                LevelChunk c = level.getChunkSource().getChunk(x, z, false);
                if (c != null) chunks.put(key(x, z), c);
            }
        }
        ClientLevel checked = level;
        CompletableFuture.supplyAsync(() -> find(chunks)).whenCompleteAsync((found, error) -> {
            // Reading chunks while the game changes them can fail. The next check tries again.
            if (error != null) MbUtils.LOG.warn("Mine check failed", error);
            else if (checked == level) {
                mines = found;
                readLabels(found);
                readLetters(found);
                checkedAt = System.currentTimeMillis();
                remember(found);
            }
        }, mc);
    }

    /** Adds what is in each mine with a letter to {@link #blocks}. Mines are refilled with the same mix, so this only grows. */
    private void remember(List<Mine> found) {
        boolean changed = false;
        for (Mine m : found) {
            String title = title(m);
            if (title.matches("Mine [A-Z]( .*)?")) changed |= blocks.computeIfAbsent(title.substring(5, 6), k -> new TreeSet<>()).addAll(m.blocks);
        }
        if (!changed) return;
        try {
            java.nio.file.Files.writeString(FILE, new com.google.gson.Gson().toJson(blocks));
        } catch (java.io.IOException e) {
            MbUtils.LOG.error("Could not save {}", FILE, e);
        }
    }

    private static long key(int chunkX, int chunkZ) {
        return (long) chunkX << 32 | chunkZ & 0xFFFFFFFFL;
    }

    private static List<Mine> find(Long2ObjectMap<LevelChunk> chunks) {
        Map<BlockState, LongOpenHashSet> noteBlocks = new HashMap<>();
        for (LevelChunk c : chunks.values()) {
            for (int i = 0; i < c.getSections().length; i++) {
                var s = c.getSections()[i];
                if (s.hasOnlyAir() || !s.maybeHas(b -> b.is(Blocks.NOTE_BLOCK))) continue;
                int x = c.getPos().getMinBlockX(), y = c.getSectionYFromSectionIndex(i) << 4, z = c.getPos().getMinBlockZ();
                for (int j = 0; j < 4096; j++) {
                    BlockState b = s.getBlockState(j & 15, j >> 8, j >> 4 & 15);
                    if (b.is(Blocks.NOTE_BLOCK)) noteBlocks.computeIfAbsent(b, k -> new LongOpenHashSet()).add(BlockPos.asLong(x + (j & 15), y + (j >> 8), z + (j >> 4 & 15)));
                }
            }
        }
        List<Mine> found = new ArrayList<>();
        for (LongOpenHashSet same : noteBlocks.values()) {
            // Anything without the same note block above it can be a floor, at any depth: pits can share a wall.
            LongOpenHashSet floor = new LongOpenHashSet();
            for (long p : same) if (wall(same, p) == NO_WALL) floor.add(p);
            // Drop what can be reached from outside, wall tops too. A wall corner of another block costs one column; a real gap,
            // or a part that isn't loaded, costs the whole mine.
            LongArrayList outside = new LongArrayList();
            for (long p : floor) {
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    long n = BlockPos.offset(p, d);
                    if (!floor.contains(n) && wall(same, n) == NO_WALL) outside.add(p);
                }
            }
            while (!outside.isEmpty()) {
                long p = outside.removeLong(outside.size() - 1);
                if (floor.remove(p)) for (Direction d : Direction.Plane.HORIZONTAL) outside.add(BlockPos.offset(p, d));
            }
            while (!floor.isEmpty()) {
                LongArrayList pit = new LongArrayList();
                pit.add(floor.iterator().nextLong());
                floor.remove(pit.getLong(0));
                for (int i = 0; i < pit.size(); i++) {
                    for (Direction d : Direction.Plane.HORIZONTAL) {
                        long n = BlockPos.offset(pit.getLong(i), d);
                        if (floor.remove(n)) pit.add(n);
                    }
                }
                Mine m = pit.size() < MIN_FLOOR ? null : measure(chunks, same, pit);
                if (m != null) found.add(m);
            }
        }
        return found;
    }

    private static final long NO_WALL = Long.MIN_VALUE;

    /** The lowest wall block in the column above this floor position. */
    private static long wall(LongOpenHashSet same, long p) {
        for (int i = 1; i <= OPENING; i++) {
            long up = BlockPos.offset(p, 0, i, 0);
            if (same.contains(up)) return up;
        }
        return NO_WALL;
    }

    /** The mine above this floor, or null if it's only scenery. */
    private static Mine measure(Long2ObjectMap<LevelChunk> chunks, LongOpenHashSet same, LongArrayList floor) {
        int minX = Integer.MAX_VALUE, minZ = minX, maxX = Integer.MIN_VALUE, maxZ = maxX, minY = BlockPos.getY(floor.getLong(0));
        // The walls end where most of them do: a wall shared with another pit can be higher, and an entrance lower.
        Map<Integer, Integer> tops = new HashMap<>();
        for (long p : floor) {
            minX = Math.min(minX, BlockPos.getX(p) - 1);
            maxX = Math.max(maxX, BlockPos.getX(p) + 1);
            minZ = Math.min(minZ, BlockPos.getZ(p) - 1);
            maxZ = Math.max(maxZ, BlockPos.getZ(p) + 1);
            for (Direction d : Direction.Plane.HORIZONTAL) {
                long wall = wall(same, BlockPos.offset(p, d));
                if (wall == NO_WALL) continue;
                while (same.contains(BlockPos.offset(wall, Direction.UP))) wall = BlockPos.offset(wall, Direction.UP);
                tops.merge(BlockPos.getY(wall), 1, Integer::sum);
            }
        }
        int maxY = tops.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
        long solid = 0, scenery = 0;
        Set<String> kinds = new TreeSet<>();
        for (long p : floor) {
            int x = BlockPos.getX(p), z = BlockPos.getZ(p);
            LevelChunk c = chunks.get(key(x >> 4, z >> 4));
            for (int y = minY + 1; y <= maxY; y++) {
                BlockState b = c.getSections()[c.getSectionIndex(y)].getBlockState(x & 15, y & 15, z & 15);
                // The server lights mined out space with invisible light blocks.
                if (b.isAir() || b.is(Blocks.LIGHT)) continue;
                solid++;
                if (b.is(Blocks.NOTE_BLOCK)) scenery++;
                else kinds.add(BuiltInRegistries.BLOCK.getKey(b.getBlock()).getPath());
            }
        }
        // Some pits are pools of one more kind of note block, which nobody mines.
        if (scenery * 2 > solid) return null;
        long space = (long) floor.size() * (maxY - minY);
        return new Mine((int) Math.round(100.0 * solid / space), minX, minY, minZ, maxX, maxY, maxZ, kinds);
    }
}
