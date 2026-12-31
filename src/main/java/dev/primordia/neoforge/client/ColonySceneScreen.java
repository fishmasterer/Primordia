package dev.primordia.neoforge.client;

import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.mood.MoodValue;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.tribe.TribeUpgrades;
import dev.primordia.core.voyage.ColonyAdvice;
import dev.primordia.core.voyage.ColonyAdvice.Step;
import dev.primordia.core.voyage.ColonyMood;
import dev.primordia.core.voyage.FoodWeb;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * A colony, opened at its Outpost block (picture 3, docs/colonies.md): the colony as it stands, with a few words over what matters in it. The four boxes
 * are the round a colony goes in, and it opens on the one that needs the player most ({@link ColonyAdvice}). The gold button does what the two lines are
 * about. Its planet, cargo, colours and sanctuary are pages of {@link ColonyScreen}; its soldiers and vehicles are
 * line-ups of their own ({@link ColonyPlaceScreen}).
 */
public final class ColonySceneScreen extends ColonyViewScreen {
    private static final String MOOD = "mood", GOVERNOR = "governor", PLOT = "plot:";
    private static final int BOX_H = 24, GAP = 11;
    private static final String[] ICONS = {"spice", "diet_plant", "role_builder", "armour"};

    private String picked;

    ColonySceneScreen(CompoundTag data) {
        super(data, tr("title"));
        picked = id(ColonyAdvice.most(data.getInt("Stored"), spice() ? data.getInt("Room") : 0, data.getBoolean("Slipping"), data.getInt("Defence"), free(), stage()));
    }

    private static String id(Step s) { return s.name().toLowerCase(java.util.Locale.ROOT); }

    private boolean spice() { return data.contains("Spice"); }

    // ---- the numbers -------------------------------------------------------------------------------------------------

    private ListTag posts() { return data.getList("Posts", Tag.TAG_COMPOUND); }

    private int post(String planet) {
        for (int i = 0; i < posts().size(); i++) if (posts().getCompound(i).getString("Planet").equals(planet)) return i;
        return -1;
    }

    /** The post that the route sells to today: with two, the one that pays more. */
    private int sellingTo() {
        int a = post(data.getString("Sells")), b = post(data.getString("SellsToo"));
        return b >= 0 && (a < 0 || posts().getCompound(b).getInt("Pays") > posts().getCompound(a).getInt("Pays")) ? b : a;
    }

    /** Moves the route's first or second buyer on to the next post, past the other one's and round past "nowhere"; the first has no "nowhere" while there is a second. */
    private void nextPost(boolean second) {
        String mine = data.getString(second ? "SellsToo" : "Sells"), other = data.getString(second ? "Sells" : "SellsToo");
        int at = post(mine) + 1;
        if (!second && !other.isEmpty() && at >= posts().size()) at = 0;
        if (at < posts().size() && at == post(other)) at++;
        if (!second && !other.isEmpty() && at >= posts().size()) at = 0;
        send(second ? "sell_also" : "sell", at >= posts().size() ? "" : posts().getCompound(at).getString("Planet"));
    }

    /** What the best post pays today for a dawn's spice, brought by hand or by a route; a route that is set counts for itself. */
    private int worth(String how) {
        int most = 0, at = sellingTo();
        if (at >= 0 && how.equals("Pays")) most = posts().getCompound(at).getInt(how);
        else for (Tag t : posts()) most = Math.max(most, ((CompoundTag) t).getInt(how));
        return most * data.getInt("ADawn");
    }

    private int count(TownBuilding kind) { return (int) built().stream().filter(b -> b.done() && b.kind().equals(kind.id)).count(); }

    @Nullable
    private Built building() { return picked.startsWith(PLOT) ? built().stream().filter(b -> b.plot().equals(picked.substring(PLOT.length()))).findFirst().orElse(null) : null; }

    private CompoundTag governor() { return data.getCompound("Governor"); }

    private boolean choosesGovernor() { return governor().getBoolean("May") && governor().getBoolean("Heroes"); }

    private TribeUpgrades.State training() { return new TribeUpgrades.State(data.getInt("Training")); }

