package mbutils.modules;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** What comes off a pickaxe: bolts, embers and so on. Drawn as one more layer of the item, so it moves with it. */
final class Sparks implements SpecialModelRenderer<Sparks.On> {
    static final Sparks INSTANCE = new Sparks();

    /** @param quads the pickaxe's own, for where things start */
    record On(Look look, ItemQuads quads, boolean gui) {}

    private record Spot(Vector3f at, float size, int alpha, int color, int core) {}

    private record Bolt(List<Vector3f> path, float width, int alpha, int color, int core) {}

    /** The game draws the farthest first. The middle of things is this much nearer to the eye, so that it ends up on top. */
    private static final float CORE = 0.97f;

    private Sparks() {}

    @Override
    public void submit(On on, PoseStack pose, SubmitNodeCollector collector, int light, int overlay, boolean foil, int outline) {
        List<Vector3fc[]> surface = surface(on.quads);
        if (surface.isEmpty()) return;
        long now = System.currentTimeMillis();
        List<Bolt> bolts = new ArrayList<>();
        List<Spot> spots = new ArrayList<>();
        switch (on.look.effect()) {
            case LIGHTNING -> {
                for (int i = 0; i < 6; i++) bolt(bolts, surface, on.look.colors(), i, now + i * 137L);
            }
            case EMBERS -> {
                for (int i = 0; i < 16; i++) ember(spots, surface, on.look.colors(), i, now + i * 211L);
            }
            case ORBIT -> {
                for (int i = 0; i < 30; i++) orbit(spots, surface, on.look.colors(), i, now);
            }
            case STARS -> {
                for (int i = 0; i < 12; i++) star(spots, surface, on.look.colors(), i, now + i * 173L);
            }
            case AURA -> {
                for (int i = 0; i < 26; i++) aura(spots, surface, on.look.colors(), i, now + i * 97L);
            }
            case NONE -> { return; }
        }
        boolean gui = on.gui;
        // The glow first, then the rest over it: a black bolt would disappear under its own light.
        collector.order(1).submitCustomGeometry(pose, RenderTypes.lightning(), (p, to) -> {
            for (Bolt b : bolts) ribbon(to, p.pose(), b.path, b.width * 7, b.color, b.alpha / 3, 0, 1, gui);
            for (Spot s : spots) spot(to, p.pose(), s.at, s.size * 3, s.color, s.alpha / (s.core < 0 ? 9 : 3), 0, 1, gui);
        });
        collector.order(2).submitCustomGeometry(pose, RenderTypes.debugQuads(), (p, to) -> {
            for (Bolt b : bolts) {
                ribbon(to, p.pose(), b.path, b.width * 3.2f, b.color, b.alpha, b.alpha / 3, 1, gui);
                ribbon(to, p.pose(), b.path, b.width, b.core, b.alpha, b.alpha, CORE, gui);
            }
            for (Spot s : spots) {
                spot(to, p.pose(), s.at, s.size, s.color, s.alpha, 0, 1, gui);
                if (s.core >= 0) spot(to, p.pose(), s.at, s.size * 0.45f, s.core, s.alpha, s.alpha, CORE, gui);
            }
        });
    }

    /** The pickaxe's faces, without the big ones a flat item has in front and behind: those are mostly see-through. */
    private static List<Vector3fc[]> surface(ItemQuads quads) {
        List<Vector3fc[]> all = new ArrayList<>();
        for (BakedQuad q : quads.all()) if (Math.min(q.position0().distance(q.position1()), q.position1().distance(q.position2())) < 0.45f) all.add(new Vector3fc[] {q.position0(), q.position1(), q.position2(), q.position3()});
        return all;
    }

    private static Vector3f on(List<Vector3fc[]> surface, Random random) {
        Vector3fc[] q = surface.get(random.nextInt(surface.size()));
        float u = random.nextFloat(), v = random.nextFloat();
        return new Vector3f(q[0]).lerp(q[1], u).lerp(new Vector3f(q[3]).lerp(q[2], u), v);
    }

    /** Different every time round. @return how far round it is, 0 to 1 */
    private static float round(long now, long period) {
        return (float) (now % period) / period;
    }

