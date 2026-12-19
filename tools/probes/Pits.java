import it.unimi.dsi.fastutil.longs.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Pits walled by one note block state: size, whether closed, and how full each layer is. */
public class Pits {
    public static Object run(Minecraft mc) {
        long t0 = System.nanoTime();
        Map<BlockState, LongOpenHashSet> all = new HashMap<>();
        int cx = mc.player.chunkPosition().x(), cz = mc.player.chunkPosition().z(), r = mc.options.getEffectiveRenderDistance();
        for (int x = cx - r; x <= cx + r; x++) for (int z = cz - r; z <= cz + r; z++) {
            var c = mc.level.getChunkSource().getChunk(x, z, false);
            if (c == null) continue;
            for (int i = 0; i < c.getSections().length; i++) {
                var s = c.getSections()[i];
                if (s.hasOnlyAir() || !s.maybeHas(b -> b.is(Blocks.NOTE_BLOCK))) continue;
                int y0 = c.getSectionYFromSectionIndex(i) << 4;
                for (int j = 0; j < 4096; j++) { var b = s.getBlockState(j & 15, j >> 8, j >> 4 & 15); if (b.is(Blocks.NOTE_BLOCK)) all.computeIfAbsent(b, k -> new LongOpenHashSet()).add(BlockPos.asLong((x << 4) + (j & 15), y0 + (j >> 8), (z << 4) + (j >> 4 & 15))); }
            }
        }
        StringBuilder o = new StringBuilder();
        all.forEach((state, cells) -> {
            LongOpenHashSet left = new LongOpenHashSet(cells);
            while (!left.isEmpty()) {
                long s = left.iterator().nextLong(); left.remove(s);
                LongArrayFIFOQueue q = new LongArrayFIFOQueue(); q.enqueue(s);
                LongArrayList group = new LongArrayList(); int lo = 999, hi = -999;
                while (!q.isEmpty()) { long p = q.dequeueLong(); group.add(p); int y = BlockPos.getY(p); lo = Math.min(lo, y); hi = Math.max(hi, y);
                    for (int dx = -1; dx < 2; dx++) for (int dy = -1; dy < 2; dy++) for (int dz = -1; dz < 2; dz++) { long k = BlockPos.offset(p, dx, dy, dz); if (left.remove(k)) q.enqueue(k); } }
                if (group.size() < 300) continue;
                LongOpenHashSet in = new LongOpenHashSet();
                for (long p : group) if (BlockPos.getY(p) == lo && !cells.contains(BlockPos.offset(p, 0, 1, 0))) in.add(p);
                int open = 0;
                for (long p : in) for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { long k = BlockPos.offset(p, d[0], 0, d[1]); if (!in.contains(k) && !cells.contains(BlockPos.offset(k, 0, 1, 0))) open++; }
                BlockPos a = BlockPos.of(group.getLong(0));
                o.append("note ").append(state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.NOTE)).append(" near ").append(a.toShortString()).append(" y ").append(lo).append("..").append(hi).append(" floor ").append(in.size()).append(" open edges ").append(open);
                if (in.size() > 50 && open == 0) {
                    long air = 0, n = 0; StringBuilder l = new StringBuilder();
                    for (int y = lo + 1; y <= hi + 3; y++) { int la = 0; Map<String, Integer> top = new TreeMap<>(); for (long p : in) { var b = mc.level.getBlockState(new BlockPos(BlockPos.getX(p), y, BlockPos.getZ(p))); if (b.isAir()) la++; else top.merge(b.getBlock().getDescriptionId().replace("block.minecraft.", ""), 1, Integer::sum); }
                        if (y <= hi) { air += la; n += in.size(); } if ((y - lo) % 6 == 1 || y >= hi - 4) l.append(" ").append(y).append(":").append(100 - 100 * la / in.size()).append("%").append(y >= hi - 1 ? top : ""); }
                    o.append(" => ").append(100 - 100 * air / n).append("% left; layers").append(l);
                }
                o.append("\n");
            }
        });
        return o + "ms " + (System.nanoTime() - t0) / 1e6;
    }
}
