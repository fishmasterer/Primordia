package dev.primordia.neoforge.client;

import dev.primordia.core.anim.SquadMarks;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.war.CaptiveRules;
import dev.primordia.core.civ.war.PartyDraft;
import dev.primordia.core.civ.war.PartyDraft.Step;
import dev.primordia.core.civ.war.PartyDraft.What;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.civ.war.YardRanks;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.PartyActionPayload;
import dev.primordia.neoforge.network.PartyActionPayload.Action;
import dev.primordia.neoforge.network.PartyPayload;
import dev.primordia.neoforge.network.PartyPayload.Hero;
import dev.primordia.neoforge.network.PartyPayload.Up;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The Party screen (docs/squads.md): the town's own yard, with the garrison on the left and the player's party on the right. A few of each kind
 * of troop stand there with how many there are over them. One is chosen by a click, and whoever is told to go to the other side walks there.
 * Nothing is settled until Done; the captives of both sides stand in the same places, and a city they are sold to has the left side instead.
 * The numbers are the server's own rules ({@link PartyDraft}) applied to what it sent, and each says on hover what it is made of.
 */
public final class PartyScreen extends PlaceScreen {
    /** What one click does: to one, to five, or to all of them. */
    private static final int[] AMOUNTS = {1, 5, Integer.MAX_VALUE};
    private static final String HERO = "hero:";
    /** The colour captives wear, the line height at the top, and how many walk over to those of their kind who stand there already. */
    private static final int GREY = 0x8A8274, LINE = 13, WALKERS = 3;
    /** Under this width the lines about who is chosen are above the row of words, as the buttons need the bottom for themselves. */
    private static final int NARROW = 560;

    private static PartyPayload view = PartyPayload.NONE;
    /** Which of {@link #AMOUNTS} a click does without a key held; kept while the game runs. */
    private static int amount;
    /** Whether the captives of both sides stand there instead of their troops. */
    private boolean captives;

    private PartyDraft draft;
    /** Who is chosen: a kind of troop on one side, or somebody with a name. And whether their Send away was clicked once. */
    private String picked = "";
    private boolean sure;
    /** Which kinds of each side are shown, when it has more than there are places for. */
    private int leftPage, rightPage;
    /** How many a click does as the buttons were last made. */
    private int said;
    private final BlockPos feet;

    private PartyScreen() {
        super(Component.translatable("primordia.ui.party.title"));
        feet = Minecraft.getInstance().player.blockPosition();
        draft = start();
        captives = sells();
    }

    // ---- opening it --------------------------------------------------------------------------------------------------

    private static PartyDraft start() {
        return captain() ? PartyDraft.road(view.party(), view.garrison(), view.held()) : PartyDraft.of(view.party(), view.garrison(), view.held(), view.jail());
    }

    /** Whether the other side is a hero's party and no garrison. */
    private static boolean captain() {
        return !view.captain().equals(PartyActionPayload.GARRISON);
    }

    /** Whether a city stands on the left, which buys captives. */
    private static boolean sells() {
        return !view.buyer().isEmpty();
    }

    /** Asks the server for it. */
    static void ask() {
        PacketDistributor.sendToServer(PartyActionPayload.of(Action.ASK));
    }

