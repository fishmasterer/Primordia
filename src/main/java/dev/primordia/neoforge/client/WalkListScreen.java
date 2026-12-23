package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.ship.Lines;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.WalkRules;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Walk mode's list (the inventory key): every module the builder may use, by kind, to put in the slot that is picked; and
 * Build, the Overview, the mirror, the dark yard and Leave. The game goes on behind it.
 */
public final class WalkListScreen extends Screen {
    private static final int ROW = 16, COL = 104;
    private double scroll;
    private int listTop, listBottom;
    private final List<Button> moduleButtons = new ArrayList<>();
    private final Map<Button, String> modules = new HashMap<>();
    /** The mark each line was turned to, kept while the game runs. */
    private static final Map<String, String> MARKS = new HashMap<>();

    public WalkListScreen() {
        super(Component.literal(Tidepool.tr("voyage.walk.list")));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        moduleButtons.clear();
        modules.clear();
        int y = 8, x = 8;
        Button build = Button.builder(Component.literal(Tidepool.tr("voyage.walk.build")), b -> {
            WalkClient.send("build", "", 0, 0, 0, 0);
            onClose();
        }).bounds(x, y, 60, 18).tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.walk.build.tip")))).build();
        build.active = WalkClient.buildable();
        addRenderableWidget(build);
        x += 64;
        addRenderableWidget(Button.builder(Component.literal(Tidepool.tr("voyage.walk.overview")), b -> {
            WalkClient.send("overview", "", 0, 0, 0, 0);
            onClose();
        }).bounds(x, y, 70, 18).tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.walk.overview.tip")))).build());
        x += 74;
        addRenderableWidget(Button.builder(Component.literal(Tidepool.tr(WalkClient.mirror() ? "voyage.walk.mirror_on" : "voyage.walk.mirror_off")), b -> {
            WalkClient.mirror(!WalkClient.mirror());
            rebuildWidgets();
        }).bounds(x, y, 70, 18).build());
        x += 74;
        addRenderableWidget(Button.builder(Component.literal(Tidepool.tr(PrimordiaClientConfig.WALK_DARK.get() ? "voyage.walk.dark_on" : "voyage.walk.dark_off")), b -> {
            PrimordiaClientConfig.WALK_DARK.set(!PrimordiaClientConfig.WALK_DARK.get());
            rebuildWidgets();
        }).bounds(x, y, 80, 18).build());
        x += 84;
        addRenderableWidget(Button.builder(Component.literal(Tidepool.tr("voyage.walk.leave_keep")), b -> {
            WalkClient.send("leave", "keep", 0, 0, 0, 0);
            onClose();
        }).bounds(x, y, 70, 18).tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.walk.leave_keep.tip")))).build());
        x += 74;
        addRenderableWidget(Button.builder(Component.literal(Tidepool.tr("voyage.walk.leave_drop")), b -> {
            WalkClient.send("leave", "drop", 0, 0, 0, 0);
            onClose();
        }).bounds(x, y, 70, 18).tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.walk.leave_drop.tip")))).build());
        x += 74;
        if (WalkClient.built().of(ModuleKind.BAY_DOOR).isEmpty()) x -= 74;
        else addRenderableWidget(Button.builder(Component.literal(Tidepool.tr("voyage.walk.inside")), b -> {
            WalkClient.send("inside", "", 0, 0, 0, 0);
            onClose();
        }).bounds(x, y, 70, 18).tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.walk.inside.tip")))).build());

        // The modules, in columns by kind.
        listTop = 40;
        listBottom = height - 8;
        int cols = Math.max(1, (width - 16) / COL), col = 0, rowY = listTop;
        List<int[]> heights = new ArrayList<>();
        for (int c = 0; c < cols; c++) heights.add(new int[]{listTop});
        for (ModuleKind k : ModuleKind.values()) {
            List<String> ids = WalkRules.rows(k, WalkClient.found(), WalkClient.built(), MARKS);
            if (ids.isEmpty()) continue;
            // The shortest column takes the next kind.
            int best = 0;
            for (int c = 1; c < cols; c++) if (heights.get(c)[0] < heights.get(best)[0]) best = c;
            int cx = 8 + best * COL, cy = heights.get(best)[0];
            cy += 12; // the kind's name
            for (String id : ids) {
                ModuleVariant v = Modules.get(id).orElseThrow();
                Button b = Button.builder(Component.literal(v.name()), btn -> {
                    WalkClient.hold(id);
                    Tidepool.click();
                    onClose();
                }).bounds(cx, cy, COL - 6, ROW - 2).tooltip(Tooltip.create(Component.literal(v.name() + "\n" + v.description()
                        + (v.line().isEmpty() ? "" : "\n" + Tidepool.tr("voyage.walk.list.marks"))))).build();
                moduleButtons.add(b);
                modules.put(b, id);
                addRenderableWidget(b);
                cy += ROW;
            }
            heights.get(best)[0] = cy + 4;
            kinds.add(new Object[]{k, cx, heights.get(best)[0] - ids.size() * ROW - 4 - 12});
        }
        place();
    }

    private final List<Object[]> kinds = new ArrayList<>();

    @Override
    protected void rebuildWidgets() {
        kinds.clear();
        super.rebuildWidgets();
    }

    /** The list moved by the wheel; what falls outside it is hidden. */
    private void place() {
        for (Button b : moduleButtons) b.visible = b.getY() >= listTop && b.getY() + b.getHeight() <= listBottom;
    }

    /** The right button turns a line's row to its next mark, with Shift to the one before; past the last comes the first. */
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 1) for (Button b : moduleButtons) {
            if (!b.visible || !b.isMouseOver(mx, my) || Lines.of(modules.get(b)).isEmpty()) continue;
            String id = modules.get(b), to = WalkRules.mark(id, hasShiftDown() ? -1 : 1, WalkClient.found(), WalkClient.built());
            if (to.equals(id)) to = WalkRules.mark(id, hasShiftDown() ? 999 : -999, WalkClient.found(), WalkClient.built());
            MARKS.put(Lines.of(to), to);
            Tidepool.click();
            rebuildWidgets();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int by = (int) (dy * ROW);
        int lowest = moduleButtons.stream().mapToInt(b -> b.getY() + b.getHeight()).max().orElse(listBottom);
        int highest = moduleButtons.stream().mapToInt(Button::getY).min().orElse(listTop);
        if (by < 0 && lowest + by < listBottom - ROW) by = Math.min(0, listBottom - ROW - lowest);
        if (by > 0 && highest + by > listTop + 12) by = Math.max(0, listTop + 12 - highest);
        if (by == 0) return true;
        for (Button b : moduleButtons) b.setY(b.getY() + by);
        for (Object[] k : kinds) k[2] = (int) k[2] + by;
        for (Button b : moduleButtons) b.visible = b.getY() >= listTop && b.getY() + b.getHeight() <= listBottom;
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        g.fill(0, 0, width, height, 0xD0060C10);
        for (Object[] k : kinds) {
            int y = (int) k[2];
            if (y >= listTop - 2 && y <= listBottom) g.drawString(font, ((ModuleKind) k[0]).title, (int) k[1], y, 0xFFFFD65A, false);
        }
        g.drawString(font, Tidepool.tr("voyage.walk.list.hint", WalkClient.selected() + 1), 8, 29, 0xFFB8CCD2, false);
        super.render(g, mouseX, mouseY, partial);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        // The ship stays in sight behind the list.
    }
}
