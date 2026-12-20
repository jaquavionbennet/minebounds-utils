package mbutils.modules;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import mbutils.MbUtils;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.ItemRenderPipelineVariant;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * The shaders that coat a pickaxe. They keep its shape and the light and dark of its texture, and replace the rest.
 * Drawn here and not by the game: its own faces only have one color for all four corners, and the shader needs one each.
 */
final class Coat implements SpecialModelRenderer<List<Coat.Part>> {
    static final Coat INSTANCE = new Coat();

    private static final Identifier SHADER = Identifier.fromNamespaceAndPath("mbutils", "pickaxe");
    private static final String VERTEX = """
            #version 330
            #extension GL_ARB_separate_shader_objects : require
            #include <minecraft:light.glsl>
            #include <minecraft:fog.glsl>
            #include <minecraft:dynamictransforms.glsl>
            #include <minecraft:projection.glsl>
            #include <minecraft:sample_lightmap.glsl>

            layout(location = 0) in vec3 Position;
            layout(location = 1) in vec4 Color;
            layout(location = 2) in vec2 UV0;
            layout(location = 3) in ivec2 UV1;
            layout(location = 4) in ivec2 UV2;
            layout(location = 6) in vec3 Normal;

            uniform sampler2D Sampler1;
            uniform sampler2D Sampler2;

            layout(location = 0) out float sphericalVertexDistance;
            layout(location = 1) out float cylindricalVertexDistance;
            layout(location = 2) out vec3 at;
            layout(location = 3) out vec4 light;
            layout(location = 4) out vec4 overlayColor;
            layout(location = 5) out vec2 texCoord0;
            layout(location = 6) out vec3 eye;
            layout(location = 7) out vec3 normal;

            void main() {
                gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
                sphericalVertexDistance = fog_spherical_distance(Position);
                cylindricalVertexDistance = fog_cylindrical_distance(Position);
                at = Color.rgb * 3.0 - 1.0; // The place on the model, packed by dress().
                light = minecraft_mix_light(Light0_Direction, Light1_Direction, Normal, vec4(1.0)) * sample_lightmap(Sampler2, UV2);
                overlayColor = texelFetch(Sampler1, UV1, 0);
                texCoord0 = UV0;
                eye = ProjMat[3][3] == 0.0 ? -Position : vec3(0.0, 0.0, 1.0); // Menus have no perspective.
                normal = Normal;
            }
            """, FRAGMENT = """
            #version 330
            #extension GL_ARB_separate_shader_objects : require
            #include <minecraft:globals.glsl>
            #include <minecraft:fog.glsl>
            #include <minecraft:dynamictransforms.glsl>

            uniform sampler2D Sampler0;

            layout(location = 0) in float sphericalVertexDistance;
            layout(location = 1) in float cylindricalVertexDistance;
            layout(location = 2) in vec3 at;
            layout(location = 3) in vec4 light;
            layout(location = 4) in vec4 overlayColor;
            layout(location = 5) in vec2 texCoord0;
            layout(location = 6) in vec3 eye;
            layout(location = 7) in vec3 normal;

            layout(location = 0) out vec4 fragColor;

            const float TAU = 6.2831853;

            float hash(vec3 p) {
                p = fract(p * vec3(0.1031, 0.1030, 0.0973));
                p += dot(p, p.yzx + 33.33);
                return fract((p.x + p.y) * p.z);
            }

            float noise(vec3 p) {
                vec3 i = floor(p), f = fract(p);
                f = f * f * (3.0 - 2.0 * f);
                return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x), mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
                           mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x), mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
            }

            float clouds(vec3 p) {
                return noise(p) * 0.55 + noise(p * 2.1 + 7.3) * 0.3 + noise(p * 4.3 + 3.1) * 0.15;
            }

            vec3 hue(float h) {
                return clamp(abs(fract(h + vec3(0.0, 2.0 / 3.0, 1.0 / 3.0)) * 6.0 - 3.0) - 1.0, 0.0, 1.0);
            }

            float line(float x, float width) {
                return exp(-x * x / (width * width));
            }

            // Small lights that come and go, one at most in each cell.
            float stars(vec3 p, float time, float share) {
                vec3 cell = floor(p);
                float n = hash(cell + 11.0);
                return step(1.0 - share, n) * pow(max(0.0, sin(TAU * (time * 0.35 + n * 91.0))), 6.0);
            }

            void main() {
                vec4 tex = texture(Sampler0, texCoord0);
                if (tex.a < 0.1) discard;
                float t = GameTime * 1200.0;
                float shade = dot(tex.rgb, vec3(0.3, 0.59, 0.11));
                float diagonal = at.x + at.y + at.z * 0.5;
                float facing = abs(dot(normalize(normal), normalize(eye)));
                float rim = pow(1.0 - facing, 2.0);
                vec3 color = tex.rgb;
                float glow = 0.0; // 0 takes the light around it, 1 shines by itself.

            #if COATING == 1
                // Armament haki: black lacquer over everything, a violet-blue sheen, hard white highlights that slide along it.
                float flow = clouds(at * 5.0 + vec3(0.0, -t * 0.25, t * 0.1));
                color = mix(vec3(0.008, 0.006, 0.014), vec3(0.075, 0.07, 0.11), smoothstep(0.25, 0.95, shade));
                color += vec3(0.10, 0.07, 0.22) * smoothstep(0.5, 0.8, flow) * (0.4 + shade);
                float sweep = fract(diagonal * 0.45 - t * 0.16) - 0.5;
                float gloss = line(sweep, 0.045) * 0.75 + line(sweep + 0.12, 0.014) * 0.45;
                color += vec3(0.62, 0.66, 0.85) * gloss * (0.25 + 0.75 * smoothstep(0.2, 0.8, shade));
                color += vec3(0.25, 0.22, 0.42) * rim;
                // A dull red heat breathing underneath.
                float vein = line(noise(at * 7.0 + vec3(t * 0.15, 0.0, 0.0)) - 0.5, 0.035) * (0.5 + 0.5 * sin(t * 2.4 + diagonal * 5.0));
                color += vec3(0.5, 0.01, 0.03) * vein;
                glow = clamp(gloss * 0.6 + vein * 0.7, 0.0, 0.8);
            #elif COATING == 2
                float band = sin(diagonal * 9.0 + shade * 5.0 - t * 0.8) * 0.5 + 0.5;
                color = mix(vec3(0.45, 0.22, 0.02), vec3(1.0, 0.78, 0.2), clamp(shade * 0.75 + band * 0.35, 0.0, 1.0));
                float sweep = fract(diagonal * 0.5 - t * 0.25) - 0.5, spark = stars(at * 16.0, t, 0.06);
                color += vec3(1.0, 0.95, 0.7) * (line(sweep, 0.05) * 0.7 + spark + rim * 0.5);
                glow = clamp(line(sweep, 0.05) * 0.5 + spark + 0.45, 0.0, 1.0);
            #elif COATING == 3
                float cell = noise(at * 6.0 + vec3(0.0, -t * 0.08, 0.0)) * 0.7 + noise(at * 13.0) * 0.3;
                float crack = line(cell - 0.5, 0.05), heat = 0.65 + 0.35 * sin(t * 1.7 + noise(at * 3.0) * TAU);
                color = vec3(0.10, 0.06, 0.055) * (0.4 + shade) + mix(vec3(1.0, 0.18, 0.0), vec3(1.0, 0.8, 0.25), crack) * crack * heat * 1.3;
                glow = crack * heat;
            #elif COATING == 4
                float frost = clouds(at * 9.0);
                color = mix(vec3(0.16, 0.42, 0.75), vec3(0.85, 0.97, 1.0), clamp(shade * 0.7 + frost * 0.45, 0.0, 1.0));
                float spark = stars(at * 20.0, t, 0.08);
                color += vec3(0.6, 0.85, 1.0) * (rim * 0.7 + line(fract(diagonal * 0.6 - t * 0.12) - 0.5, 0.03) * 0.5 + spark);
                glow = 0.5 + spark * 0.5;
            #elif COATING == 5
                vec3 drift = at * 3.0 + vec3(t * 0.08, t * 0.05, -t * 0.03);
                float a = clouds(drift), b = clouds(drift * 1.7 + 19.0);
                color = vec3(0.02, 0.01, 0.06) + vec3(0.5, 0.08, 0.75) * smoothstep(0.4, 0.8, a) + vec3(0.05, 0.3, 0.8) * smoothstep(0.42, 0.8, b);
                color *= 0.6 + shade * 0.8;
                float spark = stars(at * 22.0, t, 0.09) + stars(at * 34.0 + 5.0, t * 0.7, 0.06) * 0.7;
                color += vec3(0.9, 0.92, 1.0) * spark;
                glow = 0.75;
            #elif COATING == 6
                color = mix(hue(diagonal * 0.6 - t * 0.2), vec3(1.0), 0.12) * (0.35 + shade * 0.85);
                color += vec3(1.0) * line(fract(diagonal * 0.5 - t * 0.35) - 0.5, 0.04) * 0.5;
                glow = 0.65;
            #elif COATING == 7
                // Facets: every cell gets a brightness of its own, like a cut stone.
                vec3 cut = floor(vec3(at.x + at.y, at.x - at.y, at.z) * 7.0);
                float facet = 0.5 + 0.5 * sin(hash(cut) * TAU + t * 0.9);
                color = mix(vec3(0.0, 0.16, 0.07), vec3(0.15, 0.95, 0.45), clamp(shade * 0.55 + facet * 0.45, 0.0, 1.0));
                color += vec3(0.75, 1.0, 0.85) * (pow(facet, 14.0) * 0.6 + rim * 0.4);
                glow = 0.4 + pow(facet, 14.0) * 0.5;
            #elif COATING == 8
                float drip = clouds(vec3(at.x * 7.0, at.y * 3.5 + t * 0.35, at.z * 7.0));
                float bubble = smoothstep(0.62, 0.72, noise(at * 11.0 + vec3(0.0, -t * 0.6, 0.0)));
                color = mix(vec3(0.05, 0.12, 0.02), vec3(0.45, 0.95, 0.08), smoothstep(0.35, 0.65, drip)) * (0.5 + shade * 0.7);
                color += vec3(0.75, 1.0, 0.35) * bubble * 0.6;
                glow = 0.3 + bubble * 0.5;
            #elif COATING == 9
                float scan = fract(at.y * 26.0 - t * 1.2);
                if (scan < 0.28) discard;
                float flicker = 0.85 + 0.15 * sin(t * 23.0) * step(0.8, noise(vec3(t * 3.0, 0.0, 0.0)));
                color = mix(vec3(0.02, 0.35, 0.6), vec3(0.5, 1.0, 1.0), shade) * flicker;
                color += vec3(0.4, 0.9, 1.0) * (line(fract(at.y * 0.5 - t * 0.3) - 0.5, 0.03) + rim * 0.6);
                glow = 1.0;
            #elif COATING == 10
                vec2 c = at.xy - 0.5;
                float spin = atan(c.y, c.x) + length(c) * 6.0 - t * 0.7;
                float swirl = clouds(vec3(cos(spin), sin(spin), length(c) * 4.0) * 2.2 + at.z);
                color = vec3(0.005, 0.0, 0.012) + vec3(0.38, 0.03, 0.75) * smoothstep(0.52, 0.85, swirl) * 1.4;
                color += vec3(0.45, 0.1, 0.85) * rim + vec3(0.05, 0.03, 0.08) * shade;
                glow = 0.8;
            #elif COATING == 11
                float m = diagonal * 2.2 + shade * 1.4 + dot(normalize(eye), vec3(1.7, 2.3, 1.1));
                float mirror = 0.5 + 0.5 * sin(m * 4.0 + noise(at * 4.0) * 3.0);
                color = mix(vec3(0.10, 0.12, 0.16), vec3(0.95, 0.97, 1.0), smoothstep(0.2, 0.9, mirror)) * (0.55 + shade * 0.6) + rim * 0.4;
                glow = 0.45;
            #elif COATING == 12
                vec3 fall = at * 9.0 + vec3(sin(t * 0.6 + at.y * 4.0) * 0.8, t * 0.9, 0.0);
                float petal = smoothstep(0.66, 0.74, noise(fall));
                color = mix(vec3(0.55, 0.16, 0.32), vec3(1.0, 0.72, 0.85), clamp(shade * 0.9 + 0.15, 0.0, 1.0));
                color = mix(color, vec3(1.0, 0.95, 0.98), petal * 0.85) + vec3(1.0, 0.6, 0.8) * rim * 0.4;
                glow = 0.45 + petal * 0.3;
            #elif COATING == 13
                float fire = clouds(vec3(at.x * 6.0, at.y * 4.0 - t * 1.6, at.z * 6.0 + t * 0.3)) + (0.5 - at.y) * 0.25;
                color = mix(vec3(0.25, 0.01, 0.0), vec3(1.0, 0.28, 0.02), smoothstep(0.3, 0.55, fire));
                color = mix(color, vec3(1.0, 0.85, 0.35), smoothstep(0.52, 0.75, fire)) * (0.65 + shade * 0.5);
                glow = 0.95;
            #elif COATING == 14
                float charge = line(noise(at * 5.0 + vec3(0.0, 0.0, floor(t * 9.0) * 3.7)) - 0.5, 0.025);
                float cloud = clouds(at * 4.0 + vec3(t * 0.2, 0.0, 0.0));
                color = mix(vec3(0.03, 0.05, 0.12), vec3(0.22, 0.30, 0.48), cloud) * (0.5 + shade);
                color += vec3(0.55, 0.8, 1.0) * charge * step(0.35, hash(vec3(floor(t * 9.0), 1.0, 2.0)));
                glow = clamp(charge, 0.0, 1.0);
            #endif

                color = min(color, 1.0) * mix(light.rgb, vec3(1.0), glow);
                color = mix(overlayColor.rgb, color, overlayColor.a);
                fragColor = apply_fog(vec4(color, 1.0) * ColorModulator, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
            }
            """;

