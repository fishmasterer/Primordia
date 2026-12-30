package dev.primordia.neoforge.entity;

import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.network.ApexFxPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Server side: shows what an apex's moves look like ({@link ApexFx}) to everyone near it. */
public final class ApexShow {
    private ApexShow() {}

    /** Numbers those that are over by themselves, so that no two look the same. */
    private static int made;

    /** One that is over by itself. */
    static void once(CreatureEntity boss, ApexFx what, Dye dye, Vec3 at, double... v) {
        if (boss.level() instanceof ServerLevel level) ApexFxPayload.show(level, what, dye, ++made & 0xFFFF, at, v);
    }

    /** One of those of this boss that are there for as long as they are told of, at least every {@link ApexFxPayload#EVERY} ticks. */
    static void lasts(CreatureEntity boss, int which, ApexFx what, Dye dye, Vec3 at, double... v) {
        if (boss.level() instanceof ServerLevel level) ApexFxPayload.show(level, what, dye, boss.getId() * 16 + which, at, v);
    }

    /**
     * The way a blade went round its body, as far as {@code reach} blocks from it: from one angle to another, positive to its left.
     * @param tilt 0 is flat and 90 straight up over its head
     * @param high of its height
     */
    static void slash(CreatureEntity boss, ApexFx what, Dye dye, double reach, double from, double to, double tilt, double high, double wide) {
        once(boss, what, dye, boss.position(), boss.combat().lockedYaw(), boss.getBbWidth() / 2 + reach, from, to, tilt, boss.getBbHeight() * high, wide);
    }

    /** What the ground is made of here. */
    public static Dye ground(Level level, Vec3 at) {
        BlockPos p = BlockPos.containing(at.x, at.y + 0.1, at.z);
        for (int down = 0; down < 4; down++) {
            BlockState s = level.getBlockState(p.below(down));
            if (s.getFluidState().is(FluidTags.WATER)) return Dye.WATER;
            if (s.is(BlockTags.SNOW) || s.is(BlockTags.ICE)) return Dye.SNOW;
            if (s.getCollisionShape(level, p.below(down)).isEmpty()) continue;
            if (s.is(BlockTags.SAND) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE)) return s.is(Blocks.RED_SAND) || s.is(Blocks.RED_SANDSTONE) ? Dye.CLAY : Dye.SAND;
            if (s.is(BlockTags.TERRACOTTA)) return Dye.CLAY;
            if (s.is(Blocks.MUD) || s.is(Blocks.MUDDY_MANGROVE_ROOTS) || s.is(Blocks.PACKED_MUD)) return Dye.MUD;
            return s.is(BlockTags.MINEABLE_WITH_PICKAXE) ? Dye.DUST : Dye.EARTH;
        }
        return Dye.DUST;
    }

    static Dye ground(CreatureEntity boss) { return ground(boss.level(), boss.position()); }
}
