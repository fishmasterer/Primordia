package dev.primordia.neoforge.client.editor;

import dev.primordia.neoforge.client.ui.Hide;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartTiers;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The editor's shelf: one row of pictures along the bottom of the screen, each a part to put on or a whole body to wear, with
 * its DNA cost or a lock. The tiers of a part share its tile, with a number to press for each; the best one is picked at first.
 * Click a part to add it where it fits, or drag it out onto the creature to put it exactly there.
 */
final class Shelf extends AbstractWidget {
    /**
     * A whole body.
     *
     * @param id     its part, or null for the classic one built from the spine
     * @param tip    what it is, a line each
     * @param locked not found yet
     */
    record Body(String id, String name, String tip, boolean locked) {}

    /** A part with all its tiers, or a body (then {@code line} is null). */
    record Tile(List<PartDefinition> line, Body body) {
        static Tile of(List<PartDefinition> line) { return new Tile(line, null); }

        static Tile of(Body body) { return new Tile(null, body); }
    }

    /** What the editor hears from the shelf. */
    interface Host {
        void add(PartDefinition def);
        String name(PartDefinition def);
        void wear(Body body);
        /** The mouse is carrying {@code def} at (mx, my); the editor takes it once it's over the creature. */
        void carry(PartDefinition def, double mx, double my);
        /** The press ended without a placement: drop whatever was carried. */
        void dropCarry();
    }

    /** Where the row is scrolled to and which tile the controller is on, kept by the editor while it is open again and again. */
    static final class Place {
        double scroll;
        int cursor;
    }

    private static final int GAP = 3, TIER_W = 11;
    /** The tier picked for a part with several, by its tier I id, kept while the game runs. */
    private static final Map<String, Integer> PICKED = new HashMap<>();

    private final List<Tile> tiles;
    private final Predicate<PartDefinition> usable;
    private final String worn;
    private final Supplier<Genome> creature;
    private final PartThumbs thumbs;
    private final Place place;
    private final Host host;
    private final int tileW;
    /** Whether the controller points, not the mouse. */
    private final boolean pad;

    private PartDefinition pressed;
    private double pressX, pressY;
    private boolean carrying;

    Shelf(int x, int y, int w, int h, List<Tile> tiles, Predicate<PartDefinition> usable, String worn, Supplier<Genome> creature,
          PartThumbs thumbs, Place place, boolean pad, Host host) {
        super(x, y, w, h, Component.literal(Tidepool.tr("editor.parts")));
        this.tiles = tiles;
        this.usable = usable;
        this.worn = worn;
        this.creature = creature;
        this.thumbs = thumbs;
        this.place = place;
        this.pad = pad;
        this.host = host;
        tileW = h >= NAMED ? 58 : 46;
        clamp();
    }

    /** Tiles at least this tall also have the part's name. */
    static final int NAMED = 60;

    private int stride() { return tileW + GAP; }

    private int maxScroll() { return Math.max(0, tiles.size() * stride() - GAP - width); }

    private void clamp() {
        place.scroll = Math.max(0, Math.min(maxScroll(), place.scroll));
        place.cursor = Math.max(0, Math.min(tiles.size() - 1, place.cursor));
    }

    private int at(double mx, double my) {
        if (mx < getX() || mx >= getX() + width || my < getY() - 3 || my >= getY() + height) return -1;
        double x = mx - getX() + place.scroll;
        int i = (int) (x / stride());
        return i < tiles.size() && x - i * stride() < tileW ? i : -1;
    }

    /** The tile pointed at, by the mouse or by the controller, or -1. */
    private int hot(double mx, double my) {
        return carrying || tiles.isEmpty() ? -1 : pad ? place.cursor : at(mx, my);
    }

    /** The part a tile adds: the tier picked, or the best that can be placed. */
    private PartDefinition chosen(Tile t) {
        Integer tier = PICKED.get(PartTiers.baseOf(t.line().get(0).id()));
        PartDefinition best = t.line().get(0);
        for (PartDefinition d : t.line()) {
            if (!usable.test(d)) continue;
            if (tier != null && PartTiers.tierOf(d.id()) == tier) return d;
            best = d;
        }
        return best;
    }