    private record Kind(Look.Coating coating, Identifier atlas) {}

    /** All faces with the same shader and texture. Places: where each corner is on the model, as colors for the shader. */
    record Part(RenderType type, List<BakedQuad> quads, int[] places) {}

    /** A coating that doesn't work here is in there as null. */
    private static final Map<Kind, RenderType> types = new HashMap<>();
    private static final Map<Look.Coating, Map<ItemQuads, List<Part>>> dressed = new HashMap<>();
    private static PipelineCache compiledFor;

    private Coat() {}

    /** The same shape with the coating on. Null: not possible here, leave it as it is. */
    static List<Part> dress(ItemQuads quads, Look.Coating coating) {
        PipelineCache cache = Shaders.cache();
        if (cache == null) return null;
        if (cache != compiledFor) {
            compiledFor = cache;
            types.clear();
            dressed.clear();
        }
        Map<ItemQuads, List<Part>> known = dressed.computeIfAbsent(coating, c -> new IdentityHashMap<>());
        List<Part> mine = known.get(quads);
        if (mine != null) return mine;
        Map<RenderType, List<BakedQuad>> sorted = new LinkedHashMap<>();
        for (BakedQuad q : quads.all()) {
            RenderType type = type(new Kind(coating, q.materialInfo().sprite().atlasLocation()));
            if (type == null) return null;
            sorted.computeIfAbsent(type, t -> new ArrayList<>()).add(q);
        }
        mine = new ArrayList<>();
        for (var e : sorted.entrySet()) {
            int[] places = new int[e.getValue().size() * 4];
            for (int i = 0; i < places.length; i++) places[i] = place(e.getValue().get(i / 4).position(i % 4));
            mine.add(new Part(e.getKey(), e.getValue(), places));
        }
        if (known.size() > 100) known.clear(); // A pickaxe whose shape is made anew every time would fill it up.
        known.put(quads, mine);
        return mine;
    }