    /** The worst thing there is to say of the colony, or "". */
    private String worst() {
        if (data.getBoolean("Raid")) return tr("bad.raid");
        if (!data.getBoolean("Awake")) return Tidepool.tr(data.getBoolean("HomeStar") ? "voyage.colony.asleep_home" : "voyage.colony.asleep", stage().colonies);
        if (data.getBoolean("Flooded")) return tr("bad.flooded");
        if (data.getBoolean("Slipping")) return tr("bad.slipping");
        return data.getDouble("Mood") < MoodValue.RESTLESS_FROM.get() ? tr("bad.mood") : "";
    }

    // ---- what can be chosen ------------------------------------------------------------------------------------------

    @Override
    List<String> ids() { return java.util.Arrays.stream(Step.values()).map(ColonySceneScreen::id).toList(); }

    @Override
    String chosen() { return picked; }

    /** One click picks, and a second on the same does what the gold button does. */
    @Override
    void press(String id) {
        if (id.equals(picked)) {
            if (!id.startsWith(PLOT) && does.active) does.onPress();
            return;
        }
        picked = id;
        rebuildWidgets();
    }

    @Override
    void step(int by) { press(ids().get(Math.floorMod(Math.max(0, ids().indexOf(picked)) + by, ids().size()))); }

    @Override
    List<BlockPos> seen() { return built().stream().map(Built::at).toList(); }

    // ---- the buttons -------------------------------------------------------------------------------------------------

    /** The gold button. */
    private FinePress does;

    @Override
    double wordsY() { return boxY() - 15; }

    private double boxY() { return h - 66; }

    @Override
    double factsY() { return h - 33; }

    @Override
    double shadeY() { return wordsY() - 26; }