    /** The tier whose number is under the mouse, or null. */
    private PartDefinition tierAt(double mx, double my) {
        int i = at(mx, my);
        if (i < 0 || tiles.get(i).line() == null || tiles.get(i).line().size() < 2) return null;
        double x = mx - getX() + place.scroll - i * stride() - 3, y = my - getY();
        return x < 0 || x >= tiles.get(i).line().size() * TIER_W || y >= 12 ? null : tiles.get(i).line().get((int) (x / TIER_W));
    }

    /** The part pointed at, or null. */
    PartDefinition part(double mx, double my) {
        int i = hot(mx, my);
        if (i < 0 || tiles.get(i).line() == null) return null;
        PartDefinition t = pad ? null : tierAt(mx, my);
        return t != null ? t : chosen(tiles.get(i));
    }

    /** The body pointed at, or null. */
    Body body(double mx, double my) {
        int i = hot(mx, my);
        return i < 0 ? null : tiles.get(i).body();
    }

    // ---- the controller ---------------------------------------------------------------------------------------

    /** Moves the controller's mark along the row, and the row with it. */
    void step(int dir) {
        if (tiles.isEmpty()) return;
        place.cursor = Math.floorMod(place.cursor + dir, tiles.size());
        double x = place.cursor * stride();
        place.scroll = Math.max(x + tileW + stride() / 2.0 - width, Math.min(x - stride() / 2.0, place.scroll));
        clamp();
    }

    /** Puts on what the controller's mark is at; true if it was a part. */
    boolean putOn() {
        if (tiles.isEmpty()) return false;
        Tile t = tiles.get(place.cursor);
        press(t);
        return t.body() == null;
    }

    private void press(Tile t) {
        if (t.body() != null) {
            if (!t.body().locked()) host.wear(t.body());
        } else if (usable.test(chosen(t))) host.add(chosen(t));
    }

