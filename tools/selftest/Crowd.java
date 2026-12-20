import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import com.mojang.authlib.GameProfile;
import java.util.*;
import mbutils.Module;
import mbutils.Modules;
import net.minecraft.client.*;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.*;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;

/** A player stands in front of an NPC. Clicks with players shown, then hidden. Read the result with CrowdResult. */
public class Crowd {
    static int step, drawn;
    static Interaction npc;
    static RemotePlayer real, fake;

    static RemotePlayer spawn(Minecraft mc, UUID id, String name, Vec3 at) {
        RemotePlayer p = new RemotePlayer(mc.level, new GameProfile(id, name));
        p.setId(900000 + name.length());
        p.setPos(at); p.setOldPosAndRot();
        mc.level.addEntity(p);
        return p;
    }

    static String look(Minecraft mc) {
        var r = npc.getLastAttacker() != null ? "attacked " : "";
        return r + (npc.getTarget() != null ? "interacted" : "");
    }

    public static Object run(Minecraft mc) {
        StringBuilder log = new StringBuilder();
        System.setProperty("mbutils.crowd", "running");
        Vec3 me = mc.player.position();
        mc.player.setYRot(0); mc.player.setXRot(0);
        var server = mc.getSingleplayerServer();
        UUID id = mc.player.getUUID();
        server.execute(() -> {
            var sp = server.getPlayerList().getPlayer(id);
            npc = new Interaction(EntityTypes.INTERACTION, sp.level());
            npc.setPos(me.add(0, 1, 2.5));
            sp.level().addFreshEntity(npc);
        });
        real = spawn(mc, UUID.randomUUID(), "Real", me.add(0, 0, 1.2));
        fake = spawn(mc, new UUID(0x2000L, 0x8000000000000001L), "FakeNpc", me.add(1.5, 0, 3));
        Module hide = Modules.get("Hide players");
        LevelExtractionEvents.END_EXTRACTION.register(e ->
            drawn = e.levelState().entityRenderStates.stream().mapToInt(s -> s instanceof AvatarRenderState a ? (a.id == real.getId() ? 1 : a.id == fake.getId() ? 2 : 0) : 0).sum());
        ClientTickEvents.START_CLIENT_TICK.register(e -> {
            switch (step++) {
                case 20, 60 -> KeyMapping.click(KeyMappingHelper.getBoundKeyOf(mc.options.keyUse));
                case 25, 65 -> KeyMapping.click(KeyMappingHelper.getBoundKeyOf(mc.options.keyAttack));
                case 40, 80 -> log.append("drawn=").append(drawn).append(" npc=").append(look(mc)).append(" | ");
                case 45 -> hide.onPress();
                case 85 -> { hide.onPress(); }
                case 95 -> { log.append("after drawn=").append(drawn); real.discard(); fake.discard(); server.execute(npc::discard); System.setProperty("mbutils.crowd", log.toString()); }
                default -> {}
            }
        });
        return "started";
    }
}
