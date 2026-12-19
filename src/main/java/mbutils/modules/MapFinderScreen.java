package mbutils.modules;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import mbutils.modules.MapFinder.Place;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;

/** Mine letters, a search box, one filter button per icon, and the matching places nearest first. */
final class MapFinderScreen extends Screen {
    private static final int ROW = 22, LIST_TOP = 92;

    private String search = "";
    /** Icon to show, or null for everything. */
    private String icon;
    private int scroll;
    /** The undiscovered mine letter being looked for, or 0. */
    private char wanted;
    private String note = "Click a place to get directions.";

    MapFinderScreen() {
        super(Component.literal("Map finder"));
    }

    @Override
    protected void init() {
        int step = Math.min(22, (width - 8) / 26), left = width / 2 - 13 * step;
        for (int i = 0; i < 26; i++) {
            char letter = (char) ('A' + i);
            Place mine = MapFinder.places.stream().filter(p -> p.isMine(letter)).findFirst().orElse(null);
            addRenderableWidget(Button.builder(Component.literal("" + letter).withColor(mine == null ? 0x808080 : 0x9BF5A6), b -> {
                if (mine != null) {
                    choose(mine);
                } else {
                    wanted = letter;
                    note = "Mine " + letter + " is one of these. Know which? Right-click it to label it " + letter + ".";
                    show("?");
                }
            }).bounds(left + i * step, 22, step - 2, 20).tooltip(Component.literal(mine == null ? "Mine " + letter + ": not discovered yet" : mine.title())).build());
        }

        EditBox box = new EditBox(font, width / 2 - 150, 46, 190, 18, Component.literal("Search"));
        box.setHint(Component.literal("Search names, mobs, levels"));
        box.setValue(search);
        box.setResponder(s -> {
            if (s.equals(search)) return;
            search = s;
            scroll = 0;
            rebuild();
        });
        addRenderableWidget(box);
        setInitialFocus(box);
        addRenderableWidget(Button.builder(Component.literal("Open world map"), b -> {
            minecraft.gui.setScreen(null);
            minecraft.player.connection.sendCommand("worldmap");
        }).bounds(width / 2 + 46, 45, 104, 20).build());

        List<Place> icons = MapFinder.places.stream().collect(java.util.stream.Collectors.toMap(p -> p.icon, p -> p, (a, b) -> a, java.util.TreeMap::new))
                .values().stream().filter(p -> !p.mine()).toList();
        int x = width / 2 - (icons.size() + 1) * 12;
        addRenderableWidget(Button.builder(Component.literal("All"), b -> show(null)).bounds(x, 68, 22, 20).build());
        for (Place p : icons) {
            x += 24;
            addRenderableWidget(Button.builder(p.iconText(), b -> show(p.icon)).bounds(x, 68, 22, 20).build()).active = !p.icon.equals(icon);
        }

        List<Place> found = found();
        int visible = Math.max(1, (height - LIST_TOP - 18) / ROW);
        scroll = Math.clamp(scroll, 0, Math.max(0, found.size() - visible));
        for (int i = 0; i < visible && scroll + i < found.size(); i++) {
            Place p = found.get(scroll + i);
            String text = "  " + p.title() + (p.detail == null ? "" : " - " + p.detail) + "  " + MapFinder.distance(p, MapFinder.here) + "m";
            addRenderableWidget(Button.builder(p.iconText().append(Component.literal(text).withStyle(s -> s.withFont(FontDescription.DEFAULT))), b -> choose(p))
                    .bounds(width / 2 - 150, LIST_TOP + i * ROW, 300, 20).tooltip(Component.literal(p.x + ", " + p.z)).build());
        }
    }

    private List<Place> found() {
        String wanted = search.strip().toLowerCase(Locale.ROOT);
        Predicate<Place> matches = p -> (icon == null || icon.equals(p.icon))
                && (wanted.isEmpty() || (p.title() + " " + p.detail).toLowerCase(Locale.ROOT).contains(wanted));
        return MapFinder.places.stream().filter(matches)
                // Named places first unless one kind is picked: most icons have no name until they're hovered once.
                .sorted(Comparator.comparing((Place p) -> icon == null && p.name == null).thenComparingInt(p -> MapFinder.distance(p, MapFinder.here))).toList();
    }

    private void show(String only) {
        icon = only;
        search = "";
        scroll = 0;
        rebuild();
    }

    private void choose(Place p) {
        MapFinder.target = p;
        onClose();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int row = ((int) event.y() - LIST_TOP) / ROW;
        if (event.buttonInfo().isRightMouse() && wanted != 0 && "?".equals(icon) && event.y() >= LIST_TOP && Math.abs(event.x() - width / 2.0) < 150 && scroll + row < found().size()) {
            MapFinder.label(found().get(scroll + row), wanted);
            note = "Labelled Mine " + wanted + ". It's under " + wanted + " above now.";
            wanted = 0;
            rebuild();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void rebuild() {
        clearWidgets();
        init();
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
        graphics.centeredText(font, MapFinder.places.isEmpty() ? "Nothing yet: open the world map and look around, places are saved as you go." : note, width / 2, 8, 0xFFFFFFFF);
        if (MapFinder.target != null) graphics.centeredText(font, "Directions set to " + MapFinder.target.title(), width / 2, height - 12, 0xFFFFD36B);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
