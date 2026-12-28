package dev.primordia.neoforge.client;

import dev.primordia.core.civ.crew.CrewGoals;
import dev.primordia.core.civ.crew.CrewShares;
import dev.primordia.core.civ.crew.Specialty;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.core.tribe.Weapon;
import dev.primordia.neoforge.civ.HallDoors;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.OpenTotemPayload;
import dev.primordia.neoforge.network.TotemActionPayload;
import dev.primordia.neoforge.network.TotemTabsPayload.Role;
import dev.primordia.neoforge.network.TotemTabsPayload.Worker;
import dev.primordia.neoforge.network.TownCrewsPayload;
import dev.primordia.neoforge.network.TownCrewsPayload.Home;
import dev.primordia.neoforge.network.TownCrewsPayload.Lodger;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A town's people and their work, in the town itself (docs/tribe-screens.md): People has your friends, or those of one House, standing in the
 * street before it, and Work looks down on the town with a name over each crew. Choosing who leads a crew stands those who could in the
 * street too. The Totem's own page is {@link CampScreen}'s, and one citizen's {@link KinScreen}'s.
 */
public final class TownLifeScreen extends SceneScreen {
    /** The town's crews, friends and Houses, sent just before the screen opens. */
    static TownCrewsPayload town = TownCrewsPayload.NONE;

    /** Who stands in the street. */
    private enum Group { FRIENDS, HOUSE, CAMP, NO_JOB, HURT }

    /** A citizen under this much of its health counts as hurt; the menders take them in at the same mark. */
    private static final float HURT = 0.5f;
    private static final String KIN = "kin:", HOME = "home:", CREW = "crew:";
    private static final int PER_PAGE = CampShots.ROW * CampShots.ROWS;
    /** The most Houses tried for the best view of the friends. */
    private static final int TRIED = 6;

    // What was looked at last is kept while the game runs.
    private static Group group = Group.FRIENDS;
    @Nullable private static UUID member;
    private static String plot = "", job = Roles.GATHERER;

    private final boolean work;
    private int people;
    /** Moving house: where to, or null while nobody is. */
    @Nullable private String to;
    /** On the Work page: whether the crew's next leader is being chosen, who it may be, and whether the rest about the crew shows. */
    private boolean choosing, more;
    @Nullable private UUID next;

    TownLifeScreen(OpenTotemPayload totem, boolean work) {
        super(Component.translatable("primordia.ui.town_life.title"), totem);
        this.work = work;
    }

    /** Opens the page the town asked for, or brings the one that is open up to date. */
    static void open(OpenTotemPayload msg) {
        if (Minecraft.getInstance().screen instanceof KinScreen) return; // the answer to something asked for before that page was opened
        if (Minecraft.getInstance().screen instanceof SceneScreen s && s.totem.pos().equals(msg.pos())) {
            s.told(msg);
            return;
        }
        String asked = TownTabs.takeAsked();
        turn(msg, asked.isEmpty() ? HallDoors.JOBS : asked);
    }

    /** The Work page starts on this job when it opens next. */
    static void start(String on) { job = on; }

    /** Turns to a page of the town's Totem, a key of {@link HallDoors}. */
    static void turn(OpenTotemPayload totem, String page) {
        Minecraft.getInstance().setScreen(page.equals(HallDoors.TRIBE) ? new CampScreen(totem, CampShots.Page.CAMP) : new TownLifeScreen(totem, page.equals(HallDoors.JOBS)));
    }

    private static String tr(String key, Object... args) { return Tidepool.tr("town_life." + key, args); }

    // ---- who lives here --------------------------------------------------------------------------------------------------

    private static boolean idle(Worker k) { return k.here() && k.job().equals(Roles.IDLE); }

    private static boolean hurt(Worker k) { return k.here() && k.maxHealth() > 0 && k.health() < k.maxHealth() * HURT; }

    @Nullable
    private static Worker worker(@Nullable UUID id) {
        for (Worker k : tabs().workers()) if (k.id().equals(id)) return k;
        return null;
    }

    private static List<Worker> friends() { return tabs().workers().stream().filter(k -> !k.kin()).toList(); }

    /** Those of the town's own who have no House. */
    private static List<Worker> homeless() {
        Set<UUID> housed = town.homes().stream().flatMap(q -> q.living().stream()).map(Lodger::id).collect(Collectors.toSet());
        return tabs().workers().stream().filter(k -> !housed.contains(k.id())).toList();
    }

    private static Optional<Home> home(String at) { return town.homes().stream().filter(q -> q.plot().equals(at)).findFirst(); }

    private static Optional<Home> homeOf(UUID id) { return town.homes().stream().filter(q -> q.living().stream().anyMatch(l -> l.id().equals(id))).findFirst(); }

    private static List<Worker> livingIn(Home q) { return q.living().stream().map(l -> worker(l.id())).filter(Objects::nonNull).toList(); }

    private static String title(Home q) { return Tidepool.tr("people.house", Tidepool.tr("people.house." + q.word()) + (q.nth() > 1 ? " " + q.nth() : "")); }

    private static List<Worker> of(Group g) {
        return switch (g) {
            case FRIENDS -> friends().isEmpty() ? tabs().workers() : friends(); // a town with no friends yet shows everybody
            case HOUSE -> home(plot).map(TownLifeScreen::livingIn).orElse(List.of());
            case CAMP -> homeless();
            case NO_JOB -> tabs().workers().stream().filter(TownLifeScreen::idle).toList();
            case HURT -> tabs().workers().stream().filter(TownLifeScreen::hurt).toList();
        };
    }

