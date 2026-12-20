import com.mojang.serialization.JsonOps;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.*;
import net.minecraft.network.chat.*;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.body.*;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Looks through the server's leaderboard pages once the player stands still with nothing open, and saves them to mbutils/watch/. Only clicks buttons that turn pages. */
public class GuildMenus {
    /** A command, or a button by its tooltip. */
    static final List<String> STEPS = List.of("/leaderboard", "\u1d04\u029c\u1d00\u0274\u0262\u1d07", "/leaderboard guilds", "\ua731\u1d04\u0280\u1d0f\u029f\u029f \u1d05", "\ua731\u1d04\u0280\u1d0f\u029f\u029f \u1d05", "\u1d00\u029f\u029f \u1d1b\u026a\u1d0d\u1d07", "/guild info");
    static int at = -1, wait, still;
    static net.minecraft.world.phys.Vec3 was;
    static Screen before;
    static boolean done;
    static final StringBuilder o = new StringBuilder();

    public static Object run(Minecraft mc) {
        String r = System.getProperty("mbu.guild");
        if (r != null) { if (!r.equals("running")) System.clearProperty("mbu.guild"); return r; }
        System.setProperty("mbu.guild", "running");
        long until = System.currentTimeMillis() + 100_000;
        mbutils.MbUtils.listen(ClientTickEvent.Post.class, e -> {
            if (done || mc.player == null) return;
            if (at < 0) {
                still = mc.gui.screen() == null && mc.player.position().equals(was) && !mc.options.keyAttack.isDown() ? still + 1 : 0;
                was = mc.player.position();
                if (System.currentTimeMillis() > until) end("never stood still");
                if (still < 60) return;
                mbutils.Modules.say("Reading the leaderboards, about 8 seconds.");
                next(mc);
                return;
            }
            Screen s = mc.gui.screen();
            if (++wait < 60 && (s == null || s == before)) return;
            try {
                if (s == null || s == before) o.append(STEPS.get(at)).append(": nothing new, ").append(s).append("\n");
                else save(mc, s);
            } catch (Exception x) { o.append(STEPS.get(at)).append(": ").append(x).append("\n"); }
            if (at + 1 == STEPS.size()) { if (s != null) { mc.player.closeContainer(); mc.gui.setScreen(null); } end(o.toString()); }
            else next(mc);
        });
        return "waiting for the player to stand still";
    }

    static void end(String what) { done = true; System.setProperty("mbu.guild", what); }

    static void next(Minecraft mc) {
        String step = STEPS.get(++at);
        wait = 0;
        before = mc.gui.screen();
        if (step.startsWith("/")) { mc.player.connection.sendCommand(step.substring(1)); return; }
        try {
            ClickEvent.Custom[] found = {null};
            ((PlainMessage) dialog(before).common().body().get(0)).contents().visit((style, text) -> {
                if (style.getClickEvent() instanceof ClickEvent.Custom c && style.getHoverEvent() instanceof HoverEvent.ShowText(var tip) && tip.getString().contains(step)) found[0] = c;
                return Optional.empty();
            }, Optional.empty(), Style.EMPTY);
            if (found[0] == null) { o.append("no button ").append(step).append("\n"); return; }
            var f = DialogScreen.class.getDeclaredField("connectionAccess"); f.setAccessible(true);
            ((DialogConnectionAccess) f.get(before)).sendCustomAction(found[0].id(), found[0].payload());
        } catch (Exception x) { o.append(step).append(": ").append(x).append("\n"); }
    }

    static Dialog dialog(Screen s) throws Exception { var f = DialogScreen.class.getDeclaredField("dialog"); f.setAccessible(true); return (Dialog) f.get(s); }

    static void save(Minecraft mc, Screen s) throws Exception {
        if (!(s instanceof DialogScreen<?>)) { o.append(STEPS.get(at)).append(": ").append(s.getTitle().getString()).append(" ").append(s.getClass()).append("\n"); return; }
        String json = Dialog.DIRECT_CODEC.encodeStart(mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE), dialog(s)).getOrThrow().toString();
        Path p = mc.gameDirectory.toPath().resolve("mbutils/watch/board-" + at + ".json");
        Files.createDirectories(p.getParent());
        Files.writeString(p, json);
        o.append(p.getFileName()).append(" ").append(STEPS.get(at)).append(" after ").append(wait).append(" ticks\n");
    }
}
