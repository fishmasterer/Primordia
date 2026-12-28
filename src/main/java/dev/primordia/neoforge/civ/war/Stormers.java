package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.war.AssaultLanes;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.neoforge.entity.BattleBodies;
import dev.primordia.neoforge.entity.BattleFallEvent;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.Raids;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The troops of the besiegers' parties in an assault (docs/sieges.md, "How both sides fight"): they come up from the camp's side of the city,
 * as many as have a place in the world and the next as they fall. They wait out of range for the ram or the tower, those who can shoot at the
 * walls; then all go in at once, by every way there is, open the gates from inside, and go for whoever still stands. Each has courage of
 * its own, and one who loses it runs for the War Banner and is out of this assault. Who falls is written down at once. The rules are {@link AssaultLanes}.
 */
final class Stormers {
    /** How many step out in a second until all who have a place are there, and ticks between the lots who come after that. */
    private static final int A_SECOND = 4, EVERY = 10 * SiegeRules.SECOND;
    /** How far before the wall they come up, how many stand in a row there, and how far apart. */
    private static final int BEFORE = 22, ROW = 9;
    private static final double ABREAST = 1.6;
    /** How far one looks for a defender, inside and on its way in, how far above or below itself, and how much further off somebody up on a wall counts. */
    private static final double SIGHT = 20, IN_THE_WAY = 5, HEIGHT = 5, UP_THERE = 40;
    /** How near a ladder's foot or a tower one starts up it, how fast it climbs, and how far apart two of them are on a ladder. */
    private static final double UP_FROM = 2.5, TOWER_FROM = 6, CLIMBS = 0.15, APART = 2.5;
    /** They spread out over the defenders. So many go for one at no cost; each more who goes for the same one makes it count as this many blocks further off. */
    private static final int TOGETHER = 2;
    private static final double CROWDED = 6;
    /** What one of the militia is worth, against a Guard's 1. */
    private static final double MILITIA = 0.5;
    /** Seconds between two shots. */
    private static final int SHOOTS = 2;
    /** How near the War Banner one who runs is safe. */
    private static final double SAFE = 6;

    /** One who fell since the last look: who, to whom, and whether to a shot. */
    record Fall(UUID who, @Nullable UUID by, boolean shot) {}

    /** One in the world: whose party, which of its stacks, and who leads it. */
    private static final class Body {
        final Party party;
        final Squad stack;
        final CreatureEntity creature;
        /** The way in it takes, the ladder it is on, and how high up it. */
        String way;
        SiegeLadders.Ladder ladder;
        double up;
        /** Ticks it has run, or -1. */
        int runs = -1;

        Body(Party party, Squad stack, CreatureEntity creature) {
            this.party = party;
            this.stack = stack;
            this.creature = creature;
        }

        CreatureEntity creature() {
            return creature;
        }
    }

    /** Whether the waiting is over, which is never undone, and whether all who had a place have been there. */
    private boolean in, filled;
    private int since;
    /** How strong they were against the defenders as it began, or 0 before both sides were there. */
    private double first;
    /** How many the parties were as the assault began, and the most ways in they have had at once. */
    private int began, most;
    /** The parties that came, and how many of each of their stacks have run from this assault. */
    private final Map<UUID, Party> parties = new LinkedHashMap<>();
    private int came;
    private final Map<UUID, Integer> away = new LinkedHashMap<>();
    private final List<Fall> falls = new ArrayList<>();
    private final List<UUID> gone = new ArrayList<>();

    private final Map<UUID, Body> bodies = new LinkedHashMap<>();
    /** Those who carry ladders to the wall just now. */
    @Nullable
    private LadderCrews crews;
    /** Those who fell, until everybody is put away. */
    private final List<CreatureEntity> down = new ArrayList<>();
    @Nullable
    private ServerLevel level;
    @Nullable
    private AABB area;

    static void register() {
        NeoForge.EVENT_BUS.addListener((BattleFallEvent e) -> {
            for (Sieges.Night n : Sieges.nights().values()) n.stormers.fell(e.troop(), e.killed(), e.blow());
        });
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (e.getSource().getEntity() != null) for (Sieges.Night n : Sieges.nights().values()) if (n.stormers.friendly(n, e.getEntity(), e.getSource().getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            for (Sieges.Night n : Sieges.nights().values()) n.stormers.climb();
        });
    }