    /** Whether people stand in the street: always, but for the Work page's own view from above. */
    private boolean street() { return !work || choosing; }

    /** Everybody this page is about who is about. */
    private List<Worker> about() {
        if (about != null) return about;
        List<Worker> all = choosing ? candidates() : to != null ? home(to).map(TownLifeScreen::livingIn).orElse(List.of()) : of(group);
        return about = all.stream().filter(k -> body(k) != null).toList();
    }

    /** Kept until the next tick, or until something else is chosen. */
    @Nullable private List<Worker> about;

    private int pages() { return Math.max(1, Math.ceilDiv(about().size(), PER_PAGE)); }

    private List<Worker> shown() {
        List<Worker> all = about();
        people = Math.floorMod(people, Math.max(1, Math.ceilDiv(all.size(), PER_PAGE)));
        return all.subList(Math.min(all.size(), people * PER_PAGE), Math.min(all.size(), (people + 1) * PER_PAGE));
    }

    /** Somebody's body for the picture: their own if this game sees it, else one made like it. Those who are away have none. */
    @Nullable
    private CreatureEntity body(Worker k) {
        CreatureEntity c = bodies().get(k.id());
        return c != null || !k.here() ? c : made(k.id().toString(), design(k));
    }

    @Nullable
    private static Genome design(Worker k) {
        if (!k.kin()) return town.friends().stream().filter(q -> q.id().equals(k.id())).findFirst().flatMap(TownCrewsPayload.Friend::genome).orElse(null);
        String city = town.homes().stream().flatMap(q -> q.living().stream()).filter(l -> l.id().equals(k.id())).map(Lodger::city).findFirst().orElse("");
        return town.kinds().stream().filter(q -> q.city().equals(city)).findFirst().flatMap(TownCrewsPayload.Kind::body).orElse(null);
    }

    /** Who is picked: on a page about nobody in particular the first of them, but in a House nobody until one is. */
    @Nullable
    private Worker picked() {
        List<Worker> all = about();
        UUID id = choosing ? next : member;
        for (Worker k : all) if (k.id().equals(id)) return k;
        return !choosing && group == Group.HOUSE || all.isEmpty() ? null : all.get(0);
    }

    // ---- moving house ----------------------------------------------------------------------------------------------------

    /** The Houses that whoever is moving can go to: with room, or with a newcomer who makes place; for a whole House, those it can change with. */
    private List<Home> open() {
        Worker k = movingOne();
        if (k != null) {
            String now = homeOf(k.id()).map(Home::plot).orElse("");
            return town.homes().stream().filter(q -> !q.plot().equals(now) && (q.free() > 0 || livingIn(q).stream().anyMatch(Worker::kin))).toList();
        }
        Home me = home(plot).orElse(null);
        return me == null ? List.of() : town.homes().stream().filter(q -> !q.plot().equals(plot) && q.places() >= me.living().size() && me.places() >= q.living().size()).toList();
    }

    /** Who is moving, or null when a whole House is. */
    @Nullable private UUID mover;

    @Nullable
    private Worker movingOne() { return worker(mover); }

    private void startMoving(@Nullable UUID who) {
        mover = who;
        List<Home> can = open();
        if (can.isEmpty()) return;
        to = can.stream().filter(q -> q.free() > 0).findFirst().orElse(can.get(0)).plot();
        people = 0;
        rebuildWidgets();
    }

    private void move() {
        send(TotemActionPayload.HOME, (mover == null ? HOME + plot : mover.toString()) + "|" + to);
        if (group == Group.HOUSE) plot = to;
        to = null;
        rebuildWidgets();
    }

    private void toNext(int by) {
        List<String> can = open().stream().map(Home::plot).toList();
        if (can.isEmpty()) return;
        to = can.get(Math.floorMod(can.indexOf(to) + by, can.size()));
        people = 0;
        rebuildWidgets();
    }

    // ---- the crews -------------------------------------------------------------------------------------------------------

    @Nullable
    private static Role role() {
        for (Role r : tabs().roles()) if (r.role().equals(job)) return r;
        return tabs().roles().isEmpty() ? null : tabs().roles().get(0);
    }

    private static Optional<TownCrewsPayload.Crew> crew(String at) { return town.crews().stream().filter(c -> c.job().equals(at)).findFirst(); }

    private static Optional<UUID> leader(String at) { return crew(at).flatMap(TownCrewsPayload.Crew::leader); }

    private static float skill(Worker k, String at) {
        for (int i = 0; i < tabs().roles().size() && i < k.skills().size(); i++) if (tabs().roles().get(i).role().equals(at)) return k.skills().get(i);
        return 1;
    }

    /** One to three for a skill, by the job's own marks where it has them. */
    private static int marks(String at, float skill) {
        if (NestRoles.ALL.contains(at)) return Math.clamp(NestRoles.pips(at, skill), 1, 3);
        return skill >= 1.25f ? 3 : skill >= 1 ? 2 : 1;
    }

    /** Who could lead the chosen crew, the best at its work first. */
    private static List<Worker> candidates() {
        Role r = role();
        if (r == null) return List.of();
        Set<UUID> can = town.friends().stream().filter(f -> f.can().contains(r.role())).map(TownCrewsPayload.Friend::id).collect(Collectors.toSet());
        return tabs().workers().stream().filter(k -> can.contains(k.id())).sorted(Comparator.comparingDouble(k -> -skill(k, r.role()))).toList();
    }

    private static List<Worker> at(String job) { return tabs().workers().stream().filter(k -> k.job().equals(job)).toList(); }

