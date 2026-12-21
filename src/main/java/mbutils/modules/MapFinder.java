package mbutils.modules;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import mbutils.event.RenderHudEvent;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.contents.objects.AtlasSprite;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.phys.Vec3;

/**
 * A searchable list of everything the player has seen on the server's /worldmap, with directions to the chosen place.
 * The server only sends icons near the map camera, so they are collected while the player pans and kept in a file.
 * Undiscovered mines stay "?" here too: the server doesn't say which letter they are.
 */
public final class MapFinder extends Module {
    /** Glyphs for the mine letters A to Z follow each other in the server's font. */
    static final char MINE_A = '\uA8F0';
    /** Blocks per map unit at the default zoom. Other zooms fail the waystone check below and are not recorded. */
    private static final double SCALE = 52 / 3.0;
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("mbutils-places.json");
    private static final String[] WAYS = {"ahead", "ahead right", "right", "behind right", "behind", "behind left", "left", "ahead left"};

    static final class Place {
        String icon, name, detail;
        /** The player's own label for an undiscovered mine, "A" to "Z". */
        String label;
        int x, z;

        boolean mine() {
            return icon.charAt(0) >= MINE_A && icon.charAt(0) < MINE_A + 26;
        }

        boolean unknownMine() {
            return icon.equals("?");
        }

        boolean isMine(char letter) {
            return icon.charAt(0) == MINE_A + (letter - 'A') || ("" + letter).equals(label);
        }

        /** The map moves overlapping icons apart, mines by up to about 60 blocks. */
        boolean same(Place o) {
            return icon.equals(o.icon) && near(this, o, unknownMine() ? 60 : mine() ? 200 : 8);
        }

        String title() {
            if (name != null) return name;
            if (label != null) return "Mine " + label + " (your label)";
            return mine() ? "Mine " + (char) ('A' + icon.charAt(0) - MINE_A) : unknownMine() ? "Undiscovered mine" : "No name yet";
        }

        MutableComponent iconText() {
            if (mine()) return mineIcon((char) ('A' + icon.charAt(0) - MINE_A));
            MutableComponent c = Component.literal(icon);
            return unknownMine() ? c : c.withStyle(s -> s.withFont(new FontDescription.Resource(Identifier.parse("nexo:glyphs"))));
        }
    }

    /**
     * A mine's icon from the locator bar. The map sends mines as letters of the server's font, but drawn in that font they
     * are rank badges, one letter off.
     */
    static MutableComponent mineIcon(char letter) {
        String sprite = "hud/locator_bar_dot/" + Character.toLowerCase(letter);
        return Component.object(new AtlasSprite(Identifier.withDefaultNamespace("gui"), Identifier.fromNamespaceAndPath("minebounds", sprite)), Component.literal("" + letter));
    }

    static List<Place> places = new ArrayList<>();
    static Place target;
    /** Where the player really is: the server moves them along with the map camera. */
    static Vec3 here = Vec3.ZERO;

    private Vec3 lastCamera = Vec3.ZERO;
    private int ticks;
    private boolean changed;
    /** New icons and how often they were seen in the same spot: single sightings can be a frame out of step with the camera. */
    private final Map<Place, Integer> unconfirmed = new HashMap<>();

    public MapFinder() {
        super("Map finder", "Instant list of the places you've seen on /worldmap, with search and directions.", false);
        key = InputConstants.getKey("key.keyboard.m");
        try {
            if (Files.exists(FILE)) places = new Gson().fromJson(Files.readString(FILE), new TypeToken<ArrayList<Place>>() {}.getType());
        } catch (IOException | RuntimeException e) {
            MbUtils.LOG.error("Could not read {}", FILE, e);
        }
        MbUtils.listen(RenderHudEvent.Post.class, e -> {
            if (target == null || !enabled || mc.player == null || Modules.get(name) != this || !Modules.allowedHere()) return;
            boolean map = mapOpen();
            Vec3 from = map ? mc.getCameraEntity().position() : here;
            // The map is drawn with north up.
            Component text = target.iconText().append(Component.literal(" " + target.title() + "  " + distance(target, from) + "m " + way(target.x, target.z, from, map ? 180 : mc.player.getYRot()))
                    .withStyle(s -> s.withFont(FontDescription.DEFAULT)));
            e.getGuiGraphics().centeredText(mc.font, text, e.getGuiGraphics().guiWidth() / 2, map ? 30 : 6, 0xFFFFD36B);
        });
    }

    @Override
    public void onPress() {
        mc.gui.setScreen(new MapFinderScreen());
    }

