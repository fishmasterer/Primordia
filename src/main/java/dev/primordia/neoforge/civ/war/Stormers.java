package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.war.AssaultLanes;
import dev.primordia.core.civ.war.AssaultRules;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.SiegeTuning;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.FieldCommand;
import dev.primordia.core.field.GroupMood;
import dev.primordia.neoforge.entity.BattleBodies;
import dev.primordia.neoforge.entity.BattleFallEvent;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.Raids;
import dev.primordia.neoforge.network.FieldGroupsPayload;
import dev.primordia.neoforge.network.FieldOrderPayload;
import dev.primordia.neoforge.network.Net;
import net.minecraft.server.MinecraftServer;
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
import java.util.Set;
import java.util.HashSet;
import java.util.UUID;

/**
 * The troops of the besiegers' parties in an assault (docs/sieges.md, "How both sides fight"): they come up from the camp's side of the city,
 * as many as have a place in the world and the next as they fall. They wait out of range for the tower or for those who ram, those who can shoot at the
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
    /** How many of those inside see to the winch before anything else. */
    private static final int OPENERS = 3;
    /** How near a tower one starts up it. */
    private static final double TOWER_FROM = 6;
    /** How far above or below somebody still stands on the same ground, and how near somebody outside has to be to be fought from inside. */
    private static final double LEVEL = 1.5, STRIKES = 2;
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
        /** Which sort of troop it is, for orders. */
        final Troop.Group sort;
        /** What its body can do at a wall and a gate. */
        final Limbs limbs;
        /** Whether it flies over a wall or digs under it, or null. */
        @Nullable
        final dev.primordia.core.civ.war.WallCross.How how;
        /** The way in it takes, whether it is one of those sent to ram a gate, where it climbs, and how high up it is there. */
        String way;
        boolean rams;
        Climbs.Climb climb;
        double up;
        /** Whether it has been inside the wall, which it doesn't leave again by itself. */
        boolean entered;
        /** Ticks it has run, or -1. */
        int runs = -1;

        Body(Party party, Squad stack, CreatureEntity creature) {
            this.party = party;
            this.stack = stack;
            this.creature = creature;
            limbs = Limbs.of(creature);
            how = Crossers.how(stack);
            sort = stack.troop().map(t -> t.role().group()).orElse(Troop.Group.LINE);
        }

        CreatureEntity creature() {
            return creature;
        }
    }

    /** Whether the waiting is over, which is never undone, and whether all who had a place have been there. */
    private boolean in, filled;
    /** Whether both sides still take their places. */
    private boolean forms;
    private int since;
    /** How strong they were against the defenders as it began, or 0 before both sides were there. */
    private double first;
    /** How many the parties were as the assault began, and the most ways in they have had at once. */
    private int began, most;
    /** The towers at the wall in this second. */
    private List<Ways.Way> docked = List.of();
    /** The parties that came, and how many of each of their stacks have run from this assault. */
    private final Map<UUID, Party> parties = new LinkedHashMap<>();
    private int came;
    private final Map<UUID, Integer> away = new LinkedHashMap<>();
    private final List<Fall> falls = new ArrayList<>();
    private final List<UUID> gone = new ArrayList<>();

    private final Map<UUID, Body> bodies = new LinkedHashMap<>();
    /** The gate that those who ram go for, and ticks until another place to climb is looked for where none was found. */
    @Nullable
    private SiegeRules.Gate ramGate;
    private int looks;
    /** What each party's leader told its troops, who works the engines, and the most there have been of each sort, how they held, and their places. */
    private final Map<UUID, StormOrders> told = new LinkedHashMap<>();
    private final EngineCrews crews = new EngineCrews();
    private final Carriers riders = new Carriers();
    private final Crossers over = new Crossers();
    private final Map<String, Integer> peaks = new LinkedHashMap<>();
    private final Map<String, GroupMood> moods = new LinkedHashMap<>();
    private final Map<Body, Vec3> places = new LinkedHashMap<>();

    /** Those who fell, until everybody is put away. */
    private final List<CreatureEntity> down = new ArrayList<>();
    /** Who is told of it. */
    private List<LivingEntity> heard = List.of();
    @Nullable
    private ServerLevel level;
    @Nullable
    private AABB area;

    static void register() {
        NeoForge.EVENT_BUS.addListener((BattleFallEvent e) -> {
            for (Sieges.Night n : Sieges.nights().values()) n.stormers.fell(e.troop(), e.killed(), e.blow());
        });
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (e.getSource().getEntity() != null) for (Sieges.Night n : Sieges.nights().values()) if ((n.stormers.over.under(e.getEntity().getUUID()) || n.stormers.friendly(n, e.getEntity(), e.getSource().getEntity()))) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            for (Sieges.Night n : Sieges.nights().values()) n.stormers.climb(n);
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

    /** Those of them on foot whom nothing keeps from climbing on a vehicle: they work no engine and climb no wall. */
    List<CreatureEntity> free() {
        return bodies.values().stream().filter(b -> b.runs < 0 && b.climb == null && !over.has(b.creature) && !crews.has(b.creature.getUUID()) && !riders.has(b.creature.getUUID()) && !b.creature.isPassenger()).map(Body::creature).toList();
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

    /** A lord's troops storm with the town's (SiegeAllies): a party like the others, that nobody of the town leads. */
    void lend(MinecraftServer server, Party p) {
        if (parties.put(p.id(), p) == null) came += Armies.number(server, p);
    }

    /** One of a party's stack, to step out: a lord's troops come in his side's colours. */
    private static CreatureEntity fighter(ServerLevel level, Party party, Squad stack) {
        return (SiegeAllies.lent(party.id()) ? SiegeAllies.fighter(level, party, stack) : Armies.fighter(level, party, stack.id())).orElse(null);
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
        heard = attackers;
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
        docked = ways.docked;
        for (Ways.Way w : docked) clearTop(level, w, g, foes);
        StormOrders lead = machinesTold(level, attackers);
        List<CreatureEntity> free = bodies.values().stream().filter(b -> b.runs < 0 && b.climb == null && !over.has(b.creature) && !b.rams && !Machines.busy(b.creature) && orders(b).of(b.sort) == null)
                .sorted(Comparator.comparingInt(b -> b.stack.rank().tier())).map(Body::creature).toList();
        List<CreatureEntity> outside = free.stream().filter(c -> !g.walled() || !Ways.inside(g, c.position())).toList();
        List<LivingEntity> foot = new ArrayList<>(attackers);
        foot.addAll(fighting());
        crews.tick(level, s, g, n, (crews.holds() ? free : outside).stream().filter(c -> !riders.has(c.getUUID())).toList(), foot, !fight.forming(), lead.machines());
        riders.tick(level, s, g, outside.stream().filter(c -> !crews.has(c.getUUID())).toList(), !fight.forming(), in, lead);
        if (!fight.forming() && !bodies.isEmpty()) in |= !g.walled() || AssaultLanes.goIn(ways.arrived, ways.opened, ways.coming || crews.brings());
        forms = fight.forming();
        stands(level, s, g, forms);
        if (gaveUp(level, s, g, n, use, foes) && fight.away() >= Assault.LEADERLESS) runAll();
        ServerPlayer player = attackers.stream().filter(ServerPlayer.class::isInstance).map(ServerPlayer.class::cast).findFirst().orElse(null);
        climbs(level, s, g, use, player);
        List<Body> openers = openers(s, g);
        for (Body b : List.copyOf(bodies.values())) {
            if (b.runs >= 0) {
                run(b, s);
                continue;
            }
            if (Machines.busy(b.creature)) continue; // out of a vehicle's way, or on to one
            boolean rides = riders.has(b.creature.getUUID());
            if (rides || crews.has(b.creature.getUUID())) {
                Vec3 to = rides ? riders.walks(b.creature.getUUID()) : crews.walks(b.creature.getUUID());
                if (to != null) {
                    aim(b.creature, foes, IN_THE_WAY);
                    if (b.creature.getTarget() == null) go(b.creature, to, 1.5);
                }
            } else if (openers.contains(b)) opens(b, s, g, foes);
            else if (b.climb == null && !over.has(b.creature)) {
                // With the walls won all of them make for the Hall's doors.
                if (foes.isEmpty() && fight.doors != null && fight.doors.struck()) go(b.creature, spread(b.creature, fight.doors.step), 2);
                else order(b, player, s, g, foes, use, ways);
            }
        }
        for (Body b : bodies.values()) {
            if (!over.under(b.creature.getUUID())) attackers.add(b.creature); // nobody sees one in the earth
            n.attackers.add(b.creature.getUUID());
        }
        over.answer(level, s, g, n, attackers);
    }

    /** A defender who got on top of a docked tower, off the wall or after somebody, is set down behind the wall: nobody could get at them there. */
    private static void clearTop(ServerLevel level, Ways.Way tower, Sieges.Geo g, List<CreatureEntity> foes) {
        if (!(level.getEntity(UUID.fromString(tower.lane().id().substring("tower/".length()))) instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity v)) return;
        var top = v.getBoundingBox().expandTowards(0, 1, 0);
        for (CreatureEntity f : foes) if (!f.isPassenger() && !Machines.busy(f) && f.getY() > v.getY() + LEVEL && !Ways.inside(g, f.position()) && top.contains(f.position())) CityGuards.behind(level, f, tower.side());
    }

    /** What the machines were told: by the leader of the first party that said anything of them. */
    private StormOrders machinesTold(ServerLevel level, List<LivingEntity> attackers) {
        for (UUID party : parties.keySet()) if (told.get(party) instanceof StormOrders o && (o.machines() != StormOrders.Machine.OWN_CALL || o.unload())) return o;
        return new StormOrders();
    }

    /** Those of them whose body climbs choose where: at more places the more they are, one a second. */
    private void climbs(ServerLevel level, Sieges.Siege s, Sieges.Geo g, List<Ways.Way> use, @Nullable ServerPlayer lead) {
        // Nobody climbs where the wall is broken, nor in a small party, which goes in by one way, if that is a gate that is open.
        if (!g.walled() || forms || !s.gaps().isEmpty() || began <= AssaultLanes.ONE_WAY && use.stream().anyMatch(w -> w.lane().open() && w.kind() != Ways.Kind.CLIMB)) return;
        List<Climbs.Climb> there = s.climbs.stream().filter(l -> l.whose == Climbs.Whose.TROOPS).toList();
        if (there.size() >= AssaultRules.climbs(climbers()) || (looks -= SiegeRules.SECOND) > 0) return;
        Vec3 from = lead != null ? lead.position() : bodies.values().stream().filter(b -> b.limbs.climb() > 0).findFirst().orElseThrow().creature.position();
        Climbs.next(level, g, Climbs.stone(level, s, g), lead == null ? Blockade.gate(s, g) : Ways.nearest(g, lead.position()), from, there).ifPresentOrElse(s.climbs::add, () -> looks = EVERY);
    }

    /** Those of them who climb and don't run. */
    private int climbers() {
        return (int) bodies.values().stream().filter(b -> b.runs < 0 && b.limbs.climb() > 0).count();
    }

    /** Whether so many of them get past the wall by climbing it, flying over it or digging under it that they go in by themselves. */
    boolean climbersEnough() {
        return climbers() >= 1 && climbers() * 4 >= standing();
    }

    /** The same of those who need no place at the wall. */
    boolean crossersEnough() {
        long many = bodies.values().stream().filter(b -> b.runs < 0 && b.how != null).count();
        return many >= 1 && many * 4 >= standing();
    }

    /** The gate that those who ram go for: the nearest to whoever leads, and that one until it falls. Null once there is a way in, or with too few of them. */
    @Nullable
    SiegeRules.Gate rams(ServerLevel level, Sieges.Siege s, Sieges.Geo g) {
        if (!g.walled() || s.wayIn()) return ramGate = null;
        long many = bodies.values().stream().filter(b -> b.runs < 0 && b.limbs.ram() > 0).count();
        if (!filled) for (Party p : parties.values()) many = Math.max(many, Limbs.of(level.getServer(), p).ram());
        if (many < SiegeTuning.now().ramLeast()) return ramGate = null;
        if (ramGate != null && !forms) return ramGate;
        ServerPlayer lead = s.led == null ? null : level.getServer().getPlayerList().getPlayer(s.led);
        return ramGate = lead == null || lead.level() != level || Sieges.flat(lead.position(), Vec3.atBottomCenterOf(s.banner)) > SiegeRules.BANNER_RANGE * 2 ? Blockade.gate(s, g) : Ways.nearest(g, lead.position());
    }

    /** Whether one of them who rams has come to a gate. */
    boolean ramming(Vec3 gate) {
        return bodies.values().stream().anyMatch(b -> b.runs < 0 && b.limbs.ram() > 0 && Sieges.flat(b.creature.position(), gate) <= Charges.REACH);
    }

    /** Those of them who are on their way up somewhere, or at the top of it. */
    List<CreatureEntity> on(Climbs.Climb l) {
        return bodies.values().stream().filter(b -> b.climb == l).map(Body::creature).toList();
    }

    /** They hold on there no longer. */
    void letGo(Climbs.Climb l) {
        for (Body b : bodies.values()) if (b.climb == l) b.climb = null;
    }

    /** Tells their courage who is new and where everybody is. */
    void feel(ServerLevel level, dev.primordia.core.battle.Nerves nerves, java.util.Set<UUID> known) {
        for (Body b : bodies.values()) {
            UUID id = b.creature.getUUID();
            if (b.runs < 0 && known.add(id)) nerves.join(id, true, b.stack.rank().tier(), false, dev.primordia.core.civ.war.RosterRules.morale(Armies.morale(level.getServer(), b.party)),
                    Hearts.of(level.getServer(), b.stack, b.creature));
            nerves.at(id, b.way, b.creature.getX(), b.creature.getY(), b.creature.getZ());
            Hearts.under(nerves, b.creature);
            Hearts.worn(nerves, b.creature);
        }
    }

    /** One has had enough. */
    void breaks(UUID id) {
        Body b = bodies.get(id);
        if (b != null && b.runs < 0) runs(b);
    }

    private void runs(Body b) {
        b.runs = 0;
        crews.leaves(b.creature);
        riders.leaves(b.creature);
    }

    /** All of them turn back. */
    void runAll() {
        for (Body b : bodies.values()) if (b.runs < 0) runs(b);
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
        CreatureEntity c = next == null ? null : fighter(level, party, next.squad());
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
        c.goalSelector.addGoal(OnFootGoal.FIRST, new OnFootGoal(c));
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
        if (level != null) crews.clear(level);
        if (level != null) riders.clear(level);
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
            CreatureEntity c = next == null ? null : fighter(level, party, next.squad());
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
        // Those who ram go to their gate, whatever else there is: a few strike, and the next step up as they fall. One who climbs too is the last to be sent.
        String gate = ramGate == null ? null : "gate/" + ramGate.name();
        List<Body> ram = gate == null ? List.of() : bodies.values().stream().filter(b -> b.runs < 0 && b.limbs.ram() > 0 && b.climb == null && !over.has(b.creature) && !crews.has(b.creature.getUUID()) && !riders.has(b.creature.getUUID()))
                .sorted(Comparator.comparing((Body b) -> !b.rams).thenComparing(b -> b.limbs.climb() > 0)).limit(Math.max(SiegeTuning.now().ramAbreast(), Math.min(2 * SiegeTuning.now().ramAbreast(), standing() / 2))).toList();
        for (Body b : bodies.values()) if (b.rams = ram.contains(b)) b.way = gate;
        int[] at = new int[ids.size()];
        for (Body b : bodies.values()) if (!b.rams) {
            int i = ids.indexOf(b.way);
            if (i >= 0) i = use.stream().map(w -> w.lane().id()).toList().indexOf(b.way);
            if (i < 0 || !fits(b, use.get(i), use)) b.way = null; else at[i]++;
        }
        for (Body b : bodies.values()) if (b.way == null) {
            int best = -1;
            for (int i = 0; i < use.size(); i++) if (fits(b, use.get(i), use) && (best < 0 || at[i] < at[best])) best = i;
            if (best < 0) continue; // it strikes at the nearest gate
            at[best]++;
            b.way = use.get(best).lane().id();
        }
        return use;
    }

    /** Whether somebody can take a way in: up the wall only one who climbs, and such a one doesn't wait at a shut gate while it can. */
    private static boolean fits(Body b, Ways.Way w, List<Ways.Way> use) {
        boolean climbs = b.limbs.climb() > 0;
        return w.kind() == Ways.Kind.CLIMB ? climbs : w.lane().open() || !climbs || use.stream().noneMatch(x -> x.kind() == Ways.Kind.CLIMB);
    }

    /** Whether they have lost too much to go on without anybody to lead them. */
    private boolean gaveUp(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Sieges.Night n, List<Ways.Way> use, List<CreatureEntity> foes) {
        if (!n.spawned || bodies.isEmpty()) return false;
        double theirs = n.reserves.left();
        for (CreatureEntity f : foes) theirs += n.who.containsKey(f.getUUID()) ? n.who.get(f.getUUID()).rank().strength() : CityGuards.isMilitia(f) ? MILITIA : 1;
        if (theirs <= 0) return false;
        double now = strength(level) / theirs;
        if (first <= 0) first = now;
        int inside = 0, open = 0;
        Set<String> led = led(level, s, g);
        for (Ways.Way w : use) {
            long all = bodies.values().stream().filter(b -> w.lane().id().equals(b.way)).count(), past = bodies.values().stream().filter(b -> w.lane().id().equals(b.way) && Ways.inside(g, b.creature.position())).count();
            if (all > 0 && (past >= 0.4 * all || led.contains(w.lane().id()))) inside++;
            if (w.lane().open()) open++;
        }
        return AssaultLanes.flee(now, first, inside, open, most);
    }

    /** How near a hero stands to those they lead. */
    private static final double LEADS = 16;

    /**
     * The ways in that a hero of the town leads: on foot among those who take it. That group doesn't give up while they stand. One hero leads
     * one way, and none from a seat: whoever drives has their one job already.
     */
    Set<String> led(ServerLevel level, Sieges.Siege s, Sieges.Geo g) {
        Set<String> out = new HashSet<>();
        Town t = dev.primordia.neoforge.civ.TownSavedData.get(level.getServer()).get(s.town).orElse(null);
        if (t == null) return out;
        List<UUID> members = dev.primordia.neoforge.civ.rival.RivalCities.members(level.getServer(), t);
        for (CreatureEntity h : level.getEntitiesOfClass(CreatureEntity.class, g.area(), c -> c.isAlive() && !c.isDowned() && c.getVehicle() == null && members.contains(c.getOwnerUUID()) && dev.primordia.neoforge.civ.hero.Heroes.of(c).isPresent()))
            bodies.values().stream().filter(b -> b.runs < 0 && b.way != null && b.creature.distanceTo(h) <= LEADS && !out.contains(b.way))
                    .min(Comparator.comparingDouble(b -> b.creature.distanceTo(h))).ifPresent(b -> out.add(b.way));
        return out;
    }

    /** One second of one who runs: back to the War Banner, and then it is a record again, whole, but not in this assault. */
    private void run(Body b, Sieges.Siege s) {
        b.creature.setTarget(null);
        Vec3 to = Vec3.atBottomCenterOf(s.banner);
        b.runs += SiegeRules.SECOND;
        if (over.has(b.creature)) return; // it comes down first
        if (b.climb == null && b.runs < dev.primordia.core.civ.war.AssaultEnd.RUNS && b.creature.position().distanceTo(to) > SAFE) {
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

    // ---- orders ----------------------------------------------------------------------------------------------------

    private StormOrders orders(Body b) {
        return told.computeIfAbsent(b.party.id(), k -> new StormOrders());
    }

    /** Whether a player's own party is in this assault. */
    boolean leads(ServerPlayer p) {
        return Armies.of(p).filter(a -> parties.containsKey(a.id())).isPresent();
    }

    /** Those of a party who still fight, by sort. */
    private Map<Troop.Group, List<Body>> sorts(UUID party) {
        Map<Troop.Group, List<Body>> out = new java.util.EnumMap<>(Troop.Group.class);
        for (Body b : bodies.values()) if (b.runs < 0 && b.party.id().equals(party)) out.computeIfAbsent(b.sort, k -> new ArrayList<>()).add(b);
        return out;
    }

    private static List<StormOrders.Sort> sorts(Map<Troop.Group, List<Body>> of) {
        return of.entrySet().stream().map(e -> new StormOrders.Sort(e.getKey(), e.getValue().size(), e.getValue().getFirst().creature.getBbWidth())).toList();
    }

    /** A leader's order to those of their troops it is for. */
    void order(ServerPlayer p, FieldOrderPayload o, Sieges.Siege s, Sieges.Geo g, Sieges.Night n) {
        Party party = Armies.of(p).orElseThrow();
        StormOrders orders = told.computeIfAbsent(party.id(), k -> new StormOrders());
        if (!orders.hears(p.serverLevel().getGameTime()) || orders.machines(o.say())) return;
        if ((o.groups() & FieldCommand.MACHINES) != 0 && o.say() == FieldCommand.Say.OWN_CALL) {
            orders.machinesOwnCall();
            return;
        }
        List<StormOrders.Sort> to = sorts(sorts(party.id())).stream().filter(x -> (o.groups() & 1 << x.sort().ordinal()) != 0).toList();
        if (to.isEmpty()) return;
        if (o.say() == FieldCommand.Say.RETREAT) {
            for (Body b : bodies.values()) if (b.runs < 0 && b.party.id().equals(party.id()) && to.stream().anyMatch(x -> x.sort() == b.sort)) runs(b);
            return;
        }
        boolean points = o.say() == FieldCommand.Say.GO || o.say() == FieldCommand.Say.FACE || o.say() == FieldCommand.Say.ATTACK;
        if (points && Math.hypot(o.x() - p.getX(), o.z() - p.getZ()) > FieldCommand.REACH + 8) return;
        Entity at = o.say() == FieldCommand.Say.ATTACK ? p.serverLevel().getEntity(o.target()) : null;
        boolean foe = at instanceof CreatureEntity c && CityGuards.standing(p.serverLevel(), n).contains(c);
        String way = points && !foe ? Ways.of(p.serverLevel(), s, g, n, dev.primordia.neoforge.clock.WorldClock.now(p.server)).pointed(s, g, o.x(), o.z()) : null;
        orders.order(o, to, way, foe ? at.getUUID() : null);
    }

    /** The place of everybody who was told to stand somewhere, and while they form up of everybody else, in ranks before the wall by sort. */
    private void stands(ServerLevel level, Sieges.Siege s, Sieges.Geo g, boolean forming) {
        places.clear();
        int row = 0;
        for (UUID party : parties.keySet()) {
            Map<Troop.Group, List<Body>> sorts = sorts(party);
            StormOrders orders = told.computeIfAbsent(party, k -> new StormOrders());
            List<StormOrders.Sort> all = sorts(sorts);
            SiegeRules.Gate gate = Blockade.gate(s, g);
            Vec3 front = g.face(gate, BEFORE + 12 * row++);
            List<FieldCommand.Spot> ranks = forming ? orders.lay(all, front.x, front.z, -gate.dx, -gate.dz, 0) : List.of();
            for (int k = 0; k < all.size(); k++) {
                Troop.Group sort = all.get(k).sort();
                StormOrders.Told t = orders.of(sort);
                if (t == null && forming) t = StormOrders.Told.at(ranks.get(k), -gate.dx, -gate.dz);
                if (t == null || t.what() != StormOrders.What.GO) continue;
                List<Body> own = sorts.get(sort);
                for (int i = 0; i < own.size(); i++) {
                    Vec3 at = orders.place(sort, t, i, own.size(), all.get(k).body());
                    places.put(own.get(i), Vec3.atBottomCenterOf(CityGuards.ground(level, new Vec3(at.x, front.y, at.z))));
                }
            }
        }
    }

    /** Tells every leader how their troops are, for the cards and the pennants of a battle. */
    void report(ServerLevel level, @Nullable dev.primordia.core.battle.Nerves nerves, int ours, int theirs, int horn) {
        for (Party party : parties.values()) {
            ServerPlayer p = Armies.player(level.getServer(), party);
            if (p == null || p.level() != level) continue;
            StormOrders orders = told.computeIfAbsent(party.id(), k -> new StormOrders());
            List<FieldGroupsPayload.Row> rows = new ArrayList<>();
            sorts(party.id()).forEach((sort, own) -> {
                String key = party.id() + "/" + sort;
                int peak = peaks.merge(key, own.size(), Math::max);
                double nerve = own.stream().mapToDouble(b -> nerves == null || nerves.of(b.creature.getUUID()) == null ? 100 : nerves.of(b.creature.getUUID()).nerve()).average().orElse(100);
                GroupMood mood = moods.merge(key, GroupMood.of(GroupMood.STEADY, nerve, false), (was, is) -> GroupMood.of(was, nerve, false));
                StormOrders.Told t = orders.of(sort);
                CreatureEntity one = own.getFirst().creature;
                rows.add(new FieldGroupsPayload.Row(sort, own.size(), peak, (int) Math.round(nerve), one.getBbWidth(), one.getBbWidth(), orders.shape(sort), false, orders.quiet(sort),
                        java.util.Optional.ofNullable(t).map(x -> x.what().shown), (float) own.stream().mapToDouble(b -> b.creature.getX()).average().orElse(0),
                        (float) own.stream().mapToDouble(b -> b.creature.getY()).average().orElse(0), (float) own.stream().mapToDouble(b -> b.creature.getZ()).average().orElse(0), mood));
            });
            Net.send(p, new FieldGroupsPayload(rows, List.of(), -1, ours, theirs, 0, horn, List.of(), true));
        }
    }

    /** What one does in this second: what its leader told its sort, or else what it thinks best. */
    private void order(Body b, @Nullable ServerPlayer lead, Sieges.Siege s, Sieges.Geo g, List<CreatureEntity> foes, List<Ways.Way> use, Ways ways) {
        CreatureEntity c = b.creature;
        StormOrders.Told t = orders(b).of(b.sort);
        boolean inside = !g.walled() || Ways.inside(g, c.position());
        Ways.Way own = use.stream().filter(w -> w.lane().id().equals(b.way)).findFirst().orElse(null);
        Vec3 place = places.get(b);
        if (t == null && place == null) {
            if (own == null && b.rams) own = ways.of(b.way);
            goes(b, lead, s, g, foes, own, inside, in || b.rams); // those who ram don't wait for the others
            return;
        }
        if (t != null) switch (t.what()) {
            case WAY -> {
                Ways.Way way = ways.of(t.way());
                if (way == null || way.kind() == Ways.Kind.CLIMB && b.limbs.climb() <= 0) way = own; // the tower was knocked out, or its body doesn't climb
                else b.way = t.way();
                goes(b, lead, s, g, foes, way, inside, true);
                return;
            }
            case CHARGE -> {
                CreatureEntity foe = t.foe() == null ? null : foes.stream().filter(f -> f.getUUID().equals(t.foe())).findFirst().orElse(null);
                if (foe != null && Math.abs(foe.getY() - c.getY()) <= HEIGHT && (!g.walled() || inside == Ways.inside(g, foe.position()))) {
                    c.setTarget(foe);
                    return;
                }
                goes(b, lead, s, g, foes, own, inside, true);
                return;
            }
            case FOLLOW -> {
                ServerPlayer p = Armies.player(level.getServer(), b.party);
                place = p == null || p.level() != level ? null : spread(c, p.position().subtract(p.getForward().multiply(3, 0, 3)));
            }
            case BACK -> place = spread(c, g.face(Blockade.gate(s, g), BEFORE + 8));
            default -> {}
        }
        // Under orders one only fights whoever comes at it, and shoots from where it stands.
        aim(c, foes, IN_THE_WAY);
        if (c.getTarget() != null) return;
        shoot(b, foes);
        if (place == null) {
            c.getNavigation().stop();
            return;
        }
        if (g.walled() && !inside && Ways.inside(g, place)) goes(b, lead, s, g, foes, own, false, true);
        else go(c, place, 1.2);
    }

    /** Those inside who open a gate for the rest while there is no way in, whoever still stands and even once nobody does: the nearest to a winch of those no leader sent elsewhere. */
    private List<Body> openers(Sieges.Siege s, Sieges.Geo g) {
        if (!g.walled() || s.wayIn()) return List.of();
        return bodies.values().stream().filter(b -> b.runs < 0 && b.climb == null && !over.has(b.creature) && Ways.inside(g, b.creature.position()) && orders(b).of(b.sort) == null && places.get(b) == null
                        && !Machines.busy(b.creature) && !crews.has(b.creature.getUUID()) && !riders.has(b.creature.getUUID()))
                .sorted(Comparator.comparingDouble(b -> b.creature.position().distanceTo(winch(b.creature, s, g)))).limit(OPENERS).toList();
    }

    /** One of them goes to the winch, and fights only whoever it sees in its way. */
    private void opens(Body b, Sieges.Siege s, Sieges.Geo g, List<CreatureEntity> foes) {
        CreatureEntity c = b.creature;
        b.entered = true;
        aim(c, foes.stream().filter(c::hasLineOfSight).toList(), IN_THE_WAY);
        if (c.getTarget() == null) go(c, winch(c, s, g), 1.5);
    }

    private static Vec3 winch(CreatureEntity c, Sieges.Siege s, Sieges.Geo g) {
        return g.winch(Ways.nearest(g, c.position()), innerFirst(s, g, c) ? g.innerRing() : g.ring());
    }

    /** One goes about the assault by itself: waits for the word, goes in by its way, and then for whoever still stands. */
    private void goes(Body b, @Nullable ServerPlayer lead, Sieges.Siege s, Sieges.Geo g, List<CreatureEntity> all, @Nullable Ways.Way way, boolean inside, boolean in) {
        CreatureEntity c = b.creature;
        b.entered |= inside;
        if (!inside && in) for (Ways.Way t : docked) if (Sieges.flat(c.position(), t.spot()) <= TOWER_FROM) way = t;
        // Beside a docked tower one goes over, whoever stands on top of it: they can't be got at from below.
        boolean over = !inside && in && way != null && way.kind() == Ways.Kind.TOWER && way.lane().open() && Sieges.flat(c.position(), way.spot()) <= TOWER_FROM;
        List<CreatureEntity> foes = over ? all.stream().filter(f -> Math.abs(f.getY() - c.getY()) <= LEVEL).toList() : b.entered && g.walled() ? within(c, g, all) : all;
        // On the way in only whoever stands in it is fought, and nobody stops to shoot.
        aim(c, foes, inside ? SIGHT : IN_THE_WAY);
        if (c.getTarget() != null) return;
        if (inside) {
            // Whoever is in opens the gate from inside, until one is open; then for the nearest who still stands, wherever that is.
            if (g.walled() && !s.wayIn()) go(c, winch(c, s, g), 1.5);
            else {
                shoot(b, foes);
                foes.stream().min(Comparator.comparingDouble(f -> f.distanceTo(c) + (Math.abs(f.getY() - c.getY()) > HEIGHT ? UP_THERE : 0))).ifPresent(f -> go(c, f.position(), 3));
            }
            return;
        }
        if (!in) {
            go(c, spread(c, way == null ? g.face(Blockade.gate(s, g), BEFORE) : way.waits()), 2.5);
            shoot(b, foes);
            return;
        }
        if (b.how != null && g.walled() && this.over.start(level, s, g, c, b.how, heard)) return;
        if (way == null) { // nothing to go in by: at the nearest gate, with their own blows
            go(c, g.face(lead == null ? Blockade.gate(s, g) : Ways.nearest(g, lead.position()), 2), 1.5);
            return;
        }
        switch (way.kind()) {
            case GATE -> go(c, way.lane().open() ? g.face(way.side(), -4) : way.spot(), 1.5);
            case BREACH -> go(c, way.spot().lerp(way.hold(), 1.5), 1.5); // 4 blocks inside
            case CLIMB -> {
                // Each takes one of that side's places by its own number, so that all of them are used.
                Climbs.Climb l = way.climbs().get(Math.floorMod(c.getId(), way.climbs().size()));
                if (!l.at(c, Climbs.UP_FROM)) go(c, Vec3.atBottomCenterOf(l.foot), 1);
                else if (bodies.values().stream().noneMatch(x -> x.climb == l && x.up < Climbs.APART)) {
                    b.climb = l;
                    b.up = 0;
                }
            }
            case TOWER -> {
                if (!way.lane().open() || Sieges.flat(c.position(), way.spot()) > TOWER_FROM) go(c, way.spot(), 3);
                else {
                    Vec3 inner = Sieges.overTheWall(level, c, g, way.side());
                    c.getNavigation().stop();
                    c.teleportTo(inner.x, inner.y, inner.z);
                }
            }
        }
    }

    /** Whom one who has got in goes for: whoever stands inside too or strikes at it, so that nobody is drawn out by the gate again; and those outside once nobody else is left. */
    private static List<CreatureEntity> within(CreatureEntity c, Sieges.Geo g, List<CreatureEntity> foes) {
        if (foes.stream().noneMatch(f -> Ways.inside(g, f.position()))) return foes;
        return foes.stream().filter(f -> Ways.inside(g, f.position()) || f.distanceTo(c) <= STRIKES).toList();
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
    private void shoot(Body b, List<CreatureEntity> foes) {
        CreatureEntity c = b.creature;
        if (forms || orders(b).quiet(b.sort) || !GuardPosts.shoots(c) || level.getGameTime() / Sieges.SECOND % SHOOTS != Math.floorMod(c.getId(), SHOOTS)) return;
        foes.stream().filter(f -> f.distanceTo(c) <= GuardPosts.range(c) && c.hasLineOfSight(f)).min(Comparator.comparingDouble(f -> f.distanceToSqr(c))).ifPresent(f -> {
            c.getLookControl().setLookAt(f, 30, 30);
            GuardPosts.shoot(c, f);
        });
    }

    /** One tick of those who climb: up, each as fast as its body does, and with nobody at the top to fight down on the inside without harm. */
    private void climb(Sieges.Night n) {
        if (level == null) return;
        for (Body b : List.copyOf(bodies.values())) if (over.has(b.creature) && b.creature.isAlive()) over.move(level, n, b.creature);
        for (Body b : List.copyOf(bodies.values())) {
            Climbs.Climb l = b.climb;
            if (l == null) continue;
            CreatureEntity c = b.creature;
            c.fallDistance = 0;
            if (l.gone) {
                b.climb = null;
                continue;
            }
            b.up += Climbs.speed(b.limbs);
            if (b.up < l.rise()) {
                Climbs.hold(c, l, b.up);
                continue;
            }
            Vec3 top = l.top();
            CreatureEntity guard = CityGuards.onWall(level, n, top, IN_THE_WAY).orElse(null);
            if (guard != null) {
                c.setPos(top);
                c.setTarget(guard);
                continue; // it stands at the top, where it keeps the others from being thrown down, until that guard is beaten
            }
            Vec3 in = Vec3.atBottomCenterOf(CityGuards.ground(level, l.inside()));
            c.teleportTo(in.x, in.y, in.z);
            b.climb = null;
        }
    }

    private void fell(CreatureEntity c, boolean killed, @Nullable net.minecraft.world.damagesource.DamageSource blow) {
        Body b = bodies.remove(c.getUUID());
        if (b == null || level == null) return;
        crews.leaves(c);
        riders.leaves(c);
        over.leaves(c);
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
        ramGate = null;
        crews.clear(level);
        riders.clear(level);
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
