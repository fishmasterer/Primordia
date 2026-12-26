package dev.primordia.neoforge.client;

import dev.primordia.core.look.FaceInput;
import dev.primordia.core.nest.NestLevels;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.client.ui.WorkPips;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static dev.primordia.neoforge.client.NestFrame.skin;
import static dev.primordia.neoforge.network.OpenCreaturesPayload.NEST;
import static dev.primordia.neoforge.network.OpenCreaturesPayload.PACK;
import static dev.primordia.neoforge.network.OpenCreaturesPayload.STORAGE;

/**
 * The Nest's Creatures tab (Nest system design, mockups v4). Pack (top left): one card per pack place. This Nest (bottom
 * left): six places, the ones the level hasn't opened yet locked with the level that opens them. Storage (right): forty
 * places to a page, each with its work pips; pick a mark in the "Best at" row to sort it by that work. Click a creature and the strip at the bottom shows it with a button for each place it can
 * go; those places get a dashed outline, and clicking one moves it too. The server checks every move and sends the
 * tab again.
 */
public class CreaturesScreen extends Screen {
    private OpenCreaturesPayload view;
    @Nullable private UUID selected;
    private int selectedPlace = -1;
    /** Rows scrolled at a camp with more than six members; the storage page. */
    private int nestScroll, storagePage;
    /** A creature being dragged to another place: where it was pressed, and whether it has moved far enough to drag. */
    @Nullable private Row dragging;
    private double pressX, pressY;
    private boolean dragged;
    private TidepoolButton pagePrev, pageNext;
    /** Places to a page of storage; a town's shorter frame shows a row fewer. */
    private static final int PAGE = 40, TOWN_PAGE = 30;
    private final TidepoolButton[] moveTo = new TidepoolButton[3];
    private TidepoolButton makeHome, release;
    /** When Release was first pressed, and for which creature: a second press within {@link #CONFIRM_MS} lets it go. */
    private long releaseArmedAt;
    @Nullable private UUID releaseArmedFor;
    private static final int CONFIRM_MS = 4000;

