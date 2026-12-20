package mbutils.modules;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import mbutils.MbUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.font.glyphs.EffectGlyph;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import org.joml.Matrix4fc;

/**
 * A font of the mod's own: the normal letters, drawn by a shader as shimmering gold.
 */
final class Gold {
    static final int COLOR = 0xFFC83D;
    private static final long PERIOD_MS = 5_000;
    private static final String KEEP = "gold: the game's own fonts";
    private static final FontDescription.Resource TEXT = new FontDescription.Resource(Identifier.fromNamespaceAndPath("mbutils", "gold"));
    private static final Identifier SHADER = Identifier.fromNamespaceAndPath("mbutils", "core/gold");
    /**
     * Red says how far the animation is, from 0 to 1, after which it starts over. Green is 1 for letters and 0 for their shadow.
     * gl_FragCoord is in pixels of the screen, so the light runs on from letter to letter.
     */
    private static final String FRAGMENT = """
            #version 330
            #extension GL_ARB_separate_shader_objects : require
            #include <minecraft:dynamictransforms.glsl>

            uniform sampler2D Sampler0;
            layout(location = 2) in vec4 vertexColor;
            layout(location = 3) in vec2 texCoord0;
            layout(location = 0) out vec4 fragColor;

            const float TAU = 6.2831853;

            float hash(vec2 p) {
                return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
            }

            void main() {
            #ifdef IS_GRAYSCALE
                vec4 tex = texture(Sampler0, texCoord0).rrrr;
            #else
                vec4 tex = texture(Sampler0, texCoord0);
            #endif
                float alpha = tex.a * vertexColor.a * ColorModulator.a;
                if (alpha < 0.1) discard;

                float time = vertexColor.r;
                vec2 at = gl_FragCoord.xy;
                vec3 gold = mix(vec3(1.0, 0.66, 0.16), vec3(1.0, 0.85, 0.38), 0.5 + 0.5 * sin(at.x * 0.012 + at.y * 0.05 + TAU * time));
                float band = (fract((at.x + at.y * 0.8) / 1400.0 - time) - 0.5) * 16.0;
                gold += vec3(0.25, 0.32, 0.5) * exp(-band * band);
                float star = hash(floor(at / 3.0));
                float twinkle = pow(max(0.0, sin(TAU * (time + star * 61.0))), 24.0) * step(0.975, star);
                gold = mix(gold, vec3(1.0, 0.98, 0.88), 0.85 * twinkle);
                gold *= mix(0.25, 1.0, vertexColor.g);
                fragColor = vec4(min(gold, 1.0) * tex.rgb * ColorModulator.rgb, alpha);
            }
            """;

    private static final Minecraft mc = Minecraft.getInstance();
    private static final Field PROVIDER = Shaders.field(Font.class, "provider");
    /** By the pipeline that is normally used: there's one for drawn and one for smooth letters. */
    private static final Map<GuiPipeline, GuiPipeline> pipelines = new HashMap<>();
    private static PipelineCache compiledFor;
    private static boolean works, installed;

    private Gold() {}

    /** Every tick: the game throws its compiled shaders away when resource packs change. */
    static void prepare() {
        PipelineCache cache = Shaders.cache();
        if (!installed) {
            // An older version of this mod may have put its own in there.
            Font.Provider game = (Font.Provider) MbUtils.KEEP.computeIfAbsent(KEEP, k -> Shaders.get(PROVIDER, mc.font));
            Shaders.set(PROVIDER, mc.font, new Fonts(game));
            installed = true;
        }
        if (cache == null || cache == compiledFor) return;
        compiledFor = cache;
        works = false;
        try {
            works = compile(cache, GuiPipeline.TEXT, "gold") && compile(cache, GuiPipeline.TEXT_GRAYSCALE, "gold_grayscale");
        } catch (RuntimeException e) {
            MbUtils.LOG.warn("The gold text shader failed", e);
        }
        if (!works) MbUtils.LOG.warn("No gold text shader here, using a plain color");
    }

    private static boolean compile(PipelineCache cache, GuiPipeline normal, String name) {
        RenderPipeline pipeline = Shaders.copy(normal.pipeline()).withLocation(Identifier.fromNamespaceAndPath("mbutils", name)).withFragmentShader(SHADER).build();
        if (!Shaders.compile(cache, pipeline, RenderPassLayouts.COLOR_ONLY.subpass(0), Map.of(), Map.of(SHADER, FRAGMENT))) return false;
        pipelines.put(normal, GuiPipeline.of(() -> pipeline));
        return true;
    }

    static Style text(Style style) {
        return installed ? style.withColor(COLOR).withFont(TEXT) : style.withColor(COLOR);
    }

    private record Fonts(Font.Provider game) implements Font.Provider {
        @Override
        public GlyphSource glyphs(FontDescription font) {
            if (!font.equals(TEXT)) return game.glyphs(font);
            GlyphSource normal = game.glyphs(FontDescription.DEFAULT);
            return !works || Shaders.cache() != compiledFor ? normal : new GlyphSource() {
                @Override
                public BakedGlyph getGlyph(int codepoint) {
                    return new Letter(normal.getGlyph(codepoint));
                }

                @Override
                public BakedGlyph getRandomGlyph(RandomSource random, int width) {
                    return new Letter(normal.getRandomGlyph(random, width));
                }
            };
        }

        @Override
        public EffectGlyph effect() {
            return game.effect();
        }
    }

    private record Letter(BakedGlyph normal) implements BakedGlyph {
        @Override
        public GlyphInfo info() {
            return normal.info();
        }

        @Override
        public TextRenderable.Styled createGlyph(float x, float y, int color, int shadow, Style style, float boldOffset, float shadowOffset) {
            TextRenderable.Styled plain = normal.createGlyph(x, y, color, shadow, style, boldOffset, shadowOffset);
            GuiPipeline gold = plain == null ? null : pipelines.get(plain.guiPipeline());
            if (gold == null) return plain;
            int time = (int) (System.currentTimeMillis() % PERIOD_MS * 256 / PERIOD_MS);
            return new Drawn(normal.createGlyph(x, y, ARGB.color(ARGB.alpha(color), time, 255, 0), shadow == 0 ? 0 : ARGB.color(ARGB.alpha(shadow), time, 0, 1), style, boldOffset, shadowOffset), gold, style);
        }
    }

    private record Drawn(TextRenderable.Styled as, GuiPipeline guiPipeline, Style style) implements TextRenderable.Styled {
        @Override
        public void render(Matrix4fc pose, VertexConsumer buffer, int light, boolean flat) {
            as.render(pose, buffer, light, flat);
        }

        @Override
        public RenderType renderType(Font.DisplayMode mode) {
            return as.renderType(mode);
        }

        @Override
        public GpuTextureView textureView() {
            return as.textureView();
        }

        @Override
        public float left() {
            return as.left();
        }

        @Override
        public float top() {
            return as.top();
        }

        @Override
        public float right() {
            return as.right();
        }

        @Override
        public float bottom() {
            return as.bottom();
        }

        @Override
        public float activeRight() {
            return as.activeRight();
        }
    }
}
