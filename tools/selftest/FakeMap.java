import java.lang.reflect.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** A pretend /worldmap: mine C undiscovered, then discovered; a hovered camp; an icon seen only once. */
public class FakeMap {
    static int tick, id = 800000;
    static final List<Entity> all = new ArrayList<>();

    static <T extends Entity> T add(Minecraft mc, T e, Vec3 at) {
        e.setId(id++); e.setPos(at); e.setOldPosAndRot(); mc.level.addEntity(e); all.add(e); return e;
    }
    static Display.TextDisplay text(Minecraft mc, String s, Vec3 at) throws Exception {
        var t = new Display.TextDisplay(EntityTypes.TEXT_DISPLAY, mc.level);
        Method m = Display.TextDisplay.class.getDeclaredMethod("setText", Component.class); m.setAccessible(true); m.invoke(t, Component.literal(s));
        return add(mc, t, at);
    }
    static Vec3 icon(Vec3 cam, double x, double z) { return new Vec3(cam.x + (x - cam.x) * 3 / 52, cam.y - 12, cam.z + (z - cam.z) * 3 / 52); }

    static Object module() { return mbutils.Modules.get("Map finder"); }
    static List<?> places() throws Exception {
        Field f = module().getClass().getDeclaredField("places"); f.setAccessible(true); return (List<?>) f.get(null);
    }
    static Object get(Object o, String n) throws Exception { Field f = o.getClass().getDeclaredField(n); f.setAccessible(true); return f.get(o); }
    static String near(double x, double z) throws Exception {
        List<String> r = new ArrayList<>();
        for (Object p : places()) if (Math.hypot((int) get(p, "x") - x, (int) get(p, "z") - z) < 30) r.add(get(p, "icon") + ":" + get(p, "name") + "@" + (int) (Math.hypot((int) get(p, "x") - x, (int) get(p, "z") - z) / 2)); // Where the player stands decides how a block is rounded.
        return r.toString();
    }

    public static Object run(Minecraft mc) {
        System.setProperty("mbutils.map", "running");
        StringBuilder log = new StringBuilder();
        Vec3 cam = mc.player.position().add(0, 40, 0);
        double ox = cam.x - 5000, oz = cam.z - 5000;
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, e -> {
            try {
                switch (tick++) {
                    case 0 -> {
                        var cloud = add(mc, new AreaEffectCloud(EntityTypes.AREA_EFFECT_CLOUD, mc.level), new Vec3(ox + 5100, 64, oz + 5050));
                        var stone = add(mc, new Interaction(EntityTypes.INTERACTION, mc.level), new Vec3(ox + 5100, 64, oz + 5050));
                        stone.startRiding(cloud, true, false);
                        var camera = add(mc, new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, mc.level), cam);
                        mc.setCameraEntity(camera);
                        mc.player.setActivePostEffects(List.of(Identifier.parse("minebounds:worldmap_test")));
                        text(mc, "?", icon(cam, ox + 5100, oz + 5050));
                        text(mc, "\uAAAD", icon(cam, ox + 5010, oz + 5005));
                        text(mc, "\uAAAD Bear Cave\nBlack Bear Lv 12\nCLICK", icon(cam, ox + 5012, oz + 5000));
                        text(mc, "\uAAAD", cam.add(3, 24, 3)); // parked
                    }
                    case 41 -> text(mc, "\uAAB5", icon(cam, ox + 4900, oz + 4900));
                    case 46 -> all.removeLast().discard();
                    case 60 -> { log.append("first ").append(near(ox + 5100, oz + 5050)).append(near(ox + 5010, oz + 5005)).append(near(ox + 4900, oz + 4900)).append(near(ox + 5052, oz + 5052)); all.get(3).discard(); text(mc, "\uA8F2", icon(cam, ox + 5100, oz + 5050)); }
                    case 100 -> {
                        log.append("\ndiscovered ").append(near(ox + 5100, oz + 5050));
                        mc.setCameraEntity(mc.player); mc.player.setActivePostEffects(List.of());
                    }
                    case 105 -> {
                        log.append("\nsaved ").append(java.nio.file.Files.readString(java.nio.file.Path.of("config/mbutils-places.json")).contains("Bear Cave"));
                        all.forEach(Entity::discard);
                        System.setProperty("mbutils.map", log.toString());
                    }
                    default -> {}
                }
            } catch (Exception x) { System.setProperty("mbutils.map", "failed " + x); x.printStackTrace(); tick = 1000; }
        });
        return "started";
    }
}