    private static final int SW = 48, SH = 44, P = 51, CELL = 21, CELL_H = 25, PITCH = 22, PITCH_H = 26, COLS = 10, NEST_PLACES = 6,
            LEFT_W = 150, STORAGE_W = 219;
    /** The first mark of the "Best at" row: strongest first. */
    private static final String MIGHT = "might";
    private static final List<String> SORTS = java.util.stream.Stream.concat(java.util.stream.Stream.of(MIGHT), NestRoles.ALL.stream()).toList();
    /** The role storage is sorted by ({@link #MIGHT} for the strongest first), or null for the order they came; kept while the game runs. */
    @Nullable private static String bestRole;
    /** Each place's creatures in the order shown, and each body's ratings, until the view or the sort changes. */
    private final List<List<Row>> lists = new ArrayList<>();
    private final Map<UUID, Map<String, NestRoles.Rating>> rated = new HashMap<>();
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
        lists.clear();
        rated.clear();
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
        if (lists.isEmpty()) {
            for (int p = 0; p < 3; p++) {
                List<Row> out = new ArrayList<>();
                for (Row r : view.rows()) if (r.place() == p) out.add(r);
                lists.add(p == STORAGE && bestRole != null ? sorted(out) : out);
            }
        }
        return lists.get(place);
    }

    private List<Row> sorted(List<Row> rows) {
        if (!bestRole.equals(MIGHT)) return NestRoles.bestAt(rows, this::ratings, bestRole);
        List<Row> out = new ArrayList<>(rows);
        out.sort(java.util.Comparator.comparingInt((Row r) -> r.might()).reversed());
        return out;
    }

    private Map<String, NestRoles.Rating> ratings(Row r) {
        return rated.computeIfAbsent(r.id(), id -> r.ratings());
    }

    /** Pips under a stored creature: at the role sorted by, or else at what it does best. */
    private int cellPips(Row r) {
        if (bestRole != null) return ratings(r).containsKey(bestRole) ? ratings(r).get(bestRole).pips() : 0;
        List<NestRoles.Rating> best = NestRoles.best(ratings(r), 1);
        return best.isEmpty() ? 0 : best.get(0).pips();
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

    // Where the parts of the tab stand below its top: closer together under the town's two rows.

    private static int page() {
        return NestFrame.town() ? TOWN_PAGE : PAGE;
    }

    private static int gridH() {
        return page() / COLS * PITCH_H;
    }

    private static int gridY() {
        return NestFrame.town() ? 30 : 32;
    }

    private static int stripY() {
        return NestFrame.town() ? 109 : 140;
    }

    private static int nestY() {
        return NestFrame.town() ? 58 : 62;
    }

    private static int nestSlotsY() {
        return NestFrame.town() ? 69 : 74;
    }

    /** Under the places on the left, or in a town under the strip that names the picked creature. */
    private Tidepool.Rect releaseAt() {
        return NestFrame.town() ? new Tidepool.Rect(storageX(), top() + 155, STORAGE_W, 12) : new Tidepool.Rect(left(), top() + 170, LEFT_W, 14);
    }

    // ---- layout --------------------------------------------------------------------------------------------------

    private int top() {
        return frame().y() + NestFrame.top();
    }

    private int left() {
        return frame().x() + 10;
    }

    private int storageX() {
        return frame().x() + 171;
    }

    /** Pack place {@code i}: three to a row at full size, narrower when the pack has more places. */
    private Tidepool.Rect packSlot(int i) {
        int n = Math.max(3, view.packLimit());
        int pitch = n <= 3 ? P : (LEFT_W + 3) / n, w = n <= 3 ? SW : pitch - 3;
        return new Tidepool.Rect(left() + i * pitch, top() + 12, w, SH);
    }

    private Tidepool.Rect nestSlot(int i) {
        return new Tidepool.Rect(left() + (i % 3) * P, top() + nestSlotsY() + (i / 3) * 47, SW, SH);
    }

    private Tidepool.Rect storageCell(int i) {
        return new Tidepool.Rect(storageX() + (i % COLS) * PITCH, top() + gridY() + (i / COLS) * PITCH_H, CELL, CELL_H);
    }

    /** The mark for role {@code i} in the "Best at" row. */
    private Tidepool.Rect bestMedal(int i) {
        return new Tidepool.Rect(storageX() + font.width(Tidepool.tr("creatures.best_at")) + 6 + i * 18, top() + 12, 15, 15);
    }

    private Tidepool.Rect strip() {
        return new Tidepool.Rect(storageX(), top() + stripY(), STORAGE_W, 44);
    }

    private int maxNestScroll() {
        int places = Math.max(view.nestCapacity(), rows(NEST).size());
        return places <= NEST_PLACES ? 0 : (places - NEST_PLACES + 2) / 3;
    }

    private int maxStoragePage() {
        int places = Math.max(view.storageCapacity(), rows(STORAGE).size());
        return Math.max(0, (places + page() - 1) / page() - 1);
    }

    private boolean isKin(Row r) {
        return r.place() == NEST && view.shell().kin().contains(r.id());
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        NestFrame.camp = view.shell().camp();
        for (var b : NestFrame.townButtons(font, NestFrame.frame(width, height), NestFrame.TAB_CREATURES)) addRenderableWidget(b);
        Tidepool.Rect s = strip();
        for (int place = 0; place < 3; place++) {
            final int to = place;
            moveTo[place] = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr(MOVE_KEY[place])), b -> move(to),
                    s.right() - 7 - 64, s.y() + 5, 64, 16).theme(skin()));
        }
        Tidepool.Rect rel = releaseAt();
        release = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("creatures.release")), b -> pressRelease(),
                rel.x(), rel.y(), rel.w(), rel.h()).theme(NestFrame.face(Theme.NEST_NIGHT)));
        pagePrev = addRenderableWidget(TidepoolButton.of(Component.literal("<"), b -> storagePage = Math.max(0, storagePage - 1),
                storageX() + STORAGE_W - 27, top() + 13, 13, 12).theme(skin()));
        pageNext = addRenderableWidget(TidepoolButton.of(Component.literal(">"), b -> storagePage = Math.min(maxStoragePage(), storagePage + 1),
                storageX() + STORAGE_W - 13, top() + 13, 13, 12).theme(skin()));
        Tidepool.Rect mh = NestFrame.makeHome(frame());
        makeHome = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("nest.make_home")),
                b -> PacketDistributor.sendToServer(new NestActionPayload(view.pos(), NestActionPayload.MAKE_HOME)), mh.x(), mh.y(), mh.w(), mh.h()).theme(NestFrame.face(Theme.NEST_NIGHT)));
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
        if (NestFrame.clickTab(font, frame(), mx, my, NestFrame.TAB_CREATURES, view.pos())) return true;
        for (int i = 0; i < SORTS.size(); i++) {
            if (!bestMedal(i).contains(mx, my)) continue;
            String role = SORTS.get(i);
            bestRole = role.equals(bestRole) ? null : role;
            lists.clear();
            storagePage = 0;
            Tidepool.click();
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
        if (mx >= storageX() && mx < storageX() + STORAGE_W && my >= top + gridY() - 2 && my < top + gridY() + gridH()) return STORAGE;
        if (mx >= left() && mx < left() + LEFT_W) {
            if (my >= top + 10 && my < top + 58) return PACK;
            if (my >= top + nestSlotsY() - 2 && my < top + nestSlotsY() + 93) return NEST;
        }
        return -1;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int step = (int) -Math.signum(dy);
        if (mx >= storageX()) storagePage = Math.max(0, Math.min(storagePage + step, maxStoragePage()));
        else if (my >= top() + nestY() - 2) nestScroll = Math.max(0, Math.min(nestScroll + step, maxNestScroll()));
        else return super.mouseScrolled(mx, my, dx, dy);
        return true;
    }

    private int placesShown(int place) {
        return switch (place) {
            case PACK -> view.packLimit();
            case NEST -> NEST_PLACES;
            default -> page();
        };
    }

    private int offset(int place) {
        return switch (place) {
            case NEST -> nestScroll * 3;
            case STORAGE -> storagePage * page();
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
        NestFrame.heading(g, font, Tidepool.tr("creatures.pack"), packNote(pack), lx, top, LEFT_W);
        for (int i = 0; i < view.packLimit(); i++) drawSlot(g, packSlot(i), i < pack.size() ? pack.get(i) : null, PACK, i == pack.size(), "", mouseX, mouseY);

        NestFrame.heading(g, font, Tidepool.tr("creatures.nest"), view.owner() ? Tidepool.tr("of", nest.size(), view.nestCapacity()) : "", lx, top + nestY(), LEFT_W);
        if (!view.owner()) {
            NestFrame.wrapped(g, font, Tidepool.tr("creatures.not_owner"), lx + 2, top + nestY() + 16, LEFT_W - 4, skin().muted());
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
        NestFrame.heading(g, font, Tidepool.tr("creatures.storage"), note, sx, top, STORAGE_W);
        g.drawString(font, Tidepool.tr("creatures.best_at"), sx, top + 16, skin().muted(), false);
        String roleHover = null;
        for (int i = 0; i < SORTS.size(); i++) {
            Tidepool.Rect m = bestMedal(i);
            String role = SORTS.get(i);
            boolean hot = m.contains(mouseX, mouseY);
            if (role.equals(bestRole)) NestFrame.ellipse(g, m.x() - 2, m.y() - 2, m.right() + 1, m.bottom() + 1, skin().head());
            else if (hot) NestFrame.ellipse(g, m.x() - 1, m.y() - 1, m.right(), m.bottom(), NestFrame.soft());
            NestFrame.medal(g, role, m.x(), m.y(), false);
            if (hot) roleHover = role;
        }
        Row hover = null;
        for (int i = 0; i < page(); i++) {
            int k = i + storagePage * page();
            Tidepool.Rect c = storageCell(i);
            if (k < stored.size()) {
                Row r = stored.get(k);
                boolean sel = r.id().equals(selected), hot = c.contains(mouseX, mouseY);
                NestFrame.slate(g, c.x(), c.y(), c.w(), c.h(), sel || hot, false);
                portrait(g, r, c.x() + 2, c.y() + 2, c.right() - 2, c.y() + 17);
                int pips = cellPips(r);
                if (r.recovers()) Tidepool.centred(g, font, clock(r), c.cx(), c.y() + 16, skin().head(), false);
                else if (MIGHT.equals(bestRole)) Tidepool.centred(g, font, r.might() > 0 ? Integer.toString(r.might()) : "", c.cx(), c.y() + 16, skin().head(), false);
                else if (pips > 0) WorkPips.draw(g, pips, c.x() + 2, c.y() + 18, skin().head(), NestFrame.town() ? WorkPips.CARD_OFF : 0xFF2E4C58);
                if (hot) hover = r;
            } else {
                NestFrame.well(g, c.x(), c.y(), c.w(), c.h(), false);
                if (k == stored.size() && canMove(STORAGE)) NestFrame.dashed(g, c.x(), c.y(), c.w(), c.h(), skin().head());
            }
        }
        drawStrip(g);
        super.render(g, mouseX, mouseY, partialTick);
        if (dragging == null && makeHome.visible && makeHome.isMouseOver(mouseX, mouseY)) NestFrame.makeHomeTip(g, font, mouseX, mouseY, width, height);
        if (dragging != null && dragged) {
            int to = placeAt(mouseX, mouseY);
            if (to >= 0 && to != dragging.place()) {
                Tidepool.Rect area = switch (to) {
                    case PACK -> new Tidepool.Rect(left() - 2, top() + 10, LEFT_W + 4, 48);
                    case NEST -> new Tidepool.Rect(left() - 2, top() + nestSlotsY() - 2, LEFT_W + 4, 95);
                    default -> new Tidepool.Rect(storageX() - 2, top() + gridY() - 2, STORAGE_W + 4, gridH() + 3);
                };
                NestFrame.dashed(g, area.x(), area.y(), area.w(), area.h(), canMove(to) ? skin().head() : NestFrame.RUST);
            }
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            skin().cardSelected(g, mouseX - 12, mouseY - 12, 24, 24);
            portrait(g, dragging, mouseX - 10, mouseY - 10, mouseX + 10, mouseY + 10);
            g.pose().popPose();
            return;
        }
        if (hover == null) hover = hovered(PACK, pack, mouseX, mouseY);
        if (hover == null && view.owner()) hover = hovered(NEST, nest, mouseX, mouseY);
        if (roleHover != null) skin().tooltip(g, font, List.of(roleHover.equals(MIGHT) ? Tidepool.tr("creatures.might_sort") : WorkPips.name(roleHover),
                        Tidepool.tr(roleHover.equals(bestRole) ? "creatures.best_off" : roleHover.equals(MIGHT) ? "creatures.might_tip" : "creatures.best_tip")),
                mouseX, mouseY, width, height);
        else if (hover != null) skin().tooltip(g, font, tip(hover), mouseX, mouseY, width, height);
    }

    @Nullable
    private Row hovered(int place, List<Row> rows, int mouseX, int mouseY) {
        for (int i = 0; i < placesShown(place); i++) {
            int k = i + offset(place);
            if (k < rows.size() && slot(place, i).contains(mouseX, mouseY)) return rows.get(k);
        }
        return null;
    }

    /** How long a recovering creature still needs: whole minutes, seconds at the end. */
    private static String clock(Row r) {
        int s = Math.abs(r.clock());
        return s >= 60 ? Tidepool.tr("creatures.minutes", (s + 59) / 60) : Tidepool.tr("seconds", s);
    }

    /** "Might 38 · 3 of 3": what the pack comes to together, and its places. */
    private String packNote(List<Row> pack) {
        String places = Tidepool.tr("of", pack.size(), view.packLimit());
        int might = pack.stream().filter(Row::here).mapToInt(r -> r.might()).sum();
        return might == 0 ? places : Tidepool.tr("creatures.might", might) + " · " + places;
    }

    /** "Might 12 · Runner"; "" when its body isn't known. */
    private static String mightLine(Row r) {
        if (r.might() <= 0 || r.genome().isEmpty()) return "";
        var word = dev.primordia.core.companion.Might.word(dev.primordia.core.part.StatCalculator.profile(r.genome().get(), dev.primordia.neoforge.data.PartDataLoader.INSTANCE));
        return Component.translatable("primordia.look.might", r.might(), Component.translatable("primordia.look.fights." + word.id())).getString();
    }

    /** A creature's hover: its name and its species, and in the tribe stage its stats. */
    private List<String> tip(Row r) {
        List<String> out = new ArrayList<>();
        out.add(r.name());
        if (r.recovers()) out.add(Tidepool.tr(r.clock() < 0 ? "creatures.recovers_hungry" : "creatures.recovers", clock(r)));
        r.genome().ifPresent(g -> {
            out.add(Tidepool.tr("creatures.species", g.name()));
            if (r.might() > 0) out.add(mightLine(r));
            String work = WorkPips.words(NestRoles.shown(ratings(r)));
            if (!work.isEmpty()) out.add(Tidepool.tr("creatures.good_at", work));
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
    static int levelOpening(int k) {
        for (int level = 1; level <= NestLevels.MAX; level++) if (NestLevels.residents(level) > k) return level;
        return NestLevels.MAX;
    }

    /**
     * One place: a creature's card, or a dark cup that is free, a dashed target, or locked ({@code lock} names the
     * level that opens it; a blank lock is a place that doesn't exist at this Nest).
     */
    private void drawSlot(GuiGraphics g, Tidepool.Rect s, @Nullable Row r, int place, boolean next, String lock, int mouseX, int mouseY) {
        if (r == null) {
            NestFrame.well(g, s.x(), s.y(), s.w(), s.h(), false);
            if (!lock.isBlank()) {
                Tidepool.icon(g, "lock", s.cx() - 4, s.y() + 11);
                Tidepool.centred(g, font, Tidepool.fit(font, lock, s.w() - 4), s.cx(), s.y() + 25, NestFrame.faint(), false);
            } else if (lock.isEmpty() && next && canMove(place)) {
                NestFrame.dashed(g, s.x(), s.y(), s.w(), s.h(), skin().head());
                Tidepool.centred(g, font, Tidepool.tr("creatures.here"), s.cx(), s.y() + 17, skin().head(), false);
            } else if (lock.isEmpty()) {
                Tidepool.centred(g, font, Tidepool.tr("creatures.free"), s.cx(), s.y() + 17, NestFrame.faint(), false);
            }
            return;
        }
        boolean sel = r.id().equals(selected), hot = s.contains(mouseX, mouseY);
        NestFrame.card(g, s.x(), s.y(), s.w(), s.h(), sel || hot);
        if (!r.here()) g.setColor(0.6f, 0.6f, 0.6f, 0.7f);
        portrait(g, r, s.x() + 5, s.y() + 3, s.right() - 5, s.y() + 27);
        g.setColor(1, 1, 1, 1);
        if (s.w() >= 30) Tidepool.centred(g, font, Tidepool.fit(font, r.name(), s.w() - 6), s.cx(), s.y() + 28, r.here() ? skin().cardText() : skin().cardMuted(), false);
        if (!r.here()) Tidepool.centred(g, font, r.recovers() ? clock(r) : Tidepool.tr("creatures.away"), s.cx(), s.y() + 35, skin().cardMuted(), false);
        else if (r.health() >= 0) NestFrame.thinBar(g, s.x() + 6, s.y() + 38, s.w() - 12, r.health(), NestFrame.HEALTH, 0xFFD9CAA8);
        if (r.might() > 0) g.drawString(font, Integer.toString(r.might()), s.x() + 4, s.y() + 3, r.here() ? NestFrame.RUST : skin().cardMuted(), false);
        if (!r.role().isEmpty()) NestFrame.medal(g, r.role(), s.right() - 13, s.y() - 3, !r.here());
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
        release.setMessage(Component.literal(selectedRow() == null ? "" : Tidepool.tr(releaseArmed() ? "creatures.release.sure" : "creatures.release", selectedRow().name())));
        int best = selected == null ? -1 : likeliest(), slotY = 0;
        for (int place = 0; place < 3; place++) {
            TidepoolButton b = moveTo[place];
            b.visible = selected != null && place != selectedPlace && (place != NEST || view.owner());
            if (!b.visible) continue;
            b.active = canMove(place);
            b.primary(place == best && b.active);
            b.setY(s.y() + 5 + slotY * 18);
            slotY++;
        }
    }

    private void drawStrip(GuiGraphics g) {
        Tidepool.Rect s = strip();
        NestFrame.card(g, s.x(), s.y(), s.w(), s.h(), false);
        for (TidepoolButton b : moveTo) NestFrame.shadow(g, b);
        NestFrame.shadow(g, release);
        Row r = selectedRow();
        if (r == null) {
            g.drawString(font, Tidepool.tr("creatures.pick"), s.x() + 8, s.y() + 12, skin().cardMuted(), false);
            g.drawString(font, Tidepool.tr("creatures.pick2"), s.x() + 8, s.y() + 23, skin().cardMuted(), false);
            return;
        }
        NestFrame.portraitWell(g, s.x() + 5, s.y() + 5, 40, 34);
        portrait(g, r, s.x() + 7, s.y() + 6, s.x() + 43, s.y() + 38);
        int tx = s.x() + 51, room = s.w() - 51 - 7 - 64 - 5;
        Component name = Tidepool.title(Tidepool.fitTitle(font, r.name(), room));
        g.drawString(font, name, tx, s.y() + 6, NestFrame.cardTitle(), false);
        String where = Tidepool.tr(isKin(r) ? "creatures.kin_short" : r.here() ? WHERE_KEY[selectedPlace] : r.recovers() ? "creatures.recovering" : "creatures.away");
        if (r.here() && r.might() > 0) where = mightLine(r); // which list it is lit in says where it is
        List<NestRoles.Rating> best = NestRoles.best(ratings(r), 2);
        g.drawString(font, Tidepool.fit(font, where, room), tx, s.y() + 16, skin().cardMuted(), false);
        for (int i = 0; i < best.size(); i++) {
            NestFrame.medal(g, best.get(i).role(), tx - 1 + i * 42, s.y() + 25, false);
            WorkPips.draw(g, best.get(i).pips(), tx + 17 + i * 42, s.y() + 30, WorkPips.CARD_ON, WorkPips.CARD_OFF);
        }
    }
}