    boolean has(Entity e) {
        return has(e.getUUID());
    }

    boolean has(UUID id) {
        return bodies.containsKey(id);
    }

    /** Whether they have been sent in (tests). */
    boolean sentIn() {
        return in;
    }

    int count() {
        return bodies.size();
    }

    /** Those of them who don't run. */
    int standing() {
        return (int) bodies.values().stream().filter(b -> b.runs < 0).count();
    }

    /** Those of them who don't run (tests). */
    List<CreatureEntity> fighting() {
        return bodies.values().stream().filter(b -> b.runs < 0).map(Body::creature).toList();
    }

    /** How many have run and are back with their party's record. */
    int ran() {
        return away.values().stream().mapToInt(Integer::intValue).sum();
    }

    /** Who has got away since this was last asked. */
    List<UUID> gone() {
        List<UUID> out = List.copyOf(gone);
        gone.clear();
        return out;
    }

    /** Who fell since this was last asked. */
    List<Fall> fallen() {
        List<Fall> out = List.copyOf(falls);
        falls.clear();
        return out;
    }

    List<CreatureEntity> all() {
        return bodies.values().stream().map(Body::creature).toList();
    }

    /** The parties of the town's players who are here now are in it, and stay in it when their leader falls or goes. */
    void muster(ServerLevel level, Town t, List<LivingEntity> attackers) {
        for (LivingEntity a : attackers) if (a instanceof ServerPlayer p) Armies.with(p).filter(x -> x.town().equals(t.id())).ifPresent(x -> {
            if (parties.put(x.id(), x) == null) came += Armies.number(level.getServer(), x);
        });
        parties.replaceAll((id, p) -> Armies.get(level.getServer(), id).orElse(p));
        parties.keySet().removeIf(id -> Armies.get(level.getServer(), id).isEmpty());
        began = Math.max(began, count() + waiting(level));
    }

    /** How many troops all the parties had as they came. */
    int came() {
        return came;
    }

    /** How many of a stack can still step out. */
    private int left(Party party, Armies.Unit u) {
        return u.fit() - away.getOrDefault(u.squad().id(), 0) - (int) bodies.values().stream().filter(b -> b.party.id().equals(party.id()) && b.stack.id().equals(u.squad().id())).count();
    }

    /** How many of all the parties can still step out. */
    int waiting(ServerLevel level) {
        int n = 0;
        for (Party p : parties.values()) for (Armies.Unit u : Armies.units(level.getServer(), p)) n += Math.max(0, left(p, u));
        return n;
    }

    /** What the parties are worth, those who ran left out. */
    double strength(ServerLevel level) {
        double n = 0;
        for (Party p : parties.values()) for (Armies.Unit u : Armies.units(level.getServer(), p)) n += Math.max(0, u.fit() - away.getOrDefault(u.squad().id(), 0)) * u.squad().rank().strength();
        return n;
    }

    /** One second: some come up while there are places for them, everyone is sent somewhere, and all of them count among the {@code attackers}. */
    void tick(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Sieges.Night n, List<LivingEntity> attackers, Ways ways, int places, Assault fight) {
        this.level = level;
        area = g.area();
        for (Body b : List.copyOf(bodies.values())) if (b.creature.isRemoved() || !b.creature.isAlive()) fell(b.creature, false, null); // gone some other way
        since += SiegeRules.SECOND;
        int waits = waiting(level), room = places - bodies.size();
        filled |= !bodies.isEmpty() && (room <= 0 || waits == 0);
        int more = fight.retreats() ? 0 : filled ? since >= EVERY ? dev.primordia.core.civ.war.AssaultEnd.stepIn(waits, room) : 0 : Math.min(A_SECOND, room);
        if (filled && more > 0) since = 0;
        while (more > 0 && stepOut(level, s, g, attackers)) more--;
        List<CreatureEntity> foes = CityGuards.standing(level, n);
        List<Ways.Way> use = take(ways, began);
        most = Math.max(most, use.size());
        in |= !g.walled() || AssaultLanes.goIn(ways.arrived, ways.opened, ways.coming);
        if (gaveUp(level, g, n, use, foes) && fight.away() >= Assault.LEADERLESS) runAll();
        ServerPlayer lead = attackers.stream().filter(ServerPlayer.class::isInstance).map(ServerPlayer.class::cast).findFirst().orElse(null);
        ladders(level, s, g, use, lead);
        for (Body b : List.copyOf(bodies.values())) {
            if (b.runs >= 0) {
                run(b, s);
                continue;
            }
            if (b.ladder == null && (crews == null || !crews.has(b.creature))) order(b, lead, s, g, foes, use);
        }
        for (Body b : bodies.values()) {
            attackers.add(b.creature);
            n.attackers.add(b.creature.getUUID());
        }
    }

