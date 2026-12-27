package dev.primordia.neoforge.client;

import dev.primordia.core.nest.NestShots;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static dev.primordia.neoforge.client.PlaceScreen.EDGE;
import static dev.primordia.neoforge.client.PlaceScreen.SOFT;
import static dev.primordia.neoforge.client.PlaceScreen.WHITE;

/**
 * A Nest's stores over the real Nest, seen close with what is in them lying before it (docs/nest.md, "The Nest screen"): their slots and your
 * own at the foot of the window, side by side, or one over the other in a narrow one. The menu's slots are the store's, then your
 * inventory's 27 and your hotbar's 9.
 */
abstract class StoresScreen<M extends AbstractContainerMenu> extends AbstractContainerScreen<M> implements CampView.Shown {
    private static final int GRID = 9 * 18, GAP = 24;
    private List<FinePress> pages = List.of();
    @Nullable private NestView.Look look;
    /** The top left corners of both grids, and whether they are side by side. */
    private int storeX, storeY, bagX, bagY;
    double w, h;

    StoresScreen(M menu, Inventory inv, Component title) { super(menu, inv, title); }

    /** The Nest that is looked at, or null when these stores are open without one. */
    @Nullable
    abstract BlockPos nest();

    abstract boolean camp();

    /** How many of the menu's slots are the store's. */
    abstract int open();

    /** How many rows the store has once it is all open. */
    abstract int rows();

    /** What a row says that isn't open yet. */
    String locked(int row) { return ""; }

    abstract String heading();

    /** What is kept that isn't in a slot: the food. */
    abstract List<ItemStack> beside();

    /** Writes on the picture. {@code y} is where the lines under the heading start. */
    abstract void say(Fine f, double y);

    private void frame() {
        NestFrame.camp = camp();
        if (nest() != null) NestFrame.at(nest());
    }

