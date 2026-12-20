import com.mojang.authlib.GameProfile;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Who a collectible belongs to: A is next to the player, B is the one that was clicked. */
@SuppressWarnings("unchecked")
public class CollectibleOwner {
    static Object m;
    static Field field(String n) throws Exception { Field f = m.getClass().getDeclaredField(n); f.setAccessible(true); return f; }
    static Map<?, ?> claimed() throws Exception { return (Map<?, ?>) field("claimed").get(null); }
    static String show() throws Exception { Map<String, Object> r = new TreeMap<>(); claimed().forEach((k, v) -> r.put(k.toString().substring(0, 1), v)); return r.toString(); }
    public static Object run(Minecraft mc) throws Exception {
        m = mbutils.Modules.get("Collectibles");
        Path file = Path.of("config/mbutils-collectibles.json");
        Constructor<?> c = m.getClass().getClassLoader().loadClass("mbutils.modules.Collectibles$Found").getDeclaredConstructors()[0];
        c.setAccessible(true);
        Vec3 me = mc.player.position();
        Object a = c.newInstance("A", me.add(1, 0.5, 0)), b = c.newInstance("B", me.add(3, 0.5, 0));
        Method label = m.getClass().getDeclaredMethod("label", a.getClass(), boolean.class);
        label.setAccessible(true);
        claimed().clear();
        var other = new RemotePlayer(mc.level, new GameProfile(new UUID(1, 9), "Other"));
        other.setId(910000);
        other.setPos(me.add(2, 0, 0));
        mc.level.addEntity(other);
        label.invoke(m, a, true);
        String r = "crowd " + show();
        mc.level.removeEntity(other.getId(), Entity.RemovalReason.DISCARDED);
        for (int i = 0; i < 19; i++) label.invoke(m, a, true);
        r += "; alone 19 " + show();
        label.invoke(m, a, true);
        for (int i = 0; i < 80; i++) label.invoke(m, a, false); // For good.
        r += "; alone 20 " + show();
        ((Map<String, Boolean>) claimed()).put("A" + claimed().keySet().iterator().next().toString().substring(1), false); // A guess of an old version.
        for (int i = 0; i < 59; i++) label.invoke(m, a, false);
        r += "; bare 59 " + show();
        label.invoke(m, a, false);
        r += "; bare 60 " + show();
        field("all").set(m, List.of(a, b));
        field("aimed").set(m, b);
        field("since").set(m, 5);
        ((mbutils.Module) m).onChat("ꑔ You have already claimed this collectible.");
        r += "; chat " + show();
        claimed().clear();
        field("since").set(m, 500);
        ((mbutils.Module) m).onChat("ꑔ You have already claimed this collectible.");
        r += "; nothing clicked " + show();
        field("since").set(m, 5);
        Object close = c.newInstance("B", me.add(1, 0.5, 0)); // Being next to it without a label doesn't undo that.
        claimed().clear();
        field("aimed").set(m, close);
        ((mbutils.Module) m).onChat("ꑔ You have already claimed this collectible.");
        for (int i = 0; i < 80; i++) label.invoke(m, close, false);
        r += "; stays " + show();
        claimed().clear();
        Files.writeString(file, "[\"A 1 2 3\"]");
        m.getClass().getConstructor().newInstance();
        r += "; old file " + show();
        claimed().clear();
        Files.delete(file);
        return r;
    }
}
