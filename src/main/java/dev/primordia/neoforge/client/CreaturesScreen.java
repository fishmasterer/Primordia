package dev.primordia.neoforge.client;

import dev.primordia.core.look.FaceInput;
import dev.primordia.core.nest.NestLevels;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.CreatureMovePayload;
import dev.primordia.neoforge.network.NestActionPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload.Row;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static dev.primordia.neoforge.client.NestFrame.CARD_TITLE;
import static dev.primordia.neoforge.client.NestFrame.FAINT;
import static dev.primordia.neoforge.client.NestFrame.T;
import static dev.primordia.neoforge.network.OpenCreaturesPayload.NEST;
import static dev.primordia.neoforge.network.OpenCreaturesPayload.PACK;
import static dev.primordia.neoforge.network.OpenCreaturesPayload.STORAGE;

/**
 * The Nest's Creatures tab (Nest and Creatures design v2). Pack (top left): one card per pack place. This Nest (bottom
 * left): six places, the ones the level hasn't opened yet locked with the level that opens them. Storage (right): all
 * sixty places on one page. Click a creature and the strip at the bottom shows it with a button for each place it can
 * go; those places get a dashed outline, and clicking one moves it too. The server checks every move and sends the
 * tab again.
 */
public class CreaturesScreen extends Screen {
    private OpenCreaturesPayload view;
    @Nullable private UUID selected;
    private int selectedPlace = -1;
    /** Rows scrolled at a camp with more than six members; the storage page (sixty to a page). */
    private int nestScroll, storagePage;
    /** A creature being dragged to another place: where it was pressed, and whether it has moved far enough to drag. */
    @Nullable private Row dragging;
    private double pressX, pressY;
    private boolean dragged;
    private TidepoolButton pagePrev, pageNext;
    private static final int PAGE = 60;
    private final TidepoolButton[] moveTo = new TidepoolButton[3];
    private TidepoolButton makeHome, release;
    /** When Release was first pressed, and for which creature: a second press within {@link #CONFIRM_MS} lets it go. */
    private long releaseArmedAt;
    @Nullable private UUID releaseArmedFor;
    private static final int CONFIRM_MS = 4000;

    private static final int SW = 47, SH = 42, P = 50, CELL = 21, PITCH = 22, COLS = 10, NEST_PLACES = 6;
    private static final String[] MOVE_KEY = {"creatures.to_pack", "creatures.to_nest", "creatures.to_storage"};
    private static final String[] WHERE_KEY = {"creatures.in_pack", "creatures.in_nest", "creatures.in_storage"};

    public CreaturesScreen(OpenCreaturesPayload view) {
        super(Component.literal("Creatures"));
        this.view = view;
    }