    @Override
    protected void init() {
        imageWidth = width; // the slots are placed from the window's own corner
        imageHeight = height;
        super.init();
        font = Tidepool.font();
        w = Fine.from(width);
        h = Fine.from(height);
        boolean beside = width >= 2 * GRID + GAP + 2 * EDGE;
        bagX = beside ? width / 2 + GAP / 2 : (width - GRID) / 2;
        bagY = height - 84;
        storeX = beside ? bagX - GAP - GRID : bagX;
        storeY = beside ? bagY : bagY - 16 - rows() * 18;
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot s = menu.slots.get(i);
            int in = i - open();
            s.x = 1 + (in < 0 ? storeX + i % 9 * 18 : bagX + in % 9 * 18);
            s.y = 1 + (in < 0 ? storeY + i / 9 * 18 : in < 27 ? bagY + in / 9 * 18 : bagY + 58);
        }
        if (nest() == null) return;
        frame();
        pages = NestFrame.words(NestFrame.TAB_STORES, nest());
        pages.forEach(this::addRenderableWidget);
        NestFrame.lay(pages, w);
        look();
    }

    private void look() {
        double[] foot = PlaceScreen.bottom(nest());
        if (look == null) look = NestView.look(nest(), dir -> List.of(new NestView.Try(NestShots.stores(foot, dir), 0)), dir -> {
            List<Vec3> out = new ArrayList<>(List.of(Vec3.atBottomCenterOf(nest()).add(0, 1.1, 0)));
            for (double[] a : NestShots.goods(foot, dir, NestShots.GOODS)) out.add(CampView.floor(a).add(0, 0.2, 0));
            return out;
        });
        CampView.to(look.shot());
        // Whoever stands before the goods or the viewer is left out meanwhile.
        var without = new HashSet<Integer>();
        Vec3 eye = new Vec3(look.shot().eye()[0], look.shot().eye()[1], look.shot().eye()[2]);
        var near = new net.minecraft.world.phys.AABB(nest().getCenter(), eye).inflate(1);
        for (var e : minecraft.level.entitiesForRendering()) if (e instanceof dev.primordia.neoforge.entity.CreatureEntity && e.getBoundingBox().intersects(near)) without.add(e.getId());
        CampView.cast(List.of(), without);
        List<ItemStack> lie = new ArrayList<>(beside());
        for (int i = 0; i < open(); i++) {
            ItemStack s = menu.slots.get(i).getItem();
            if (!s.isEmpty() && lie.stream().noneMatch(q -> q.is(s.getItem()))) lie.add(s.copyWithCount(1));
        }
        CampView.more(NestView.goods(nest(), look.dir(), lie));
    }

    static List<ItemStack> food(int food) { return food > 0 ? List.of(new ItemStack(Items.APPLE)) : List.of(); }

    /** Struck while they look, the player is back in their own eyes at once. */
    @Override
    protected void containerTick() {
        if (nest() == null) return;
        if (minecraft.player.hurtTime > 0) onClose();
        else look();
    }

    @Override
    public void removed() {
        super.removed();
        CampView.more(null);
        if (!(minecraft.screen instanceof CampView.Shown)) CampView.end();
    }

    /** Letting go of a stack anywhere but by the slots drops it. */
    @Override
    protected boolean hasClickedOutside(double mx, double my, int left, int top, int button) {
        return mx < storeX - 6 || mx > bagX + GRID + 6 || my < Math.min(storeY, bagY) - 16;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) { renderBg(g, partial, mouseX, mouseY); }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        if (nest() != null) frame();
        super.render(g, mouseX, mouseY, partial);
        renderTooltip(g, mouseX, mouseY);
    }

    /** Whether there is room for words over the slots. */
    boolean room() { return Math.min(storeY, bagY) > 120; }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        if (nest() == null) Tidepool.scrim(g, width, height);
        int top = Math.min(storeY, bagY);
        try (Fine f = Fine.open(g)) {
            g.fillGradient(0, 0, (int) Math.ceil(w), 60, 0x8A120B08, 0x00120B08);
            double from = Fine.from(top - 44);
            f.shade(0, from, w, h - from, 0xC8120B08, true);
            f.say(Tidepool.title(Tidepool.fitTitle(font, heading(), (int) (w * 0.6))), EDGE, 24, WHITE, 0);
            say(f, 39);
            f.say(Component.literal(NestSceneScreen.tr(camp() ? "in_camp" : "in_nest")), Fine.from(storeX), Fine.from(storeY) - 12, SOFT, 0);
            f.say(Component.literal(Tidepool.tr("nest.stores.carry")), Fine.from(bagX), Fine.from(bagY) - 12, SOFT, 0);
        }
        for (Slot s : menu.slots) {
            g.fill(s.x - 1, s.y - 1, s.x + 17, s.y + 17, 0xB0120B08);
            g.fill(s.x, s.y, s.x + 16, s.y + 16, 0xB0392B22);
        }
        for (int row = open() / 9; row < rows(); row++) {
            int y = storeY + row * 18;
            g.fill(storeX, y, storeX + GRID, y + 17, 0x70120B08);
            Tidepool.icon(g, "lock", storeX + 5, y + 4);
            g.drawString(font, locked(row), storeX + 18, y + 5, 0xFF9C8A70, false);
        }
    }

    /** A name over a spot in the picture, with a line under it. */
    void tag(Fine f, Vec3 at, String line, int colour, String under) {
        double[] s = CampView.on(at);
        if (s == null || s[0] < 0 || s[0] > 1 || s[1] < 0 || s[1] > 1) return;
        double wide = Math.max(font.width(line), font.width(under)) + 8, high = under.isEmpty() ? 12 : 22, x = Math.clamp(s[0] * w - wide / 2, EDGE, Math.max(EDGE, w - EDGE - wide)), y = s[1] * h - high;
        if (y < 66 && x < w * 0.6 || y < 20 || y + high > Fine.from(Math.min(storeY, bagY)) - 14) return;
        f.box(x, y, wide, high, 0x96160F0B);
        f.say(Component.literal(line), x + wide / 2, y + 2, colour, 0.5);
        if (!under.isEmpty()) f.say(Component.literal(under), x + wide / 2, y + 12, SOFT, 0.5);
    }

    void line(Fine f, String icon, String text, double y, int colour) {
        if (!icon.isEmpty()) f.icon(icon, EDGE, y);
        double x = EDGE + (icon.isEmpty() ? 0 : 12);
        f.say(Component.literal(Tidepool.fit(font, text, (int) (w - x - EDGE))), x, y, colour, 0);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // They are part of the background.
    }
}