    @Override
    void buttons() {
        List<FinePress> row = new ArrayList<>();
        if (data.contains("Soldiers")) row.add(FinePress.word(tr("soldiers"), () -> ColonySoldiersScreen.open(data)));
        if (data.contains("Vehicles")) row.add(FinePress.word(tr("vehicles"), () -> ColonyVehiclesScreen.open(data)));
        row.add(page("goods", ColonyScreen.CARGO));
        if (choosesGovernor() || !governor().getString("Name").isEmpty()) row.add(FinePress.word(tr("governor"), () -> press(GOVERNOR)).on(() -> picked.equals(GOVERNOR)));
        if (data.contains("Tint")) row.add(page("colours", ColonyScreen.COLOURS));
        if (data.contains("Sanctuary")) row.add(page("sanctuary", ColonyScreen.SANCTUARY));
        FinePress leave = addRenderableWidget(FinePress.word(tr("leave"), this::onClose).colour(WHITE)), home = addRenderableWidget(FinePress.word(Tidepool.tr("voyage.colony.home"), () -> {
            send("home", "");
            onClose();
        }));
        leave.at(w - EDGE - leave.wide(), wordsY());
        home.at(w - EDGE - leave.wide() - 13 - home.wide(), wordsY());
        words(row, w - EDGE - leave.wide() - home.wide() - 26);

        List<FinePress> beside = new ArrayList<>();
        Built b = building();
        if (b != null) {
            boolean works = b.done() && b.kind().equals(TownBuilding.WORKSHOP.id) && data.getInt("Swaps") > 0;
            if (depot(b)) beside.add(FinePress.word(tr(data.getCompound("Depot").getString("State").equals("OFF") ? "depot_on" : "depot_off"), () -> send("depot", "")).colour(WHITE));
            does = FinePress.gold(works ? tr("swap") : tr("choose"), () -> { if (works) send("swap", b.plot()); else send("plan", ""); });
            does.active = works || free() > 0;
            if (works) tip(does, Component.literal(tr("swap_tip", data.getInt("Swaps"))));
        } else switch (picked) {
            case "spice" -> {
                does = FinePress.gold(Tidepool.tr("voyage.colony.collect"), () -> send("collect", ""));
                does.active = data.getInt("Stored") > 0;
                if (spice() && !posts().isEmpty()) beside.add(tip(FinePress.word(tr("route"), () -> nextPost(false)).colour(WHITE), Component.literal(Tidepool.tr("voyage.colony.sell_tip"))));
                if (spice() && posts().size() > 1 && data.getBoolean("TwoPosts") && !data.getString("Sells").isEmpty())
                    beside.add(tip(FinePress.word(tr("route_second"), () -> nextPost(true)).colour(WHITE), Component.literal(tr("route_second_tip"))));
            }
            case "world" -> does = FinePress.gold(tr("see_world"), () -> go(ColonyScreen.PLANET));
            case "quiet" -> {
                int dna = training().nextColonistDna(), price = data.getInt("Turret");
                does = FinePress.gold(tr(data.getInt("Defence") < ColonyAdvice.QUIET_AT ? "tower" : "choose"), () -> send(data.getInt("Defence") < ColonyAdvice.QUIET_AT ? "raise" : "plan", TownBuilding.WATCHTOWER.id));
                does.active = free() > 0;
                if (dna >= 0) {
                    FinePress train = tip(FinePress.word(Tidepool.tr("voyage.colony.train", Tidepool.number(dna)), () -> send("train", "")).colour(WHITE), Component.literal(trains()));
                    train.active = ClientState.dna() >= dna;
                    beside.add(train);
                }
                if (price > 0) beside.add(FinePress.word(Tidepool.tr("voyage.colony.turret", Tidepool.number(price), Tidepool.tr("money.name")), () -> send("turret", "")).colour(WHITE));
            }
            case GOVERNOR -> {
                does = FinePress.gold(tr("pick_governor"), () -> HeroPickScreen.askGovernor(governor().getUUID("Place")));
                does.active = choosesGovernor();
            }
            default -> {
                does = FinePress.gold(tr("choose"), () -> send("plan", ""));
                does.active = free() > 0;
            }
        }
        // The gold button has the end of the second line, and words beside it where there is room, else the end of the first.
        addRenderableWidget(does).at(w - EDGE - does.wide(), factsY() + 7);
        room[0] = room[1] = w - EDGE - does.wide() - 12;
        double wide = beside.stream().mapToInt(x -> x.wide() + 9).sum();
        if (room[1] - wide > w * 0.45) end(1, beside);
        else {
            double x = w - EDGE;
            for (FinePress q : beside.reversed()) {
                x -= addRenderableWidget(q).wide();
                q.at(x, wordsY() - 14);
                x -= 9;
            }
        }
    }

    private FinePress page(String word, int tab) { return FinePress.word(tr(word), () -> go(tab)); }

    private void go(int tab) { minecraft.setScreen(new ColonyScreen(data, tab)); }

    /** What the next tier of the colonists' training does. */
    private String trains() {
        var next = training().trainColonists();
        return Tidepool.tr("voyage.colony.train_tip", next.colonistTier(), TribeUpgrades.COLONIST_TRAINING_DNA.length, Math.round(next.colonistBonus() * 100)) + " "
                + Tidepool.tr(next.colonistTier() >= TribeUpgrades.COLONISTS_HOLD ? "voyage.colony.train_tip.hold" : "voyage.colony.train_tip.fight");
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        int dawn = data.getInt("ADawn"), route = worth("Pays"), flown = worth("Flies");
        top(f, data.getString("Planet"), tr("under", stage().title, built().size(), stage().buildings), spice() ? tr("dawn", dawn) : "",
                !spice() ? "" : flown == 0 ? tr("no_buyer") : tr("worth", Tidepool.number(route), Tidepool.number(flown)), flown == 0 ? SOFT : GOOD);
        String bad = worst();
        if (!bad.isEmpty()) line(f, bad, EDGE, titleY() + 28, half(), BAD);
        tags();
        for (Step s : Step.values()) box(f, s);
        lines(f);
    }

