package dev.primordia.core.battle;

import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.FieldSize;
import dev.primordia.core.field.FieldWork;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;

/**
 * Two armies on a battlefield and the three minds that fight it: a {@link Commander} with a plan, groups that find their own part in it
 * ({@link GroupMind}), and soldiers who keep their place ({@link SoldierMind}). See docs/battle-ai.md.
 *
 * <p>It moves nobody and deals no blows. Whoever does (the game, or a simulation) sets each {@link Fighter}'s place, facing and health,
 * calls {@link #tick}, has each do what it now wants, and says what came of it with {@link #struck} and {@link #fell}. Pure.
 */
public final class Battle {
    /** Ticks a battle lasts at most. */
    public static final int LONGEST = 14_400;
    /** Ticks without a blow or a shot after which an army of which nobody holds any more has got away, wherever its last ones are. */
    private static final int QUIET = 400;
    /** Ticks a group may have been in sight at its first blows and still come as a surprise. */
    private static final int SURPRISE = 120;
    public final Ground ground;
    public final FieldSize size;
    final List<Army> armies = new ArrayList<>();
    private final List<Drill> drills = new ArrayList<>();
    private final List<GroupMind> minds = new ArrayList<>();
    private final SoldierMind soldier = new SoldierMind(this);
    private final Melee melee;
    private final Fear fear;
    private final List<Note> notes = new ArrayList<>();
    private int now, lastBlow, foundAt = -1, met = -1, nextFighter, nextGroup;
    private boolean begun, over;
    private Army won;

    /** Something worth telling: a plan changed, a group broke. */
    public record Note(int tick, Army army, Group group, String kind, String text) {}

    public Battle(Ground ground, FieldSize size, long seed) {
        this.ground = ground;
        this.size = size;
        melee = new Melee(Melee.Pace.FIELD, new SplittableRandom(seed ^ 0x3e1ee));
        fear = new Fear(this, new SplittableRandom(seed ^ 0xfea4));
    }

    // ---- setting up --------------------------------------------------------------------------------------------

    /** Brings a side. The first to come is side 0. */
    public Army army(FieldSide home, boolean attacks, Plan.Nature nature) {
        return army(home, attacks, nature, false);
    }

    /** A side whose creatures each go for whoever is nearest, with no groups or plan: how they fought before. For comparing. */
    public Army mob(FieldSide home) {
        return army(home, true, Plan.Nature.RAIDERS, true);
    }

    private Army army(FieldSide home, boolean attacks, Plan.Nature nature, boolean mob) {
        if (armies.size() == 2) throw new IllegalStateException("A battle has two sides");
        Army a = new Army(armies.size(), home, attacks, nature, mob);
        a.commander = new Commander(this, a);
        a.sight = new Sight(a, ground, this);
        armies.add(a);
        if (armies.size() == 2) {
            armies.get(0).enemy = a;
            a.enemy = armies.get(0);
        }
        return a;
    }

    /** What a troop's body is on the field: its species' health, blow and pace a tick, how far it strikes, how wide it is and how long. */
    public record Body(double health, double damage, double speed, double reach, double wide, double deep, Breed breed) {
        public Body(double health, double damage, double speed, double reach, double wide, double deep) {
            this(health, damage, speed, reach, wide, deep, Breed.NONE);
        }

        public Body as(Breed b) {
            return new Body(health, damage, speed, reach, wide, deep, b);
        }

        public Body(double health, double damage, double speed, double reach, double wide) {
            this(health, damage, speed, reach, wide, wide);
        }
    }

    /** A group starts with more courage than anyone's, or less, for the morale of its army. Whoever joins it later does too. */
    public void hearten(Group g, double nerve) {
        g.morale = nerve;
        for (Fighter f : g.all) if (begun) Fear.begin(f, nerve);
        else f.nerve += nerve;
    }

