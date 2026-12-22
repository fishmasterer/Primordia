package dev.primordia.neoforge.voyage;

import com.mojang.logging.LogUtils;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.voyage.Planet;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Grounds;
import dev.primordia.neoforge.voyage.space.Grounds.Opened;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.Util;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;

/**
 * The planets round every star that has no planet file: reading one from orbit, and opening it to land on
 * (docs/runtime-planets.md). They are rolled from their star when someone comes near ({@link StarPlanets}), away from
 * the server thread, and only a planet someone lands on is kept ({@link RuntimePlanets}). One that is kept is always
 * the one shown, whatever a later version would roll.
 */
public final class Landings {
    private Landings() {}

    /** Lets a ship that flies down to a planet ({@link Grounds}) land on it the way the map's Jump does. */
    static void register() {
        Grounds.Hook.set(new Grounds() {
            @Override
            public Opened open(ServerPlayer pilot, int star, int index) {
                return Landings.open(pilot, star, index);
            }

            @Override
            public void prepare(MinecraftServer server, int star) {
                Landings.prepare(server, star);
            }
        });
    }

    private static final Logger LOG = LogUtils.getLogger();
    private static final ServerScoped<Map<Integer, CompletableFuture<List<PlanetRecipe>>>> rolls = ServerScoped.of(HashMap::new); // memory-only: worked out from the stars, by address

    // ---- what is there ----------------------------------------------------------------------------------------

    /** Starts rolling a star's planets, if they aren't yet. Call it when a ship sets out for a star or arrives. */
    public static CompletableFuture<List<PlanetRecipe>> prepare(MinecraftServer server, int star) {
        Optional<Star> s = Galaxies.galaxy(server).star(star);
        if (s.isEmpty() || s.get().planets().isEmpty()) return CompletableFuture.completedFuture(List.of());
        return rolls.get().computeIfAbsent(star, k -> CompletableFuture.supplyAsync(() -> StarPlanets.roll(Galaxies.galaxy(server), s.get()), Util.backgroundExecutor()).exceptionally(e -> {
            LOG.error("Primordia could not roll the planets of star {}", star, e);
            return List.of();
        }));
    }

    /** A generated planet by its id, kept or not. Waits for its star's planets if they aren't rolled. Empty for any other id. */
    static Optional<PlanetRecipe> recipe(MinecraftServer server, String planet) {
        Optional<PlanetRecipe> kept = RuntimePlanets.recipe(server, planet);
        if (kept.isPresent()) return kept;
        Optional<PlanetId> id = PlanetId.ofDimension(planet);
        OptionalInt star = id.map(StarPlanets::star).orElse(OptionalInt.empty());
        if (star.isEmpty()) return Optional.empty();
        return prepare(server, star.getAsInt()).join().stream().filter(r -> r.id().equals(id.get())).findFirst();
    }

    /** The same, but without waiting: empty while its star's planets are still being rolled. */
    public static Optional<PlanetRecipe> rolled(MinecraftServer server, String planet) {
        OptionalInt star = PlanetId.ofDimension(planet).map(StarPlanets::star).orElse(OptionalInt.empty());
        boolean waiting = star.isPresent() && !prepare(server, star.getAsInt()).isDone();
        return waiting ? RuntimePlanets.recipe(server, planet) : recipe(server, planet);
    }

    static Optional<Planet> planet(MinecraftServer server, String planet) {
        return recipe(server, planet).map(PlanetRecipe::planet);
    }

    /** The star a generated planet circles. Empty for any other place, and for the test planet. */
    static Optional<Star> star(MinecraftServer server, String planet) {
        OptionalInt star = PlanetId.ofDimension(planet).map(StarPlanets::star).orElse(OptionalInt.empty());
        return star.isEmpty() ? Optional.empty() : Galaxies.galaxy(server).star(star.getAsInt());
    }

    // ---- landing ----------------------------------------------------------------------------------------------

    /**
     * Opens a planet for a pilot to land on, keeping it if it is new. Refused when the server has as many open as it
     * allows. A planet that is open already never is.
     */
    public static Opened open(ServerPlayer pilot, int star, int index) {
        if (index < 0 || index > 99 || star < 0) return new Opened(null, "voyage.jump.unknown");
        return open(pilot.server, StarPlanets.id(star, index));
    }

