import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.Blocks;

/** Breaks a block with the particles on, off, and on again, with a flame each time. */
public class BreakParticles {
    static int added(Minecraft mc) throws Exception {
        var f = ParticleEngine.class.getDeclaredField("particlesToAdd");
        f.setAccessible(true);
        var q = (Queue<?>) f.get(mc.particleEngine);
        q.clear();
        mc.level.addDestroyBlockEffect(mc.player.blockPosition(), Blocks.STONE.defaultBlockState());
        mc.particleEngine.createParticle(ParticleTypes.FLAME, mc.player.getX(), mc.player.getY(), mc.player.getZ(), 0, 0, 0);
        return q.size();
    }
    public static Object run(Minecraft mc) throws Exception {
        var m = mbutils.Modules.get("Block particles");
        Path file = Path.of("config/mbutils-no-block-particles");
        m.onTick();
        String r = "on " + added(mc);
        m.onPress();
        r += ", off " + added(mc) + " saved " + Files.exists(file);
        var f = m.getClass().getDeclaredField("off");
        f.setAccessible(true);
        r += " and read " + f.get(m.getClass().getConstructor().newInstance());
        m.enabled = false;
        r += ", module disabled " + added(mc);
        m.enabled = true;
        m.onPress();
        return r + ", on " + added(mc) + " saved " + Files.exists(file);
    }
}
