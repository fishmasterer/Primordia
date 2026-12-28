package dev.primordia.neoforge.client;

import dev.primordia.core.tribe.CampShots;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * A view down on a town from above its square, for the pages whose numbers hang over its buildings: where it stands, the way to it from the
 * middle, and how far out somebody stands who is before the town.
 */
record TownLook(CampShots.Shot shot, double[] dir, double out) {
    /** The view that shows the most of what is at {@code spots}, and of the square round {@code middle}. */
    static TownLook find(double[] middle, List<BlockPos> spots) {
        double reach = 12;
        List<Vec3> see = new ArrayList<>();
        for (BlockPos at : spots) {
            reach = Math.max(reach, Math.hypot(at.getX() - middle[0], at.getZ() - middle[2]) + 5);
            see.add(over(at));
        }
        for (int x = -6; x <= 6; x += 4) for (int z = -6; z <= 6; z += 4) see.add(CampView.floor(new double[]{middle[0] + x, middle[1], middle[2] + z}).add(0, 0.8, 0));
        double[] first = CampShots.dir(0, 0, 0, 0, Minecraft.getInstance().player.getYRot());
        TownLook best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (int eighths : new int[]{0, 1, -1, 2, -2, 3, -3, 4}) for (double lift : CampShots.STREET_LIFTS) {
            double[] dir = CampShots.turned(first, eighths);
            CampShots.Shot s = CampShots.lifted(CampShots.over(middle, dir, reach), lift);
            double good = CampView.shows(s, see) - CampShots.trouble(eighths, lift, 0), high = s.eye()[1] - middle[1];
            if (good <= most) continue;
            most = good;
            best = new TownLook(s, dir, Math.hypot(s.eye()[0] - middle[0], s.eye()[2] - middle[2]) - 0.62 * high);
        }
        return best;
    }

    /** Just over the roof of whatever stands there. */
    static Vec3 over(BlockPos at) {
        return new Vec3(at.getX() + 0.5, Math.max(at.getY() + 2, Minecraft.getInstance().level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ())) + 0.8, at.getZ() + 0.5);
    }
}
