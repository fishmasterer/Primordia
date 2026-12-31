package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The ruler who comes after a town's first city is won, or with an offer when that is their last city ({@link RivalPlans#guest}), in the flesh: they stand before its Hall and talk as in
 * their own. They are never saved; {@link RivalPlans} knows whether they are still there.
 */
public final class RulerVisits {
    private RulerVisits() {}

    /** How far from the Hall they stand, and how near a player has to be for them not to walk off in the middle of a talk. */
    private static final int NEAR = 4, FAR = 9, TALKS = 12;

    /** Who stands at which town. */
    private static final ServerScoped<Map<UUID, UUID>> HERE = ServerScoped.of(HashMap::new); // memory-only: they come again

    static void register() {
        WorldClock.every(100, server -> { for (Town t : List.copyOf(TownSavedData.get(server).all())) look(server, t); });
    }

    /** Puts them there, or sends them home. */
    private static void look(MinecraftServer server, Town t) {
        CreatureEntity there = Optional.ofNullable(HERE.get().get(t.id())).map(id -> RivalCityWorld.find(server, id)).filter(CreatureEntity.class::isInstance).map(CreatureEntity.class::cast).orElse(null);
        UUID v = RivalPlans.guest(server, t.id()).orElse(null);
        if (v == null) {
            if (there == null) HERE.get().remove(t.id());
            else if (there.level().getNearestPlayer(there, TALKS) == null) {
                RivalCityWorld.send(server, RivalCityWorld.cityOf(there).orElseThrow(), there);
                HERE.get().remove(t.id());
            }
            return;
        }
        if (there != null) return;
        Town.Hall h = t.hall();
        RivalCityData.get(server).get(v).ifPresent(c -> RivalCities.level(server, h.dim()).flatMap(level -> spot(level, new BlockPos(h.x(), h.y(), h.z())).map(at ->
                RivalCityWorld.apart(level, c, RivalCityWorld.CHIEF, at, new Vec3(h.x() + 0.5, at.getY() + 1.5, h.z() + 0.5)))).ifPresent(e -> HERE.get().put(t.id(), e.getUUID())));
    }


    /** Free ground near the Hall, on its level, the nearest first; empty while that isn't loaded. */
    private static Optional<BlockPos> spot(ServerLevel level, BlockPos hall) {
        for (int r = NEAR; r <= FAR; r++) for (int i = 0; i < 16; i++) {
            double a = (i + 4) * Math.PI / 8; // south of it first, where most Halls have their door
            BlockPos at = hall.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r));
            if (!level.isLoaded(at)) return Optional.empty();
            at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
            if (Math.abs(at.getY() - hall.getY()) <= 4 && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)
                    && level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getFluidState(at).isEmpty()) return Optional.of(at);
        }
        return Optional.empty();
    }

    /** Who stands at a town now (tests); looks first. */
    public static Optional<CreatureEntity> forTestsAt(MinecraftServer server, Town t) {
        look(server, t);
        return Optional.ofNullable(HERE.get().get(t.id())).map(id -> RivalCityWorld.find(server, id)).filter(CreatureEntity.class::isInstance).map(CreatureEntity.class::cast);
    }
}
