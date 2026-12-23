package dev.primordia.neoforge.voyage.people;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.people.City;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.galaxy.people.Uplift;
import dev.primordia.core.galaxy.people.UpliftRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.voyage.YoungEmpires;
import dev.primordia.neoforge.worldgen.PlanetChanges;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Monoliths in the world (docs/planet-peoples.md, "Monoliths"; brief E2): set down by a camp or a city of a planet's
 * people, by hand or out of a ship's bay, one carries them to an empire that is its town's ally ({@link UpliftRules}).
 */
public final class Monoliths {
    private Monoliths() {}

    /** In blocks: how high over the ground a ship may let one down from. */
    static final int DROP = 48;

    static void register() {
        WorldClock.every(PlanetPeoples.PERIOD, Monoliths::aim);
    }

    /** Whether a player sits in a ship: a Monolith in hand is let down from it, not placed. */
    static boolean aboard(net.minecraft.world.entity.player.Player p) {
        return p.getVehicle() instanceof ShipEntity;
    }

    // ---- setting one down -------------------------------------------------------------------------------------

    /** Why a player's town can't set one down here, as the end of a message key, or empty. */
    static Optional<String> refusal(ServerPlayer p, ServerLevel in, BlockPos at) {
        return refusal(p, in, at, town -> YoungEmpires.othersLive(p, town, in.dimension().location().toString()));
    }

    /** @param shared whether somebody else lives on the planet, for a player of this town */
    private static Optional<String> refusal(ServerPlayer p, ServerLevel in, BlockPos at, Predicate<UUID> shared) {
        if (!(in instanceof PlanetLevel level)) return Optional.of("nobody");
        MinecraftServer server = p.server;
        Optional<PlanetPeople> people = PlanetPeoples.ensure(level);
        if (people.isEmpty()) return Optional.of("nobody");
        var town = RivalCities.townOf(server, p.getUUID());
        if (town.isEmpty()) return Optional.of("no_town");
        String team = PlanetPeoples.team(server, p.getUUID());
        boolean elsewhere = PlanetPeoplesData.get(server).get().values().stream().anyMatch(x -> !x.planet().equals(people.get().planet())
                && x.uplift().rising() && x.uplift().team().equals(team));
        Optional<UpliftRules.No> no = UpliftRules.refusal(people.get(), at.getX(), at.getZ(), elsewhere, team, (a, b) -> PeopleDeals.atWar(server, a, b));
        if (no.isPresent()) return Optional.of(no.get().name().toLowerCase(java.util.Locale.ROOT));
        // Another town lives here: this would change its planet for good.
        if (shared.test(town.get().id())) return Optional.of("shared");
        var owner = Claims.map(server).ownerAt(new ChunkRef(people.get().planet(), at.getX() >> 4, at.getZ() >> 4));
        if (owner.isPresent() && !Claims.may(p, level.dimension(), at, dev.primordia.core.claim.ClaimAction.PLACE)) return Optional.of("claimed");
        return Optional.empty();
    }

    /** Sets a Monolith down with its foot here, if it may stand here. Says why when it may not. */
    static boolean setDown(ServerPlayer p, ServerLevel level, BlockPos foot) {
        Optional<String> no = refusal(p, level, foot);
        if (no.isEmpty()) for (int i = 0; i < MonolithBlock.TALL; i++) if (!level.getBlockState(foot.above(i)).canBeReplaced()) no = Optional.of("no_room");
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.monolith.no." + no.get());
            return false;
        }
        for (int i = 0; i < MonolithBlock.TALL; i++)
            level.setBlock(foot.above(i), Voyage.MONOLITH.get().defaultBlockState().setValue(MonolithBlock.PART, i), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        PlanetChanges.changed(level, level.getChunkAt(foot));
        dev.primordia.neoforge.voyage.WorldBreaker.built(level);
        String planet = level.dimension().location().toString(), team = PlanetPeoples.team(p.server, p.getUUID());
        PlanetPeople people = UpliftRules.start(PlanetPeoples.of(p.server, planet).orElseThrow(), team, foot.getX(), foot.getY(), foot.getZ(), WorldClock.day(p.server));
        PlanetPeoples.put(p.server, people);
        level.playSound(null, foot, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 4f, 0.5f);
        level.sendParticles(ParticleTypes.END_ROD, foot.getX() + 0.5, foot.getY() + 2, foot.getZ() + 0.5, 60, 0.6, 1.5, 0.6, 0.05);
        Notify.newsAll(p.server, members(p.server, team), Notify.Tone.NEWS, "voyage.monolith.set", p.getGameProfile().getName(), name(people), UpliftRules.dawns(people.uplift().city() < 0));
        return true;
    }