    private static Random random(int i, long now, long period) {
        Random r = new Random(now / period * 7919 + i * 104_729L);
        r.nextInt();
        return r;
    }

    private static int glow(Look.Colors colors, float place, long now) {
        return colors == Look.Colors.RAINBOW ? Mth.hsvToRgb(Mth.positiveModulo(place + round(now, 3_000), 1), 0.85f, 1) & 0xFFFFFF : colors.glow;
    }

    /** Half of them jump away from the pickaxe, the others along it. Every one is redrawn twice in its life, so it crackles. */
    private static void bolt(List<Bolt> to, List<Vector3fc[]> surface, Look.Colors colors, int i, long now) {
        long period = 420 + i * 70;
        float age = round(now, period);
        if (age > 0.62f) return;
        Random random = random(i, now, period);
        Vector3f from = on(surface, random), end;
        if (i % 2 == 0) {
            Vector3f away = new Vector3f(from).sub(0.5f, 0.5f, 0.5f);
            away.add(jitter(random, 0.35f)).normalize(0.28f + random.nextFloat() * 0.34f);
            end = away.add(from);
        } else {
            end = on(surface, random);
            for (int tries = 0; tries < 4 && Math.abs(end.distance(from) - 0.4f) > 0.2f; tries++) end = on(surface, random);
        }
        Random shape = new Random(random.nextLong() + (age < 0.3f ? 0 : 1));
        List<Vector3f> path = path(from, end, 7, i % 2 == 0 ? 0.075f : 0.06f, shape);
        int alpha = (int) (255 * Math.min(1, (0.62f - age) * 4)), color = glow(colors, i / 6f, now);
        to.add(new Bolt(path, 0.019f, alpha, color, colors.core));
        if (i % 2 != 0) return;
        Vector3f fork = new Vector3f(path.get(3));
        Vector3f tip = new Vector3f(end).sub(from).mul(0.45f).add(jitter(shape, 0.16f)).add(fork);
        to.add(new Bolt(path(fork, tip, 4, 0.045f, shape), 0.012f, alpha, color, colors.core));
    }

    private static List<Vector3f> path(Vector3f from, Vector3f to, int parts, float wild, Random random) {
        List<Vector3f> path = new ArrayList<>();
        for (int i = 0; i <= parts; i++) {
            Vector3f at = new Vector3f(from).lerp(to, (float) i / parts);
            if (i > 0 && i < parts) at.add(jitter(random, wild));
            path.add(at);
        }
        return path;
    }

    private static Vector3f jitter(Random random, float by) {
        return new Vector3f(random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1).mul(by);
    }

    private static void ember(List<Spot> to, List<Vector3fc[]> surface, Look.Colors colors, int i, long now) {
        long period = 1_300 + i * 60;
        float age = round(now, period);
        Random random = random(i, now, period);
        Vector3f at = on(surface, random);
        float sway = random.nextFloat() * Mth.TWO_PI;
        at.add(0.06f * Mth.sin(age * 7 + sway), age * (0.3f + random.nextFloat() * 0.3f), 0.06f * Mth.cos(age * 6 + sway));
        to.add(new Spot(at, 0.026f * (1 - age * 0.6f), (int) (255 * Math.min(1, (1 - age) * 2)), glow(colors, i / 16f, now), colors.core));
    }

    /** Three rings around it, each a light with a tail. */
    private static void orbit(List<Spot> to, List<Vector3fc[]> surface, Look.Colors colors, int i, long now) {
        int ring = i % 3, tail = i / 3;
        float turn = Mth.TWO_PI * (round(now, 2_600 + ring * 500) + ring / 3f) - tail * 0.11f, along = 0.3f + ring * 0.25f;
        float x = 0.3f * Mth.cos(turn), z = 0.3f * Mth.sin(turn);
        // Around the line from the handle's end to the head's corner.
        Vector3f at = new Vector3f(along + x * 0.7f, along - x * 0.7f, 0.5f + z);
        to.add(new Spot(at, 0.034f * (1 - tail * 0.085f), 255 - tail * 25, glow(colors, ring / 3f + tail * 0.02f, now), colors.core));
    }

