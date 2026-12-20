package mbutils.modules;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Queue;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.TerrainParticle;

/**
 * No crumbs from blocks, mostly for enchants that break a lot of them at once. New particles wait in a list until the next tick;
 * that list is swapped for one that doesn't take these.
 */
public final class BlockParticles extends Module {
    /** There while they're off, so that it lasts after a restart. */
    private static final Path OFF = FabricLoader.getInstance().getConfigDir().resolve("mbutils-no-block-particles");
    private boolean off = Files.exists(OFF);

    public BlockParticles() {
        super("Block particles", "Press the key to switch the particles of breaking blocks off or on.", false);
        key = InputConstants.getKey("key.keyboard.v");
    }

    @Override
    public void onPress() {
        off = !off;
        try {
            if (off) Files.writeString(OFF, "");
            else Files.deleteIfExists(OFF);
        } catch (IOException e) {
            MbUtils.LOG.error("Can't save {}", OFF, e);
        }
        Modules.say(off ? "Block particles off." : "Block particles on.");
    }

    @Override
    @SuppressWarnings("unchecked")
    public void onTick() {
        try {
            Field f = ParticleEngine.class.getDeclaredField("particlesToAdd");
            f.setAccessible(true);
            Queue<Particle> now = (Queue<Particle>) f.get(mc.particleEngine);
            if (!(now instanceof Filter)) f.set(mc.particleEngine, new Filter(now));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class Filter extends ArrayDeque<Particle> {
        Filter(Queue<Particle> old) {
            super(old);
        }

        @Override
        public boolean add(Particle p) {
            // Also the dust of running and landing: the game makes it from the same particles.
            return !(p instanceof TerrainParticle && Modules.get("Block particles") instanceof BlockParticles m && m.off && m.enabled && Modules.allowedHere()) && super.add(p);
        }
    }
}