    /** Some of them carry the camp's ladders to the wall, more the more they are, and those that fell again. One crew sets out a second. */
    private void ladders(ServerLevel level, Sieges.Siege s, Sieges.Geo g, List<Ways.Way> use, @Nullable ServerPlayer lead) {
        // A small party goes in by one way, and with a gate or a breach open to it a ladder would stand there for nothing.
        if (!g.walled() || began <= AssaultLanes.ONE_WAY && use.stream().anyMatch(w -> w.lane().open() && w.kind() != Ways.Kind.LADDER)) return;
        if (crews == null) crews = new LadderCrews(SiegeLadders.stock(s));
        List<SiegeLadders.Ladder> there = new ArrayList<>(s.ladders);
        SiegeLadders.loose(s.city).stream().filter(l -> l.phase == SiegeLadders.Phase.RISES).forEach(there::add);
        crews.places().stream().filter(l -> !there.contains(l)).forEach(there::add);
        if (there.size() >= Math.min(LADDERS, 1 + bodies.size() / PER_LADDER)) return;
        List<CreatureEntity> free = bodies.values().stream().filter(b -> b.runs < 0 && b.ladder == null && !crews.has(b.creature) && b.creature.getTarget() == null && !b.creature.isDowned() && !Ways.inside(g, b.creature.position()))
                .map(Body::creature).toList();
        if (free.size() < LadderCrews.LEAST) return;
        Vec3 from = free.getFirst().position();
        if (crews.stock().nearest(level, from) == null) return;
        SiegeLadders.next(level, g, SiegeLadders.stone(level, s, g), Ways.nearest(g, lead == null ? from : lead.position()), from, there).ifPresent(to -> crews.send(level, to, free));
    }

    /** The most ladders troops keep at the wall, and how many of them it takes for one more. */
    private static final int LADDERS = 4, PER_LADDER = 8;

    /** Tells their courage who is new and where everybody is. */
    void feel(ServerLevel level, dev.primordia.core.battle.Nerves nerves, java.util.Set<UUID> known) {
        for (Body b : bodies.values()) {
            UUID id = b.creature.getUUID();
            if (b.runs < 0 && known.add(id)) nerves.join(id, true, b.stack.rank().tier(), false, dev.primordia.core.civ.war.RosterRules.morale(Armies.morale(level.getServer(), b.party)));
            nerves.at(id, b.way, b.creature.getX(), b.creature.getY(), b.creature.getZ());
        }
    }

    /** One has had enough. */
    void breaks(UUID id) {
        Body b = bodies.get(id);
        if (b != null && b.runs < 0) b.runs = 0;
    }

    /** All of them turn back. */
    void runAll() {
        for (Body b : bodies.values()) if (b.runs < 0) b.runs = 0;
    }

