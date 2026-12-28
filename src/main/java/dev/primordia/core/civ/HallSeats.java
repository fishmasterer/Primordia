package dev.primordia.core.civ;

import dev.primordia.core.civ.rival.RivalCityLayout;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where lords stand in a city's Hall (docs/city-folk.md): at the back of the room, apart from each other, the governor's place by the
 * door and the keeper's night desk. Found on the floor as it is, so any Hall will do, furnished or not.
 */
public final class HallSeats {
    private HallSeats() {}

    /** The most lords in one Hall, and how far apart they stand. */
    public static final int MOST = 3;
    static final double APART = 2.5;

    /** Whether somebody can stand at a spot of the Hall's ground floor, under its roof. Offsets from the city's middle. */
    @FunctionalInterface
    public interface Floor {
        boolean open(int dx, int dz);
    }

    /** Up to {@link #MOST} spots that can be walked to from the governor's place inside the door, the best first. */
    public static List<int[]> find(Floor floor) {
        int[] door = RivalCityLayout.CHIEF_HALL;
        Map<List<Integer>, int[]> reached = new HashMap<>();
        ArrayDeque<int[]> next = new ArrayDeque<>(List.of(door));
        reached.put(List.of(door[0], door[1]), door);
        while (!next.isEmpty()) {
            int[] at = next.poll();
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = at[0] + d[0], z = at[1] + d[1];
                if (x < CityGrid.HALL_X0 || x > CityGrid.HALL_X1 || z < CityGrid.HALL_Z0 || z > CityGrid.HALL_Z1 || reached.containsKey(List.of(x, z)) || !floor.open(x, z)) continue;
                int[] to = {x, z};
                reached.put(List.of(x, z), to);
                next.add(to);
            }
        }
        List<int[]> out = new ArrayList<>(), taken = new ArrayList<>(List.of(door, RivalCityLayout.NIGHT_DESK));
        // Room at the shoulders first, then the back of the room, then its middle.
        reached.values().stream().sorted(Comparator.comparingInt((int[] s) -> -room(floor, s)).thenComparingInt(s -> s[1]).thenComparingInt(s -> Math.abs(s[0])).thenComparingInt(s -> s[0])).forEach(s -> {
            if (out.size() >= MOST || taken.stream().anyMatch(t -> Math.hypot(t[0] - s[0], t[1] - s[1]) < APART)) return;
            out.add(s);
            taken.add(s);
        });
        return out;
    }

    /** How many of the four sides are open. */
    private static int room(Floor floor, int[] s) {
        return (floor.open(s[0] + 1, s[1]) ? 1 : 0) + (floor.open(s[0] - 1, s[1]) ? 1 : 0) + (floor.open(s[0], s[1] + 1) ? 1 : 0) + (floor.open(s[0], s[1] - 1) ? 1 : 0);
    }
}
