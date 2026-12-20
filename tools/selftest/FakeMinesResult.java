import java.util.*;
import net.minecraft.client.Minecraft;

/** Percentages and names found, and the seconds until the next check. */
public class FakeMinesResult {
    public static Object run(Minecraft mc) throws Exception {
        var m = mbutils.Modules.get("Mine integrity");
        var f = m.getClass().getDeclaredField("mines"); f.setAccessible(true);
        List<String> r = new ArrayList<>();
        for (Object x : (List<?>) f.get(m)) { var l = x.getClass().getDeclaredMethod("left"); l.setAccessible(true); var t = m.getClass().getDeclaredMethod("title", x.getClass()); t.setAccessible(true); r.add(l.invoke(x) + "% " + t.invoke(m, x)); }
        Collections.sort(r);
        var next = m.getClass().getDeclaredField("next"); next.setAccessible(true);
        var f2 = m.getClass().getDeclaredField("timers"); f2.setAccessible(true);
        for (Object x : ((Map<?, ?>) f2.get(m)).values()) {
            var what = x.getClass().getDeclaredMethod("what"); what.setAccessible(true); var end = x.getClass().getDeclaredMethod("end"); end.setAccessible(true);
            long left = (long) end.invoke(x) - System.currentTimeMillis();
            var time = m.getClass().getDeclaredMethod("time", long.class); time.setAccessible(true);
            r.add(what.invoke(x) + " " + time.invoke(null, 3725L) + " " + time.invoke(null, 61L) + " " + (left > 3_600_000 && left <= 3_725_000));
        }
        return r + " next " + (next.getLong(m) - System.currentTimeMillis() > 50_000 ? "in a minute" : "soon");
    }
}