    /** The next steps out before the wall on the camp's side, or beside a player where nobody can stand there: from the best stack that has somebody left. */
    private boolean stepOut(ServerLevel level, Sieges.Siege s, Sieges.Geo g, List<LivingEntity> attackers) {
        Party party = null;
        Armies.Unit next = null;
        for (Party p : parties.values()) for (Armies.Unit u : Armies.units(level.getServer(), p))
            if (left(p, u) > 0 && (next == null || u.squad().rank().tier() > next.squad().rank().tier())) {
                party = p;
                next = u;
            }
        CreatureEntity c = next == null ? null : Armies.fighter(level, party, next.squad().id()).orElse(null);
        if (c == null) return false;
        Vec3 at = comesUp(level, s, g, bodies.size());
        if (at == null) {
            LivingEntity beside = attackers.stream().filter(ServerPlayer.class::isInstance).findFirst().orElse(null);
            if (beside == null) return false;
            double turn = bodies.size() * Math.PI * 2 / 6, out = 1.5 + bodies.size() / 6 % 6 * 0.8;
            at = beside.position().add(Math.cos(turn) * out, 0, Math.sin(turn) * out);
            c.moveTo(at.x, at.y, at.z, beside.getYRot(), 0);
            if (!level.noCollision(c)) at = beside.position();
        }
        return enters(level, party, next.squad(), c, at, (float) Math.toDegrees(Math.atan2(at.x - g.x(), g.z() - at.z)));
    }

    private boolean enters(ServerLevel level, Party party, Squad stack, CreatureEntity c, Vec3 at, float yaw) {
        c.moveTo(at.x, at.y, at.z, yaw, 0);
        c.enterBattle(stack.rank().tier(), Armies.healer(level.getServer(), party), true);
        CityGuards.harder(c);
        c.setNoAi(false);
        bodies.put(c.getUUID(), new Body(party, stack, c));
        if (level.addFreshEntity(c)) {
            c.addTag(Raids.RAIDER_TAG); // keeps plant-eaters from fleeing people
            return true;
        }
        bodies.remove(c.getUUID());
        Armies.forget(c);
        return false;
    }

    /** The {@code i}th place in the ranks before the wall, or null where nobody can stand. */
    @Nullable
    private static Vec3 comesUp(ServerLevel level, Sieges.Siege s, Sieges.Geo g, int i) {
        SiegeRules.Gate gate = Blockade.gate(s, g);
        double along = (i % ROW - ROW / 2) * ABREAST;
        Vec3 at = g.face(gate, BEFORE + i / ROW % 3).add(gate.dx == 0 ? along : 0, 0, gate.dz == 0 ? along : 0);
        net.minecraft.core.BlockPos b = net.minecraft.core.BlockPos.containing(at);
        if (!level.isLoaded(b)) return null;
        b = CityGuards.ground(level, at);
        return !level.getFluidState(b.below()).isEmpty() || !level.getFluidState(b).isEmpty() || Math.abs(b.getY() - at.y) > 12 ? null : Vec3.atBottomCenterOf(b);
    }

    // ---- the hall --------------------------------------------------------------------------------------------------

    /** Everybody in the world is a record again, for the hall: those who ran are still out of it. */
    void putAway() {
        for (Body b : bodies.values()) {
            if (b.runs >= 0) away.merge(b.stack.id(), 1, Integer::sum);
            Armies.forget(b.creature);
            b.creature.discard();
        }
        bodies.clear();
        falls.clear();
    }

    /** The best of them go into the hall. */
    void enterHall(ServerLevel level, int many, int from, HallSpots spots) {
        this.level = level;
        for (int i = 0; i < many; i++) {
            Party party = null;
            Armies.Unit next = null;
            for (Party p : parties.values()) for (Armies.Unit u : Armies.units(level.getServer(), p))
                if (left(p, u) > 0 && (next == null || u.squad().rank().tier() > next.squad().rank().tier())) {
                    party = p;
                    next = u;
                }
            CreatureEntity c = next == null ? null : Armies.fighter(level, party, next.squad().id()).orElse(null);
            if (c == null) return;
            enters(level, party, next.squad(), c, spots.attacker(level, from + i), spots.yaw());
        }
    }

    /** One second of them in the hall: each goes for the nearest who still fights. Nobody runs. */
    void inHall(ServerLevel level, Sieges.Night n, List<CreatureEntity> foes, Vec3 mid, List<LivingEntity> attackers) {
        this.level = level;
        for (Body b : List.copyOf(bodies.values())) {
            if (b.creature.isRemoved() || !b.creature.isAlive()) {
                fell(b.creature, false, null);
                continue;
            }
            aim(b.creature, foes, 2 * SIGHT);
            if (b.creature.getTarget() == null) go(b.creature, mid, 4);
            attackers.add(b.creature);
            n.attackers.add(b.creature.getUUID());
        }
        falls.clear();
    }

