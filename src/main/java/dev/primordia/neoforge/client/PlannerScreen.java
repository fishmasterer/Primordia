package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.primordia.core.civ.BuildingLevels;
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
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.work.Blueprints;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The planner: the player's own town seen from above ({@link PlannerView}), with nothing on it but its name and one strip of buildings to pick
 * from. Pick one and each plot it could stand on turns green or red by what its neighbours would make of it; click a plot to have it built.
 * Click a building to raise, move, turn or take it down. The strip's last two pictures pencil a draft instead, and say what wards are for.
 * A city the town holds is far away, so it is drawn as a map with north at the top, and so is the town where the player can't see all of it.
 * The server checks everything and sends the screen again.
 */
public class PlannerScreen extends Screen implements Slides, Busy {
    private static final Theme T = Theme.CIV;
    private static final int GAP = 4;
    /** The strip's pictures at their largest, its room round them, and the gap before the last two. */
    private static final int PICK = 20, EDGE = 5, APART = 8;
    /** The most a box of text is wide, and a building's own menu. */
    private static final int WIDE = 170, MENU = 92;
    private static final int GOOD = 0xFF3E8E4E, BAD = 0xFFB03A3A, INK = 0xFF2E1C10, GOLD = 0xFFF2C14E;
    /** How long what came of the last click stays, in milliseconds. */
    private static final long SAY = 7000;

    private CompoundTag data;
    private int at;
    /** What the next click builds; null clears a ward or just looks. */
    private TownBuilding pick;
    /** The plot of the building (or on the draft, the pencilled one) that is being looked at, whether the next click moves it, and whether taking it down was asked once. */
    private CityPlan.Plot chosen;
    private boolean moving, sure;
    private long said;
    private final long opened = Util.getMillis();
    /** Whether a draft is being pencilled, and what is in it. */
    private boolean drafting;
    private TownDraft draft = TownDraft.NONE;
    /** Whether wards are being painted, what they are for, the purpose the next click paints and whether the citizens fill it, and the ward looked at. */
    private boolean warding, fill = true;
    private WardPlan wards = WardPlan.NONE;
    private WardPlan.Purpose brush;
    /** What keeps the citizens from filling a ward, as the server says. */
    private final Map<CityPlan.Plot, String> stuck = new HashMap<>();
    private CityPlan.Plot ward;
    /** Whether the town itself is seen, and not a map of it. */
    private boolean world;
    /** The open menu's buttons, and the button held down on the town with how far the pointer went since. */
    private final List<AbstractWidget> menu = new ArrayList<>();
    private int held = -1;
    private double went;
    private long drawn;
    /** Where the pointer is taken to be in a picture, for {@link DevShots}; null for where it is. */
    int[] pointer;

