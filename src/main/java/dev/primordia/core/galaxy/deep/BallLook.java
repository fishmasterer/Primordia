package dev.primordia.core.galaxy.deep;

import dev.primordia.core.voyage.WaterRules;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What a planet looks like from space: the colours of its own ground and sea, how much of it is under water, its cloud,
 * its ice and its air. A made planet's comes from its recipe on the server; home and the story planets have theirs here.
 *
 * @param grounds  its ground's colours, the most common first
 * @param sea      its sea's colour; not used where {@code seaShare} is 0
 * @param seaShare the share of it that is sea, 0 to 1
 * @param molten   whether the sea is lava, which shines on the night side too
 * @param cloud    the share of its sky with cloud, 0 to 1
 * @param clouds   its clouds' colour
 * @param ice      how far its ice reaches from each pole, 0 for none to 1 for all of it
 * @param craters  whether its ground is pocked, as it is where there is no air
 * @param air      its air's colour, or -1 for none
 * @param map      its real ground, or null where only its colours are known and its land is made up
 * @param cities   the cities on it
 */
public record BallLook(List<Integer> grounds, int sea, double seaShare, boolean molten, double cloud, int clouds, double ice, boolean craters, int air,
                       BallMap map, List<CityLight> cities) {
    /** The most ground colours a planet has from space. */
    public static final int MOST = 4;
    private static final int WHITE = 0xF4F8FC;

    public BallLook {
        if (grounds.isEmpty()) throw new IllegalArgumentException("a planet with no ground");
        grounds = List.copyOf(grounds.subList(0, Math.min(MOST, grounds.size())));
        cities = List.copyOf(cities);
    }

    public BallLook(List<Integer> grounds, int sea, double seaShare, boolean molten, double cloud, int clouds, double ice, boolean craters, int air) {
        this(grounds, sea, seaShare, molten, cloud, clouds, ice, craters, air, null, List.of());
    }

    /** The same planet with its real ground on it. */
    public BallLook on(BallMap map) {
        return new BallLook(grounds, sea, map == null ? seaShare : map.seaShare(), molten, cloud, clouds, ice, craters, air, map, cities);
    }

    public BallLook lit(List<CityLight> cities) {
        return new BallLook(grounds, sea, seaShare, molten, cloud, clouds, ice, craters, air, map, cities);
    }

    public static final BallLook HOME = new BallLook(List.of(0x6FA548, 0x47803A, 0xD9CB8C, 0x8A9470), 0x2F63BE, 0.6, false, 0.27, WHITE, 0.16, false, 0x9CC8FF);

    private static final Map<String, BallLook> STORY = Map.of(
            "primordia:hush", new BallLook(List.of(0xA9ADB6, 0x8A8E98, 0xC6CAD2), 0, 0, false, 0, WHITE, 0, true, -1),
            "primordia:selke", new BallLook(List.of(0x9C9468, 0x6E8C74), 0x1F5C92, 0.93, false, 0.5, 0xD3DEE8, 0, false, 0x7FB4DC),
            "primordia:scald", new BallLook(List.of(0x4A3834, 0x63473E, 0x7A3A2A), 0xFF7A22, 0.27, true, 0.16, 0x7A625A, 0, false, 0xF0703C),
            "primordia:brumal", new BallLook(List.of(0xDCEAF4, 0xB4D0E4, 0x93A9BC), 0x7DB9E2, 0.3, false, 0.24, WHITE, 0.45, false, 0xC4E6FF),
            "primordia:fallow", new BallLook(List.of(0x938D84, 0x77716A, 0xA8A298), 0, 0, false, 0, WHITE, 0, true, -1),
            "primordia:loft", new BallLook(List.of(0x8CC068, 0x6FA45C, 0xC7B98C), 0xA9C4E8, 0.7, false, 0.36, WHITE, 0, false, 0xC2DCFF),
            "primordia:verdance", new BallLook(List.of(0x2F6B36, 0x437F3C, 0x5E4A78), 0x235268, 0.24, false, 0.3, 0xB9CDB4, 0, false, 0x86C070),
            "primordia:kiln", new BallLook(List.of(0x4C4656, 0x35303E, 0x6A5A5A), 0xFFB347, 0.14, true, 0, WHITE, 0, true, -1),
            "primordia:the_end", new BallLook(List.of(0xDDE0A5, 0xC2C58A), 0x1C1030, 0.5, false, 0, WHITE, 0, false, -1));

    public static Optional<BallLook> story(String id) {
        return Optional.ofNullable(STORY.get(id));
    }

    /** A planet nothing is known of but its colours. */
    public static BallLook plain(int land, int sea, int air) {
        return new BallLook(List.of(land, Grain.scale(land, 0.82), Grain.mix(land, 0xFFFFFF, 0.25)), sea, 0.4, false, 0.25, WHITE, 0, false, air);
    }

    /** The same planet once its water has moved from where it began, both 0 to 100: more sea and cloud, or less and dustier. */
    public BallLook watered(int now, int then) {
        double by = (now - then) / 100.0;
        if (by == 0 || molten) return this;
        List<Integer> land = grounds.stream().map(g -> WaterRules.fromAfar(g, sea, now, then)[0]).toList();
        int water = seaShare > 0 ? WaterRules.fromAfar(sea, sea, now, then)[1] : 0x2F6FC4;
        double share = Math.max(0, Math.min(0.95, seaShare + by * 0.5));
        return new BallLook(land, water, share, false, air < 0 ? 0 : Grain.clamp(cloud + by * 0.4), clouds, ice, craters, air,
                map == null ? null : map.flooded(share).painted(g -> WaterRules.fromAfar(g, sea, now, then)[0]), cities);
    }

    // ---- as the server sends it -------------------------------------------------------------------------------

    /** All but its map and its cities, which are sent beside it. */
    public int[] pack() {
        int[] out = new int[6 + grounds.size()];
        out[0] = sea;
        out[1] = (int) Math.round(seaShare * 255) | (int) Math.round(cloud * 255) << 8 | (int) Math.round(ice * 255) << 16;
        out[2] = (molten ? 1 : 0) | (craters ? 2 : 0);
        out[3] = clouds;
        out[4] = air;
        out[5] = grounds.size();
        for (int i = 0; i < grounds.size(); i++) out[6 + i] = grounds.get(i);
        return out;
    }

    /** What {@link #pack} made, or empty for anything else. */
    public static Optional<BallLook> unpack(int[] a) {
        if (a.length < 7 || a[5] < 1 || a[5] > MOST || a.length != 6 + a[5]) return Optional.empty();
        List<Integer> grounds = java.util.Arrays.stream(a, 6, a.length).boxed().map(c -> c & 0xFFFFFF).toList();
        return Optional.of(new BallLook(grounds, a[0] & 0xFFFFFF, (a[1] & 255) / 255.0, (a[2] & 1) != 0, (a[1] >> 8 & 255) / 255.0, a[3] & 0xFFFFFF,
                (a[1] >> 16 & 255) / 255.0, (a[2] & 2) != 0, a[4] < 0 ? -1 : a[4] & 0xFFFFFF));
    }
}
