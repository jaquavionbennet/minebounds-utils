import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.*;

/** What display entities sit on players, and where exactly. */
public class Attached {
    public static Object run(Minecraft mc) {
        StringBuilder out = new StringBuilder();
        for (AbstractClientPlayer p : mc.level.players())
            for (Entity x : mc.level.getEntities(p, p.getBoundingBox().inflate(0.6, 1.5, 0.6), e -> !(e instanceof AbstractClientPlayer)))
                out.append(p.getPlainTextName()).append(" moving=").append(p.getDeltaMovement().horizontalDistance() > 0.01 || p.xo != p.getX()).append(" <- ").append(x.getType().toShortString()).append("#").append(x.getId())
                   .append(" offset=").append(x.position().subtract(p.position())).append(" vehicle=").append(x.getVehicle())
                   .append(" riders=").append(x.getPassengers().size()).append(" age=").append(x.tickCount).append("/").append(p.tickCount)
                   .append(x instanceof Display.ItemDisplay d && d.itemRenderState() != null ? " item=" + d.itemRenderState().itemStack() + " " + d.itemRenderState().itemStack().get(net.minecraft.core.component.DataComponents.ITEM_MODEL) : "").append("\n");
        return out.toString();
    }
}
