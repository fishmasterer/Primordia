package dev.primordia.neoforge.wild.spawn;

import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.wild.spawn.BucketOdds;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.core.wild.spawn.SpawnPoint;
import dev.primordia.core.wild.spawn.SpawnRules;
import dev.primordia.core.wild.spawn.SpawnerRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/**
 * Primordia's own wild spawner (step 2 of the wild spawning design). Once a second for each player it counts the
 * wild herds within 64 blocks and, if there is room, places at most one herd from the habitat files in a column 24 to
 * 64 blocks away. Creatures it makes are removed when nobody is around, so explored land keeps changing.
 */
public final class WildSpawner {
    private WildSpawner() {}

    public static final String OLD_WORLD_NICHE = "old_world";

    public static void register() {
        NeoForge.EVENT_BUS.addListener(WildSpawner::tick);
    }

    public static SpawnerRules.Config config() {
        return SpawnerRules.Config.DEFAULT.withDensity(PrimordiaConfig.get(PrimordiaConfig.WILD_DENSITY));
    }

    public static BucketOdds odds() {
        List<? extends Double> o = PrimordiaConfig.get(PrimordiaConfig.WILD_BUCKET_ODDS);
        try {
            if (o.size() == 4) return new BucketOdds(o.get(0), o.get(1), o.get(2), o.get(3));
        } catch (IllegalArgumentException ignored) {
            // all zero: fall back to the defaults
        }
        return BucketOdds.DEFAULT;
    }

    private static void tick(ServerTickEvent.Post e) {
        var server = e.getServer();
        if (!server.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return;
        int now = server.getTickCount();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            // Once a second per player, spread over the second so players don't all pass on the same tick.
            if (Math.floorMod(now + p.getId() * 7, 20) != 0) continue;
            pass(p.serverLevel(), p, p.getRandom().nextLong());
        }
    }

    /** Which layer's wildlife a player is among: under water, deep in the ground, or up on the land. */
    static Niche.Context layer(ServerLevel level, ServerPlayer p) {
        if (p.isUnderWater()) return Niche.Context.WATER;
        return SpawnProbe.inCave(level, p.blockPosition()) ? Niche.Context.CAVE : Niche.Context.LAND;
    }

    /** What one pass did, for the command and tests. */
    public enum Result { SPAWNED, FULL, NO_COLUMN, NOTHING_FITS }