    /** A group of so many of a troop, the first of them its captain if it has one. In the middle of a battle it comes in at its side's edge. */
    public Group group(Army a, Troop troop, int count, Body body, boolean captain) {
        Group g = new Group(nextGroup++, a, troop.role().group());
        g.body = body.wide;
        g.deep = body.deep;
        g.standing.addAll(create(g, troop, count, body, captain));
        g.pass = a.mob ? null : Passage.of(this, g, troop.role());
        if (a.mob) g.stance = Group.Stance.CHARGE;
        a.groups.add(g);
        minds.add(new GroupMind(this, g));
        drills.add(new Drill(this, g));
        if (begun) {
            for (Fighter f : g.all) Fear.begin(f, a.odds);
            enters(g, 0);
        }
        return g;
    }

    /** More of a group's own troop come in at their side's edge, and walk up to it. A group that nobody is left of forms up there again. */
    public List<Fighter> join(Group g, Troop troop, int count, Body body) {
        List<Fighter> come = create(g, troop, count, body, false);
        if (!begun) {
            for (Fighter f : come) f.nerve += g.morale;
            g.standing.addAll(come);
            return come;
        }
        for (Fighter f : come) Fear.begin(f, g.morale + g.army.odds);
        double aside = Math.max(20 - size.half(), Math.min(size.half() - 20, g.x * g.army.home.z - g.z * g.army.home.x));
        if (g.standing.isEmpty() && g.coming.isEmpty()) {
            g.standing.addAll(come);
            enters(g, aside);
        } else {
            double hx = g.army.home.x, hz = g.army.home.z;
            double[][] places = Shape.LINE.places(count, g.body, g.deep, 0);
            for (int i = 0; i < count; i++) {
                double[] at = dry(edge(hx) + hz * (aside + places[i][0]), edge(hz) - hx * (aside + places[i][0]), hz, -hx);
                Fighter f = come.get(i);
                f.x = f.lastX = f.placeX = at[0] - hx * places[i][1];
                f.z = f.lastZ = f.placeZ = at[1] - hz * places[i][1];
                f.faceX = -hx;
                f.faceZ = -hz;
            }
            g.coming.addAll(come);
            g.comeMade = -10_000;
        }
        g.broken = most(g.all, 0);
        g.army.broken = false;
        return come;
    }

    private double edge(double along) {
        return along * (size.half() - 12);
    }

    /** The nearest place to one, along a side, that somebody can stand on. */
    private double[] dry(double x, double z, double sx, double sz) {
        for (int i = 0; i < 40; i++) {
            double by = (i % 2 == 0 ? 1 : -1) * (i + 1) / 2, ax = x + sx * by, az = z + sz * by;
            if (Math.max(Math.abs(ax), Math.abs(az)) < size.half() - 2 && !ground.solid(ax, az) && !ground.deep(ax, az)) return new double[] {ax, az};
        }
        return new double[] {x, z};
    }

    /** Forms a whole group up at its side's edge. */
    private void enters(Group g, double aside) {
        double hx = g.army.home.x, hz = g.army.home.z;
        double[] at = dry(edge(hx) + hz * aside, edge(hz) - hx * aside, hz, -hx);
        drills.get(g.id).form(at[0], at[1], -hx, -hz);
    }

    /** So many new ones for a group, not in their places yet. */
    private List<Fighter> create(Group g, Troop troop, int count, Body body, boolean captain) {
        List<Fighter> made = new ArrayList<>();
        for (int i = 0; i < count; i++) made.add(one(g, troop, troop.tier(), body, captain && i == 0));
        return made;
    }