    private void tags() {
        List<Built> all = built();
        double mood = data.getDouble("Mood");
        Vec3 core = Vec3.atBottomCenterOf(place());
        for (Built b : all) if (CampView.here(b.at())) thing(TownLook.over(b.at()).add(0, -3, 0), 6, PLOT + b.plot());
        Built mine = building();
        if (mine != null) tag(TownLook.over(mine.at()), Tidepool.tr("voyage.colony.kind." + mine.kind()), GOLD, "", SOFT, true, "");
        int works = count(TownBuilding.WORKSHOP), fed = data.getInt("Fed"), houses = beside(TownBuilding.WORKSHOP, TownBuilding.HOUSE);
        if (works > 0) over(TownBuilding.WORKSHOP, works == 1 ? tr("work") : tr("works", works), fed == 0 ? tr("unfed") : tr("beside", houses), fed == 0 ? BAD : houses > 0 ? GOOD : SOFT, "build");
        int towers = data.getInt("Defence");
        String guard = towers >= ColonyAdvice.QUIET_AT ? tr("looks_after") : tr("no_guard");
        if (count(TownBuilding.WATCHTOWER) > 0) over(TownBuilding.WATCHTOWER, tr("defence", towers), guard, towers >= ColonyAdvice.QUIET_AT ? GOOD : SOFT, "quiet");
        // Its mood hangs over the Hall, or over the first House of a colony without one.
        Built hall = all.stream().filter(b -> b.done() && b.kind().equals(TownBuilding.TEMPLE.id)).findFirst().or(() -> all.stream().filter(b -> b.done() && b.kind().equals(TownBuilding.HOUSE.id)).findFirst()).orElse(null);
        double[] at = on(hall == null ? core.add(0, 3, 0) : TownLook.over(hall.at()));
        if (at != null && at[0] > 0 && at[0] < 1 && at[1] > 0 && at[1] < 1)
            tagAt(at[0] * w, at[1] * h, tr("mood"), WHITE, Tidepool.tr("town.mood.band." + TownMood.band(mood).id()), mood < MoodValue.RESTLESS_FROM.get() ? BAD : ColonyMood.unhappy(mood) ? GOLD : GOOD, picked.equals(MOOD), MOOD, TownMood.lit(mood));
        String who = governor().getString("Name");
        if (!who.isEmpty()) tag(core.add(0, 1.6, 0), tr("governs", who), GOLD, tr("governs_gives"), SOFT, picked.equals(GOVERNOR), GOVERNOR);
        int[] vent = data.getIntArray("Vent");
        if (vent.length == 3) {
            BlockPos v = new BlockPos(vent[0], place().getY(), vent[1]);
            if (CampView.here(v)) tag(TownLook.over(v), fed > 0 || vent[2] <= dev.primordia.core.voyage.Vents.REACH ? tr("vent") : tr("vent_far"), WHITE, fed > 0 ? tr("vent_feeds") : "", SOFT, false, "spice");
        }
    }

    /** A name over the first of a kind that stands. */
    private void over(TownBuilding kind, String line, String under, int colour, String id) {
        built().stream().filter(b -> b.done() && b.kind().equals(kind.id) && CampView.here(b.at())).findFirst().ifPresent(b -> tag(TownLook.over(b.at()), line, WHITE, under, colour, false, id));
    }

    /** How many of {@code other} stand beside one of {@code kind}, each counted once. */
    private int beside(TownBuilding kind, TownBuilding other) {
        List<Built> all = built().stream().filter(Built::done).toList();
        int n = 0;
        for (Built b : all) if (b.kind().equals(other.id) && all.stream().anyMatch(a -> a.kind().equals(kind.id) && next(a.at(), b.at()))) n++;
        return n;
    }

    /** Plots side by side, over a lane or a wider street. */
    private static boolean next(BlockPos a, BlockPos b) {
        int dx = Math.abs(a.getX() - b.getX()), dz = Math.abs(a.getZ() - b.getZ());
        return Math.min(dx, dz) == 0 && Math.max(dx, dz) <= 14;
    }

    private String said(Step s) {
        int filled = Math.min(FoodWeb.ROWS, data.getInt("Filled"));
        return switch (s) {
            case SPICE -> spice() ? tr("stored", data.getInt("Stored")) : tr("no_spice");
            case WORLD -> tr("rows", filled, FoodWeb.ROWS);
            case BUILD -> free() == 0 ? tr("full") : free() == 1 ? tr("one_free") : tr("free", free());
            case QUIET -> tr("defence", data.getInt("Defence"));
        };
    }

