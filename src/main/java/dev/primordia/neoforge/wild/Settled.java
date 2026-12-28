package dev.primordia.neoforge.wild;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.tribe.CampPlan;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.core.wild.spawn.SpawnerRules;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.voyage.people.PlanetCities;
import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import dev.primordia.neoforge.wild.spawn.WildMark;
import dev.primordia.neoforge.wild.spawn.WildSpawner;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Ground that people live on, where wildlife has no home. Wild herds may cross a city, a castle or a camp, but none
 * spawns there, rests there or nests there, and one that stays is gone once nobody is looking. A player's own tribe and
 * town only keep new herds from spawning: a nest or a penned creature there is theirs to keep.
 */
public final class Settled {
    private Settled() {}

    /** The middle of the city, castle or camp whose ground a spot is on, give or take {@code margin} blocks. Null in the wild. Only x and z count. */
    @Nullable
    public static Vec3 middle(ServerLevel level, double x, double z, int margin) {
        var server = level.getServer();
        String dim = level.dimension().location().toString();
        for (RivalCity c : RivalCityData.get(server).places())
            if (c.placed() && c.dim().equals(dim) && Math.max(Math.abs(x - c.x()), Math.abs(z - c.z())) <= c.reach() + margin && c.beyond(x, z) <= margin)
                return new Vec3(c.x() + 0.5, c.y(), c.z() + 0.5);
        int camp = CampPlan.REACH + margin;
        for (RivalTribe r : RivalSavedData.get(server).all())
            if (r.placed() && r.camp().dim().equals(dim) && Math.hypot(x - r.camp().x(), z - r.camp().z()) <= camp)
                return new Vec3(r.camp().x() + 0.5, r.camp().y(), r.camp().z() + 0.5);
        var city = PlanetCities.cityAt(level, x, z);
        if (city.isPresent()) return new Vec3(city.get().x() + 0.5, city.get().y(), city.get().z() + 0.5);
        return PlanetPeoples.campAt(level, x, z).map(c -> new Vec3(c.x() + 0.5, 0, c.z() + 0.5)).orElse(null);
    }

    public static boolean at(ServerLevel level, BlockPos pos) {
        return middle(level, pos.getX() + 0.5, pos.getZ() + 0.5, 0) != null;
    }

    /** Whether no land or air herd may spawn in a column: on or beside settled ground, a player's own included. */
    public static boolean refusesHerds(ServerLevel level, int x, int z) {
        return near(level, x, z, SpawnerRules.TOWN_MARGIN);
    }

    /** Whether settled ground, a player's own tribe or town included, comes within {@code margin} blocks of a column. */
    public static boolean near(ServerLevel level, int x, int z, int margin) {
        if (middle(level, x + 0.5, z + 0.5, margin) != null) return true;
        var claims = Claims.map(level.getServer());
        String dim = level.dimension().location().toString();
        for (int cx = x - margin >> 4; cx <= x + margin >> 4; cx++)
            for (int cz = z - margin >> 4; cz <= z + margin >> 4; cz++)
                if (claims.ownerAt(ChunkRef.ofBlock(dim, cx << 4, cz << 4)).filter(o -> Claimant.SETTLEMENT.equals(o.kind())).isPresent()) return true;
        return false;
    }

    /** What lives under a city or in its water is not in its streets. */
    public static boolean inTheStreets(Niche.Context c) {
        return c == Niche.Context.LAND || c == Niche.Context.AIR;
    }

    /** A member of a herd whose nest a city or camp was built over has no nest to keep it there any more. */
    public static void leaveNest(CreatureEntity c, ServerLevel level) {
        BlockPos nest = c.homeNest();
        if (nest == null || c.isTame() || !at(level, nest)) return;
        c.setHomeNest(null);
        // One herd still, by the nest they had, so that they leave together.
        c.setWildMark(new WildMark(nest.asLong(), WildSpawner.OLD_WORLD_NICHE, Niche.Context.LAND, level.getGameTime()));
        if (c.impressedByAnyone()) c.remember();
    }

    /** Whether a wild creature that nothing keeps has stayed in a city or camp too long, and nobody would see it go. Asked every {@link SpawnerRules#TOWN_CHECK} ticks. */
    public static boolean overstayed(CreatureEntity c, ServerLevel level) {
        WildMark m = c.wildMark();
        if (m == null || !inTheStreets(m.context)) return false;
        if (!at(level, c.blockPosition())) {
            m.townTicks = 0;
            return false;
        }
        m.townTicks += SpawnerRules.TOWN_CHECK;
        return SpawnerRules.overstayed(m.townTicks) && !watched(c, level);
    }

    private static boolean watched(CreatureEntity c, ServerLevel level) {
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            double d = p.distanceToSqr(c);
            if (d <= (double) SpawnerRules.TOWN_NEAR * SpawnerRules.TOWN_NEAR
                    || d <= (double) SpawnerRules.FAR * SpawnerRules.FAR && p.hasLineOfSight(c)) return true;
        }
        return false;
    }
}
