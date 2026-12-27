package dev.primordia.core.battle;

import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.FieldSize;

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
    /** What the leader's fall costs every group, a captain's its own, a group broken near by, and what the other side gains by it. */
    private static final double LEADER = 20, CAPTAIN = 15, FEAR = 5, HEART = 10;
    private static final double NEAR = 24;
    /** Nerve lost for each hundredth of its health a group loses (at 1, half of those who came still stand when it breaks: BattleTests measures it), and by how much more when struck where it isn't looking. */
    private static final double HURT = 0.75, BEHIND = 1.6;
    /** A group breaks when one runs and no more than this share of those who came are left in their places. */
    private static final double LEFT = 0.4;
    /** Ticks without a blow or a shot after which a beaten army has got away, wherever its last ones are. */
    private static final int QUIET = 1200;
    /** Nerve a broken group has to be back at to stand again, once. */
    private static final double RALLY = 30;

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
        melee = new Melee(this, new SplittableRandom(seed ^ 0x3e1ee));
        fear = new Fear(this, new SplittableRandom(seed ^ 0xfea4));
    }

    /** Somebody with a name fights in a group as one of its captains, with the arms of a troop of their own tier and their own body. Before {@link #deploy}. */
    public Fighter hero(Group g, Troop troop, int tier, Body body) {
        Fighter f = join(g, troop, tier, body, true);
        g.strengthAtStart = g.strength();
        return f;
    }

    private Fighter join(Group g, Troop troop, int tier, Body body, boolean led) {
        Army a = g.army;
        Fighter f = new Fighter(nextFighter++, a, troop.role(), tier, SquadTuning.now().fieldHealth() * body.health * troop.health() * (led ? 1.6 : 1), body.damage * troop.damage() * (led ? 1.3 : 1),
                body.speed * troop.role().speed(), body.reach, body.wide, body.deep);
        f.group = g;
        f.knows = dev.primordia.core.anim.FightStyle.of(troop).kinds();
        f.captain = led;
        f.nerve = fear.start(f);
        g.all.add(f);
        g.standing.add(f);
        a.fighters.add(f);
        g.wholeAtStart += f.whole;
        return f;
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
        a.sight = new Sight(a, ground);
        armies.add(a);
        if (armies.size() == 2) {
            armies.get(0).enemy = a;
            a.enemy = armies.get(0);
        }
        return a;
    }

    /** What a troop's body is on the field: its species' health, blow and pace a tick, how far it strikes, how wide it is and how long. */
    public record Body(double health, double damage, double speed, double reach, double wide, double deep) {
        public Body(double health, double damage, double speed, double reach, double wide) {
            this(health, damage, speed, reach, wide, wide);
        }
    }

    /** A group starts with more nerve than anyone's, or less, for the morale of its army. */
    public void hearten(Group g, double nerve) {
        for (Fighter f : g.all) f.nerve = Math.max(1, f.nerve + nerve);
    }

    /** A group of so many of a troop, the first of them its captain if it has one. */
    public Group group(Army a, Troop troop, int count, Body body, boolean captain) {
        Group g = new Group(nextGroup++, a, troop.role().group());
        g.body = body.wide;
        g.deep = body.deep;
        for (int i = 0; i < count; i++) join(g, troop, troop.tier(), body, captain && i == 0);
        g.strengthAtStart = g.strength();
        if (a.mob) g.stance = Group.Stance.CHARGE;
        a.groups.add(g);
        minds.add(new GroupMind(this, g));
        drills.add(new Drill(this, g));
        return g;
    }

    /** The one who leads a side: a rival leader, or a player. */
    public Fighter leader(Army a, Body body) {
        Fighter f = new Fighter(nextFighter++, a, null, 5, body.health, body.damage, body.speed, body.reach, body.wide, body.deep);
        a.leader = f;
        a.fighters.add(f);
        return f;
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
            if (a.leader != null) {
                a.leader.x = a.leader.lastX = a.home.x * (out + 13);
                a.leader.z = a.leader.lastZ = a.home.z * (out + 13);
                a.leader.faceX = fx;
                a.leader.faceZ = fz;
            }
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
        }
        now++;
        if (now % 10 == 1) for (Army a : armies) a.sight.look(now);
        for (Army a : armies) a.fire(now);
        for (Army a : armies) if (!a.mob) a.commander.tick(now);
        for (Army a : armies) for (Group g : a.groups) {
            g.middle();
            if (a.mob) continue;
            minds.get(g.id).tick(now);
            drills.get(g.id).tick(now);
        }
        if (now % 5 == 0) {
            for (Army a : armies) for (Fighter f : a.fighters) f.foes = 0;
            for (Army a : armies) for (Fighter f : a.fighters) if (f.up() && f.foe != null && !f.shoots) f.foe.foes++;
        }
        for (Army a : armies) for (Fighter f : a.fighters) if (f.up() && !f.played) {
            soldier.tick(f, now);
            melee.tick(f, now);
        }
        if (now % 4 == 0) fear.tick();
        apart();
        if (now % 20 == 0) nerves();
        edges();
    }

    /** Presses apart those who stand in one another, friend or foe. */
    private void apart() {
        List<Fighter> up = new ArrayList<>();
        for (Army a : armies) for (Fighter f : a.fighters) {
            f.pushX = f.pushZ = 0;
            if (f.up()) up.add(f);
        }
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
        return melee.played(by, to, now);
    }

    /** Whether a player's blows count now. All of those that land in the tick of a guard do. */
    public boolean mayStrike(Fighter player) {
        return now <= player.turnedAt || now >= player.turnedAt + Melee.TURNED;
    }

    /** A player has moved so far since the last tick, at a sprint or not: a charge is a long one. */
    public void moved(Fighter player, double blocks, boolean sprints) {
        player.run = sprints ? player.run + Math.min(1, blocks) : 0;
    }

    /** Blocks a player's roar steadies their own within, how much, and ticks before it does again. */
    private static final double ROAR = 12, STEADIES = 25;
    private static final int ROARS = 900;

    /** A player roars. False if it is too soon for it to steady anyone. */
    public boolean roar(Fighter player) {
        if (over || !player.up() || now - player.roaredAt < ROARS) return false;
        player.roaredAt = now;
        fear.roar(player, ROAR, STEADIES);
        for (Group g : player.army.groups) for (Fighter f : g.standing) if (f.off(player) < ROAR) {
            gain(g, STEADIES / 3);
            break;
        }
        return true;
    }

    /** A blow came to nothing for a reason of the game's own: a player's shield, a parry, a step aside. */
    public void foiled(Fighter by) {
        melee.open(by, now);
    }

    /** One of a group ran by itself. */
    void ran(Group g, double cost) {
        lose(g, cost);
        if (g.count() <= g.came() * LEFT && !g.broken) breaks(g); // too few by its banner for the rest to stay
    }

    /** Someone was hit: for so much of its health, from the front or not. Its health is set by whoever moves the bodies. */
    public void struck(Fighter by, Fighter to, double damage, boolean shot) {
        lastBlow = now;
        to.byShot = shot;
        if (shot) to.shotAt = now;
        if (met < 0 && !shot) met = now;
        if (!shot) melee.felt(by, to, damage, now);
        if (by.group != null) by.group.lastBlow = shot ? by.group.lastBlow : now;
        Group g = to.group;
        if (g == null) return;
        g.lastStruck = now;
        if (shot) shotAt.put(g, now);
        else g.lastHit = now;
        // A group breaks with about half of it still standing, and sooner when it is hit where it isn't looking.
        fear.hit(by, to, damage);
        lose(g, 100 * (g.army.timed ? 1 : HURT) * Math.min(damage, to.whole) / g.wholeAtStart * (Blows.front(to, by.x, by.z) ? 1 : BEHIND));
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
        if (f == a.leader) {
            note(a, "leader", knockedOut ? "Leader knocked out" : "Leader down");
            for (Group g : a.groups) lose(g, LEADER);
            for (Group g : a.enemy.groups) gain(g, HEART);
            return;
        }
        if (f.byShot) a.shotDown++;
        Group g = f.group;
        g.leaves(f);
        fear.fell(f);
        if (f.captain) {
            notes.add(new Note(now, a, g, "captain", "Captain down"));
            lose(g, CAPTAIN);
        }
        if (g.standing.isEmpty() && !g.broken) breaks(g);
    }

    private void lose(Group g, double n) {
        g.nerve = Math.max(0, g.nerve - n);
        if (g.nerve <= 0 && !g.broken && !g.standing.isEmpty()) breaks(g);
    }

    private static void gain(Group g, double n) {
        if (!g.broken) g.nerve = Math.min(100, g.nerve + n);
    }

    private void breaks(Group g) {
        g.broken = true;
        g.brokeAt = now;
        g.nerve = 0;
        notes.add(new Note(now, g.army, g, "broke", g.standing.isEmpty() ? "Wiped out" : "Broken"));
        for (Group o : g.army.groups) if (o != g && !o.broken && o.off(g) < NEAR) lose(o, FEAR);
        for (Group e : g.army.enemy.groups) if (e.off(g) < NEAR) gain(e, HEART / 2);
        int gone = 0;
        int all = 0;
        for (Group o : g.army.groups) {
            all += o.came();
            if (o.broken) gone += o.came();
        }
        // Half its groups, counted by how many came in each: a big line isn't lost for one small group.
        if (gone * 2 >= all) routs(g.army);
    }

    private void routs(Army a) {
        if (a.broken) return;
        a.broken = true;
        note(a, "rout", "The army breaks");
        for (Group g : a.groups) if (!g.broken) {
            g.broken = true;
            g.brokeAt = now;
            g.nerve = 0;
        }
    }

    /** Once a second: heart comes back out of the fight, and goes where they are far outnumbered. */
    private void nerves() {
        for (Army a : armies) for (Group g : a.groups) {
            if (g.standing.isEmpty()) continue;
            if (g.broken) {
                if (a.broken || g.rallied || now - g.brokeAt < 200) continue;
                double near = 1e9;
                for (Group e : a.enemy.groups) if (e.fights()) near = Math.min(near, e.off(g));
                if (near > 40) g.nerve += 2;
                if (g.nerve >= RALLY) { // once: a group that breaks twice is gone
                    g.broken = false;
                    g.rallied = true;
                    g.job = Job.REGROUP;
                    g.jobSince = now;
                    notes.add(new Note(now, a, g, "rally", "Stands again"));
                }
                continue;
            }
            if (!g.engaged(now) && now - g.lastStruck > 100) gain(g, g.led() ? 0.8 : 0.4);
            double us = 0, them = 0;
            for (Group o : a.groups) if (o.fights() && o.off(g) < NEAR) us += o.count();
            for (Group o : a.enemy.groups) if (o.fights() && o.off(g) < NEAR) them += o.count();
            if (them > us * 2) lose(g, 0.1);
        }
        if (now > 100 && !over) {
            boolean a = left(armies.get(0)), b = left(armies.get(1));
            // Beaten, and nobody has caught up with the last of them for a while: they have got away.
            if (a && b && armies.get(0).broken != armies.get(1).broken && now - lastBlow > QUIET) {
                a = !armies.get(0).broken;
                b = !a;
            }
            if (!a || !b) {
                over = true;
                won = a ? armies.get(0) : b ? armies.get(1) : null;
            } else if (now >= LONGEST) over = true;
        }
    }

    private static boolean left(Army a) {
        for (Fighter f : a.fighters) if (f.up() && !f.leader()) return true;
        return false;
    }

    /** Whether one is on its way off the field, running or by its commander's plan. */
    static boolean leaves(Fighter f) {
        return f.army.commander.plan() == Plan.LEAVE_TOGETHER || f.runs || (f.group == null ? f.army.broken : f.group.broken);
    }

    /** Whoever runs, or leaves with its army, over its own edge has got away. */
    private void edges() {
        for (Army a : armies) for (Fighter f : a.fighters) if (f.up() && leaves(f) && f.x * a.home.x + f.z * a.home.z > size.half()) {
            f.away = true;
            f.foe = null;
            if (f.group != null) f.group.standing.remove(f);
        }
    }

    // ---- orders ------------------------------------------------------------------------------------------------

    /** A player's order. It holds until {@link Order.Kind#YOUR_CALL}. A broken group hears nothing. */
    public void give(Group g, Order o) {
        if (g.broken) return;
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