    private boolean good(Step s) {
        return switch (s) {
            case SPICE -> data.getInt("Stored") > 0;
            case WORLD -> data.getInt("Filled") >= FoodWeb.ROWS;
            case BUILD -> free() > 0;
            case QUIET -> data.getInt("Defence") >= ColonyAdvice.QUIET_AT;
        };
    }

    /** One step of the round, with an arrow on to the next. */
    private void box(Fine f, Step s) {
        int i = s.ordinal(), n = Step.values().length;
        double wide = (w - 2 * EDGE - (n - 1) * GAP) / n, x = EDGE + i * (wide + GAP), y = boxY();
        boolean on = picked.equals(id(s)), hot = spot(x, y, wide, BOX_H, id(s));
        int rim = on ? GOLD : hot ? 0xFFC8B18A : 0xFF6B563F;
        f.box(x, y, wide, BOX_H, rim);
        f.box(x + 0.5, y + 0.5, wide - 1, BOX_H - 1, hot ? 0xFF45342A : 0xFF33261D);
        f.icon(ICONS[i], x + 5, y + 7);
        double tx = x + 18, room = wide - 21;
        f.say(Component.literal(Tidepool.fit(font, tr("step." + id(s)), (int) room)), tx, y + 2.5, on ? GOLD : WHITE, 0);
        f.say(Component.literal(Tidepool.fit(font, said(s), (int) room)), tx, y + 12.5, good(s) ? GOOD : SOFT, 0);
        if (i < n - 1) f.tip(x + wide + GAP / 2.0, y + BOX_H / 2.0, 0, 3, GOLD);
    }

    /** Whether it is the colony's Depot, and stands. */
    private boolean depot(Built b) {
        return b.done() && b.kind().equals(TownBuilding.DEPOT.id) && data.contains("Depot");
    }

    /** The two lines about what is chosen. */
    private void lines(Fine f) {
        Built b = building();
        if (b != null) {
            if (depot(b)) {
                String state = data.getCompound("Depot").getString("State");
                facts(f, Tidepool.tr("voyage.colony.kind." + b.kind()), WHITE, tr("depot." + state.toLowerCase(java.util.Locale.ROOT), data.getCompound("Depot").getInt("Burns")), state.equals("OPEN") ? GOOD : BAD);
                return;
            }
            boolean works = b.kind().equals(TownBuilding.WORKSHOP.id) && data.getInt("Swaps") > 0;
            facts(f, Tidepool.tr("voyage.colony.kind." + b.kind()), WHITE, works ? tr("swap_line", data.getInt("Swaps")) : Tidepool.tr(b.done() ? "voyage.colony.does." + b.kind() : "voyage.colony.building"), SOFT);
            return;
        }
        switch (picked) {
            case "spice" -> spiceLines(f);
            case "world" -> facts(f, tr("world", data.getString("Planet"), stage().title), WHITE, ColonyScreen.advice(data), data.getBoolean("Slipping") ? BAD : SOFT);
            case "build" -> facts(f, free() == 0 ? tr("build_full", data.getString("Planet")) : free() == 1 ? tr("build_one", data.getString("Planet")) : tr("build_more", data.getString("Planet"), free()), WHITE,
                    free() == 0 ? tr("build_raise") : tr("build_for"), SOFT);
            case "quiet" -> {
                boolean quiet = data.getInt("Defence") >= ColonyAdvice.QUIET_AT;
                facts(f, data.getInt("Turret") == 0 ? Tidepool.tr("voyage.colony.turret_up") : tr(quiet ? "quiet" : "not_quiet"), quiet ? GOOD : WHITE, tr("quiet_how"), SOFT);
            }
            case GOVERNOR -> {
                String who = governor().getString("Name");
                facts(f, who.isEmpty() ? tr("nobody") : tr("governs", who), WHITE, who.isEmpty() ? Tidepool.tr("voyage.colony.governor_tip")
                        : Tidepool.tr("voyage.colony.governor_gives", governor().getInt("Loyalty"), governor().getInt("Income")), SOFT);
            }
            default -> moodLines(f);
        }
    }

