package dev.primordia.core;

import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.TownGround;

/** The ground of a levelled town (run by {@link CivTests}). */
final class TownGroundTests {
    private TownGroundTests() {}

    private static final int RINGS = CitySize.CITY.rings;

    private static boolean street(int x, int z) {
        CityPlan.Part p = CityPlan.partAt(x, z, RINGS);
        return p == CityPlan.Part.AVENUE || p == CityPlan.Part.STREET;
    }

    static void run() {
        int[] lands = {-4, -1, 0, 2, 4};
        String steep = "", uneven = "", cut = "", edge = "";
        for (int n : lands) for (int e : lands) for (int s : lands) for (int w : lands) {
            TownGround g = new TownGround(n, e, s, w);
            int[][] h = new int[2 * CityGrid.HALF + 1][2 * CityGrid.HALF + 1];
            for (int x = -CityGrid.HALF; x <= CityGrid.HALF; x++) for (int z = -CityGrid.HALF; z <= CityGrid.HALF; z++) h[x + CityGrid.HALF][z + CityGrid.HALF] = g.at(x, z);
            for (int x = -CityGrid.WALL_STREET - 2; x <= CityGrid.WALL_STREET + 2; x++) for (int z = -CityGrid.WALL_STREET - 2; z <= CityGrid.WALL_STREET + 2; z++) {
                int here = h[x + CityGrid.HALF][z + CityGrid.HALF];
                if (!street(x, z)) continue;
                for (int[] d : new int[][] {{1, 0}, {0, 1}})
                    if (street(x + d[0], z + d[1]) && Math.abs(here - h[x + d[0] + CityGrid.HALF][z + d[1] + CityGrid.HALF]) > 1) steep = g + " at " + x + " " + z;
            }
            for (CityGrid.Ward ward : CityGrid.WARDS) {
                int here = g.at(ward.x0(), ward.z0());
                boolean way = false;
                for (int x = -1; x <= CityGrid.WARD; x++) for (int z = -1; z <= CityGrid.WARD; z++) {
                    int at = g.at(ward.x0() + x, ward.z0() + z);
                    if (ward.contains(ward.x0() + x, ward.z0() + z)) {
                        if (at != here) uneven = g + " " + ward.id();
                    } else if (at == here) way = true;
                }
                if (!way) cut = g + " " + ward.id();
            }
            if (g.at(0, -36) != n || g.at(36, 0) != e || g.at(0, 36) != s || g.at(-36, 0) != w) edge = g.toString();
        }
        CivTests.check("a levelled town's streets rise a block at a time: " + steep, steep.isEmpty());
        CivTests.check("its wards are flat: " + uneven, uneven.isEmpty());
        CivTests.check("each ward meets a street level: " + cut, cut.isEmpty());
        CivTests.check("its gates are at the height of the land there: " + edge, edge.isEmpty());

        TownGround hill = new TownGround(40, 0, -9, 3);
        boolean flat = true;
        for (int out = 0; out <= TownGround.LEVEL; out++) for (int[] c : TownGround.round(out)) flat &= hill.at(c[0], c[1]) == 0;
        CivTests.check("the square, the Hall and the lots round it are level", flat);
        CivTests.check("a mountain at a gate is climbed only so far", hill.north() == TownGround.MAX && hill.south() == -TownGround.MAX);
        CivTests.check("a gate goes by the land's middle, not by one hole", TownGround.gate(new int[] {2, -9, 2, 3, 2}) == 2 && TownGround.gate(new int[0]) == 0);

        int cells = 0;
        for (int out = 0; out <= CityGrid.HALF; out++) cells += TownGround.round(out).size();
        CivTests.check("the rounds hold every column once: " + cells, cells == 81 * 81);
        CivTests.check("outside, the land is met a block at a time", hill.eased(41, 0, 9, 40) == 1 && hill.eased(44, 0, 9, 40) == 4 && hill.eased(44, 0, 2, 40) == 2 && hill.eased(40, 0, 9, 40) == 0);
        CivTests.check("the Totem's ground stays, and nobody is left in a hole with it", TownGround.byTotem(0, -3, 2) == -3 && TownGround.byTotem(0, -3, 4) == -1 && TownGround.byTotem(0, -3, 9) == 0);
        boolean corners = true;
        for (CityPlan.Quarter q : TownGround.CAMP) corners &= TownGround.corner(q).size() == 4 && TownGround.corner(q).stream().allMatch(p -> p.ring() >= 2 && p.ring() < RINGS);
        CivTests.check("a camp's ward is a corner ward of a town", corners);
        CivTests.check("a village is shaped to its wall, a town to its own", TownGround.reach(CitySize.VILLAGE) < TownGround.reach(CitySize.TOWN) && TownGround.reach(CitySize.TOWN) == CityGrid.HALF);
    }
}
