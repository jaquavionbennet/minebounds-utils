package mbutils.modules;

import com.mojang.blaze3d.platform.InputConstants;
import mbutils.Module;
import mbutils.Modules;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Other players are not drawn, and clicks land on whatever is behind them. */
public final class HidePlayers extends Module {
    private boolean hiding;

    public HidePlayers() {
        super("Hide players", "Hides other players and lets you click NPCs through them.", false);
        key = InputConstants.getKey("key.keyboard.h");
        // After a hot reload the old instance stays subscribed, but active() is false for it.
        NeoForge.EVENT_BUS.addListener(ExtractLevelRenderStateEvent.class, e -> {
            if (active()) e.getRenderState().entityRenderStates.removeIf(s -> s instanceof AvatarRenderState a && hidden(mc.level.getEntity(a.id)));
        });
        NeoForge.EVENT_BUS.addListener(InputEvent.InteractionKeyMappingTriggered.class, e -> {
            if (active() && mc.hitResult instanceof EntityHitResult hit && hidden(hit.getEntity())) mc.hitResult = behindPlayers();
        });
    }

    @Override
    public void onPress() {
        hiding = !hiding;
        Modules.say(hiding ? "Other players hidden." : "Other players shown.");
    }

    private boolean active() {
        return hiding && enabled && mc.player != null && Modules.get(name) == this && Modules.allowedHere();
    }

    /** Real players only. Fake-player NPCs have no version 4 (online account) UUID. */
    private static boolean hidden(Entity e) {
        return e instanceof Player && e != mc.player && e.getUUID().version() == 4;
    }

    /** LocalPlayer.pick with the same vanilla reach, skipping hidden players. */
    private static HitResult behindPlayers() {
        Entity camera = mc.getCameraEntity();
        double entityReach = mc.player.entityInteractionRange(), blockReach = mc.player.blockInteractionRange();
        Vec3 from = camera.getEyePosition(1), look = camera.getViewVector(1);
        HitResult block = camera.pick(blockReach, 1, false);
        double limit = entityReach * entityReach;
        if (block.getType() != HitResult.Type.MISS) limit = Math.min(limit, block.getLocation().distanceToSqr(from));
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(camera, from, from.add(look.scale(entityReach)),
                camera.getBoundingBox().expandTowards(look.scale(entityReach)).inflate(1), x -> x.isPickable() && !hidden(x), limit);
        return entity != null ? entity : block;
    }
}