    // ---- the ways in -----------------------------------------------------------------------------------------------

    /** The ways in they take, with everybody given one: whoever has one keeps it, and the others go where the fewest are. */
    private List<Ways.Way> take(Ways ways, int party) {
        List<String> ids = AssaultLanes.taken(ways.lanes(), party).stream().map(AssaultLanes.Lane::id).toList();
        List<Ways.Way> use = ways.all.stream().filter(w -> ids.contains(w.lane().id())).toList();
        int[] at = new int[ids.size()];
        for (Body b : bodies.values()) {
            int i = use.stream().map(w -> w.lane().id()).toList().indexOf(b.way);
            if (i < 0) b.way = null; else at[i]++;
        }
        for (Body b : bodies.values()) if (b.way == null && at.length > 0) {
            int i = AssaultLanes.fewest(at);
            at[i]++;
            b.way = use.get(i).lane().id();
        }
        return use;
    }

    /** Whether they have lost too much to go on without anybody to lead them. */
    private boolean gaveUp(ServerLevel level, Sieges.Geo g, Sieges.Night n, List<Ways.Way> use, List<CreatureEntity> foes) {
        if (!n.spawned || bodies.isEmpty()) return false;
        double theirs = n.reserves.left();
        for (CreatureEntity f : foes) theirs += n.who.containsKey(f.getUUID()) ? n.who.get(f.getUUID()).rank().strength() : CityGuards.isMilitia(f) ? MILITIA : 1;
        if (theirs <= 0) return false;
        double now = strength(level) / theirs;
        if (first <= 0) first = now;
        int inside = 0, open = 0;
        for (Ways.Way w : use) {
            long all = bodies.values().stream().filter(b -> w.lane().id().equals(b.way)).count(), past = bodies.values().stream().filter(b -> w.lane().id().equals(b.way) && Ways.inside(g, b.creature.position())).count();
            if (all > 0 && past >= 0.4 * all) inside++;
            if (w.lane().open()) open++;
        }
        return AssaultLanes.flee(now, first, inside, open, most);
    }

    /** One second of one who runs: back to the War Banner, and then it is a record again, whole, but not in this assault. */
    private void run(Body b, Sieges.Siege s) {
        if (crews != null) crews.release(b.creature);
        b.creature.setTarget(null);
        Vec3 to = Vec3.atBottomCenterOf(s.banner);
        b.runs += SiegeRules.SECOND;
        if (b.ladder == null && b.runs < dev.primordia.core.civ.war.AssaultEnd.RUNS && b.creature.position().distanceTo(to) > SAFE) {
            b.creature.getNavigation().moveTo(to.x, to.y, to.z, 1.3);
            return;
        }
        bodies.remove(b.creature.getUUID());
        gone.add(b.creature.getUUID());
        away.merge(b.stack.id(), 1, Integer::sum);
        Armies.forget(b.creature);
        b.creature.discard();
    }

    /** Whether the way from somewhere in a castle's yard to its gate still leads through the shut inner gate: that one is opened first. */
    private static boolean innerFirst(Sieges.Siege s, Sieges.Geo g, CreatureEntity c) {
        Sieges.Night n = Sieges.nights().get(s.city);
        return g.oneGate() && n != null && !Sieges.anyOpen(n.innerOpen) && g.line().along(g.gates().getFirst(), c.getX() - g.x(), c.getZ() - g.z()) < g.innerRing();
    }

    /** Picks whom one goes for: whoever is near and has the fewest on them. */
    private void aim(CreatureEntity c, List<CreatureEntity> foes, double sight) {
        if (c.getTarget() instanceof CreatureEntity f && f.isAlive() && !f.isDowned() && foes.contains(f) && f.distanceTo(c) <= sight + 4) return;
        c.setTarget(foes.stream().filter(f -> f.distanceTo(c) <= sight && Math.abs(f.getY() - c.getY()) <= HEIGHT)
                .min(Comparator.comparingDouble(f -> f.distanceTo(c) + CROWDED * Math.max(0, on(f) + 1 - TOGETHER))).orElse(null));
    }

