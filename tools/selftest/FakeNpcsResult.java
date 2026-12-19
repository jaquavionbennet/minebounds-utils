import java.lang.reflect.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** The NPCs learned, the name tags, and whether the crumbs keep to the ground and pass the wall only at its gap. */
public class FakeNpcsResult {
    static Object get(Object o, String n) throws Exception { Method m = o.getClass().getDeclaredMethod(n); m.setAccessible(true); return m.invoke(o); }
    public static Object run(Minecraft mc) throws Exception {
        var m = mbutils.Modules.get("NPC trails");
        Field f = m.getClass().getDeclaredField("npcs"), g = m.getClass().getDeclaredField("marks"), c = m.getClass().getDeclaredField("center");
        f.setAccessible(true); g.setAccessible(true); c.setAccessible(true);
        Vec3 at = (Vec3) c.get(null);
        TreeSet<String> known = new TreeSet<>(), tags = new TreeSet<>();
        for (Object n : (List<?>) f.get(null)) known.add((String) get(n, "title"));
        Map<Object, Integer> crumbs = new HashMap<>();
        boolean good = true, gap = false, steps = false;
        for (Object k : (List<?>) g.get(m)) {
            Vec3 p = ((Vec3) get(k, "at")).subtract(at);
            if (get(k, "text") != null) { tags.add((String) get(k, "text")); continue; }
            crumbs.merge(get(k, "color"), 1, Integer::sum);
            // The floor is half a block below the center.
            if (Math.abs(p.x - 10) < 0.6) good &= Math.abs(p.z - 8) < 1.1;
            gap |= p.x > 10.6;
            steps |= p.y > 0.4;
        }
        return "known " + known + " tags " + tags + " trails " + crumbs.size() + " ok " + good + " past the wall " + gap + " steps " + steps;
    }
}
