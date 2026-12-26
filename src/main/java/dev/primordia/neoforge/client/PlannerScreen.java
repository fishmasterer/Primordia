package dev.primordia.neoforge.client;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.PlanMap;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownDraft;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.WardPlan;
import dev.primordia.core.civ.rival.CityPlans;
import dev.primordia.neoforge.civ.Planner;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.TownHallActionPayload;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The planner: the town, or a city it holds, drawn as it lies with north at the top: streets, square, Hall and wall, and a
 * picture for each building. Pick a building on the right and each plot it could stand on turns green or red by what its
 * neighbours would make of it; click a plot to have it built, or on the Draft page to pencil it in for the queue. Click a building of the town's to raise, move, turn or take it
 * down. The bottom row leads to the Hall, the vehicles, the anthem and the town's look. The server checks everything and
 * sends the screen again.
 */
public class PlannerScreen extends Screen {
    private static final Theme T = Theme.CIV;
    private static final int W = 400, H = 226, GAP = 4;
    /** The map's card, and the room for the plan in it. */
    private static final int CARD = 182, MAP = 176;
    private static final int GOOD = 0xFF3E8E4E, BAD = 0xFFB03A3A, INK = 0xFF2E1C10, GOLD = 0xFFF2C14E;
    /** How long what came of the last click stays over the map, in milliseconds. */
    private static final long SAY = 7000;

    private CompoundTag data;
    private int at;
    /** What the next click builds; null clears a ward or just looks. */
    private TownBuilding pick;
    /** The plot of the building that is being looked at, whether the next click moves it, and whether taking it down was asked once. */
    private CityPlan.Plot chosen;
    private boolean moving, sure;
    private long said;
    /** Whether the Draft page is open, what is pencilled in, and the first run of the order that is shown. */
    private boolean drafting;
    private TownDraft draft = TownDraft.NONE;
    private int scroll;
    /** Whether the Wards page is open, what the wards are for, the purpose the next click paints and whether the citizens fill it, and the ward looked at. */
    private boolean warding, fill = true;
    private WardPlan wards = WardPlan.NONE;
    private WardPlan.Purpose brush;
    /** What keeps the citizens from filling a ward, as the server says. */
    private final java.util.Map<CityPlan.Plot, String> stuck = new java.util.HashMap<>();
    private CityPlan.Plot ward;
    /** Where the pointer is taken to be in a picture, for {@link DevShots}; null for where it is. */
    int[] pointer;

    private PlanMap map;
    private List<Built> built = List.of();
    /** What the picked or moving building would be worth on each plot it can take, above 0 for good. */
    private final Map<CityPlan.Plot, Double> worth = new HashMap<>();

    public PlannerScreen(CompoundTag data) {
        super(Component.literal(Tidepool.tr("planner.title")));
        take(data);
    }

    public static void open(CompoundTag screen) {
        if (Minecraft.getInstance().screen instanceof PlannerScreen open) {
            open.take(screen);
            open.rebuildWidgets();
        } else Minecraft.getInstance().setScreen(new PlannerScreen(screen));
    }

    private void take(CompoundTag screen) {
        data = screen;
        at = 0;
        for (int i = 0; i < places().size(); i++) if (places().getCompound(i).getString("Id").equals(data.getString("Place"))) at = i;
        if (pick != null && !kinds().contains(pick)) pick = null;
        moving = sure = false;
        said = Util.getMillis();
        look();
        if (chosen != null && on(chosen) == null) chosen = null;
        weigh();
    }

    /** Turns to a place and picks a building, for {@link DevShots}. */
    void show(int place, TownBuilding kind) {
        at = Math.min(place, places().size() - 1);
        pick = kind;
        chosen = null;
        look();
        weigh();
        rebuildWidgets();
    }

    /** Opens the Draft page, for {@link DevShots}. */
    void showDraft(TownBuilding kind) {
        show(0, null);
        page(true, false);
        pick = kind;
        weigh();
        rebuildWidgets();
    }

    /** Opens the Wards page at a ward, for {@link DevShots}. */
    void showWards(WardPlan.Purpose purpose, CityPlan.Plot at) {
        show(0, null);
        page(false, true);
        brush = purpose;
        ward = WardPlan.key(at).orElse(null);
        rebuildWidgets();
    }

    /** Opens the first building of a kind the town has, for {@link DevShots}. */
    void showBuilding(TownBuilding kind) {
        show(0, null);
        for (Built b : built) if (chosen == null && b.at().kind() == kind) chosen = b.at().plot();
        rebuildWidgets();
    }

    private ListTag places() {
        return data.getList("Places", Tag.TAG_COMPOUND);
    }

    private CompoundTag place() {
        return places().getCompound(at);
    }

    private boolean town() {
        return place().getString("Id").isEmpty();
    }

    private boolean village() {
        return place().getBoolean("Village");
    }

    private int rings() {
        return place().getInt("Rings");
    }

    private boolean may() {
        return data.getBoolean("May");
    }

    private List<TownBuilding> kinds() {
        return town() ? List.of(TownBuilding.values()) : CityPlans.BUILDS;
    }

    private BlockPos pos() {
        return BlockPos.of(data.getLong("Pos"));
    }

    private void send(String act, String arg) {
        PacketDistributor.sendToServer(new Planner.Act(pos(), place().getString("Id"), act, arg));
    }

    private void hall(int action) {
        PacketDistributor.sendToServer(new TownHallActionPayload(pos(), action, ""));
    }

    // ---- the layout ---------------------------------------------------------------------------------------------------

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private int midX() { return frame().x() + 7 + CARD / 2; }

    private int midY() { return frame().y() + 19 + CARD / 2; }

    private int rightX() { return frame().x() + 195; }

