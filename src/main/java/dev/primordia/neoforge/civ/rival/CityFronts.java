package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.rival.CityFront;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.look.Dress;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.GatePayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Tells players near a rival city what stands before its great gate ({@link CityFront}, docs/city-moments.md). It is their own game that draws it:
 * nothing is placed or saved, so nothing can be stolen or is left when the city is won.
 */
public final class CityFronts {
    private CityFronts() {}

    /** How near a player has to be, and how often they are told, in ticks. */
    public static final double NEAR = 112;
    private static final int EVERY = 60;

    private record Seen(long day, CityFront.Kind kind, CityFront.Kind extra) {}

    /** What each city had before its gate today: one that changes its mind changes it at dawn. */
    private static final ServerScoped<Map<UUID, Seen>> TODAY = ServerScoped.of(HashMap::new); // memory-only: read again from what the city leans to

    static void register() { WorldClock.everyPlayer(EVERY, CityFronts::tell); }

    private static void tell(ServerPlayer p) {
        if (!RivalCities.enabled()) return;
        String dim = p.level().dimension().location().toString();
        for (RivalCity c : RivalCityData.get(p.server).all()) {
            if (!c.placed() || !c.dim().equals(dim) || Math.hypot(p.getX() - c.x(), p.getZ() - c.z()) > NEAR + c.reach()) continue;
            before(p, c).filter(m -> p.position().closerThan(m.gate().getCenter(), NEAR)).ifPresent(m -> Net.send(p, m));
        }
    }

    /** What this player sees before a city's gate, or none: it is somebody's, a castle, under water, in ruins or besieged. */
    public static Optional<GatePayload> before(ServerPlayer p, RivalCity c) {
        MinecraftServer server = p.server;
        if (!c.placed() || c.castle() || c.dwelling() != Dwelling.LAND || RivalCities.holder(server, c.id()).isPresent() || Sieges.on(server, c.id()).isPresent()
                || RivalCityWorld.missing(p.serverLevel(), c)) return Optional.empty();
        Seen s = seen(server, c);
        CityGround.Gate g = c.ground().gates(c.size()).get(0);
        BlockPos at = new BlockPos(c.x() + g.dx() + g.outX() * CityFront.CLEAR, c.y() + 1, c.z() + g.dz() + g.outZ() * CityFront.CLEAR);
        boolean open = c.trait() == RivalTrait.HERMIT && RivalCities.townOf(server, p.getUUID()).filter(t -> RivalCities.relation(server, c, t) >= c.trait().routeOpensAt()).isPresent();
        Dress.Job job = switch (s.kind) {
            case RAIDER -> Dress.Job.GUARD;
            case PREACHER -> Dress.Job.HEALER;
            case TRADER -> Dress.Job.TRADER;
            case BUILDER -> Dress.Job.BUILDER;
            case HERMIT -> Dress.Job.PLAIN;
        };
        return Optional.of(new GatePayload(c.id(), at, g.outX(), g.outZ(), s.kind.ordinal(), s.extra == null ? -1 : s.extra.ordinal(), open, CityMoments.flies(p.serverLevel(), c),
                SpeciesRegistry.get(server).find(c.species()).map(k -> k.body()), Dress.pack(job, 1, s.kind == CityFront.Kind.RAIDER, Civilizations.colour(server, c))));
    }

    /** Development only: what every city has, or null for its own ({@code VehicleShots}). */
    public static void forShots(CityFront.Kind kind) { shots = kind; }

    private static volatile CityFront.Kind shots;

    private static Seen seen(MinecraftServer server, RivalCity c) {
        if (shots != null) return new Seen(-1, shots, shots == CityFront.Kind.BUILDER ? CityFront.Kind.TRADER : null);
        long day = WorldClock.day(server);
        return TODAY.get().compute(c.id(), (id, was) -> {
            if (was != null && was.day == day) return was;
            var leans = RivalMinds.leaning(server, c);
            return new Seen(day, CityFront.of(c.trait(), leans), c.trait() == RivalTrait.BUILDER ? leans.map(CityFront::of).orElse(null) : null);
        });
    }
}
