package dev.primordia.neoforge.civ.war;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Where the two sides stand as the fight for a city's hall begins: the governor at the seat with the defenders before it, the besiegers facing them.
 * The open ground before the hall, on the side they come from.
 */
record HallSpots(BlockPos seat, Vec3 out, Vec3 across) {
    /** How far before the seat the first of the besiegers stand, how far apart two stand, and how many are in a row. */
    private static final int FACING = 11, APART = 2, ROW = 4;

    static HallSpots of(ServerLevel level, Sieges.Geo g) {
        BlockPos seat = g.stand();
        // Toward the square from a keep, and else toward the only gate there may be.
        double dx = g.keep() ? g.x() - seat.getX() : g.gates().getFirst().dx, dz = g.keep() ? g.z() - seat.getZ() : g.gates().getFirst().dz;
        Vec3 out = Math.abs(dx) > Math.abs(dz) ? new Vec3(Math.signum(dx), 0, 0) : new Vec3(0, 0, dz == 0 ? 1 : Math.signum(dz));
        return new HallSpots(seat, out, new Vec3(out.z, 0, out.x));
    }

    /** The {@code i}th defender's place, from 1: those on foot in front, those who shoot behind them. */
    Vec3 defender(ServerLevel level, int i, boolean shoots) {
        return at(level, shoots ? 1 : 4, i);
    }

    /** The {@code i}th besieger's place, from 0. */
    Vec3 attacker(ServerLevel level, int i) {
        return at(level, FACING + i / ROW * APART, i % ROW);
    }

    /** Which way the besiegers look. */
    float yaw() {
        return (float) Math.toDegrees(Math.atan2(out.x, -out.z));
    }

    /** So far before the seat, to one side and the other in turn, on the floor there. */
    private Vec3 at(ServerLevel level, int before, int i) {
        int row = i % (2 * ROW), side = (row + 1) / 2 * (row % 2 == 0 ? 1 : -1) * APART;
        for (int back = 0; back < 4; back++) {
            Vec3 to = Vec3.atBottomCenterOf(seat).add(out.scale(before - back)).add(across.scale(side * (4 - back) / 4.0));
            for (int dy : new int[]{0, -1, 1, -2, 2, -3, 3, -4, 4}) {
                BlockPos b = BlockPos.containing(to).above(dy);
                if (free(level, b) && free(level, b.above()) && !level.getBlockState(b.below()).getCollisionShape(level, b.below()).isEmpty()) return Vec3.atBottomCenterOf(b);
            }
        }
        return Vec3.atBottomCenterOf(CityGuards.ground(level, Vec3.atBottomCenterOf(seat).add(out.scale(before))));
    }

    private static boolean free(ServerLevel level, BlockPos b) {
        return level.getBlockState(b).getCollisionShape(level, b).isEmpty() && level.getFluidState(b).isEmpty();
    }
}