    private PlanMap map;
    private List<Built> built = List.of();
    /** What the picked or moving building would be worth on each plot it can take, above 0 for good. */
    private final Map<CityPlan.Plot, Double> worth = new HashMap<>();
    /** The see-through building over a plot, and what it was made for. */
    private List<GhostBlocks.Ghost> ghost = List.of();
    private String ghostOf = "";
    private String inTheWay; // the block that keeps the building of the ghost off its plot, or null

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
        ghostOf = "";
        PlannerView.changed();
        look();
        if (chosen != null && on(chosen) == null && draft.on(chosen).isEmpty()) chosen = null;
        weigh();
    }

    /** Turns to a place and picks a building, for {@link DevShots}. */
    void show(int place, TownBuilding kind) {
        at = Math.min(place, places().size() - 1);
        chosen = null;
        mode(false, false);
        pick = kind;
        weigh();
        rebuildWidgets();
    }

    /** Pencils a draft, for {@link DevShots}. */
    void showDraft(TownBuilding kind) {
        show(0, null);
        mode(true, false);
        pick = kind;
        weigh();
        rebuildWidgets();
    }

    /** Paints wards, for {@link DevShots}. */
    void showWards(WardPlan.Purpose purpose, CityPlan.Plot at) {
        show(0, null);
        mode(false, true);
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

    /** Points at the first building of a kind, or with null at a free plot, for {@link DevShots}. */
    void point(TownBuilding kind) {
        for (CityPlan.Plot p : CityPlan.plots(rings())) {
            Built b = on(p);
            if (kind == null ? b != null || p.ring() < 2 : b == null || b.at().kind() != kind) continue;
            int[] s = spot(b == null ? List.of(p) : b.at().plots());
            if (s != null) pointer = new int[]{s[0], s[1] + 2};
            return;
        }
    }

    /** Points so far from the middle of the drawn map, for {@link DevShots}. */
    void pointOnMap(int dx, int dy) {
        pointer = new int[]{midX() + dx, midY() + dy};
    }

    /** Clicks where the pointer is, or with a way to go drags from there, for {@link DevShots}. */
    void press(int button, int dx, int dy) {
        mouseClicked(pointer[0], pointer[1], button);
        if (dx != 0 || dy != 0) mouseDragged(pointer[0] + dx, pointer[1] + dy, button, dx, dy);
        mouseReleased(pointer[0] + dx, pointer[1] + dy, button);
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
        return town() ? java.util.Arrays.stream(TownBuilding.values()).filter(k -> !k.colonyOnly()).toList() : village() ? List.of() : CityPlans.BUILDS;
    }

    private BlockPos pos() {
        return BlockPos.of(data.getLong("Pos"));
    }

    private void send(String act, String arg) {
        PacketDistributor.sendToServer(new Planner.Act(pos(), place().getString("Id"), act, arg));
    }

    // ---- the layout ---------------------------------------------------------------------------------------------------

    /** The drawn map's side, its middle, and the left end of what stands over the strip. */
    private int size() { return Math.max(120, Math.min(260, height - 70)); }

    private int midX() { return Math.max(width / 2, Math.min(width - size() / 2 - 6, plate().right() + 8 + size() / 2)); }

    private int midY() { return 7 + size() / 2; }

    private int cells() { return (warding ? WardPlan.Purpose.values().length : kinds().size()) + (town() ? 2 : 0); }

    private int cell() { return Math.max(12, Math.min(PICK, (width - 16 - 2 * EDGE - APART) / Math.max(1, cells()))); }

    private Tidepool.Rect strip() {
        int w = cells() * cell() + (town() ? APART : 0) + 2 * EDGE, h = cell() + 2 * EDGE;
        return new Tidepool.Rect((width - w) / 2, height - h - 3, w, h);
    }

    private Tidepool.Rect plate() {
        int w = Math.max(font.width(Tidepool.title(place().getString("Name"))), font.width(stock())) + 16;
        return new Tidepool.Rect(5, 5, Math.min(164, w) + (places().size() > 1 ? 34 : 0), 30);
    }

    private String stock() {
        return Tidepool.tr("planner.stock", Tidepool.number((int) data.getLong("Materials")), Tidepool.number((int) data.getLong("Money")));
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        world = town() && data.contains("Pos") && (PlannerView.over(pos(), shown()) || PlannerView.over(pos(), rings()));
        if (!world) PlannerView.end();
        look();
        menu.clear();
        Tidepool.Rect plate = plate();
        if (places().size() > 1) {
            addRenderableWidget(TidepoolButton.of(Component.literal("<"), b -> turn(-1), plate.right() - 35, plate.y() + 7, 14, 15).theme(T));
            addRenderableWidget(TidepoolButton.of(Component.literal(">"), b -> turn(1), plate.right() - 20, plate.y() + 7, 14, 15).theme(T));
        }
        if (TownTabs.on()) addRenderableWidget(TownTabs.back(plate.x(), plate.y() + plate.h() + 3 - TownTabs.ROW_Y));
        strip(strip());
        above(strip().y() - 17);
        if (!moving) open();
    }

    /** The pictures: the buildings, or what a ward can be for, and then the plan's two other uses. */
    private void strip(Tidepool.Rect r) {
        int x = r.x() + EDGE, y = r.y() + EDGE, c = cell();
        if (warding) for (WardPlan.Purpose p : WardPlan.Purpose.values()) {
            addRenderableWidget(new Cell(x, y, c, Tidepool.tr("planner.for." + p.id), colour(p), sign(p).id, () -> brush == p, () -> brush = brush == p ? null : p,
                    () -> List.of(Tidepool.tr("planner.for." + p.id), Tidepool.tr("planner.what." + p.id), Tidepool.tr("planner.when_complete", Tidepool.tr("planner.gives." + p.id))))).active = may();
            x += c;
        } else for (TownBuilding k : kinds()) {
            addRenderableWidget(new Cell(x, y, c, k.displayName, colour(k), k.id, () -> pick == k, () -> {
                TownBuilding was = pick;
                choose(null);
                pick = was == k ? null : k;
                weigh();
            }, () -> about(k))).active = may();
            x += c;
        }
        if (!town()) return;
        x += APART;
        addRenderableWidget(new Cell(x, y, c, Tidepool.tr("planner.draft"), 0xF6EBCB, "draft", () -> drafting, () -> mode(!drafting, false), () -> List.of(Tidepool.tr("planner.draft"), Tidepool.tr("planner.help_draft"))));
        addRenderableWidget(new Cell(x + c, y, c, Tidepool.tr("planner.wards"), 0xF6EBCB, "wards", () -> warding, () -> mode(false, !warding), () -> List.of(Tidepool.tr("planner.wards"), Tidepool.tr("planner.help_wards"))));
    }

    /** The few words that go with a draft, with wards or with a city: one row over the strip. */
    private void above(int y) {
        List<AbstractWidget> row = new ArrayList<>();
        if (drafting && !draft.entries().isEmpty()) {
            row.add(small(draft.building() ? "planner.pause" : "planner.start", 84, () -> send("draft", draft.building() ? "pause" : "start")));
            if (!draft.building()) ((TidepoolButton) row.get(0)).primary();
            row.add(small(sure && chosen == null ? "planner.sure" : "planner.rub_all", 64, () -> {
                if (sure && chosen == null) send("draft", "clear");
                else {
                    choose(null);
                    sure = true;
                    rebuildWidgets();
                }
            }));
        } else if (warding) {
            WardPlan.Ward on = ward == null ? null : wards.at(ward).orElse(null);
            boolean theirs = on != null ? on.fill() : brush == null ? wards.own() : fill;
            row.add(small("planner.i_choose", 64, () -> fills(false)));
            row.add(small("planner.they_fill", 84, () -> fills(true)));
            ((TidepoolButton) row.get(theirs ? 1 : 0)).primary();
            row.add(small("planner.reserve_less", 78, () -> send("ward", "reserve " + (wards.reserve() - WardPlan.STEP))));
            row.add(small("planner.reserve_more", 74, () -> send("ward", "reserve " + (wards.reserve() + WardPlan.STEP))));
        } else if (!town() && !place().getString("Focus").isEmpty()) {
            row.add(TidepoolButton.of(Tidepool.tr("planner.focus", place().getString("Focus")), b -> send("focus", ""), 0, 0, 96).theme(T));
            row.add(small(place().getBoolean("Builds") ? "planner.governor_on" : "planner.governor_off", 96, () -> send("governor", "")));
        }
        int w = -GAP;
        for (AbstractWidget b : row) w += b.getWidth() + GAP;
        int x = (width - w) / 2;
        for (AbstractWidget b : row) {
            b.setPosition(x, y + 14 - b.getHeight());
            b.active = may();
            addRenderableWidget(b);
            x += b.getWidth() + GAP;
        }
        if (warding) {
            row.get(2).active &= wards.reserve() > 0;
            row.get(3).active &= wards.reserve() < WardPlan.MOST;
        }
    }

    /** The menu of the building that was clicked, or of a pencilled one. */
    private void open() {
        Built b = chosen == null ? null : on(chosen);
        if (b == null && chosen != null && drafting && draft.on(chosen).isPresent()) {
            String arg = plot(draft.on(chosen).get().plot());
            int n = draft.entries().indexOf(draft.on(chosen).get());
            var up = small("planner.sooner", MENU - 10, () -> send("draft", "up " + arg));
            var down = small("planner.later", MENU - 10, () -> send("draft", "down " + arg));
            var rub = small("planner.rub_out", MENU - 10, () -> send("draft", "rub " + arg));
            up.active = may() && draft.runs().get(0).from() + draft.runs().get(0).size() <= n;
            down.active = may() && draft.runs().get(draft.runs().size() - 1).from() > n;
            rub.active = may();
            menu.addAll(List.of(up, down, rub));
        } else if (b != null && town() && !drafting && !warding) {
            boolean spire = b.at().kind() == TownBuilding.SPIRE, stands = b.days() == 0 && !b.tag().getBoolean("Refit");
            String arg = plot(b.at().plot());
            var raise = small("planner.raise", MENU - 10, () -> send("change", "raise " + arg));
            var move = small("planner.move", MENU - 10, () -> {
                moving = true;
                sure = false;
                weigh();
                rebuildWidgets();
            });
            var turn = small("planner.turn", MENU - 10, () -> send("change", "turn " + arg));
            var down = small(sure ? "planner.sure" : b.days() == 0 ? "planner.down" : "planner.cancel", MENU - 10, () -> {
                if (sure) send("change", "down " + arg);
                else {
                    sure = true;
                    rebuildWidgets();
                }
            });
            raise.active = may() && stands && b.tag().contains("Raise") && !b.tag().contains("RaiseNo");
            move.active = turn.active = may() && stands && !spire;
            down.active = may() && !b.tag().getBoolean("Refit") && !(spire && b.days() == 0);
            menu.addAll(List.of(raise, move, turn, down));
        } else return;
        settle();
        for (AbstractWidget w : menu) addRenderableWidget(w);
    }

    /** What a word of the open menu means: what it costs or gives. */
    private List<String> note(int i) {
        Built b = chosen == null ? null : on(chosen);
        if (b == null) return List.of();
        CompoundTag t = b.tag();
        boolean spire = b.at().kind() == TownBuilding.SPIRE;
        int[] back = t.getIntArray("Back");
        String s = switch (i) {
            case 0 -> t.contains("RaiseNo") ? "- " + t.getString("RaiseNo") : t.contains("Raise") ? t.getString("Raise") + ": " + t.getString("Gives") : Tidepool.tr("planner.raise_none");
            case 1 -> Tidepool.tr(spire ? "planner.stays" : "planner.move_note");
            case 2 -> Tidepool.tr(spire ? "planner.stays" : "planner.turn_note");
            default -> back.length == 2 && !(spire && b.days() == 0)
                    ? Tidepool.tr("planner.back_note", Tidepool.tr("planner.materials", back[0]) + (back[1] > 0 ? ", " + Tidepool.money(back[1]) : "")) : "";
        };
        return s.isEmpty() ? List.of() : List.of(s);
    }

    private Tidepool.Rect card = new Tidepool.Rect(0, 0, 0, 0);

    /** Keeps the open menu beside its building, wherever the view goes. */
    private void settle() {
        if (menu.isEmpty()) return;
        Built b = on(chosen);
        int[] s = spot(b != null ? b.at().plots() : draft.on(chosen).map(TownDraft.Entry::plots).orElse(List.of(chosen)));
        int h = 21 + menu.size() * 16, x = s == null ? width / 2 : s[0] + 14, y = s == null ? height / 2 : s[1] - 8;
        if (x + MENU > width - 4) x -= MENU + 28;
        card = new Tidepool.Rect(Math.max(4, Math.min(width - MENU - 4, x)), Math.max(4, Math.min(strip().y() - h - 4, y)), MENU, h);
        for (int i = 0; i < menu.size(); i++) menu.get(i).setPosition(card.x() + 5, card.y() + 17 + i * 16);
    }

    /** Where some plots are on the screen: the top of what stands there, or the middle of them on the map. Null when out of sight. */
    private int[] spot(List<CityPlan.Plot> plots) {
        if (world) {
            double[] s = PlannerView.top(plots);
            return s == null ? null : new int[]{(int) (s[0] * width), (int) (s[1] * height)};
        }
        PlanMap.Box b = map.box(plots);
        return new int[]{midX() + b.cx(), midY() + b.cy()};
    }

    private static String plot(CityPlan.Plot p) {
        return p.quarter().name() + " " + p.ex() + " " + p.ez();
    }

    /** Pencils a draft, paints wards, or neither. */
    private void mode(boolean draft, boolean zones) {
        drafting = draft;
        warding = zones;
        pick = null;
        ward = null;
        brush = null;
        look();
        choose(null);
    }

    /** Who fills the ward that is looked at, and those painted from now on; with neither, who decides about wards nobody painted. */
    private void fills(boolean citizens) {
        fill = citizens;
        var on = ward == null ? java.util.Optional.<WardPlan.Ward>empty() : wards.at(ward);
        if (on.isPresent()) paint(on.get().purpose(), ward);
        else if (brush == null) send("ward", "own " + (citizens ? "on" : "off"));
        rebuildWidgets();
    }

    private void paint(WardPlan.Purpose purpose, CityPlan.Plot at) {
        send("ward", "paint " + purpose.id + " " + (fill ? "fill" : "mine") + " " + plot(at));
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

    private TidepoolButton small(String key, int w, Runnable does) {
        return TidepoolButton.of(Component.literal(Tidepool.tr(key)), b -> does.run(), 0, 0, w, 14).theme(T);
    }

    private void turn(int by) {
        at = Math.floorMod(at + by, places().size());
        data.remove("Say");
        mode(false, false);
    }

    private void choose(CityPlan.Plot plot) {
        chosen = plot;
        moving = sure = false;
        if (plot != null) pick = null;
        weigh();
        rebuildWidgets();
    }

    /** One picture of the strip: gold when it is the one in hand. */
    private final class Cell extends AbstractButton {
        private final int colour;
        private final String picture;
        private final Supplier<Boolean> on;
        private final Runnable does;
        private final Supplier<List<String>> tip;

        Cell(int x, int y, int size, String name, int colour, String picture, Supplier<Boolean> on, Runnable does, Supplier<List<String>> tip) {
            super(x, y, size, size, Component.literal(name));
            this.colour = colour;
            this.picture = picture;
            this.on = on;
            this.does = does;
            this.tip = tip;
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
            int x = getX() + 1, y = getY() + 1, s = width - 2;
            boolean lit = on.get(), over = isHoveredOrFocused() && active;
            g.fill(x, y, x + s, y + s, lit ? 0xFFC9A227 : over ? 0xFFFFFFFF : INK);
            g.fill(x + 1, y + 1, x + s - 1, y + s - 1, lit ? 0xFFF6D98A : shade(colour, 0.8f));
            g.fill(x + 2, y + 2, x + s - 2, y + s - 2, shade(colour, over ? 1.12f : active ? 1 : 0.75f));
            int p = s >= 18 ? 16 : 8;
            g.blitSprite(Tidepool.sprite("plan_" + picture), x + (s - p) / 2, y + (s - p) / 2, p, p);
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

    /** What the strip says about a kind: what it does, its price, and why it can't be had. */
    private List<String> about(TownBuilding kind) {
        List<String> out = new ArrayList<>();
        out.add(kind.displayName);
        out.add(town() ? kind.effect : Tidepool.tr("planner.does." + kind.id, place().getInt("MostWorks")));
        out.add(affords(kind) ? price(kind) : "- " + Tidepool.tr("planner.short", price(kind)));
        if (why(kind) != null) out.add("- " + why(kind));
        return out;
    }

    // ---- what stands ----------------------------------------------------------------------------------------------------

    /** {@code days} until it stands: 0 when it does, -1 when its builders decide. */
    private record Built(TownBuilding.Placed at, int ward, boolean placed, int days, CompoundTag tag) {}

    /** Reads the place that is shown. */
    private void look() {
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
        WardPlan painted = WardPlan.NONE.reserve(place().getInt("Reserve")).own(place().getBoolean("OwnWards"));
        stuck.clear();
        if (town()) for (Tag t : place().getList("Wards", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            if (b.contains("Waits")) stuck.put(new CityPlan.Plot(CityPlan.Quarter.valueOf(b.getString("Q")), b.getInt("X"), b.getInt("Z")), b.getString("Waits"));
            var purpose = WardPlan.Purpose.byId(b.getString("For"));
            if (purpose.isPresent()) painted = painted.with(new CityPlan.Plot(CityPlan.Quarter.valueOf(b.getString("Q")), b.getInt("X"), b.getInt("Z")), new WardPlan.Ward(purpose.get(), b.getBoolean("Fill")));
        }
        wards = painted;
        if (!town()) drafting = warding = false;
        map = new PlanMap(shown(), size());
    }

    /** The plot rings on the map: the town's own, and on the Draft page those of the size it grows to next. */
    private int shown() {
        int out = rings();
        if (!drafting) return out;
        for (dev.primordia.core.civ.CitySize s : dev.primordia.core.civ.CitySize.TOWNS) if (s.rings > rings()) {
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

    private static boolean in(Tidepool.Rect r, double x, double y) {
        return x >= r.x() && y >= r.y() && x < r.right() && y < r.y() + r.h();
    }

    /** The plot under the pointer, unless something of the planner's own is there. */
    private CityPlan.Plot under(double mx, double my) {
        if (in(strip(), mx, my) || in(plate(), mx, my) || !menu.isEmpty() && in(card, mx, my)) return null;
        for (var w : children()) if (w instanceof AbstractWidget b && b.isMouseOver(mx, my)) return null;
        if (world) return PlannerView.at(mx / width, my / height, shown());
        CityPlan.Plot p = map.at(mx - midX(), my - midY());
        return p != null && village() && p.ring() > 1 ? null : p;
    }

    @Override
    public void busy(Places to) {
        to.gui(strip());
        to.gui(plate());
        if (!menu.isEmpty()) to.gui(card);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (in(strip(), mx, my) || in(plate(), mx, my) || !menu.isEmpty() && in(card, mx, my)) return true;
        held = button;
        went = 0;
        return true;
    }

    @Override
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) {
        return !world || Slides.covered(this, x, y) || in(strip(), x, y) || in(plate(), x, y) || !menu.isEmpty() && in(card, x, y) ? dev.primordia.core.phone.Finger.Slide.NONE : dev.primordia.core.phone.Finger.Slide.DRAG;
    }


    /** Dragging moves the town, and with the other button turns it. */
    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (held != button || !world) return super.mouseDragged(mx, my, button, dx, dy);
        went += Math.abs(dx) + Math.abs(dy);
        if (went < 4) return true;
        if (button == 0) PlannerView.drag(dx / width, dy / height);
        else PlannerView.turn(dx * 0.5);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        boolean clicked = held == button && went < 4;
        held = -1;
        if (clicked) click(under(mx, my), button);
        return clicked || super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        PlannerView.zoom(dy);
        return true;
    }

    /** The way out of a menu, a move or a picked building comes before the way out of the planner. */
    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key != InputConstants.KEY_ESCAPE || chosen == null && pick == null && brush == null) return super.keyPressed(key, scan, mods);
        drop();
        return true;
    }

    private void drop() {
        pick = null;
        brush = null;
        choose(null);
    }

    private void click(CityPlan.Plot p, int button) {
        if (p == null || button != 0 && !warding && town()) {
            if (chosen == null && pick == null) return;
            drop();
        } else if (warding) {
            var key = WardPlan.key(p);
            if (key.isEmpty()) return;
            ward = key.get();
            if (button != 0 && may() && wards.at(p).isPresent()) send("ward", "clear " + plot(ward));
            else if (button == 0 && brush != null && may()) paint(brush, ward);
            rebuildWidgets();
        } else if (drafting) {
            if (!may()) return;
            if (draft.on(p).isPresent()) choose(p);
            else if (pick != null && on(p) == null) send("draft", "add " + pick.id + " " + plot(p));
            else choose(null);
        } else if (town()) {
            Built here = on(p);
            if (moving) {
                if (takes(putting(), p).isEmpty()) return;
                CityPlan.Plot from = chosen;
                send("change", "move " + plot(from) + " " + plot(p));
                chosen = null;
            } else if (here != null) choose(here.at().plot());
            else if (pick != null && may()) send("place", pick.id + " " + plot(p));
            else if (chosen != null) choose(null);
            else return;
        } else {
            int ward = ward(p);
            if (ward < 0 || village() || !may()) return;
            if (button == 1) send("clear", String.valueOf(ward));
            else if (pick != null) send("place", pick.id + " " + ward);
            else return;
        }
        Tidepool.click();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void resize(Minecraft mc, int w, int h) {
        PlannerView.end(); // it has to fit the new window
        super.resize(mc, w, h);
    }

    @Override
    public void removed() {
        PlannerView.end();
        super.removed();
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (!world) Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        if (pointer != null) {
            mx = pointer[0];
            my = pointer[1];
        }
        renderBackground(g, mx, my, partialTick);
        walk();
        settle();
        CityPlan.Plot over = held >= 0 && went >= 4 ? null : under(mx, my);
        if (world) {
            lay(over);
            over(g, over);
        } else drawMap(g, over);
        Tidepool.Rect strip = strip(), plate = plate();
        if (cells() > 0) T.panel(g, strip);
        T.panel(g, plate);
        int words = plate.w() - 14 - (places().size() > 1 ? 34 : 0);
        g.drawString(font, Tidepool.title(Tidepool.fitTitle(font, place().getString("Name"), words)), plate.x() + 8, plate.y() + 7, T.head(), false);
        g.drawString(font, Tidepool.fit(font, stock(), words), plate.x() + 8, plate.y() + 17, T.muted(), false);
        if (!menu.isEmpty()) {
            T.panel(g, card);
            Built b = on(chosen);
            String name = b == null ? draft.on(chosen).map(e -> e.kind().displayName).orElse("") : b.at().level() > 1 ? Tidepool.tr("planner.level", b.at().kind().displayName, b.at().level()) : b.at().kind().displayName;
            g.drawString(font, Tidepool.fit(font, name, card.w() - 12), card.x() + 7, card.y() + 7, T.head(), false);
        }
        for (var r : renderables) r.render(g, mx, my, partialTick);
        List<String> tip = List.of();
        for (var r : renderables) if (r instanceof Cell c && c.isMouseOver(mx, my)) tip = c.tip.get();
        for (int i = 0; i < menu.size(); i++) if (menu.get(i).getX() <= mx && mx < menu.get(i).getX() + menu.get(i).getWidth() && menu.get(i).getY() <= my && my < menu.get(i).getY() + 14) tip = note(i);
        if (!town() && in(plate, mx, my)) tip = city();
        if (over != null && menu.isEmpty()) tip = plotTip(over); // an open menu has the pointer beside it
        if (!tip.isEmpty()) tip(g, tip, mx, my);
        say(g);
    }

    /** The keys that walk move the view. */
    private void walk() {
        long now = Util.getMillis();
        double k = Math.min(100, now - drawn) / 1000.0 * 0.7;
        drawn = now;
        if (!world) return;
        var o = minecraft.options;
        double x = (down(o.keyLeft) ? k : 0) - (down(o.keyRight) ? k : 0), y = (down(o.keyUp) ? k : 0) - (down(o.keyDown) ? k : 0);
        if (x != 0 || y != 0) PlannerView.drag(x, y);
    }

    private boolean down(KeyMapping key) {
        return key.getKey().getType() == InputConstants.Type.KEYSYM && key.getKey().getValue() > 0 && InputConstants.isKeyDown(minecraft.getWindow().getWindow(), key.getKey().getValue());
    }

    /** What came of the last click, or what keeps the draft waiting, under the town's name for a while. */
    private void say(GuiGraphics g) {
        List<String> out = new ArrayList<>();
        Component say = data.contains("Say") && Util.getMillis() - said < SAY && minecraft.getConnection() != null ? Component.Serializer.fromJson(data.getString("Say"), minecraft.getConnection().registryAccess()) : null;
        if (say != null) out.add(say.getString());
        else if (village() && !town()) out.add(Tidepool.tr("planner.village"));
        else if (drafting && !draft.entries().isEmpty()) out.addAll(comes());
        else if (warding) {
            out.add(Tidepool.tr("planner.reserve", wards.reserve(), Tidepool.number(wards.reserve() * WardPlan.MONEY)));
            if (brush == null && place().getBoolean("Grown")) out.add(Tidepool.tr(wards.own() ? "planner.own_on" : "planner.own_off"));
        }
        else if (moving) out.add(Tidepool.tr("planner.moving"));
        else if (!town() && pick == null) out.add(Tidepool.tr("planner.help_city"));
        else if (world && Util.getMillis() - opened < SAY) out.add(Tidepool.tr("planner.help_view"));
        if (out.isEmpty()) return;
        List<Line> lines = wrap(out, 0xFFF1EBDD, 106);
        glass(g, lines, 5, plate().y() + plate().h() + (TownTabs.on() ? 23 : 4));
    }

    /** What the whole draft costs and comes to, and what it waits for. */
    private List<String> comes() {
        List<String> out = new ArrayList<>();
        out.add(Tidepool.tr("planner.all", Tidepool.tr("planner.materials", Tidepool.number(draft.materials())) + (draft.money() > 0 ? ", " + Tidepool.money(draft.money()) : "")));
        String waits = place().getString("Waits");
        if (!waits.isEmpty()) {
            out.add("- " + waits);
            return out;
        }
        List<TownBuilding.Placed> now = built.stream().map(b -> standing(b.at())).toList(), then = new ArrayList<>(now);
        for (TownDraft.Entry e : draft.entries()) then.add(e.built());
        double mood = 0, money = 0;
        for (TownEffects.Link l : TownEffects.links(then, shown(), wards)) { mood += l.cheer(); money += l.credits() + l.trade(); }
        for (TownEffects.Link l : TownEffects.links(now, shown(), wards)) { mood -= l.cheer(); money -= l.credits() + l.trade(); }
        int people = (int) draft.entries().stream().filter(e -> e.kind() == TownBuilding.HOUSE).count() * TownEffects.CITIZENS_PER_HOUSE;
        if (people > 0) out.add(Tidepool.tr("planner.room", people));
        out.add(Tidepool.tr("planner.then", signed((int) Math.round(mood)), signed(CivTuning.money(money)), Tidepool.tr("money.name")));
        return out;
    }

    /** What a held city is and what its plan does for it. */
    private List<String> city() {
        CompoundTag c = place();
        List<String> out = new ArrayList<>(List.of(c.getString("Name"), Tidepool.tr("planner.city", c.getString("Size"), c.getInt("Level"), c.getInt("Citizens"), c.getInt("Loyalty")),
                Tidepool.tr("planner.makes", Tidepool.number(c.getInt("Makes")), Tidepool.tr("money.name"))));
        int mood = c.getInt("Mood");
        if (mood != 0) out.add((mood > 0 ? "+ " : "- ") + Tidepool.tr("planner.mood", signed(mood)));
        return out;
    }

    // ---- on the town itself -------------------------------------------------------------------------------------------------

    /** Lays the colours over the plots of the town: what a building would be worth there, the draft, the wards, and what the pointer is on. */
    private void lay(CityPlan.Plot over) {
        List<PlannerView.Mark> marks = new ArrayList<>();
        TownBuilding kind = putting();
        if (warding) wards.wards().forEach((at, w) -> {
            if (at.ward().get().stream().allMatch(p -> p.ex() < shown() && p.ez() < shown())) marks.add(new PlannerView.Mark(at.ward().get(), 0x78000000 | colour(w.purpose()), colour(w.purpose()) | 0xFF000000, true));
        });
        if (warding && over != null && over.ward().isPresent()) marks.add(new PlannerView.Mark(over.ward().get(), 0, 0xFFFFFFFF, true));
        if (kind != null) {
            java.util.Set<CityPlan.Plot> done = new java.util.HashSet<>();
            worth.forEach((p, v) -> {
                if (!done.contains(p)) marks.add(new PlannerView.Mark(List.of(p), v > 0 ? 0xB04FCB5E : v < 0 ? 0xB0E0604A : 0x90F1E4B8, v > 0 ? GOOD : v < 0 ? BAD : 0xFFB9AC8C, false));
            });
        }
        if (drafting) for (TownDraft.Entry e : draft.entries())
            if (e.plots().stream().allMatch(p -> p.ex() < shown() && p.ez() < shown())) marks.add(new PlannerView.Mark(e.plots(), 0xA0DCE8FF, T.head(), false));
        Built here = over == null || warding ? null : on(over), open = chosen == null ? null : on(chosen);
        if (open != null) marks.add(new PlannerView.Mark(open.at().plots(), 0, GOLD, true));
        if (here != null && here != open && !moving) marks.add(new PlannerView.Mark(here.at().plots(), 0, 0xFFFFFFFF, true));
        List<CityPlan.Plot> takes = over == null || kind == null ? List.of() : takes(kind, over);
        List<GhostBlocks.Ghost> stands = takes.isEmpty() ? List.of() : ghost(kind, over);
        if (!takes.isEmpty()) marks.add(new PlannerView.Mark(takes, inTheWay == null ? 0 : 0xB0E0604A, inTheWay == null ? 0xFFFFFFFF : BAD, false));
        PlannerView.show(marks, stands);
    }

    /** The building as it would stand on this plot, from the town's own plans. */
    private List<GhostBlocks.Ghost> ghost(TownBuilding kind, CityPlan.Plot p) {
        String of = kind.id + " " + puttingLevel() + " " + plot(p);
        if (of.equals(ghostOf)) return ghost;
        ghostOf = of;
        Map<String, String> own = new HashMap<>();
        CompoundTag plans = place().getCompound("Own");
        for (String k : plans.getAllKeys()) own.put(k, plans.getString(k));
        var site = TownBuildings.site(pos(), p, kind, place().getString("Wood"), shown(), q -> !free(q), PlannerView.groundOf(p), 0, own);
        var plan = Blueprints.get(puttingLevel() > 1 ? BuildingLevels.id(site.blueprint(), puttingLevel(), p) : site.blueprint());
        ghost = plan.map(b -> HutStakePreview.ghosts(b, site.origin(), site.turns(), minecraft, false)).orElse(List.of());
        // As the server looks at it, but for trees: it alone knows which of them the builders may fell.
        inTheWay = plan.stream().flatMap(b -> TribeHuts.footprint(b, site.origin(), site.turns()).stream()).map(minecraft.level::getBlockState)
                .filter(b -> !TribeHuts.clearable(b) && !b.is(BlockTags.LOGS)).findFirst().map(b -> b.getBlock().getName().getString()).orElse(null);
        return ghost;
    }

    /** What goes over the town on the screen: lines to the neighbours that matter, and the draft's numbers. */
    private void over(GuiGraphics g, CityPlan.Plot over) {
        TownBuilding kind = putting();
        List<CityPlan.Plot> takes = over == null || kind == null ? List.of() : takes(kind, over);
        Built here = over == null || drafting || warding ? null : on(over), open = chosen == null || moving ? null : on(chosen);
        if (here == null) here = open;
        if (!takes.isEmpty()) {
            List<TownBuilding.Placed> others = others(takes);
            for (TownBuilding.Placed n : new TownEffects.Links(others, shown()).beside(takes)) line(g, others, takes, n, kind, puttingLevel());
        } else if (here != null && !moving) {
            Built b = here;
            List<TownBuilding.Placed> others = built.stream().filter(o -> o != b).map(Built::at).toList();
            for (TownBuilding.Placed n : new TownEffects.Links(built.stream().map(Built::at).toList(), rings()).beside(b.at().plots())) line(g, others, b.at().plots(), n, b.at().kind(), b.at().level());
        }
        if (drafting) for (int i = 0; i < draft.entries().size(); i++) {
            int[] s = spot(draft.entries().get(i).plots());
            if (s != null) halo(g, String.valueOf(i + 1), s[0], s[1] - 4);
        }
    }


    private void drawMap(GuiGraphics g, CityPlan.Plot over) {
        int cx = midX(), cy = midY(), h = map.half, sq = map.square();
        T.card(g, cx - size() / 2 - 3, cy - size() / 2 - 3, size() + 6, size() + 6);
        g.fill(cx - size() / 2, cy - size() / 2, cx + size() / 2, cy + size() / 2, 0xFF9FB56A); // the land round it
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

    // ---- the box beside the pointer -----------------------------------------------------------------------------------------

    /** What there is to say of the plot under the pointer. */
    private List<String> plotTip(CityPlan.Plot over) {
        if (warding && WardPlan.key(over).isPresent()) return wardTip(over);
        List<String> tip = new ArrayList<>();
        Built here = on(over);
        TownBuilding kind = putting();
        List<CityPlan.Plot> takes = kind == null ? List.of() : takes(kind, over);
        if (!takes.isEmpty()) {
            tip.add(Tidepool.tr("planner.here", kind.displayName));
            links(tip, others(takes), takes, kind, puttingLevel());
            if (town() && takes.size() > 1) tip.add(Tidepool.tr("planner.whole_ward"));
            if (drafting && (over.ex() >= rings() || over.ez() >= rings())) tip.add(Tidepool.tr("planner.later_plot"));
            if (world && inTheWay != null) tip.add("- " + Tidepool.tr("planner.in_the_way", inTheWay));
            else if (moving) tip.add(Tidepool.tr("planner.put_here"));
            else if (why(kind) != null) tip.add("- " + why(kind));
            else if (drafting) tip.add(Tidepool.tr("planner.pencil", price(kind)));
            else tip.add(affords(kind) ? Tidepool.tr("planner.order", price(kind)) : "- " + Tidepool.tr("planner.short", price(kind)));
        } else if (drafting && draft.on(over).isPresent()) {
            TownDraft.Entry e = draft.on(over).get();
            tip.add(Tidepool.tr("planner.pencilled", e.kind().displayName, draft.entries().indexOf(e) + 1));
            links(tip, others(e.plots()), e.plots(), e.kind(), 1);
            if (may()) tip.add(Tidepool.tr("planner.click_draft"));
        } else if (here != null) {
            tip.add(here.at().level() > 1 ? Tidepool.tr("planner.level", here.at().kind().displayName, here.at().level()) : here.at().kind().displayName);
            if (ruined(here.ward())) tip.add(Tidepool.tr("planner.ruined"));
            else if (here.tag().getBoolean("Refit")) tip.add(Tidepool.tr("planner.changing"));
            else if (here.days() > 0) tip.add(Tidepool.tr("planner.days", here.days()));
            else if (here.days() < 0) tip.add(Tidepool.tr("planner.builders"));
            else links(tip, built.stream().filter(b -> b != here).map(Built::at).toList(), here.at().plots(), here.at().kind(), here.at().level());
            if (drafting || warding || !may()) return tip;
            if (town()) tip.add(Tidepool.tr("planner.click_change"));
            else if (here.placed()) tip.add(Tidepool.tr(here.days() > 0 ? "planner.call_off" : "planner.clear"));
        } else if (!world) tip.add(Tidepool.tr("planner.empty")); // in the town itself anybody sees that
        if (!town() && kind != null && over.ward().isEmpty()) tip.add(Tidepool.tr("planner.square"));
        return tip;
    }

    /** What a ward is for, what comes of it, and what its citizens do next. */
    private List<String> wardTip(CityPlan.Plot over) {
        List<String> tip = new ArrayList<>();
        CityPlan.Plot key = WardPlan.key(over).orElseThrow();
        var is = wards.at(over);
        if (is.isEmpty()) {
            tip.add(Tidepool.tr("planner.ward_plain"));
            if (wards.own() && place().getBoolean("Grown") && dev.primordia.core.civ.TownGardens.homes(key) && key.ward().get().stream().allMatch(p -> on(p) == null))
                tip.add(Tidepool.tr("planner.own_homes", WardPlan.OWN_RESERVE * wards.reserve() + TownBuilding.HOUSE.materials));
            if (may() && brush != null) tip.add(Tidepool.tr("planner.paint", Tidepool.tr("planner.for." + brush.id)));
            return tip;
        }
        WardPlan.Purpose purpose = is.get().purpose();
        String name = Tidepool.tr("planner.for." + purpose.id), gives = Tidepool.tr("planner.gives." + purpose.id);
        List<TownBuilding.Placed> stands = built.stream().map(Built::at).toList();
        if (wards.complete(key, stands)) {
            tip.add(Tidepool.tr("planner.name." + purpose.id, Tidepool.tr("people.house." + WardPlan.word(key))));
            tip.add("+ " + (wards.helping(purpose, stands).contains(key) ? gives : Tidepool.tr("planner.two_help", WardPlan.COUNTED, name)));
        } else {
            tip.add(Tidepool.tr("planner.ward_for", name));
            tip.add(is.get().fill() ? next(key) : Tidepool.tr("planner.you_fill_it"));
            tip.add(Tidepool.tr("planner.when_complete", gives));
        }
        if (may() && brush != null && brush != purpose) tip.add(Tidepool.tr("planner.paint", Tidepool.tr("planner.for." + brush.id)));
        if (may()) tip.add(Tidepool.tr("planner.unpaint"));
        return tip;
    }

    /** What the citizens put up next in a ward they fill, or what keeps them from it. */
    private String next(CityPlan.Plot ward) {
        if (ward.ward().get().stream().anyMatch(p -> p.ex() >= rings() || p.ez() >= rings())) return Tidepool.tr("planner.later_plot");
        List<CityPlan.Plot> pencilled = draft.entries().stream().flatMap(e -> e.plots().stream()).toList();
        var next = wards.next(ward, built.stream().map(Built::at).toList(), pencilled, rings(), place().getInt("Citizens"));
        if (next.isEmpty()) return Tidepool.tr("planner.ward_done");
        if (stuck.containsKey(ward)) return "- " + stuck.get(ward);
        TownBuilding kind = next.get().kind();
        boolean pays = data.getLong("Materials") - kind.materials >= wards.reserve() && (kind.money() == 0 || place().getInt("Fund") - kind.money() >= wards.reserve() * WardPlan.MONEY);
        return (pays ? "+ " : "- ") + Tidepool.tr(pays ? "planner.ward_next" : "planner.ward_saving", kind.displayName, price(kind));
    }

    /** Puts a box beside the pointer, on the side where there is room, clear of the strip. */
    private void tip(GuiGraphics g, List<String> says, int mx, int my) {
        List<Line> lines = wrap(says, 0xFFE8D8B0, WIDE);
        int w = wide(lines), h = lines.size() * 10 + 8, x = mx + 12, y = my - 4, low = my >= strip().y() ? strip().y() - 2 : height - 2;
        if (x + w > width - 2) x = mx - 12 - w;
        if (my >= strip().y()) x = mx - w / 2;
        glass(g, lines, Math.max(2, Math.min(width - 2 - w, x)), Math.max(2, Math.min(low - h, y)));
    }

    /** A line of the see-through box and its colour. */
    private record Line(String text, int colour) {}

    /** Cuts what to say into lines no wider than {@code most}: green for what is good, red for what isn't, the first in gold. */
    private List<Line> wrap(List<String> says, int plain, int most) {
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < says.size(); i++) {
            String s = says.get(i);
            int colour = s.startsWith("+ ") ? 0xFF8FE39A : s.startsWith("- ") ? 0xFFFF9C86 : i == 0 && says.size() > 1 ? GOLD : plain;
            for (var l : font.getSplitter().splitLines(s, most, net.minecraft.network.chat.Style.EMPTY)) out.add(new Line(l.getString(), colour));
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

    private static String signed(int n) {
        return (n > 0 ? "+" : "") + Tidepool.number(n);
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
            case GARDEN, WORLD_GARDEN -> 0xA6CF7A;
            case STATUE, BONE_ARCH -> 0xC9C6B8;
            default -> 0x86C8DC;
        };
    }
}
