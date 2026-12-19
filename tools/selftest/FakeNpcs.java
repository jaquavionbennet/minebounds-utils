import java.lang.reflect.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.Vec3;

/** A stone floor in the sky with a wall across it. NPCs behind its only gap, up some steps, and on a pillar nobody can reach. */
public class FakeNpcs {
    static BlockPos at;
    static Field field(String n) throws Exception { Field f = mbutils.Modules.get("NPC trails").getClass().getDeclaredField(n); f.setAccessible(true); return f; }
    public static Object run(Minecraft mc) throws Exception {
        at = mc.player.blockPosition().atY(220);
        field("center").set(null, Vec3.atCenterOf(at));
        ((List<?>) field("npcs").get(null)).clear();
        var server = mc.getSingleplayerServer();
        server.submit(() -> {
            var l = server.overworld();
            for (int x = -5; x <= 25; x++) for (int z = -10; z <= 10; z++) {
                l.setBlock(at.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 18);
                if (x == 10 && z != 8) for (int y = 0; y < 3; y++) l.setBlock(at.offset(x, y, z), Blocks.STONE.defaultBlockState(), 18);
            }
            for (int i = 0; i < 4; i++) for (int y = 0; y <= i; y++) l.setBlock(at.offset(2 + i, y, -8), Blocks.STONE.defaultBlockState(), 18);
            for (int y = 0; y < 8; y++) l.setBlock(at.offset(-4, y, -4), Blocks.STONE.defaultBlockState(), 18);
            String[][] npcs = {{"18 2.1 -5", "Alice", "Pet Trainer"}, {"5 6.1 -8", "Bob", "Tailor"}, {"-4 10.1 -4", "Carl", "Ghost"}, {"3 2 3", "Dog Lv 5", "||||| 61%"}};
            for (String[] n : npcs) {
                String[] p = n[0].split(" ");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), String.format(Locale.ROOT, "summon text_display %.1f %.1f %.1f {text:{text:\"%s\\n%s\"}}",
                        at.getX() + Integer.parseInt(p[0]) + 0.5, at.getY() + Double.parseDouble(p[1]), at.getZ() + Integer.parseInt(p[2]) + 0.5, n[1], n[2]));
            }
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tp @a " + (at.getX() + 0.5) + " " + at.getY() + " " + (at.getZ() + 0.5) + " -90 25");
        });
        return "ok";
    }
}
