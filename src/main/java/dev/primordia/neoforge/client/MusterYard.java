package dev.primordia.neoforge.client;

import dev.primordia.core.civ.war.YardRanks;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.network.PartyPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where the Party screen's troops stand (docs/squads.md): the first open, flat and dry ground before the town's Barracks, or before its Hall,
 * or round the player for a party on the road. Found once, when the screen opens.
 */
final class MusterYard {
    /** How far out from the door the ground is tried, and how far to its side. */
    private static final double[] OUT = {5, 7, 10, 14, 19, 25, 32}, ASIDE = {0, -5, 5, -10, 10};
    /** How far from the player it is tried on the road. */
    private static final double[] ROUND = {0, 5, 9, 14, 20};
    private static final double[] LIFTS = {0, 2, 4.5};
    /** The most places looked at from the camera, and how uneven the floor may be. */
    private static final int LOOKED = 6;
    private static final double STEP = 0.55;
    /** How much worse a view is that a wall pushes all the way in, as those at the sides are out of it. */
    private static final double CLOSER = 0.8;

    /** The middle between the two sides on the floor, the way to the viewer, how much higher the view is than the plain one, and whether it is at what they stand before. */
    record Yard(double[] middle, double[] dir, double lift, boolean home) {
        CampShots.Shot shot(double half, double aspect) { return CampView.fit(plain(half, aspect)); }

        private CampShots.Shot plain(double half, double aspect) { return CampShots.lifted(YardRanks.shot(middle, dir, half, aspect), lift); }

        /** How much nearer the view is than it was meant to be, for a wall or a roof in its way, 0 to 1. */
        private double closer(double half, double aspect) { return 1 - off(shot(half, aspect)) / off(plain(half, aspect)); }

        private static double off(CampShots.Shot s) { return Math.hypot(Math.hypot(s.eye()[0] - s.at()[0], s.eye()[1] - s.at()[1]), s.eye()[2] - s.at()[2]); }
    }

    private record Tried(double[] middle, double[] dir, double good) {}

    private final Map<BlockPos, Vec3> floors = new HashMap<>();

    private MusterYard() {}

    /** @param before what they stand before, or null for round the player */
    static Yard find(@Nullable PartyPayload.Yard before, double half, double aspect) { return new MusterYard().search(before, half, aspect); }

    private Yard search(@Nullable PartyPayload.Yard before, double half, double aspect) {
        Minecraft mc = Minecraft.getInstance();
        List<Tried> all = new ArrayList<>();
        boolean home = before != null && CampView.here(before.door()) && CampView.here(before.middle());
        double[] at = PlaceScreen.bottom(home ? before.door() : CampView.ground());
        if (home) {
            double[] in = PlaceScreen.bottom(before.middle()), front = CampShots.dir(in[0], in[2], at[0], at[2], 0);
            for (double out : OUT) for (double side : ASIDE) tried(all, CampShots.spot(at, front, out, side), new double[][]{front, CampShots.turned(front, 1), CampShots.turned(front, -1)}, 0.008 * (out + Math.abs(side)));
        } else {
            double[] first = CampShots.dir(0, 0, 0, 0, mc.player.getYRot());
            double[][] ways = new double[8][];
            for (int i = 0; i < 8; i++) ways[i] = CampShots.turned(first, i);
            for (double out : ROUND) for (int i = 0; i < (out == 0 ? 1 : 8); i++) tried(all, CampShots.spot(at, ways[i], out, 0), ways, 0.008 * out);
        }
        all.sort(Comparator.comparingDouble(Tried::good).reversed());
        Yard best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (Tried t : all.subList(0, Math.min(home ? LOOKED : 2 * LOOKED, all.size()))) {
            List<Vec3> see = new ArrayList<>();
            for (double deep : new double[]{2.4, -0.2, -2.8}) for (double side = -half; side <= half + 0.01; side += half / 3) {
                Vec3 floor = floor(CampShots.spot(t.middle(), t.dir(), deep, side));
                see.add(floor.add(0, 0.5, 0));
                see.add(floor.add(0, 1.5, 0));
            }
            if (home) see.add(new Vec3(at[0], at[1] + 2, at[2])); // the building behind them, where it can be had
            for (double lift : LIFTS) {
                Yard y = new Yard(t.middle(), t.dir(), lift, home);
                double good = CampView.shows(y.shot(half, aspect), see) + t.good() - 0.02 * lift - CLOSER * y.closer(half, aspect);
                if (good > most) {
                    most = good;
                    best = y;
                }
            }
        }
        return best != null ? best : new Yard(at, CampShots.dir(0, 0, 0, 0, mc.player.getYRot()), LIFTS[1], home);
    }

    /** Rates the ground at a spot for each way it could be looked at. */
    private void tried(List<Tried> all, double[] at, double[][] ways, double far) {
        Vec3 middle = floor(at);
        if (Math.abs(middle.y - at[1]) > 3) return;
        double[] on = {at[0], middle.y, at[2]};
        for (double[] dir : ways) {
            int flat = 0, n = 0;
            for (double deep : new double[]{3, 0.5, -2, -3.5}) for (double side = -6; side <= 6; side += 2) {
                n++;
                Vec3 f = floor(CampShots.spot(on, dir, deep, side));
                if (Math.abs(f.y - middle.y) <= STEP && open(f)) flat++;
            }
            all.add(new Tried(on, dir, (double) flat / n - far));
        }
    }

    private Vec3 floor(double[] at) { return floors.computeIfAbsent(BlockPos.containing(at[0], at[1], at[2]), p -> CampView.floor(PlaceScreen.bottom(p))); }

    /** Whether somebody could stand there, out of the water. */
    private static boolean open(Vec3 at) {
        var level = Minecraft.getInstance().level;
        BlockPos p = BlockPos.containing(at.add(0, 0.6, 0));
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                && !level.getFluidState(p).is(FluidTags.WATER) && !level.getFluidState(p.below()).is(FluidTags.WATER);
    }
}
