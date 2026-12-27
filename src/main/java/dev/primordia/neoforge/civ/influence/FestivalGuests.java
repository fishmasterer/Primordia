package dev.primordia.neoforge.civ.influence;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The people a neighbour sends to a festival: the buyers at a {@link Fair}. Nobody can hurt them, and they leave with it. */
public final class FestivalGuests {
    private FestivalGuests() {}

    /** On every guest. The word is from when they were champions, and stays because creatures are saved with it. */
    public static final String TAG = "PrimordiaChampion";

    static void register() {
        NeoForge.EVENT_BUS.addListener(FestivalGuests::hurt);
        NeoForge.EVENT_BUS.addListener(FestivalGuests::joined);
    }

    /** The first guest of honour, or else the nearest city you have met and don't hold. */
    static Optional<RivalCity> rival(MinecraftServer server, Town t, List<UUID> guests) {
        RivalCityData data = RivalCityData.get(server);
        for (UUID g : guests) {
            Optional<RivalCity> c = data.get(g);
            if (c.isPresent()) return c;
        }
        RivalCity best = null;
        for (UUID id : data.atlas(t.id())) {
            Optional<RivalCity> c = data.get(id);
            Optional<CityStanding> st = data.existing(id, t.id());
            if (c.isEmpty() || st.isEmpty() || !st.get().met() || st.get().holds()) continue;
            if (best == null || Influence.distance(t, c.get()) < Influence.distance(t, best)) best = c.get();
        }
        return Optional.ofNullable(best);
    }

    /** A creature of the city's species, made for a festival (not yet added to the level). */
    static CreatureEntity guest(MinecraftServer server, ServerLevel level, RivalCity city, BlockPos at) {
        var body = SpeciesRegistry.get(server).find(city.species()).map(sp -> sp.body());
        CreatureEntity e = body.isEmpty() ? null : Primordia.CREATURE.get().create(level);
        if (e == null) return null;
        e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        e.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null);
        e.setGenome(body.get());
        e.setGroupOwner(dev.primordia.core.ownership.Owner.settlement(city.id()));
        e.addTag(TAG);
        return e;
    }

    /** A free spot a few blocks from {@code h}, on its floor. */
    public static BlockPos ring(ServerLevel level, BlockPos h) {
        int[][] tries = {{4, 0}, {-4, 0}, {0, 4}, {0, -4}, {3, 3}, {-3, -3}, {2, 0}, {-2, 0}};
        for (int[] d : tries)
            for (int dy = 0; dy <= 2; dy++)
                for (int sign : new int[] {1, -1}) {
                    BlockPos p = h.offset(d[0], dy * sign, d[1]);
                    if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()
                            && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP))
                        return p;
                }
        return h;
    }

    /** The festival is over or broke up: whoever is still at the stalls leaves. */
    static void clear(MinecraftServer server, Festivals.Session s) {
        discard(server, s.buyer);
        s.buyer = null;
    }

    static void discard(MinecraftServer server, UUID id) {
        if (id == null) return;
        for (ServerLevel l : server.getAllLevels()) {
            Entity e = l.getEntity(id);
            if (e != null) e.discard();
        }
    }

    /** Whether {@code e} is a guest of a festival under way. */
    public static boolean isGuest(Entity e) {
        if (!e.getTags().contains(TAG)) return false;
        for (Festivals.Session s : Festivals.all()) if (e.getUUID().equals(s.buyer)) return true;
        return false;
    }

    private static void hurt(LivingIncomingDamageEvent e) {
        if (!e.getEntity().level().isClientSide && isGuest(e.getEntity())) e.setCanceled(true);
    }

    /** A guest left over from a festival that is gone (a restart) walks off. */
    private static void joined(EntityJoinLevelEvent e) {
        if (!e.getLevel().isClientSide() && e.loadedFromDisk() && e.getEntity().getTags().contains(TAG) && !isGuest(e.getEntity()))
            e.setCanceled(true);
    }
}
