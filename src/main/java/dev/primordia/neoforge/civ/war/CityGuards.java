package dev.primordia.neoforge.civ.war;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.AssaultRules;
import dev.primordia.core.civ.war.BlockadeRules;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.SiegeTuning;
import dev.primordia.core.companion.ChampionRules;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.SignatureMoves;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A besieged city's defenders (civilization-win-routes.md 4.5 and 5.2): its garrison split between wall, gates and
 * square, each with a kit; they fall back a line at 30% health, get up once 40 s after going down, rally with a militia
 * at half meter, and the chief stands by the bell with two honour guards at full meter.
 */
final class CityGuards {
    private CityGuards() {}

    static final ResourceLocation SIEGE_BLOW = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "siege_blow");
    static final ResourceLocation MILITIA_DAMAGE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "militia_damage");

    /** guard → what it does tonight. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Duty>> duties = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: tonight's guard duties, set again when a siege night starts
    /** guard → the attacker it has taken. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, UUID>> taken = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: who each guard is fighting now
    /** guard → game time it gets up; guards that have had their one recovery. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> gettingUp = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a downed guard's timer, a restart gets it up
    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> recovered = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashSet<>()); // memory-only: tonight's one recovery

    /** A defender's line, its post on that line, and whether it charges (rally) rather than holds. */
    static final class Duty {
        final UUID city;
        final Sieges.Geo geo;
        SiegeRules.Gate gate;
        GuardRules.Line line;
        BlockPos post;
        boolean charge, fellBack, sally;
        /** Goes for whoever is at the way in it holds, to take it back ({@link LaneGuards}). */
        boolean retakes;
        /** Come from an ally: no part of the city's own first wave. */
        boolean relief;
        /** Where it stood before it was sent to the top of a climb, or null. */
        BlockPos home;
        /** Crew of one of the city's engines: stays by it, and shoots its own bow only while the engine has no work. */
        boolean engine;
        long busyUntil;
        /** Has lost heart and runs to its post, which is the hall; goes for somebody inside the walls; and when it last struck, shot or was struck. */
        boolean runs, hunts;
        long struck;

        Duty(UUID city, Sieges.Geo geo, SiegeRules.Gate gate, GuardRules.Line line, BlockPos post) {
            this.city = city;
            this.geo = geo;
            this.gate = gate;
            this.line = line;
            this.post = post;
        }
    }

    static void reset() {
        duties.get().clear();
        taken.get().clear();
        gettingUp.get().clear();
        recovered.get().clear();
    }

    // ---- placing them ------------------------------------------------------------------------------------------------

    /** The garrison takes its lines: a third on the wall by the gates, a third in the gateways, the rest in the square. */
    static void garrison(MinecraftServer server, ServerLevel level, Sieges.Siege s, RivalCity c, Sieges.Geo g, Sieges.Night n) {
        long online = TownSavedData.get(server).onlineDays(s.town);
        int loyalty = RivalCityData.get(server).standing(c.id(), s.town, online).footing();
        int guards = SiegeRules.defending(c.guards(WorldClock.day(server)), loyalty);
        if (c.trait() == dev.primordia.core.civ.rival.RivalTrait.MERCHANT) { // hires guards with its wealth
            int hires = SiegeRules.hires(c.amount(dev.primordia.core.sim.Resource.WEALTH), guards);
            RivalCities.takeStock(server, c.id(), dev.primordia.core.sim.Resource.WEALTH, (long) hires * SiegeRules.HIRE_COST);
            guards += hires;
        }
        n.garrison = guards;
        n.pool.clear();
        n.pool.addAll(CityTroops.defenders(server, c, guards)); // those hired are nobody's troops
        boolean storm = n.fight != null;
        if (storm) {
            man(level, s, c, g, n, guards);
            return;
        }
        if (c.trait() == dev.primordia.core.civ.rival.RivalTrait.MARTIAL) sally(level, s, c, g, n);
        if (c.trait() == dev.primordia.core.civ.rival.RivalTrait.MARTIAL) guards = Math.max(0, guards - SiegeRules.SALLY); // they went out
        int out = Math.min(guards, GuardRules.AT_ONCE);
        GuardRules.Split split = GuardRules.split(out, g.walled()), more = GuardRules.split(guards - out, g.walled());
        if (g.keep()) { // the square is far behind the gate: its guards come into the street as it is fought for
            more = new GuardRules.Split(more.wall(), more.gate(), more.square() + split.square());
            split = new GuardRules.Split(split.wall(), split.gate(), 0);
        }
        take(level, s, c, g, n, split, guards);
        if (more.total() == 0) n.pool.clear();
    }

    /**
     * In an assault everybody defends the ways in: those who shoot are on the wall, as many as there are posts, and the rest behind the gates, or in the
     * streets of a place without walls. The militia is among them. Whoever has no place in the world yet waits.
     */
    private static void man(ServerLevel level, Sieges.Siege s, RivalCity c, Sieges.Geo g, Sieges.Night n, int guards) {
        int militia = GuardRules.militia(guards), all = guards + militia;
        int out = dev.primordia.core.civ.war.AssaultEnd.places(n.besiegers, all)[1], citizens = all == 0 ? 0 : (int) Math.round(militia * (out / (double) all)), own = out - citizens;
        int bows = (int) n.pool.stream().filter(q -> q.troop().filter(t -> t.role().kit() == GuardRules.Kit.WATCHER).isPresent()).count();
        int wall = !g.walled() ? 0 : Math.min(g.line().posts().size(), Math.min(own * 2 / 3, Math.max(Math.max(bows, own / 3), CityEngines.crews(s, c, g)))); // a small garrison crews its engines first
        take(level, s, c, g, n, new GuardRules.Split(wall, g.walled() ? own - wall : 0, g.walled() ? 0 : own), guards);
        for (int i = 0; i < citizens; i++) {
            SiegeRules.Gate gate = g.walled() ? g.gates().get(i % g.gates().size()) : SiegeRules.Gate.values()[i % 4];
            citizen(level, c, g, n, gate, g.walled() ? GuardRules.Line.GATE : GuardRules.Line.SQUARE, g.walled() ? ground(level, g.face(gate, -3)) : squareSpot(level, g, gate));
        }
        n.rallied = true;
        n.reserves.wait(guards - own, militia - citizens);
    }

    private static void take(ServerLevel level, Sieges.Siege s, RivalCity c, Sieges.Geo g, Sieges.Night n, GuardRules.Split split, int guards) {
        List<SiegeRules.Gate> gates = g.gates();
        // Watchers on the wall posts: tower tops first, then the gatehouse roofs, a second round a block over.
        List<dev.primordia.core.civ.war.Walls.Post> posts = g.line().posts(); // where one side is stormed, that side first
        dev.primordia.core.civ.CityKit kit = RivalCityWorld.kit(level, c);
        int[][] shift = {{0, 0}, {1, 0}, {0, 1}, {-1, 0}, {0, -1}};
        // The wall's guards go to the engines first; the rest take the posts no engine stands on.
        int onEngines = CityEngines.raise(level, s, c, g, n, kit, split.wall(), guards);
        List<CityEngines.Engine> engines = n.engines;
        posts = posts.stream().filter(p -> engines.stream().noneMatch(e -> e.place.dx() == p.dx() && e.place.dz() == p.dz())).toList();
        for (int i = 0; i < split.wall() - onEngines && !posts.isEmpty(); i++) {
            dev.primordia.core.civ.war.Walls.Post p = posts.get(i % posts.size());
            int[] d = shift[(i / posts.size()) % shift.length];
            SiegeRules.Gate gate = g.toward(p.dx(), p.dz());
            int up = g.line().perch(kit, p.gatehouse());
            BlockPos top = new BlockPos(g.x() + p.dx() + d[0], g.y() + up, g.z() + p.dz() + d[1]);
            post(level, c, g, n, Sieges.GUARD, GuardRules.Kit.WATCHER, gate, GuardRules.Line.WALL, top); // one that can't shoot holds the top as a Warden
            n.reserves.placed(GuardRules.Line.WALL, gate, top);
        }
        Map<Vec3, List<CreatureEntity>> at = new java.util.LinkedHashMap<>();
        for (int i = 0; i < split.gate(); i++) {
            // A breach is held as a gate is, and first of all.
            List<Breaches.Breach> gaps = s.gaps();
            Breaches.Breach gap = i % 5 < gaps.size() ? gaps.get(i % 5) : null;
            SiegeRules.Gate gate = gap != null ? gap.gate() : gates.get((i - Math.min(i % 5 + 1, gaps.size()) - i / 5 * gaps.size()) % gates.size());
            Vec3 hold = gap != null ? gap.face(-2) : g.face(gate, -2);
            CreatureEntity e = post(level, c, g, n, Sieges.GUARD, GuardRules.Kit.WARDEN, gate, GuardRules.Line.GATE, ground(level, hold));
            if (e == null) n.reserves.placed(GuardRules.Line.GATE, gate, ground(level, hold));
            else at.computeIfAbsent(hold, k -> new ArrayList<>()).add(e);
        }
        at.forEach((hold, who) -> { // in lines from the start
            SiegeRules.Gate gate = duties.get().get(who.getFirst().getUUID()).gate;
            List<BlockPos> places = LaneGuards.lines(level, hold, false, gate, who, who.size());
            for (int i = 0; i < who.size(); i++) {
                BlockPos to = places.get(Math.min(i, places.size() - 1));
                duties.get().get(who.get(i).getUUID()).post = to;
                who.get(i).moveTo(Vec3.atBottomCenterOf(to));
                n.reserves.placed(GuardRules.Line.GATE, gate, to);
            }
        });
        for (int i = 0; i < split.square(); i++) {
            SiegeRules.Gate gate = SiegeRules.Gate.values()[i % 4];
            BlockPos spot = squareSpot(level, g, gate);
            post(level, c, g, n, Sieges.GUARD, GuardRules.Kit.BRAWLER, gate, GuardRules.Line.SQUARE, spot);
            n.reserves.placed(GuardRules.Line.SQUARE, gate, spot);
        }
    }

    /** One of the reserve steps in: up on the wall at once, and else from the street behind the gate on that side. */
    @javax.annotation.Nullable
    static CreatureEntity comesUp(ServerLevel level, RivalCity c, Sieges.Geo g, Sieges.Night n, SiegeRules.Gate gate, GuardRules.Line line, BlockPos post, boolean soldier) {
        GuardRules.Kit kit = line == GuardRules.Line.WALL ? GuardRules.Kit.WATCHER : line == GuardRules.Line.GATE ? GuardRules.Kit.WARDEN : GuardRules.Kit.BRAWLER;
        CreatureEntity e = soldier ? post(level, c, g, n, Sieges.GUARD, kit, gate, line, post) : citizen(level, c, g, n, gate, line, post);
        if (e == null || line == GuardRules.Line.WALL) return e;
        BlockPos from = ground(level, g.keep() && line == GuardRules.Line.GATE ? g.innerFace(gate, -4) : g.street(gate));
        e.teleportTo(from.getX() + 0.5, from.getY(), from.getZ() + 0.5);
        return e;
    }

    /** Takes one who lies there out of the fight for whoever steps in. */
    static void carryOff(ServerLevel level, Sieges.Night n) {
        for (CreatureEntity e : all(level, n)) {
            Duty d = duties.get().get(e.getUUID());
            if (!e.isDowned() || d == null || d.engine) continue;
            fallen(n, e);
            return;
        }
    }

    /** Everybody who defended the walls is put away: whoever lies there is written down with the fallen later. */
    static void clearField(ServerLevel level, Sieges.Night n) {
        Machines.end(level, n);
        for (CreatureEntity e : all(level, n)) if (e.isDowned()) fallen(n, e); else leaves(n, e);
        for (UUID id : List.copyOf(n.guards)) forget(id);
        n.guards.clear();
        n.who.clear();
        CityEngines.lower(level, n);
        Sortie.end(level, n);
        Harbours.end(level, n);
    }

    private static void fallen(Sieges.Night n, CreatureEntity e) {
        var squad = leaves(n, e);
        if (squad != null) n.reserves.carried.add(squad);
    }

    /** One goes out of the world. Returns which of the city's troops it was, if any. */
    @javax.annotation.Nullable
    static dev.primordia.core.civ.war.Squad leaves(Sieges.Night n, CreatureEntity e) {
        forget(e.getUUID());
        n.guards.remove(e.getUUID());
        e.discard();
        return n.who.remove(e.getUUID());
    }

    private static void forget(UUID id) {
        duties.get().remove(id);
        taken.get().remove(id);
        gettingUp.get().remove(id);
        recovered.get().remove(id);
        GuardPosts.forgetKit(id);
    }

    /** How many stand on a line, those included who have gone from it to the top of a climb or a way in. */
    static int on(ServerLevel level, Sieges.Night n, GuardRules.Line line) {
        int up = 0;
        for (CreatureEntity e : standing(level, n)) {
            Duty d = duties.get().get(e.getUUID());
            if (d != null && d.line == line && !d.engine && !d.sally && !d.runs) up++;
        }
        return up;
    }

    /** A Martial city sends guards out of its nearest gate for the War Banner. */
    static void sally(ServerLevel level, Sieges.Siege s, RivalCity c, Sieges.Geo g, Sieges.Night n) {
        SiegeRules.Gate near = g.door(SiegeRules.Gate.NORTH);
        double best = Double.MAX_VALUE;
        for (SiegeRules.Gate gate : g.gates()) {
            double d = Sieges.flat(g.face(gate, 2), Vec3.atBottomCenterOf(s.banner));
            if (d < best) { best = d; near = gate; }
        }
        for (int i = 0; i < SiegeRules.SALLY; i++) {
            BlockPos at = ground(level, g.walled() ? g.face(near, 2 + i) : g.face(near, -(g.ring() - dev.primordia.core.civ.rival.RivalCityLayout.SQUARE) + i));
            CreatureEntity e = post(level, c, g, n, Sieges.GUARD, GuardRules.Kit.BRAWLER, near, GuardRules.Line.WALL, s.banner);
            if (e == null) continue;
            e.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            duties.get().get(e.getUUID()).sally = true;
        }
    }

    /** Whether a sallying guard stands by the banner, on its feet. */
    static boolean atBanner(ServerLevel level, Sieges.Night n, BlockPos banner) {
        // A banner walled in can't be kept from the sally that way (playtest 19 Dec): they tear through from further off.
        double reach = sealed(level, banner) ? SiegeRules.AT_BANNER + 4 : SiegeRules.AT_BANNER;
        for (CreatureEntity e : standing(level, n)) {
            Duty d = duties.get().get(e.getUUID());
            if (d != null && d.sally && e.position().distanceTo(Vec3.atBottomCenterOf(banner)) <= reach) return true;
        }
        return false;
    }

    /** Whether a War Banner is boxed in: every side of it and the block above it are solid. */
    static boolean sealed(ServerLevel level, BlockPos banner) {
        if (!level.isLoaded(banner)) return false;
        for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos side = banner.relative(dir);
            if (!level.getBlockState(side).isCollisionShapeFullBlock(level, side)) return false;
        }
        BlockPos top = banner.above();
        return level.getBlockState(top).isCollisionShapeFullBlock(level, top);
    }

    /** A Devout city's second bell: every downed guard gets up. Returns how many. */
    static int secondBell(ServerLevel level, Sieges.Night n) {
        int up = 0;
        for (CreatureEntity e : all(level, n)) if (e.isDowned()) {
            gettingUp.get().remove(e.getUUID());
            e.getUp((float) GuardRules.RECOVER_HEALTH);
            up++;
        }
        return up;
    }

    static BlockPos ground(ServerLevel level, Vec3 at) {
        int x = (int) Math.floor(at.x), z = (int) Math.floor(at.z);
        return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }

    static BlockPos squareSpot(ServerLevel level, Sieges.Geo g, SiegeRules.Gate gate) {
        int r = dev.primordia.core.civ.rival.RivalCityLayout.SQUARE - 1;
        return ground(level, new Vec3(g.x() + 0.5 + gate.dx * r + (gate.dx == 0 ? level.random.nextInt(9) - 4 : 0), 0,
                g.z() + 0.5 + gate.dz * r + (gate.dz == 0 ? level.random.nextInt(9) - 4 : 0)));
    }

    /** Where the last stand is made, two blocks off its bell. */
    static BlockPos standSpot(Sieges.Geo g, int i) {
        BlockPos on = bellSpot(g, i);
        return g.keep() ? on.offset(g.stand().getX() - g.x(), g.stand().getY() - g.y() - 1, g.stand().getZ() - g.z()) : on;
    }

    /** A big city's gate is a long way off its square: whoever is called back from it is there as the wave begins, up a street from the square. */
    static void fromTheWall(ServerLevel level, Sieges.Geo g, CreatureEntity e) {
        if (Math.max(Math.abs(e.getX() - g.x()), Math.abs(e.getZ() - g.z())) <= FAR_OFF) return;
        BlockPos from = ground(level, g.street(SiegeRules.Gate.values()[Math.floorMod(e.getId(), 4)]));
        e.getNavigation().stop();
        e.teleportTo(from.getX() + 0.5, from.getY(), from.getZ() + 0.5);
    }

    private static final int FAR_OFF = 40;

    static BlockPos bellSpot(Sieges.Geo g, int i) {
        int[][] around = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};
        int[] o = around[Math.floorMod(i, around.length)];
        return new BlockPos(g.x() + o[0] * 2, g.y() + 1, g.z() + o[1] * 2);
    }

    static CreatureEntity post(ServerLevel level, RivalCity c, Sieges.Geo g, Sieges.Night n, String role, GuardRules.Kit kit,
                               SiegeRules.Gate gate, GuardRules.Line line, BlockPos at) {
        CreatureEntity e = RivalCityWorld.spawn(level, c, role, at);
        if (e == null) return null;
        e.clearRestriction();
        if (kit == GuardRules.Kit.WATCHER && !GuardPosts.shoots(e)) kit = GuardRules.Kit.WARDEN;
        String what = role.equals(Sieges.MILITIA) ? "militia" : role.equals(Sieges.HONOUR) ? "honour guard" : kit.displayName.toLowerCase();
        e.setCustomName(net.minecraft.network.chat.Component.literal(String.valueOf(c.name()) + " " + what).withStyle(ChatFormatting.RED));
        dev.primordia.core.civ.war.Squad troop = role.equals(Sieges.GUARD) ? n.take(kit) : null;
        if (troop != null) {
            n.who.put(e.getUUID(), troop);
            troop.troop().ifPresent(t -> e.setSquadMarks(dev.primordia.core.anim.SquadMarks.of(dev.primordia.neoforge.civ.rival.Civilizations.colour(level.getServer(), c), false, t)));
        }
        // A soldier has a soldier's health on either side of the wall, not a wild creature's, which is more than twice that.
        if (role.equals(Sieges.GUARD)) Armies.ownHealth(e);
        arm(e, kit, troop == null ? null : troop.troop().orElse(null));
        e.setHealth(e.getMaxHealth());
        Duty d = new Duty(c.id(), g, gate, line, at);
        duties.get().put(e.getUUID(), d);
        e.goalSelector.addGoal(0, new DefendGoal(e, d));
        e.goalSelector.addGoal(OnFootGoal.FIRST, new OnFootGoal(e));
        n.guards.add(e.getUUID());
        return e;
    }

    /** Sets a defender's kit; its blows are harder than its species' own, as each is wound up ({@link GuardRules#SIEGE_BLOW}). */
    private static void arm(CreatureEntity e, GuardRules.Kit kit) {
        arm(e, kit, GuardPosts.troopOf(e).orElse(null));
    }

    private static void arm(CreatureEntity e, GuardRules.Kit kit, @javax.annotation.Nullable dev.primordia.core.civ.war.Troop troop) {
        if (troop == null) GuardPosts.kit(e, kit); else GuardPosts.kit(e, kit, troop);
        harder(e);
    }

    /** Blows in an assault are wound up on both sides, so each does more. */
    static void harder(CreatureEntity e) {
        var attack = e.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attack == null) return;
        attack.removeModifier(SIEGE_BLOW);
        attack.addPermanentModifier(new AttributeModifier(SIEGE_BLOW, GuardRules.SIEGE_BLOW - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    /** No defender's blow does a player more than {@link GuardRules#SIEGE_BLOW_MOST}; a chief who fights as a champion hits as bosses do. */
    static void softenBlow(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) {
        if (e.getEntity() instanceof net.minecraft.world.entity.player.Player && e.getSource().getDirectEntity() instanceof CreatureEntity c
                && onDuty(c) && !c.champion().on()) e.setAmount((float) Math.min(e.getAmount(), GuardRules.SIEGE_BLOW_MOST));
        struck(e.getSource().getEntity());
        struck(e.getEntity());
    }

    private static void struck(@javax.annotation.Nullable Entity e) {
        if (e != null && e.getServer() != null && duties.get().get(e.getUUID()) instanceof Duty d) d.struck = WorldClock.now(e.getServer());
    }

    /** Makes a posted guard the crew of the engine beside it. */
    static void toEngine(CreatureEntity e) {
        duties.get().get(e.getUUID()).engine = true;
    }

    /**
     * The fight is over for now: whoever of the city's own troops lies there is written down, some of them dead and the others hurt
     * until a day. Returns how many are dead and how many hurt.
     */
    static int[] settle(ServerLevel level, UUID city, Sieges.Night n, long back) {
        int[] out = {0, 0};
        List<dev.primordia.core.civ.war.Squad> fallen = new ArrayList<>();
        n.who.forEach((id, squad) -> {
            if (!(level.getEntity(id) instanceof CreatureEntity e) || e.isAlive() && !e.isDowned()) return;
            boolean dead = level.random.nextDouble() < dev.primordia.core.civ.war.WoundTuning.now().diesAtHome(squad.rank().tier(), true);
            CityTroops.fell(level.getServer(), city, squad.id(), dead, back);
            out[dead ? 0 : 1]++;
            fallen.add(squad);
        });
        for (dev.primordia.core.civ.war.Squad squad : n.reserves.carried) {
            boolean dead = level.random.nextDouble() < dev.primordia.core.civ.war.WoundTuning.now().diesAtHome(squad.rank().tier(), true);
            CityTroops.fell(level.getServer(), city, squad.id(), dead, back);
            out[dead ? 0 : 1]++;
            fallen.add(squad);
        }
        n.reserves.carried.clear();
        n.stormers.taught(level, fallen);
        n.who.clear();
        return out;
    }

    /** Up to {@code n} of the garrison to send out: on their feet in the square or the gateways, holding their ground. */
    static List<CreatureEntity> spare(ServerLevel level, Sieges.Night night, int n) {
        List<CreatureEntity> out = new ArrayList<>();
        for (GuardRules.Line line : new GuardRules.Line[]{GuardRules.Line.SQUARE, GuardRules.Line.GATE})
            for (CreatureEntity e : standing(level, night)) {
                Duty d = duties.get().get(e.getUUID());
                if (out.size() < n && d != null && d.line == line && !d.engine && !d.sally && !d.charge && !d.runs && !e.isPassenger()) out.add(e);
            }
        return out;
    }

    /** An engine's crew has loaded and aimed: it has no hands for its bow until {@code until}. */
    static void busy(CreatureEntity e, long until) {
        Duty d = duties.get().get(e.getUUID());
        if (d != null) d.busyUntil = until;
    }

    // ---- the night's beats -------------------------------------------------------------------------------------------

    /** Half meter: every guard still up charges the square, with a militia of citizens at half health and strength. */
    static void rally(MinecraftServer server, ServerLevel level, Sieges.Siege s, RivalCity c, Sieges.Geo g, Sieges.Night n) {
        for (CreatureEntity e : all(level, n)) {
            Duty d = duties.get().get(e.getUUID());
            if (d == null) continue;
            if (e.isDowned() && !recovered.get().contains(e.getUUID())) {
                recovered.get().add(e.getUUID());
                gettingUp.get().remove(e.getUUID());
                e.getUp((float) GuardRules.RECOVER_HEALTH);
            }
            d.charge = !d.engine;
        }
        militia(level, c, g, n);
    }

    /** The militia of citizens, by the bell: half the garrison's number, at half health and strength. */
    static List<CreatureEntity> militia(ServerLevel level, RivalCity c, Sieges.Geo g, Sieges.Night n) {
        List<CreatureEntity> out = new ArrayList<>();
        SiegeRules.Gate[] gates = SiegeRules.Gate.values();
        for (int i = 0; i < GuardRules.militia(n.garrison); i++) {
            CreatureEntity m = citizen(level, c, g, n, gates[i % 4], GuardRules.Line.SQUARE, bellSpot(g, i));
            if (m == null) continue;
            duties.get().get(m.getUUID()).charge = true;
            recovered.get().add(m.getUUID()); // the militia doesn't get up again
            out.add(m);
        }
        return out;
    }

    /** One of the militia, at half health and strength. */
    @javax.annotation.Nullable
    private static CreatureEntity citizen(ServerLevel level, RivalCity c, Sieges.Geo g, Sieges.Night n, SiegeRules.Gate gate, GuardRules.Line line, BlockPos at) {
        CreatureEntity m = post(level, c, g, n, Sieges.MILITIA, GuardRules.Kit.BRAWLER, gate, line, at);
        if (m == null) return null;
        GuardPosts.scale(m.getAttribute(Attributes.ATTACK_DAMAGE), MILITIA_DAMAGE, 0.5);
        m.setHealth(m.getMaxHealth() * 0.5f);
        return m;
    }

    private static final ResourceLocation CAPTAIN_HEALTH = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "captain_health");

    // ---- an assault (Assault) ---------------------------------------------------------------------------------------

    /** Those who still fight: on their feet, and not on the run. */
    static List<CreatureEntity> fighting(ServerLevel level, Sieges.Night n) {
        List<CreatureEntity> out = new ArrayList<>();
        for (CreatureEntity e : standing(level, n)) if (duties.get().get(e.getUUID()) instanceof Duty d && !d.runs) out.add(e);
        return out;
    }

    static boolean isMilitia(CreatureEntity e) {
        return e.getPersistentData().getString("PrimordiaCityRole").equals(Sieges.MILITIA);
    }

    static boolean isRelief(CreatureEntity e) {
        return duties.get().get(e.getUUID()) instanceof Duty d && d.relief;
    }

    /** Whether it mans an engine or rides in the city's wagon. */
    static boolean crews(CreatureEntity e) {
        return e.isPassenger() || duties.get().get(e.getUUID()) instanceof Duty d && d.engine;
    }

    static boolean onTheWall(CreatureEntity e) {
        return duties.get().get(e.getUUID()) instanceof Duty d && d.line == GuardRules.Line.WALL;
    }

    static long struckAt(CreatureEntity e) {
        return duties.get().get(e.getUUID()) instanceof Duty d ? d.struck : 0;
    }

    /** Whom one stands with: the others of its way in, or of its side of the wall. */
    static String placeOf(Sieges.Night n, CreatureEntity e) {
        String way = LaneGuards.holds(n, e.getUUID());
        Duty d = duties.get().get(e.getUUID());
        return !way.isEmpty() || d == null ? way : d.line + "/" + d.gate;
    }

    /** One has had enough: it runs for the hall. */
    static void runs(CreatureEntity e, BlockPos hall) {
        Duty d = duties.get().get(e.getUUID());
        if (d == null) return;
        e.stopRiding();
        d.runs = true;
        d.engine = d.retakes = d.hunts = false;
        d.home = null;
        d.post = hall;
    }

    /** One goes for somebody at {@code at}, or back to its place if that is null. */
    static void hunts(CreatureEntity e, @javax.annotation.Nullable BlockPos at) {
        Duty d = duties.get().get(e.getUUID());
        if (d == null || at == null && !d.hunts) return;
        d.hunts = d.charge = at != null;
        d.retakes = false;
        d.post = at != null ? at : postOn((ServerLevel) e.level(), d, d.line);
    }

    /** The governor in the hall: a leader with a captain's health, who yields at a quarter of it. */
    static void governor(ServerLevel level, RivalCity c, Sieges.Geo g, Sieges.Night n, BlockPos at) {
        CreatureEntity chief = null;
        for (Entity e : RivalCityWorld.folk(level.getServer(), c.id()))
            if (e instanceof CreatureEntity ce && "chief".equals(ce.getPersistentData().getString("PrimordiaCityRole"))) chief = ce;
        if (chief == null) chief = RivalCityWorld.spawn(level, c, "chief", at);
        if (chief == null) return;
        chief.clearRestriction();
        if (chief.isDowned()) chief.getUp(1);
        chief.stopRiding();
        chief.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        var health = chief.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) health.addOrReplacePermanentModifier(new AttributeModifier(CAPTAIN_HEALTH, SiegeTuning.now().captainHealth() - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        harder(chief);
        chief.setHealth(chief.getMaxHealth());
        Duty d = new Duty(c.id(), g, SiegeRules.Gate.NORTH, GuardRules.Line.BELL, at);
        d.charge = true;
        duties.get().put(chief.getUUID(), d);
        chief.goalSelector.addGoal(0, new DefendGoal(chief, d));
        n.chief = chief.getUUID();
    }

    /** One of those who ran makes a stand in the hall. */
    static void inHall(ServerLevel level, RivalCity c, Sieges.Geo g, Sieges.Night n, GuardRules.Kit kit, Vec3 at) {
        CreatureEntity e = post(level, c, g, n, Sieges.GUARD, kit, SiegeRules.Gate.NORTH, GuardRules.Line.BELL, BlockPos.containing(at));
        if (e == null) return;
        e.teleportTo(at.x, at.y, at.z);
        duties.get().get(e.getUUID()).charge = kit != GuardRules.Kit.WATCHER || !GuardPosts.shoots(e);
    }

    // ---- the ways in ------------------------------------------------------------------------------------------------

    /** Those on their feet who hold the ways in: the gates' guards who have not fallen back, nor been called to the square. */
    static List<CreatureEntity> atWays(ServerLevel level, Sieges.Night n) {
        return onDuty(level, n, GuardRules.Line.GATE);
    }

    /** The guards on the walls who are no engine's crew. */
    static List<CreatureEntity> shooters(ServerLevel level, Sieges.Night n) {
        return onDuty(level, n, GuardRules.Line.WALL);
    }

    private static List<CreatureEntity> onDuty(ServerLevel level, Sieges.Night n, GuardRules.Line line) {
        List<CreatureEntity> out = new ArrayList<>();
        for (CreatureEntity e : standing(level, n)) {
            Duty d = duties.get().get(e.getUUID());
            if (d != null && d.line == line && !d.engine && !d.sally && !d.charge && !d.fellBack && !d.relief && !d.runs && !e.isPassenger()) out.add(e);
        }
        return out;
    }

    /** One from the wall fights on foot from now on. */
    static void comeDown(ServerLevel level, CreatureEntity e) {
        Duty d = duties.get().get(e.getUUID());
        d.line = GuardRules.Line.GATE;
        d.home = null;
        if (GuardPosts.kitOf(e).orElse(null) == GuardRules.Kit.WATCHER) arm(e, GuardRules.Kit.BRAWLER);
        // Off a tower with no way down, it is set down behind the wall.
        BlockPos in = ground(level, e.position().add(-d.gate.dx * Ways.INSIDE, 0, -d.gate.dz * Ways.INSIDE));
        var way = e.getNavigation().createPath(in, 2);
        if (e.getY() > in.getY() + 2 && (way == null || !way.canReach())) e.teleportTo(in.getX() + 0.5, in.getY(), in.getZ() + 0.5);
    }

    /** Sets one down on the ground behind the wall on that side. */
    static void behind(ServerLevel level, CreatureEntity e, SiegeRules.Gate side) {
        BlockPos in = ground(level, e.position().add(-side.dx * Ways.INSIDE, 0, -side.dz * Ways.INSIDE));
        e.setTarget(null);
        e.getNavigation().stop();
        e.teleportTo(in.getX() + 0.5, in.getY(), in.getZ() + 0.5);
    }

    /** Holds a way in from here, or goes for whoever has taken it. */
    static void hold(CreatureEntity e, SiegeRules.Gate side, BlockPos post, boolean retakes) {
        Duty d = duties.get().get(e.getUUID());
        d.gate = side;
        d.post = post;
        d.retakes = retakes;
    }

    // ---- where somebody climbs --------------------------------------------------------------------------------------

    /** The guard on the wall nearest the top of a climb, within {@code reach} of it, on its feet and no engine's crew. */
    static Optional<CreatureEntity> onWall(ServerLevel level, Sieges.Night n, Vec3 top, double reach) {
        return standing(level, n).stream().filter(e -> {
            Duty d = duties.get().get(e.getUUID());
            return d != null && d.line == GuardRules.Line.WALL && !d.engine && !d.sally && !d.runs && !Machines.pinned(e) && e.position().distanceTo(top) <= reach;
        }).min(java.util.Comparator.comparingDouble(e -> e.position().distanceToSqr(top)));
    }

    /** All the guards on the wall who could do something from there. */
    static List<CreatureEntity> onWalls(ServerLevel level, Sieges.Night n) {
        return standing(level, n).stream().filter(e -> {
            Duty d = duties.get().get(e.getUUID());
            return d != null && d.line == GuardRules.Line.WALL && !d.engine && !d.sally && !d.runs && !Machines.pinned(e);
        }).toList();
    }

    /** Sends a wall guard to stand at {@code at}, by the top of a climb. */
    static void toTop(CreatureEntity e, BlockPos at) {
        Duty d = duties.get().get(e.getUUID());
        if (d == null || d.charge || d.home != null) return;
        d.home = d.post;
        d.post = at;
    }

    /** For tests: a guard counts as one of the wall's. */
    static void forTestsOnWall(CreatureEntity e) {
        Duty d = duties.get().get(e.getUUID());
        d.line = GuardRules.Line.WALL;
        d.engine = d.charge = false;
    }

    /** Nobody climbs there any more: the guard sent to it goes back to its post. */
    static void fromTop(UUID guard) {
        Duty d = guard == null ? null : duties.get().get(guard);
        if (d == null || d.home == null) return;
        d.post = d.home;
        d.home = null;
    }

    /**
     * Relief from an ally (win-routes 4.5): {@code count} of the ally's folk, in its body and name, come to the gate
     * facing it and charge the square. They fight as the besieged city's guards, and must get in the way you did.
     */
    static int relief(ServerLevel level, RivalCity c, RivalCity ally, Sieges.Geo g, Sieges.Night n, SiegeRules.Gate gate, int count) {
        var body = dev.primordia.neoforge.species.SpeciesRegistry.get(level.getServer()).find(ally.species()).map(sp -> sp.body());
        int came = 0;
        for (int i = 0; i < count; i++) {
            Vec3 out = g.face(gate, 6 + i % 3);
            BlockPos at = ground(level, new Vec3(out.x + (gate.dx == 0 ? i / 3 - 1 : 0), out.y, out.z + (gate.dz == 0 ? i / 3 - 1 : 0)));
            CreatureEntity e = post(level, c, g, n, Sieges.GUARD, GuardRules.Kit.BRAWLER, gate, GuardRules.Line.SQUARE, at);
            if (e == null) continue;
            body.ifPresent(e::setGenome);
            e.setCustomName(net.minecraft.network.chat.Component.literal(String.valueOf(ally.name()) + " relief").withStyle(ChatFormatting.RED));
            Duty d = duties.get().get(e.getUUID());
            if (d != null) d.charge = d.relief = true;
            came++;
        }
        return came;
    }

    private static final net.minecraft.resources.ResourceLocation CHAMPION = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("primordia", "city_champion");

    /** Raises one of the chief's own numbers to at least {@code least} for its last stand; the city sends out a new body afterwards. */
    private static void floor(CreatureEntity chief, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> what, double least) {
        var a = chief.getAttribute(what);
        if (a == null) return;
        a.removeModifier(CHAMPION);
        if (a.getValue() < least) a.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(CHAMPION, least - a.getValue(),
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
    }

    /** Full meter: the chief stands by the bell with two honour guards (Wardens). */
    static void captain(MinecraftServer server, ServerLevel level, Sieges.Siege s, RivalCity c, Sieges.Geo g, Sieges.Night n) {
        CreatureEntity chief = null;
        for (Entity e : RivalCityWorld.folk(server, c.id()))
            if (e instanceof CreatureEntity ce && "chief".equals(ce.getPersistentData().getString("PrimordiaCityRole"))) chief = ce;
        if (chief == null) chief = RivalCityWorld.spawn(level, c, "chief", standSpot(g, 0));
        if (chief != null) {
            chief.clearRestriction();
            if (g.keep()) chief.teleportTo(standSpot(g, 0).getX() + 0.5, standSpot(g, 0).getY(), standSpot(g, 0).getZ() + 0.5);
            if (chief.isDowned()) chief.getUp(1);
            floor(chief, Attributes.MAX_HEALTH, ChampionRules.CITY_HEALTH);
            floor(chief, Attributes.ARMOR, ChampionRules.CITY_ARMOUR);
            floor(chief, Attributes.ATTACK_DAMAGE, ChampionRules.CITY_ATTACK);
            chief.setHealth(chief.getMaxHealth());
            Duty d = new Duty(c.id(), g, SiegeRules.Gate.NORTH, GuardRules.Line.BELL, standSpot(g, 0));
            duties.get().put(chief.getUUID(), d);
            chief.goalSelector.addGoal(0, new DefendGoal(chief, d));
            n.chief = chief.getUUID();
        }
        for (int i = 1; i <= SiegeRules.honourGuards(g.oneGate()); i++)
            post(level, c, g, n, Sieges.HONOUR, GuardRules.Kit.WARDEN, SiegeRules.Gate.NORTH, GuardRules.Line.BELL, standSpot(g, i));
    }

    /** Downed guards get up once, at their line, 40 s later; the rest stay down until dawn (nobody dies). In an assault whoever falls is out of it ({@link Assault}). */
    static void recover(ServerLevel level, Sieges.Night n, long now) {
        for (CreatureEntity e : all(level, n)) {
            if (!e.isDowned()) continue;
            UUID id = e.getUUID();
            if (n.fight == null && !recovered.get().contains(id) && !gettingUp.get().containsKey(id)) gettingUp.get().put(id, now + GuardRules.RECOVER_TICKS);
            Long at = gettingUp.get().get(id);
            if (n.fight == null && at != null && now >= at) {
                gettingUp.get().remove(id);
                recovered.get().add(id);
                e.getUp((float) GuardRules.RECOVER_HEALTH);
                Duty d = duties.get().get(id);
                if (d != null) e.teleportTo(d.post.getX() + 0.5, d.post.getY(), d.post.getZ() + 0.5);
            } else {
                e.holdDown(Sieges.SECOND * 3);
            }
        }
        if (n.chief != null && level.getEntity(n.chief) instanceof CreatureEntity chief && chief.isDowned()) chief.holdDown(Sieges.SECOND * 3);
    }

    private static boolean honour(CreatureEntity e) { return e.getPersistentData().getString("PrimordiaCityRole").equals(Sieges.HONOUR); }

    /** Watchers and honour guards near a catapult hit duck until {@code until}. */
    static void duck(ServerLevel level, Sieges.Night n, BlockPos at, long until) {
        for (CreatureEntity e : all(level, n)) {
            Duty d = duties.get().get(e.getUUID());
            if (d != null && (d.line == GuardRules.Line.WALL && !d.sally || honour(e)) && e.blockPosition().closerThan(at, 3.5)) Machines.pin(e, until);
        }
    }

    /** Whether it keeps down in cover from a machine: it neither shoots nor pushes, and holds no line. */
    static boolean ducks(CreatureEntity e) {
        return onDuty(e) && Machines.pinned(e);
    }

    /** Whether it can take cover from a machine that aims at it: it keeps to its post, and is not out after somebody. */
    static boolean takesCover(CreatureEntity e) {
        return duties.get().get(e.getUUID()) instanceof Duty d && !d.runs && !d.charge && !d.retakes && !d.hunts && !e.isPassenger();
    }

    /** Whether it holds a line in a gateway, and stands firm there before a vehicle. */
    static boolean firm(CreatureEntity e) {
        return duties.get().get(e.getUUID()) instanceof Duty d && d.line == GuardRules.Line.GATE && !d.runs && !d.charge && !d.retakes && !d.hunts;
    }

    /** Whether it can go and climb on a vehicle: it is on the ground, works no engine and is not hand to hand with somebody. */
    static boolean mayBoard(CreatureEntity e) {
        return duties.get().get(e.getUUID()) instanceof Duty d && d.line != GuardRules.Line.WALL && !d.engine && !d.sally && !d.runs && !e.isPassenger()
                && (e.getTarget() == null || !e.inStrikeReach(e.getTarget(), 1));
    }

    /** Whether this city folk is on tonight's siege duty (its city's own routine leaves it be). */
    public static boolean onDuty(net.minecraft.world.entity.Entity e) {
        return duties.get().containsKey(e.getUUID());
    }

    /** Whether {@code e} is one of tonight's besiegers of the city this guard defends. */
    static boolean fights(CreatureEntity guard, LivingEntity e) {
        Duty d = duties.get().get(guard.getUUID());
        Sieges.Night n = d == null ? null : nightOf(guard, d);
        return n != null && n.attackers.contains(e.getUUID());
    }

    /** Whether this guard keeps to its post now, rather than going after whoever it fights. */
    static boolean holds(CreatureEntity e) {
        Duty d = duties.get().get(e.getUUID());
        return d != null && holds(e, d);
    }

    private static boolean holds(CreatureEntity e, Duty d) {
        return d.sally || !d.charge && !d.retakes && GuardPosts.kitOf(e).orElse(GuardRules.Kit.BRAWLER) != GuardRules.Kit.BRAWLER;
    }

    /** Whether it gets out of the way of a wind-up, or braces for it: a guard on the ground, not up on the wall or at an engine. */
    static boolean watches(CreatureEntity e) {
        Duty d = duties.get().get(e.getUUID());
        return d != null && !d.engine && (d.sally || d.line != GuardRules.Line.WALL);
    }

    static boolean together(CreatureEntity a, CreatureEntity b) {
        Duty x = duties.get().get(a.getUUID()), y = duties.get().get(b.getUUID());
        return x != null && y != null && x.city.equals(y.city);
    }

    /** Dawn or the end: the night's guards and militia go home; the chief goes back to its plaza. */
    static void dismiss(ServerLevel level, Sieges.Night n) {
        Machines.end(level, n);
        n.stormers.clear(level);
        for (UUID id : n.guards) {
            forget(id);
            if (level.getEntity(id) instanceof CreatureEntity e) e.discard();
        }
        if (n.chief != null) {
            duties.get().remove(n.chief);
            if (level.getEntity(n.chief) instanceof CreatureEntity chief) {
                if (chief.isDowned()) chief.getUp(1);
                chief.discard(); // the city shows its chief again when someone comes near
            }
        }
        n.guards.clear();
        CityEngines.lower(level, n);
        Sortie.end(level, n);
        Harbours.end(level, n);
    }

    static List<CreatureEntity> all(ServerLevel level, Sieges.Night n) {
        List<CreatureEntity> out = new ArrayList<>();
        for (UUID id : n.guards) if (level.getEntity(id) instanceof CreatureEntity e && e.isAlive()) out.add(e);
        return out;
    }

    /** The defenders on their feet. */
    static List<CreatureEntity> standing(ServerLevel level, Sieges.Night n) {
        List<CreatureEntity> out = new ArrayList<>();
        for (CreatureEntity e : all(level, n)) if (!e.isDowned()) out.add(e);
        return out;
    }

    // ---- how they fight ----------------------------------------------------------------------------------------------

    /** What an attacker is doing, for the target rules: the gate, the winch, the square and the bell come first. */
    static GuardRules.Doing doing(Duty d, LivingEntity a) {
        if (a.getVehicle() != null && !(a.getVehicle() instanceof AbstractMinecart)) return GuardRules.Doing.CREWING_VEHICLE;
        Sieges.Geo g = d.geo;
        if (g.inSquare(a) || a.position().distanceTo(Vec3.atCenterOf(g.bell())) <= SiegeRules.AT_BELL + 2) return GuardRules.Doing.WORKING_OBJECTIVE;
        if (g.walled()) for (SiegeRules.Gate gate : g.gates())
            if (Sieges.flat(a.position(), g.face(gate, 2)) <= SiegeRules.AT_GATE || g.atWinch(a, gate, g.ring()))
                return GuardRules.Doing.WORKING_OBJECTIVE;
        return GuardRules.Doing.FIGHTING;
    }

    static Optional<LivingEntity> pick(CreatureEntity c, Duty d) {
        Sieges.Night n = nightOf(c, d);
        if (n == null || Sieges.on(c.getServer(), d.city).filter(Sieges.Siege::fighting).isEmpty()) return Optional.empty();
        ServerLevel level = (ServerLevel) c.level();
        double leash = d.charge ? 48 : d.sally ? 6 : GuardRules.ALARM_LEASH;
        Map<UUID, LivingEntity> byId = new HashMap<>();
        List<GuardRules.Foe> foes = new ArrayList<>();
        for (UUID id : n.attackers) {
            if (!(level.getEntity(id) instanceof LivingEntity a) || !a.isAlive()) continue;
            if (a.position().distanceTo(Vec3.atCenterOf(d.post)) > leash) continue;
            byId.put(id, a);
            foes.add(new GuardRules.Foe(id, doing(d, a), a.distanceTo(c), false));
        }
        if (foes.isEmpty()) return Optional.empty();
        // Beside their champion each takes one of the companions, no two the same, before anyone else.
        if (champion(level, n) != null) {
            Set<UUID> others = new HashSet<>();
            taken.get().forEach((g, a) -> { if (!g.equals(c.getUUID())) others.add(a); });
            List<UUID> free = foes.stream().map(GuardRules.Foe::id).filter(id -> !(byId.get(id) instanceof net.minecraft.world.entity.player.Player) && !others.contains(id)).toList();
            UUID mine = ChampionRules.pair(taken.get(), List.of(c.getUUID()), free, (g, k) -> byId.get(k).distanceToSqr(c)).get(c.getUUID());
            if (mine != null) return Optional.of(byId.get(mine));
        }
        Map<UUID, Integer> counts = new HashMap<>();
        for (Map.Entry<UUID, UUID> e : taken.get().entrySet()) if (!e.getKey().equals(c.getUUID())) counts.merge(e.getValue(), 1, Integer::sum);
        return GuardRules.pick(foes, counts).map(f -> byId.get(f.id()));
    }

    /** The city's chief while it fights as a champion, or null. */
    @javax.annotation.Nullable
    private static CreatureEntity champion(ServerLevel level, Sieges.Night n) {
        return n.chief != null && level.getEntity(n.chief) instanceof CreatureEntity chief && chief.champion().on() ? chief : null;
    }

    static Sieges.Night nightOf(CreatureEntity c, Duty d) {
        if (c.getServer() == null) return null;
        Optional<Sieges.Siege> s = Sieges.on(c.getServer(), d.city);
        // By day only the engines' crews are out, and they stay by them.
        return s.isEmpty() || !s.get().fighting() && !d.engine ? null : Sieges.nights().get(d.city);
    }

    /** The line one in from {@code line}, and a post on it. */
    /** Where a defender has its post now (tests). */
    static BlockPos postOf(CreatureEntity e) {
        return duties.get().get(e.getUUID()).post;
    }

    static BlockPos postOn(ServerLevel level, Duty d, GuardRules.Line line) {
        return switch (line) {
            case WALL -> d.post;
            case GATE -> d.geo.walled() ? ground(level, d.geo.face(d.gate, -2)) : squareSpot(level, d.geo, d.gate);
            case SQUARE -> squareSpot(level, d.geo, d.gate);
            case BELL -> bellSpot(d.geo, d.gate.ordinal() + 3);
        };
    }

    /**
     * A defender's whole behaviour (it outranks the creature's own goals): hold the post, or charge after the rally;
     * Watchers shoot from the wall, Wardens strike in their doorway, Brawlers chase; fall back a line at 30%. Up close they
     * fight as wild creatures do: every blow is wound up, their parts give them heavier ones, two at a time go for one
     * besieger while the others circle or go round, and they step out of a companion's signature move or brace for it.
     */
    static final class DefendGoal extends Goal {
        private final CreatureEntity c;
        private final Duty d;
        private final dev.primordia.neoforge.entity.WindupMeleeGoal melee;
        private int cooldown, think;
        private boolean chasing;
        /** When it may look for a way to its post again, and the post it last looked for one to. */
        private long walkAt;
        private BlockPos walksTo;

        DefendGoal(CreatureEntity c, Duty d) {
            this.c = c;
            this.d = d;
            this.melee = new dev.primordia.neoforge.entity.WindupMeleeGoal(c, 1.15, true);
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            return c.isAlive() && !c.isDowned() && !c.champion().on() && duties.get().get(c.getUUID()) == d && nightOf(c, d) != null;
        }

        @Override
        public boolean canContinueToUse() {
            return canUse();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void stop() {
            taken.get().remove(c.getUUID());
            chase(false);
            if (!c.champion().on()) c.setTarget(null); // a chief who has just become a champion keeps whom it fights
            c.getNavigation().stop();
        }

        /** Starts or ends going after its target the way a wild creature does. */
        private void chase(boolean on) {
            if (on == chasing) return;
            chasing = on;
            if (on) melee.start(); else melee.stop();
        }

        /** Lets go of whoever it fights, and of the blow it is winding up. */
        private void letGo() {
            taken.get().remove(c.getUUID());
            chase(false);
            c.dropMove();
            c.setTarget(null);
        }

        private long guardAt;

        /** An honour guard keeps to its champion's side, and draws those of the companions who are on it to itself. */
        private void standBy(CreatureEntity champion) {
            if (d.post.distToCenterSqr(champion.position()) > 3 * 3) {
                int side = (c.getId() & 1) == 0 ? 2 : -2;
                double yaw = Math.toRadians(champion.yBodyRot);
                d.post = BlockPos.containing(champion.getX() + Math.cos(yaw) * side, champion.getY(), champion.getZ() + Math.sin(yaw) * side);
            }
            long now = c.level().getGameTime();
            if (now < guardAt || ducks(c)) return;
            List<CreatureEntity> on = c.level().getEntitiesOfClass(CreatureEntity.class, c.getBoundingBox().inflate(MoveRules.shape(MoveRules.Kind.GUARD).reach()),
                    k -> k.isTame() && !k.isDowned() && k.getTarget() == champion && k.canAttack(c));
            if (on.isEmpty()) return;
            guardAt = now + SignatureMoves.COOLDOWN_TICKS;
            dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.ROAR);
            for (CreatureEntity k : on) k.setTarget(c);
        }

        @Override
        public void tick() {
            if (cooldown > 0) cooldown--;
            ServerLevel level = (ServerLevel) c.level();
            Sieges.Night night = Sieges.nights().get(d.city);
            if (d.runs || night != null && night.fight != null && night.fight.governorDown && c.getUUID().equals(night.chief)) {
                letGo();
                if (!d.runs) c.getNavigation().stop();
                else if (c.level().getGameTime() >= walkAt) {
                    walkAt = c.level().getGameTime() + 20;
                    c.getNavigation().moveTo(d.post.getX() + 0.5, d.post.getY(), d.post.getZ() + 0.5, 1.3);
                }
                return;
            }
            if (night != null && night.yielded) { // the battle ends with the chief: the rest break and run
                letGo();
                if (c.getUUID().equals(night.chief)) c.getNavigation().stop();
                else c.runFrom(level.getNearestPlayer(c, ChampionRules.RALLY_RANGE));
                return;
            }
            if (SiegeActs.dark(level.getServer(), d.city)) { // a Dark Sky: they stand where they are
                letGo();
                c.getNavigation().stop();
                return;
            }
            CreatureEntity champion = night == null || !honour(c) ? null : champion(level, night);
            if (champion != null) standBy(champion);
            if ((night == null || night.fight == null) && !d.sally && !d.engine && !d.fellBack && d.line != GuardRules.Line.BELL && GuardRules.fallsBack(c.getHealth(), c.getMaxHealth())) {
                d.fellBack = true;
                d.line = GuardRules.fallBack(d.line);
                d.retakes = false;
                d.post = postOn(level, d, d.line);
                if (GuardPosts.kitOf(c).orElse(null) == GuardRules.Kit.WATCHER) arm(c, GuardRules.Kit.BRAWLER); // off the wall
            }
            if (--think <= 0) {
                think = 10;
                Optional<LivingEntity> t = pick(c, d);
                if (t.isPresent()) taken.get().put(c.getUUID(), t.get().getUUID()); else taken.get().remove(c.getUUID());
            }
            LivingEntity t = Optional.ofNullable(taken.get().get(c.getUUID())).map(level::getEntity)
                    .filter(e -> e instanceof LivingEntity l && l.isAlive()).map(e -> (LivingEntity) e).orElse(null);
            GuardRules.Kit kit = GuardPosts.kitOf(c).orElse(GuardRules.Kit.BRAWLER);
            boolean holds = holds(c, d), shoots = kit == GuardRules.Kit.WATCHER && !d.charge;
            boolean close = t != null && c.inStrikeReach(t, dev.primordia.core.companion.CombatRules.WINDUP_REACH_GRACE);
            LivingEntity foe = shoots && !close ? null : t; // whoever gets up to a Watcher it strikes as the others do
            if (c.getTarget() != foe) c.setTarget(foe);
            chase(foe != null && !holds);
            if (c.midMove() || c.packFight().respond()) return;
            if (t == null || holds) {
                Vec3 post = Vec3.atBottomCenterOf(d.post);
                long time = level.getGameTime();
                if (c.position().distanceTo(post) > 1.5 && (time >= walkAt || !d.post.equals(walksTo))) {
                    // One that others stand in the way of, or that has no way to its post, tries again now and then and not at every tick.
                    boolean goes = c.getNavigation().moveTo(post.x, post.y, post.z, 1.0);
                    walkAt = time + (goes ? 20 : 60) + c.getRandom().nextInt(10);
                    walksTo = d.post;
                }
            }
            if (t == null) return;
            c.getLookControl().setLookAt(t, 30, 30);
            if (shoots && !close) {
                if (cooldown == 0 && !Storm.forming(d.city) && WorldClock.now(c.getServer()) >= d.busyUntil && !Machines.sheltered(level, t, c.position()) && c.distanceTo(t) <= GuardPosts.range(c) && c.hasLineOfSight(t)) {
                    GuardPosts.shoot(c, t);
                    struck(c);
                    cooldown = 30;
                }
                return;
            }
            if (!holds) melee.tick();
            else if (cooldown == 0 && close && c.strikeAt(t)) cooldown = 20;
        }
    }

    static UUID chiefOf(Duty d) {
        Sieges.Night n = Sieges.nights().get(d.city);
        return n == null ? null : n.chief;
    }
}
