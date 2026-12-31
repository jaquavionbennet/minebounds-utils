package mbutils;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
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
        graphics.text(font, MbUtils.version(), width - 6 - font.width(MbUtils.version()), 12, 0xFFAAAAAA, true);
        if (Modules.all().isEmpty()) graphics.centeredText(font, "No modules yet", width / 2, height / 2, 0xFFAAAAAA);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
