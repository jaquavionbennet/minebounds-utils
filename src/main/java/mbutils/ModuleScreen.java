package mbutils;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Right Shift menu: one row per module with an on/off button and a key button. Scroll for more. */
final class ModuleScreen extends Screen {
    private static final int ROW = 24, TOP = 36;
    private int scroll;
    private Module binding;

    ModuleScreen() {
        super(Component.literal("MineBounds Utils"));
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(Component.literal("Patch"), b -> Patch.choose()).bounds(width - 50, 6, 44, 20)
                .tooltip(Tooltip.create(Component.literal("Load a newer version into the running game: choose the jar you downloaded from our GitHub releases page, or drop it on this screen. It lasts until you restart. To keep it, also put it in your mods folder."))).build());
        int visible = Math.max(1, (height - TOP - 10) / ROW);
        scroll = Math.clamp(scroll, 0, Math.max(0, Modules.all().size() - visible));
        for (int i = 0; i < visible && scroll + i < Modules.all().size(); i++) {
            Module m = Modules.all().get(scroll + i);
            int y = TOP + i * ROW;
            addRenderableWidget(Button.builder(Component.literal(m.name + (m.reactive ? " (automatic): " : ": ") + (m.enabled ? "ON" : "OFF")),
                            b -> { m.enabled = !m.enabled; Modules.save(); rebuild(); })
                    .bounds(width / 2 - 150, y, 210, 20).tooltip(Component.literal(m.description)).build());
            addRenderableWidget(Button.builder(binding == m ? Component.literal("Press a key") : m.key.getDisplayName(),
                            b -> { binding = m; rebuild(); })
                    .bounds(width / 2 + 64, y, 86, 20).tooltip(Component.literal("Click, then press a key. Escape clears it.")).build());
        }
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        if (files.size() == 1) Patch.open(files.getFirst());
    }

    private void rebuild() {
        clearWidgets();
        init();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (binding == null) return super.keyPressed(event);
        binding.key = event.key() == InputConstants.KEY_ESCAPE ? InputConstants.UNKNOWN : InputConstants.getKey(event);
        binding = null;
        Modules.save();
        rebuild();
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        scroll -= (int) Math.signum(dy);
        rebuild();
        return true;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(font, title, width / 2, 10, 0xFFFFFFFF);
        boolean patched = !MbUtils.running().equals(MbUtils.installed());
        right(graphics, patched ? MbUtils.running() + " patched" : MbUtils.running(), patched ? 7 : 12, patched ? 0xFF9BF5A6 : 0xFFAAAAAA);
        if (patched) right(graphics, MbUtils.installed() + " installed", 17, 0xFFAAAAAA);
        graphics.centeredText(font, Patch.status, width / 2, 27, Patch.failed ? 0xFFFF8080 : 0xFFAAAAAA);
        if (Modules.all().isEmpty()) graphics.centeredText(font, "No modules yet", width / 2, height / 2, 0xFFAAAAAA);
    }

    private void right(GuiGraphicsExtractor graphics, String text, int y, int color) {
        graphics.text(font, text, width - 56 - font.width(text), y, color, true);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