    /** One pass for a player: count, look for a column, pick a niche, place the herd. */
    public static Result pass(ServerLevel level, ServerPlayer player, long seed) {
        if (level instanceof dev.primordia.neoforge.civ.field.FieldLevel || dev.primordia.neoforge.arena.ArenaLevel.borrowed(level)) return Result.FULL; // nothing lives on a battlefield or in an arena
        SpawnerRules.Config usual = config(), cfg = usual;
        if (level instanceof dev.primordia.neoforge.worldgen.PlanetLevel planet && !planet.recipe().life().homes().isEmpty())
            cfg = usual.on(planet.recipe().character().grade(), dev.primordia.core.wild.PlanetNatives.ecology(planet.recipe()));
        else if (!(level instanceof dev.primordia.neoforge.worldgen.PlanetLevel)) cfg = usual.in(layer(level, player));
        if (cfg.density() <= 0) return Result.FULL;
        Random random = new Random(seed);
        Census census = census(level, player.position().x, player.position().z);
        int space = Integer.MAX_VALUE;
        if (level instanceof dev.primordia.neoforge.worldgen.PlanetLevel) { // one planet holds only so many, however many teams are on it
            space = SpawnerRules.planetRoom(wildOn(level), census.creatures, cfg, usual);
            if (space <= 0) return Result.FULL;
        }
        // Cheap early stop: if even the most generous cap is reached, skip the world lookups.
        if (census.creatures >= Math.round(cfg.hardLimit() * cfg.density())) return Result.FULL;
        int[] d = SpawnerRules.column(random);
        int x = player.getBlockX() + d[0], z = player.getBlockZ() + d[1];
        BlockPos probe = new BlockPos(x, player.getBlockY(), z);
        if (!level.isLoaded(probe) || !level.isPositionEntityTicking(probe) || !level.getWorldBorder().isWithinBounds(probe))
            return Result.NO_COLUMN;
        double spacing2 = (double) SpawnerRules.SPACING * SpawnerRules.SPACING;
        for (ServerPlayer other : level.players())
            if (other.distanceToSqr(x + 0.5, other.getY(), z + 0.5) < spacing2) return Result.NO_COLUMN;
        if (census.near(x + 0.5, z + 0.5, SpawnerRules.SPACING)) return Result.NO_COLUMN;

        // Only look within a band around the player's height, so a miner deep down or a flier high up gets wildlife
        // at their own level rather than herds far above or below that despawn again (despawning is by 3D distance).
        int py = player.getBlockY(), band = SpawnerRules.VERTICAL_BAND;
        int top, bottom;
        if (level.dimensionType().hasCeiling()) {
            top = py + 24;
            bottom = py - 24;
        } else {
            int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            top = Math.min(surface + 1, py + band);
            bottom = Math.max(Math.min(surface, py) - 32, py - band);
        }
        if (top < bottom) return Result.NO_COLUMN;
        var cond = SpawnProbe.conditions(level, x, z, bottom, top);
        // Each point takes its niches from the biome at that point (a cave biome below a forest, for example).
        List<SpawnRules.Check> checks = new ArrayList<>();
        Set<String> seenNiches = new HashSet<>();
        boolean room = false, town = dev.primordia.neoforge.wild.Settled.refusesHerds(level, x, z);
        for (SpawnPoint point : cond.points()) {
            if (town && dev.primordia.neoforge.wild.Settled.inTheStreets(point.context())) continue;
            var habitat = WildSpawning.habitat(level, new BlockPos(x, point.y(), z));
            var one = new dev.primordia.core.wild.spawn.SpawnConditions(cond.time(), cond.weather(), List.of(point));
            for (Niche n : habitat.niches()) {
                if (!SpawnerRules.hasRoom(n.context(), census.herds, census.creatures, habitat.density(), cfg)) continue;
                room = true;
                var ch = SpawnRules.check(n, one);
                if (ch.fits() && seenNiches.add(n.id())) checks.add(ch);
            }
        }
        if (!room && !town && !cond.points().isEmpty()) return Result.FULL;
        Optional<SpawnRules.Pick> pick = SpawnRules.pick(checks, odds(), id -> census.byNiche.getOrDefault(id, 0), random);
        if (pick.isEmpty()) return Result.NOTHING_FITS;
        if (space < pick.get().niche().herdMin()) return Result.FULL;
        if (dev.primordia.neoforge.start.StartWorld.safe(level, x, z) && !plantEater(level, new BlockPos(x, pick.get().point().y(), z), pick.get().niche())) return Result.NOTHING_FITS;
        spawnHerd(level, pick.get(), new BlockPos(x, pick.get().point().y(), z), random.nextLong(), space);
        return Result.SPAWNED;
    }

    /** Whether what a niche puts here eats only plants. */
    private static boolean plantEater(ServerLevel level, BlockPos at, Niche niche) {
        var biome = dev.primordia.neoforge.voyage.TerraChunks.nativeBiome(level, at);
        String id = SpawnProbe.biomeId(biome);
        var body = niche.slot() >= 0 ? dev.primordia.neoforge.progress.WildSpawns.designFor(level, id, biome, niche.slot())
                : dev.primordia.neoforge.progress.WildSpawns.designForNiche(level, id, biome, niche);
        return !dev.primordia.core.progress.Diet.of(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE).eatsMeat();
    }

    /** Places a picked herd around {@code at}, all one species, with the spawned mark. Returns the members placed. */
    public static List<CreatureEntity> spawnHerd(ServerLevel level, SpawnRules.Pick pick, BlockPos at, long seed) {
        return spawnHerd(level, pick, at, seed, Integer.MAX_VALUE);
    }

    /** The spawner's own creatures in a whole level. */
    public static int wildOn(ServerLevel level) {
        return level.getEntities(Primordia.CREATURE.get(), c -> c.isAlive() && c.wildMark() != null).size();
    }

