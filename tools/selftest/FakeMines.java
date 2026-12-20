import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** Builds pits around the player: two that share a wall, one part mined, one with a gap in its wall, one filled with note blocks, and one empty. */
public class FakeMines {
    static void pit(net.minecraft.server.level.ServerLevel l, BlockPos at, BlockState fill, int height, int fullLayers, boolean gap) {
        BlockState wall = Blocks.NOTE_BLOCK.defaultBlockState().setValue(NoteBlock.NOTE, 4);
        // 10 x 10 inside
        for (int x = 0; x < 12; x++) for (int z = 0; z < 12; z++) for (int y = 0; y <= height; y++) {
            boolean edge = x == 0 || z == 0 || x == 11 || z == 11;
            BlockState b = y == 0 || edge ? wall : y <= fullLayers ? fill : y == height ? Blocks.LIGHT.defaultBlockState() : Blocks.AIR.defaultBlockState();
            if (x == 0 && z == 0 && y > 0) b = Blocks.STONE.defaultBlockState(); // One corner is something else, as in a real mine.
            if (z == 0 && x > 3 && x < 8 && y > 0 && y < 6) b = Blocks.STONE.defaultBlockState(); // An opening at the bottom, as at Mine H.
            if (gap && x == 0 && z == 5 && y > 0) b = Blocks.AIR.defaultBlockState();
            l.setBlock(at.offset(x, y, z), b, 18); // No shape updates: they would change the instrument.
        }
    }
    public static Object run(Minecraft mc) throws Exception {
        BlockPos at = mc.player.blockPosition().atY(150);
        mc.getSingleplayerServer().submit(() -> {
            var l = mc.getSingleplayerServer().overworld();
            pit(l, at.offset(20, 0, 0), Blocks.STONE.defaultBlockState(), 10, 3, false);
            pit(l, at.offset(-32, 0, 0), Blocks.STONE.defaultBlockState(), 10, 5, true);
            pit(l, at.offset(0, 0, 20), Blocks.NOTE_BLOCK.defaultBlockState().setValue(NoteBlock.NOTE, 9), 10, 9, false);
            pit(l, at.offset(0, 0, -32), Blocks.STONE.defaultBlockState(), 10, 0, false);
            // Two that share a wall, one deeper, the first with a label.
            pit(l, at.offset(31, -4, 20), Blocks.STONE.defaultBlockState(), 14, 7, false);
            pit(l, at.offset(20, 0, 20), Blocks.STONE.defaultBlockState(), 10, 2, false);
            mc.getSingleplayerServer().getCommands().performPrefixedCommand(mc.getSingleplayerServer().createCommandSourceStack(), // A timed one.
                    "summon text_display " + (at.getX() + 5) + " 165 " + (at.getZ() - 27) + " {Tags:[\"timed\"],text:{text:\"\uE103\uE102\uAAA5\nOld Man's Grotto\n\u0280\u1D07: 1\nOPEN FOR: 1:02:05\"}}");
            mc.getSingleplayerServer().getCommands().performPrefixedCommand(mc.getSingleplayerServer().createCommandSourceStack(),
                    "summon text_display " + (at.getX() + 25) + " 165 " + (at.getZ() + 25) + " {text:{text:\"\uAA75\uAA71\uAA76\uAA6D\uAA90\uAA85\"}}");
        });
        var icon = new net.minecraft.world.waypoints.Waypoint.Icon();
        icon.style = net.minecraft.resources.ResourceKey.create(net.minecraft.world.waypoints.WaypointStyleAssets.ROOT_ID, net.minecraft.resources.Identifier.parse("minebounds:g"));
        mc.player.connection.getWaypointManager().trackWaypoint(net.minecraft.world.waypoints.TrackedWaypoint.setPosition(new UUID(0, 7), icon, at.offset(60, 0, 0)));
        var m = mbutils.Modules.get("Mine integrity");
        // Check in two seconds, when the blocks have arrived.
        var next = m.getClass().getDeclaredField("next"); next.setAccessible(true); next.setLong(m, System.currentTimeMillis() + 2000);
        return "ok";
    }
}
