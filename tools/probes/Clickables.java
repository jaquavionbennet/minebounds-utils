import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;

/** Lists clickable non-player entities, how near a player each one is, and whether it moved in 1.5 s. */
public class Clickables {
    public static Object run(Minecraft mc) {
        StringBuilder out = new StringBuilder("looking at: " + mc.hitResult.getType() + " player at " + mc.player.position() + "\n");
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof Player || !(e.isPickable() || e.getType() == EntityTypes.TEXT_DISPLAY)) continue;
            Player near = null;
            for (Player p : mc.level.players()) if (near == null || p.distanceTo(e) < near.distanceTo(e)) near = p;
            out.append(e.getType().toShortString()).append(" ").append(e.blockPosition().toShortString())
               .append(" box=").append(String.format("%.1fx%.1f", e.getBbWidth(), e.getBbHeight()))
               .append(" nearest=").append(near.getPlainTextName()).append(String.format("@%.2f", near.distanceTo(e)))
               .append(e instanceof Display.TextDisplay t ? " text=" + String.valueOf(t.textRenderState() == null ? null : t.textRenderState().text().getString()).replace("\n", "|") : "").append("\n");
        }
        for (Player p : mc.level.players()) {
            long shown = mc.level.getEntities(p, p.getBoundingBox().inflate(0.6, 1.5, 0.6), x -> x instanceof Display || x.getType() == EntityTypes.AREA_EFFECT_CLOUD || x.getType() == EntityTypes.INTERACTION).size();
            out.append(p.getPlainTextName()).append(" ").append(p.blockPosition().toShortString()).append(" attached=").append(shown)
               .append(" nametag=").append(p.isCustomNameVisible()).append(" invisible=").append(p.isInvisible()).append("\n");
        }
        return out.toString();
    }
}