    static void got(PartyPayload msg) {
        view = msg;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof PartyScreen s) {
            s.draft = start();
            s.captives = sells() || s.captives && !msg.open();
            s.sure = false;
            s.rebuildWidgets();
        } else if (msg.open()) mc.setScreen(new PartyScreen());
    }

    static void forget() {
        view = PartyPayload.NONE;
    }

    private static List<Squad> sorted(Roster r) {
        return r.stacks().stream().sorted(Comparator.comparing(Squad::rank).reversed().thenComparing(PartyDraft::kind).thenComparing(Squad::species)).toList();
    }

    private boolean garrison() {
        return view.apart().isEmpty();
    }

    /** Whether the garrison is that of a city the town holds, not the town's own. */
    private static boolean post() {
        return !view.post().city().isEmpty();
    }

    /** Whether they stand by their own Hall, with its Jail and its food store. */
    private boolean home() {
        return garrison() && !post() && !captain();
    }

    /** Whose garrison it is. */
    private static String whose() {
        return post() ? view.post().city() : view.town();
    }

    /** Whether what is shown can be moved across. */
    private boolean moves() {
        return captives ? home() && view.commands() || sells() : garrison() && view.commands();
    }

    /** How many of a city's beaten troops of this kind can still be made captives or let go; the rest came from the party. */
    private int beaten(boolean mine, Squad s) {
        return mine || captives || !view.post().beaten() ? 0 : draft.theirs(view.garrison(), s.species(), PartyDraft.kind(s));
    }

    /** What the rows of a side are. */
    private Roster shown(boolean mine) {
        return captives ? draft.captives(mine).all() : draft.side(mine);
    }

    private int most(boolean mine) {
        if (captives) return mine ? CaptiveRules.party(draft.party().size()) : view.numbers().jailMost();
        return mine ? view.numbers().most() : view.numbers().garrisonMost();
    }

    private static long day() {
        return view.numbers().day();
    }

    /** The player's crafted weapons that nobody wears and no troops were given yet. */
    private List<Weapon> weapons() {
        return ClientWeapons.book().weapons().stream().filter(w -> w.wearer().isEmpty() && !draft.armed(w.id().toString())).toList();
    }

    /** Whether a stack could be given weapons to learn from: at home, or in camp. */
    private boolean arms(boolean mine, Squad s) {
        return !captives && !captain() && !sells() && (mine ? garrison() || view.state().equals("CAMP") : moves()) && SquadRules.learns(s) && !weapons().isEmpty();
    }

    private int willing(boolean mine, Squad s) {
        return draft.captives(mine).willing(s.species(), PartyDraft.kind(s));
    }

    /** What the city beside them pays for each of some captives. */
    private static int price(Squad s) {
        return CivTuning.money(CaptiveRules.ransom(s));
    }

    /** Whether the city can't pay for one more of some captives today. */
    private boolean dear(Squad s) {
        return sells() && price(s) > view.numbers().purse() - sold();
    }

    private List<String> tooDear(Squad s) {
        return List.of("\u00a7c" + Tidepool.tr("party.captives.dear.why", view.buyer(), Tidepool.number(Math.max(0, view.numbers().purse() - sold())), Tidepool.number(price(s))), Tidepool.tr("party.captives.dear.where"));
    }

    private int sold() {
        return sells() ? draft.jail().all().stacks().stream().mapToInt(s -> s.size() * price(s)).sum() : 0;
    }

    /** How many one click means: what is chosen above the button, five with Shift held, all with Control. */
    private static int much() {
        return hasControlDown() ? Integer.MAX_VALUE : hasShiftDown() ? 5 : AMOUNTS[amount];
    }

    /** No more than the town's fund still pays for. */
    private int affords(Up up) {
        return up.price() == 0 ? much() : Math.min(much(), fund() / up.price());
    }

    // ---- who stands there --------------------------------------------------------------------------------------------

    /** One side as it stands: those with a name and the kinds of troop on the page shown, and how many pages there are. */
    private record Side(boolean mine, List<Hero> named, List<Squad> kinds, int page, int pages) {}

    /** Whether there is anybody or anything to see on the left. */
    private boolean two() {
        return captives ? home() || sells() : garrison();
    }

    private Side side(boolean mine) {
        List<Hero> named = captives ? List.of() : mine ? view.heroes() : garrison() ? view.leaders() : List.of();
        List<Squad> kinds = mine || two() ? sorted(shown(mine)) : List.of();
        int pages = Math.max(1, Math.max(Math.ceilDiv(named.size(), YardRanks.NAMED), Math.ceilDiv(kinds.size(), YardRanks.KINDS)));
        int page = Math.floorMod(mine ? rightPage : leftPage, pages);
        return new Side(mine, part(named, page, YardRanks.NAMED), part(kinds, page, YardRanks.KINDS), page, pages);
    }

    private static <T> List<T> part(List<T> all, int page, int size) {
        return all.subList(Math.min(all.size(), page * size), Math.min(all.size(), (page + 1) * size));
    }

    /** Somebody with a name who is chosen, or a kind of troop, with the side they are on; null for nobody. */
    private record Pick(boolean mine, @Nullable Hero hero, @Nullable Squad squad) {}

    @Nullable
    private Pick pick() {
        for (boolean mine : new boolean[] {false, true}) {
            if (!captives) for (Hero h : mine ? view.heroes() : garrison() ? view.leaders() : List.<Hero>of()) if (picked.equals(id(mine, h))) return new Pick(mine, h, null);
            if (mine || two()) for (Squad s : sorted(shown(mine))) if (picked.equals(id(mine, s))) return new Pick(mine, null, s);
        }
        return null;
    }

    private static String id(boolean mine, Hero h) {
        return HERO + mine + h.id();
    }

    private static String id(boolean mine, Squad s) {
        return mine + PartyDraft.kind(s) + s.species();
    }

    /** The same kind on the other side. */
    private static String twin(String id) {
        return id.startsWith("true") ? "false" + id.substring(4) : id.startsWith("false") ? "true" + id.substring(5) : id;
    }

    @Override
    List<String> ids() {
        return Stream.of(false, true).flatMap(mine -> Stream.concat(
                captives || !mine && !garrison() ? Stream.<String>empty() : (mine ? view.heroes() : view.leaders()).stream().map(h -> id(mine, h)),
                mine || two() ? sorted(shown(mine)).stream().map(s -> id(mine, s)) : Stream.<String>empty())).toList();
    }

    @Override
    String chosen() { return picked; }

    @Override
    void press(String id) {
        picked = id;
        sure = false;
        rebuildWidgets();
    }

    @Override
    void step(int by) {
        List<String> all = ids();
        if (all.isEmpty()) return;
        int at = all.indexOf(picked);
        picked = all.get(Math.floorMod(at < 0 ? by > 0 ? 0 : -1 : at + by, all.size()));
        reveal();
        press(picked);
    }

    /** Turns to the page that whoever is chosen is on. */
    private void reveal() {
        Pick p = pick();
        if (p == null) return;
        List<?> all = p.hero() != null ? p.mine() ? view.heroes() : view.leaders() : sorted(shown(p.mine()));
        int page = all.indexOf(p.hero() != null ? p.hero() : p.squad()) / (p.hero() != null ? YardRanks.NAMED : YardRanks.KINDS);
        if (page != (p.mine() ? rightPage : leftPage)) still();
        if (p.mine()) rightPage = page;
        else leftPage = page;
    }

    /** With nobody chosen, or somebody who is gone, the best kind of troop on the side they were on, but never the ones who went across. */
    private void choose() {
        if (pick() != null) return;
        boolean mine = picked.startsWith("true") || !two() || picked.isEmpty() && shown(false).isEmpty();
        List<Squad> all = sorted(shown(mine));
        picked = all.isEmpty() ? mine + "" : id(mine, all.getFirst());
        sure = false;
    }

    private void show(boolean of) {
        captives = of;
        picked = "";
        sure = false;
        leftPage = rightPage = 0;
        still();
        rebuildWidgets();
    }

    private void step(Step s) {
        Map<String, Vec3> before = Map.copyOf(stood);
        draft = draft.with(s, day());
        sure = false;
        choose();
        reveal();
        rebuildWidgets();
        // Those who come to a kind that has all its places taken walk over to it, and are then among them.
        if (s.what() != What.MOVE && s.what() != What.HAND_OVER) return;
        String from = s.mine() + s.kind() + s.species(), to = twin(from);
        CreatureEntity body = standing.stream().filter(q -> q.id().equals(to)).map(Standing::who).findFirst().orElse(null);
        if (body == null) return;
        float toViewer = (float) CampShots.facing(new double[3], new double[]{yard.dir()[0], 0, yard.dir()[1]});
        for (int i = 0; i < Math.min(WALKERS, s.n()); i++) {
            Vec3 a = before.get(from + "#" + i), b = stood.get(to + "#" + i);
            if (a != null && b != null && before.containsKey(to + "#" + i)) over.add(new CampView.Stands(body, b, toViewer, scales.getOrDefault(to, 1f), CampView.Walk.now(a, b)));
        }
    }

    // ---- the yard ----------------------------------------------------------------------------------------------------

    /** The yard they stand in, and what it was found from. */
    @Nullable private MusterYard.Yard yard;
    @Nullable private Optional<PartyPayload.Yard> found;
    /** The floor at each place already looked for. */
    private final Map<Long, Vec3> floors = new HashMap<>();
    /** Where each body stood last, by who it is of and which of them, who is still walking, and some more who are only on their way. */
    private final Map<String, Vec3> stood = new HashMap<>();
    private final Map<String, CampView.Walk> walks = new HashMap<>();
    private final List<CampView.Stands> over = new ArrayList<>();
    private final Map<String, Float> scales = new HashMap<>();

    /** Everybody is at once where they stand next, as the picture is of others. */
    private void still() {
        stood.clear();
        walks.clear();
        over.clear();
    }

    @Override
    int tiles() { return 0; }

    @Override
    Theme theme() { return Theme.CIV; }

    @Override
    BlockPos place() { return view.yard().filter(y -> minecraft.level.hasChunkAt(y.door())).map(PartyPayload.Yard::door).orElse(feet); }

    @Override
    Set<UUID> people() { return Stream.concat(view.heroes().stream(), view.leaders().stream()).map(Hero::id).collect(Collectors.toSet()); }

    /** The body a kind of troop is shown with, all of them the same one, so that all are brighter under the mouse. */
    @Nullable
    private CreatureEntity body(boolean mine, Squad s) {
        CreatureEntity c = made("troop:" + captives + id(mine, s), body(s.species()).orElse(null));
        if (c != null) c.setSquadMarks(SquadMarks.of(captives ? GREY : view.numbers().colour(), false, s.troop().orElse(null)));
        return c;
    }

    @Nullable
    private CreatureEntity body(Hero h) {
        CreatureEntity c = bodies().get(h.id());
        return c != null ? c : made(h.id().toString(), h.body());
    }

    private static float whole(CreatureEntity c) {
        TroopLooks.Look look = TroopLooks.of(c);
        return c.getScale() * c.getAgeScale() * (look == null ? 1 : (float) look.body().size());
    }

    /** How large somebody is as they are drawn here. */
    private static double tall(CreatureEntity c) { return size(c) * whole(c) / Math.max(0.1f, c.getScale()); }

    /** Everybody on a side by who they are, with their body, and where they stand. */
    private record Ranks(Map<String, CreatureEntity> bodies, YardRanks.Side at) {}

    private Ranks ranks(Side side) {
        Map<String, CreatureEntity> bodies = new HashMap<>();
        List<YardRanks.Kind> named = new ArrayList<>(), kinds = new ArrayList<>();
        for (Hero h : side.named()) add(named, bodies, id(side.mine(), h), body(h), 1);
        for (Squad s : side.kinds()) add(kinds, bodies, id(side.mine(), s), body(side.mine(), s), s.size());
        return new Ranks(bodies, YardRanks.side(named, kinds));
    }

    private static void add(List<YardRanks.Kind> to, Map<String, CreatureEntity> bodies, String id, @Nullable CreatureEntity c, int count) {
        if (c == null) return;
        bodies.put(id, c);
        to.add(new YardRanks.Kind(id, count, tall(c)));
    }

    @Override
    void gather() {
        Ranks left = ranks(side(false)), right = ranks(side(true));
        boolean alone = !two();
        // One party alone stands in the middle. A yard seen a little too wide is better than one that moves with each who comes or goes.
        double half = Math.ceil(alone ? Math.max(3, right.at().end() / 2) : Math.max(4, Math.max(left.at().end(), right.at().end()))), by = alone ? -(right.at().end() + 1.5) / 2 : 0;
        double aspect = (double) width / Math.max(1, height);
        if (yard == null || !view.yard().equals(found)) {
            found = view.yard();
            floors.clear();
            still();
            yard = MusterYard.find(view.yard().orElse(null), half, aspect);
        }
        CampShots.Shot shot = yard.shot(half, aspect);
        CampView.to(shot);
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        Map<String, Vec3> before = new HashMap<>(stood);
        stood.clear();
        for (Ranks side : List.of(left, right)) side.at().at().forEach((id, spots) -> {
            CreatureEntity c = side.bodies().get(id);
            float scale = whole(c) * (float) Math.min(1, YardRanks.LARGEST / tall(c));
            scales.put(id, scale);
            int last = 0;
            while (before.containsKey(twin(id) + "#" + last)) last++;
            for (int i = 0; i < spots.size(); i++) {
                Vec3 at = floor(YardRanks.spot(yard.middle(), yard.dir(), spots.get(i), side == right, by));
                String key = id + "#" + i;
                CampView.Walk going = walks.get(key);
                Vec3 was = before.containsKey(key) && going != null ? going.from().lerp(before.get(key), going.gone()) : before.containsKey(key) ? before.get(key) : last > 0 ? before.get(twin(id) + "#" + i % last) : null;
                if (was != null && (before.containsKey(key) ? before.get(key) : was).distanceToSqr(at) > 0.01) walks.put(key, CampView.Walk.now(was, at));
                stood.put(key, at);
                stand(cast, now, id, c, at, shot.eye(), scale);
                CampView.Walk walk = walks.get(key);
                if (walk != null && walk.gone() < 1) cast.set(cast.size() - 1, cast.getLast().going(walk));
            }
        });
        walks.values().removeIf(w -> w.gone() >= 1);
        over.removeIf(s -> s.walk().gone() >= 1);
        cast.addAll(over);
        Set<Integer> out = new HashSet<>();
        bodies().values().forEach(c -> out.add(c.getId()));
        // The town's own watch would stand among them a second time.
        for (Entity e : minecraft.level.entitiesForRendering()) if (e instanceof CreatureEntity c && c.squadMarks() != 0) out.add(e.getId());
        cast(cast, now, out, shot.eye());
        CampView.ghost(List.of());
        if (much() != said) rebuildWidgets(); // Shift or Control was pressed, or let go
    }

    private Vec3 floor(double[] at) {
        return floors.computeIfAbsent(Math.round(at[0] * 20) * 31_000_003L ^ Math.round(at[2] * 20), z -> CampView.free(at, yard.dir()));
    }

    // ---- the buttons -------------------------------------------------------------------------------------------------

    private boolean narrow() { return w < NARROW; }

    /** Where the two lines about who is chosen are. */
    private double textY() { return narrow() ? wordsY() - 30 : factsY(); }

    @Override
    double low() { return Math.min(super.low(), textY()); }

    @Override
    void buttons() {
        said = much();
        choose();
        List<FinePress> row = new ArrayList<>();
        if (!sells() && !captain()) {
            row.add(FinePress.word(Tidepool.tr("party.troops"), () -> show(false)).on(() -> !captives));
            row.add(tip(FinePress.word(Tidepool.tr("party.captives"), () -> show(true)).on(() -> captives), "party.captives.about"));
        }
        FinePress undo = FinePress.word(Tidepool.tr("party.undo"), () -> {
            draft = start();
            choose();
            rebuildWidgets();
        }), cancel = FinePress.word(Tidepool.tr("party.cancel"), this::onClose), done = FinePress.word(Tidepool.tr("party.done"), () -> {
            if (draft.changed()) PacketDistributor.sendToServer(new PartyActionPayload(Action.DONE, view.captain(), draft.steps()));
            onClose();
        });
        undo.active = draft.changed();
        done.active = problem().isEmpty();
        if (!done.active) tip(done, Component.literal(problem()));
        double x = w - EDGE;
        for (FinePress b : List.of(done, cancel, undo)) {
            x -= addRenderableWidget(b).wide();
            b.at(x, wordsY());
            x -= 13;
        }
        words(row, x);
        left();
        right();
        Pick p = pick();
        if (p == null) return;
        if (p.hero() != null) heroButtons(p.mine(), p.hero());
        else squadButtons(p.mine(), p.squad());
    }

    private static FinePress tip(FinePress b, String key, Object... args) { return tip(b, Component.literal(Tidepool.tr(key, args))); }

    private static void send(Action a) { PacketDistributor.sendToServer(PartyActionPayload.of(a)); }

    /** A word at the top on the left, on line {@code line}; the next free line. */
    private double top(double y, FinePress b) {
        addRenderableWidget(b).at(EDGE, y);
        return y + LINE;
    }

    /** What can be done about the garrison, or with the party on the road, under what is said of it. */
    private void left() {
        double y = titleY() + 15;
        if (!captives && !garrison()) {
            y += said(Tidepool.tr("party.apart." + view.apart(), view.town())).size() * 10 + 6;
            if (!view.state().isEmpty()) for (Action a : List.of(Action.MARCH, Action.CAMP, Action.HOME)) {
                boolean now = view.state().equals(a.name());
                FinePress b = FinePress.word(Tidepool.tr("party.order." + a.name().toLowerCase(Locale.ROOT)), () -> send(a)).on(() -> now);
                b.active = !now;
                y = top(y, b);
            }
            return;
        }
        if (!two()) return;
        y += LINE;
        if (post() && !captives) {
            double x = EDGE + font.width(wages()) + 8;
            for (boolean more : new boolean[] {false, true}) {
                FinePress b = tip(FinePress.word(more ? "+" : "-", () -> send(more ? Action.WAGES_MORE : Action.WAGES_LESS)), more ? "party.limit.more" : "party.limit.less");
                b.active = view.spends() && !draft.changed();
                addRenderableWidget(b).at(x, y);
                x += b.wide() + 9;
            }
            y += 2 * LINE;
        } else if (home() && !captives) {
            if (whyNoRecruit().isEmpty()) top(y, tip(FinePress.word(Tidepool.tr("party.call_up", view.numbers().able()), () -> send(Action.CALL_UP)), "party.call_up.does", view.town()));
            y += LINE;
            if (view.leaders().isEmpty()) {
                FinePress b = tip(FinePress.word(Tidepool.tr("party.leader.choose"), () -> send(Action.LEADER)), "party.leader.why");
                b.active = view.commands() && !draft.changed();
                y = top(y, b);
            }
        }
        turn(false, y);
    }

    private void right() { turn(true, titleY() + 15 + (captives ? 2 : 3) * LINE); }

    /** The word that shows the other kinds of a side that has more than there are places for. */
    private void turn(boolean mine, double y) {
        Side s = side(mine);
        if (s.pages() < 2) return;
        FinePress b = FinePress.word(Tidepool.tr("party.more", s.page() + 1, s.pages()), () -> {
            if (mine) rightPage = s.page() + 1;
            else leftPage = s.page() + 1;
            still();
            Side next = side(mine);
            press(next.kinds().isEmpty() ? id(mine, next.named().getFirst()) : id(mine, next.kinds().getFirst()));
        });
        addRenderableWidget(b).at(mine ? w - EDGE - b.wide() : EDGE, y);
    }

    /** Why nobody can be recruited here now, or "". */
    private String whyNoRecruit() {
        var n = view.numbers();
        if (!view.commands()) return Tidepool.tr("party.call_up.not_yours");
        if (n.garrisonMost() == 0) return Tidepool.tr("party.call_up.no_barracks");
        if (view.garrison().size() >= n.garrisonMost()) return Tidepool.tr("party.call_up.full");
        if (n.able() <= 0) return Tidepool.tr("party.call_up.nobody");
        return draft.changed() ? Tidepool.tr("party.call_up.done_first") : "";
    }

    private void heroButtons(boolean mine, Hero h) {
        List<FinePress> all = new ArrayList<>();
        if (!mine && home()) {
            FinePress b = FinePress.word(Tidepool.tr("party.leader.other"), () -> send(Action.LEADER));
            b.active = view.commands() && !draft.changed();
            all.add(b);
        }
        if (mine && h.pips() > 0 || !h.is().isEmpty()) all.add(FinePress.gold(Tidepool.tr("tribe_camp.meet", Tidepool.fit(font, h.name(), 90)), () -> HeroScreen.ask(h.id())));
        end(1, all);
    }

    private void squadButtons(boolean mine, Squad s) {
        String kind = PartyDraft.kind(s);
        int theirs = beaten(mine, s), n = Math.min(s.size(), much());
        List<FinePress> high = new ArrayList<>(), low = new ArrayList<>();
        if (!sure && s.troop().isPresent()) high.add(FinePress.word(Tidepool.tr("party.about_them"), () -> TroopScreen.open(s.troop().get(), body(s.species()).orElse(null), view.numbers().colour())));
        if (!sure && arms(mine, s)) high.add(tip(FinePress.word(Tidepool.tr("party.arm.title"), () -> minecraft.setScreen(new ArmScreen(this, s, weapons(), given -> {
            for (Weapon w : given) draft = draft.with(new Step(What.ARM, mine, s.species(), kind, w.id().toString(), SquadRules.teaches(w)), day());
            rebuildWidgets();
        }))), "party.arm.does"));
        if (mine || moves() && !sells()) {
            int go = theirs > 0 ? Math.min(theirs, much()) : n;
            boolean free = captives || theirs > 0;
            high.add(FinePress.word(Tidepool.tr((free ? "party.let_go" : "party.send_away") + (sure ? ".sure" : ""), Tidepool.number(go)), () -> {
                if (sure) step(new Step(captives ? What.FREE : What.DISMISS, mine, s.species(), kind, "", go));
                else {
                    sure = true;
                    rebuildWidgets();
                }
            }).on(() -> sure));
        }
        for (int i = 0; i < AMOUNTS.length; i++) {
            int at = i;
            high.add(tip(FinePress.word(AMOUNTS[i] == Integer.MAX_VALUE ? Tidepool.tr("party.all") : String.valueOf(AMOUNTS[i]), () -> {
                amount = at;
                rebuildWidgets();
            }).on(() -> much() == AMOUNTS[at]), Component.literal(Tidepool.tr("party.much") + "\n" + Tidepool.tr("party.much.keys"))));
        }
        end(0, high);

        FinePress go = null;
        if (moves() && theirs > 0) go = tip(FinePress.gold(Tidepool.tr("party.capture", Tidepool.number(Math.min(theirs, much()))), () -> step(new Step(What.CAPTURE, false, s.species(), kind, "", Math.min(theirs, much())))), "party.beaten.or", view.post().city());
        else if (moves()) {
            boolean dear = mine && dear(s);
            go = FinePress.gold(Tidepool.tr(moveKey(mine), Tidepool.number(n), Tidepool.number(n * (sells() ? price(s) : 0))), () -> step(new Step(captives ? What.HAND_OVER : What.MOVE, mine, s.species(), kind, "", much())));
            go.active = !dear;
            if (dear) tip(go, Component.literal(String.join("\n", tooDear(s))));
        }
        if (captives) {
            int would = Math.min(much(), willing(mine, s));
            if (would > 0 && (mine || !sells() && moves())) low.add(tip(FinePress.plaque(Tidepool.tr("party.join", Tidepool.number(would)), () -> step(new Step(What.ENLIST, mine, s.species(), kind, "", would))), "party.enlist.does"));
        } else if (SquadRules.raises(s) > 0 && (mine || !post() && moves())) {
            List<Troop> next = s.troop().map(Troop::next).orElse(List.of()).stream().filter(to -> up(s, to).isPresent()).toList();
            double left = (w - 2 * EDGE - (go == null ? 0 : go.wide() + 9)) / Math.max(1, next.size()) - 9;
            for (Troop to : next) {
                Up up = up(s, to).orElseThrow();
                boolean can = up.stops().isEmpty() && (up.price() == 0 || view.spends() && fund() >= up.price());
                int many = Math.min(SquadRules.raises(s), can ? affords(up) : much());
                String into = Tidepool.tr("troop." + to.id()), cost = Tidepool.number(many * up.price());
                // The longest way to say it that there is room for; the mouse over it always says all.
                String says = Stream.of(Tidepool.tr(up.price() > 0 ? "party.raise.for" : "party.raise.to", many, into, cost), Tidepool.tr("party.raise.to", many, into), into).filter(q -> font.width(q) + 15 <= left).findFirst().orElse(into);
                FinePress b = tip(FinePress.plaque(says, () -> step(new Step(What.RAISE, mine, s.species(), kind, to.id(), many))), Component.literal(String.join("\n", upgrade(s, up, to))));
                b.active = can;
                low.add(b);
            }
        }
        if (go != null) low.add(go);
        end(1, low);
    }

    /** What moving some across is called. */
    private String moveKey(boolean mine) {
        if (captives) return sells() ? mine ? "party.go.sell" : "party.go.keep" : mine ? "party.go.jail" : "party.go.take";
        return captain() ? mine ? "party.go.captain" : "party.go.back" : mine ? "party.go.leave" : "party.go.take";
    }

    // ---- what is said ------------------------------------------------------------------------------------------------

    /** The most room the lines at the top of a side have. */
    private double half() { return Math.min(230, w / 2 - EDGE - 6); }

    private List<String> said(String text) {
        return font.getSplitter().splitLines(text, (int) half(), Style.EMPTY).stream().map(q -> q.getString().strip()).toList();
    }

    /** A line at the top, on the left or against the right edge, that says more about itself under the mouse. Where it ends. */
    private double say(Fine f, String text, double x, double y, boolean right, int colour, Supplier<List<String>> more) {
        int wide = font.width(text);
        if (right) x -= wide;
        f.say(Component.literal(text), x, y, colour, 0);
        if (mx >= x && mx < x + wide && my >= y - 1 && my < y + 10) tip = more.get().stream().filter(s -> !s.isEmpty()).toList();
        return right ? x - 10 : x + wide + 10;
    }

    private void title(Fine f, String text, boolean right) {
        f.say(Tidepool.title(Tidepool.fitTitle(font, text, (int) half())), right ? w - EDGE : EDGE, titleY(), WHITE, right ? 1 : 0);
    }

    /** Names in the yard keep off the lines at the top. */
    @Override
    boolean words(double x, double y, double wide) { return y < titleY() + 15 + 4 * LINE && (x < Math.min(EDGE + 130, w * 0.3) || x + wide > w - Math.min(EDGE + 130, w * 0.3)) || y < titleY() + 10; }

    private String wages() { return Tidepool.tr("party.limit", Tidepool.number(wage(draft.other())), Tidepool.number(view.post().limit())); }

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        double y = titleY() + 15;
        if (two()) {
            title(f, sells() ? view.buyer() : captives ? Tidepool.tr("party.jail") : captain() ? Tidepool.tr("party.captain", view.leaders().isEmpty() ? "" : view.leaders().getFirst().name())
                    : post() ? view.post().city() : Tidepool.tr("party.garrison.short"), false);
            if (sells()) {
                int left = view.numbers().purse() - sold();
                say(f, Tidepool.tr("party.captives.purse", Tidepool.number(left)), EDGE, y, false, left < 0 ? BAD : SOFT, () -> List.of(Tidepool.tr("party.captives.purse.why", view.buyer(), Tidepool.number(left)), Tidepool.tr("party.captives.purse.dawn"), Tidepool.tr("party.captives.sells")));
            } else count(f, false, y);
            if (!captives && post()) {
                int needs = view.post().needs(), fit = draft.other().fit(day());
                say(f, wages(), EDGE, y + LINE, false, wage(draft.other()) > view.post().limit() ? BAD : SOFT, () -> List.of(Tidepool.tr("party.limit.what"), Tidepool.tr("party.limit.does", view.post().city()), Tidepool.tr("party.limit.governor")));
                say(f, Tidepool.tr(fit >= needs ? "party.limit.quiet" : "party.limit.unrest", needs), EDGE, y + 2 * LINE, false, fit >= needs ? SOFT : BAD, () -> List.of(Tidepool.tr("party.limit.rebels", needs), Tidepool.tr("party.limit.rebels.why")));
            } else if (!captives && home() && !whyNoRecruit().isEmpty()) {
                boolean none = view.numbers().garrisonMost() == 0;
                say(f, whyNoRecruit(), EDGE, y + LINE, false, none ? BAD : SOFT, () -> List.of(Tidepool.tr("party.call_up.does", view.town()), none ? Tidepool.tr("party.garrison.size.why", RosterRules.GARRISON) : Tidepool.tr("party.call_up.able", view.numbers().able())));
            }
        } else if (!captives) {
            title(f, Tidepool.tr("party.orders"), false);
            for (String line : said(Tidepool.tr("party.apart." + view.apart(), view.town()))) {
                f.say(Component.literal(line), EDGE, y, SOFT, 0);
                y += 10;
            }
        }
        party(f);
        for (Standing s : standing) body(s, s.id());
        for (boolean mine : new boolean[] {false, true}) tags(side(mine));
        chosen(f);
    }

    private void count(Fine f, boolean mine, double y) {
        int size = shown(mine).size(), most = most(mine);
        say(f, Tidepool.tr(captives ? "party.of.captives" : "party.of", size, most), mine ? w - EDGE : EDGE, y, mine, size > most ? BAD : SOFT, () -> {
            if (captives) return mine ? List.of(Tidepool.tr("party.captives.size", size, most), Tidepool.tr("party.captives.size.why", CaptiveRules.GUARDS), Tidepool.tr("party.captives.over"))
                    : List.of(Tidepool.tr("party.captives.jail.size", size, most), Tidepool.tr("party.captives.jail.why", CaptiveRules.JAIL, CaptiveRules.JAIL_LEVEL), Tidepool.tr("party.captives.over"));
            List<String> out = new ArrayList<>(List.of(Tidepool.tr(mine || captain() ? "party.size" : "party.garrison.size", size, most)));
            if (!mine && home()) out.add(Tidepool.tr("party.garrison.eats", RosterRules.eats(size)));
            if (mine) {
                out.add("+" + RosterRules.PARTY + " " + Tidepool.tr("party.size.base"));
                int level = view.numbers().most() - view.numbers().heroTroops() - (view.numbers().marshal() ? RosterRules.MARSHAL : 0) - RosterRules.PARTY;
                out.add((level > 0 ? "+" + level : "\u00a77+0") + " " + Tidepool.tr("party.size.level", RosterRules.PER_LEVEL));
                out.add((view.numbers().marshal() ? "+" + RosterRules.MARSHAL : "\u00a77+0") + " " + Tidepool.tr("party.size.marshal", RosterRules.MARSHAL));
                if (view.numbers().heroTroops() > 0) out.add("+" + view.numbers().heroTroops() + " " + Tidepool.tr("party.size.heroes"));
                pace(out);
            } else if (!captain()) out.add(post() ? Tidepool.tr("party.garrison.size.post") : Tidepool.tr("party.garrison.size.why", RosterRules.GARRISON));
            if (size > most) out.add("\u00a7c" + Tidepool.tr(mine ? "party.size.over" : "party.garrison.over"));
            return out;
        });
    }

    private void pace(List<String> out) {
        if (draft.party().isEmpty()) return;
        out.add(Tidepool.tr("party.pace", String.format(Locale.ROOT, "%.1f", PartyRules.march(draft.party().stacks()))));
        draft.party().stacks().stream().min(Comparator.comparingDouble(s -> PartyRules.pace(s))).ifPresent(s -> out.add(Tidepool.tr("party.pace.slowest", name(s))));
        int slower = (int) Math.round(100 * (1 - PartyRules.crowd(draft.party().size())));
        if (slower > 0) out.add(Tidepool.tr("party.pace.crowd", slower, draft.party().size()));
    }

    /** The player's own side: how many, how they are, and what they cost. */
    private void party(Fine f) {
        title(f, Tidepool.tr(captives ? "party.captives.yours" : "party.yours"), true);
        double y = titleY() + 15, x = w - EDGE;
        Roster mine = draft.party();
        count(f, true, y);
        y += LINE;
        if (!captives) {
            if (!mine.isEmpty()) {
                List<RosterRules.Reason> why = reasons();
                int morale = RosterRules.morale(why), days = RosterRules.days(food(), mouths());
                x = say(f, Tidepool.tr("party.says.morale", morale), x, y, true, morale >= 40 ? SOFT : BAD, () -> {
                    List<String> out = new ArrayList<>(List.of(Tidepool.tr("party.morale", morale)));
                    for (RosterRules.Reason r : why) out.add((r.key().equals("base") ? "" : r.amount() > 0 ? "\u00a7a" : "\u00a7c") + signed(r.amount()) + " " + Tidepool.tr("party.morale." + r.key()));
                    out.add(Tidepool.tr("party.morale.does"));
                    return out;
                });
                say(f, Tidepool.tr("party.says.food", days), x, y, true, days < 1 ? BAD : SOFT, () -> List.of(
                        Tidepool.tr("party.food"), Tidepool.tr("party.food.has", food()), Tidepool.tr("party.food.eats", RosterRules.eats(mouths())), Tidepool.tr("party.food.pack", RosterRules.PACK_DAYS)));
            }
            y += LINE;
        }
        int cost = cost(), all = wage(mine) + (garrison() ? wage(draft.other()) : 0);
        x = say(f, Tidepool.tr("party.says.fund", Tidepool.number(fund())), w - EDGE, y, true, cost > 0 ? BAD : sold() > 0 ? GOOD : SOFT, () -> {
            List<String> out = new ArrayList<>(List.of(Tidepool.tr("party.fund", view.town()), Tidepool.number(view.numbers().fund()) + " " + Tidepool.tr("party.fund.now")));
            if (cost > 0) out.add("\u00a7c-" + Tidepool.number(cost) + " " + Tidepool.tr("party.fund.raises"));
            if (sold() > 0) out.add("\u00a7a+" + Tidepool.number(sold()) + " " + Tidepool.tr("party.fund.captives"));
            return out;
        });
        if (!captives) say(f, Tidepool.tr("party.says.wages", Tidepool.number(all)), x, y, true, SOFT, () -> {
            List<String> out = new ArrayList<>(List.of(Tidepool.tr("party.wages", Tidepool.number(all))));
            wages(out, mine, "party.yours", "");
            if (garrison()) wages(out, draft.other(), captain() ? "party.captain" : "party.garrison", captain() ? view.leaders().isEmpty() ? "" : view.leaders().getFirst().name() : whose());
            out.add(Tidepool.tr("party.wages.who", view.town()));
            return out;
        });
    }

    /** A name over each block, in front of the middle of it, with how many they are, and what matters now under it. */
    private void tags(Side side) {
        for (Hero h : side.named()) tag(id(side.mine(), h), h.name(), h.choice() ? Tidepool.tr("hero.waits") : away(h) ? Tidepool.tr("hero.task." + h.task() + ".short") : "", h.choice() ? GOLD : SOFT);
        for (Squad s : side.kinds()) {
            String under = "";
            int colour = SOFT;
            if (captives) {
                int would = willing(side.mine(), s);
                boolean dear = side.mine() && dear(s);
                under = sells() ? Tidepool.tr(dear ? "party.captives.dear" : "party.captives.each", Tidepool.number(price(s))) : would > 0 ? Tidepool.tr("party.captives.join", would) : "";
                colour = dear ? BAD : sells() ? SOFT : GOOD;
            } else if (s.unpaid() > 0) {
                under = Tidepool.tr("party.unpaid");
                colour = BAD;
            } else if (SquadRules.raises(s) > 0 && (side.mine() || moves() && !post())) {
                under = Tidepool.tr("party.row.ready", SquadRules.raises(s));
                colour = GOOD;
            }
            tag(id(side.mine(), s), name(s) + " " + s.size(), under, colour);
        }
    }

    private void tag(String id, String line, String under, int colour) {
        List<Standing> all = standing.stream().filter(s -> s.id().equals(id)).toList();
        if (all.isEmpty()) return;
        Vec3 sum = Vec3.ZERO;
        double top = 0;
        for (Standing s : all) {
            sum = sum.add(s.feet());
            top = Math.max(top, s.feet().y + s.tall());
        }
        Vec3 at = sum.scale(1.0 / all.size());
        tag(new Vec3(at.x, top + 0.3, at.z), line, WHITE, under, colour, picked.equals(id), id);
    }

    /** Two lines about who is chosen, or what is wrong. */
    private void chosen(Fine f) {
        String problem = problem(), first, second;
        Pick p = pick();
        List<String> more = List.of();
        if (p == null) {
            boolean mine = !two() || picked.equals("true");
            first = Tidepool.tr(captives ? mine ? "party.captives.none" : sells() ? "party.captives.sell_none" : view.numbers().jailMost() == 0 ? "party.captives.no_jail" : "party.captives.jail_none"
                    : mine ? "party.none" : captain() ? "party.captain.none" : post() ? "party.garrison.none.post" : "party.garrison.none");
            second = captives && !home() && !sells() ? Tidepool.tr("party.captives.away") : "";
        } else if (p.hero() != null) {
            Hero h = p.hero();
            first = h.name();
            second = h.is().isEmpty() ? Tidepool.tr(!p.mine() ? "party.hero.drills" : h.pips() == 0 ? "party.hero.you" : "party.hero.with") : line(h);
        } else {
            Squad s = p.squad();
            more = about(s, p.mine());
            first = name(s) + " " + PartyKit.roman(s.rank().tier());
            int fit = s.fit(day()), hurt = s.size() - fit, up = SquadRules.raises(s);
            second = captives ? more.get(3) : Tidepool.tr("party.row.fit", fit) + (hurt == 0 ? "" : ", " + Tidepool.tr("party.row.hurt", hurt)) + (up > 0 ? ", " + Tidepool.tr("party.row.ready", up) : "");
        }
        double y = textY(), to = narrow() ? w - EDGE : room[0], under = narrow() ? w - EDGE : room[1];
        if (narrow()) f.shade(0, y - 18, w, wordsY() - y + 18, 0x90120B08, true);
        line(f, first, EDGE, y, to - EDGE, WHITE);
        line(f, problem.isEmpty() ? second : problem, EDGE, y + 13, under - EDGE, problem.isEmpty() ? SOFT : BAD);
        if (!more.isEmpty() && problem.isEmpty() && mx >= EDGE && mx < Math.min(to, EDGE + Math.max(font.width(first), font.width(second))) && my >= y - 1 && my < y + 23) tip = more;
    }

    // ---- what the numbers are ----------------------------------------------------------------------------------------

    private static Optional<Up> up(Squad s, Troop to) {
        return s.troop().flatMap(from -> view.steps().stream().filter(u -> u.species().equals(s.species()) && u.from().equals(from.id()) && u.to().equals(to.id())).findFirst());
    }

    /** What the raises so far take from the town's fund. */
    private int cost() {
        int n = 0;
        PartyDraft at = start();
        for (Step s : draft.steps()) {
            if (s.what() == What.RAISE) n += at.raises(s) * at.stack(s.mine(), s.species(), s.kind()).flatMap(x -> Troop.byId(s.to()).flatMap(to -> up(x, to))).map(Up::price).orElse(0);
            at = at.with(s, day());
        }
        return n;
    }

    private int fund() {
        return view.numbers().fund() - cost() + sold();
    }

    /** Why it can't be settled like this, or "". */
    private String problem() {
        if (draft.party().isEmpty() && !draft.held().isEmpty()) return Tidepool.tr("party.unguarded");
        if (draft.held().size() > Math.max(view.held().size(), CaptiveRules.party(draft.party().size()))) return Tidepool.tr("party.too_few_guards", CaptiveRules.GUARDS);
        if (sold() > view.numbers().purse()) return Tidepool.tr("party.city_poor", view.buyer());
        int full = draft.jail().size() - Math.max(view.jail().size(), view.numbers().jailMost());
        if (!sells() && full > 0) return Tidepool.tr("party.jail_over", full);
        int over = draft.other().size() - Math.max(view.garrison().size(), view.numbers().garrisonMost());
        return garrison() && over > 0 ? Tidepool.tr(captain() ? "party.captain_over" : "party.garrison_over", over) : "";
    }

    private static int wage(Roster r) {
        return r.stacks().stream().mapToInt(s -> CivTuning.money(SquadRules.wage(s))).sum();
    }

    private List<RosterRules.Reason> reasons() {
        return RosterRules.reasons(draft.party(), view.numbers().most(), view.numbers().hungry(), view.numbers().spirit(), view.numbers().heroMorale());
    }

    /** Everyone who eats of it: captives do too. */
    private int mouths() {
        return draft.party().size() + draft.held().size();
    }

    /** What the party carries, once it is packed from the store beside it. */
    private int food() {
        int pack = home() ? RosterRules.eats(mouths()) * RosterRules.PACK_DAYS : 0;
        return Math.max(view.numbers().food(), Math.min(pack, view.numbers().food() + view.numbers().store()));
    }

    private static Optional<Genome> body(UUID species) {
        return view.bodies().stream().filter(b -> b.id().equals(species)).findFirst();
    }

    private static String name(Squad s) {
        return PartyKit.name(s);
    }

    // ---- what hovers say ---------------------------------------------------------------------------------------------

    private List<String> about(Squad s, boolean mine) {
        List<String> out = new ArrayList<>(List.of(name(s) + " " + PartyKit.roman(s.rank().tier()), body(s.species()).map(Genome::name).orElse("")));
        if (captives) {
            int would = willing(mine, s);
            out.add(Tidepool.tr("party.captives.count", s.size()));
            out.add(would > 0 ? Tidepool.tr("party.captives.would", would) : Tidepool.tr("party.captives.chance", Math.round(100 * CaptiveRules.agrees(s.rank()))));
            if (mine && dear(s)) out.addAll(tooDear(s));
            else if (sells()) out.add(Tidepool.tr("party.captives.price", Tidepool.number(price(s)), view.buyer()));
            return out;
        }
        int fit = s.fit(day()), hurt = s.size() - fit;
        out.add(Tidepool.tr("party.row.fit", fit) + (hurt == 0 ? "" : ", " + Tidepool.tr("party.row.hurt", hurt)));
        if (hurt > 0) out.add(Tidepool.tr(mine || captain() ? "party.row.mend_road" : "party.row.mend_home"));
        s.troop().ifPresent(t -> {
            out.add(Tidepool.tr("army.group." + t.role().group().name().toLowerCase(Locale.ROOT)));
            if (!t.next().isEmpty()) {
                out.add(Tidepool.tr("party.row.xp", Tidepool.number(s.xp()), Tidepool.number(s.rank().lesson())));
                out.add(Tidepool.tr("party.row.ready", SquadRules.raises(s)));
            }
        });
        out.add(Tidepool.tr("party.row.wage", Tidepool.number(CivTuning.money(SquadRules.wage(s))), Tidepool.number(CivTuning.money(SquadRules.wage(s.withSize(1))))));
        if (s.unpaid() > 0) out.add(Tidepool.tr("party.row.unpaid", s.unpaid()));
        if (arms(mine, s)) out.add(Tidepool.tr("party.row.arm"));
        return out;
    }

    private List<String> upgrade(Squad s, Up up, Troop to) {
        List<String> out = new ArrayList<>(List.of(Tidepool.tr("party.up", Tidepool.tr("troop." + to.id()), PartyKit.roman(to.tier()))));
        need(out, SquadRules.raises(s) > 0, Tidepool.tr("party.up.xp", Tidepool.number(s.xp()), Tidepool.number(s.rank().lesson())));
        need(out, !up.stops().contains("barracks"), Tidepool.tr("army.need.barracks", SquadRules.barracksFor(Squad.Rank.at(to.tier()))));
        need(out, !up.stops().contains("part"), Tidepool.tr("army.need.part", PartyKit.roman(to.partTier())));
        need(out, !up.stops().contains("body"), Tidepool.tr("army.need.body"));
        if (up.price() > 0) {
            need(out, fund() >= up.price(), Tidepool.tr("party.up.cost", Tidepool.number(up.price()), view.town()));
            if (!view.spends()) need(out, false, Tidepool.tr("party.up.not_yours"));
        }
        if (SquadRules.raises(s) > 0) out.add(Tidepool.tr("party.row.ready", SquadRules.raises(s)));
        return out;
    }

    private static void need(List<String> out, boolean met, String what) {
        out.add((met ? "\u00a7a\u2714 " : "\u00a7c\u2718 ") + what);
    }

    private static String signed(int n) {
        return n > 0 ? "+" + n : String.valueOf(n);
    }

    /** What one side is paid, stack by stack. */
    private static void wages(List<String> out, Roster r, String whose, String town) {
        if (r.isEmpty()) return;
        out.add(Tidepool.number(wage(r)) + "  " + Tidepool.tr(whose, town));
        for (Squad s : sorted(r).subList(0, Math.min(5, r.stacks().size()))) out.add("\u00a77  " + Tidepool.number(CivTuning.money(SquadRules.wage(s))) + "  " + s.size() + " " + name(s));
    }

    /** Whether a hero is hurt, or somewhere else at work. */
    private static boolean away(Hero h) { return !h.is().isEmpty() && !h.task().equals("with"); }

    /** What a hero is and does best, or where they are if they aren't here. */
    private static String line(Hero h) {
        String is = Tidepool.tr("hero." + h.is());
        return !h.task().equals("with") ? Tidepool.tr("hero.task." + h.task() + ".short") : h.skill().isEmpty() ? is : is + ", " + Tidepool.tr("hero.skill." + h.skill()) + " " + h.level();
    }

    // ---- for pictures ------------------------------------------------------------------------------------------------

    /** Opens it with this in it, whatever the server knows. */
    static void forShots(PartyPayload msg) { forShots(msg, false); }

    static void forShots(PartyPayload msg, boolean captives) {
        view = msg;
        PartyScreen s = new PartyScreen();
        s.captives |= captives;
        Minecraft.getInstance().setScreen(s);
        // On the way to a sale two of the first kind stand on the city's side already.
        if (sells()) for (int i = 0; i < 2; i++) {
            Squad first = sorted(s.shown(true)).getLast();
            s.step(new Step(What.HAND_OVER, true, first.species(), PartyDraft.kind(first), "", 1));
        }
    }
}
