package dev.primordia.core.civ.war;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where everybody stands on the Recruits screen (docs/squads.md): those who offer troops at the back with their recruits beside them, a
 * fourth in front on the left, and in front on the right the player with whoever comes along. Seen as the Party screen's yard is
 * ({@link YardRanks#shot}). No game classes.
 */
public final class SquareRanks {
    private SquareRanks() {}

    /** The most groups at the back, and how many of those who come along stand beside each other. */
    private static final int BEHIND = 3, ABREAST = 6;
    /** The room between groups, how far behind their recruits those stand who offer them, and the way left open in the middle of the front. */
    private static final double ROOM = 1.2, STEP = 0.4, WAY = 0.5;

    /** Somebody, by who they are, and how large they are in blocks. */
    public record One(String id, double size) {}

    /** Who offers troops, and the recruits who stand beside them. Those chosen are still in it, so that nobody else moves up. */
    public record Group(One who, List<One> recruits) {
        double wide() { return YardRanks.apart(who.size()) + recruits.stream().mapToDouble(r -> YardRanks.apart(r.size())).sum(); }
    }

    /** Where each stands: {how far to the viewer, how far to the right of the middle}; and half the width of it all. */
    public record Square(Map<String, double[]> at, double half) {}

    /** @param you the player, and {@code along} those who come with them; where they stand counts, not where their group has a place for them */
    public static Square stand(List<Group> groups, One you, List<One> along) {
        Map<String, double[]> at = new LinkedHashMap<>();
        boolean front = groups.size() > BEHIND;
        List<Group> back = front ? groups.subList(1, groups.size()) : groups;
        double all = back.stream().mapToDouble(Group::wide).sum() + ROOM * (back.size() - 1), x = -all / 2, half = all / 2;
        for (Group g : back) x = group(at, g, YardRanks.BACK, x) + ROOM;
        if (front) {
            double wide = groups.getFirst().wide();
            group(at, groups.getFirst(), YardRanks.FRONT, -WAY - wide);
            half = Math.max(half, WAY + wide);
        }
        x = WAY + YardRanks.apart(you.size()) / 2;
        at.put(you.id(), new double[]{YardRanks.FRONT, x});
        x += YardRanks.apart(you.size()) / 2 + 0.2;
        double deep = YardRanks.FRONT, end = x;
        List<One> rest = new ArrayList<>(along);
        for (int row = 0; !rest.isEmpty(); row++) {
            List<One> now = rest.subList(0, Math.min(ABREAST, rest.size()));
            // The second row stands in the gaps of the first.
            double at0 = x + (row % 2 == 0 ? 0 : 0.4 * YardRanks.apart(now.getFirst().size())), far = 0;
            for (One o : now) {
                double gap = YardRanks.apart(o.size());
                at.put(o.id(), new double[]{deep, at0 + gap / 2});
                at0 += gap;
                far = Math.max(far, YardRanks.behind(o.size()));
            }
            end = Math.max(end, at0);
            deep -= far;
            rest = rest.subList(now.size(), rest.size());
        }
        return new Square(at, Math.max(half, end));
    }

    private static double group(Map<String, double[]> at, Group g, double deep, double x) {
        double gap = YardRanks.apart(g.who().size());
        at.put(g.who().id(), new double[]{deep - STEP, x + gap / 2});
        x += gap;
        for (One r : g.recruits()) {
            gap = YardRanks.apart(r.size());
            at.put(r.id(), new double[]{deep, x + gap / 2});
            x += gap;
        }
        return x;
    }
}