    /** The spot under a ship where a Monolith would come to stand, if the ship is near enough to the ground. */
    private static Optional<BlockPos> below(ShipEntity ship) {
        BlockPos at = ship.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ship.blockPosition());
        return ship.getY() - at.getY() <= DROP && ship.getY() >= at.getY() ? Optional.of(at) : Optional.empty();
    }

    /** Lets one down from the ship a player sits in. */
    static boolean letDown(ServerPlayer p) {
        if (!(p.getVehicle() instanceof ShipEntity ship)) return false;
        String no = ship.design().of(dev.primordia.core.voyage.ship.ModuleKind.BAY_DOOR).isEmpty() ? "no_bay" : below(ship).isEmpty() ? "too_high" : "";
        if (!no.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.monolith.no." + no);
            return false;
        }
        BlockPos foot = below(ship).orElseThrow();
        if (!setDown(p, p.serverLevel(), foot)) return false;
        beam(p.serverLevel(), ship, foot);
        return true;
    }

    private static void beam(ServerLevel level, ShipEntity ship, BlockPos foot) {
        for (double y = foot.getY(); y < ship.getY(); y += 0.75) level.sendParticles(ParticleTypes.END_ROD, foot.getX() + 0.5, y, foot.getZ() + 0.5, 1, 0.1, 0, 0.1, 0);
    }

    private record Seen(String planet, UUID town, long until, boolean shared) {}

    private static final ServerScoped<Map<UUID, Seen>> seen = ServerScoped.perPlayer(HashMap::new); // memory-only: worked out again every few seconds

    /** Whether others live on the planet a pilot is over, looked up every five seconds: it reads every claim. Letting one down looks again. */
    private static boolean sharedLately(ServerPlayer p, UUID town) {
        String planet = p.serverLevel().dimension().location().toString();
        long now = p.serverLevel().getGameTime();
        Seen s = seen.get().get(p.getUUID());
        if (s == null || !s.planet().equals(planet) || !s.town().equals(town) || now >= s.until()) {
            s = new Seen(planet, town, now + 100, YoungEmpires.othersLive(p, town, planet));
            seen.get().put(p.getUUID(), s);
        }
        return s.shared();
    }

    /** Tells a town, once somebody of it is on, that a Monolith of theirs stopped because none of them came. */
    private static void tellLapsed(MinecraftServer server) {
        for (PlanetPeople p : List.copyOf(PlanetPeoplesData.get(server).get().values())) {
            if (p.uplift().lapsed().isEmpty()) continue;
            List<UUID> on = members(server, p.uplift().lapsed());
            if (on.isEmpty()) continue;
            Notify.newsAll(server, on, Notify.Tone.NOTE, "voyage.monolith.lapsed", name(p), UpliftRules.LAPSE);
            PlanetPeoples.put(server, p.withUplift(p.uplift().told()));
        }
    }

    /** Whoever holds one in a ship's seat sees where it would come down, and by whom. */
    private static void aim(MinecraftServer server) {
        tellLapsed(server);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!(p.getVehicle() instanceof ShipEntity ship) || !p.getMainHandItem().is(Voyage.MONOLITH_ITEM.get())) continue;
            BlockPos at = below(ship).orElse(null);
            String no = ship.design().of(dev.primordia.core.voyage.ship.ModuleKind.BAY_DOOR).isEmpty() ? "no_bay" : at == null ? "too_high" : refusal(p, p.serverLevel(), at, town -> sharedLately(p, town)).orElse("");
            if (!no.isEmpty()) {
                Notify.bar(p, Notify.Tone.NOTE, "voyage.monolith.no." + no);
                continue;
            }
            PlanetPeople people = PlanetPeoples.of(server, p.serverLevel().dimension().location().toString()).orElseThrow();
            int[] to = UpliftRules.target(people, at.getX(), at.getZ()).orElseThrow();
            Notify.bar(p, Notify.Tone.HINT, "voyage.monolith.aim", to[1] < 0 ? people.camps().get(to[0]).name() : people.cities().orElseThrow().cities().get(to[1]).name());
            for (int i = 0; i < 16; i++) {
                double a = i * Math.PI / 8;
                p.serverLevel().sendParticles(p, ParticleTypes.END_ROD, true, at.getX() + 0.5 + Math.cos(a) * 1.5, at.getY() + 0.2, at.getZ() + 0.5 + Math.sin(a) * 1.5, 1, 0, 0, 0, 0);
            }
        }
    }

    // ---- while it stands --------------------------------------------------------------------------------------

    /**
     * Whether a player may not take a Monolith away. Its own town may, and gets it back; another only in a war between
     * the two, with the server's PvP on and somebody of the owners there to see it. One whose people are in space stays.
     */
    static boolean kept(ServerPlayer p, ServerLevel level, BlockPos pos) {
        BlockPos foot = MonolithBlock.foot(level.getBlockState(pos), pos);
        Uplift u = at(level, foot).orElse(null);
        if (u == null) return false;
        if (u.done()) return true;
        return !may(p, u);
    }

    /** Whether a player is of the town a Monolith is, or of one that may fight it now. */
    private static boolean may(ServerPlayer p, Uplift u) {
        String team = PlanetPeoples.team(p.server, p.getUUID());
        if (u.team().equals(team)) return true;
        return PeopleDeals.atWar(p.server, team, u.team()) && PrimordiaConfig.get(PrimordiaConfig.CREATURE_PVP) && p.server.isPvpAllowed() && !members(p.server, u.team()).isEmpty();
    }

    /**
     * Whether the people a Monolith is raising are safe from a player, as the Monolith is: nobody hurts or lifts them
     * but its own town and one that may fight it. Give the camp or the city they are of, and -1 for the other.
     */
    static boolean guarded(ServerPlayer p, String planet, int camp, int city) {
        if (p.gameMode.isCreative()) return false;
        Uplift u = PlanetPeoples.of(p.server, planet).map(PlanetPeople::uplift).orElse(Uplift.NONE);
        if (!u.rising() || !(camp >= 0 && camp == u.camp() || city >= 0 && city == u.city()) || may(p, u)) return false;
        Notify.bar(p, Notify.Tone.DANGER, "voyage.monolith.guarded");
        return true;
    }

    /** The work of the Monolith whose foot is here. */
    private static Optional<Uplift> at(ServerLevel level, BlockPos foot) {
        return PlanetPeoples.of(level.getServer(), level.dimension().location().toString()).map(PlanetPeople::uplift)
                .filter(u -> !u.none() && u.x() == foot.getX() && u.y() == foot.getY() && u.z() == foot.getZ());
    }

    /** One was broken: its work stops where it is. The town that set it down gets it back; an enemy gets nothing. */
    static void broken(ServerPlayer p, ServerLevel level, BlockPos pos) {
        BlockPos foot = MonolithBlock.foot(level.getBlockState(pos), pos);
        Uplift u = at(level, foot).orElse(null);
        if (u == null) {
            // One that lapsed, or that never worked: whoever takes it up keeps it.
            PlanetPeoples.of(p.server, level.dimension().location().toString()).filter(x -> x.uplift().stands(foot.getX(), foot.getY(), foot.getZ()))
                    .ifPresent(x -> PlanetPeoples.put(p.server, UpliftRules.taken(x)));
            if (!p.gameMode.isCreative()) p.getInventory().placeItemBackInInventory(Voyage.MONOLITH_ITEM.get().getDefaultInstance());
            return;
        }
        PlanetPeople people = PlanetPeoples.of(p.server, level.dimension().location().toString()).orElseThrow();
        boolean own = u.team().equals(PlanetPeoples.team(p.server, p.getUUID()));
        Notify.newsAll(p.server, members(p.server, u.team()), own ? Notify.Tone.NOTE : Notify.Tone.DANGER, own ? "voyage.monolith.taken_up" : "voyage.monolith.lost", name(people));
        PlanetPeoples.put(p.server, UpliftRules.stop(people));
        if (own && !p.gameMode.isCreative()) p.getInventory().placeItemBackInInventory(Voyage.MONOLITH_ITEM.get().getDefaultInstance());
    }

    /** Whether a column of a growing city is left alone: the Monolith's own, and land somebody has claimed. */
    static boolean spared(ServerLevel level, PlanetPeople p, int x, int z) {
        Uplift u = p.uplift();
        if ((!u.none() || u.stands(u.x(), u.y(), u.z())) && Math.abs(x - u.x()) <= 1 && Math.abs(z - u.z()) <= 1) return true;
        return u.camp() >= 0 && Claims.map(level.getServer()).ownerAt(new ChunkRef(p.planet(), x >> 4, z >> 4)).isPresent();
    }

    /** What the people a Monolith raises are called: the camp or city it stands by. */
    private static String name(PlanetPeople p) {
        Uplift u = p.uplift();
        return u.city() >= 0 ? p.cities().orElseThrow().cities().get(u.city()).name() : p.camps().get(u.camp()).name();
    }

    /** Everyone online whose team this is. */
    static List<UUID> members(MinecraftServer server, String team) {
        return server.getPlayerList().getPlayers().stream().map(Entity::getUUID).filter(id -> PlanetPeoples.team(server, id).equals(team)).toList();
    }

    /** Tells a town how far its Monolith has brought them. */
    static void tell(PlanetLevel level, PlanetPeople p, List<UpliftRules.Event> events) {
        for (UpliftRules.Event e : events)
            if (e != UpliftRules.Event.LAPSED) Notify.newsAll(level.getServer(), members(level.getServer(), p.uplift().team()), Notify.Tone.NEWS, switch (e) {
                case VILLAGE -> "voyage.monolith.village";
                case TOWN -> "voyage.monolith.town";
                case CITY, LAPSED -> "voyage.monolith.city";
            }, name(p));
    }

    /** A people has reached space: an empire of their own, and the ally of the town whose Monolith brought them there. */
    static void space(PlanetLevel level, PlanetPeople p) {
        MinecraftServer server = level.getServer();
        City from = UpliftRules.launches(p);
        String team = p.uplift().none() ? "" : p.uplift().team();
        var nation = p.cities().orElseThrow().nationOf(from);
        YoungEmpires.found(server, p, from, nation, team);
        for (UUID id : members(server, team)) {
            ServerPlayer pl = server.getPlayerList().getPlayer(id);
            if (pl != null) NeoForge.EVENT_BUS.post(new DeedEvent(pl, DeedEvent.PEOPLE_RAISED, p.planet()));
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static Optional<String> forTestsRefusal(ServerPlayer p, ServerLevel level, BlockPos at) {
        return refusal(p, level, at);
    }

    public static boolean forTestsSetDown(ServerPlayer p, ServerLevel level, BlockPos foot) {
        return setDown(p, level, foot);
    }

    public static boolean forTestsLetDown(ServerPlayer p) {
        return letDown(p);
    }
}