    @Override
    public void onTick() {
        if (!mapOpen()) {
            here = mc.player.position();
            unconfirmed.clear();
            if (changed) save();
            if (target != null && distance(target, here) < 20) {
                Modules.say("You're at " + target.title() + ".");
                target = null;
            }
            return;
        }
        if (++ticks % 5 == 0) record(mc.getCameraEntity().position());
    }

    static boolean mapOpen() {
        return mc.getCameraEntity() != mc.player && mc.player.getActivePostEffects().stream().anyMatch(p -> p.getPath().startsWith("worldmap"));
    }

    private void record(Vec3 camera) {
        List<Place> icons = new ArrayList<>(), labels = new ArrayList<>();
        List<Entity> waystones = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e.getType() == EntityTypes.INTERACTION && e.getVehicle() != null) waystones.add(e);
            Vec3 off = e.position().subtract(camera);
            // Unused icons wait above the camera, out of view.
            if (!(e instanceof Display.TextDisplay t) || t.textRenderState() == null || off.y > 0 || off.y < -30 || off.horizontalDistance() > 80) continue;
            String[] lines = t.textRenderState().text().getString().replaceAll("[\\uE000-\\uF8FF]", "").strip().split("\n");
            if (lines[0].isEmpty()) continue;
            Place p = new Place();
            p.icon = lines[0].substring(0, 1);
            p.x = Mth.floor(camera.x + off.x * SCALE);
            p.z = Mth.floor(camera.z + off.z * SCALE);
            boolean icon = p.unknownMine() || p.icon.charAt(0) >= 0xA000 && p.icon.charAt(0) < 0xAC00;
            if (!icon) continue;
            if (lines[0].length() == 1 && lines.length == 1) {
                icons.add(p);
            } else {
                p.name = (p.mine() ? (char) ('A' + p.icon.charAt(0) - MINE_A) : "") + lines[0].substring(1);
                p.name = p.name.strip();
                p.detail = lines.length > 2 ? lines[1].strip() : null;
                labels.add(p);
            }
        }
        // Mine icons sit on waystones. If none does, the map is zoomed and SCALE is wrong.
        if (icons.stream().noneMatch(p -> (p.mine() || p.unknownMine()) && waystones.stream().anyMatch(w -> distance(p, w.position()) < 12))) return;
        // A label belongs to the icon under the crosshair, in the middle. Labels lag behind while panning fast.
        boolean slow = camera.distanceTo(lastCamera) < 3;
        lastCamera = camera;
        for (Place l : labels) {
            icons.stream().filter(p -> p.icon.equals(l.icon)).min(Comparator.comparingInt(p -> distance(p, camera))).filter(p -> slow && distance(p, camera) < 25).ifPresent(p -> {
                p.name = l.name;
                p.detail = l.detail;
            });
        }
        icons.forEach(this::remember);
    }

    private void remember(Place p) {
        for (Place o : places) {
            if (!o.same(p)) continue;
            if (p.name != null && !p.name.equals(o.name)) {
                o.name = p.name;
                o.detail = p.detail;
                changed = true;
            }
            return;
        }
        Place seen = unconfirmed.keySet().stream().filter(o -> o.icon.equals(p.icon) && near(o, p, 3)).findFirst().orElse(p);
        if (p.name != null) {
            seen.name = p.name;
            seen.detail = p.detail;
        }
        if (unconfirmed.merge(seen, 1, Integer::sum) < 4) return;
        unconfirmed.remove(seen);
        // A discovered mine replaces its "?".
        if (seen.mine()) places.removeIf(o -> o.unknownMine() && near(o, seen, 60));
        places.add(seen);
        changed = true;
    }

    static void label(Place p, char letter) {
        for (Place o : places) if (("" + letter).equals(o.label)) o.label = null;
        p.label = "" + letter;
        if (Modules.get("Map finder") instanceof MapFinder m) m.save();
    }

    private void save() {
        changed = false;
        try {
            Files.writeString(FILE, new Gson().toJson(places));
        } catch (IOException e) {
            MbUtils.LOG.error("Could not save {}", FILE, e);
        }
    }

    private static boolean near(Place a, Place b, int blocks) {
        return Math.hypot(a.x - b.x, a.z - b.z) < blocks;
    }

    static int distance(Place p, Vec3 from) {
        return (int) Math.hypot(p.x - from.x, p.z - from.z);
    }

    static String way(double x, double z, Vec3 from, float facing) {
        double yaw = Math.toDegrees(Math.atan2(from.x - x, z - from.z));
        return WAYS[Math.floorMod(Math.round(Mth.wrapDegrees((float) yaw - facing) / 45), 8)];
    }
}
