package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.GreatHall;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.civ.rival.HallCourt;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * Where the two sides stand as the fight for a city's hall begins: the governor at the high seat with the defenders in lines before it and on the
 * gallery, and the besiegers just inside the door, facing them ({@link GreatHall}). A place without a great hall is fought for on the open
 * ground before its Hall, on the side the besiegers come from.
 *
 * @param hall where the great hall is, or null
 */
record HallSpots(RivalCity city, GreatHall.Place hall, BlockPos seat, Vec3 out, Vec3 across) {
    /** How far before the seat the first of the besiegers stand in the open, how far apart two stand, and how many are in a row. */
    private static final int FACING = 11, APART = 2, ROW = 4;
    /** How many stand side by side in the hall, where the floor is 15 wide. */
    private static final int HALL_ROW = 7;

    static HallSpots of(ServerLevel level, RivalCity c, Sieges.Geo g) {
        Optional<GreatHall.Place> hall = HallCourt.place(level.getServer(), c);
        if (hall.isPresent()) {
            BlockPos seat = HallCourt.at(c, hall.get(), GreatHall.SEAT);
            BlockPos door = HallCourt.at(c, hall.get(), GreatHall.DOOR);
            Vec3 out = new Vec3(Integer.signum(door.getX() - seat.getX()), 0, Integer.signum(door.getZ() - seat.getZ()));
            // The fight may begin with nobody near the hall yet, and it needs its floor.
            for (int x = Math.min(seat.getX(), door.getX()) - GreatHall.HALF >> 4; x <= Math.max(seat.getX(), door.getX()) + GreatHall.HALF >> 4; x++)
                for (int z = Math.min(seat.getZ(), door.getZ()) - GreatHall.HALF >> 4; z <= Math.max(seat.getZ(), door.getZ()) + GreatHall.HALF >> 4; z++) level.getChunk(x, z);
            return new HallSpots(c, hall.get(), seat, out, new Vec3(out.z, 0, out.x));
        }
        BlockPos seat = g.stand();
        // Toward the square from a keep, and else toward the only gate there may be.
        double dx = g.keep() ? g.x() - seat.getX() : g.gates().getFirst().dx, dz = g.keep() ? g.z() - seat.getZ() : g.gates().getFirst().dz;
        Vec3 out = Math.abs(dx) > Math.abs(dz) ? new Vec3(Math.signum(dx), 0, 0) : new Vec3(0, 0, dz == 0 ? 1 : Math.signum(dz));
        return new HallSpots(c, null, seat, out, new Vec3(out.z, 0, out.x));
    }

    /** The {@code i}th defender's place among those on foot or those who shoot, from 0: the latter behind the others, and first of all on the gallery. */
    Vec3 defender(ServerLevel level, int i, boolean shoots) {
        if (hall == null) return at(level, (shoots ? 1 : 4) + i / (2 * ROW) * APART, i);
        int gallery = GreatHall.SHOOTERS.size();
        if (shoots && i < gallery) return in(GreatHall.SHOOTERS.get(i));
        return shoots ? row(GreatHall.HOLDING.z() - APART, i - gallery) : row(GreatHall.HOLDING.z() + i / HALL_ROW * APART, i);
    }

    /** The {@code i}th besieger's place, from 0. */
    Vec3 attacker(ServerLevel level, int i) {
        return hall == null ? at(level, FACING + i / ROW * APART, i % ROW) : row(GreatHall.COMING.z() - i / HALL_ROW * APART, i);
    }

    /** The middle of the fight. */
    Vec3 middle() {
        return hall == null ? Vec3.atBottomCenterOf(seat) : in(GreatHall.STAND);
    }

    /** Which way the besiegers look. */
    float yaw() {
        return (float) Math.toDegrees(Math.atan2(out.x, -out.z));
    }

    /** In a row across the hall, from its middle to one side and the other in turn. */
    private Vec3 row(int z, int i) {
        return in(new GreatHall.Spot(side(i % HALL_ROW), GreatHall.COMING.y(), z));
    }

    private Vec3 in(GreatHall.Spot spot) {
        return Vec3.atBottomCenterOf(HallCourt.at(city, hall, spot));
    }

    private static int side(int i) {
        return (i + 1) / 2 * (i % 2 == 0 ? 1 : -1) * APART;
    }

    /** So far before the seat, to one side and the other in turn, on the floor there. */
    private Vec3 at(ServerLevel level, int before, int i) {
        int side = side(i % (2 * ROW));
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
