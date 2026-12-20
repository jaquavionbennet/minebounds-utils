import java.util.*;
import mbutils.MbUtils;
import mbutils.event.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.input.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/** Goes through the game's own methods, to see that every mixin reports what it should, once, and that canceling works. */
public class Hooks {
    static List<String> seen = new ArrayList<>();
    static boolean cancel;
    static <E extends Event> void on(Class<E> type, String name) {
        MbUtils.listen(type, e -> {
            seen.add(name);
            if (cancel && e instanceof Event.Cancelable c) c.setCanceled(true);
        });
    }
    static String take() { String r = String.join(" ", seen); seen.clear(); return r; }
    static void scroll(Minecraft mc) throws Exception {
        for (var m : MouseHandler.class.getDeclaredMethods()) if (m.getName().equals("onScroll")) { m.setAccessible(true); m.invoke(mc.mouseHandler, mc.getWindow().handle(), 0d, 1d); }
    }
    static class Plain extends Screen {
        String got = "";
        Plain(String name) { super(Component.literal(name)); }
        @Override public boolean keyPressed(KeyEvent e) { got += "k"; return e.key() == 'A'; }
        @Override public boolean charTyped(CharacterEvent e) { got += "c"; return true; }
        @Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) { got += "m"; return true; }
        @Override public boolean mouseScrolled(double x, double y, double h, double v) { got += "s"; return true; }
        @Override public void removed() { got += "x"; }
        void again() { rebuildWidgets(); }
    }
    static Object field(String name, Minecraft mc) throws Exception { var f = Minecraft.class.getDeclaredField(name); f.setAccessible(true); return f.get(mc); }
    static void input(Minecraft mc, Screen s) throws Exception {
        long w = mc.getWindow().handle();
        mc.keyboardHandler.keyPress(w, 1, new KeyEvent('A', 0, 0, false));
        mc.keyboardHandler.keyPress(w, 1, new KeyEvent('B', 0, 0, false));
        mc.keyboardHandler.charTyped(w, new CharacterEvent('c'));
        mc.mouseHandler.onButton(w, new MouseButtonInfo(1, 0), 1);
        scroll(mc);
    }

    public static Object run(Minecraft mc) throws Exception {
        mc.gui.setScreen(null);
        on(ScreenEvent.Opening.class, "open");
        on(ScreenEvent.Init.Post.class, "init");
        on(ScreenEvent.KeyPressed.Pre.class, "key");
        on(ScreenEvent.KeyPressed.Post.class, "unused");
        on(ScreenEvent.CharacterTyped.Pre.class, "char");
        on(ScreenEvent.MouseButtonPressed.Pre.class, "click");
        on(ScreenEvent.MouseScrolled.Pre.class, "scroll");
        on(InputEvent.MouseButton.Pre.class, "mouse");
        on(InputEvent.Key.class, "game-key");
        on(InputEvent.InteractionKeyMappingTriggered.class, "interact");
        on(PlayerInteractEvent.LeftClickBlock.class, "hit");
        List<String> r = new ArrayList<>();
        Plain a = new Plain("a"), b = new Plain("b");
        mc.gui.setScreen(a);
        a.again();
        a.resize(a.width, a.height);
        r.add("screen: " + take());
        input(mc, a);
        r.add("input: " + take() + " screen got " + a.got);
        cancel = true;
        a.got = "";
        input(mc, a);
        mc.gui.setScreen(b);
        r.add("canceled: " + take() + " screen got " + (a.got.isEmpty() ? "nothing" : a.got) + ", still open " + (mc.gui.screen() == a));
        cancel = false;
        MbUtils.listen(ScreenEvent.Opening.class, e -> { if (e.getNewScreen() == b) e.setNewScreen(new ChatScreen("", false)); });
        mc.gui.setScreen(b);
        r.add("replaced: " + take() + " " + mc.gui.screen().getClass().getSimpleName() + " old got " + a.got);
        mc.gui.setScreen(null);
        r.add("back to the game: " + take());
        BlockPos at = mc.player.blockPosition().offset(0, 0, 2);
        mc.level.setBlock(at, Blocks.OBSIDIAN.defaultBlockState(), 3);
        mc.gameMode.startDestroyBlock(at, Direction.NORTH);
        r.add("creative: " + take());
        mc.gameMode.setLocalMode(GameType.SURVIVAL);
        mc.player.getAbilities().instabuild = false;
        mc.level.setBlock(at, Blocks.OBSIDIAN.defaultBlockState(), 3);
        var delay = net.minecraft.client.multiplayer.MultiPlayerGameMode.class.getDeclaredField("destroyDelay");
        delay.setAccessible(true);
        delay.set(mc.gameMode, 0);
        for (int i = 0; i < 4; i++) mc.gameMode.continueDestroyBlock(at, Direction.NORTH);
        mc.gameMode.stopDestroyBlock();
        mc.gameMode.setLocalMode(GameType.CREATIVE);
        mc.player.getAbilities().instabuild = true;
        r.add("held for 4 ticks: " + take());
        mc.hitResult = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at), Direction.NORTH, at, false);
        for (String name : List.of("startAttack", "startUseItem", "pickBlockOrEntity")) {
            var m = Minecraft.class.getDeclaredMethod(name);
            m.setAccessible(true);
            mc.gameMode.stopDestroyBlock();
            m.invoke(mc);
            r.add(name + ": " + take());
        }
        mc.level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
        mc.gui.setScreen(null);
        return String.join("\n", r);
    }
}
