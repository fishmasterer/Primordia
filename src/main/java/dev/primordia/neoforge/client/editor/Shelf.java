package dev.primordia.neoforge.client.editor;

import dev.primordia.neoforge.client.ui.Hide;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.neoforge.client.ui.Pictures;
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
 * Click a part to add it where it fits, or drag it out onto the creature to put it exactly there. Made weapons lie on it the same way, one tile each.
 */
final class Shelf extends AbstractWidget implements dev.primordia.neoforge.client.Slides {
    /**
     * A whole body.
     *
     * @param id     its part, or null for the classic one built from the spine
     * @param tip    what it is, a line each
     * @param locked not found yet
     */
    record Body(String id, String name, String tip, boolean locked) {}

    /**
     * A made weapon of the player's.
     *
     * @param where what it goes on, or where it is now
     * @param on    on this body
     * @param fits  whether the body has a limb for it
     */
    record Made(Weapon weapon, String name, String where, boolean on, boolean fits) {}

    /** A part with all its tiers, a body or a made weapon: the other two are null. */
    record Tile(List<PartDefinition> line, Body body, Made made) {
        static Tile of(List<PartDefinition> line) { return new Tile(line, null, null); }

        static Tile of(Body body) { return new Tile(null, body, null); }

        static Tile of(Made made) { return new Tile(null, null, made); }
    }

    /** What the editor hears from the shelf. */
    interface Host {
        void add(PartDefinition def);
        String name(PartDefinition def);
        void wear(Body body);
        /** The mouse is carrying {@code def} at (mx, my); the editor takes it once it's over the creature. */
        void carry(PartDefinition def, double mx, double my);
        void putOn(Made made);
        void carry(Made made, double mx, double my);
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
    private final WeaponDrawing weapons;
    private final Place place;
    private final Host host;
    private final int tileW;
    /** Whether the controller points, not the mouse. */
    private final boolean pad;

    private PartDefinition pressed;
    private Made pressedMade;
    private double pressX, pressY;
    private boolean carrying;

    Shelf(int x, int y, int w, int h, List<Tile> tiles, Predicate<PartDefinition> usable, String worn, Supplier<Genome> creature,
          PartThumbs thumbs, WeaponDrawing weapons, Place place, boolean pad, Host host) {
        super(x, y, w, h, Component.literal(Tidepool.tr("editor.parts")));
        this.tiles = tiles;
        this.usable = usable;
        this.worn = worn;
        this.creature = creature;
        this.thumbs = thumbs;
        this.weapons = weapons;
        this.place = place;
        this.pad = pad;
        this.host = host;
        boolean made = !tiles.isEmpty() && tiles.stream().allMatch(t -> t.made() != null); // their names are longer
        tileW = made ? h >= NAMED ? 94 : 72 : h >= NAMED ? 58 : 46;
        clamp();
    }

    /** Tiles at least this tall also have the part's name. */
    static final int NAMED = 60;

    double scrolled() { return place.scroll; }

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
        return x < 0 || x >= tiles.get(i).line().size() * TIER_W || y >= (dev.primordia.neoforge.client.Touch.on() ? 16 : 12) ? null : tiles.get(i).line().get((int) (x / TIER_W));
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

    /** The made weapon pointed at, or null. */
    Made made(double mx, double my) {
        int i = hot(mx, my);
        return i < 0 ? null : tiles.get(i).made();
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
        return t.line() != null;
    }