    /** @param most the most members it may have */
    private static List<CreatureEntity> spawnHerd(ServerLevel level, SpawnRules.Pick pick, BlockPos at, long seed, int most) {
        Random random = new Random(seed);
        Niche niche = pick.niche();
        SpawnGroupData herd;
        if (niche.slot() >= 0) {
            herd = CreatureEntity.herd(seed, niche.slot(), niche.context() == Niche.Context.LAND, at);
        } else { // a niche with a species of its own
            var biome = dev.primordia.neoforge.voyage.TerraChunks.nativeBiome(level, at);
            var design = dev.primordia.neoforge.progress.WildSpawns.designForNiche(level, SpawnProbe.biomeId(biome), biome, niche);
            dev.primordia.neoforge.species.SpeciesRegistry.get(level.getServer()).ensureWild(design, design.name());
            herd = CreatureEntity.herd(seed, design);
        }
        long herdId = seed == 0 ? 1 : seed;
        List<CreatureEntity> out = new ArrayList<>();
        for (int i = 0; i < Math.min(most, pick.herd()); i++) {
            BlockPos pos = i == 0 ? at : near(level, at, niche.context(), random);
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) break;
            c.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360f, 0);
            WildMark mark = new WildMark(herdId, niche.id(), niche.context(), level.getGameTime(), niche.rhythm());
            mark.amphibious = WildMark.amphibious(niche);
            c.setWildMark(mark);
            herd = c.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.NATURAL, herd);
            // Bodies are sized by their design, so check the space once it is known: no spawning inside a wall.
            if (!level.noBlockCollision(c, c.getBoundingBox().deflate(0.05))) {
                c.discard();
                continue;
            }
            level.addFreshEntityWithPassengers(c);
            out.add(c);
        }
        return out;
    }

    /** A spot of the same kind a few blocks from {@code at}, or {@code at} itself. */
    static BlockPos near(ServerLevel level, BlockPos at, Niche.Context context, Random random) {
        for (int tries = 0; tries < 4; tries++) {
            int x = at.getX() + random.nextInt(7) - 3, z = at.getZ() + random.nextInt(7) - 3;
            if (!level.isLoaded(new BlockPos(x, at.getY(), z))) continue;
            for (SpawnPoint p : SpawnProbe.points(level, x, z, at.getY() - 3, at.getY() + 3))
                if (p.context() == context) return new BlockPos(x, p.y(), z);
        }
        return at;
    }

    /** Wild herds and spawner-made creatures around a spot. */
    public static final class Census {
        public final Map<Niche.Context, Integer> herds = new EnumMap<>(Niche.Context.class);
        /** Herds of each niche (by id) around the spot, for variety in what spawns next. */
        public final Map<String, Integer> byNiche = new java.util.HashMap<>();
        public int creatures;
        final List<CreatureEntity> wild = new ArrayList<>();

        boolean near(double x, double z, int r) {
            for (CreatureEntity c : wild) {
                double dx = c.getX() - x, dz = c.getZ() - z;
                if (dx * dx + dz * dz < (double) r * r) return true;
            }
            return false;
        }
    }

    /**
     * Counts the wild herds near a spot (by herd, not by animal), out to the far despawn range: herds that wander past
     * the cap radius still count until they are actually gone, so they can't pile up just outside it. Nest herds count as one herd each; old
     * wild creatures without a herd count as a herd per three.
     */
    public static Census census(ServerLevel level, double x, double z) {
        int r = SpawnerRules.FAR;
        AABB box = new AABB(x - r, level.getMinBuildHeight(), z - r, x + r, level.getMaxBuildHeight(), z + r);
        Census c = new Census();
        Set<Object> seen = new HashSet<>();
        Map<Niche.Context, Integer> loose = new EnumMap<>(Niche.Context.class);
        for (CreatureEntity e : level.getEntitiesOfClass(CreatureEntity.class, box,
                e -> e.isAlive() && !e.isTame() && e.groupOwner().isEmpty())) {
            double dx = e.getX() - x, dz = e.getZ() - z;
            if (dx * dx + dz * dz > (double) r * r) continue;
            c.wild.add(e);
            WildMark m = e.wildMark();
            if (m != null) c.creatures++;
            Niche.Context ctx = SpawnerRules.group(m == null ? Niche.Context.LAND : m.context);
            Object key = m != null && m.herd != 0 ? m.herd : e.homeNest();
            if (key == null) loose.merge(ctx, 1, Integer::sum);
            else if (seen.add(key)) {
                c.herds.merge(ctx, 1, Integer::sum);
                if (m != null && m.herd != 0) c.byNiche.merge(m.niche, 1, Integer::sum);
            }
        }
        loose.forEach((ctx, n) -> c.herds.merge(ctx, (n + 2) / 3, Integer::sum));
        return c;
    }

    // ---- despawn -------------------------------------------------------------------------------------------

    /** Whether a spawner-made creature should go now. Called every tick from its despawn check. */
    public static boolean shouldDespawn(CreatureEntity c, ServerLevel level) {
        WildMark m = c.wildMark();
        if (m == null || keepReason(c, level) != null) {
            if (m != null) m.farTicks = 0;
            return false;
        }
        if ((level.getGameTime() + c.getId()) % SpawnerRules.TOWN_CHECK == 0 && dev.primordia.neoforge.wild.Settled.overstayed(c, level)) return true;
        var nearest = level.getNearestPlayer(c, -1.0);
        double d2 = nearest == null ? Double.POSITIVE_INFINITY : nearest.distanceToSqr(c);
        if (d2 > (double) SpawnerRules.FAR * SpawnerRules.FAR) m.farTicks++;
        else m.farTicks = 0;
        return SpawnerRules.despawn(level.getGameTime() - m.spawnedAt, m.farTicks, d2);
    }

    /**
     * Why a creature is never removed right now, or null. What is never removed: anything owned, herd-nest and nest-kept members, giants and apexes, anything brought from another world by ship, anything named,
     * ridden or leashed, anything in a fight, downed or mid-Impress, and a creature someone interacted with lately.
     * Spawner alphas rotate with their herd, so herds don't leave a permanent alpha behind.
     */
    @org.jetbrains.annotations.Nullable
    public static String keepReason(CreatureEntity c, ServerLevel level) {
        if (c.isTame() || c.groupOwner().isPresent()) return "owned";
        if (c.homeNest() != null || c.keptAt() != null) return "nest";
        if (c.isGiant() || c.isApex()) return "giant or apex";
        if (c.getPersistentData().contains(dev.primordia.neoforge.voyage.Sanctuaries.TAG)) return "brought";
        if (c.isPersistenceRequired() && !c.isAlpha()) return "named"; // a name tag; alphas rotate with their herd
        if (c.isPassenger() || c.isVehicle() || c.isLeashed()) return "ridden or leashed";
        if (c.isDowned()) return "downed";
        if (c.impress().active()) return "impress";
        if (c.getTarget() != null || (c.getLastHurtByMob() != null && c.tickCount - c.getLastHurtByMobTimestamp() < 200)) return "fighting";
        WildMark m = c.wildMark();
        if (m != null && SpawnerRules.remembered(m.rememberedUntil, level.getGameTime())) return "remembered";
        return null;
    }

    /** Existing worlds: an old wild creature with no owner, nest or rank gets the spawned mark so it can drain away. */
    public static boolean drainsFromOldWorld(CreatureEntity c) {
        return !c.isTame() && !c.isPersistenceRequired() && c.groupOwner().isEmpty() && c.homeNest() == null && c.keptAt() == null
                && c.rank() == StageGoals.Rank.NORMAL && !c.getTags().contains(dev.primordia.neoforge.nest.Raids.RAIDER_TAG);
    }

    /** Dated now, so old wildlife gets a day's grace before the age rule applies (it still goes if nobody comes near). */
    public static WildMark oldWorldMark(long now) {
        return new WildMark(0, OLD_WORLD_NICHE, Niche.Context.LAND, now);
    }
}