    static Opened open(MinecraftServer server, PlanetId id) {
        Optional<PlanetRecipe> recipe = recipe(server, id.dimension());
        if (recipe.isEmpty()) return new Opened(null, "voyage.jump.unknown");
        if (!RuntimePlanets.hasRoom(server, id)) return new Opened(null, "voyage.jump.planets_full");
        ServerLevel level = RuntimePlanets.make(server, recipe.get());
        return level == null ? new Opened(null, "voyage.jump.closed") : new Opened(level, "");
    }

    /** Why the map's Jump can't take this pilot to a generated planet, beyond what holds for every planet: its star must be charted and in reach. */
    static Optional<String> refusal(ServerPlayer p, String planet) {
        Optional<Star> star = star(p.server, planet);
        if (star.isEmpty()) return Optional.empty();
        if (Galaxies.at(p).address() == star.get().address()) return Optional.empty();
        if (!Galaxies.Data.get(p.server).charted(Galaxies.team(p)).contains(star.get().address())) return Optional.of("voyage.jump.unknown");
        return Galaxies.at(p).distance(star.get()) <= Jumps.reach(p) ? Optional.empty() : Optional.of("voyage.jump.star_far");
    }

    // ---- reading a planet from orbit --------------------------------------------------------------------------

    /**
     * What the map shows of generated planets, by id: every planet of the star the ship is at, once they are rolled,
     * and those this pilot has landed on.
     */
    static CompoundTag scan(ServerPlayer p) {
        CompoundTag out = new CompoundTag();
        int at = Galaxies.at(p).address();
        for (PlanetRecipe r : prepare(p.server, at).getNow(List.of())) read(p, RuntimePlanets.recipe(p.server, r.id().dimension()).orElse(r), out);
        for (String id : Voyage.Data.get(p.server).planetsOf(p.getUUID())) if (!out.contains(id)) RuntimePlanets.recipe(p.server, id).ifPresent(r -> read(p, r, out));
        return out;
    }

    public static CompoundTag forTestsScan(ServerPlayer p) {
        return scan(p);
    }

    private static void read(ServerPlayer p, PlanetRecipe r, CompoundTag into) {
        into.put(r.id().dimension(), read(r, Planets.cover(p, r.planet())));
    }

    static CompoundTag read(PlanetRecipe r, double cover) {
        CompoundTag t = new CompoundTag();
        t.putString("Name", r.name());
        t.putString("Kind", r.kind());
        t.putDouble("Gravity", r.gravity());
        ListTag hazards = new ListTag();
        for (String h : r.hazards()) hazards.add(StringTag.valueOf(h));
        t.put("Hazards", hazards);
        t.putString("Life", r.life().isNone() ? "none" : r.life().apex() ? "apex" : "life");
        t.putBoolean("Sea", r.sea());
        t.putInt("Signals", r.sites().size()); // how many finds, as a scan tells it: never what they are
        String top = r.script().dressing() == null ? "" : r.script().dressing().top();
        t.putInt("Land", colour(top.isEmpty() ? r.palette().surface() : top));
        t.putInt("Low", r.fluid().equals("minecraft:air") ? colour(r.palette().rock()) : colour(r.fluid()));
        t.putDouble("Cover", cover);
        return t;
    }

    /** A block's colour on a vanilla map. */
    private static int colour(String block) {
        ResourceLocation id = ResourceLocation.tryParse(block);
        return id == null ? 0x808080 : BuiltInRegistries.BLOCK.get(id).defaultMapColor().col;
    }

    /** Rolls the planets of the star a pilot is at, and sends what they show once that is done, if the pilot is still there. */
    static void scanFor(ServerPlayer p) {
        int star = Galaxies.at(p).address();
        CompletableFuture<List<PlanetRecipe>> work = prepare(p.server, star);
        // Sent even if it is done by now: it may have finished just after the map they were sent was written.
        MinecraftServer server = p.server;
        work.thenAcceptAsync(done -> {
            ServerPlayer now = server.getPlayerList().getPlayer(p.getUUID());
            if (now != null && Jumps.piloting(now).isPresent() && Galaxies.at(now).address() == star) Net.send(now, new VoyagePayloads.Scan(scan(now)));
        }, server);
    }
}
