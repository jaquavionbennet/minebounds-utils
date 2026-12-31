package mbutils.modules;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

/** Free looks for the player's own pickaxe, made with shaders. Nothing is sent to the Minecraft server, so only players with this mod see them. */
public final class PickaxeLooks extends Module {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("mbutils-pickaxe.json");
    private static final String KEEP = "item models";
    private static final long REFRESH_MS = 900_000;
    private static final Field MODELS = Shaders.field(ModelManager.class, "bakedItemStackModels"), LAYERS = Shaders.field(ItemStackRenderState.class, "layers"),
            COUNT = Shaders.field(ItemStackRenderState.class, "activeLayerCount"), QUADS = layer("quads"), TRANSFORM = layer("itemTransform"), LOCAL = layer("localTransform");

    static final class Settings {
        String look = Look.PLAIN.id();
        /** Unsent: the server doesn't have the last choice yet, also if that's to forget it. */
        boolean share, unsent;
    }

    static Settings settings = new Settings();
    static Look mine = Look.PLAIN;
    /** Everyone who shares theirs, by account. */
    static Map<UUID, Look> others = Map.of();
    private static long asked;
    private boolean sent, told;

    public PickaxeLooks() {
        super("Pickaxe looks", "Make your pickaxe look cool for free: coatings, lightning, sparks and more. The key opens the choices. Other players only see it if they have this mod and you share it.", false);
        key = InputConstants.getKey("key.keyboard.o");
        try {
            if (Files.exists(FILE)) settings = new Gson().fromJson(Files.readString(FILE), Settings.class);
            Look saved = Look.of(settings.look);
            if (saved != null) mine = saved;
        } catch (IOException | RuntimeException e) {
            MbUtils.LOG.error("Could not read {}", FILE, e);
        }
    }

    private static Field layer(String name) {
        return Shaders.field(ItemStackRenderState.LayerRenderState.class, name);
    }

    @Override
    public void onPress() {
        if (mc.gui.screen() == null) mc.gui.setScreen(new PickaxeLooksScreen());
    }

    @Override
    public void onTick() {
        for (Player p : mc.level.players()) hook(p.getMainHandItem());
        for (ItemStack i : mc.player.getInventory()) hook(i);
        // ponytail: everyone gets the whole list four times an hour. Ask by guild or region once thousands of players share.
        if (BuildStats.SERVER.isEmpty() || System.currentTimeMillis() - asked < REFRESH_MS) return;
        asked = System.currentTimeMillis();
        if (settings.unsent || settings.share && !sent) send();
        BuildStats.request("/v1/looks", "GET", null).thenApply(PickaxeLooks::read).whenCompleteAsync((found, error) -> {
            if (error == null) others = found;
            else MbUtils.LOG.info("Pickaxe looks: {}", error.toString());
        }, mc);
    }

    static Map<UUID, Look> read(String answer) {
        Map<String, String> all = new Gson().fromJson(JsonParser.parseString(answer).getAsJsonObject().get("looks"), new TypeToken<HashMap<String, String>>() {}.getType());
        Map<UUID, Look> found = new HashMap<>();
        all.forEach((id, look) -> {
            Look l = Look.of(look);
            if (l != null && id.matches("[0-9a-f]{32}")) found.put(new UUID(Long.parseUnsignedLong(id.substring(0, 16), 16), Long.parseUnsignedLong(id.substring(16), 16)), l);
        });
        return found;
    }

    /** The screen was closed. Only sent if the player shares it, or has just stopped. */
    static void chosen(Look before, boolean shared) {
        settings.look = mine.id();
        boolean send = settings.share ? !shared || !mine.equals(before) : shared;
        settings.unsent |= send;
        save();
        if (send) send();
    }

    private static void save() {
        try {
            Files.writeString(FILE, new Gson().toJson(settings));
        } catch (IOException e) {
            MbUtils.LOG.error("Could not save {}", FILE, e);
        }
    }