    private static List<Worker> waiting(String job) { return at(job).stream().filter(k -> k.here() && !k.reason().isEmpty()).toList(); }

    private static String most(Stream<String> all) {
        return all.filter(s -> !s.isEmpty()).collect(Collectors.groupingBy(s -> s, Collectors.counting())).entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("");
    }

    /** "3 waiting: no plans to build" once that is so for most of a crew, or "". */
    private static String stuck(Role r) {
        List<Worker> wait = waiting(r.role());
        return wait.isEmpty() || wait.size() * 2 <= r.count() ? "" : Tidepool.tr("jobs.live_waiting", wait.size(), TotemScreen.reasonText(most(wait.stream().map(Worker::reason))));
    }

    private static String plural(String job) { return Tidepool.tr("jobs.plural." + job); }

    private static TownCrewsPayload.Aim aim(String at) { return crew(at).map(TownCrewsPayload.Crew::aim).orElse(new TownCrewsPayload.Aim("", 0, "", 0, 0, "")); }

    /** Whether the crew has met its goals and not picked its speciality yet. */
    private static boolean mayPick(String at) { return aim(at).goals() >= CrewGoals.FULL && aim(at).specialty().isEmpty() && !Specialty.of(at).isEmpty(); }

    // ---- where the view stands -------------------------------------------------------------------------------------------

    /** The way from the picture's middle to the viewer, that middle, and the view. */
    private record Look(double[] dir, double[] middle, CampShots.Shot shot) {}

    private final Map<String, Look> looks = new HashMap<>();

    private BlockPos hall() { return TownTabs.hall() == null ? totem.pos() : TownTabs.hall(); }

    private boolean loaded(Home q) { return CampView.here(q.place().middle()) && CampView.here(q.place().door()); }

    /** The House the picture is about, or none for the friends and other groups, who stand before whichever looks best. */
    private String scene(boolean street) { return !street ? "" : to != null ? to : !choosing && group == Group.HOUSE ? plot : ""; }

    private Look look(double size) {
        String key = street() + scene(street()) + "#" + (street() ? shown().size() : 0) + "#" + town.homes().size();
        return looks.computeIfAbsent(key, z -> street() ? inStreet(size) : above());
    }

    private Look inStreet(double size) {
        String one = scene(true);
        List<Home> tried = town.homes().stream().filter(q -> one.isEmpty() || q.plot().equals(one)).filter(this::loaded)
                .sorted(Comparator.comparingDouble(q -> q.place().door().distSqr(hall()))).limit(TRIED).toList();
        Look best = null;
        double most = Double.NEGATIVE_INFINITY, out = CampShots.STREET + 1.7 * (Math.clamp(size, 1, 3) - 1);
        for (int i = 0; i < Math.max(1, tried.size()); i++) {
            boolean bare = tried.isEmpty(); // no House to stand before: by the Totem
            double[] at = bare ? foot() : bottom(tried.get(i).place().door()), in = bare ? at : bottom(tried.get(i).place().middle());
            double[] front = CampShots.dir(in[0], in[2], at[0], at[2], minecraft.player.getYRot());
            for (int eighths : bare ? new int[]{0, 1, -1, 2, -2, 3, -3, 4} : new int[]{0, 1, -1}) {
                double[] dir = CampShots.turned(front, eighths), middle = CampShots.spot(at, dir, out, 0);
                List<Vec3> see = new ArrayList<>();
                for (double[] a : CampShots.rows(middle, dir, Math.max(1, shown().size()), size))
                    for (double up : new double[]{0.4, 0.85}) see.add(CampView.free(a, dir).add(0, Math.clamp(size, 0.8, 3) * up, 0));
                if (!bare) for (double up : new double[]{1, 2.5}) see.add(CampView.floor(at).add(0, up, 0));
                Look found = best(CampShots.street(middle, dir, size), CampShots.STREET_LIFTS, see, dir, middle, eighths);
                double good = score - 0.02 * i;
                if (good > most) {
                    most = good;
                    best = found;
                }
            }
        }
        return best;
    }

    private Look above() {
        double[] middle = bottom(hall());
        double far = 12;
        List<Vec3> see = new ArrayList<>();
        for (Home q : town.homes()) {
            double off = Math.sqrt(q.place().middle().distSqr(hall()));
            if (off > 40 || !loaded(q)) continue;
            far = Math.max(far, off + 4);
            see.add(CampView.floor(bottom(q.place().door())).add(0, 1, 0));
        }
        for (int x = -8; x <= 8; x += 4) for (int z = -8; z <= 8; z += 4) see.add(CampView.floor(new double[]{middle[0] + x, middle[1], middle[2] + z}).add(0, 0.8, 0));
        double[] first = CampShots.dir(0, 0, 0, 0, minecraft.player.getYRot());
        Look best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (int eighths : new int[]{0, 1, -1, 2, -2, 3, -3, 4}) {
            double[] dir = CampShots.turned(first, eighths);
            Look found = best(CampShots.over(middle, dir, far), CampShots.STREET_LIFTS, see, dir, middle, eighths);
            if (score > most) {
                most = score;
                best = found;
            }
        }
        return best;
    }

    /** How good the view {@link #best} found last is. */
    private double score;

