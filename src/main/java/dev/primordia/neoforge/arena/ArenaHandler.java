package dev.primordia.neoforge.arena;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Runs the things in one arena ({@code ArenaPlan.things}): one is made for every challenge. All of it is called on the
 * server thread. Blocks change through {@link Arena#change}, whatever is added comes in through {@link Arena#place}, and
 * the apex is hurt through {@link Arena#hurtApex}. If it throws, the challenge ends and everyone goes home.
 */
public interface ArenaHandler {
    /** The ground stands and everyone is there; the fight begins in {@code ArenaRules.READY} ticks. */
    default void start(Arena arena) {}

    /** Every tick of the fight, from the moment anyone can be hurt. */
    default void tick(Arena arena) {}

    /** The challenge is over. Everyone who is left is still there, and may look round a while. Called once, after {@link #start}. */
    default void end(Arena arena) {}

    /** Somebody uses a block. True if it was a thing of this arena, and they swing their arm. */
    default boolean used(Arena arena, ServerPlayer by, BlockPos at) {
        return false;
    }

    /** A block is struck, by hand or by something shot. {@code by} is who did it, not the arrow; null for nobody known. */
    default void struck(Arena arena, @Nullable Entity by, BlockPos at) {}

    /** The apex slams or stamps the ground, and it is felt as far as {@code reach} blocks. */
    default void slammed(Arena arena, Vec3 at, double reach) {}

    /** The apex roars, and is heard as far as {@code reach} blocks. */
    default void roared(Arena arena, Vec3 at, double reach) {}

    /** The apex goes under the ground, or comes up. */
    default void dug(Arena arena, boolean under) {}

    /** Whether nothing that digs comes through the ground here, a place in the world. */
    default boolean floored(Arena arena, Vec3 at) {
        return false;
    }

    /** Fire or an ember of anybody's comes down somewhere. */
    default void burned(Arena arena, Vec3 at) {}
}