    /** What one does in this second. */
    private void order(Body b, @Nullable ServerPlayer lead, Sieges.Siege s, Sieges.Geo g, List<CreatureEntity> foes, List<Ways.Way> use) {
        CreatureEntity c = b.creature;
        boolean inside = !g.walled() || Ways.inside(g, c.position());
        Ways.Way way = use.stream().filter(w -> w.lane().id().equals(b.way)).findFirst().orElse(null);
        // On the way in only whoever stands in it is fought, and nobody stops to shoot.
        aim(c, foes, inside ? SIGHT : IN_THE_WAY);
        if (c.getTarget() != null) return;
        if (inside) {
            // Whoever is in opens the gate from inside, until one is open; then for the nearest who still stands, wherever that is.
            SiegeRules.Gate gate = Ways.nearest(g, c.position());
            if (g.walled() && !Sieges.anyOpen(s.open) && s.breach == null) go(c, g.winch(gate, innerFirst(s, g, c) ? g.innerRing() : g.ring()), 1.5);
            else {
                shoot(c, foes);
                foes.stream().min(Comparator.comparingDouble(f -> f.distanceTo(c) + (Math.abs(f.getY() - c.getY()) > HEIGHT ? UP_THERE : 0))).ifPresent(f -> go(c, f.position(), 3));
            }
            return;
        }
        if (!in) {
            go(c, spread(c, way == null ? g.face(Blockade.gate(s, g), BEFORE) : way.waits()), 2.5);
            shoot(c, foes);
            return;
        }
        if (way == null) { // nothing to go in by: at the nearest gate, with their own blows
            go(c, g.face(lead == null ? Blockade.gate(s, g) : Ways.nearest(g, lead.position()), 2), 1.5);
            return;
        }
        switch (way.kind()) {
            case GATE -> go(c, way.lane().open() ? g.face(way.side(), -4) : way.spot(), 1.5);
            case BREACH -> go(c, s.breach.face(-4), 1.5);
            case LADDER -> {
                // Each takes one of that side's ladders by its own number, so that all of them are used.
                SiegeLadders.Ladder l = way.ladders().get(Math.floorMod(c.getId(), way.ladders().size()));
                Vec3 foot = Vec3.atBottomCenterOf(l.foot);
                if (Sieges.flat(c.position(), foot) > UP_FROM) go(c, foot, 1);
                else if (bodies.values().stream().noneMatch(x -> x.ladder == l && x.up < APART)) {
                    b.ladder = l;
                    b.up = 0;
                }
            }
            case TOWER -> {
                if (!way.lane().open() || Sieges.flat(c.position(), way.spot()) > TOWER_FROM) go(c, way.spot(), 3);
                else {
                    Vec3 over = Sieges.overTheWall(level, c, g, way.side());
                    c.getNavigation().stop();
                    c.teleportTo(over.x, over.y, over.z);
                }
            }
        }
    }

    /** How many of them go for a defender. */
    private long on(CreatureEntity foe) {
        return bodies.values().stream().filter(b -> b.creature.getTarget() == foe).count();
    }

    private static void go(CreatureEntity c, Vec3 to, double near) {
        if (c.position().distanceTo(to) <= near) return;
        // Finding a way is what costs most with 40 of them: one who is on the way there already keeps it.
        var on = c.getNavigation().getTargetPos();
        if (on == null || c.getNavigation().isDone() || on.distToCenterSqr(to) > 4) c.getNavigation().moveTo(to.x, to.y, to.z, 1.15);
    }

    /** A place of its own round a spot. */
    private static Vec3 spread(CreatureEntity c, Vec3 at) {
        double turn = Math.floorMod(c.getUUID().hashCode(), 12) * Math.PI / 6;
        return at.add(Math.cos(turn) * 4, 0, Math.sin(turn) * 4);
    }

    /** One that can shoots at a guard it sees on the wall, as it waits. */
    private void shoot(CreatureEntity c, List<CreatureEntity> foes) {
        if (!GuardPosts.shoots(c) || level.getGameTime() / Sieges.SECOND % SHOOTS != Math.floorMod(c.getId(), SHOOTS)) return;
        foes.stream().filter(f -> f.distanceTo(c) <= GuardPosts.range(c) && c.hasLineOfSight(f)).min(Comparator.comparingDouble(f -> f.distanceToSqr(c))).ifPresent(f -> {
            c.getLookControl().setLookAt(f, 30, 30);
            GuardPosts.shoot(c, f);
        });
    }