    private int rightW() { return frame().right() - 8 - rightX(); }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        int rx = rightX(), rw = rightW(), half = (rw - 10) / 2;
        if (places().size() > 1) {
            addRenderableWidget(TidepoolButton.of(Component.literal("<"), b -> turn(-1), rx, f.y() + 18, 16, 15).theme(T));
            addRenderableWidget(TidepoolButton.of(Component.literal(">"), b -> turn(1), rx + rw - 16, f.y() + 18, 16, 15).theme(T));
        }
        bottom(f, f.y() + 205);
        if (!town() && village()) return;
        if (town()) {
            int tw = (rw - 2 * GAP) / 3;
            var build = TidepoolButton.of(Component.literal(Tidepool.tr("planner.build")), b -> page(false, false), rx, f.y() + 35, tw, 14).theme(T);
            var plan = TidepoolButton.of(Component.literal(Tidepool.tr("planner.draft")), b -> page(true, false), rx + tw + GAP, f.y() + 35, tw, 14).theme(T);
            var zones = TidepoolButton.of(Component.literal(Tidepool.tr("planner.wards")), b -> page(false, true), rx + rw - tw, f.y() + 35, tw, 14).theme(T);
            (drafting ? plan : warding ? zones : build).primary();
            for (var tab : List.of(build, plan, zones)) addRenderableWidget(tab);
        }
        Built open = chosen == null ? null : on(chosen);
        if (open != null) {
            details(open, rx + 6, f.y() + 126);
            return;
        }
        if (drafting) {
            drafted(rx, f.y(), rw);
            return;
        }
        if (warding) {
            zoning(rx, f.y(), rw);
            return;
        }
        List<TownBuilding> kinds = kinds();
        int top = f.y() + (town() ? 65 : 51), tall = town() ? 11 : 12;
        for (int i = 0; i < kinds.size(); i++) {
            Row r = new Row(kinds.get(i), rx + 5 + i % 2 * half, top + i / 2 * tall, half, tall, false);
            r.active = may();
            addRenderableWidget(r);
        }
        if (!town() && !place().getString("Focus").isEmpty()) {
            int gy = f.y() + 84, w = (rw - GAP) / 2;
            addRenderableWidget(TidepoolButton.of(Tidepool.tr("planner.focus", place().getString("Focus")), b -> send("focus", ""), rx, gy, w).theme(T));
            var g = TidepoolButton.of(Tidepool.tr(place().getBoolean("Builds") ? "planner.governor_on" : "planner.governor_off"), b -> send("governor", ""), rx + w + GAP, gy, w).theme(T);
            g.active = may();
            addRenderableWidget(g);
        }
    }

    /** How many runs of the order are shown at once, and how far apart. */
    private static final int RUNS = 6, RUN = 12;

    /** The Draft page's own widgets: the kinds as a strip of pictures, the order's arrows, and the queue's switch. */
    private void drafted(int x, int y, int w) {
        TownBuilding[] all = TownBuilding.values();
        int step = (w - 8) / all.length;
        for (int i = 0; i < all.length; i++) {
            Row r = new Row(all[i], x + (w - step * all.length) / 2 + i * step, y + 53, step, 12, true);
            r.active = may();
            addRenderableWidget(r);
        }
        List<TownDraft.Run> runs = draft.runs();
        scroll = Math.max(0, Math.min(scroll, runs.size() - RUNS));
        for (int i = 0; i < RUNS && scroll + i < runs.size(); i++) {
            String at = plot(draft.entries().get(runs.get(scroll + i).from()).plot());
            int ry = y + 72 + i * RUN;
            var up = new Arrow(x + w - 28, ry, true, () -> send("draft", "up " + at));
            var down = new Arrow(x + w - 16, ry, false, () -> send("draft", "down " + at));
            up.active = may() && scroll + i > 0;
            down.active = may() && scroll + i < runs.size() - 1;
            addRenderableWidget(up);
            addRenderableWidget(down);
        }
        var clear = small(sure ? "planner.sure" : "planner.rub_all", x, y + 187, 64, () -> {
            if (sure) send("draft", "clear");
            else {
                sure = true;
                rebuildWidgets();
            }
        });
        var go = small(draft.building() ? "planner.pause" : "planner.start", x + 64 + GAP, y + 187, w - 64 - GAP, () -> send("draft", draft.building() ? "pause" : "start"));
        clear.active = go.active = may() && !draft.entries().isEmpty();
        if (!draft.building()) go.primary();
        addRenderableWidget(clear);
        addRenderableWidget(go);
    }

    private static String plot(CityPlan.Plot p) {
        return p.quarter().name() + " " + p.ex() + " " + p.ez();
    }

    /** Turns between the Build, Draft and Wards pages. */
    private void page(boolean draft, boolean zones) {
        drafting = draft;
        warding = zones;
        pick = null;
        ward = null;
        look();
        choose(null);
    }

    /** The Wards page's own widgets: the purposes, who fills the ward, and the reserve. */
    private void zoning(int x, int y, int w) {
        WardPlan.Purpose[] all = WardPlan.Purpose.values();
        int cw = (w - 10) / 3;
        for (int i = 0; i < all.length; i++) {
            Brush b = new Brush(all[i], x + 5 + i % 3 * cw, y + 55 + i / 3 * 17, cw);
            b.active = may();
            addRenderableWidget(b);
        }
        WardPlan.Ward on = ward == null ? null : wards.at(ward).orElse(null);
        boolean theirs = on == null ? fill : on.fill();
        int half = (w - GAP) / 2;
        var mine = small("planner.i_choose", x, y + 187, half, () -> fills(false));
        var citizens = small("planner.they_fill", x + half + GAP, y + 187, half, () -> fills(true));
        (theirs ? citizens : mine).primary();
        mine.active = citizens.active = may();
        addRenderableWidget(mine);
        addRenderableWidget(citizens);
        var more = new Arrow(x + w - 28, y + 170, true, () -> send("ward", "reserve " + (wards.reserve() + WardPlan.STEP)));
        var less = new Arrow(x + w - 16, y + 170, false, () -> send("ward", "reserve " + (wards.reserve() - WardPlan.STEP)));
        more.setMessage(Component.literal(Tidepool.tr("planner.reserve_more")));
        less.setMessage(Component.literal(Tidepool.tr("planner.reserve_less")));
        more.active = may() && wards.reserve() < WardPlan.MOST;
        less.active = may() && wards.reserve() > 0;
        addRenderableWidget(more);
        addRenderableWidget(less);
    }

    /** Who fills the ward that is looked at, and those painted from now on. */
    private void fills(boolean citizens) {
        fill = citizens;
        if (ward != null) wards.at(ward).ifPresent(w -> paint(w.purpose(), ward));
        rebuildWidgets();
    }

    private void paint(WardPlan.Purpose purpose, CityPlan.Plot at) {
        send("ward", "paint " + purpose.id + " " + (fill ? "fill" : "mine") + " " + plot(at));
    }

    /** One purpose a ward can have: its colour, a picture and its name, gold when it is the brush. */
    private final class Brush extends AbstractButton {
        private final WardPlan.Purpose purpose;

        Brush(WardPlan.Purpose purpose, int x, int y, int w) {
            super(x, y, w, 16, Component.literal(Tidepool.tr("planner.for." + purpose.id)));
            this.purpose = purpose;
        }

        @Override
        public void onPress() {
            brush = brush == purpose ? null : purpose;
        }

        @Override
        public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {
            Tidepool.click();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float partialTick) {
            int x = getX(), y = getY();
            if (brush == purpose) {
                g.fill(x, y, x + width, y + height, 0xFFC9A227);
                g.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFFF6D98A);
            } else if (isHoveredOrFocused() && active) g.fill(x, y, x + width, y + height, 0x30C9A227);
            g.fill(x + 2, y + 2, x + 14, y + 14, shade(colour(purpose), 0.45f));
            g.fill(x + 3, y + 3, x + 13, y + 13, shade(colour(purpose), 1));
            picture(g, sign(purpose), x + 8, y + 8, 10);
            g.drawString(font, Tidepool.fit(font, getMessage().getString(), width - 18), x + 17, y + 4, active ? T.cardText() : T.cardMuted(), false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    private static int colour(WardPlan.Purpose p) {
        return switch (p) {
            case HOMES -> 0xE6B65C;
            case TRADE -> 0x6CC46A;
            case CRAFT -> 0xE07C50;
            case LEISURE -> 0xB08CF0;
            case ARMS -> 0x7F98C4;
            case GREEN -> 0x5FA868;
        };
    }

    /** The building that stands for a purpose. */
    private static TownBuilding sign(WardPlan.Purpose p) {
        return switch (p) {
            case HOMES -> TownBuilding.HOUSE;
            case TRADE -> TownBuilding.MARKET;
            case CRAFT -> TownBuilding.WORKS;
            case LEISURE -> TownBuilding.TEMPLE;
            case ARMS -> TownBuilding.BARRACKS;
            case GREEN -> TownBuilding.GARDEN;
        };
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (!drafting || mx < rightX()) return super.mouseScrolled(mx, my, dx, dy);
        scroll -= (int) Math.signum(dy);
        rebuildWidgets();
        return true;
    }

    /** A small arrow that moves a run of the order up or down. */
    private final class Arrow extends AbstractButton {
        private final boolean up;
        private final Runnable does;

        Arrow(int x, int y, boolean up, Runnable does) {
            super(x, y, 11, 11, Component.literal(Tidepool.tr(up ? "planner.sooner" : "planner.later")));
            this.up = up;
            this.does = does;
        }

        @Override
        public void onPress() {
            does.run();
        }

        @Override
        public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {
            Tidepool.click();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float partialTick) {
            int x = getX(), y = getY(), ink = active ? INK : 0xFFB9AC8C;
            g.fill(x, y, x + width, y + height, ink);
            g.fill(x + 1, y + 1, x + width - 1, y + height - 1, isHoveredOrFocused() && active ? 0xFFF6D98A : 0xFFF6EBCB);
            for (int i = 0; i < 3; i++) g.fill(x + 5 - i, y + (up ? 4 + i : 6 - i), x + 6 + i, y + (up ? 5 + i : 7 - i), ink);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    private void bottom(Tidepool.Rect f, int y) {
        boolean anthem = data.getBoolean("Anthem");
        int n = anthem ? 5 : 4, x = f.x() + 7, w = (f.w() - 15 - (n - 1) * GAP) / n;
        List<TidepoolButton> row = new ArrayList<>();
        row.add(TidepoolButton.of(Component.literal(Tidepool.tr("planner.hall")), b -> hall(TownHallActionPayload.HALL), x, y, w, 16));
        row.add(TidepoolButton.of(Component.literal(Tidepool.tr("planner.vehicles")), b -> send("vehicles", ""), x, y, w, 16));
        if (anthem) row.add(TidepoolButton.of(Component.literal(Tidepool.tr("town.anthem")), b -> hall(TownHallActionPayload.ANTHEM), x, y, w, 16));
        row.add(TidepoolButton.of(Component.literal(Tidepool.tr("planner.look")), b -> { TownHallScreen.onLooks = true; hall(TownHallActionPayload.HALL); }, x, y, w, 16));
        row.add(TidepoolButton.of(Component.literal(Tidepool.tr("town.take_blueprint")), b -> hall(TownHallActionPayload.BLUEPRINT), x, y, w, 16));
        for (int i = 0; i < row.size(); i++) {
            row.get(i).setX(x + i * (w + GAP));
            addRenderableWidget(row.get(i).theme(T));
        }
    }

    /** The buttons of a building's own card. */
    private void details(Built b, int x, int y) {
        addRenderableWidget(small("planner.back", rightX() + rightW() - 40, frame().y() + 53, 34, () -> choose(null)));
        boolean spire = b.at().kind() == TownBuilding.SPIRE, stands = b.days() == 0 && !b.tag().getBoolean("Refit");
        String arg = b.at().plot().quarter().name() + " " + b.at().plot().ex() + " " + b.at().plot().ez();
        var raise = small("planner.raise", x, y, 58, () -> send("change", "raise " + arg));
        var move = small(moving ? "planner.moving" : "planner.move", x, y + 18, 58, () -> { moving = !moving; sure = false; weigh(); rebuildWidgets(); });
        var turn = small("planner.turn", x, y + 36, 58, () -> send("change", "turn " + arg));
        var down = small(sure ? "planner.sure" : b.days() == 0 ? "planner.down" : "planner.cancel", x, y + 54, 58, () -> {
            if (sure) send("change", "down " + arg);
            else { sure = true; moving = false; weigh(); rebuildWidgets(); }
        });
        raise.active = may() && stands && b.tag().contains("Raise") && !b.tag().contains("RaiseNo");
        move.active = turn.active = may() && stands && !spire;
        down.active = may() && !b.tag().getBoolean("Refit") && !(spire && b.days() == 0);
        if (moving) move.primary();
        for (var w : List.of(raise, move, turn, down)) addRenderableWidget(w);
    }

    private TidepoolButton small(String key, int x, int y, int w, Runnable does) {
        return TidepoolButton.of(Component.literal(Tidepool.tr(key)), b -> does.run(), x, y, w, 14).theme(T);
    }

    private void turn(int by) {
        at = Math.floorMod(at + by, places().size());
        data.remove("Say");
        if (pick != null && !kinds().contains(pick)) pick = null;
        look();
        choose(null);
    }

    private void choose(CityPlan.Plot plot) {
        chosen = plot;
        moving = sure = false;
        if (plot != null) pick = null;
        weigh();
        rebuildWidgets();
    }

    /** One kind of building in the list: its picture and name, gold when it is picked. */
    private final class Row extends AbstractButton {
        private final TownBuilding kind;
        private final boolean bare;

        /** {@code bare} shows the picture alone. */
        Row(TownBuilding kind, int x, int y, int w, int h, boolean bare) {
            super(x, y, w, h, Component.literal(kind.displayName));
            this.kind = kind;
            this.bare = bare;
        }

        @Override
        public void onPress() {
            pick = pick == kind ? null : kind;
            weigh();
        }

        @Override
        public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {
            Tidepool.click();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float partialTick) {
            int x = getX(), y = getY();
            if (pick == kind) {
                g.fill(x, y, x + width, y + height, 0xFFC9A227);
                g.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFFF6D98A);
            } else if (isHoveredOrFocused() && active) g.fill(x, y, x + width, y + height, 0x30C9A227);
            tile(g, x + 1, y + (height - 10) / 2, 10, kind, false);
            if (bare) return;
            g.drawString(font, Tidepool.fit(font, kind.displayName, width - 15), x + 14, y + height - 10, active && why(kind) == null ? T.cardText() : T.cardMuted(), false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    /** Why a kind can't be ordered now whatever the plot, or null. */
    private String why(TownBuilding kind) {
        if (town() && kind.unique() && (built.stream().anyMatch(b -> b.at().kind() == kind) || drafting && draft.entries().stream().anyMatch(e -> e.kind() == kind))) return Tidepool.tr("planner.one_only");
        return null;
    }

    private boolean affords(TownBuilding kind) {
        return data.getLong("Materials") >= kind.materials && data.getLong("Money") >= kind.money();
    }

    private static String price(TownBuilding kind) {
        return Tidepool.tr("planner.materials", kind.materials) + (kind.money() > 0 ? ", " + Tidepool.money(kind.money()) : "");
    }

    // ---- what stands ----------------------------------------------------------------------------------------------------

    /** {@code days} until it stands: 0 when it does, -1 when its builders decide. */
    private record Built(TownBuilding.Placed at, int ward, boolean placed, int days, CompoundTag tag) {}

    /** Reads the place that is shown. */
    private void look() {
        map = new PlanMap(rings(), MAP);
        List<Built> out = new ArrayList<>();
        for (Tag t : place().getList("Buildings", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            TownBuilding kind = TownBuilding.byId(b.getString("Kind")).orElse(null);
            if (kind == null) continue;
            CityPlan.Plot plot = new CityPlan.Plot(CityPlan.Quarter.valueOf(b.getString("Q")), b.getInt("X"), b.getInt("Z"));
            out.add(new Built(new TownBuilding.Placed(kind, plot, new UUID(0, out.size()), b.getInt("Days") == 0, b.getBoolean("Wide")).atLevel(b.getInt("Level")),
                    b.getInt("Ward"), b.getBoolean("Placed"), b.getInt("Days"), b));
        }
        built = out;
        List<TownDraft.Entry> pencilled = new ArrayList<>();
        if (town()) for (Tag t : place().getList("Draft", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            TownBuilding.byId(b.getString("Kind")).ifPresent(k -> pencilled.add(new TownDraft.Entry(k, new CityPlan.Plot(CityPlan.Quarter.valueOf(b.getString("Q")), b.getInt("X"), b.getInt("Z")), b.getBoolean("Wide"))));
        }
        draft = new TownDraft(pencilled, place().getBoolean("Drafting"));
        WardPlan painted = WardPlan.NONE.reserve(place().getInt("Reserve"));
        stuck.clear();
        if (town()) for (Tag t : place().getList("Wards", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            if (b.contains("Waits")) stuck.put(new CityPlan.Plot(CityPlan.Quarter.valueOf(b.getString("Q")), b.getInt("X"), b.getInt("Z")), b.getString("Waits"));
            var purpose = WardPlan.Purpose.byId(b.getString("For"));
            if (purpose.isPresent()) painted = painted.with(new CityPlan.Plot(CityPlan.Quarter.valueOf(b.getString("Q")), b.getInt("X"), b.getInt("Z")), new WardPlan.Ward(purpose.get(), b.getBoolean("Fill")));
        }
        wards = painted;
        if (!town()) drafting = warding = false;
        map = new PlanMap(shown(), MAP);
    }

    /** The plot rings on the map: the town's own, and on the Draft page those of the size it grows to next. */
    private int shown() {
        int out = rings();
        if (!drafting) return out;
        for (dev.primordia.core.civ.CitySize s : dev.primordia.core.civ.CitySize.values()) if (s.rings > rings()) {
            out = s.rings;
            break;
        }
        for (TownDraft.Entry e : draft.entries()) for (CityPlan.Plot p : e.plots()) out = Math.max(out, Math.max(p.ex(), p.ez()) + 1);
        return Math.min(out, CityPlan.MAX_RINGS);
    }

    private Built on(CityPlan.Plot p) {
        for (Built b : built) if (b.at().plots().contains(p)) return b;
        return null;
    }

    /** A city's ward by one of its plots, or -1. */
    private static int ward(CityPlan.Plot p) {
        if (p.ward().isEmpty()) return -1;
        for (int i = 0; i < CityPlans.WARDS; i++) if (CityPlans.plot(i).equals(p.ward().get().get(0))) return i;
        return -1;
    }

    private boolean ruined(int ward) {
        return ward >= 0 && java.util.Arrays.stream(place().getIntArray("Ruins")).anyMatch(i -> i == ward);
    }

    /** What the next click puts down: the picked kind, or the building that is moving. */
    private TownBuilding putting() {
        if (!moving) return pick;
        Built b = chosen == null ? null : on(chosen);
        return b == null ? null : b.at().kind();
    }

    private int puttingLevel() {
        return moving && on(chosen) != null ? on(chosen).at().level() : 1;
    }

    /** The plots a building would take here: a whole ward where it is free, else the one; none where it can't go. */
    private List<CityPlan.Plot> takes(TownBuilding kind, CityPlan.Plot p) {
        if (!town()) return ruined(ward(p)) ? List.of() : p.ward().orElse(List.of());
        if (!free(p)) return List.of();
        boolean ward = TownForms.wardSized(kind) && p.ward().isPresent() && p.ward().get().stream().allMatch(q -> q.ex() < shown() && q.ez() < shown() && free(q));
        return ward ? p.ward().get() : List.of(p);
    }

    /** Whether nothing stands there, nor is pencilled in while a draft is drawn. */
    private boolean free(CityPlan.Plot p) {
        return on(p) == null && (!drafting || draft.on(p).isEmpty());
    }

    /** The town without what stands on these plots, nor the building that is moving. */
    private List<TownBuilding.Placed> others(List<CityPlan.Plot> plots) {
        Built away = moving ? on(chosen) : null;
        var stand = built.stream().filter(b -> b != away).map(Built::at);
        if (drafting) stand = java.util.stream.Stream.concat(built.stream().map(b -> standing(b.at())), draft.entries().stream().map(TownDraft.Entry::built));
        return stand.filter(b -> b.plots().stream().noneMatch(plots::contains)).toList();
    }

    /** A building as it will be once its builders are done. */
    private static TownBuilding.Placed standing(TownBuilding.Placed b) {
        return b.done() ? b : new TownBuilding.Placed(b.kind(), b.plot(), b.order(), true, b.ward()).atLevel(b.level());
    }

    private static double value(List<TownEffects.Link> links) {
        double v = 0;
        for (TownEffects.Link l : links) v += l.cheer() + l.credits() / 400 + l.trade() / 50;
        return v;
    }

    /** Works out what the next building would be worth on each plot. */
    private void weigh() {
        worth.clear();
        TownBuilding kind = putting();
        if (kind == null || village() && !town()) return;
        TownEffects.Links town = null;
        double alone = value(new TownEffects.Links(List.of(), shown()).adding(List.of(new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 1, 1)), kind, puttingLevel()));
        for (CityPlan.Plot p : CityPlan.plots(shown())) {
            if (worth.containsKey(p)) continue;
            List<CityPlan.Plot> takes = takes(kind, p);
            if (takes.isEmpty()) continue;
            if (town == null || !town()) town = new TownEffects.Links(others(takes), shown(), wards); // a held city's own building makes way for it
            double v = value(town.adding(takes, kind, puttingLevel())) - alone;
            for (CityPlan.Plot q : takes) worth.put(q, v);
        }
    }

    // ---- clicks -----------------------------------------------------------------------------------------------------------

    private CityPlan.Plot under(double mx, double my) {
        CityPlan.Plot p = map.at(mx - midX(), my - midY());
        return p != null && village() && p.ring() > 1 ? null : p;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        CityPlan.Plot p = under(mx, my);
        if (p == null) return super.mouseClicked(mx, my, button);
        if (warding) {
            var key = WardPlan.key(p);
            if (key.isEmpty()) return true;
            ward = key.get();
            if (button != 0 && may() && wards.at(p).isPresent()) send("ward", "clear " + plot(ward));
            else if (button == 0 && brush != null && may()) paint(brush, ward);
            rebuildWidgets();
        } else if (drafting) {
            if (!may()) return true;
            if (draft.on(p).isPresent()) send("draft", "rub " + plot(p));
            else if (button != 0) {
                pick = null;
                choose(null);
            } else if (pick != null && on(p) == null) send("draft", "add " + pick.id + " " + plot(p));
            else return true;
        } else if (town()) {
            Built here = on(p);
            if (button != 0) {
                pick = null;
                choose(null);
            } else if (moving) {
                if (takes(putting(), p).isEmpty()) return true;
                CityPlan.Plot from = chosen;
                send("change", "move " + from.quarter().name() + " " + from.ex() + " " + from.ez() + " " + p.quarter().name() + " " + p.ex() + " " + p.ez());
                chosen = null;
            } else if (here != null) choose(here.at().plot());
            else if (pick != null && may()) send("place", pick.id + " " + p.quarter().name() + " " + p.ex() + " " + p.ez());
            else if (chosen != null) choose(null);
            else return true;
        } else {
            int ward = ward(p);
            if (ward < 0 || village() || !may()) return true;
            if (button == 1) send("clear", String.valueOf(ward));
            else if (pick != null) send("place", pick.id + " " + ward);
            else return true;
        }
        Tidepool.click();
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        if (pointer != null) {
            mx = frame().x() + pointer[0];
            my = frame().y() + pointer[1];
        }
        renderBackground(g, mx, my, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, Tidepool.tr("planner.title"), f.cx(), f.y() + 4);
        int rx = rightX(), rw = rightW();
        Tidepool.centred(g, font, Tidepool.fit(font, place().getString("Name"), rw - 40), rx + rw / 2, f.y() + 22, T.head(), false);
        if (!drafting && !warding) Tidepool.centred(g, font, Tidepool.fit(font, Tidepool.tr("planner.stock", Tidepool.number((int) data.getLong("Materials")), Tidepool.number((int) data.getLong("Money"))), rw), rx + rw / 2, f.y() + (town() ? 52 : 37), T.cardText(), false);
        CityPlan.Plot over = under(mx, my);
        drawMap(g, over);
        List<String> tip = right(g, f, mx, my);
        for (var r : renderables) r.render(g, mx, my, partialTick);
        for (var r : renderables) if (r instanceof Row row && row.isHovered()) tip = about(row.kind);
        if (over != null) plotTip(g, over, mx, my);
        else if (!tip.isEmpty()) T.tooltip(g, font, tip, mx, my, width, height);
        else say(g);
    }

    /** What came of the last click, over the top of the map for a while. */
    private void say(GuiGraphics g) {
        if (!data.contains("Say") || Util.getMillis() - said > SAY || Minecraft.getInstance().getConnection() == null) return;
        Component say = Component.Serializer.fromJson(data.getString("Say"), Minecraft.getInstance().getConnection().registryAccess());
        if (say == null) return;
        glass(g, wrap(List.of(say.getString()), 0xFFF1EBDD), midX() - CARD / 2 + 4, midY() - CARD / 2 + 4);
    }

    private void drawMap(GuiGraphics g, CityPlan.Plot over) {
        int cx = midX(), cy = midY(), h = map.half, sq = map.square();
        T.card(g, cx - CARD / 2, cy - CARD / 2, CARD, CARD);
        g.fill(cx - MAP / 2, cy - MAP / 2, cx + MAP / 2, cy + MAP / 2, 0xFF9FB56A); // the land round it
        boolean walled = rings() > 2 && !village() && shown() == rings();
        if (walled) {
            g.fill(cx - h, cy - h, cx + h, cy + h, 0xFF4A443C);
            g.fill(cx - h + 1, cy - h + 1, cx + h - 1, cy + h - 1, 0xFF8F8A7E);
        }
        g.fill(cx - h + 3, cy - h + 3, cx + h - 3, cy + h - 3, 0xFFC9B48A);
        int av = PlanMap.AVENUE;
        g.fill(cx - av, cy - h, cx + av, cy + h, 0xFFDCCBA0);
        g.fill(cx - h, cy - av, cx + h, cy + av, 0xFFDCCBA0);
        g.fill(cx - sq, cy - sq, cx + sq, cy + sq, 0xFFE6D8B2);
        for (int x = -sq + 2; x < sq; x += 4) for (int y = -sq + 2; y < sq; y += 4) g.fill(cx + x, cy + y, cx + x + 1, cy + y + 1, 0xFFD2C096);
        if (walled) for (int s = -1; s <= 1; s += 2) for (int i = -3; i <= 3; i++) { // towers, with the gates between the middle two
            int along = i == 0 ? av + 3 : Math.round(i * (h - 2) / 3f), out = s * (h - 2);
            tower(g, cx + along, cy + out);
            tower(g, cx + out, cy + along);
            if (i == 0) {
                tower(g, cx - along, cy + out);
                tower(g, cx + out, cy - along);
            }
        }
        if (town()) wards.wards().forEach((at, w) -> { // the ground of a painted ward shows round its plots
            if (at.ward().get().stream().anyMatch(p -> p.ex() >= shown() || p.ez() >= shown())) return;
            PlanMap.Box x = map.box(at.ward().get());
            int out = 1;
            g.fill(cx + x.x() - out, cy + x.y() - out, cx + x.x() + x.size() + out, cy + x.y() + x.size() + out, shade(colour(w.purpose()), 0.7f));
        });
        for (CityPlan.Plot p : CityPlan.plots(shown())) {
            if (village() && p.ring() > 1) continue;
            if (on(p) == null) empty(g, cx, cy, p);
            if (p.ex() >= rings() || p.ez() >= rings()) { // not the town's yet
                PlanMap.Box x = map.box(p);
                g.fill(cx + x.x(), cy + x.y(), cx + x.x() + x.size(), cy + x.y() + x.size(), 0x509FB56A);
            }
        }
        Built open = chosen == null ? null : on(chosen);
        java.util.Set<TownBuilding.Placed> near = open == null || moving ? java.util.Set.of() : new TownEffects.Links(built.stream().map(Built::at).toList(), rings()).beside(open.at().plots());
        for (Built b : built) {
            PlanMap.Box x = map.box(b.at().plots());
            if (warding) {
                var w = wards.at(b.at().plot());
                g.fill(cx + x.x(), cy + x.y(), cx + x.x() + x.size(), cy + x.y() + x.size(), w.map(v -> shade(colour(v.purpose()), 1)).orElse(0xFFD8C9A0));
                picture(g, b.at().kind(), cx + x.cx(), cy + x.cy(), x.size());
                continue;
            }
            boolean dim = open != null && b != open && !near.contains(b.at());
            tile(g, cx + x.x(), cy + x.y(), x.size(), b.at().kind(), ruined(b.ward()) || b.days() != 0);
            if (b.placed()) g.renderOutline(cx + x.x(), cy + x.y(), x.size(), x.size(), T.head());
            pips(g, cx + x.x(), cy + x.y() + x.size(), b.at().level());
            if (dim || drafting) g.fill(cx + x.x(), cy + x.y(), cx + x.x() + x.size(), cy + x.y() + x.size(), 0x90D8C69C);
            if (!town() && worth.getOrDefault(b.at().plot(), 0.0) != 0) mark(g, cx + x.x(), cy + x.y(), x.size(), worth.get(b.at().plot()) > 0 ? GOOD : BAD);
        }
        if (warding && ward != null && ward.ward().get().stream().allMatch(p -> p.ex() < shown() && p.ez() < shown())) {
            PlanMap.Box x = map.box(ward.ward().get());
            for (int i = 1; i <= 2; i++) g.renderOutline(cx + x.x() - i, cy + x.y() - i, x.size() + 2 * i, x.size() + 2 * i, 0xFFFFFFFF);
        }
        if (town() && !warding) for (int i = 0; i < draft.entries().size(); i++) // those past the edge show on the Draft page alone
            if (draft.entries().get(i).plots().stream().allMatch(p -> p.ex() < shown() && p.ez() < shown())) pencil(g, cx, cy, draft.entries().get(i), i + 1);
        int[] hall = map.hall();
        g.fill(cx + hall[0], cy + hall[1], cx + hall[0] + hall[2], cy + hall[1] + hall[3], INK);
        g.fill(cx + hall[0] + 1, cy + hall[1] + 1, cx + hall[0] + hall[2] - 1, cy + hall[1] + hall[3] - 1, 0xFFF2C24A);
        g.fill(cx + hall[0] + 1, cy + hall[1] + hall[3] - 3, cx + hall[0] + hall[2] - 1, cy + hall[1] + hall[3] - 1, 0xFFC9962A);
        g.blitSprite(Tidepool.sprite("plan_hall"), cx - 6, cy + hall[1] + (hall[3] - 12) / 2, 13, 12);
        halo(g, Tidepool.tr("planner.hall"), cx, cy - sq + 3);

        if (open != null && !moving) {
            for (TownBuilding.Placed n : near) line(g, built.stream().filter(b -> b != open).map(Built::at).toList(), open.at().plots(), n, open.at().kind(), open.at().level());
            PlanMap.Box x = map.box(open.at().plots());
            g.renderOutline(cx + x.x() - 1, cy + x.y() - 1, x.size() + 2, x.size() + 2, 0xFFFFFFFF);
        }
        TownBuilding kind = putting();
        if (over == null || kind == null) return;
        List<CityPlan.Plot> takes = takes(kind, over);
        if (takes.isEmpty()) return;
        List<TownBuilding.Placed> others = others(takes);
        for (TownBuilding.Placed n : new TownEffects.Links(others, shown()).beside(takes)) line(g, others, takes, n, kind, puttingLevel());
        PlanMap.Box x = map.box(takes);
        g.fill(cx + x.x(), cy + x.y(), cx + x.x() + x.size(), cy + x.y() + x.size(), 0xFFF6EBCB);
        picture(g, kind, cx + x.cx(), cy + x.cy(), x.size());
        g.renderOutline(cx + x.x() - 1, cy + x.y() - 1, x.size() + 2, x.size() + 2, 0xFFFFFFFF);
    }

    /** A building that is only pencilled in: blue lines on paper, with its place in the order. */
    private void pencil(GuiGraphics g, int cx, int cy, TownDraft.Entry e, int n) {
        PlanMap.Box b = map.box(e.plots());
        int x = cx + b.x(), y = cy + b.y(), blue = T.head();
        g.fill(x, y, x + b.size(), y + b.size(), 0xFFF6EBCB);
        for (int i = 0; i < b.size(); i += 4) {
            int to = Math.min(b.size(), i + 2);
            g.fill(x + i, y, x + to, y + 1, blue);
            g.fill(x + i, y + b.size() - 1, x + to, y + b.size(), blue);
            g.fill(x, y + i, x + 1, y + to, blue);
            g.fill(x + b.size() - 1, y + i, x + b.size(), y + to, blue);
        }
        String s = String.valueOf(n);
        g.pose().pushPose();
        boolean fits = font.width(s) <= b.size() - 2;
        g.pose().translate(x + b.size() / 2f, y + b.size() / 2f, 0);
        if (!fits) g.pose().scale(0.5f, 0.5f, 1); // three figures on the smallest plots
        g.drawString(font, s, -font.width(s) / 2, -4, blue, false);
        g.pose().popPose();
    }

    private static void tower(GuiGraphics g, int x, int y) {
        g.fill(x - 2, y - 2, x + 3, y + 3, 0xFF4A443C);
        g.fill(x - 1, y - 1, x + 2, y + 2, 0xFFB4AE9E);
    }

    private void empty(GuiGraphics g, int cx, int cy, CityPlan.Plot p) {
        PlanMap.Box b = map.box(p);
        Double v = worth.get(p);
        var zone = warding ? wards.at(p) : java.util.Optional.<WardPlan.Ward>empty();
        if (zone.isPresent()) {
            int c = colour(zone.get().purpose());
            g.fill(cx + b.x(), cy + b.y(), cx + b.x() + b.size(), cy + b.y() + b.size(), shade(c, 1));
            g.fill(cx + b.x() + 2, cy + b.y() + 2, cx + b.x() + b.size() - 2, cy + b.y() + b.size() - 2, shade(c, zone.get().fill() ? 1.25f : 1.08f));
            return;
        }
        int face = v == null ? 0xFFA9BF74 : v > 0 ? 0xFF7FD06A : v < 0 ? 0xFFE08A70 : 0xFFE9DDB4, edge = v == null ? 0xFF8CA25A : v > 0 ? GOOD : v < 0 ? BAD : 0xFFB9AC8C;
        g.fill(cx + b.x(), cy + b.y(), cx + b.x() + b.size(), cy + b.y() + b.size(), edge);
        g.fill(cx + b.x() + 1, cy + b.y() + 1, cx + b.x() + b.size() - 1, cy + b.y() + b.size() - 1, face);
    }

    private static void mark(GuiGraphics g, int x, int y, int size, int colour) {
        g.renderOutline(x, y, size, size, colour);
        g.renderOutline(x + 1, y + 1, size - 2, size - 2, colour);
    }

    /** Small gold squares at the foot of a building raised to level 2 or 3. */
    private static void pips(GuiGraphics g, int x, int bottom, int level) {
        for (int i = 1; i < level; i++) g.fill(x + 2 + (i - 1) * 3, bottom - 4, x + 4 + (i - 1) * 3, bottom - 2, GOLD);
    }

    /** A line to a neighbour that makes a difference to what a building does: gold for the better, red for the worse. */
    private void line(GuiGraphics g, List<TownBuilding.Placed> others, List<CityPlan.Plot> from, TownBuilding.Placed to, TownBuilding kind, int level) {
        List<TownBuilding.Placed> without = others.stream().filter(b -> b != to).toList();
        double v = value(new TownEffects.Links(others, shown(), wards).adding(from, kind, level)) - value(new TownEffects.Links(without, shown(), wards).adding(from, kind, level));
        if (Math.abs(v) < 1e-6) return;
        PlanMap.Box a = map.box(from), b = map.box(to.plots());
        int n = Math.max(1, Math.max(Math.abs(a.cx() - b.cx()), Math.abs(a.cy() - b.cy())));
        for (int wide = 2; wide >= 1; wide--)
            for (int i = 0; i <= n; i++) {
                int x = midX() + a.cx() + Math.round((b.cx() - a.cx()) * i / (float) n), y = midY() + a.cy() + Math.round((b.cy() - a.cy()) * i / (float) n);
                g.fill(x - wide, y - wide, x + wide, y + wide, wide == 2 ? INK : v > 0 ? GOLD : 0xFFE05A48);
            }
    }

    /** A plot with a building on it: its colour, a lit edge, and its picture. Pale while it is not standing. */
    private static void tile(GuiGraphics g, int x, int y, int size, TownBuilding kind, boolean faint) {
        int c = colour(kind);
        g.fill(x, y, x + size, y + size, shade(c, 0.45f));
        g.fill(x + 1, y + 1, x + size - 1, y + size - 1, shade(c, 1));
        g.fill(x + 1, y + 1, x + size - 1, y + 2, shade(c, 1.15f));
        g.fill(x + 1, y + size - 2, x + size - 1, y + size - 1, shade(c, 0.8f));
        picture(g, kind, x + size / 2, y + size / 2, size);
        if (!faint) return;
        for (int i = 0; i < size; i += 4) for (int j = 0; j < size; j += 4) g.fill(x + i, y + j, x + Math.min(size, i + 2), y + Math.min(size, j + 2), 0xB0F6EBCB);
    }

    /** A building's picture round a middle, as many times its 8 pixels as a tile of {@code size} takes. */
    private static void picture(GuiGraphics g, TownBuilding kind, int cx, int cy, int size) {
        int s = 8 * Math.max(1, (size - 2) / 8);
        g.blitSprite(Tidepool.sprite("plan_" + kind.id), cx - s / 2, cy - s / 2, s, s);
    }

    private static int shade(int c, float f) {
        return 0xFF000000 | Math.min(255, (int) ((c >> 16 & 255) * f)) << 16 | Math.min(255, (int) ((c >> 8 & 255) * f)) << 8 | Math.min(255, (int) ((c & 255) * f));
    }

    private void halo(GuiGraphics g, String s, int cx, int y) {
        int x = cx - font.width(s) / 2;
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) if (dx != 0 || dy != 0) g.drawString(font, s, x + dx, y + dy, 0xFFF6EBCB, false);
        g.drawString(font, s, x, y, T.head(), false);
    }

    // ---- the see-through box ----------------------------------------------------------------------------------------------

    /** What the pointer is over on the map, in a box the plan shows through, clear of the Hall and of the plot itself. */
    private void plotTip(GuiGraphics g, CityPlan.Plot over, int mx, int my) {
        List<String> tip = new ArrayList<>();
        boolean zone = warding && WardPlan.key(over).isPresent();
        Built here = zone ? null : on(over);
        TownBuilding kind = putting();
        if (zone) {
            var is = wards.at(over);
            tip.add(is.map(w -> Tidepool.tr("planner.ward_for", Tidepool.tr("planner.for." + w.purpose().id))).orElse(Tidepool.tr("planner.ward_plain")));
            if (is.isPresent()) tip.add(Tidepool.tr(is.get().fill() ? "planner.they_fill_it" : "planner.you_fill_it"));
            if (may() && brush != null && is.filter(w -> w.purpose() == brush).isEmpty()) tip.add(Tidepool.tr("planner.paint", Tidepool.tr("planner.for." + brush.id)));
            if (may() && is.isPresent()) tip.add(Tidepool.tr("planner.unpaint"));
        }
        List<CityPlan.Plot> takes = kind == null ? List.of() : takes(kind, over);
        if (!takes.isEmpty()) {
            tip.add(Tidepool.tr("planner.here", kind.displayName));
            links(tip, others(takes), takes, kind, puttingLevel());
            if (town() && takes.size() > 1) tip.add(Tidepool.tr("planner.whole_ward"));
            if (drafting && (over.ex() >= rings() || over.ez() >= rings())) tip.add(Tidepool.tr("planner.later_plot"));
            if (moving) tip.add(Tidepool.tr("planner.put_here"));
            else if (why(kind) != null) tip.add("- " + why(kind));
            else if (drafting) tip.add(Tidepool.tr("planner.pencil", price(kind)));
            else tip.add(affords(kind) ? Tidepool.tr("planner.order", price(kind)) : "- " + Tidepool.tr("planner.short", price(kind)));
        } else if (drafting && draft.on(over).isPresent()) {
            TownDraft.Entry e = draft.on(over).get();
            tip.add(Tidepool.tr("planner.pencilled", e.kind().displayName, draft.entries().indexOf(e) + 1));
            links(tip, others(e.plots()), e.plots(), e.kind(), 1);
            tip.add(Tidepool.tr("planner.rub"));
        } else if (!tip.isEmpty()) { // a ward, told of already
        } else if (here != null) {
            tip.add(here.at().level() > 1 ? Tidepool.tr("planner.level", here.at().kind().displayName, here.at().level()) : here.at().kind().displayName);
            if (ruined(here.ward())) tip.add(Tidepool.tr("planner.ruined"));
            else if (here.days() > 0) tip.add(Tidepool.tr("planner.days", here.days()));
            else if (here.days() < 0) tip.add(Tidepool.tr("planner.builders"));
            else links(tip, built.stream().filter(b -> b != here).map(Built::at).toList(), here.at().plots(), here.at().kind(), here.at().level());
            if (drafting || warding) {}
            else if (town()) tip.add(Tidepool.tr("planner.click_change"));
            else if (here.placed() && may()) tip.add(Tidepool.tr(here.days() > 0 ? "planner.call_off" : "planner.clear"));
        } else tip.add(Tidepool.tr("planner.empty"));
        if (!town() && kind != null && over.ward().isEmpty()) tip.add(Tidepool.tr("planner.square"));

        List<Line> lines = wrap(tip, 0xFFE8D8B0);
        int w = wide(lines), h = lines.size() * 10 + 8;
        PlanMap.Box b = map.box(!takes.isEmpty() ? takes : drafting && draft.on(over).isPresent() ? draft.on(over).get().plots() : here != null ? here.at().plots() : warding && over.ward().isPresent() ? over.ward().get() : List.of(over));
        int[] hall = map.hall();
        int bx = midX() + b.x(), by = midY() + b.y(), hx = midX() + hall[0], hy = midY() + hall[1], hh = hall[3] + 14;
        int left = midX() - CARD / 2 + 2, x = Math.max(left, Math.min(left + CARD - 4 - w, bx + b.size() / 2 - w / 2)), y = by + b.size() + 4;
        int[][] tries = {{x, by + b.size() + 4}, {x, by - h - 4}, {bx + b.size() + 4, by - 4}, {bx - w - 4, by - 4}, {x, midY() + map.square() + 2}};
        for (int[] t : tries) {
            if (t[0] < 2 || t[1] < 2 || t[0] + w > width - 2 || t[1] + h > height - 2) continue;
            if (t[0] < hx + hall[2] && t[0] + w > hx && t[1] < hy + hh && t[1] + h > hy) continue;
            x = t[0];
            y = t[1];
            break;
        }
        glass(g, lines, x, Math.min(y, height - 2 - h));
    }

    /** A line of the see-through box and its colour. */
    private record Line(String text, int colour) {}

    /** Cuts what to say into lines no wider than the map: green for what is good, red for what isn't, the first in gold. */
    private List<Line> wrap(List<String> says, int plain) {
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < says.size(); i++) {
            String s = says.get(i);
            int colour = s.startsWith("+ ") ? 0xFF8FE39A : s.startsWith("- ") ? 0xFFFF9C86 : i == 0 && says.size() > 1 ? GOLD : plain;
            for (var l : font.getSplitter().splitLines(s, CARD - 20, net.minecraft.network.chat.Style.EMPTY)) out.add(new Line(l.getString(), colour));
        }
        return out;
    }

    private int wide(List<Line> lines) {
        int w = 0;
        for (Line l : lines) w = Math.max(w, font.width(l.text()) + 12);
        return w;
    }

    private void glass(GuiGraphics g, List<Line> lines, int x, int y) {
        int w = wide(lines), h = lines.size() * 10 + 8, navy = 0xD01B3158;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.fill(x + 1, y, x + w - 1, y + h, navy);
        g.fill(x, y + 1, x + 1, y + h - 1, navy);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, navy);
        g.renderOutline(x + 1, y + 1, w - 2, h - 2, 0x806E93CC);
        for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i).text(), x + 6, y + 5 + i * 10, lines.get(i).colour(), true);
        g.pose().popPose();
    }

    /** What a building does here by what stands beside it: a line for each link. */
    private void links(List<String> tip, List<TownBuilding.Placed> others, List<CityPlan.Plot> plots, TownBuilding kind, int level) {
        List<TownEffects.Link> links = new TownEffects.Links(others, shown(), wards).adding(plots, kind, level);
        if (links.isEmpty() && !kind.civic()) tip.add(Tidepool.tr("planner.no_links"));
        for (TownEffects.Link l : links) {
            List<String> does = new ArrayList<>();
            int money = CivTuning.money(l.credits() + l.trade());
            if (money != 0) does.add(Tidepool.tr("planner.link_money", (money > 0 ? "+" : "") + Tidepool.number(money), Tidepool.tr("money.name")));
            if (l.cheer() != 0) does.add(Tidepool.tr("planner.link_mood", (l.cheer() > 0 ? "+" : "") + l.cheer()));
            tip.add((l.cheer() < 0 || money < 0 ? "- " : "+ ") + l.text() + ": " + String.join(", ", does));
        }
    }

    // ---- the right side -----------------------------------------------------------------------------------------------------

    /** Draws the right side under its buttons, and returns what to say about the need the pointer is over. */
    private List<String> right(GuiGraphics g, Tidepool.Rect f, int mx, int my) {
        int x = rightX(), w = rightW(), y = f.y() + 48, end = f.y() + 201;
        CompoundTag c = place();
        Built open = chosen == null ? null : on(chosen);
        if (open != null) {
            T.card(g, x, y + 2, w, end - y - 2);
            card(g, open, x + 6, y + 8, w - 12);
            return List.of();
        }
        if (warding) {
            zones(g, x, f.y(), w);
            return List.of();
        }
        if (drafting) {
            order(g, x, f.y(), w);
            return List.of();
        }
        if (town()) {
            ListTag needs = c.getList("Needs", Tag.TAG_COMPOUND);
            T.card(g, x, f.y() + 62, w, 94);
            T.card(g, x, f.y() + 158, w, end - f.y() - 158);
            if (needs.isEmpty()) line(g, Tidepool.tr("planner.help_town"), x + 6, f.y() + 163, w - 12, T.cardMuted(), end);
            List<String> tip = List.of();
            int cw = (w - 18) / 2;
            for (int i = 0; i < needs.size() && i < 6; i++) {
                CompoundTag n = needs.getCompound(i);
                int nx = x + 6 + i % 2 * (cw + 6), ny = f.y() + 161 + i / 2 * 13, have = n.getInt("Have"), need = n.getInt("Need");
                boolean ok = have >= need;
                String v = Tidepool.number(have) + "/" + Tidepool.number(need), key = n.getString("Key");
                g.drawString(font, Tidepool.fit(font, Tidepool.tr("planner.need." + key), cw - font.width(v) - 3), nx, ny, T.cardText(), false);
                g.drawString(font, v, nx + cw - font.width(v), ny, ok ? GOOD : BAD, false);
                g.fill(nx, ny + 9, nx + cw, ny + 12, 0xFF2A2216);
                g.fill(nx + 1, ny + 10, nx + 1 + (int) ((cw - 2) * (need <= 0 ? 1 : Math.min(1.0, have / (double) need))), ny + 11, ok ? 0xFF5AB36A : 0xFFD06048);
                if (mx >= nx && mx < nx + cw && my >= ny && my < ny + 13) tip = List.of(Tidepool.tr("planner.need." + key), Tidepool.tr("planner.need_tip." + key));
            }
            return tip;
        }
        if (!village()) {
            T.card(g, x, y, w, 31);
            y += 54;
        }
        T.card(g, x, y, w, end - y);
        x += 6;
        y += 5;
        w -= 12;
        y = line(g, Tidepool.tr("planner.city", c.getString("Size"), c.getInt("Level"), c.getInt("Citizens"), c.getInt("Loyalty")), x, y, w, T.cardText(), end);
        y = line(g, Tidepool.tr("planner.makes", Tidepool.number(c.getInt("Makes")), Tidepool.tr("money.name")), x, y, w, T.cardText(), end);
        int mood = c.getInt("Mood");
        if (mood != 0) y = line(g, Tidepool.tr("planner.mood", (mood > 0 ? "+" : "") + mood), x, y, w, mood > 0 ? GOOD : BAD, end);
        y += 3;
        if (village()) line(g, Tidepool.tr("planner.village"), x, y, w, T.cardMuted(), end);
        else if (pick == null) line(g, Tidepool.tr("planner.help_city"), x, y, w, T.cardMuted(), end);
        else {
            y = line(g, pick.displayName + ": " + price(pick), x, y, w, affords(pick) ? GOOD : BAD, end);
            line(g, Tidepool.tr("planner.does." + pick.id, c.getInt("MostWorks")), x, y, w, T.cardMuted(), end);
        }
        return List.of();
    }

    /** The Draft page's cards: the order things go up in and what they cost, and what they come to when they all stand. */
    private void order(GuiGraphics g, int x, int y, int w) {
        T.card(g, x, y + 51, w, 16);
        T.card(g, x, y + 69, w, 78);
        T.card(g, x, y + 149, w, 36);
        List<TownDraft.Run> runs = draft.runs();
        if (runs.isEmpty()) line(g, Tidepool.tr("planner.help_draft"), x + 6, y + 75, w - 12, T.cardMuted(), y + 145);
        for (int i = 0; i < RUNS && scroll + i < runs.size(); i++) {
            TownDraft.Run r = runs.get(scroll + i);
            int ry = y + 72 + i * RUN, right = x + w - 32;
            String n = String.valueOf(r.from() + 1), cost = Tidepool.number(r.kind().materials * r.size());
            g.drawString(font, n, x + 20 - font.width(n), ry + 1, T.head(), false);
            tile(g, x + 23, ry, 10, r.kind(), false);
            g.drawString(font, Tidepool.fit(font, r.kind().displayName + (r.size() > 1 ? " x" + r.size() : ""), right - font.width(cost) - x - 40), x + 36, ry + 1, T.cardText(), false);
            g.drawString(font, cost, right - font.width(cost), ry + 1, T.cardMuted(), false);
        }
        int ty = y + 152;
        String all = Tidepool.tr("planner.materials", Tidepool.number(draft.materials())) + (draft.money() > 0 ? ", " + Tidepool.money(draft.money()) : "");
        ty = line(g, Tidepool.tr("planner.all", all), x + 6, ty, w - 12, T.cardText(), ty + 10);
        String waits = place().getString("Waits");
        if (!waits.isEmpty()) {
            line(g, waits, x + 6, ty, w - 12, BAD, y + 184);
            return;
        }
        if (draft.entries().isEmpty()) return;
        List<TownBuilding.Placed> now = built.stream().map(b -> standing(b.at())).toList(), then = new ArrayList<>(now);
        for (TownDraft.Entry e : draft.entries()) then.add(e.built());
        double mood = 0, money = 0;
        for (TownEffects.Link l : TownEffects.links(then, shown(), wards)) { mood += l.cheer(); money += l.credits() + l.trade(); }
        for (TownEffects.Link l : TownEffects.links(now, shown(), wards)) { mood -= l.cheer(); money -= l.credits() + l.trade(); }
        int people = (int) draft.entries().stream().filter(e -> e.kind() == TownBuilding.HOUSE).count() * TownEffects.CITIZENS_PER_HOUSE;
        if (people > 0) ty = line(g, Tidepool.tr("planner.room", people), x + 6, ty, w - 12, T.cardText(), ty + 10);
        line(g, Tidepool.tr("planner.then", signed((int) Math.round(mood)), signed(CivTuning.money(money)), Tidepool.tr("money.name")), x + 6, ty, w - 12, mood < 0 ? BAD : T.cardText(), ty + 10);
    }

    /** The Wards page's cards: the purposes, and what comes of the ward that is looked at. */
    private void zones(GuiGraphics g, int x, int y, int w) {
        T.card(g, x, y + 51, w, 42);
        T.card(g, x, y + 95, w, 90);
        int end = y + 168, ty = y + 100;
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("planner.reserve", wards.reserve(), Tidepool.number(wards.reserve() * WardPlan.MONEY)), w - 38), x + 6, y + 172, T.cardMuted(), false);
        var on = ward == null ? java.util.Optional.<WardPlan.Ward>empty() : wards.at(ward);
        if (on.isEmpty()) {
            line(g, Tidepool.tr(brush == null ? "planner.help_wards" : "planner.what." + brush.id), x + 6, ty, w - 12, T.cardMuted(), end);
            return;
        }
        String name = Tidepool.tr("planner.for." + on.get().purpose().id);
        var purpose = on.get().purpose();
        List<TownBuilding.Placed> stands = built.stream().map(Built::at).toList();
        String gives = Tidepool.tr("planner.gives." + purpose.id);
        if (wards.complete(ward, stands)) {
            T.heading(g, font, Tidepool.tr("planner.name." + purpose.id, Tidepool.tr("people.house." + WardPlan.word(ward))), x + 6, ty, w - 12);
            boolean helps = wards.helping(purpose, stands).contains(ward);
            ty = line(g, Tidepool.tr("planner.complete"), x + 6, ty + 13, w - 12, GOOD, end);
            line(g, helps ? gives : Tidepool.tr("planner.two_help", WardPlan.COUNTED, name), x + 6, ty + 2, w - 12, helps ? T.cardText() : T.cardMuted(), end);
            return;
        }
        T.heading(g, font, Tidepool.tr("planner.ward_for", name), x + 6, ty, w - 12);
        ty = line(g, Tidepool.tr("planner.what." + on.get().purpose().id), x + 6, ty + 13, w - 12, T.cardMuted(), end);
        if (!on.get().fill()) {
            ty = line(g, Tidepool.tr("planner.you_fill_it"), x + 6, ty + 2, w - 12, T.cardText(), end);
            line(g, Tidepool.tr("planner.when_complete", gives), x + 6, ty + 2, w - 12, T.cardMuted(), end);
            return;
        }
        List<CityPlan.Plot> pencilled = draft.entries().stream().flatMap(e -> e.plots().stream()).toList();
        var next = wards.next(ward, built.stream().map(Built::at).toList(), pencilled, rings(), place().getInt("Citizens"));
        String say;
        int colour = T.cardText();
        if (ward.ward().get().stream().anyMatch(p -> p.ex() >= rings() || p.ez() >= rings())) say = Tidepool.tr("planner.later_plot");
        else if (next.isEmpty()) say = Tidepool.tr("planner.ward_done");
        else if (stuck.containsKey(ward)) {
            say = stuck.get(ward);
            colour = BAD;
        } else {
            TownBuilding kind = next.get().kind();
            boolean pays = data.getLong("Materials") - kind.materials >= wards.reserve() && (kind.money() == 0 || place().getInt("Fund") - kind.money() >= wards.reserve() * WardPlan.MONEY);
            say = Tidepool.tr(pays ? "planner.ward_next" : "planner.ward_saving", kind.displayName, price(kind));
            colour = pays ? GOOD : BAD;
        }
        ty = line(g, say, x + 6, ty + 2, w - 12, colour, end);
        line(g, Tidepool.tr("planner.when_complete", gives), x + 6, ty + 2, w - 12, T.cardMuted(), end);
    }

    private static String signed(int n) {
        return (n > 0 ? "+" : "") + Tidepool.number(n);
    }

    /** One building of the town's: what it is, what its neighbours make of it, and a note beside each button. */
    private void card(GuiGraphics g, Built b, int x, int y, int w) {
        TownBuilding kind = b.at().kind();
        String name = b.at().level() > 1 ? Tidepool.tr("planner.level", kind.displayName, b.at().level()) : kind.displayName;
        T.heading(g, font, name, x, y, w - 42);
        int bottom = frame().y() + 125;
        y += 13;
        boolean refit = b.tag().getBoolean("Refit"), stands = b.days() == 0;
        if (!stands || refit) y = line(g, Tidepool.tr(refit ? "planner.changing" : "planner.builders"), x, y, w, T.cardText(), bottom);
        y = line(g, kind.effect, x, y, w, T.cardMuted(), bottom);
        List<String> links = new ArrayList<>();
        if (stands) links(links, built.stream().filter(o -> o != b).map(Built::at).toList(), b.at().plots(), kind, b.at().level());
        for (String l : links) y = line(g, l, x, y, w, l.startsWith("+") ? GOOD : l.startsWith("-") ? BAD : T.cardMuted(), bottom);

        int nx = x + 63, nw = w - 63, ny = frame().y() + 129;
        CompoundTag t = b.tag();
        note(g, t.contains("RaiseNo") ? t.getString("RaiseNo") : t.contains("Raise") ? t.getString("Raise") + ": " + t.getString("Gives") : Tidepool.tr("planner.raise_none"), nx, ny, nw);
        boolean spire = kind == TownBuilding.SPIRE;
        note(g, Tidepool.tr(spire ? "planner.stays" : "planner.move_note"), nx, ny + 18, nw);
        note(g, spire ? "" : Tidepool.tr("planner.turn_note"), nx, ny + 36, nw);
        int[] back = t.getIntArray("Back");
        if (back.length == 2 && !(spire && stands))
            note(g, Tidepool.tr("planner.back_note", Tidepool.tr("planner.materials", back[0]) + (back[1] > 0 ? ", " + Tidepool.money(back[1]) : "")), nx, ny + 54, nw);
    }

    /** A note beside a button: one line, or two smaller-spaced ones where it is long. */
    private void note(GuiGraphics g, String s, int x, int y, int w) {
        var lines = font.split(Component.literal(s), w);
        int top = lines.size() > 1 ? y - 5 : y;
        for (int i = 0; i < lines.size() && i < 2; i++) g.drawString(font, lines.get(i), x, top + i * 9, T.cardMuted(), false);
    }

    /** What the list says about a kind: what it does, its price, and why it can't be had. */
    private List<String> about(TownBuilding kind) {
        List<String> out = new ArrayList<>();
        out.add(kind.displayName);
        String does = town() ? kind.effect : Tidepool.tr("planner.does." + kind.id, place().getInt("MostWorks"));
        for (var l : font.getSplitter().splitLines(does, 170, net.minecraft.network.chat.Style.EMPTY)) out.add(l.getString());
        out.add(affords(kind) ? price(kind) : "- " + Tidepool.tr("planner.short", price(kind)));
        if (why(kind) != null) out.add("- " + why(kind));
        return out;
    }

    private int line(GuiGraphics g, String s, int x, int y, int w, int colour, int bottom) {
        for (var l : font.split(Component.literal(s), w)) {
            if (y + 9 > bottom) return y;
            g.drawString(font, l, x, y, colour, false);
            y += 10;
        }
        return y;
    }

    private static int colour(TownBuilding kind) {
        return switch (kind) {
            case HOUSE -> 0xDDA860;
            case WORKS -> 0xE07C50;
            case PLAYHOUSE -> 0xE58FB8;
            case BARRACKS, WATCHTOWER -> 0x8C9CB4;
            case MARKET -> 0x86CC82;
            case TEMPLE, SPIRE -> 0xB79CEB;
            case GRANARY -> 0xE6D36A;
            case WORKSHOP, SHAPER -> 0xC08C5C;
            case GARDEN -> 0xA6CF7A;
            case STATUE, BONE_ARCH -> 0xC9C6B8;
            default -> 0x86C8DC;
        };
    }
}
