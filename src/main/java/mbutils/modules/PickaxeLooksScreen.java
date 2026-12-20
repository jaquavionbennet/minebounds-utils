package mbutils.modules;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;

/** On the left only, so that the player sees every choice on the pickaxe in their own hand right away. */
final class PickaxeLooksScreen extends Screen {
    private static final int COLUMNS = 3, WIDTH = 78, LINE = 15, LEFT = 8;
    private final Look before = PickaxeLooks.mine;
    private final boolean shared = PickaxeLooks.settings.share;
    private int y, effects, colors;

    PickaxeLooksScreen() {
        super(Component.literal("Pickaxe looks"));
    }

    @Override
    protected void init() {
        y = 18;
        Look now = PickaxeLooks.mine;
        row(Look.Coating.values(), now.coating(), c -> new Look(c, now.effect(), now.colors()));
        effects = y += 13;
        row(Look.Effect.values(), now.effect(), e -> new Look(now.coating(), e, now.colors()));
        colors = y += 13;
        row(Look.Colors.values(), now.colors(), c -> new Look(now.coating(), now.effect(), c));
        y += 5;
        addRenderableWidget(Button.builder(Component.literal("Surprise me"), b -> choose(new Look(any(Look.Coating.values()), any(Look.Effect.values()), any(Look.Colors.values()))))
                .bounds(LEFT, y, 80, 14).build());
        addRenderableWidget(Button.builder(Component.literal("Others can see it: " + (PickaxeLooks.settings.share ? "ON" : "OFF")), b -> {
            PickaxeLooks.settings.share = !PickaxeLooks.settings.share;
            rebuildWidgets();
        }).bounds(LEFT + 83, y, 150, 14).tooltip(Tooltip.create(Component.literal("On: your account's id and this look are sent to our server, and players with this mod see it on your pickaxe. Off: they're deleted there."))).build());
    }

    private interface With<T> {
        Look look(T choice);
    }

    private <T extends Enum<T>> void row(T[] choices, T chosen, With<T> with) {
        for (int i = 0; i < choices.length; i++) {
            T c = choices[i];
            int color = c instanceof Look.Colors k && k.glow != 0 ? k.glow : 0xFFFFFF;
            Component name = Component.literal(name(c)).withColor(color).withStyle(s -> s.withUnderlined(c == chosen));
            addRenderableWidget(Button.builder(name, b -> choose(with.look(c))).bounds(LEFT + i % COLUMNS * WIDTH, y + i / COLUMNS * LINE, WIDTH - 1, LINE - 1).build()).active = c != chosen;
        }
        y += (choices.length + COLUMNS - 1) / COLUMNS * LINE;
    }

    static String name(Enum<?> choice) {
        String n = choice.name().toLowerCase(Locale.ROOT).replace("black_", "black & ");
        return Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    private static <T> T any(T[] of) {
        return of[ThreadLocalRandom.current().nextInt(of.length)];
    }

    private void choose(Look look) {
        PickaxeLooks.mine = look;
        rebuildWidgets();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        graphics.fill(0, 0, LEFT * 2 + COLUMNS * WIDTH, height, 0xB0101018);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.text(font, "Coating", LEFT, 6, 0xFFFFFFFF, true);
        graphics.text(font, "Effect", LEFT, effects - 11, 0xFFFFFFFF, true);
        graphics.text(font, "Effect colors", LEFT, colors - 11, 0xFFFFFFFF, true);
        if (!minecraft.player.getMainHandItem().is(ItemTags.PICKAXES)) graphics.text(font, "Hold your pickaxe to see it.", LEFT * 3 + COLUMNS * WIDTH, 8, 0xFFFFD36B, true);
    }

    @Override
    public void removed() {
        PickaxeLooks.chosen(before, shared);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