    private void spiceLines(Fine f) {
        if (!spice()) {
            facts(f, Tidepool.tr("voyage.colony.no_spice"), WHITE, Tidepool.tr("voyage.colony.lots", data.getInt("Lots"), data.getInt("Waiting"), data.getInt("Store")), SOFT);
            return;
        }
        String first = tr("spice", data.getInt("Stored"), data.getInt("Room"));
        if (data.contains("FallsTo")) first += " " + Tidepool.tr(data.getInt("Swaps") > 0 ? "voyage.colony.falls_swap" : "voyage.colony.falls", data.getInt("FallsTo"));
        else if (data.getInt("Unrest") > 0) first = Tidepool.tr("voyage.colony.unrest", data.getInt("Unrest"), dev.primordia.core.voyage.fight.StarWar.UNREST_SOLDIERS);
        else if (data.getBoolean("SecondAtStar")) first += " " + tr("second");
        int at = sellingTo(), one = post(data.getString("Sells")), two = post(data.getString("SellsToo"));
        if (one >= 0 && two >= 0) {
            CompoundTag best = posts().getCompound(at), rest = posts().getCompound(at == one ? two : one);
            boolean none = best.getInt("Pays") == 0;
            facts(f, first, data.contains("FallsTo") || data.getInt("Unrest") > 0 ? GOLD : WHITE, none ? tr("route_neither", best.getString("Name"), rest.getString("Name"))
                    : tr("route_better", best.getString("Name"), Tidepool.number(best.getInt("Pays")), rest.getString("Name"), Tidepool.number(rest.getInt("Pays"))), none ? BAD : GOOD);
            return;
        }
        CompoundTag post = at < 0 ? new CompoundTag() : posts().getCompound(at);
        boolean stalled = at >= 0 && post.getInt("Pays") == 0;
        facts(f, first, data.contains("FallsTo") || data.getInt("Unrest") > 0 ? GOLD : WHITE, at < 0 ? tr("route_none") : stalled ? Tidepool.tr("voyage.colony.sells_none", post.getString("Name"))
                : tr("route_to", post.getString("Name"), Tidepool.number(post.getInt("Pays"))), stalled ? BAD : at < 0 ? SOFT : GOOD);
    }

    /** The mood, and what moves it most each way; the mouse over it has every cause. */
    private void moodLines(Fine f) {
        double mood = data.getDouble("Mood");
        long now = Math.round(mood), heads = Math.round(data.getDouble("MoodHeads"));
        String first = Tidepool.tr("voyage.colony.mood_now", Tidepool.tr("town.mood.band." + TownMood.band(mood).id()), now) + (heads == now ? "" : " " + Tidepool.tr("voyage.colony.mood_heads", heads));
        List<String> why = new ArrayList<>();
        for (Tag t : data.getList("MoodRows", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) t;
            int value = r.getInt("Value");
            why.add(Tidepool.tr("voyage.colony.mood_cause." + r.getString("Source")) + " " + (value > 0 ? "+" : "") + value);
        }
        facts(f, first, WHITE, String.join("   ", why) + "   " + Tidepool.tr("voyage.colony.mood_does", Math.round(100 * ColonyMood.work(mood))), SOFT);
        if (my < factsY() || mx > room[1]) return;
        List<String> all = new ArrayList<>();
        for (Tag t : data.getList("MoodRows", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) t;
            all.add(Tidepool.tr("voyage.colony.mood_row", Tidepool.tr("voyage.colony.mood_cause." + r.getString("Source")), (r.getInt("Value") > 0 ? "+" : "") + r.getInt("Value"),
                    Tidepool.tr("voyage.colony.mood_from." + r.getString("Source"), r.getInt("Have"), r.getInt("Need"))));
        }
        tip = all;
    }

    /** Chooses something as a click would, for {@link DevShots}. */
    void show(String id) { press(id); }
}
