package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CitySize;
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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.List;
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
        CityGround.Gate g = gate(p.serverLevel(), c);
        BlockPos at = new BlockPos(c.x() + g.dx() + g.outX() * CityFront.CLEAR, c.y() + 1, c.z() + g.dz() + g.outZ() * CityFront.CLEAR);
        boolean open = c.trait() == RivalTrait.HERMIT && RivalCities.townOf(server, p.getUUID()).filter(t -> RivalCities.relation(server, c, t) >= CityFront.FRIEND).isPresent();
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

    /** How far apart the looks at the ground before a gate are, how far from the gate's height it may be, and how many of the nine have to be good. */
    private static final int LOOK = 5, OFF = 2, ENOUGH = 6;

    /** The gate that people come to: the great gate, or for a town whose great gate looks at a hillside or water, another with level ground before it. */
    static CityGround.Gate gate(ServerLevel level, RivalCity c) {
        List<CityGround.Gate> all = c.ground().gates(c.size());
        CityGround.Gate great = all.get(0);
        if (c.size().atLeast(CitySize.CITY)) return great; // its other gates are small ones in the wall
        int most = ground(level, c, great);
        if (most < 0 || most >= ENOUGH) return great;
        CityGround.Gate best = great;
        for (CityGround.Gate g : all) {
            int good = ground(level, c, g);
            if (good > most) {
                most = good;
                best = g;
            }
        }
        return best;
    }

    /** How many of nine places before a gate are dry and level with it, or -1 while they aren't loaded. */
    private static int ground(ServerLevel level, RivalCity c, CityGround.Gate g) {
        int good = 0;
        for (int side = -1; side <= 1; side++) for (int i = 0; i < 3; i++) {
            int out = CityFront.CLEAR + 2 + i * LOOK, x = c.x() + g.dx() + g.outX() * out + g.outZ() * side * LOOK, z = c.z() + g.dz() + g.outZ() * out - g.outX() * side * LOOK;
            if (!level.hasChunk(x >> 4, z >> 4)) return -1;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (Math.abs(y - c.y() - 1) <= OFF && level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) good++;
        }
        return good;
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