    private Fighter one(Group g, Troop troop, int tier, Body body, boolean led) {
        dev.primordia.core.anim.FightStyle.Kit kit = dev.primordia.core.anim.FightStyle.of(troop);
        Arms arms = g.army.timed ? Arms.NONE : Arms.of(kit);
        Fighter f = new Fighter(nextFighter++, g.army, troop.role(), tier, SquadTuning.now().fieldHealth() * body.health * troop.health() * (led ? 1.6 : 1), body.damage * troop.damage() * (led ? 1.3 : 1),
                body.speed * troop.role().speed(), body.reach + arms.reach(), body.wide, body.deep);
        f.group = g;
        f.breed = troop.role().has(Troop.Trait.SWIMS) ? body.breed.swimming() : body.breed;
        f.arms = arms;
        f.knows = kit.kinds();
        f.captain = led;
        f.nerve = f.heart = fear.start(f);
        g.all.add(f);
        g.army.fighters.add(f);
        return f;
    }

    /** Somebody with a name fights in a group as one of its captains, with the arms of a troop of their own tier and their own body. Before {@link #hearten} and {@link #deploy}. */
    public Fighter hero(Group g, Troop troop, int tier, Body body) {
        Fighter f = one(g, troop, tier, body, true);
        g.standing.add(f);
        return f;
    }

    /** One who leads a side: a rival leader, or a player. Friends who fight together all do, and the first of them comes first. */
    public Fighter leader(Army a, Body body) {
        Fighter f = new Fighter(nextFighter++, a, null, 5, body.health, body.damage, body.speed, body.reach, body.wide, body.deep);
        f.breed = body.breed;
        a.leaders.add(f);
        a.fighters.add(f);
        return f;
    }

    /** A player who leads is no longer there. Nobody saw them fall, so nobody loses heart. */
    public void withdraw(Fighter f) {
        if (!f.leader()) return;
        f.fallen = true;
        f.lands = false;
        f.foe = null;
        f.army.leaders.remove(f);
    }

    // ---- hour and home -------------------------------------------------------------------------------------------

    private Hour hour = Hour.DAY;

    /** What hour it is now. It may change as a battle goes on. */
    public void hour(Hour h) {
        hour = h;
    }

    public Hour hour() {
        return hour;
    }

    private boolean rains;

    /** Whether it rains or snows now: nobody flies in that. It may change as a battle goes on; who is in the air comes down as they would. */
    public void rains(boolean is) {
        rains = is;
    }

    public boolean rains() {
        return rains;
    }

    /** One has come down from the sky or up from the ground beside another. */
    void startled(Fighter who, Fighter by) {
        fear.startle(who);
    }

    /** A side fights beside its own city or town: a herd never breaks there. Before the first tick. */
    public void atHome(Army a) {
        a.defendsHome = true;
    }

    /** How far somebody sees beside what it does in its own hours. */
    double sight(Fighter f) {
        return f.breed.nightEyes() ? 1 : 1 - (1 - BreedTuning.now(BreedTuning.Key.SIGHT_OFF)) * hour.off(f.breed.waking());
    }

    /** How far its shots go astray: by its skill, and by the hour. */
    public double strays(Fighter f) {
        return Skill.strays(f.tier) * (f.breed.nightEyes() ? 1 : 1 + BreedTuning.now(BreedTuning.Key.STRAYS_OFF) * hour.off(f.breed.waking()));
    }

    /** What the ground leaves of its pace. */
    public double pace(Fighter f) {
        return f.aloft || f.under ? 1 : ground.pace(f.x, f.z, f.breed, f.bulk());
    }

    /** What mud alone leaves of it: the game's own water slows whoever it slows. */
    public double sinks(Fighter f) {
        return f.aloft || f.under ? 1 : ground.sinks(f.x, f.z, f.breed, f.bulk());
    }

    private void vigour(Fighter f) {
        f.vigour = (f.worn ? BreedTuning.now(BreedTuning.Key.TANK_WORN) : 1) * (f.breed.known() && !f.breed.swims() && ground.wet(f.x, f.z) ? BreedTuning.now(BreedTuning.Key.WADES) : f.has(Troop.Trait.SWIMS) && ground.wet(f.x, f.z) ? BreedTuning.now(BreedTuning.Key.SWIM_STRIKES) : 1);
    }