    /** The height, or nearer place, from which a view shows most. */
    private Look best(CampShots.Shot low, double[] lifts, List<Vec3> see, double[] dir, double[] middle, int eighths) {
        CampShots.Shot found = low;
        score = Double.NEGATIVE_INFINITY;
        for (double lift : lifts) {
            CampShots.Shot whole = CampShots.lifted(low, lift);
            for (CampShots.Shot s : new CampShots.Shot[]{whole, CampView.fit(whole)}) {
                double good = CampView.shows(s, see) - CampShots.trouble(eighths, lift, 0) - (s == whole ? 0 : 0.1);
                if (good > score) {
                    score = good;
                    found = s;
                }
            }
        }
        return new Look(dir, middle, found);
    }

    @Override
    void gather() {
        about = null;
        List<Worker> who = street() ? shown() : List.of();
        double size = who.stream().mapToDouble(k -> size(body(k))).average().orElse(1.2);
        Look look = look(size);
        CampView.to(look.shot());
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        Set<Integer> out = new HashSet<>();
        if (street()) bodies().values().forEach(c -> out.add(c.getId()));
        List<double[]> at = CampShots.rows(look.middle(), look.dir(), who.size(), size);
        for (int i = 0; i < who.size(); i++) {
            CreatureEntity c = body(who.get(i));
            stand(cast, now, who.get(i).id().toString(), c, CampView.free(at.get(i), look.dir()), look.shot().eye(), c.getScale() * c.getAgeScale());
        }
        cast(cast, now, out, look.shot().eye());
        CampView.ghost(List.of());
    }

    // ---- the buttons -----------------------------------------------------------------------------------------------------

    @Override
    int tiles() { return street() ? 0 : tabs().roles().size(); }

    @Override
    void buttons() {
        about = null;
        townWords(work ? HallDoors.JOBS : HallDoors.CITIZENS);
        moreRows = List.of();
        if (choosing) leaderButtons();
        else if (work) workButtons();
        else if (to != null) movingButtons();
        else peopleButtons();
    }

    /** Words at the top right, the last one furthest right. */
    private void top(List<FinePress> all) {
        double x = w - EDGE, wide = all.stream().mapToInt(b -> b.wide() + 12).sum();
        double y = EDGE + font.width(Tidepool.title(pageTitle())) + wide > x ? 61 : 9; // under the page's own lines in a narrow window
        for (int i = all.size() - 1; i >= 0; i--) {
            FinePress b = addRenderableWidget(all.get(i));
            x -= b.wide();
            b.at(x, y);
            x -= 12;
        }
    }

    private String pageTitle() {
        if (work) return TownTabs.pageLabel(HallDoors.JOBS);
        return home(to != null ? to : group == Group.HOUSE ? plot : "").map(TownLifeScreen::title).orElseGet(() -> TownTabs.pageLabel(HallDoors.CITIZENS));
    }

    private void show(Group to) {
        group = to;
        member = null;
        people = 0;
        rebuildWidgets();
    }

    private void visit(String at) {
        plot = at;
        show(Group.HOUSE);
    }

    private FinePress groupWord(Group g, String text) { return FinePress.word(text, () -> show(g)).on(() -> group == g); }

    /** The rest of a group too large for the street. */
    private void morePeople(List<FinePress> into) {
        int n = pages();
        if (n > 1) into.add(FinePress.word(tr("more_people", Math.floorMod(people, n) + 1, n), () -> { people++; rebuildWidgets(); }));
    }

    private void peopleButtons() {
        if (group == Group.HOUSE && home(plot).isEmpty() || group != Group.FRIENDS && group != Group.HOUSE && of(group).isEmpty()) group = Group.FRIENDS;
        List<FinePress> groups = new ArrayList<>();
        int camp = of(Group.CAMP).size(), free = of(Group.NO_JOB).size(), hurt = of(Group.HURT).size();
        if (hurt > 0) groups.add(groupWord(Group.HURT, tr("hurt", hurt)));
        if (free > 0) groups.add(groupWord(Group.NO_JOB, tr("no_job", free)));
        if (camp > 0 && !town.homes().isEmpty()) groups.add(groupWord(Group.CAMP, tr("no_house", camp)));
        if (!town.homes().isEmpty()) groups.add(FinePress.word(tr("houses"), () -> visit(home(plot).map(Home::plot).orElse(town.homes().get(0).plot()))).on(() -> group == Group.HOUSE));
        if (!groups.isEmpty()) groups.add(groupWord(Group.FRIENDS, tr("friends")));
        top(groups);

        boolean may = tabs().command();
        Worker k = picked();
        List<FinePress> high = new ArrayList<>(), low = new ArrayList<>();
        morePeople(high);
        if (group == Group.HOUSE && town.homes().size() > 1) {
            high.add(tip(FinePress.word("<", () -> visit(beside(-1))), Component.literal(tr("house_before"))));
            high.add(tip(FinePress.word(">", () -> visit(beside(1))), Component.literal(tr("house_after"))));
        }
        if (k == null && group == Group.HOUSE) {
            boolean lived = home(plot).filter(q -> !q.living().isEmpty()).isPresent();
            if (may && lived) {
                mover = null;
                if (!open().isEmpty()) low.add(tip(FinePress.word(tr("swap"), () -> startMoving(null)), Component.translatable("primordia.ui.house.move_tip")));
                low.addAll(callAndFind(HOME + plot));
            }
        } else {
            if (group == Group.FRIENDS) {
                high.add(FinePress.word(Tidepool.tr("people.bring"), () -> TownTabs.go(HallDoors.NEST)));
                FinePress hatch = tip(FinePress.word(Tidepool.tr("tribe.hatch"), () -> send(TotemActionPayload.HATCH, "")), Component.literal(totem.refusal().isEmpty()
                        ? Tidepool.tr("tribe_camp.egg", totem.hatchFood(), totem.hatchDna(), ClientState.dna()) : totem.refusal()));
                hatch.active = totem.refusal().isEmpty();
                high.add(hatch);
            }
            if (k != null) {
                if (may && !town.homes().isEmpty()) low.add(FinePress.word(tr("move"), () -> startMoving(k.id())));
                if (may && k.here()) low.addAll(callAndFind(k.id().toString()));
                low.add(FinePress.gold(Tidepool.tr("tribe_camp.meet", Tidepool.fit(font, k.name(), 70)), () -> CampScreen.meet(totem, k.id())));
            }
        }
        end(0, high);
        end(1, low);
    }

