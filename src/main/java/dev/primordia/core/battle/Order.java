package dev.primordia.core.battle;

/**
 * What a group is told to do. A player's keys and the AI both make these and nothing else, so the AI can do nothing a player can't.
 *
 * @param x      where, for the kinds that go somewhere, in blocks from the field's middle
 * @param faceX  which way to face there; 0, 0 for the enemy
 * @param width  how wide to stand; 0 for as wide as the shape likes
 * @param shape  the shape to take, or null to keep the one it has
 * @param target the enemy group it is about, or null for the nearest
 * @param leader whom to follow, for {@link Kind#FOLLOW}
 * @param shoot  whether those who shoot may
 */
public record Order(Kind kind, double x, double z, double faceX, double faceZ, double width, Shape shape, Group target, Fighter leader, boolean shoot) {
    public enum Kind {
        /** Go to a spot and stand there, facing one way. */ GO_TO,
        /** Stand where they are. Also how a shape, a facing or holding fire is ordered by itself. */ HOLD,
        /** Keep their shape behind someone. */ FOLLOW,
        /** Walk at the enemy in shape. Those who shoot stop at their reach. */ ADVANCE,
        /** Break shape and go for them. */ CHARGE,
        /** March wide of the fight, unseen where the land allows, and come in from the side or behind. */ GO_ROUND_LEFT, GO_ROUND_RIGHT,
        /** Wait behind until called: at a spot, or with none at the post its commander gives it. */ RESERVE,
        /** Back toward the home edge, facing the enemy. */ FALL_BACK,
        /** Run for the home edge. */ RETREAT,
        /** Use the move that comes with their tier. */ USE_MOVE,
        /** Back to their own captain's judgement. */ YOUR_CALL
    }

    public static Order goTo(double x, double z, double faceX, double faceZ, Shape shape) {
        return new Order(Kind.GO_TO, x, z, faceX, faceZ, 0, shape, null, null, true);
    }

    public static Order of(Kind kind, Shape shape, Group target) {
        return new Order(kind, 0, 0, 0, 0, 0, shape, target, null, true);
    }

    public static Order follow(Fighter leader) {
        return new Order(Kind.FOLLOW, 0, 0, 0, 0, 0, null, null, leader, true);
    }

    public Order withShape(Shape to) {
        return new Order(kind, x, z, faceX, faceZ, width, to, target, leader, shoot);
    }

    public Order withWidth(double to) {
        return new Order(kind, x, z, faceX, faceZ, to, shape, target, leader, shoot);
    }

    public Order shooting(boolean may) {
        return new Order(kind, x, z, faceX, faceZ, width, shape, target, leader, may);
    }

    /** Whether it is the same thing to do as another, though its spot has moved a little. */
    boolean like(Order o) {
        return o != null && kind == o.kind && target == o.target && leader == o.leader && Math.hypot(x - o.x, z - o.z) < 3;
    }
}