    /** Forms both sides up in their zones. Fighters' places say where to make their creatures. */
    public void deploy() {
        for (Army a : armies) {
            double fx = -a.home.x, fz = -a.home.z, out = size.between / 2.0 + 8;
            a.commander.frontX = a.home.x * out;
            a.commander.frontZ = a.home.z * out;
            // Line in the middle, shooters behind it, the rest behind and to the sides, all within the zone.
            double[] across = new double[3];
            List<List<Group>> rows = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
            for (Group g : a.groups) rows.get(a.line(g) ? 0 : g.fast() ? 2 : 1).add(g);
            for (int r = 0; r < 3; r++) {
                for (Group g : rows.get(r)) across[r] += g.shape.width(g.count(), g.body) + 4;
                double at = across[r] / 2;
                for (Group g : rows.get(r)) {
                    double w = g.shape.width(g.count(), g.body) + 4, left = at - w / 2, back = r * 8;
                    if (r == 2) left += Math.signum(left) * 12;
                    at -= w;
                    drills.get(g.id).form(a.home.x * (out + back) + fz * left, a.home.z * (out + back) - fx * left, fx, fz);
                }
            }
            for (int i = 0; i < a.leaders.size(); i++) {
                Fighter l = a.leaders.get(i);
                double aside = (i + 1) / 2 * 3 * (i % 2 == 0 ? 1 : -1);
                l.x = l.lastX = a.home.x * (out + 13) + fz * aside;
                l.z = l.lastZ = a.home.z * (out + 13) - fx * aside;
                l.faceX = fx;
                l.faceZ = fz;
            }
        }
    }

    // ---- works -------------------------------------------------------------------------------------------------

    /** The works that stand, and how many chargers each still stops. */
    private final java.util.Map<FieldWork, Integer> works = new java.util.LinkedHashMap<>();
    /** Those that broke since they were last asked for. */
    private final List<FieldWork> broken = new ArrayList<>();

    /** A work is there when the battle begins. */
    public void lay(FieldWork w) {
        if (works.putIfAbsent(w, FieldWork.STOPS) == null) ground.lay(w, true);
    }

    /** The works that stand. */
    public java.util.Set<FieldWork> works() {
        return works.keySet();
    }

    /** Those that have broken since this was last asked. */
    public List<FieldWork> brokenWorks() {
        if (broken.isEmpty()) return List.of();
        List<FieldWork> out = List.copyOf(broken);
        broken.clear();
        return out;
    }

    /** The work of the other side's that a body is about to run onto, or null. */
    private FieldWork stakesBefore(Fighter f, double dx, double dz) {
        double far = f.deep / 2 + 0.4, x = f.x + dx * far, z = f.z + dz * far;
        if (!ground.staked(x, z)) return null;
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        for (FieldWork w : works.keySet()) if (w.kind() == FieldWork.Kind.STAKES && w.side() != f.army.home)
            for (int i = 0; i < FieldWork.LONG; i++) if (w.x(i) == bx && w.z(i) == bz) return w;
        return null;
    }

    /** Whether a body stands among the other side's stakes, which it can only wade through ({@link FieldWork#WADES}). */
    public boolean wades(Fighter f) {
        if (works.isEmpty() || f.aloft || f.under || !ground.staked(f.x, f.z)) return false;
        int bx = (int) Math.floor(f.x), bz = (int) Math.floor(f.z);
        for (FieldWork w : works.keySet()) if (w.side() != f.army.home) for (int i = 0; i < FieldWork.LONG; i++) if (w.x(i) == bx && w.z(i) == bz) return true;
        return false;
    }

