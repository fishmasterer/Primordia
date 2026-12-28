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
import dev.primordia.neoforge.util.Notify;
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
 * The troops of the besiegers' parties in an assault (docs/sieges.md, "How both sides fight"): so many step out of the record beside their
 * leader, and the next when one falls. They wait out of range for the ram or the tower, those who can shoot at the walls; then all go in at
 * once, by every way there is, open the gates from inside, and give up when too few of them are left. With their leader inside they keep up
 * with them. Who falls is written down at once. The rules are {@link AssaultLanes}.
 */
final class Stormers {
    /** The most in the city at one time, all parties together, and how many step out in a second. */
    static final int OUT = 40, A_SECOND = 4;
    /** How far one looks for a defender, inside and on its way in, how far above or below itself, and how far it lets its leader get. */
    private static final double SIGHT = 20, IN_THE_WAY = 5, HEIGHT = 5, KEEPS_UP = 6;
    /** How near a ladder's foot or a tower one starts up it, how fast it climbs, and how far apart two of them are on a ladder. */
    private static final double UP_FROM = 2.5, TOWER_FROM = 6, CLIMBS = 0.15, APART = 2.5;
    /** They spread out over the defenders. So many go for one at no cost; each more who goes for the same one makes it count as this many blocks further off. */
    private static final int TOGETHER = 2;
    private static final double CROWDED = 6;
    /** What one of the militia is worth, against a Guard's 1. */
    private static final double MILITIA = 0.5;
    /** Seconds between two shots, and those that beaten troops run before they are out of the fight. */
    private static final int SHOOTS = 2, RUNS = 12;

    /** One in the world: whose party, which of its stacks, and who leads it. */
    private static final class Body {
        final Party party;
        final Squad stack;
        final UUID leader;
        final CreatureEntity creature;
        /** The way in it takes, the ladder it is on, and how high up it. */
        String way;
        SiegeLadders.Ladder ladder;
        double up;

        Body(Party party, Squad stack, UUID leader, CreatureEntity creature) {
            this.party = party;
            this.stack = stack;
            this.leader = leader;
            this.creature = creature;
        }

        CreatureEntity creature() {
            return creature;
        }
    }

    /** How near the War Banner a leader fetches those who ran. */
    private static final double FETCH = 12;