    private static void star(List<Spot> to, List<Vector3fc[]> surface, Look.Colors colors, int i, long now) {
        long period = 900 + i * 80;
        float age = round(now, period), size = Mth.sin(age * Mth.PI);
        Random random = random(i, now, period);
        to.add(new Spot(on(surface, random).add(jitter(random, 0.07f)), 0.035f * size, (int) (255 * size), glow(colors, i / 12f, now), colors.core));
    }

    private static void aura(List<Spot> to, List<Vector3fc[]> surface, Look.Colors colors, int i, long now) {
        long period = 1_000 + i * 35;
        float age = round(now, period);
        Random random = random(i, now, period);
        Vector3f at = on(surface, random).add(jitter(random, 0.04f)).add(0, age * 0.2f, 0);
        to.add(new Spot(at, 0.04f + 0.06f * age, (int) (80 * Mth.sin(age * Mth.PI)), glow(colors, i / 26f, now), -1));
    }

    /** Which way is sideways for the player who looks at it. The eye is at 0, or in a menu, straight in front. */
    private static Vector3f side(Vector3f along, Vector3f at, boolean gui) {
        Vector3f side = gui ? new Vector3f(along).cross(0, 0, 1) : new Vector3f(along).cross(at);
        return side.lengthSquared() < 1e-12f ? new Vector3f() : side.normalize();
    }

    private static void ribbon(VertexConsumer to, Matrix4f pose, List<Vector3f> path, float width, int color, int middle, int edge, float near, boolean gui) {
        // How big the model is drawn, so that bolts get smaller with it.
        float size = pose.getScale(new Vector3f()).x * width / 2;
        Vector3f[] at = path.stream().map(p -> pose.transformPosition(p, new Vector3f())).toArray(Vector3f[]::new), sides = new Vector3f[at.length];
        for (int i = 0; i < at.length; i++) sides[i] = side(new Vector3f(at[Math.min(i + 1, at.length - 1)]).sub(at[Math.max(i - 1, 0)]), at[i], gui).mul(size * (1 - 0.75f * i / (at.length - 1)));
        for (int i = 0; i + 1 < at.length; i++) {
            for (int way = -1; way <= 1; way += 2) {
                Vector3f a = new Vector3f(sides[i]).mul(way).add(at[i]), b = new Vector3f(sides[i + 1]).mul(way).add(at[i + 1]);
                quad(to, at[i], at[i + 1], b, a, middle << 24 | color, edge << 24 | color, near, way > 0);
            }
        }
    }

    /** Round: bright in the middle, four soft corners. */
    private static void spot(VertexConsumer to, Matrix4f pose, Vector3f place, float radius, int color, int middle, int edge, float near, boolean gui) {
        Vector3f at = pose.transformPosition(place, new Vector3f());
        float size = pose.getScale(new Vector3f()).x * radius;
        Vector3f right = side(new Vector3f(0, 1, 0), at, gui), up = side(right, at, gui);
        Vector3f[] ring = new Vector3f[9];
        for (int i = 0; i <= 8; i++) ring[i] = new Vector3f(right).mul(size * Mth.cos(i * Mth.HALF_PI / 2)).add(new Vector3f(up).mul(size * Mth.sin(i * Mth.HALF_PI / 2))).add(at);
        for (int i = 0; i < 8; i += 2) {
            int in = middle << 24 | color, out = edge << 24 | color;
            for (Vector3f v : List.of(at, ring[i], ring[i + 1], ring[i + 2])) to.addVertex(v.x * near, v.y * near, v.z * near).setColor(v == at ? in : out);
            for (Vector3f v : List.of(at, ring[i + 2], ring[i + 1], ring[i])) to.addVertex(v.x * near, v.y * near, v.z * near).setColor(v == at ? in : out);
        }
    }

    private static void quad(VertexConsumer to, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int in, int out, float near, boolean flip) {
        Vector3f[] v = flip ? new Vector3f[] {a, b, c, d} : new Vector3f[] {b, a, d, c};
        for (int i = 0; i < 4; i++) to.addVertex(v[i].x * near, v[i].y * near, v[i].z * near).setColor(i < 2 ? in : out);
    }

    @Override
    public void getExtents(Consumer<Vector3fc> output) {}

    @Override
    public On extractArgument(ItemStack stack) {
        return null;
    }
}