    /** The House {@code by} places on from the one looked at. */
    private static String beside(int by) {
        List<String> all = town.homes().stream().map(Home::plot).toList();
        return all.get(Math.floorMod(all.indexOf(plot) + by, all.size()));
    }

    /** Orders that are watched in the world, so the screen closes. */
    private List<FinePress> callAndFind(String who) {
        return List.of(tip(FinePress.word(Tidepool.tr("people.call"), () -> away(TotemActionPayload.CALL, who)), Component.translatable("primordia.ui.people.call_tip")),
                tip(FinePress.word(Tidepool.tr("people.find"), () -> away(TotemActionPayload.FIND, who)), Component.translatable("primordia.ui.people.find_tip")));
    }

    private void away(int action, String who) {
        send(action, who);
        onClose();
    }

    private void movingButtons() {
        if (open().stream().noneMatch(q -> q.plot().equals(to))) { // it was filled or lost meanwhile
            to = null;
            peopleButtons();
            return;
        }
        end(0, tip(FinePress.word("<", () -> toNext(-1)), Component.literal(tr("house_before"))), tip(FinePress.word(">", () -> toNext(1)), Component.literal(tr("house_after"))));
        end(1, FinePress.word(Tidepool.tr("tribe_camp.cancel"), () -> { to = null; rebuildWidgets(); }), FinePress.gold(tr(mover == null ? "swap_here" : "live_here"), this::move));
    }

    private void leaderButtons() {
        Role r = role();
        if (r == null) return;
        List<FinePress> high = new ArrayList<>(), low = new ArrayList<>();
        morePeople(high);
        low.add(FinePress.word(Tidepool.tr("tribe_camp.cancel"), () -> choose(false)));
        if (leader(r.role()).isPresent()) low.add(FinePress.word(Tidepool.tr("crews.nobody"), () -> lead("")));
        Worker k = picked();
        if (k != null) low.add(FinePress.gold(tr("let_lead", Tidepool.fit(font, k.name(), 70)), () -> lead(k.id().toString())));
        end(0, high);
        end(1, low);
    }

    private void choose(boolean on) {
        choosing = on;
        more = false;
        people = 0;
        Role r = role();
        next = on && r != null ? leader(r.role()).orElse(null) : null;
        rebuildWidgets();
    }

    private void lead(String who) {
        send(TotemActionPayload.LEAD, CrewShares.group(job) + "|" + who);
        choose(false);
    }

    private double blocksX;

    private void workButtons() {
        Role r = role();
        if (r == null) return;
        job = r.role();
        if (!tabs().command()) return;
        List<FinePress> top = new ArrayList<>();
        long free = tabs().workers().stream().filter(TownLifeScreen::idle).count();
        if (free > 0) top.add(FinePress.word(Tidepool.tr("crews.put_to_work", free), () -> send(TotemActionPayload.PUT_TO_WORK, "")));
        top.add(tip(FinePress.word(tr(tabs().auto() ? "auto_on" : "auto_off"), () -> send(TotemActionPayload.AUTO, tabs().auto() ? "off" : "on")), Component.translatable("primordia.ui.crews.auto_tip")));
        top(top);
        if (!r.unlocked()) return;

        int share = crew(job).map(TownCrewsPayload.Crew::share).orElse(0);
        FinePress less = addRenderableWidget(FinePress.word("-", () -> send(TotemActionPayload.SHARE, job + ":" + (share - 1)))), plus = addRenderableWidget(FinePress.word("+", () -> send(TotemActionPayload.SHARE, job + ":" + (share + 1))));
        less.active = share > 0;
        plus.active = share < CrewShares.MAX;
        double x = w - EDGE - plus.wide();
        plus.at(x, factsY());
        blocksX = x -= CrewShares.MAX * BLOCK + 5;
        less.at(x -= less.wide() + 6, factsY());
        room[0] = x - 8;

        boolean led = leader(job).isPresent();
        FinePress lead = FinePress.gold(Tidepool.tr(led ? "crews.change" : "crews.choose"), () -> choose(true));
        lead.active = led || !candidates().isEmpty();
        if (!lead.active) tip(lead, Component.translatable("primordia.ui.crews.no_friends"));
        FinePress call = tip(FinePress.word(tr("call"), () -> away(TotemActionPayload.CALL, job)), Component.translatable("primordia.ui.people.call_tip"));
        call.active = r.count() > 0;
        end(1, tip(FinePress.word(tr("more"), () -> { more = !more; rebuildWidgets(); }).on(() -> more), Component.literal(tr(mayPick(job) ? "more_ready" : "more_tip"))), call, lead);
        if (more) moreButtons(r);
    }

    private static final int BLOCK = 11, ROW = 15;

    /** One line of what shows under "More": what it says, and the buttons at its end. */
    private record Row(String text, int colour, List<FinePress> buttons) {}

    private List<Row> moreRows = List.of();

    private double moreWide() { return Math.min(w - 2 * EDGE, 400); }