    /** Whoever charges onto the other side's stakes goes down there. Their own know the gaps. */
    void stakes(Fighter f) {
        f.staked = 0;
        if (works.isEmpty() || f.run < Blows.RUN_LEAST || !f.has(Troop.Trait.FAST)) return;
        FieldWork w = stakesBefore(f, f.goX, f.goZ);
        if (w == null) return;
        f.run = 0;
        f.landsAt = -1;
        f.lands = false;
        f.staked = FieldWork.HURTS;
        lastBlow = now;
        int left = works.get(w) - 1;
        if (left > 0) works.put(w, left);
        else {
            works.remove(w);
            ground.lay(w, false);
            broken.add(w);
        }
    }

    // ---- fighting ----------------------------------------------------------------------------------------------

    /** One tick: afterwards every fighter who is up says what it wants. */
    public void tick() {
        if (over) return;
        if (!begun) {
            if (armies.size() != 2) throw new IllegalStateException("A battle has two sides");
            begun = true;
            for (Army a : armies) for (Group g : a.groups) g.middle();
            fear.begin();
        }
        now++;
        if (now % 10 == 1) for (Army a : armies) a.sight.look(now);
        for (Army a : armies) a.fire(now);
        for (Army a : armies) if (!a.mob) a.commander.tick(now);
        for (Army a : armies) for (Group g : a.groups) {
            arrive(g);
            g.middle();
            if (g.surprises < 0 && g.engaged(now)) g.surprises = now - a.enemy.sight.of(g).since <= SURPRISE ? now + (int) (20 * BreedTuning.now(BreedTuning.Key.STALKER_LASTS)) : 0;
            if (a.mob) continue;
            if (g.pass != null && g.pass.going()) {
                g.pass.tick(now);
                continue;
            }
            minds.get(g.id).tick(now);
            drills.get(g.id).tick(now);
        }
        if (now % 5 == 0) {
            for (Army a : armies) for (Fighter f : a.fighters) f.foes = 0;
            for (Army a : armies) for (Fighter f : a.fighters) if (f.up() && f.foe != null && !f.shoots) f.foe.foes++;
        }
        for (Army a : armies) for (Fighter f : a.fighters) if (f.up() && !f.played) {
            if (now % 5 == f.thinkAt % 5) vigour(f);
            soldier.tick(f, now);
            if (f.crosses) continue;
            melee.tick(f, now);
            stakes(f);
        }
        for (Army a : armies) for (Fighter f : a.fighters) if (f.played && f.up()) melee.hand(f, now);
        if (now % 4 == 0) fear.tick();
        apart();
        if (now % 20 == 0) ends();
        edges();
    }

    /** Newcomers find their way to their group, and take their places in it once they are there. */
    private void arrive(Group g) {
        for (Fighter f : List.copyOf(g.slipped)) if (now >= f.slipsUntil || now > f.slipsUntil - 20 * BreedTuning.now(BreedTuning.Key.STALKER_BACK) / 2 && clear(f)) {
            f.slips = false;
            fear.returns(f);
            g.slipped.remove(f);
            g.coming.add(f);
            g.comeMade = -10_000;
        }
        if (g.coming.isEmpty()) return;
        for (Fighter f : List.copyOf(g.coming)) if (g.standing.isEmpty() || f.off(g.x, g.z) < 8 + g.wide / 2) {
            g.coming.remove(f);
            g.standing.add(f);
        }
        if (g.coming.isEmpty() || now - g.comeMade < 100 || !mayFind()) return;
        Fighter first = g.coming.getFirst();
        g.comeWay = ground.way(first.x, first.z, g.x, g.z, null, g.breed().swims());
        g.comeMade = now;
        for (Fighter f : g.coming) f.comeAt = 0;
    }

    /** Whether no foe is near enough to have followed it. */
    private boolean clear(Fighter f) {
        for (Group g : f.army.enemy.groups) for (Fighter e : g.standing) if (f.off(e) < 20) return false;
        return true;
    }

