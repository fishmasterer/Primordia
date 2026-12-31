package dev.primordia.core.field;

import dev.primordia.core.battle.Plan;
import dev.primordia.core.battle.Shape;
import dev.primordia.core.civ.war.Troop;

import java.util.ArrayList;
import java.util.List;

/**
 * What a leader can tell their groups with the command key held (docs/battlefields.md), and where several groups sent to one
 * spot stand. The game and the marks a player sees before they let go both ask here, so they agree. Pure.
 */
public final class FieldCommand {
    private FieldCommand() {}

    /** {@code ATTACK} names one of the enemy by their body, {@code ATTACK_GROUP} a group on the map, {@code PLAN} the plan for all the captains, and {@code HORN} has the horn sound while the armies form up. */
    public enum Say { GO, ATTACK, FACE, SHAPE, FOLLOW, CHARGE, HOLD, FALL_BACK, RETREAT, SHOTS, OWN_CALL, ATTACK_GROUP, ADVANCE, ROUND_LEFT, ROUND_RIGHT, RESERVE, PLAN, HORN, MACHINES_GO, MACHINES_UNLOAD, MACHINES_BACK }

    /** The plans a player picks from, the three simple ones first. Leaving the field is an order, not a plan. */
    public static final List<Plan> PLANS = List.of(Plan.WALL_AND_SHOOT, Plan.PUSH_TOGETHER, Plan.ALL_FORWARD, Plan.TAKE_THE_HILL,
            Plan.HOLD_THE_CROSSING, Plan.RIDERS_FIRST, Plan.WEAR_THEM_DOWN, Plan.RING);

    /** Groups there are to pick: the seven sorts of troop. The eighth is a siege's machines ({@link #MACHINES}). */
    public static final int GROUPS = 7, ALL = (1 << GROUPS) - 1, MACHINES = 1 << GROUPS;
    /** Blocks an order reaches from the one who gives it, and a drawn line's narrowest and widest. */
    public static final double REACH = 64, NARROW = 3, WIDEST = 64;
    /** Blocks between two groups side by side, and from the line to those who shoot over it. */
    private static final double BETWEEN = 3, BEHIND = 7;

    /** A group to be placed: how many, how wide a body, its shape, and whether it stands behind the rest. */
    public record Part(int count, double body, Shape shape, boolean behind) {}

    /** Whether a sort of troop fights from behind the others. */
    public static boolean behind(Troop.Group sort) {
        return sort == Troop.Group.SHOTS || sort == Troop.Group.SKIRMISHERS;
    }

    /** Where a group's middle goes, and how wide it may be: 0 for as it likes. */
    public record Spot(double x, double z, double width) {}

    /**
     * Stands groups side by side with their middle at a spot, those who shoot in a second row if others stand before them.
     *
     * @param faceX which way they face, a length of 1
     * @param width how wide the whole line is to be, 0 for as wide as it likes
     */
    public static List<Spot> lay(List<Part> parts, double x, double z, double faceX, double faceZ, double width) {
        boolean two = parts.stream().anyMatch(Part::behind) && !parts.stream().allMatch(Part::behind);
        double[] across = new double[2], at = new double[2], share = {1, 1};
        int[] n = new int[2];
        for (Part p : parts) {
            int r = two && p.behind ? 1 : 0;
            across[r] += Math.max(1, p.shape.width(p.count, p.body));
            n[r]++;
        }
        for (int r = 0; r < 2; r++) {
            double gaps = BETWEEN * Math.max(0, n[r] - 1);
            if (width > 0 && across[r] > 0) share[r] = Math.max(1, width - gaps) / across[r];
            at[r] = (across[r] * share[r] + gaps) / 2;
        }
        List<Spot> out = new ArrayList<>();
        for (Part p : parts) {
            int r = two && p.behind ? 1 : 0;
            double w = Math.max(1, p.shape.width(p.count, p.body)) * share[r], left = at[r] - w / 2, back = r * BEHIND;
            at[r] -= w + BETWEEN;
            out.add(new Spot(x + faceZ * left - faceX * back, z - faceX * left - faceZ * back, width > 0 ? w : 0));
        }
        return out;
    }

    /** Where one member of a group stands: its place in the shape, from {@link Shape#places}. */
    public static double[] stand(Spot s, double[] place, double faceX, double faceZ) {
        return new double[]{s.x + faceZ * place[0] + faceX * place[1], s.z - faceX * place[0] + faceZ * place[1]};
    }

    /** The next shape as the wheel turns. */
    public static Shape turn(Shape from, int by) {
        Shape[] all = Shape.values();
        return all[Math.floorMod(from.ordinal() + by, all.length)];
    }
}