    private double moreY(int i) { return Math.min(wordsY(), factsY()) - 10 - (moreRows.size() - i) * ROW; }

    private void moreButtons(Role r) {
        List<Row> rows = new ArrayList<>();
        var a = aim(job);
        if (!a.state().isEmpty()) {
            String what = a.building().isEmpty() ? Tidepool.tr("crews.goal_of." + job, a.target()) : Tidepool.tr("crews.goal_of.builder", a.building());
            rows.add(new Row(a.state().equals("set") && a.target() == 0 ? Tidepool.tr("crews.goal_state.raising", a.building()) : Tidepool.tr("crews.goal_state." + a.state(), what, a.got()), a.state().equals("met") ? GOOD : WHITE,
                    a.state().equals("open") ? List.of(tip(FinePress.word(tr("set_goal"), () -> send(TotemActionPayload.GOAL, job)), Component.translatable("primordia.ui.crews.goal_tip"))) : List.of()));
        }
        if (!Specialty.of(job).isEmpty()) {
            List<FinePress> two = new ArrayList<>();
            if (mayPick(job)) for (Specialty s : Specialty.of(job))
                two.add(tip(FinePress.word(Tidepool.tr("crews.special." + s.id()), () -> send(TotemActionPayload.SPECIALTY, s.id())), Component.translatable("primordia.ui.crews.special_does." + s.id())));
            rows.add(new Row(!a.specialty().isEmpty() ? Tidepool.tr("crews.special." + a.specialty()) + ". " + Tidepool.tr("crews.special_does." + a.specialty())
                    : mayPick(job) ? Tidepool.tr("crews.special_pick") : Tidepool.tr("crews.special_count", a.goals(), CrewGoals.FULL), mayPick(job) ? GOLD : SOFT, two));
        }
        // A number of the player's own, held whatever the share says.
        boolean held = !tabs().auto() || r.locked();
        List<FinePress> number = new ArrayList<>();
        if (tabs().auto() && r.locked()) number.add(FinePress.word(Tidepool.tr("crews.let_go"), () -> send(TotemActionPayload.UNLOCK_JOB, job)));
        FinePress fewer = FinePress.word("-", () -> send(TotemActionPayload.ROLE, job + ":" + (r.target() - 1)));
        fewer.active = r.target() > 0;
        number.add(fewer);
        number.add(FinePress.word("+", () -> send(TotemActionPayload.ROLE, job + ":" + (r.target() + 1))));
        rows.add(new Row(Tidepool.tr(held ? "crews.held" : "crews.by_share", r.target()), WHITE, number));
        Weapon.parse(r.weapon()).ifPresent(q -> {
            String after = Weapon.values()[(q.ordinal() + 1) % Weapon.values().length].id();
            rows.add(new Row(Tidepool.tr("jobs.weapon", Component.translatable("primordia.msg.tribe.tools.weapon." + q.id()).getString()), WHITE, List.of(tip(FinePress.word(tr("change"), () -> send(TotemActionPayload.WEAPON, job + "|" + after)),
                    Component.translatable("primordia.ui.jobs.weapon_tip." + q.id())))));
        });
        if (totem.chief()) rows.add(new Row(tr("dna", ClientState.dna()), SOFT, List.of(mastery(r), training())));
        moreRows = rows;
        for (int i = 0; i < rows.size(); i++) {
            double x = EDGE + moreWide() - 6;
            for (int n = rows.get(i).buttons().size() - 1; n >= 0; n--) {
                FinePress b = addRenderableWidget(rows.get(i).buttons().get(n));
                b.at(x -= b.wide(), moreY(i));
                x -= 9;
            }
        }
    }

    // ---- what is chosen --------------------------------------------------------------------------------------------------

    @Override
    List<String> ids() { return street() ? about().stream().map(k -> KIN + k.id()).toList() : tabs().roles().stream().map(Role::role).toList(); }

    @Override
    String chosen() {
        if (street()) return picked() == null ? "" : KIN + picked().id();
        return role() == null ? "" : role().role();
    }

    @Override
    void press(String id) {
        Tidepool.click();
        if (id.startsWith(HOME)) {
            String at = id.substring(HOME.length());
            if (to == null) visit(at);
            else if (open().stream().anyMatch(q -> q.plot().equals(at))) {
                to = at;
                people = 0;
            }
        } else if (id.startsWith(KIN)) {
            UUID who = UUID.fromString(id.substring(KIN.length()));
            if (choosing) next = who;
            else member = who;
        } else job = id.startsWith(CREW) ? id.substring(CREW.length()) : id;
        rebuildWidgets();
    }

    @Override
    void step(int by) {
        if (to != null) {
            toNext(by);
            return;
        }
        List<String> all = ids();
        if (all.isEmpty()) return;
        int was = all.indexOf(chosen()), at = was < 0 ? 0 : Math.floorMod(was + by, all.size());
        if (street()) people = at / PER_PAGE;
        press(all.get(at));
    }