    /** Presses apart those who stand in one another, friend or foe. */
    private void apart() {
        List<Fighter> up = new ArrayList<>();
        for (Army a : armies) for (Fighter f : a.fighters) {
            f.pushX = f.pushZ = 0;
            if (f.up() && !f.aloft && !f.under) up.add(f);
        }
        apart(up);
    }

    static void apart(List<Fighter> up) {
        for (int i = 0; i < up.size(); i++) {
            Fighter a = up.get(i);
            for (int j = i + 1; j < up.size(); j++) {
                Fighter b = up.get(j);
                double dx = b.x - a.x, dz = b.z - a.z, most = (a.deep + b.deep) / 2;
                if (Math.abs(dx) > most || Math.abs(dz) > most) continue;
                double d = Math.hypot(dx, dz), room = a.half(b.x, b.z) + b.half(a.x, a.z);
                if (d >= room) continue;
                if (d < 1e-3) dx = d = 0.01;
                double by = (room - d) * 0.3 / d;
                a.pushX -= dx * by;
                a.pushZ -= dz * by;
                b.pushX += dx * by;
                b.pushZ += dz * by;
            }
        }
    }

    /** How a blow is met. */
    public enum Met {
        /** It lands. */ HIT,
        /** It is turned aside. */ GUARDED,
        /** It is a heavy one: it goes through the guard at half its force, and breaks it. */ BROKEN,
        /** Whom it was meant for stepped out of its way. */ DODGED,
        /** The striker ran onto one who stood braced: it goes down, and takes the blow itself. */ STOPPED
    }

    /** What comes of a blow: what the damage is multiplied by (the one who was struck at deals it when it is stopped), whether it knocks down, and how many blocks it throws back. */
    public record Blow(Met met, double times, boolean knocks, double shoves) {
        Blow(Met met, double times, boolean knocks) {
            this(met, times, knocks, 0);
        }
    }

    /** A blow lands now, where {@link Fighter#lands} says so. Whoever moves the bodies deals the damage, and tells {@link #struck}. */
    public Blow land(Fighter by) {
        return melee.land(by, by.foe, now);
    }

    /** Whom else a sweep hits that lands now, each with a blow of its own: ask before {@link #land}. Nobody for any other blow. */
    public List<Fighter> swept(Fighter by) {
        return by.blow == BlowKind.SWEEP && by.foe != null ? melee.arc(by, by.foe, Melee.SWEPT - 1) : List.of();
    }

    /** What comes of a sweep to one of {@link #swept}. */
    public Blow sweeps(Fighter by, Fighter to) {
        return melee.sweeps(by, to, now);
    }

    /** What comes of a blow by a player, who strikes when they like. One that is guarded leaves them unable to strike for a moment: see {@link #mayStrike}. */
    public Blow played(Fighter by, Fighter to) {
        by.marks = to;
        by.markedAt = now;
        return melee.played(by, to, now);
    }

    /** See {@link Melee#guarding}. */
    public void guarding(Fighter player, boolean braces, Side side) {
        melee.guarding(player, braces, side, now);
    }

    /** See {@link Melee#stopped}. */
    public void stopped(Fighter by, boolean inTime) {
        melee.stopped(by, inTime, now);
    }

    /** See {@link Melee#crossed}. */
    public boolean crossed(Fighter by, Fighter player) {
        return melee.crossed(by, player, now);
    }

    /** Whether a player's blows count now. All of those that land in the tick of a guard do. */
    public boolean mayStrike(Fighter player) {
        return now <= player.turnedAt || now >= player.turnedAt + Melee.TURNED;
    }

    /** A player has moved so far since the last tick, at a sprint or not: a charge is a long one. */
    public void moved(Fighter player, double blocks, boolean sprints) {
        player.run = sprints && !ground.staked(player.x, player.z) ? player.run + Math.min(1, blocks) : 0;
    }

    /** Blocks a player's roar steadies their own within, how much, and ticks before it does again. */
    private static final double ROAR = 12, STEADIES = 25;
    private static final int ROARS = 900;