    /** A plain one means: forget mine. The id is new every time, so this can't be matched with the build statistics. */
    private static void send() {
        Look look = settings.share ? mine : Look.PLAIN;
        mc.getProfileKeyPairManager().prepareKeyPair().thenApplyAsync(keys -> {
            JsonObject body = JsonParser.parseString(BuildStats.proof(BuildStats.newId(), keys.orElseThrow())).getAsJsonObject();
            body.addProperty("look", look.plain() ? "" : look.id());
            return body.toString();
        }).thenCompose(body -> BuildStats.request("/v1/looks", "POST", body)).whenCompleteAsync((answer, error) -> {
            if (!(Modules.get("Pickaxe looks") instanceof PickaxeLooks p)) return;
            if (error == null) {
                if (!look.equals(settings.share ? mine : Look.PLAIN)) return; // Changed meanwhile: that one is on its way too.
                p.sent = true;
                settings.unsent = false;
                save();
                if (p.told) Modules.say(settings.share ? "Your pickaxe's look is shared now." : "Your pickaxe's look is deleted from our server now.");
                p.told = false;
                return;
            }
            MbUtils.LOG.warn("Pickaxe looks: could not share: {}", error.toString());
            if (!p.told) Modules.say("Our server can't be reached for your pickaxe's look right now. It's tried again every 15 minutes.");
            p.told = true;
        }, mc);
    }

    /** The game's model for this pickaxe, with ours around it. */
    private static void hook(ItemStack item) {
        Identifier id = item.is(ItemTags.PICKAXES) ? item.get(DataComponents.ITEM_MODEL) : null;
        if (id == null) return;
        @SuppressWarnings("unchecked") var now = (Map<Identifier, ItemModel>) Shaders.get(MODELS, mc.getModelManager());
        // What the game had: an older version of this mod may have put its own in there, and new packs bring new ones.
        Object[] kept = (Object[]) MbUtils.KEEP.get(KEEP);
        if (kept == null || kept[0] != now) kept = new Object[] {now, now};
        if (now.get(id) instanceof Painted) return;
        @SuppressWarnings("unchecked") var game = (Map<Identifier, ItemModel>) kept[1];
        ItemModel normal = game.get(id);
        if (normal == null) return;
        Map<Identifier, ItemModel> next = new HashMap<>(game);
        now.forEach((i, m) -> { if (m instanceof Painted) next.put(i, m); });
        next.put(id, new Painted(normal));
        Shaders.set(MODELS, mc.getModelManager(), next);
        MbUtils.KEEP.put(KEEP, new Object[] {next, game});
    }

    private static Look look(ItemStack item, ItemDisplayContext context, ItemOwner owner) {
        if (!item.is(ItemTags.PICKAXES) || owner == null || !(owner.asLivingEntity() instanceof Player p) || !(Modules.get("Pickaxe looks") instanceof PickaxeLooks m) || !m.enabled || !Modules.allowedHere()) return null;
        if (p != mc.player) return others.get(p.getUUID());
        if (context != ItemDisplayContext.GUI || item == mc.player.containerMenu.getCarried()) return mine;
        // In menus the game says every item is the player's, also those in a shop.
        for (ItemStack i : mc.player.getInventory()) if (i == item) return mine;
        return null;
    }

    private record Painted(ItemModel normal) implements ItemModel {
        @Override
        public void update(ItemStackRenderState out, ItemStack item, ItemModelResolver resolver, ItemDisplayContext context, ClientLevel level, ItemOwner owner, int seed) {
            int first = (int) Shaders.get(COUNT, out);
            normal.update(out, item, resolver, context, level, owner, seed);
            Look look = look(item, context, owner);
            int count = (int) Shaders.get(COUNT, out);
            if (look == null || look.plain() || count == first) return;
            ItemStackRenderState.LayerRenderState from = null;
            ItemQuads shape = null;
            for (int i = first; i < count; i++) {
                var layer = ((ItemStackRenderState.LayerRenderState[]) Shaders.get(LAYERS, out))[i];
                ItemQuads quads = (ItemQuads) Shaders.get(QUADS, layer);
                if (quads.isEmpty()) continue;
                if (from == null) {
                    from = layer;
                    shape = quads;
                }
                List<Coat.Part> coated = look.coating() == Look.Coating.NONE ? null : Coat.dress(quads, look.coating());
                if (coated == null) continue;
                layer.setQuads(ItemQuads.EMPTY);
                layer.setupSpecialModel(Coat.INSTANCE, coated);
                layer.setFoilType(ItemStackRenderState.FoilType.NONE);
            }
            out.appendModelIdentityElement(look);
            out.setAnimated();
            if (from == null || look.effect() == Look.Effect.NONE) return;
            var sparks = out.newLayer();
            sparks.setItemTransform((ItemTransform) Shaders.get(TRANSFORM, from));
            sparks.setLocalTransform((Matrix4f) Shaders.get(LOCAL, from));
            sparks.setupSpecialModel(Sparks.INSTANCE, new Sparks.On(look, shape, context == ItemDisplayContext.GUI));
        }
    }
}