    // ---- drawing ---------------------------------------------------------------------------------------------------------

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        if (choosing) drawLeaders(f);
        else if (work) drawWork(f, pt, hot);
        else drawPeople(f, hot);
    }

    /** "2 on their way", or why nobody comes, and how many places are taken. */
    private String coming() {
        TownCrewsPayload.Next n = town.next();
        String comes = n.waiting() > 0 ? Tidepool.tr("folk.waiting", n.waiting()) : !n.stop().isEmpty() ? Tidepool.tr("folk.nobody." + n.stop()) : Tidepool.tr(n.dawn() == 1 ? "folk.dawn_one" : "folk.dawn", n.dawn());
        return Tidepool.tr("people.room", totem.population(), totem.cap()) + ". " + comes;
    }

    private void drawPeople(Fine f, @Nullable String hot) {
        Home at = home(to != null ? to : group == Group.HOUSE ? plot : "").orElse(null);
        double y = head(f, pageTitle());
        int friends = friends().size(), all = tabs().workers().size();
        if (at == null) {
            line(f, friends == 0 ? tr("no_friends", all) : tr(friends == 1 ? "one_friend" : "friends_and", friends, all - friends), EDGE, y, w * 0.8, SOFT);
            line(f, coming(), EDGE, y + 12, w * 0.8, town.next().stop().isEmpty() ? SOFT : BAD);
            List<String> gone = friends().stream().filter(k -> !k.here()).map(Worker::name).toList();
            if (group == Group.FRIENDS && !gone.isEmpty()) line(f, Tidepool.tr("tribe_camp.away", String.join(", ", gone)), EDGE, y + 24, w * 0.8, SOFT);
        } else {
            int up = at.quality().next();
            line(f, Tidepool.tr("people.lives", at.living().size(), at.places()) + ". " + (up > 0 ? Tidepool.tr("house.level", at.quality().level(), up) : Tidepool.tr("house.level.best", at.quality().level())), EDGE, y, w * 0.8, SOFT);
            line(f, at.comfortable() ? Tidepool.tr("house.comfort." + at.quality().comfort()) : Tidepool.tr("house.plain"), EDGE, y + 12, w * 0.8, at.comfortable() ? GOOD : SOFT);
        }
        houses(at);
        Worker on = to == null ? picked() : null;
        for (Standing s : standing) {
            Worker k = worker(UUID.fromString(s.id()));
            if (k == null) continue;
            boolean me = on != null && k.id().equals(on.id()), over = (KIN + s.id()).equals(hot);
            // Only who is picked has its name; the others say no more than what is wrong with them.
            String says = me || over ? k.name() : hurt(k) ? tr("is_hurt") : idle(k) ? tr("has_no_job") : "";
            Vec3 top = s.feet().add(0, s.tall() + 0.45, 0);
            body(s, KIN + s.id());
            if (!says.isEmpty()) tag(top, says, me ? GOLD : hurt(k) ? BAD : WHITE, over ? TotemScreen.activityText(k) : "", k.reason().isEmpty() ? SOFT : BAD, me, KIN + s.id());
        }
        if (to != null) {
            Worker who = movingOne();
            facts(f, who == null ? tr("swap_with", home(plot).map(TownLifeScreen::title).orElse("")) : tr("where", who.name()), WHITE, at == null ? "" : title(at) + ". " + Tidepool.tr("people.lives", at.living().size(), at.places()) + ".", GOLD);
        } else if (on != null) facts(f, on.name() + (on.weapon().isEmpty() ? "" : ", " + on.weapon()), GOLD, says(on), hurt(on) || !on.reason().isEmpty() ? BAD : SOFT);
        else if (at != null) facts(f, at.living().isEmpty() ? Tidepool.tr("house.empty") : tr("pick_one"), WHITE, "", SOFT);
        else facts(f, town.homes().isEmpty() ? Tidepool.tr("people.no_houses") : Tidepool.tr("people.none"), WHITE, "", SOFT);
    }

    /** The names over the Houses in sight, low on the roof so that they stay in the picture. */
    private void houses(@Nullable Home on) {
        for (Home q : town.homes()) {
            if (!loaded(q)) continue;
            BlockPos m = q.place().middle();
            double top = Math.min(minecraft.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, m.getX(), m.getZ()), m.getY() + 5) + 0.3;
            boolean me = on != null && q.plot().equals(on.plot());
            tag(new Vec3(m.getX() + 0.5, top, m.getZ() + 0.5), title(q), me ? GOLD : SOFT, Tidepool.tr("tribe_camp.of", q.living().size(), q.places()), q.free() > 0 ? GOOD : WHITE, false, HOME + q.plot());
        }
    }

    /** "Leads the Builders, lives in Fern House", or what it does where it leads nobody. */
    private static String says(Worker k) {
        String does = town.crews().stream().filter(c -> c.leader().filter(k.id()::equals).isPresent()).findFirst().map(c -> Tidepool.tr("people.leads", plural(c.job())))
                .orElseGet(() -> k.job().isEmpty() || idle(k) || !k.reason().isEmpty() ? TotemScreen.activityText(k) : TotemScreen.jobName(k.job()) + ", " + TotemScreen.activityText(k).toLowerCase(Locale.ROOT));
        return homeOf(k.id()).map(q -> Tidepool.tr("people.lives_in", does, title(q))).orElseGet(() -> Tidepool.tr("people.no_home", does));
    }

    private void drawLeaders(Fine f) {
        Role r = role();
        if (r == null) return;
        double y = head(f, tr("who_leads", plural(r.role())));
        line(f, Tidepool.tr("crews.why_leader"), EDGE, y, w * 0.8, SOFT);
        Worker on = picked();
        for (Standing s : standing) {
            Worker k = worker(UUID.fromString(s.id()));
            if (k == null) continue;
            boolean me = on != null && k.id().equals(on.id());
            body(s, KIN + s.id());
            tag(s.feet().add(0, s.tall() + 0.45, 0), k.name(), me ? GOLD : WHITE, "★".repeat(marks(r.role(), skill(k, r.role()))), GOLD, me, KIN + s.id());
        }
        if (on == null) facts(f, Tidepool.tr("crews.no_friends"), WHITE, "", SOFT);
        else facts(f, on.name(), GOLD, tr("skill" + marks(r.role(), skill(on, r.role()))), SOFT);
    }

    private void drawWork(Fine f, float pt, @Nullable String hot) {
        double y = head(f, pageTitle());
        long free = tabs().workers().stream().filter(TownLifeScreen::idle).count();
        line(f, free == 0 ? tr("all_work", tabs().workers().size()) : tr("at_work", tabs().workers().size() - free, free), EDGE, y, w * 0.8, SOFT);
        var n = tabs().needs();
        if (!n.pulling().isEmpty()) line(f, Tidepool.tr("jobs.pulling." + n.pulling(), n.hands()), EDGE, y += 12, w * 0.8, BAD);
        if (!tabs().command()) line(f, Tidepool.tr("tribe.no_command"), EDGE, y + 12, w * 0.8, SOFT);
        Role r = role();
        if (!more) for (Role q : tabs().roles()) crewTag(q, q == r, (CREW + q.role()).equals(hot), pt);
        for (int i = 0; i < tabs().roles().size(); i++) jobTile(f, i, tabs().roles().get(i), tabs().roles().get(i) == r);
        if (r == null) return;
        String today = r.today() > 0 ? "  " + TotemScreen.today(r) : "";
        String title = plural(r.role()) + (r.mastery() > 0 ? " " + "★".repeat(r.mastery()) : "") + today;
        if (!r.unlocked()) {
            facts(f, title, GOLD, r.hint(), SOFT);
            return;
        }
        String stuck = stuck(r);
        facts(f, title, GOLD, stuck.isEmpty() ? led(r) : stuck, stuck.isEmpty() ? SOFT : BAD);
        if (!tabs().command()) return;
        shares(f, r);
        if (!more) return;
        f.box(EDGE - 4, moreY(0) - 5, moreWide() + 8, moreRows.size() * ROW + 6, 0xD0160F0B);
        for (int i = 0; i < moreRows.size(); i++) {
            Row q = moreRows.get(i);
            line(f, q.text(), EDGE + 2, moreY(i), moreWide() - 14 - q.buttons().stream().mapToInt(b -> b.wide() + 9).sum(), q.colour());
        }
    }

    /** Who leads a crew and what that brings. */
    private static String led(Role r) {
        var c = crew(r.role());
        Worker who = worker(leader(r.role()).orElse(null));
        if (who == null) return tr("nobody_leads");
        int bonus = c.map(TownCrewsPayload.Crew::bonus).orElse(0);
        if (bonus <= 0) return tr("leads_away", who.name());
        return tr(c.filter(TownCrewsPayload.Crew::better).isPresent() ? "leads_goal" : "leads", who.name(), bonus);
    }

    /** The crew's share of the town in blocks, between their - and +. They are grey while the player holds a number. */
    private void shares(Fine f, Role r) {
        int share = crew(r.role()).map(TownCrewsPayload.Crew::share).orElse(0);
        boolean held = r.locked() || !tabs().auto();
        for (int i = 0; i < CrewShares.MAX; i++) f.box(blocksX + i * BLOCK, factsY() + 1, BLOCK - 2, 6, i >= share ? 0xFF4A3A28 : held ? 0xFF8F836A : GOLD);
        String label = held ? Tidepool.tr("crews.held", r.target()) : tr("share");
        double lx = room[0] - font.width(label);
        String title = plural(r.role());
        if (lx > factsX() + font.width(title) + 90) f.say(Component.literal(label), lx, factsY(), SOFT, 0);
    }

    /** A crew's name and number, over the one of it in sight who is nearest the middle of them all. */
    private void crewTag(Role q, boolean on, boolean over, float pt) {
        if (q.count() == 0) return;
        for (Worker k : at(q.role())) if (bodies().get(k.id()) != null) body(bodies().get(k.id()), pt, CREW + q.role());
        List<Vec3> seen = at(q.role()).stream().map(k -> bodies().get(k.id())).filter(Objects::nonNull).map(c -> CampView.where(c, pt).add(0, c.getBbHeight() + 0.5, 0)).filter(v -> {
            double[] s = CampView.on(v);
            return s != null && s[0] > 0 && s[0] < 1 && s[1] > 0 && s[1] < 1;
        }).toList();
        if (seen.isEmpty()) return;
        Vec3 sum = seen.stream().reduce(Vec3.ZERO, Vec3::add).scale(1.0 / seen.size());
        Vec3 at = seen.stream().min(Comparator.comparingDouble(v -> v.distanceToSqr(sum))).orElseThrow();
        String stuck = stuck(q), doing = most(at(q.role()).stream().map(Worker::task));
        tag(at, (q.count() == 1 ? TotemScreen.jobName(q.role()) : plural(q.role())) + " " + q.count(), on ? GOLD : WHITE,
                !stuck.isEmpty() ? stuck : (on || over) && !doing.isEmpty() ? Tidepool.tr("jobs.task." + doing) : "", stuck.isEmpty() ? SOFT : BAD, on, CREW + q.role());
    }

    // ---- for the pictures ------------------------------------------------------------------------------------------------

    /** Presses the {@code n}th of what can be stepped through. */
    void pressNth(int n) { if (n < ids().size()) press(ids().get(n)); }

    /** Goes to the first House that somebody lives in. */
    void visitFirst() { town.homes().stream().filter(q -> !q.living().isEmpty()).findFirst().ifPresent(q -> visit(q.plot())); }
}