    /** A player roars: their own take heart, and foes who hear it lose some if the roar is one that frightens. False if it is too soon for either. */
    public boolean roar(Fighter player) {
        if (over || !player.up() || now - player.roaredAt < ROARS) return false;
        player.roaredAt = now;
        fear.roar(player, ROAR, STEADIES);
        if (player.breed.frightens()) fear.frighten(player, ROAR);
        return true;
    }

    /** A blow came to nothing for a reason of the game's own: a player's shield, a parry, a step aside. */
    public void foiled(Fighter by) {
        melee.open(by, now);
    }

    /** Someone was hit: for so much of its health, from the front or not. Its health is set by whoever moves the bodies. */
    public void struck(Fighter by, Fighter to, double damage, boolean shot) {
        lastBlow = now;
        to.byShot = shot;
        to.by = by;
        if (shot) to.shotAt = now;
        if (met < 0 && !shot) met = now;
        if (!shot) melee.felt(by, to, damage, now);
        if (by.group != null) by.group.lastBlow = shot ? by.group.lastBlow : now;
        Group g = to.group;
        if (g == null) return;
        g.lastStruck = now;
        if (shot) shotAt.put(g, now);
        else g.lastHit = now;
    }

    private final java.util.Map<Group, Integer> shotAt = new java.util.HashMap<>();

    boolean shotAt(Group g) {
        return now - shotAt.getOrDefault(g, -10_000) < 160;
    }

    /** A shot was loosed, whether or not it hit. */
    public void loosed(Fighter by) {
        by.shots--;
        if (by.group != null) by.group.lastLoosed = now;
        lastBlow = now;
    }

    /** Someone is down, dead or knocked out: either way it is out of the fight. */
    public void fell(Fighter f, boolean knockedOut) {
        if (!f.up()) return;
        f.fallen = true;
        f.lands = false;
        f.foe = null;
        Army a = f.army;
        if (f.leader()) {
            note(a, "leader", knockedOut ? "Leader knocked out" : "Leader down");
            fear.fell(f, f.by);
            return;
        }
        if (f.byShot) a.shotDown++;
        Group g = f.group;
        g.leaves(f);
        g.coming.remove(f);
        g.slipped.remove(f);
        fear.fell(f, f.by);
        if (f.captain) notes.add(new Note(now, a, g, "captain", "Captain down"));
        ran(g);
    }

    /**
     * One who fell was the lord or ruler of their side, fighting among a group ({@link #hero}): all of theirs who still stand see it, not
     * only those close by. After {@link #fell}.
     */
    public void leaderFell(Fighter f) {
        note(f.army, "leader", "Leader down");
        fear.leaderFell(f);
    }

    /** One fewer of a group holds: it is running once most of those who are left have run, and so is an army. */
    void ran(Group g) {
        if (!g.broken && most(g.all, 0)) {
            g.broken = true;
            g.brokeAt = now;
            notes.add(new Note(now, g.army, g, "broke", g.left().isEmpty() ? "Wiped out" : "Broken"));
        }
        Army a = g.army;
        if (a.broken) return;
        List<Fighter> all = new ArrayList<>();
        for (Group o : a.groups) all.addAll(o.all);
        if (!most(all, a.waiting)) return;
        a.broken = true;
        note(a, "rout", "The army breaks");
    }

    /** Whether most of those who haven't fallen have run. */
    private static boolean most(List<Fighter> of, int waiting) {
        int left = waiting, ran = 0;
        for (Fighter f : of) if (!f.fallen) {
            left++;
            if (f.runs) ran++;
        }
        return ran * 2 > left || left == 0;
    }