    /** One tick of those on a ladder: up to its top and, with nobody there to fight, down on the inside without harm. One whose ladder falls drops to its foot. */
    private void climb() {
        if (level == null) return;
        if (crews != null) crews.tick(level);
        for (Body b : List.copyOf(bodies.values())) {
            SiegeLadders.Ladder l = b.ladder;
            if (l == null) continue;
            CreatureEntity c = b.creature;
            c.fallDistance = 0;
            if (l.phase == SiegeLadders.Phase.FALLS) { // with it
                SiegeLadders.hold(c, l, b.up);
                continue;
            }
            if (l.phase == SiegeLadders.Phase.LIES || Sieges.Data.get(level.getServer()).all().stream().noneMatch(s -> s.ladders.contains(l))) {
                b.ladder = null;
                if (l.phase == SiegeLadders.Phase.LIES && b.up > SiegeLadders.SAFE) c.hurt(level.damageSources().fall(), (float) (b.up - SiegeLadders.SAFE));
                continue;
            }
            b.up += CLIMBS;
            if (b.up < l.height - 1) {
                SiegeLadders.hold(c, l, b.up);
                continue;
            }
            Vec3 top = l.top();
            CreatureEntity guard = Sieges.nights().values().stream().filter(n -> n.stormers == this).findFirst().flatMap(n -> CityGuards.onWall(level, n, top, IN_THE_WAY)).orElse(null);
            if (guard != null) {
                c.setPos(top);
                c.setTarget(guard);
                continue; // it stands at the top, which keeps the ladder up, until that guard is beaten
            }
            Vec3 in = Vec3.atBottomCenterOf(CityGuards.ground(level, l.inside()));
            c.teleportTo(in.x, in.y, in.z);
            b.ladder = null;
        }
    }

    private void fell(CreatureEntity c, boolean killed, @Nullable net.minecraft.world.damagesource.DamageSource blow) {
        Body b = bodies.remove(c.getUUID());
        if (b == null || level == null) return;
        if (crews != null) crews.release(c);
        Armies.fell(level.getServer(), b.party, b.stack.id(), killed);
        Entity by = blow == null ? null : blow.getEntity();
        falls.add(new Fall(c.getUUID(), by == null ? null : by.getUUID(), blow != null && blow.getDirectEntity() != by));
        down.add(c);
    }

    /** Whether a blow is one among the besiegers, which does nothing. */
    private boolean friendly(Sieges.Night n, LivingEntity to, Entity by) {
        if (!has(by) && !has(to) || by == to) return false;
        return n.attackers.contains(by.getUUID()) && n.attackers.contains(to.getUUID());
    }

    /** What the besiegers' troops learnt from the defenders who lie there, shared among those of each party who came. */
    void taught(ServerLevel level, List<Squad> fallen) {
        for (Party p : parties.values()) {
            List<Armies.Unit> units = Armies.units(level.getServer(), Armies.get(level.getServer(), p.id()).orElse(p));
            int all = units.stream().mapToInt(Armies.Unit::fit).sum();
            for (Armies.Unit u : units) if (all > 0 && u.fit() > 0) {
                double xp = 0;
                for (Squad f : fallen) xp += SquadRules.lesson(u.squad().rank().tier(), f.rank().tier(), 1, true);
                Armies.learnt(level.getServer(), p, u.squad().id(), xp * u.fit() / all / parties.size());
            }
        }
    }

    /** Puts everybody away: they are a record again. */
    void clear(ServerLevel level) {
        if (crews != null) crews.clear(level);
        crews = null;
        for (Body b : bodies.values()) down.add(b.creature);
        bodies.clear();
        for (CreatureEntity c : down) {
            Armies.forget(c);
            if (!c.isRemoved()) c.discard();
        }
        down.clear();
        if (area != null) BattleBodies.clear(level, area);
        area = null;
    }
}