    private void press(Tile t) {
        if (t.body() != null) {
            if (!t.body().locked()) host.wear(t.body());
        } else if (t.made() != null) host.putOn(t.made());
        else if (usable.test(chosen(t))) host.add(chosen(t));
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
            if (t.made() != null) {
                drawMade(g, body, t.made(), x, y, i == hot || t.made() == pressedMade);
                continue;
            }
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

    private void drawMade(GuiGraphics g, Genome body, Made m, int x, int y, boolean up) {
        var font = Tidepool.font();
        Hide.hollow(g, x, y, tileW, height, false, up || m.on());
        int foot = height >= NAMED ? 21 : 11, room = height - foot, cx = x + tileW / 2, ty = y + height - 12;
        weapons.whole(g, body, m.weapon().design(), cx, y + 1 + room / 2, Math.min(tileW, room) - 2);
        g.flush();
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        if (!m.fits()) g.fill(x + 2, y + 2, x + tileW - 2, y + height - 2, 0x90241510);
        String name = Tidepool.fit(font, m.name(), tileW - 4), where = Tidepool.fit(font, m.where(), tileW - 4);
        g.drawString(font, name, cx - font.width(name) / 2, foot > 11 ? ty - 9 : ty + 1, m.on() && foot == 11 ? Hide.GOLD : m.fits() ? Hide.CREAM : Hide.DIM, true);
        if (foot > 11) g.drawString(font, where, cx - font.width(where) / 2, ty + 1, m.on() ? Hide.GOLD : Hide.DIM, true);
        g.pose().popPose();
    }

    /** A finger slides the row along, one pixel for one, whatever is on it; up off the shelf it carries a tile to the creature, even if it set off along the row. */
    private boolean swiping;
    /** The tile the slide began on. */
    private Tile began;

    @Override
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) {
        swiping = Math.abs(dx) > 2 * Math.abs(dy) || dy > 0;
        return dev.primordia.core.phone.Finger.Slide.DRAG;
    }

    // ---- the mouse ------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int i = active && visible && button == 0 ? at(mx, my) : -1;
        if (i < 0) return false;
        // The start of a slide picks nothing by itself.
        boolean slide = dev.primordia.neoforge.client.Touch.sliding();
        swiping &= slide;
        Tile t = tiles.get(i);
        began = t;
        if (swiping || slide && t.body() != null) {
            pressX = mx;
            pressY = my;
            return true;
        }
        place.cursor = i;
        if (t.body() != null) {
            press(t);
            return true;
        }
        if (t.made() != null) {
            pressedMade = t.made();
            pressX = mx;
            pressY = my;
            carrying = false;
            return true;
        }
        PartDefinition tier = slide ? null : tierAt(mx, my);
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
        if (swiping) {
            if (my >= getY() - 4 || began == null || began.body() != null) {
                place.scroll -= dx;
                clamp();
                return true;
            }
            swiping = false;
            carrying = false;
            pressedMade = began.made();
            pressed = began.line() != null && usable.test(chosen(began)) ? chosen(began) : null;
        }
        if (pressed == null && pressedMade == null) return false;
        if (!carrying && Math.hypot(mx - pressX, my - pressY) > 4) carrying = true;
        if (carrying && pressedMade != null) host.carry(pressedMade, mx, my);
        else if (carrying) host.carry(pressed, mx, my);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        swiping = false;
        if (pressed == null && pressedMade == null) return false;
        PartDefinition d = pressed;
        Made m = pressedMade;
        boolean was = carrying;
        pressed = null;
        pressedMade = null;
        carrying = false;
        int i = at(mx, my);
        if (was) host.dropCarry();
        else if (m != null) {
            if (i >= 0 && tiles.get(i).made() == m) host.putOn(m);
        } else if (i >= 0 && tiles.get(i).line() != null && chosen(tiles.get(i)) == d) host.add(d);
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
        private final Pictures.Painter picture;
        private final boolean named, on;
        private final Runnable open;
        private final Hide.Press face;

        Tab(int x, int y, int w, String name, Pictures.Painter picture, boolean named, boolean on, Runnable open) {
            super(x, on ? y - 2 : y, w, on ? 17 : 15, Component.literal(name)); // the open one is pinned a little higher
            face = Hide.tab(named ? name : "", () -> {}).on(() -> on);
            this.picture = picture;
            this.named = named;
            this.on = on;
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
            picture.paint(g, getX() + width / 2, getY() + height / 2, 15);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }
}