    /** Once a second: whether it is decided. */
    private void ends() {
        if (now > 100 && !over) {
            boolean a = left(armies.get(0)), b = left(armies.get(1));
            // Beaten, and nobody has caught up with the last of them for a while: they have got away.
            if (a && b && now - lastBlow > QUIET && !(armies.get(0).stands() && armies.get(1).stands())) {
                a = armies.get(0).stands();
                b = armies.get(1).stands();
            }
            if (!a || !b) {
                over = true;
                won = a ? armies.get(0) : b ? armies.get(1) : null;
            } else if (now >= LONGEST) over = true;
        }
    }

    private static boolean left(Army a) {
        if (a.waiting > 0) return true;
        for (Fighter f : a.fighters) if (f.up() && !f.leader()) return true;
        return false;
    }

    /** Whether one is on its way off the field, running or by its commander's plan. */
    static boolean leaves(Fighter f) {
        return f.army.commander.plan() == Plan.LEAVE_TOGETHER || f.runs || f.group == null && !f.army.stands();
    }

    /** Whoever runs, or leaves with its army, over its own edge has got away. */
    private void edges() {
        for (Army a : armies) for (Fighter f : a.fighters) if (f.up() && leaves(f) && f.x * a.home.x + f.z * a.home.z > size.half()) {
            f.away = true;
            f.foe = null;
            if (f.group != null) {
                f.group.standing.remove(f);
                f.group.coming.remove(f);
                f.group.slipped.remove(f);
            }
        }
    }

    /** What the players of both sides have taught their own, as it works here. */
    public Lessons lessons() {
        return lessons;
    }

    private final Lessons lessons = new Lessons(this);

    // ---- orders ------------------------------------------------------------------------------------------------

    /** A player's order. It holds until {@link Order.Kind#YOUR_CALL}. Whoever ran hears nothing. */
    public void give(Group g, Order o) {
        if (!g.fights()) return;
        g.told = o.kind() == Order.Kind.YOUR_CALL ? null : o.target() != null && o.target().army == g.army ? new Order(o.kind(), o.x(), o.z(), o.faceX(), o.faceZ(), o.width(), o.shape(), null, o.leader(), o.shoot()) : o;
        if (g.told == null) return;
        if (!g.told.like(g.order)) g.orderSince = now;
        g.order = g.told; // heard at once, not at the group's next look round
    }

    /** A player picks their army's plan, or leaves it to the captains with null. */
    public void plan(Army a, Plan p) {
        a.commander.pick(p);
    }

    // ---- what it knows -----------------------------------------------------------------------------------------

    public int now() {
        return now;
    }

    public List<Army> armies() {
        return armies;
    }

    public List<Note> notes() {
        return notes;
    }

    public Commander commander(Army a) {
        return a.commander;
    }

    /** Whether one side sees a group of the other's now, for a player's map. */
    public boolean sees(Army a, Group enemy) {
        return a.sight.of(enemy).now;
    }

    /** Where a group was last seen, from the field's middle, and how many stood then. */
    public record LastSeen(double x, double z, int count) {}

    /** What one side last saw of a group of the other's, for a player's map. Empty if it never saw it, or too long ago. */
    public Optional<LastSeen> lastSeen(Army a, Group enemy) {
        Sight.Seen s = a.sight.of(enemy);
        return a.sight.knows(enemy, now) ? Optional.of(new LastSeen(s.x(), s.z(), s.count())) : Optional.empty();
    }

    public boolean over() {
        return over;
    }

    /** Who won, or null for a draw or while it goes on. */
    public Army won() {
        return won;
    }

    /** One long way found a tick is enough: the rest wait their turn. */
    boolean mayFind() {
        if (foundAt == now) return false;
        foundAt = now;
        return true;
    }

    int lastBlow() {
        return lastBlow;
    }

    int metAt() {
        return met < 0 ? Integer.MAX_VALUE / 2 : met;
    }

    boolean fightsFast(Army a) {
        for (Group g : a.groups) if (g.fast() && g.engaged(now)) return true;
        return false;
    }

    void note(Army a, String kind, String text) {
        notes.add(new Note(now, a, null, kind, text));
    }
}
