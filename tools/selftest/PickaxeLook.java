import com.mojang.authlib.GameProfile;
import java.lang.reflect.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;

/** Asks the game how it would draw a pickaxe for different players and places, and compiles every coating. */
public class PickaxeLook {
    static Object get(Class<?> c, Object o, String n) throws Exception { Field f = c.getDeclaredField(n); f.setAccessible(true); return f.get(o); }
    static void set(Class<?> c, String n, Object v) throws Exception { Field f = c.getDeclaredField(n); f.setAccessible(true); f.set(null, v); }
    static Object call(Class<?> c, String n, Object... args) throws Exception {
        for (Method m : c.getDeclaredMethods()) if (m.getName().equals(n) && m.getParameterCount() == args.length && !Modifier.isPrivate(m.getModifiers())) { m.setAccessible(true); return m.invoke(null, args); }
        throw new NoSuchMethodException(n);
    }
    static ItemStackRenderState draw(Minecraft mc, ItemStack item, ItemDisplayContext where, Player owner) {
        var s = new ItemStackRenderState();
        mc.getItemModelResolver().updateForTopItem(s, item, where, mc.level, owner, 0);
        return s;
    }
    static ItemQuads quads(ItemStackRenderState s) throws Exception { return (ItemQuads) get(ItemStackRenderState.LayerRenderState.class, ((Object[]) get(ItemStackRenderState.class, s, "layers"))[0], "quads"); }
    static String look(ItemStackRenderState s) throws Exception {
        Object coat = get(ItemStackRenderState.LayerRenderState.class, ((Object[]) get(ItemStackRenderState.class, s, "layers"))[0], "argumentForSpecialRendering");
        String type = coat == null ? quads(s).all().getFirst().materialInfo().itemRenderType().toString() : ((java.util.List<?>) coat).getFirst().toString();
        int at = type.indexOf("mbutils_pickaxe_");
        return (at < 0 ? "plain" : type.substring(at + 16).split("[^a-z]")[0]) + " " + get(ItemStackRenderState.class, s, "activeLayerCount");
    }
    public static Object run(Minecraft mc) throws Exception {
        var m = mbutils.Modules.get("Pickaxe looks");
        var c = m.getClass();
        Class<?> look = Class.forName("mbutils.modules.Look", true, c.getClassLoader()), coat = Class.forName("mbutils.modules.Coat", true, c.getClassLoader());
        ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE), copy = pick.copy();
        mc.player.getInventory().setItem(8, pick);
        m.onTick();
        RemotePlayer friend = new RemotePlayer(mc.level, new GameProfile(new UUID(1, 2), "Friend")), stranger = new RemotePlayer(mc.level, new GameProfile(new UUID(1, 3), "Stranger"));
        Object before = get(c, null, "mine");
        set(c, "others", Map.of());
        set(c, "mine", call(look, "of", "none/none/red"));
        ItemQuads normal = quads(draw(mc, pick, ItemDisplayContext.GROUND, mc.player));
        int all = 0, bad = 0;
        for (Object o : Class.forName("mbutils.modules.Look$Coating", true, c.getClassLoader()).getEnumConstants()) if (((Enum<?>) o).ordinal() > 0) { all++; if (call(coat, "dress", normal, o) == null) bad++; }
        set(c, "mine", call(look, "of", "haki/lightning/black_red"));
        // One this version doesn't know, and a broken id, are left out.
        var read = (Map<?, ?>) call(c, "read", "{\"v\":1,\"looks\":{\"00000000000000010000000000000002\":\"frost/none/red\",\"00000000000000010000000000000003\":\"new/none/red\",\"x\":\"frost/none/red\"}}");
        set(c, "others", read);
        String r = "coatings " + all + " bad " + bad + "; mine " + look(draw(mc, pick, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, mc.player)) + "; menu " + look(draw(mc, pick, ItemDisplayContext.GUI, mc.player))
                + "; shop " + look(draw(mc, copy, ItemDisplayContext.GUI, mc.player)) + "; friend " + look(draw(mc, copy, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, friend))
                + "; stranger " + look(draw(mc, copy, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, stranger));
        m.enabled = false;
        r += "; off " + look(draw(mc, pick, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, mc.player)) + "; read " + read.size();
        m.enabled = true;
        set(c, "mine", before);
        set(c, "others", Map.of());
        mc.player.getInventory().setItem(8, ItemStack.EMPTY);
        return r;
    }
}
