package dev.primordia.core.civ.war;

import dev.primordia.core.tribe.CampShots;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How troops stand in the town's yard for the Party screen (docs/squads.md): the garrison on the left and the party on the right, each kind
 * a block of its own. They stand in two lines: the best kind in front beside two with a name, and two more behind beside the other two. A block has a few bodies however many
 * there are of its kind. No game classes.
 */
public final class YardRanks {
    private YardRanks() {}

    /** The kinds a side shows at once, those with a name it shows, and the most bodies of one kind. */
    public static final int KINDS = 3, NAMED = 4, BODIES = 8;
    /** Bodies larger than this are drawn this large, in blocks, so that a few giants don't fill the yard. */
    public static final double LARGEST = 2;
    /** Half the way left open between the two sides, the room between blocks, and how far before and behind the middle the two rows are. */
    static final double WAY = 1.5, ROOM = 1, FRONT = 2.4, BACK = -2.2;

    /** One kind of troop: who, how many there are, and how large one is, in blocks. */
    public record Kind(String id, int count, double size) {}

    /** Where everybody on a side stands, by who they are: {how far to the viewer, how far from the middle of the yard}; and where the side ends. */
    public record Side(Map<String, List<double[]>> at, double end) {}

    /** How many bodies stand for so many troops. */
    public static int bodies(int count, double size) { return Math.min(count, size > 1.5 ? 6 : BODIES); }

    static double apart(double size) { return 0.5 + 0.6 * Math.clamp(size, 0.8, LARGEST); }

    static double behind(double size) { return 0.8 + 0.85 * Math.clamp(size, 0.8, LARGEST); }

    private static int across(int bodies) { return bodies < 4 ? bodies : (bodies + 1) / 2; }

    /** @param named those with a name, in order, and {@code kinds} the troops, the best first; more than there are places for are left out */
    public static Side side(List<Kind> named, List<Kind> kinds) {
        Map<String, List<double[]>> at = new LinkedHashMap<>();
        double[] line = {WAY, WAY}; // how far the front one and the back one reach
        List<Kind> who = named.subList(0, Math.min(named.size(), NAMED));
        for (int i = 0; i < who.size(); i++) {
            double w = apart(who.get(i).size()) + 0.2;
            at.put(who.get(i).id(), List.of(new double[]{i < 2 ? FRONT : BACK, line[i / 2] + w / 2}));
            line[i / 2] += w;
        }
        for (int i = 0; i < 2; i++) if (line[i] > WAY) line[i] += ROOM * 0.6;
        double front = line[0], back = line[1];
        for (int i = 0; i < Math.min(kinds.size(), KINDS); i++) {
            Kind k = kinds.get(i);
            double from = i == 0 ? front : back, gap = apart(k.size());
            int n = bodies(k.count(), k.size()), wide = across(n);
            List<double[]> spots = new ArrayList<>();
            // The second row stands in the gaps of the first, so that all of them are seen.
            for (int b = 0; b < n; b++) spots.add(new double[]{(i == 0 ? FRONT : BACK) - b / wide * behind(k.size()), from + (b % wide + 0.5) * gap + (b >= wide ? gap * 0.5 : 0)});
            at.put(k.id(), spots);
            double end = from + (wide + (n > wide ? 0.5 : 0)) * gap;
            if (i == 0) front = end;
            else back = end + ROOM;
        }
        return new Side(at, Math.max(front, back > WAY ? back - ROOM : WAY));
    }

    /** A place in the yard. {@code right} is whether it is on the player's own side, and {@code by} moves all of it to the right. */
    public static double[] spot(double[] middle, double[] dir, double[] at, boolean right, double by) {
        return CampShots.spot(middle, dir, at[0], (right ? at[1] : -at[1]) + by);
    }

    /** Whom somebody looks at who stands at {@code from}: past the viewer, a little to the other side, so that both sides face each other and are seen. */
    public static double[] facing(double[] from, double[] dir, boolean right) { return CampShots.spot(from, dir, 9, right ? -4.5 : 4.5); }

    /** The other views of the yard: {how wide they see, how steeply they look down, both in degrees, how near they are against what fits, how much worse that is}. From steeply above only backs are seen. */
    private static final double[][] OTHERS = {{46, 42, 1, 0.06}, {46, 54, 1, 0.2}, {46, 20, 1, 0.05}, {60, 31, 1, 0.04}, {60, 45, 1, 0.1}, {60, 58, 1, 0.3}, {60, 18, 1, 0.08},
            {75, 32, 1, 0.1}, {75, 48, 1, 0.2}, {75, 16, 1, 0.14}, {80, 25, 0.75, 0.3}, {80, 8, 0.6, 0.4}};

    /** All views of the yard, the plain one first and the nearest last. */
    public static YardSearch.Views views(double half, double aspect) {
        return new YardSearch.Views() {
            @Override
            public int count() { return 1 + OTHERS.length; }

            @Override
            public CampShots.Shot at(double[] middle, double[] dir, int view) { return view(middle, dir, half, aspect, view); }

            @Override
            public double cost(int view) { return view == 0 ? 0 : OTHERS[view - 1][3]; }
        };
    }

    /** One of the {@link #views}. */
    public static CampShots.Shot view(double[] middle, double[] dir, double half, double aspect, int view) {
        if (view == 0) return shot(middle, dir, half, aspect);
        double[] o = OTHERS[view - 1];
        double tall = Math.tan(Math.toRadians(o[0] / 2)), down = Math.toRadians(o[1]);
        // The heads of the front row are nearest to the viewer, and have to fit the width as well.
        double far = o[2] * Math.clamp((half + 0.8) / (tall * aspect) + FRONT * Math.cos(down) + 1.6 * Math.sin(down), 3.6 / tall, 39);
        double[] eye = CampShots.spot(middle, dir, 0.6 + far * Math.cos(down), 0), at = CampShots.spot(middle, dir, 0.6, 0);
        return new CampShots.Shot(new double[]{eye[0], eye[1] + 0.4 + far * Math.sin(down), eye[2]}, new double[]{at[0], at[1] + 0.4, at[2]}, o[0]);
    }

    /** The view of the yard from before it, far enough off for {@code half} its width to fit a window {@code aspect} times as wide as it is high. */
    public static CampShots.Shot shot(double[] middle, double[] dir, double half, double aspect) {
        double fov = 46, far = Math.clamp((half + 0.8) / (Math.tan(Math.toRadians(fov / 2)) * aspect), 6.5, 37);
        double[] eye = CampShots.spot(middle, dir, FRONT + far * 0.86, 0), at = CampShots.spot(middle, dir, 0.9, 0);
        return new CampShots.Shot(new double[]{eye[0], eye[1] + far * 0.51, eye[2]}, new double[]{at[0], at[1] + 0.2, at[2]}, fov);
    }
}
