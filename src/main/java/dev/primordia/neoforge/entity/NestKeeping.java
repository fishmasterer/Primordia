package dev.primordia.neoforge.entity;

import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.companion.Order;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * The whistle's Nest order: a creature you choose lives around your home Nest instead of following you. It roams
 * within its Nest's radius, guards the Nest from monsters and raiders, is fed and healed by the Nest, and
 * leaves a pack slot free. Modelled on Cobblemon's pasture (pick who stays, they roam a set radius, collect them
 * again), Palworld's base (residents guard and live there, the party stays small) and the "wander near home"
 * order in Ice and Fire and Ark. Each Nest has room for as many residents as creatures that can wait inside it.
 */
public final class NestKeeping {
    private NestKeeping() {}

    /**
     * How far a resident roams until its Nest is loaded and gives its own radius (16 to 48 by level,
     * {@link NestBlockEntity#radius()}).
     */
    public static final int RADIUS = 16;
    /** A resident chases intruders this far past its roaming radius, then turns back. */
    public static final int CHASE = 6;
    /** Further than this from the Nest, a creature sent home travels there at once instead of walking. */
    public static final double WALK_RANGE = 48;

    /**
     * Sends {@code c} to live at {@code owner}'s home Nest. Returns null on success, or why it can't go.
     */
    @Nullable
    public static String send(ServerPlayer owner, CreatureEntity c) {
        NestBlockEntity nest = Nests.home(owner);
        if (nest == null) return "you have no Nest";
        if (nest.getLevel() != c.level()) return "your Nest is in another dimension";
        if (!c.elements().canLiveAt(nest.place())) return "it can't breathe at your Reef Nest";
        if (!nest.addResident(c)) return "your Nest is full (" + nest.residentCapacity() + " live there)";
        BlockPos pos = nest.getBlockPos();
        if (c.distanceToSqr(Vec3.atCenterOf(pos)) > WALK_RANGE * WALK_RANGE) travel(c, pos);
        c.keepAt(pos, nest.radius());
        c.setReefHome(nest.place() == dev.primordia.core.dwell.Dwelling.WATER);
        return null;
    }

    /**
     * Lets {@code c} live at {@code nest} (the Creatures tab's move to "This Nest"). Returns null on success, or why
     * it can't.
     */
    @Nullable
    public static String settle(NestBlockEntity nest, CreatureEntity c) {
        if (nest.getLevel() != c.level()) return "that Nest is in another dimension";
        if (!c.elements().canLiveAt(nest.place())) return "it can't breathe at that Reef Nest";
        if (!nest.addResident(c)) return "that Nest is full (" + nest.residentCapacity() + " live there)";
        BlockPos pos = nest.getBlockPos();
        if (c.distanceToSqr(Vec3.atCenterOf(pos)) > WALK_RANGE * WALK_RANGE) travel(c, pos);
        c.keepAt(pos, nest.radius());
        c.setReefHome(nest.place() == dev.primordia.core.dwell.Dwelling.WATER);
        return null;
    }

    /** A creature sent home from far away: a puff where it was, and it appears beside the Nest. */
    private static void travel(CreatureEntity c, BlockPos nest) {
        if (!(c.level() instanceof ServerLevel level)) return;
        level.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 0.5, c.getZ(), 12, 0.3, 0.3, 0.3, 0.02);
        level.getChunk(nest); // the Nest may be far off: load it before placing the creature
        int[][] around = {{2, 0}, {-2, 0}, {0, 2}, {0, -2}, {2, 2}, {-2, -2}, {2, -2}, {-2, 2}};
        boolean placed = false;
        for (int[] d : around) {
            if (c.randomTeleport(nest.getX() + 0.5 + d[0], nest.getY() + 1, nest.getZ() + 0.5 + d[1], false)) {
                placed = true;
                break;
            }
        }
        if (!placed) c.teleportTo(nest.getX() + 0.5, nest.getY() + 1, nest.getZ() + 0.5);
        c.getNavigation().stop();
        level.sendParticles(Motes.KIN.type(), c.getX(), c.getY() + 0.5, c.getZ(), 8, 0.4, 0.4, 0.4, 0);
    }

    /** The creature stops living at {@code nest}: frees its place there if the Nest is loaded. */
    static void leave(CreatureEntity c, @Nullable BlockPos nest) {
        if (nest != null) c.clearStatus(dev.primordia.core.companion.StatusBoard.Reason.STUCK); // that was about its work or its air there
        if (nest == null || !(c.level() instanceof ServerLevel level) || !level.isLoaded(nest)) return;
        if (level.getBlockEntity(nest) instanceof NestBlockEntity n) n.removeResident(c.getUUID());
    }

    /**
     * Every two seconds for a resident: if its Nest was broken or taken, it waits where it is (Stay) and its owner
     * hears why; an intruder that led it too far is dropped so it walks back.
     */
    public static void check(CreatureEntity c) {
        BlockPos nest = c.keptAt();
        if (nest == null || !(c.level() instanceof ServerLevel level) || !level.isLoaded(nest)) return;
        if (dev.primordia.neoforge.tribe.Pens.penned(c)) return; // kept in a tribe's Pen: its post sees to it
        NestBlockEntity at = level.getBlockEntity(nest) instanceof NestBlockEntity n ? n : null;
        boolean ours = at != null && at.owner() != null && at.owner().equals(c.getOwnerUUID());
        if (!ours) {
            c.setOrder(Order.STAY);
            if (c.getOwner() instanceof ServerPlayer owner) {
                Notify.news(owner, Notify.Tone.NOTE, "entity.nest_keeping.nest_gone_so_waits", c.getName().getString());
            }
            return;
        }
        at.refresh(c);
        c.setReefHome(at.place() == dev.primordia.core.dwell.Dwelling.WATER);
        dev.primordia.neoforge.nest.NestJobs.sync(at, c);
        if (dev.primordia.neoforge.nest.NestJobs.lives(c)) dev.primordia.neoforge.nest.NestJobs.watch(c);
        if (c.getRestrictRadius() != at.radius()) c.restrictTo(nest, at.radius()); // the Nest went up a level, or just loaded
        LivingEntity t = c.getTarget();
        if (t != null && !near(nest, t, c.getRestrictRadius() + (t instanceof net.minecraft.world.entity.animal.Animal ? dev.primordia.core.nest.NestWork.HUNT_BEYOND : CHASE) + 4)) c.setTarget(null);
    }

    /** Whether a resident goes after {@code e}: monsters (not creepers) and raiders that come near its Nest. */
    public static boolean guards(CreatureEntity c, LivingEntity e) {
        BlockPos nest = c.keptAt();
        if (nest == null || c.order() != Order.NEST || c.isDowned() || !c.isTame() || dev.primordia.neoforge.tribe.Pens.penned(c)) return false;
        boolean intruder = (e instanceof Monster && !(e instanceof Creeper))
                || (e instanceof CreatureEntity other && !other.isTame()
                        && other.getTags().contains(dev.primordia.neoforge.nest.Raids.RAIDER_TAG));
        if (!intruder) return false;
        // Guards answer for the whole ground; the others only for themselves.
        if (!dev.primordia.neoforge.nest.NestJobs.defends(c) && e.distanceTo(c) > dev.primordia.core.nest.NestWork.SELF_DEFENCE) return false;
        return near(nest, e, c.getRestrictRadius() + CHASE);
    }

    private static boolean near(BlockPos nest, LivingEntity e, double range) {
        return e.distanceToSqr(Vec3.atCenterOf(nest)) <= range * range;
    }
}
