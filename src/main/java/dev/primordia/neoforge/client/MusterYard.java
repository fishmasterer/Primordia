package dev.primordia.neoforge.client;

import dev.primordia.core.civ.war.YardRanks;
import dev.primordia.core.civ.war.YardSearch;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.network.PartyPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where a line-up stands, such as the Party screen's troops (docs/squads.md): open, flat and dry ground before the town's Barracks, or before
 * its Hall, or round the player for a party on the road, with the view that shows all of them ({@link YardSearch}). Found once, when the screen opens.
 */
final class MusterYard {
    private MusterYard() {}

    /** How far out from the door the ground is tried, and how far to its side. */
    private static final double[] OUT = {5, 7, 10, 14, 19, 25, 32, 42, 54}, ASIDE = {0, -5, 5, -10, 10};
    /** How far from the player it is tried on the road. */
    private static final double[] ROUND = {0, 4, 8, 12, 17, 23, 30, 40, 52};
    /** How much worse a block farther off is: little, as a crowded city may have no clear ground inside its wall. */
    private static final double FAR = 0.004;
    /** How much worse each eighth of a turn away from the first way is, before a building and on the road. */
    private static final double[] FROM_HOME = {0, 0.02, 0.1, 0.16, 0.2, 0.16, 0.1, 0.02}, FROM_ROAD = {0, 0.01, 0.02, 0.03, 0.04, 0.03, 0.02, 0.01};

    /** The middle between the two sides on the floor, the way to the viewer, which of the views it is, and whether it is at what they stand before. */
    record Yard(double[] middle, double[] dir, int view, boolean home) {
        CampShots.Shot shot(double half, double aspect) { return CampView.fit(YardRanks.view(middle, dir, half, aspect, view)); }
    }

    /** @param before what they stand before, or null for round the player */
    static Yard find(@Nullable PartyPayload.Yard before, double half, double aspect) { return find(before, half, aspect, YardRanks.views(half, aspect)); }

    static Yard find(@Nullable PartyPayload.Yard before, double half, double aspect, YardSearch.Views views) {
        boolean home = before != null && CampView.here(before.door()) && CampView.here(before.middle());
        double[] at = PlaceScreen.bottom(home ? before.door() : CampView.ground()), first;
        List<YardSearch.Try> tries = new ArrayList<>();
        double[][] ways = new double[8][];
        if (home) {
            double[] in = PlaceScreen.bottom(before.middle());
            first = CampShots.dir(in[0], in[2], at[0], at[2], 0);
        } else first = CampShots.dir(0, 0, 0, 0, Minecraft.getInstance().player.getYRot());
        for (int i = 0; i < 8; i++) ways[i] = CampShots.turned(first, i);
        if (home) for (double out : OUT) for (double side : ASIDE) add(tries, CampShots.spot(at, first, out, side), FAR * (out + Math.abs(side)));
        else for (double out : ROUND) for (int i = 0; i < (out == 0 ? 1 : 8); i++) add(tries, CampShots.spot(at, ways[i], out, 0), FAR * out);
        // The same floor is asked for from many places.
        Map<BlockPos, Double> floors = new HashMap<>();
        Map<BlockPos, Boolean> stand = new HashMap<>();
        YardSearch.Ground ground = new YardSearch.Ground() {
            @Override
            public double floor(double[] spot) { return floors.computeIfAbsent(BlockPos.containing(spot[0], spot[1] + 0.2, spot[2]), p -> CampView.GROUND.floor(PlaceScreen.bottom(p))); }

            @Override
            public boolean stands(double[] spot) { return stand.computeIfAbsent(BlockPos.containing(spot[0], spot[1] + 0.2, spot[2]), p -> CampView.GROUND.stands(spot)); }

            @Override
            public boolean open(double[] a, double[] b) { return CampView.GROUND.open(a, b); }
        };
        YardSearch.Found f = YardSearch.find(tries, ways, home ? FROM_HOME : FROM_ROAD, half, aspect, home ? new double[]{at[0], at[1] + 2, at[2]} : null, views, ground);
        return f == null ? new Yard(at, first, 0, home) : new Yard(f.middle(), f.dir(), f.view(), home);
    }

    /** A place to try at the height it is laid out at, and where that is in the air, as beside a roof, the ground under it as well. */
    private static void add(List<YardSearch.Try> tries, double[] at, double cost) {
        tries.add(new YardSearch.Try(at, cost));
        Vec3 down = CampView.drop(at);
        if (down != null && at[1] - down.y > 2) tries.add(new YardSearch.Try(new double[]{at[0], down.y + 0.2, at[2]}, cost + 0.004 * (at[1] - down.y)));
    }
}
