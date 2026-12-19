import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

/** Groups the loaded note blocks (touching, diagonals too) and prints each group's box, states and a slice of what is inside. */
public class NoteBlocks {
    public static Object run(Minecraft mc) {
        long t0 = System.nanoTime();
        Set<BlockPos> all = new HashSet<>();
        Map<String, Integer> states = new TreeMap<>();
        int cx = mc.player.chunkPosition().x(), cz = mc.player.chunkPosition().z(), r = mc.options.getEffectiveRenderDistance(), chunks = 0;
        for (int x = cx - r; x <= cx + r; x++) for (int z = cz - r; z <= cz + r; z++) {
            var c = mc.level.getChunkSource().getChunk(x, z, false);
            if (c == null) continue;
            chunks++;
            for (int i = 0; i < c.getSections().length; i++) {
                var s = c.getSections()[i];
                if (s.hasOnlyAir() || !s.maybeHas(b -> b.is(Blocks.NOTE_BLOCK))) continue;
                int y0 = c.getSectionYFromSectionIndex(i) << 4;
                for (int j = 0; j < 4096; j++) { var b = s.getBlockState(j & 15, j >> 8, j >> 4 & 15); if (b.is(Blocks.NOTE_BLOCK)) { all.add(new BlockPos((x << 4) + (j & 15), y0 + (j >> 8), (z << 4) + (j >> 4 & 15))); } }
            }
        }
        long t1 = System.nanoTime();
        StringBuilder o = new StringBuilder("me " + mc.player.blockPosition().toShortString() + " render " + r + " chunks " + chunks + " note blocks " + all.size() + " scan ms " + (t1 - t0) / 1e6 + "\n");
        Set<BlockPos> left = new HashSet<>(all);
        List<String> groups = new ArrayList<>();
        while (!left.isEmpty()) {
            BlockPos s = left.iterator().next(); left.remove(s);
            Deque<BlockPos> q = new ArrayDeque<>(List.of(s)); int n = 0;
            int[] lo = {s.getX(), s.getY(), s.getZ()}, hi = lo.clone();
            Map<String, Integer> kinds = new TreeMap<>(), ys = new TreeMap<>();
            while (!q.isEmpty()) {
                BlockPos p = q.poll(); n++;
                int[] v = {p.getX(), p.getY(), p.getZ()};
                for (int i = 0; i < 3; i++) { lo[i] = Math.min(lo[i], v[i]); hi[i] = Math.max(hi[i], v[i]); }
                kinds.merge(mc.level.getBlockState(p).toString().replaceAll(".*\\[|\\]", ""), 1, Integer::sum);
                ys.merge(String.format("%04d", p.getY()), 1, Integer::sum);
                for (BlockPos k : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 1, 1))) if (left.remove(k)) q.add(k.immutable());
            }
            groups.add(String.format("%05d", n) + " " + Arrays.toString(lo) + ".." + Arrays.toString(hi) + " kinds " + kinds + (n > 20 ? " y " + ys : ""));
        }
        groups.sort(Comparator.reverseOrder());
        for (String g : groups.subList(0, Math.min(25, groups.size()))) o.append(g.length() > 500 ? g.substring(0, 500) : g).append("\n");
        return o + "groups " + groups.size();
    }
}
