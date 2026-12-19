import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;

/** Lists nearby entities: what is a real player, what is an NPC. */
public class Entities {
    public static Object run(Minecraft mc) {
        StringBuilder out = new StringBuilder();
        Map<String, Integer> players = new TreeMap<>(), others = new TreeMap<>();
        List<String> lines = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof AbstractClientPlayer p) {
                var info = mc.getConnection().getPlayerInfo(p.getUUID());
                String kind = "v" + p.getUUID().version() + " tab=" + (info != null) + " listed=" + mc.getConnection().getListedOnlinePlayers().contains(info)
                        + " ping0=" + (info != null && info.getLatency() == 0) + " passengers=" + !p.getPassengers().isEmpty();
                players.merge(kind, 1, Integer::sum);
                if (p.getUUID().version() != 4 || info == null || info.getLatency() == 0 || players.get(kind) <= 3)
                    lines.add(kind + " name=" + p.getPlainTextName() + " display=" + p.getDisplayName().getString() + " dist=" + (int) p.distanceTo(mc.player)
                            + " riders=" + p.getPassengers().stream().map(x -> x.getType().toShortString()).toList());
            } else others.merge(e.getType().toShortString() + " vehicle=" + (e.getVehicle() == null ? "-" : e.getVehicle().getType().toShortString()) + " pickable=" + e.isPickable(), 1, Integer::sum);
        }
        out.append(players).append('\n').append(others).append('\n');
        lines.stream().limit(60).forEach(l -> out.append(l).append('\n'));
        return out.toString();
    }
}