    @Override
    public void submit(List<Part> parts, PoseStack pose, SubmitNodeCollector collector, int light, int overlay, boolean foil, int outline) {
        for (Part part : parts) collector.submitCustomGeometry(pose, part.type, (p, to) -> draw(part, p, to, light, overlay));
    }

    private static void draw(Part part, PoseStack.Pose pose, VertexConsumer to, int light, int overlay) {
        Vector3f at = new Vector3f(), normal = new Vector3f();
        for (int i = 0; i < part.places.length; i++) {
            BakedQuad q = part.quads.get(i / 4);
            if (i % 4 == 0) pose.transformNormal(q.direction().getUnitVec3f(), normal);
            pose.pose().transformPosition(q.position(i % 4), at);
            long uv = q.packedUV(i % 4);
            to.addVertex(at.x, at.y, at.z, part.places[i], UVPair.unpackU(uv), UVPair.unpackV(uv), overlay, LightCoordsUtil.lightCoordsWithEmission(light, q.materialInfo().lightEmission()), normal.x, normal.y, normal.z);
        }
    }

    /** The layer still has its own. */
    @Override
    public void getExtents(Consumer<Vector3fc> output) {}

    @Override
    public List<Part> extractArgument(ItemStack item) {
        return null;
    }

    /** A place on the model as a color, for the shader. Models can reach from -1 to 2 blocks. */
    private static int place(Vector3fc p) {
        return ARGB.colorFromFloat(1, channel(p.x()), channel(p.y()), channel(p.z()));
    }

