package mbutils.modules;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.Identifier;

/** Compiles shaders from here instead of from the mod's assets, so that they also work in a version patched in while playing. */
final class Shaders {
    private static final Field CACHE = field(RenderSystem.class, "currentPipelineCache"), SOURCE = field(PipelineCache.class, "shaderSource");

    private Shaders() {}

    static Field field(Class<?> in, String name) {
        try {
            Field f = in.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static Object get(Field f, Object of) {
        try {
            return f.get(of);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    static void set(Field f, Object of, Object to) {
        try {
            f.set(of, to);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Where the game keeps compiled shaders. A new one every time resource packs change. */
    static PipelineCache cache() {
        return (PipelineCache) get(CACHE, null);
    }

    /** The same, to change something in it. */
    static RenderPipeline.Builder copy(RenderPipeline p) {
        return RenderPipeline.builder(new RenderPipeline.Snippet(p.getShaders(), Optional.of(p.getShaderDefines()), Optional.of(p.getBindGroupLayouts()), p.getColorTargetStates().toArray(ColorTargetState[]::new), p.getColorTargetStates().size(),
                Optional.ofNullable(p.getDepthStencilState()), Optional.of(p.getPolygonMode()), Optional.of(p.isCull()), p.getVertexFormatBindings().toArray(VertexFormat[]::new), Optional.of(p.getPrimitiveTopology()), p.pushConstantSize()));
    }

    /** Whether it worked. A shader that isn't in there, by its name in the pipeline, is the game's. */
    static boolean compile(PipelineCache cache, RenderPipeline pipeline, RenderPassLayout.Subpass pass, Map<Identifier, String> vertex, Map<Identifier, String> fragment) {
        ShaderSource game = (ShaderSource) get(SOURCE, cache);
        CompiledRenderPipeline compiled = RenderSystem.getPipelineBuilder().compilePipeline(pipeline, pass, new ShaderSource() {
            @Override
            public String getShader(Identifier id, ShaderType type) {
                String mine = (type == ShaderType.VERTEX ? vertex : fragment).get(id);
                return mine != null ? mine : game.getShader(id, type);
            }

            @Override
            public CachedIncludeSource getInclude(Identifier id) {
                return game.getInclude(id);
            }

            @Override
            public void close() {}
        }).finishCompile();
        if (compiled == null) return false;
        cache.insert(new PipelineCache.Key(pipeline, pass), compiled);
        return true;
    }
}