    // ---- drawing ------------------------------------------------------------------------------------------------

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        var font = Tidepool.font();
        Genome body = creature.get();
        int hot = hot(mouseX, mouseY);
        g.enableScissor(getX() - 1, getY() - 4, getX() + width + 1, getY() + height + 1);
        for (int i = (int) (place.scroll / stride()); i < tiles.size(); i++) {
            int x = getX() + i * stride() - (int) place.scroll, y = getY();
            if (x >= getX() + width) break;
            Tile t = tiles.get(i);
            PartDefinition d = t.line() == null ? null : chosen(t);
            boolean ok = d == null ? !t.body().locked() : usable.test(d), on = d == null && java.util.Objects.equals(t.body().id(), worn);
            boolean up = i == hot || d != null && d == pressed;
            Hide.hollow(g, x, y, tileW, height, false, up || on);
            int foot = height >= NAMED ? 21 : 11, room = height - foot, cx = x + tileW / 2, cy = y + 1 + room / 2;
            if (d != null) thumbs.draw(g, d, body, cx, cy, Math.min(tileW, room) - 4);
            else thumbs.drawBody(g, t.body().id(), body, cx, cy, Math.min(tileW, room) + 4); // measured corner to corner, so it fills the tile
            if (!ok) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 200); // the picture has depth of its own
                g.fill(x + 2, y + 2, x + tileW - 2, y + height - 2, 0xA8241510);
            }
            int ty = y + height - 12;
            if (foot > 11 && d != null) {
                String name = Tidepool.fit(font, host.name(d), tileW - 6);
                g.drawString(font, name, cx - font.width(name) / 2, ty - 9, ok ? Hide.CREAM : Hide.DIM, true);
            }
            if (!ok) {
                Tidepool.icon(g, "lock", cx - 4, ty);
                g.pose().popPose();
            } else if (d != null) {
                String c = String.valueOf(d.cost());
                int w = font.width(c) + 11;
                Tidepool.icon(g, "dna", cx - w / 2, ty);
                g.drawString(font, c, cx - w / 2 + 11, ty + 1, Hide.TEAL, true);
            } else {
                String name = Tidepool.fit(font, t.body().name(), tileW - 2);
                g.drawString(font, name, cx - font.width(name) / 2, ty + 1, on ? Hide.GOLD : Hide.DIM, true);
            }
            if (d != null && t.line().size() > 1) for (int k = 0; k < t.line().size(); k++) {
                PartDefinition tier = t.line().get(k);
                int tx = x + 3 + k * TIER_W;
                boolean picked = tier == d, over = !carrying && !pad && tierAt(mouseX, mouseY) == tier;
                if (picked || over) g.fill(tx, y + 2, tx + TIER_W - 1, y + 11, picked ? 0xC0000000 : 0x60000000);
                int n = PartTiers.tierOf(tier.id());
                Hide.notches(g, tx + (TIER_W - 1 - n * 3 + 2) / 2, y + 3, n, picked ? Hide.GOLD : usable.test(tier) ? Hide.CREAM : Hide.FAINT);
            }
        }
        g.disableScissor();
        if (maxScroll() > 0) {
            int full = tiles.size() * stride(), knob = Math.max(16, width * width / full), x = getX() + (int) ((width - knob) * place.scroll / maxScroll());
            g.fill(getX(), getY() + height + 2, getX() + width, getY() + height + 3, 0x80000000);
            g.fill(x, getY() + height + 2, x + knob, getY() + height + 3, Hide.DIM);
        }
    }

    // ---- the mouse ------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int i = active && visible && button == 0 ? at(mx, my) : -1;
        if (i < 0) return false;
        Tile t = tiles.get(i);
        place.cursor = i;
        if (t.body() != null) {
            press(t);
            return true;
        }
        PartDefinition tier = tierAt(mx, my);
        if (tier != null) {
            // A number picks that tier; the tile then adds it.
            if (usable.test(tier)) {
                PICKED.put(PartTiers.baseOf(tier.id()), PartTiers.tierOf(tier.id()));
                Tidepool.click();
            }
            return true;
        }
        PartDefinition d = chosen(t);
        if (!usable.test(d)) return true;
        pressed = d;
        pressX = mx;
        pressY = my;
        carrying = false;
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (pressed == null) return false;
        if (!carrying && Math.hypot(mx - pressX, my - pressY) > 4) carrying = true;
        if (carrying) host.carry(pressed, mx, my);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (pressed == null) return false;
        PartDefinition d = pressed;
        boolean was = carrying;
        pressed = null;
        carrying = false;
        int i = at(mx, my);
        if (was) host.dropCarry();
        else if (i >= 0 && tiles.get(i).line() != null && chosen(tiles.get(i)) == d) host.add(d);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (!isMouseOver(mx, my) || maxScroll() == 0) return false;
        place.scroll -= (sy != 0 ? sy : sx) * stride();
        clamp();
        return true;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        out.add(NarratedElementType.TITLE, getMessage());
    }

    /** A group's tab over the shelf: its name, or a picture of something in it when there is no room for all the names. */
    static final class Tab extends AbstractWidget {
        private final PartDefinition sample;
        private final boolean named, on;
        private final Supplier<Genome> creature;
        private final PartThumbs thumbs;
        private final Runnable open;
        private final Hide.Press face;

        Tab(int x, int y, int w, String name, PartDefinition sample, boolean named, boolean on, Supplier<Genome> creature, PartThumbs thumbs, Runnable open) {
            super(x, on ? y - 2 : y, w, on ? 17 : 15, Component.literal(name)); // the open one is pinned a little higher
            face = Hide.tab(named ? name : "", () -> {}).on(() -> on);
            this.sample = sample;
            this.named = named;
            this.on = on;
            this.creature = creature;
            this.thumbs = thumbs;
            this.open = open;
            if (!named) setTooltip(net.minecraft.client.gui.components.Tooltip.create(getMessage()));
        }

        @Override
        public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) { Tidepool.click(); }

        @Override
        public void onClick(double mx, double my) { open.run(); }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            face.setFocused(isFocused());
            face.at(getX(), getY()).wide(width).tall(height).render(g, mouseX, mouseY, partialTick);
            if (named) return;
            int cx = getX() + width / 2, cy = getY() + height / 2;
            if (sample == null) thumbs.drawBody(g, null, creature.get(), cx, cy, 20);
            else thumbs.draw(g, sample, creature.get(), cx, cy, 15);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }
}