    private static float channel(float v) {
        return Math.clamp((v + 1) / 3, 0, 1);
    }

    private static RenderType type(Kind kind) {
        if (types.containsKey(kind)) return types.get(kind);
        RenderType type = null;
        try {
            String name = "pickaxe_" + kind.coating.name().toLowerCase(Locale.ROOT);
            RenderPipeline pipeline = Shaders.copy(RenderPipelines.item(new RenderPipelines.ItemParameters(ItemRenderPipelineVariant.CUTOUT, null)))
                    .withLocation(Identifier.fromNamespaceAndPath("mbutils", name)).withVertexShader(SHADER).withFragmentShader(SHADER).withShaderDefine("COATING", kind.coating.ordinal()).build();
            if (Shaders.compile(compiledFor, pipeline, RenderPassLayouts.COLOR_DEPTH.subpass(0), Map.of(SHADER, VERTEX), Map.of(SHADER, FRAGMENT)))
                type = RenderType.create("mbutils_" + name, RenderSetup.nonOitBuilder(pipeline).withTexture("Sampler0", kind.atlas).useLightmap().useOverlay().createRenderSetup());
        } catch (RuntimeException e) {
            MbUtils.LOG.warn("The pickaxe shader {} failed", kind.coating, e);
        }
        if (type == null) MbUtils.LOG.warn("No {} coating here", kind.coating);
        types.put(kind, type);
        return type;
    }
}
