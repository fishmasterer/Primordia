package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.Codec;
import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetClock;
import dev.primordia.core.galaxy.PlanetHeavens;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A planet's own day (docs/planet-sky.md): its sun turns at its day's length, or stands still, worked out from the
 * world's game time and the recipe ({@link PlanetClock}). Only the light and the sky follow it; every timer of the
 * game keeps the world's day. The one thing kept is how much of the planet's time has been slept through.
 */
public final class PlanetDays {
    private PlanetDays() {}

    /** World data {@code primordia_planet_days}: game ticks skipped by sleeping, by planet. */
    public static final class Data extends WorldStore<Map<String, Long>> {
        public static final String NAME = "primordia_planet_days";

        /** {@code Slept}: planet dimension to ticks. */
        static final Codec<Map<String, Long>> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.<Map<String, Long>>create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, Codec.LONG), "Slept", Map.of()).forGetter(m -> m)
        ).apply(i, m -> m));

        public static final Kind<Map<String, Long>, Data> KIND = WorldStore.kind(NAME, SaveFormats.PLANET_DAYS, CODEC, Map::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Map<String, Long> slept) {
            super(KIND, slept);
        }

        public static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    /** Which planet's sky each player inside a ship was last shown. */
    private static final ServerScoped<Map<UUID, ResourceLocation>> shown = ServerScoped.perPlayer(HashMap::new); // memory-only: shown again

    /** The planet's character, when it was dealt one and its sun can move: not a story planet, nor an airless one, whose night never ends. */
    public static Optional<PlanetCharacter> character(PlanetLevel level) {
        if (level.dimensionType().hasFixedTime()) return Optional.empty();
        return level.recipe().dealt();
    }

    /** Game ticks slept through on a planet. */
    public static long slept(MinecraftServer server, String dimension) {
        return Data.get(server).get().getOrDefault(dimension, 0L);
    }

    /** The planet's time of day, in the game's units. */
    public static long dayTime(PlanetLevel level, PlanetCharacter c) {
        return PlanetClock.dayTime(c.day(), level.recipe().seed(), level.getGameTime(), slept(level.getServer(), level.dimension().location().toString()));
    }

    /** The time of day a level's sky shows: a planet's own, a fixed one, or the world's. */
    public static long shownTime(ServerLevel level) {
        if (level.dimensionType().fixedTime().isPresent()) return level.dimensionType().fixedTime().getAsLong();
        if (level instanceof PlanetLevel planet) {
            Optional<PlanetCharacter> c = character(planet);
            if (c.isPresent()) return dayTime(planet, c.get());
        }
        return level.getDayTime();
    }

    /**
     * The time of day creatures keep, in the game's units: a planet's own on the server, and on a client the one its
     * world already shows. Only for the time of day; a count of days stays on the world's clock.
     */
    public static long hours(net.minecraft.world.level.Level level) {
        return level instanceof ServerLevel s ? shownTime(s) : level.getDayTime();
    }

    // ---- sleeping ---------------------------------------------------------------------------------------------

    /**
     * Everyone on a turning planet is asleep: its night passes, there only. The home world's time never moves. With
     * anyone on the planet awake the game wakes the sleepers as usual and no time is skipped.
     */
    static void sleptThrough(SleepFinishedTimeEvent e) {
        if (!(e.getLevel() instanceof PlanetLevel planet)) return;
        Optional<PlanetCharacter> c = character(planet);
        if (c.isEmpty() || c.get().day().locked()) return;
        if (!planet.players().stream().allMatch(p -> p.isSpectator() || p.isSleepingLongEnough())) return;
        String dim = planet.dimension().location().toString();
        long was = slept(planet.getServer(), dim), skip = PlanetClock.toDawn(c.get().day(), planet.recipe().seed(), planet.getGameTime(), was);
        if (skip <= 0) return;
        Data.get(planet.getServer()).update(m -> {
            Map<String, Long> out = new HashMap<>(m);
            out.put(dim, was + skip);
            return Map.copyOf(out);
        });
        for (ServerPlayer p : planet.players()) show(p, planet);
        shown.get().values().removeIf(dim::equals); // those inside ships over it are shown again
    }

    // ---- telling clients --------------------------------------------------------------------------------------

    /** What a client is told of a planet's day and sky. */
    public static Optional<PlanetSkyMsg> message(PlanetLevel level) {
        Optional<PlanetCharacter> dealt = level.recipe().dealt();
        if (dealt.isEmpty()) return Optional.empty();
        PlanetCharacter c = dealt.get();
        String dim = level.dimension().location().toString();
        Optional<Star> star = PlanetId.ofDimension(dim).map(StarPlanets::star).filter(java.util.OptionalInt::isPresent)
                .flatMap(s -> dev.primordia.neoforge.voyage.Galaxies.galaxy(level.getServer()).star(s.getAsInt()));
        int packed = PlanetHeavens.packStar(star.map(Star::kind).orElse(Star.Kind.YELLOW), star.flatMap(dev.primordia.core.galaxy.StarPairs::of));
        return Optional.of(new PlanetSkyMsg(level.dimension().location(), level.recipe().seed(), c.day().length(), c.day().spin().ordinal(),
                slept(level.getServer(), dim), packed, PlanetHeavens.pack(c.sky())));
    }

    private static void show(ServerPlayer p, PlanetLevel planet) {
        message(planet).ifPresent(m -> Net.send(p, m));
        PlanetWeathers.show(p, planet);
    }

    /** Those inside ships over a planet are shown its sky and weather again. */
    static void forget(String dim) {
        shown.get().values().removeIf(r -> r.toString().equals(dim));
    }

    static void arrived(net.minecraft.world.entity.player.Player player) {
        if (player instanceof ServerPlayer p && p.level() instanceof PlanetLevel planet) show(p, planet);
    }

    /** Those inside a ship see the sky of the planet it is over: shown once for each planet, and after a night slept there. */
    private static void riders(MinecraftServer server) {
        if (server.getLevel(dev.primordia.neoforge.voyage.Interiors.KEY) == null) return;
        dev.primordia.neoforge.voyage.Rides.told(server).forEach((p, r) -> {
            if (r.dim().equals(shown.get().get(p.getUUID()))) return;
            shown.get().put(p.getUUID(), r.dim());
            if (server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, r.dim())) instanceof PlanetLevel planet)
                show(p, planet);
        });
    }

    /** Game-bus listeners. */
    @EventBusSubscriber(modid = Primordia.MODID)
    public static final class Events {
        private Events() {}

        @SubscribeEvent
        public static void loggedIn(PlayerEvent.PlayerLoggedInEvent e) {
            arrived(e.getEntity());
        }

        @SubscribeEvent
        public static void changed(PlayerEvent.PlayerChangedDimensionEvent e) {
            arrived(e.getEntity());
            if (e.getEntity() instanceof ServerPlayer p) shown.get().remove(p.getUUID());
        }

        @SubscribeEvent
        public static void respawned(PlayerEvent.PlayerRespawnEvent e) {
            arrived(e.getEntity());
        }

        @SubscribeEvent
        public static void slept(SleepFinishedTimeEvent e) {
            sleptThrough(e);
        }

        @SubscribeEvent
        public static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) {
            if (e.getServer().getTickCount() % 20 == 7) riders(e.getServer());
        }
    }

    /** The message, on the mod bus. */
    @EventBusSubscriber(modid = Primordia.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Payloads {
        private Payloads() {}

        @SubscribeEvent
        public static void register(RegisterPayloadHandlersEvent e) {
            e.registrar("2").playToClient(PlanetSkyMsg.TYPE, PlanetSkyMsg.STREAM_CODEC,
                    (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.PlanetSkyClient.arrive(msg)))
                    .playToClient(PlanetWeatherMsg.TYPE, PlanetWeatherMsg.STREAM_CODEC,
                    (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.PlanetWeatherClient.arrive(msg)));
        }
    }
}
