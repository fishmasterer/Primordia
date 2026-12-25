package dev.primordia.neoforge.voyage.space;

import dev.primordia.core.civ.TownLevel;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.galaxy.deep.BallLooks;
import dev.primordia.core.galaxy.deep.BallMap;
import dev.primordia.core.galaxy.deep.CityLight;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Landings;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.voyage.people.EmpireCities;
import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * What the planets of a star have on them that can be seen from the Deep (docs/the-deep.md, "How it looks"): their real
 * ground, worked out from their recipes away from the server's own thread, and the cities on them.
 */
public final class Globes {
    private Globes() {}

    /** So many planets' ground is kept, the last ones asked for: some 12 KB each. */
    private static final int KEPT = 256;

    private static final ServerScoped<Map<String, CompletableFuture<Optional<BallMap>>>> maps = ServerScoped.of(() -> new LinkedHashMap<>(16, 0.75f, true) { // memory-only: worked out from the recipes
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, CompletableFuture<Optional<BallMap>>> e) {
            return size() > KEPT;
        }
    });

    /** Rolls a star's planets and works out their ground and an empire's cities there. Call it when a ship sets out for a star or arrives. */
    static CompletableFuture<Void> prepare(MinecraftServer server, int star) {
        CompletableFuture<List<PlanetRecipe>> rolls = Landings.prepare(server, star);
        // Nothing to wait for where all of it is ready.
        return rolls.isDone() ? work(server, rolls.join()) : rolls.thenComposeAsync(r -> work(server, r), server);
    }

    private static CompletableFuture<Void> work(MinecraftServer server, List<PlanetRecipe> rolled) {
        List<CompletableFuture<?>> all = new ArrayList<>();
        for (PlanetRecipe r : rolled) {
            String id = r.id().dimension();
            // A planet kept from before stands as it was saved, not as it would be rolled today.
            Landings.rolled(server, id).ifPresent(own -> {
                all.add(maps.get().computeIfAbsent(id, k -> CompletableFuture.supplyAsync(() -> BallLooks.map(own, Globes::fromAfar), Util.backgroundExecutor())
                        .exceptionally(e -> {
                            com.mojang.logging.LogUtils.getLogger().error("Primordia could not draw the ground of {} for its globe", id, e);
                            return Optional.empty();
                        })));
                all.add(EmpireCities.foresee(server, own));
            });
        }
        return CompletableFuture.allOf(all.toArray(CompletableFuture[]::new));
    }

    /** A made planet's ground, if it is worked out by now. */
    static Optional<BallMap> map(String planet) {
        var made = maps.get().get(planet);
        return made == null ? Optional.empty() : made.getNow(Optional.empty());
    }

    /** A block's colour from afar, as on the game's maps. */
    static int fromAfar(String block) {
        ResourceLocation id = ResourceLocation.tryParse(block);
        return id == null ? 0x808080 : BuiltInRegistries.BLOCK.get(id).defaultMapColor().col;
    }

    /** The ground of a star's made planets, as far as it is worked out, by planet: for the galaxy map. */
    public static CompoundTag grounds(MinecraftServer server, Star star) {
        CompoundTag out = new CompoundTag();
        for (SystemLayout.Body b : Deep.bodies(server, star)) map(b.id()).ifPresent(g -> out.putByteArray(b.id(), g.pack()));
        return out;
    }

    // ---- cities -----------------------------------------------------------------------------------------------

    /**
     * The cities on a body, as one player sees them: whose they are to that player, and bigger as they grow.
     *
     * @param half how far its land reaches each way from its middle
     */
    static List<CityLight> cities(MinecraftServer server, SystemLayout.Body b, double half, @Nullable ServerPlayer to) {
        UUID town = to == null ? null : RivalCities.townOf(server, to.getUUID()).map(t -> t.id()).orElse(null);
        List<CityLight> out = new ArrayList<>();
        if (b.kind() == SystemLayout.Kind.HOME) {
            BlockPos middle = to == null ? server.overworld().getSharedSpawnPos() : Deep.homeMiddle(to);
            String home = Level.OVERWORLD.location().toString();
            for (var t : TownSavedData.get(server).all())
                if (t.hall() != null && t.hall().dim().equals(home))
                    add(out, t.hall().x() - middle.getX(), t.hall().z() - middle.getZ(), half, 0.15 + 0.75 * t.level() / TownLevel.MAX, t.id().equals(town) ? CityLight.Who.YOURS : CityLight.Who.OTHERS);
            for (RivalCity c : RivalCityData.get(server).all())
                if (c.dim().equals(home)) add(out, c.x() - middle.getX(), c.z() - middle.getZ(), half, 0.1 + 0.6 * c.level() / TownLevel.MAX, CityLight.Who.PEOPLE);
            return out;
        }
        String team = to == null ? "" : PlanetPeoples.team(server, to.getUUID());
        Landings.rolled(server, b.id()).ifPresent(r -> out.addAll(EmpireCities.seen(server, r, team)));
        for (Outpost o : Voyage.Data.get(server).allOutposts())
            if (o.planet().equals(b.id())) add(out, o.x(), o.z(), half, 0.04 + 0.07 * o.buildings().size() + 0.03 * o.colonists().size(), Objects.equals(o.town(), town) ? CityLight.Who.YOURS : CityLight.Who.OTHERS);
        return out;
    }

    private static void add(List<CityLight> out, double x, double z, double half, double grown, CityLight.Who who) {
        if (Math.max(Math.abs(x), Math.abs(z)) <= half) out.add(CityLight.at(x, z, half, grown, who)); // beyond, it is over no spot of the ball
    }
}