    /** Whether the waiting is over, which is never undone, and for how many seconds they have been running, or -1. */
    private boolean in;
    private int running = -1;
    /** Whether some who ran wait at the banner for a leader. */
    private boolean waits;
    /** How strong they were against the defenders as it began, or 0 before both sides were there; and the least the defenders have been worth: whoever joins them later was counted from the start or doesn't count. */
    private double first, theirs = Double.MAX_VALUE;
    /** How many the parties were as the assault began, and the most ways in they have had at once. */
    private int began, most;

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
            for (Sieges.Night n : Sieges.nights().values()) n.stormers.fell(e.troop(), e.killed());
        });
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (e.getSource().getEntity() != null) for (Sieges.Night n : Sieges.nights().values()) if (n.stormers.friendly(n, e.getEntity(), e.getSource().getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            for (Sieges.Night n : Sieges.nights().values()) n.stormers.climb();
        });
    }

    boolean has(Entity e) {
        return bodies.containsKey(e.getUUID());
    }

    /** Whether they have been sent in, and whether they have given up (tests). */
    boolean sentIn() {
        return in;
    }

    boolean beaten() {
        return running >= 0;
    }

    int count() {
        return bodies.size();
    }

    List<CreatureEntity> all() {
        return bodies.values().stream().map(Body::creature).toList();
    }

    /** One second: some step out, everyone is sent somewhere, and all of them count among the {@code attackers}. */
    void tick(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Sieges.Night n, Town t, List<LivingEntity> attackers, Ways ways) {
        this.level = level;
        area = g.area();
        for (Body b : List.copyOf(bodies.values())) if (b.creature.isRemoved() || !b.creature.isAlive()) fell(b.creature, false); // gone some other way
        List<ServerPlayer> leaders = attackers.stream().filter(ServerPlayer.class::isInstance).map(ServerPlayer.class::cast).toList();
        fetch(level, s, t);
        int more = running >= 0 ? 0 : A_SECOND, party0 = 0;
        for (ServerPlayer p : leaders) {
            Party party = Armies.with(p).filter(x -> x.town().equals(t.id())).orElse(null);
            if (party != null) party0 += Armies.units(level.getServer(), party).stream().mapToInt(Armies.Unit::fit).sum();
            while (party != null && more > 0 && bodies.size() < OUT && stepOut(level, p, party)) more--;
        }
        List<CreatureEntity> foes = CityGuards.standing(level, n);
        began = Math.max(began, party0);
        List<Ways.Way> use = take(ways, began);
        most = Math.max(most, use.size());
        in |= !g.walled() || AssaultLanes.goIn(ways.arrived, ways.opened, ways.coming);
        if (running < 0 && gaveUp(level, g, n, use, leaders, foes)) {
            running = 0;
            for (ServerPlayer p : leaders) Notify.alert(p, "civ.storm.troops_run");
        }
        if (running >= 0) {
            if (crews != null) crews.clear(level);
            run(s);
            return;
        }
        ladders(level, s, g, leaders);
        for (Body b : bodies.values()) {
            if (b.ladder != null || crews != null && crews.has(b.creature)) continue;
            if (!(level.getEntity(b.leader) instanceof ServerPlayer p) || !p.isAlive() || !area.contains(p.position())) {
                b.creature.setTarget(null);
                continue; // they hold where they are until somebody leads them again
            }
            order(b, p, s, g, foes, use);
        }
        for (Body b : bodies.values()) {
            attackers.add(b.creature);
            n.attackers.add(b.creature.getUUID());
        }
    }

    /** Some of them carry the camp's ladders to the wall, more the more they are, and those that fell again. One crew sets out a second. */
    private void ladders(ServerLevel level, Sieges.Siege s, Sieges.Geo g, List<ServerPlayer> leaders) {
        if (!g.walled() || leaders.isEmpty()) return;
        if (crews == null) crews = new LadderCrews(SiegeLadders.stock(s));
        List<SiegeLadders.Ladder> there = new ArrayList<>(s.ladders);
        SiegeLadders.loose(s.city).stream().filter(l -> l.phase == SiegeLadders.Phase.RISES).forEach(there::add);
        crews.places().stream().filter(l -> !there.contains(l)).forEach(there::add);
        if (there.size() >= Math.min(LADDERS, 1 + bodies.size() / PER_LADDER)) return;
        List<CreatureEntity> free = bodies.values().stream().filter(b -> b.ladder == null && !crews.has(b.creature) && b.creature.getTarget() == null && !b.creature.isDowned() && !Ways.inside(g, b.creature.position()))
                .map(Body::creature).toList();
        if (free.size() < LadderCrews.LEAST) return;
        Vec3 from = free.getFirst().position();
        if (crews.stock().nearest(level, from) == null) return;
        SiegeLadders.next(level, g, SiegeLadders.stone(level, s, g), Ways.nearest(g, leaders.getFirst().position()), from, there).ifPresent(to -> crews.send(level, to, free));
    }

    /** The most ladders troops keep at the wall, and how many of them it takes for one more. */
    private static final int LADDERS = 4, PER_LADDER = 8;

    /** A leader who comes to the War Banner takes those who ran in again: from then on it is as if they had just come. */
    private void fetch(ServerLevel level, Sieges.Siege s, Town t) {
        waits = false;
        if (running < RUNS) return;
        Vec3 banner = Vec3.atBottomCenterOf(s.banner);
        for (ServerPlayer p : level.players()) {
            Party party = Armies.of(p).filter(x -> x.town().equals(t.id())).orElse(null);
            int fit = party == null ? 0 : Armies.number(level.getServer(), party);
            if (fit == 0) continue;
            waits = true;
            if (!p.isAlive() || p.isSpectator() || Armies.with(p).isEmpty() || !p.position().closerThan(banner, FETCH)) continue;
            running = -1;
            first = 0;
            theirs = Double.MAX_VALUE;
            began = most = 0;
            waits = false;
            Notify.alert(p, "civ.storm.troops_back", fit);
            return;
        }
    }

    /** Whether some who ran wait at the War Banner. */
    boolean waits() {
        return waits;
    }

    /** The next of a party steps out beside its leader, from the best stack that has somebody left. */
    private boolean stepOut(ServerLevel level, ServerPlayer p, Party party) {
        Armies.Unit next = Armies.units(level.getServer(), party).stream()
                .filter(u -> u.fit() > bodies.values().stream().filter(b -> b.party.id().equals(party.id()) && b.stack.id().equals(u.squad().id())).count())
                .max(Comparator.comparingInt(u -> u.squad().rank().tier())).orElse(null);
        CreatureEntity c = next == null ? null : Armies.fighter(level, party, next.squad().id()).orElse(null);
        if (c == null) return false;
        double turn = bodies.size() * Math.PI * 2 / 6, out = 1.5 + bodies.size() / 6 * 0.8;
        Vec3 at = p.position().add(Math.cos(turn) * out, 0, Math.sin(turn) * out);
        c.moveTo(at.x, at.y, at.z, p.getYRot(), 0);
        if (!level.noCollision(c)) c.moveTo(p.getX(), p.getY(), p.getZ(), p.getYRot(), 0);
        c.enterBattle(next.squad().rank().tier(), Armies.healer(level.getServer(), party), true);
        CityGuards.harder(c);
        c.setNoAi(false);
        bodies.put(c.getUUID(), new Body(party, next.squad(), p.getUUID(), c));
        if (level.addFreshEntity(c)) {
            c.addTag(Raids.RAIDER_TAG); // keeps plant-eaters from fleeing people
            return true;
        }
        bodies.remove(c.getUUID());
        Armies.forget(c);
        return false;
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

    /** Whether they have lost too much to go on, all of the party counted and each player as one Guard, and the militia with the defenders before it comes. */
    private boolean gaveUp(ServerLevel level, Sieges.Geo g, Sieges.Night n, List<Ways.Way> use, List<ServerPlayer> leaders, List<CreatureEntity> foes) {
        if (leaders.isEmpty()) return false; // they hold where they are until somebody leads them again
        Map<UUID, Party> parties = new LinkedHashMap<>();
        for (Body b : bodies.values()) parties.putIfAbsent(b.party.id(), b.party);
        for (ServerPlayer p : leaders) Armies.with(p).ifPresent(x -> parties.putIfAbsent(x.id(), x));
        double ours = leaders.size(), up = n.rallied ? 0 : GuardRules.militia(n.garrison) * MILITIA;
        for (Party party : parties.values()) for (Armies.Unit u : Armies.units(level.getServer(), Armies.get(level.getServer(), party.id()).orElse(party))) ours += u.fit() * u.squad().rank().strength();
        for (CreatureEntity f : foes) up += n.who.containsKey(f.getUUID()) ? n.who.get(f.getUUID()).rank().strength() : f.getPersistentData().getString("PrimordiaCityRole").equals(Sieges.MILITIA) ? MILITIA : 1;
        if (foes.isEmpty()) return false;
        for (Squad s : n.pool) up += s.rank().strength(); // those who still wait to step in
        theirs = Math.min(theirs, up);
        if (bodies.isEmpty() || theirs <= 0) return false;
        double now = ours / theirs;
        if (first <= 0) first = now;
        int inside = 0, open = 0;
        for (Ways.Way w : use) {
            long all = bodies.values().stream().filter(b -> w.lane().id().equals(b.way)).count(), past = bodies.values().stream().filter(b -> w.lane().id().equals(b.way) && Ways.inside(g, b.creature.position())).count();
            if (all > 0 && past >= 0.4 * all) inside++;
            if (w.lane().open()) open++;
        }
        return AssaultLanes.flee(now, first, inside, open, most);
    }

    /** One second of beaten troops: back to the War Banner, and then they are a record again. */
    private void run(Sieges.Siege s) {
        Vec3 to = Vec3.atBottomCenterOf(s.banner);
        for (Body b : List.copyOf(bodies.values())) {
            b.creature.setTarget(null);
            if (running >= RUNS || b.ladder != null) {
                bodies.remove(b.creature.getUUID());
                Armies.forget(b.creature);
                b.creature.discard();
            } else b.creature.getNavigation().moveTo(to.x, to.y, to.z, 1.3);
        }
        running++;
    }

    /** Whether the way from somewhere in a castle's yard to its gate still leads through the shut inner gate: that one is opened first. */
    private static boolean innerFirst(Sieges.Siege s, Sieges.Geo g, CreatureEntity c) {
        Sieges.Night n = Sieges.nights().get(s.city);
        return g.oneGate() && n != null && !Sieges.anyOpen(n.innerOpen) && g.line().along(g.gates().getFirst(), c.getX() - g.x(), c.getZ() - g.z()) < g.innerRing();
    }

    /** What one does in this second. */
    private void order(Body b, ServerPlayer p, Sieges.Siege s, Sieges.Geo g, List<CreatureEntity> foes, List<Ways.Way> use) {
        CreatureEntity c = b.creature;
        boolean inside = !g.walled() || Ways.inside(g, c.position()), leads = !g.walled() || Ways.inside(g, p.position());
        Ways.Way way = use.stream().filter(w -> w.lane().id().equals(b.way)).findFirst().orElse(null);
        // On the way in only whoever stands in it is fought, and nobody stops to shoot.
        double sight = inside ? SIGHT : IN_THE_WAY;
        if (!(c.getTarget() instanceof CreatureEntity f && f.isAlive() && !f.isDowned() && foes.contains(f) && f.distanceTo(c) <= sight + 4)) {
            c.setTarget(foes.stream().filter(f -> f.distanceTo(c) <= sight && Math.abs(f.getY() - c.getY()) <= HEIGHT)
                    .min(Comparator.comparingDouble(f -> f.distanceTo(c) + CROWDED * Math.max(0, on(f) + 1 - TOGETHER))).orElse(null));
        }
        if (c.getTarget() != null) return;
        if (inside) {
            // Whoever is in opens the gate from inside, until one is open; then to their leader, or on to the square.
            SiegeRules.Gate gate = Ways.nearest(g, c.position());
            if (g.walled() && !Sieges.anyOpen(s.open) && s.breach == null) go(c, g.winch(gate, innerFirst(s, g, c) ? g.innerRing() : g.ring()), 1.5);
            else go(c, leads ? p.position() : Vec3.atBottomCenterOf(g.bell()), KEEPS_UP);
            return;
        }
        if (!in) {
            Vec3 at = way == null ? p.position() : way.waits();
            go(c, spread(c, at), 2.5);
            shoot(c, foes);
            return;
        }
        if (way == null) { // nothing to go in by: at the nearest gate, with their own blows
            go(c, g.face(Ways.nearest(g, p.position()), 2), 1.5);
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

    private void fell(CreatureEntity c, boolean killed) {
        Body b = bodies.remove(c.getUUID());
        if (b == null || level == null) return;
        if (crews != null) crews.release(c);
        Armies.fell(level.getServer(), b.party, b.stack.id(), killed);
        down.add(c);
    }

    /** Whether a blow is one among the besiegers, which does nothing. */
    private boolean friendly(Sieges.Night n, LivingEntity to, Entity by) {
        if (!has(by) && !has(to) || by == to) return false;
        return n.attackers.contains(by.getUUID()) && n.attackers.contains(to.getUUID());
    }

    /** What the besiegers' troops learnt from the defenders who lie there, shared among those of each party who came. */
    void taught(ServerLevel level, List<Squad> fallen) {
        Map<UUID, Party> parties = new LinkedHashMap<>();
        for (Body b : bodies.values()) parties.putIfAbsent(b.party.id(), b.party);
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
