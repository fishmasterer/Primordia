package dev.primordia.neoforge.tribe;

import dev.primordia.core.job.AutoCounts;
import dev.primordia.core.job.DayRoutine;
import dev.primordia.core.job.Needs;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The world side of the tribe's day ({@link DayRoutine}): what the routine asks of one member now, the Work late
 * nights, and the beds in finished Dens. The routine's goals are in {@link TribeLife}.
 */
public final class TribeDay {
    private TribeDay() {}

    /** tribe → the night ({@link DayRoutine#nightOf}) it works late. */
    private static final ServerScoped<Map<UUID, Long>> LATE = ServerScoped.of(() -> new HashMap<>()); // memory-only: Work late is for one night; a restart that night drops it

    /** Work late, from the order wheel: the coming night the tribe skips the fire and works until midnight. */
    public static void workLate(ServerLevel level, Tribe t) {
        LATE.get().put(t.id(), DayRoutine.nightAhead(level.getDayTime()));
    }

    public static boolean late(Tribe t, long dayTime) {
        Long n = LATE.get().get(t.id());
        return n != null && n == DayRoutine.nightOf(dayTime);
    }

    /** What the routine asks of this member now. */
    public static DayRoutine.Doing doing(CreatureEntity c, Tribe t) {
        long now = c.level().getDayTime();
        String job = TribeRoles.roleOf(t, c.getUUID());
        Optional<RivalRaids.Raid> raid = RivalRaids.raidOn(t.id());
        boolean alarm = raid.isPresent() && raid.get().spawned();
        // The bell wakes the guards and the militia; those out with a wound rest.
        boolean guards = job.equals(Roles.GUARD), hurt = guards && dev.primordia.neoforge.civ.war.Garrisons.hurt(c.getServer(), t.id(), c.getUUID());
        if (hurt) job = Roles.IDLE;
        else if ((guards || dev.primordia.neoforge.civ.war.Garrisons.militia(t.id(), c.getUUID())) && dev.primordia.neoforge.civ.war.GuardPosts.alarmed(c.getServer(), t.id())) alarm = true;
        if (!alarm) {
            var square = dev.primordia.neoforge.civ.Moods.square(t.id(), c.getUUID());
            if (square.isPresent()) return square.get();
        }
        double days = AutoCounts.foodDays(t.food(), t.population());
        boolean urgent = alarm || (!c.isBaby() && Needs.onFood(job, days));
        if (!alarm && dev.primordia.neoforge.civ.TownScenes.holds(c.getUUID())) return DayRoutine.Doing.SCENE; // food can wait the few seconds it lasts
        int i = TribeLife.indexOf(t, c.getUUID());
        int watch = job.equals(Roles.GUARD) ? guardIndex(t, c.getUUID()) : 0;
        return DayRoutine.doing(now, new DayRoutine.Who(c.isBaby(), job, i % 2, watch, late(t, now) || CrewOrders.late(c, now), raid.isPresent() && !alarm, urgent));
    }

    /** Whether this member, asked into a scene, is still free for it: no alarm, order or fight has it. */
    public static boolean inScene(CreatureEntity c, Tribe t) {
        return TribeLife.free(c).isPresent() && doing(c, t) == DayRoutine.Doing.SCENE;
    }

    /** Whether this member has nothing to do and may be asked into a scene: no job, a break, the evening fire, or for guards the night watch. */
    public static boolean atLeisure(CreatureEntity c, Tribe t) {
        if (TribeLife.free(c).isEmpty()) return false;
        String job = TribeRoles.roleOf(t, c.getUUID());
        return switch (doing(c, t)) {
            case BREAK, FIRE -> true;
            case WORK -> c.isBaby() || job.isEmpty() || job.equals(Roles.IDLE) || job.equals(Roles.GUARD) && DayRoutine.part(c.level().getDayTime()) == DayRoutine.Part.NIGHT;
            default -> false;
        };
    }

    /** Whether this grown member can leave what it does to put out a fire: it isn't asleep, on watch, in a protest or called to arms. */
    public static boolean mayHelp(CreatureEntity c, Tribe t) {
        return !c.isBaby() && TribeLife.free(c).isPresent() && switch (doing(c, t)) {
            case BREAK, FIRE, WORK -> true;
            default -> false;
        };
    }

    /** This guard's place among the tribe's guards, so they split evenly into two watches. */
    static int guardIndex(Tribe t, UUID member) {
        int n = 0;
        for (TribeMember m : t.members()) {
            if (m.id().equals(member)) return n;
            if (TribeRoles.roleOf(t, m.id()).equals(Roles.GUARD)) n++;
        }
        return n;
    }

    // ---- Den beds -----------------------------------------------------------------------------------------------

    private record Beds(List<BlockPos> dens, long found) {}
    private static final ServerScoped<Map<UUID, Beds>> BEDS = ServerScoped.of(() -> new HashMap<>()); // memory-only: where each tribe's Dens are, rebuilt from the work board

    /**
     * Where member {@code index} sleeps: the settlement's beds ({@link HutLife#beds}: straw beds in Dens, beds in the
     * town's Houses) are taken in member order; the rest sleep by the fire ({@link Optional#empty}).
     */
    static Optional<Vec3> bed(ServerLevel level, Tribe t, int index) {
        List<Vec3> beds = HutLife.beds(level, t);
        return index >= 0 && index < beds.size() ? Optional.of(beds.get(index)) : Optional.empty();
    }

    /** The floor in the middle of each finished Den. Rechecked every 10 seconds. */
    static List<BlockPos> dens(ServerLevel level, Tribe t) {
        long now = level.getGameTime();
        Beds b = BEDS.get().get(t.id());
        if (b != null && now - b.found() < 200) return b.dens();
        List<BlockPos> out = new ArrayList<>();
        MinecraftServer server = level.getServer();
        var board = WorkData.get(server).board();
        for (HutPlan h : TribeRoles.work(server, t).huts()) {
            if (!h.done() || h.kind() != HutKind.DEN) continue;
            board.get(h.order()).ifPresent(o -> {
                if (!level.dimension().location().toString().equals(o.dimension())) return;
                if (HutRooms.isRoom(o)) HutRooms.place(level, o).ifPresent(p -> out.add(p.floor()));
                else floor(level, TribeHuts.hutBlocks(o)).ifPresent(out::add);
            });
        }
        BEDS.get().put(t.id(), new Beds(List.copyOf(out), now));
        return out;
    }

    /** A spot to lie in the middle of a hut's blocks: open, with solid ground under it. */
    static Optional<BlockPos> floor(ServerLevel level, List<BlockPos> blocks) {
        if (blocks.isEmpty()) return Optional.empty();
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE, minY = Integer.MAX_VALUE;
        for (BlockPos p : blocks) {
            minX = Math.min(minX, p.getX()); maxX = Math.max(maxX, p.getX());
            minZ = Math.min(minZ, p.getZ()); maxZ = Math.max(maxZ, p.getZ());
            minY = Math.min(minY, p.getY());
        }
        BlockPos centre = new BlockPos((minX + maxX) / 2, minY, (minZ + maxZ) / 2);
        for (int dy = 0; dy <= 3; dy++)
            for (int dx = 0; dx <= 1; dx++)
                for (int dz = 0; dz <= 1; dz++) {
                    BlockPos p = centre.offset(dx, dy, dz);
                    if (level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                            && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                            && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP))
                        return Optional.of(p);
                }
        return Optional.empty();
    }

    static void forget(UUID tribe) {
        LATE.get().remove(tribe);
        BEDS.get().remove(tribe);
    }
}