    static void open(OpenCreaturesPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof CreaturesScreen s && s.view.pos().equals(msg.pos())) s.refresh(msg);
        else mc.setScreen(new CreaturesScreen(msg));
    }

    private void refresh(OpenCreaturesPayload msg) {
        view = msg;
        if (selected != null && rows(selectedPlace).stream().noneMatch(r -> r.id().equals(selected))) {
            // The creature moved: follow it to its new place, so a second move needs no new pick.
            selectedPlace = -1;
            for (int place = 0; place < 3; place++) if (rows(place).stream().anyMatch(r -> r.id().equals(selected))) selectedPlace = place;
            if (selectedPlace < 0) selected = null;
        }
        nestScroll = Math.max(0, Math.min(nestScroll, maxNestScroll()));
        storagePage = Math.max(0, Math.min(storagePage, maxStoragePage()));
    }

    private Tidepool.Rect frame() {
        return NestFrame.frame(width, height);
    }

    private List<Row> rows(int place) {
        List<Row> out = new ArrayList<>();
        for (Row r : view.rows()) if (r.place() == place) out.add(r);
        return out;
    }

    private int capacity(int place) {
        return switch (place) {
            case PACK -> view.packLimit();
            case NEST -> view.nestCapacity();
            default -> view.storageCapacity();
        };
    }

    @Nullable
    private Row selectedRow() {
        if (selected == null) return null;
        for (Row r : rows(selectedPlace)) if (r.id().equals(selected)) return r;
        return null;
    }

    // ---- layout --------------------------------------------------------------------------------------------------

    private int top() {
        return frame().y() + 28;
    }

    private int left() {
        return frame().x() + 11;
    }

    private int storageX() {
        return frame().x() + 169;
    }

    /** Pack place {@code i}: three to a row at full size, narrower when the pack has more places. */
    private Tidepool.Rect packSlot(int i) {
        int n = Math.max(3, view.packLimit());
        int pitch = n <= 3 ? P : 150 / n, w = n <= 3 ? SW : pitch - 3;
        return new Tidepool.Rect(left() + i * pitch, top() + 12, w, SH);
    }

    private Tidepool.Rect nestSlot(int i) {
        return new Tidepool.Rect(left() + (i % 3) * P, top() + 72 + (i / 3) * 45, SW, SH);
    }

    private Tidepool.Rect storageCell(int i) {
        return new Tidepool.Rect(storageX() + (i % COLS) * PITCH, top() + 12 + (i / COLS) * PITCH, CELL, CELL);
    }

    private Tidepool.Rect strip() {
        return new Tidepool.Rect(storageX(), top() + 148, 219, 42);
    }

    private int maxNestScroll() {
        int places = Math.max(view.nestCapacity(), rows(NEST).size());
        return places <= NEST_PLACES ? 0 : (places - NEST_PLACES + 2) / 3;
    }

    private int maxStoragePage() {
        int places = Math.max(view.storageCapacity(), rows(STORAGE).size());
        return Math.max(0, (places + PAGE - 1) / PAGE - 1);
    }

    private boolean isKin(Row r) {
        return r.place() == NEST && view.shell().kin().contains(r.id());
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect s = strip();
        for (int place = 0; place < 3; place++) {
            final int to = place;
            moveTo[place] = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr(MOVE_KEY[place])), b -> move(to),
                    s.right() - 7 - 62, s.y() + 4, 62, 16).theme(T));
        }
        release = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("creatures.release")), b -> pressRelease(),
                s.x() + 54, s.y() + 26, 52, 13).theme(T));
        pagePrev = addRenderableWidget(TidepoolButton.of(Component.literal("<"), b -> storagePage = Math.max(0, storagePage - 1),
                storageX() + 219 - 27, top() - 2, 13, 12).theme(T));
        pageNext = addRenderableWidget(TidepoolButton.of(Component.literal(">"), b -> storagePage = Math.min(maxStoragePage(), storagePage + 1),
                storageX() + 219 - 13, top() - 2, 13, 12).theme(T));
        Tidepool.Rect mh = NestFrame.makeHome(frame());
        makeHome = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("nest.make_home")),
                b -> PacketDistributor.sendToServer(new NestActionPayload(view.pos(), NestActionPayload.MAKE_HOME)), mh.x(), mh.y(), mh.w(), mh.h()).theme(T));
    }

    private boolean releaseArmed() {
        return selected != null && selected.equals(releaseArmedFor) && System.currentTimeMillis() - releaseArmedAt < CONFIRM_MS;
    }

    /** Release can't be undone: the first press only arms it, the second lets the creature go. */
    private void pressRelease() {
        if (selected == null) return;
        if (!releaseArmed()) {
            releaseArmedAt = System.currentTimeMillis();
            releaseArmedFor = selected;
            return;
        }
        releaseArmedFor = null;
        PacketDistributor.sendToServer(new CreatureMovePayload(view.pos(), selected, selectedPlace, OpenCreaturesPayload.WILD));
    }

    private boolean canRelease() {
        Row r = selectedRow();
        if (r == null || !r.here() || isKin(r)) return false;
        return selectedPlace != NEST || view.owner();
    }

    private void move(int to) {
        if (!canMove(to)) return;
        PacketDistributor.sendToServer(new CreatureMovePayload(view.pos(), selected, selectedPlace, to));
    }

    private boolean canMove(int to) {
        if (selected == null || selectedPlace == to) return false;
        Row picked = selectedRow();
        if (picked != null && isKin(picked)) return false; // kin live at the camp for good
        if ((to == NEST || selectedPlace == NEST) && !view.owner()) return false;
        Row r = selectedRow();
        if (r == null || !r.here()) return false;
        return rows(to).size() < capacity(to);
    }

    /** Where the picked creature most likely goes: a resident or a stored one to the pack, a pack member home. */
    private int likeliest() {
        if (selectedPlace == PACK) return view.owner() && canMove(NEST) ? NEST : STORAGE;
        if (selectedPlace == NEST) return canMove(PACK) ? PACK : STORAGE;
        return canMove(PACK) ? PACK : NEST;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Drawn first in render, under the panel: Screen.render would draw it again over everything drawn before it.
    }

    // ---- input ---------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        NestFrame.camp = view.shell().camp();
        int t = NestFrame.tabAt(font, frame(), mx, my);
        if (t == NestFrame.TAB_NEST || t == NestFrame.TAB_TRIBE) {
            Tidepool.click();
            PacketDistributor.sendToServer(new NestActionPayload(view.pos(), t == NestFrame.TAB_TRIBE ? NestActionPayload.TRIBE : NestActionPayload.BACK));
            return true;
        }
        if (super.mouseClicked(mx, my, button)) return true;
        for (int place = 0; place < 3; place++) {
            List<Row> rows = rows(place);
            for (int i = 0; i < placesShown(place); i++) {
                if (!slot(place, i).contains(mx, my)) continue;
                int k = i + offset(place);
                if (k < rows.size()) {
                    Row r = rows.get(k);
                    boolean same = r.id().equals(selected);
                    selected = same ? null : r.id();
                    selectedPlace = same ? -1 : place;
                    // It may also be the start of a drag to another place.
                    dragging = same ? null : r;
                    pressX = mx;
                    pressY = my;
                    dragged = false;
                    Tidepool.click();
                    return true;
                }
                if (canMove(place) && k == rows.size()) { // a dashed place: move there
                    Tidepool.click();
                    move(place);
                    return true;
                }
                return false;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging != null && !dragged && Math.abs(mx - pressX) + Math.abs(my - pressY) > 4) dragged = true;
        if (dragging != null) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging != null) {
            Row r = dragging;
            boolean wasDragged = dragged;
            dragging = null;
            dragged = false;
            if (wasDragged) {
                int to = placeAt(mx, my);
                if (to >= 0 && to != r.place() && r.id().equals(selected)) {
                    if (canMove(to)) move(to);
                    else Tidepool.click();
                }
                return true;
            }
        }
        return super.mouseReleased(mx, my, button);
    }

    /** Which place (pack, this Nest or storage) the mouse is over, by its whole area; -1 if none. */
    private int placeAt(double mx, double my) {
        int top = top();
        if (mx >= storageX() && mx < storageX() + 219 && my >= top + 10 && my < top + 12 + 6 * PITCH) return STORAGE;
        if (mx >= left() && mx < left() + 150) {
            if (my >= top + 10 && my < top + 56) return PACK;
            if (my >= top + 70 && my < top + 162) return NEST;
        }
        return -1;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int step = (int) -Math.signum(dy);
        if (mx >= storageX()) storagePage = Math.max(0, Math.min(storagePage + step, maxStoragePage()));
        else if (my >= top() + 60) nestScroll = Math.max(0, Math.min(nestScroll + step, maxNestScroll()));
        else return super.mouseScrolled(mx, my, dx, dy);
        return true;
    }

    private int placesShown(int place) {
        return switch (place) {
            case PACK -> view.packLimit();
            case NEST -> NEST_PLACES;
            default -> 60;
        };
    }

    private int offset(int place) {
        return switch (place) {
            case NEST -> nestScroll * 3;
            case STORAGE -> storagePage * PAGE;
            default -> 0;
        };
    }

    private Tidepool.Rect slot(int place, int i) {
        return switch (place) {
            case PACK -> packSlot(i);
            case NEST -> nestSlot(i);
            default -> storageCell(i);
        };
    }

    // ---- drawing -------------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
        Tidepool.Rect f = frame();
        NestFrame.camp = view.shell().camp();
        NestFrame.draw(g, font, f, view.shell().ownerName(), NestFrame.TAB_CREATURES, view.shell().home(), mouseX, mouseY);
        makeHome.visible = view.owner() && !view.shell().home();
        layoutButtons();

        int top = top(), lx = left();
        List<Row> pack = rows(PACK), nest = rows(NEST), stored = rows(STORAGE);
        NestFrame.heading(g, font, Tidepool.tr("creatures.pack"), Tidepool.tr("of", pack.size(), view.packLimit()), lx, top, 147);
        for (int i = 0; i < view.packLimit(); i++) drawSlot(g, packSlot(i), i < pack.size() ? pack.get(i) : null, PACK, i == pack.size(), "", mouseX, mouseY);

        NestFrame.heading(g, font, Tidepool.tr("creatures.nest"), view.owner() ? Tidepool.tr("of", nest.size(), view.nestCapacity()) : "", lx, top + 60, 147);
        if (!view.owner()) {
            drawWrapped(g, Tidepool.tr("creatures.not_owner"), lx + 2, top + 76, 144, T.muted());
        } else {
            for (int i = 0; i < NEST_PLACES; i++) {
                int k = i + nestScroll * 3;
                String lock = "";
                if (!view.shell().camp() && k >= view.nestCapacity() && k < NEST_PLACES) lock = Tidepool.tr("creatures.locked", levelOpening(k));
                drawSlot(g, nestSlot(i), k < nest.size() ? nest.get(k) : null, NEST, k == nest.size(), k < view.nestCapacity() ? "" : lock.isEmpty() ? " " : lock, mouseX, mouseY);
            }
        }

        int sx = storageX();
        boolean pages = maxStoragePage() > 0;
        pagePrev.visible = pageNext.visible = pages;
        pagePrev.active = storagePage > 0;
        pageNext.active = storagePage < maxStoragePage();
        String note = pages ? Tidepool.tr("creatures.shared_page", stored.size(), view.storageCapacity(), storagePage + 1, maxStoragePage() + 1)
                : Tidepool.tr("creatures.shared", stored.size(), view.storageCapacity());
        NestFrame.heading(g, font, Tidepool.tr("creatures.storage"), note, sx, top, pages ? 219 - 30 : 219);
        Row hover = null;
        for (int i = 0; i < 60; i++) {
            int k = i + storagePage * PAGE;
            Tidepool.Rect c = storageCell(i);
            if (k < stored.size()) {
                Row r = stored.get(k);
                boolean sel = r.id().equals(selected), hot = c.contains(mouseX, mouseY);
                if (sel || hot) T.cardSelected(g, c.x(), c.y(), c.w(), c.h());
                else T.card(g, c.x(), c.y(), c.w(), c.h());
                portrait(g, r, c.x() + 2, c.y() + 3, c.right() - 2, c.bottom() - 3);
                if (hot) hover = r;
            } else {
                NestFrame.hollow(g, c.x(), c.y(), c.w(), c.h());
                if (k == stored.size() && canMove(STORAGE)) NestFrame.dashed(g, c.x(), c.y(), c.w(), c.h(), T.head());
            }
        }
        drawStrip(g);
        super.render(g, mouseX, mouseY, partialTick);
        if (dragging != null && dragged) {
            int to = placeAt(mouseX, mouseY);
            if (to >= 0 && to != dragging.place()) {
                Tidepool.Rect area = switch (to) {
                    case PACK -> new Tidepool.Rect(left() - 2, top() + 10, 152, 46);
                    case NEST -> new Tidepool.Rect(left() - 2, top() + 70, 152, 92);
                    default -> new Tidepool.Rect(storageX() - 2, top() + 10, 222, 6 * PITCH + 3);
                };
                NestFrame.dashed(g, area.x(), area.y(), area.w(), area.h(), canMove(to) ? T.head() : NestFrame.RUST);
            }
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            T.cardSelected(g, mouseX - 12, mouseY - 12, 24, 24);
            portrait(g, dragging, mouseX - 10, mouseY - 10, mouseX + 10, mouseY + 10);
            g.pose().popPose();
            return;
        }
        if (hover == null) hover = hovered(PACK, pack, mouseX, mouseY);
        if (hover == null && view.owner()) hover = hovered(NEST, nest, mouseX, mouseY);
        if (hover != null) T.tooltip(g, font, tip(hover), mouseX, mouseY, width, height);
    }

    @Nullable
    private Row hovered(int place, List<Row> rows, int mouseX, int mouseY) {
        for (int i = 0; i < placesShown(place); i++) {
            int k = i + offset(place);
            if (k < rows.size() && slot(place, i).contains(mouseX, mouseY)) return rows.get(k);
        }
        return null;
    }

    /** A creature's hover: its name and its species, and in the tribe stage its stats. */
    private List<String> tip(Row r) {
        List<String> out = new ArrayList<>();
        out.add(r.name());
        r.genome().ifPresent(g -> {
            out.add(Tidepool.tr("creatures.species", g.name()));
            if (!view.shell().tribe()) return;
            var st = dev.primordia.core.part.StatCalculator.profile(g, dev.primordia.neoforge.data.PartDataLoader.INSTANCE).stats();
            String[] v = JournalScreen.statValues(st);
            for (int i = 0; i < 6; i += 2)
                out.add(Tidepool.tr("stat." + JournalScreen.STAT_ICON[i]) + " " + v[i] + "    " + Tidepool.tr("stat." + JournalScreen.STAT_ICON[i + 1]) + " " + v[i + 1]);
        });
        if (isKin(r)) out.add(Tidepool.tr("creatures.kin"));
        return out;
    }

    /** The Nest level that opens resident place {@code k} (0-based). */
    private static int levelOpening(int k) {
        for (int level = 1; level <= NestLevels.MAX; level++) if (NestLevels.residents(level) > k) return level;
        return NestLevels.MAX;
    }

    /**
     * One place: a creature's card, or a dark cup that is free, a dashed target, or locked ({@code lock} names the
     * level that opens it; a blank lock is a place that doesn't exist at this Nest).
     */
    private void drawSlot(GuiGraphics g, Tidepool.Rect s, @Nullable Row r, int place, boolean next, String lock, int mouseX, int mouseY) {
        if (r == null) {
            NestFrame.hollow(g, s.x(), s.y(), s.w(), s.h());
            if (!lock.isBlank()) {
                Tidepool.icon(g, "lock", s.cx() - 4, s.y() + 11);
                Tidepool.centred(g, font, Tidepool.fit(font, lock, s.w() - 4), s.cx(), s.y() + 25, FAINT, false);
            } else if (lock.isEmpty() && next && canMove(place)) {
                NestFrame.dashed(g, s.x(), s.y(), s.w(), s.h(), T.head());
                Tidepool.centred(g, font, Tidepool.tr("creatures.here"), s.cx(), s.y() + 17, T.head(), false);
            } else if (lock.isEmpty()) {
                Tidepool.centred(g, font, Tidepool.tr("creatures.free"), s.cx(), s.y() + 17, FAINT, false);
            }
            return;
        }
        boolean sel = r.id().equals(selected), hot = s.contains(mouseX, mouseY);
        if (sel || hot) T.cardSelected(g, s.x(), s.y(), s.w(), s.h());
        else T.card(g, s.x(), s.y(), s.w(), s.h());
        if (!r.here()) g.setColor(0.6f, 0.6f, 0.6f, 0.7f);
        portrait(g, r, s.x() + 4, s.y() + 3, s.right() - 4, s.y() + 25);
        g.setColor(1, 1, 1, 1);
        if (s.w() >= 30) Tidepool.centred(g, font, Tidepool.fit(font, r.name(), s.w() - 6), s.cx(), s.y() + 27, r.here() ? T.cardText() : T.cardMuted(), false);
        if (!r.here()) Tidepool.centred(g, font, Tidepool.tr("creatures.away"), s.cx(), s.y() + 34, T.cardMuted(), false);
        else if (r.health() >= 0) NestFrame.health(g, s.x() + 5, s.y() + 36, s.w() - 10, r.health(), 4);
    }

    private void portrait(GuiGraphics g, Row r, int x0, int y0, int x1, int y1) {
        r.genome().ifPresent(genome -> CreaturePortrait.draw(g, genome, x0, y0, x1, y1,
                CreaturePortrait.FRONT, 10, false, new FaceInput(0, 0, genome.name().hashCode(), false, true)));
    }

    /** The two buttons for the places the picked creature can go, in the strip; the likeliest one gold. */
    private void layoutButtons() {
        Tidepool.Rect s = strip();
        release.visible = selectedRow() != null;
        release.active = canRelease();
        release.setMessage(Component.literal(Tidepool.tr(releaseArmed() ? "creatures.release.sure" : "creatures.release")));
        int best = selected == null ? -1 : likeliest(), slotY = 0;
        for (int place = 0; place < 3; place++) {
            TidepoolButton b = moveTo[place];
            b.visible = selected != null && place != selectedPlace && (place != NEST || view.owner());
            if (!b.visible) continue;
            b.active = canMove(place);
            b.primary(place == best && b.active);
            b.setY(s.y() + 4 + slotY * 18);
            slotY++;
        }
    }

    private void drawStrip(GuiGraphics g) {
        Tidepool.Rect s = strip();
        T.card(g, s.x(), s.y(), s.w(), s.h());
        Row r = selectedRow();
        if (r == null) {
            g.drawString(font, Tidepool.tr("creatures.pick"), s.x() + 8, s.y() + 12, T.cardMuted(), false);
            g.drawString(font, Tidepool.tr("creatures.pick2"), s.x() + 8, s.y() + 23, T.cardMuted(), false);
            return;
        }
        portrait(g, r, s.x() + 5, s.y() + 4, s.x() + 49, s.y() + 38);
        int tx = s.x() + 54, room = s.w() - 54 - 7 - 62 - 4;
        g.drawString(font, Tidepool.title(Tidepool.fitTitle(font, r.name(), room)), tx, s.y() + 4, CARD_TITLE, false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr(isKin(r) ? "creatures.kin" : r.here() ? WHERE_KEY[selectedPlace] : "creatures.away"), room), tx, s.y() + 15, T.cardMuted(), false);
        if (releaseArmed()) g.drawString(font, Tidepool.tr("creatures.release.cant_undo"), tx + 56, s.y() + 29, NestFrame.RUST, false);
    }

    private void drawWrapped(GuiGraphics g, String s, int x, int y, int w, int colour) {
        int line = 0;
        for (var seq : font.split(Component.literal(s), w)) g.drawString(font, seq, x, y + 10 * line++, colour, false);
    }
}
