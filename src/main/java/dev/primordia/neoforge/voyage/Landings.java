package dev.primordia.neoforge.voyage;

import com.mojang.logging.LogUtils;
import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetCharacters;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.voyage.Planet;
import dev.primordia.neoforge.PrimordiaConfig;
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
import net.minecraft.world.level.ChunkPos;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Set;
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
        RuntimePlanets.upgradeWith(Landings::upgrade);
    }

    // ---- planets kept from before they had a character ---------------------------------------------------------

    /** How near a claim, a colony or a changed chunk no people of an upgraded planet settle, in blocks. */
    static final int CLEAR_OF_WORK = 64;

    /**
     * The character a kept planet from before characters is given as it opens: what its star deals it today, fitted
     * to its ground ({@link PlanetCharacters#upgrade}), less any place within {@link #CLEAR_OF_WORK} blocks of
     * someone's claim, colony or changed chunk, so nothing anyone made moves. Empty while the star's planets are
     * still being rolled (asked for now, so the next opening has them) or with {@code upgradeSavedPlanets} off.
     */
    static Optional<PlanetRecipe> upgrade(MinecraftServer server, PlanetRecipe saved) {
        if (!PrimordiaConfig.get(PrimordiaConfig.UPGRADE_SAVED_PLANETS)) return Optional.empty();
        OptionalInt star = StarPlanets.star(saved.id());
        if (star.isEmpty()) return Optional.empty();
        CompletableFuture<List<PlanetRecipe>> rolled = prepare(server, star.getAsInt());
        if (!rolled.isDone()) return Optional.empty();
        Optional<PlanetRecipe> fresh = rolled.join().stream().filter(r -> r.id().equals(saved.id())).findFirst();
        if (fresh.isEmpty()) return Optional.empty();
        PlanetCharacter c = PlanetCharacters.upgrade(saved, fresh.get().character());
        if (c.people().isPresent()) {
            Set<Long> claimed = RuntimePlanets.claimed(server, saved.id());
            List<int[]> colonies = Voyage.Data.get(server).allOutposts().stream().filter(o -> o.planet().equals(saved.id().dimension()))
                    .map(o -> new int[]{o.x(), o.z()}).toList();
            List<ChunkPos> near = new ArrayList<>();
            for (PlanetCharacter.Place p : c.people().get().places()) near.addAll(chunksNear(p));
            long started = System.nanoTime();
            Set<ChunkPos> changed = RuntimePlanets.changedWhileClosed(server, saved.id(), near);
            LOG.info("Planet {}: read {} chunks near its people's places in {} ms, {} changed", saved.id().dimension(), near.size(),
                    (System.nanoTime() - started) / 1_000_000, changed.size());
            c = PlanetCharacters.without(c, p -> {
                int reach = p.size() + CLEAR_OF_WORK;
                for (ChunkPos pos : chunksNear(p)) if (claimed.contains(pos.toLong()) || changed.contains(pos)) return false;
                return colonies.stream().noneMatch(o -> Math.hypot(o[0] - p.x(), o[1] - p.z()) <= reach);
            });
        }
        return Optional.of(saved.withCharacter(c));
    }

    /** The chunks that come within {@link #CLEAR_OF_WORK} blocks of a place. */
    private static List<ChunkPos> chunksNear(PlanetCharacter.Place p) {
        int reach = p.size() + CLEAR_OF_WORK;
        List<ChunkPos> out = new ArrayList<>();
        for (int cx = (p.x() - reach) >> 4; cx <= (p.x() + reach) >> 4; cx++)
            for (int cz = (p.z() - reach) >> 4; cz <= (p.z() + reach) >> 4; cz++) {
                // The chunk's nearest point to the middle of the place.
                int nx = Math.max(cx << 4, Math.min(p.x(), (cx << 4) + 15)), nz = Math.max(cz << 4, Math.min(p.z(), (cz << 4) + 15));
                if (Math.hypot(nx - p.x(), nz - p.z()) <= reach) out.add(new ChunkPos(cx, cz));
            }
        return out;
    }

    private static final Logger LOG = LogUtils.getLogger();
    private static final ServerScoped<Map<Integer, CompletableFuture<List<PlanetRecipe>>>> rolls = ServerScoped.of(HashMap::new); // memory-only: worked out from the stars, by address

    // ---- what is there ----------------------------------------------------------------------------------------

    /** Starts rolling a star's planets, if they aren't yet. Call it when a ship sets out for a star or arrives. */
    public static CompletableFuture<List<PlanetRecipe>> prepare(MinecraftServer server, int star) {
        var galaxy = Galaxies.galaxy(server);
        Optional<Star> s = galaxy.star(star);
        if (s.isEmpty()) return CompletableFuture.completedFuture(List.of());
        PlanetCharacters.Deal deal = deal(server, s.get());
        return rolls.get().computeIfAbsent(star, k -> CompletableFuture.supplyAsync(() -> StarPlanets.roll(galaxy, s.get(), deal), Util.backgroundExecutor()).exceptionally(e -> {
            LOG.error("Primordia could not roll the planets of star {}", star, e);
            return List.of();
        }));
    }

    /**
     * How the server's settings deal a star's planets. An empire's starting stars get no people of their own: by its
     * starting stars, not whoever holds the star now, so a planet is the same whenever it is first read.
     */
    static PlanetCharacters.Deal deal(MinecraftServer server, Star star) {
        boolean empire = Galaxies.galaxy(server).gloam(star)
                || EmpireRealms.realms(server).values().stream().anyMatch(r -> r.stars().contains(star.address()));
        double share = PrimordiaConfig.get(PrimordiaConfig.PLANET_PEOPLES) ? PrimordiaConfig.get(PrimordiaConfig.PEOPLE_SHARE) : 0;
        return new PlanetCharacters.Deal(empire, share, PrimordiaConfig.get(PrimordiaConfig.PLANET_HAZARDS));
    }

    /** A generated planet by its id, kept or not. Waits for its star's planets if they aren't rolled. Empty for any other id. */
    static Optional<PlanetRecipe> recipe(MinecraftServer server, String planet) {
        if (WorldBreaker.broken(server, planet)) return Optional.empty();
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
        return waiting && !WorldBreaker.broken(server, planet) ? RuntimePlanets.recipe(server, planet) : recipe(server, planet);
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
        if (WorldBreaker.broken(server, id.dimension())) return new Opened(null, "voyage.jump.broken");
        Optional<PlanetRecipe> recipe = recipe(server, id.dimension());
        if (recipe.isEmpty()) return new Opened(null, "voyage.jump.unknown");
        if (!RuntimePlanets.hasRoom(server, id)) return new Opened(null, "voyage.jump.planets_full");
        boolean first = RuntimePlanets.recipe(server, id.dimension()).isEmpty();
        ServerLevel level = RuntimePlanets.make(server, recipe.get());
        if (level != null && first) WorldBreaker.watch(server, id.dimension());
        // The first to land on a world an empire has raised finds it raised.
        if (level != null && first) star(server, id.dimension()).flatMap(s -> EmpireRealms.raisedPlanet(server, s.address()))
                .filter(id.dimension()::equals).ifPresent(p -> Climates.raise(server, p));
        return level == null ? new Opened(null, "voyage.jump.closed") : new Opened(level, "");
    }

    /** Why the map's Jump can't take this pilot to a generated planet, beyond what holds for every planet: its star must be charted and in reach. */
    static Optional<String> refusal(ServerPlayer p, String planet) {
        Optional<Star> star = star(p.server, planet);
        if (star.isEmpty()) return Optional.empty();
        if (Galaxies.at(p).address() == star.get().address()) return Optional.empty();
        if (!Galaxies.Data.get(p.server).charted(Galaxies.team(p)).contains(star.get().address())) return Optional.of("voyage.jump.unknown");
        return Galaxies.at(p).distance(star.get()) <= Galaxies.galaxy(p.server).coreSpace().reach(Galaxies.at(p), star.get(), Jumps.reach(p), Jumps.drive(p)) ? Optional.empty() : Optional.of("voyage.jump.star_far");
    }

    // ---- reading a planet from orbit --------------------------------------------------------------------------

    /**
     * What the map shows of generated planets, by id: every planet of the star the ship is at, once they are rolled,
     * and those this pilot has landed on.
     */
    static CompoundTag scan(ServerPlayer p) {
        CompoundTag out = new CompoundTag();
        int at = Galaxies.at(p).address();
        for (PlanetRecipe r : prepare(p.server, at).getNow(List.of())) {
            if (WorldBreaker.broken(p.server, r.id().dimension())) continue;
            PlanetRecipe shown = RuntimePlanets.recipe(p.server, r.id().dimension()).orElse(r);
            read(p, shown, out);
            // Read from orbit, a people's camp fires or city lights are seen: the star is marked on everyone's map.
            if (shown.character().tech().peopled()) Galaxies.Data.get(p.server).sawPeople(at);
        }
        for (String id : Voyage.Data.get(p.server).planetsOf(p.getUUID())) if (!out.contains(id)) RuntimePlanets.recipe(p.server, id).ifPresent(r -> read(p, r, out));
        return out;
    }

    public static Opened forTestsOpen(MinecraftServer server, PlanetId id) {
        return open(server, id);
    }

    public static CompoundTag forTestsScan(ServerPlayer p) {
        return scan(p);
    }

    private static void read(ServerPlayer p, PlanetRecipe r, CompoundTag into) {
        CompoundTag t = read(r, Planets.cover(p, r.planet()));
        Galaxies.galaxy(p.server).star(Integer.parseInt(r.id().star())).ifPresent(s -> t.putLong("Seed", dev.primordia.core.galaxy.StarSystem.ball(s, r.id().index())));
        t.putString("Lacks", Planets.lacks(p, r.planet()).map(h -> h.id).orElse(""));
        into.put(r.id().dimension(), t);
    }

    /** What a star's worlds look like from above, by their number there, with their seeds. A star whose worlds aren't worked out yet has none here. */
    static CompoundTag balls(MinecraftServer server, Star star) {
        CompoundTag out = new CompoundTag();
        for (PlanetRecipe r : prepare(server, star.address()).getNow(List.of())) {
            CompoundTag t = new CompoundTag();
            PlanetRecipe now = RuntimePlanets.recipe(server, r.id().dimension()).orElse(r);
            t.putIntArray("Look", dev.primordia.core.galaxy.deep.BallLooks.of(now, Landings::colour).pack());
            t.putLong("Seed", dev.primordia.core.galaxy.StarSystem.ball(star, r.id().index()));
            out.put("" + r.id().index(), t);
        }
        return out;
    }

    /** How one planet looks from space, as {@link #balls} has it; a planet with no recipe yet has no {@code Look}. */
    static CompoundTag ball(MinecraftServer server, String planet) {
        CompoundTag t = new CompoundTag();
        RuntimePlanets.recipe(server, planet).ifPresent(r -> {
            t.putIntArray("Look", dev.primordia.core.galaxy.deep.BallLooks.of(r, Landings::colour).pack());
            star(server, planet).ifPresent(s -> t.putLong("Seed", dev.primordia.core.galaxy.StarSystem.ball(s, r.id().index())));
        });
        return t;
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
        // Its ball on the map, as it is in the Deep.
        t.putIntArray("Look", dev.primordia.core.galaxy.deep.BallLooks.of(r, Landings::colour).pack());
        t.putDouble("Cover", cover);
        ListTag traits = new ListTag();
        for (String line : dev.primordia.core.galaxy.PlanetTraits.lines(r)) traits.add(StringTag.valueOf(line));
        t.put("Traits", traits);
        return t;
    }

    /** A generated planet's land and low ground, as "land,low" in hex, or "" for one with a file of its own. */
    static String colours(MinecraftServer server, String planet) {
        return RuntimePlanets.recipe(server, planet).map(r -> {
            CompoundTag t = read(r, 0);
            return Integer.toHexString(t.getInt("Land")) + "," + Integer.toHexString(t.getInt("Low"));
        }).orElse("");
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
