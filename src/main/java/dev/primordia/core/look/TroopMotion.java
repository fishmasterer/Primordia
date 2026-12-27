package dev.primordia.core.look;

import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.Vec3;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * How the parts of a troop's line move as it fights: a crest stands up, a shield spreads, pincers open and shut. Each is turned by the
 * names of its bones, as {@link DetailMotion} turns other parts, in degrees on top of how it was drawn. +X tips a bone's top back,
 * +Z tips it to the creature's left, and +Y turns a bone that points ahead to the left.
 */
final class TroopMotion {
    private TroopMotion() {}

    /** What a bone is of, and so how it moves. */
    private enum Moves { NOT, CREST, HACKLE, HIPS, QUILL, SHOULDER, WING, FLAP, FRILL, PINCER, BLADE, TRUNK, TRUNK_ON, SPOUT }

    private static final Map<String, Moves> NAMED = new ConcurrentHashMap<>();

    private static Moves named(String n) {
        return n.matches("st\\d_0") ? Moves.CREST : n.matches("(sp\\d|quill\\d)_0") ? Moves.HACKLE : n.matches("spur[bc]?0") ? Moves.HIPS : n.matches("q\\d_\\d_0") ? Moves.QUILL
                : n.matches("(up|stub)-?1_0") ? Moves.SHOULDER : n.matches("wing-?1") ? Moves.WING : n.matches("flap[12]") ? Moves.FLAP : n.matches("flare|flap0") ? Moves.FRILL
                : n.matches("pin-?1_0") ? Moves.PINCER : n.matches("blade-?1_0") ? Moves.BLADE : n.equals("trunk0") ? Moves.TRUNK : n.matches("trunk\\d") ? Moves.TRUNK_ON
                : n.matches("spout\\d") ? Moves.SPOUT : Moves.NOT;
    }

    /**
     * Adds a part's motion to {@code pose}.
     *
     * @param prefix what the part's bones begin with where it is one with the mouth, or ""
     */
    static void add(Map<String, Vec3> pose, PartArt art, String prefix, FightPose f, double t) {
        double on = f.get(FightPose.Ch.ON), flare = f.get(FightPose.Ch.FLARE), work = f.get(FightPose.Ch.WORK);
        if (on <= 0 && flare == 0 && work == 0) return;
        for (GeoModel.Bone b : art.geo().bones()) {
            String n = b.name();
            Moves how = NAMED.computeIfAbsent(n, TroopMotion::named);
            if (how == Moves.NOT) continue;
            double side = Math.signum(b.pivot().x());
            pose.merge(prefix + n, switch (how) {
                case CREST -> new Vec3(-16 * flare, 0, -5 * side * Math.max(0, flare));
                case HACKLE -> new Vec3(-20 * flare, 0, 0);
                case HIPS -> new Vec3(-12 * flare, 0, 0);
                case QUILL -> new Vec3(-18 * flare + 3 * Math.max(0, flare) * Math.sin(2 * Math.PI * 8 * t + b.pivot().x() * 2 + b.pivot().z()), 0, -6 * b.pivot().x() * flare); // up, apart and rattling
                case SHOULDER -> new Vec3(-6 * flare * on, 0, -8 * side * flare);
                case WING -> new Vec3(0, -12 * side * flare, -5 * side * flare);
                case FLAP -> new Vec3(0, 0, -14 * side * flare);
                case FRILL -> new Vec3(-5 * flare, 0, 0);
                case PINCER -> new Vec3(0, side * (work > 0 ? 12 : 30) * work, 0);
                case BLADE -> new Vec3(0, -10 * side * flare, 0);
                case TRUNK -> new Vec3(work > 0 ? (-88 - b.rotation().x()) * work : -14 * work, 0, 0);
                case TRUNK_ON -> work > 0 ? b.rotation().scale(-0.9 * work) : new Vec3(-20 * work, 0, 0);
                case SPOUT -> new Vec3(-20 * flare, 0, 0);
                case NOT -> Vec3.ZERO;
            }, Vec3::add);
        }
    }

    /** Coming over the back, degrees: how far its root is thrown forward, and how much each joint after it still bends. */
    private static final double OVER_BASE = 118, OVER_EACH = 4;

    /** A club's tail bends all along its length, and comes down level as it swings. */
    static void whip(Map<String, Vec3> pose, PartArt art, FightPose f) {
        double curl = f.get(FightPose.Ch.CURL), work = f.get(FightPose.Ch.WORK);
        double over = f.get(FightPose.Ch.OVER);
        if (!TroopParts.is(art.partId()) || curl == 0 && work == 0 && over == 0) return;
        for (GeoModel.Bone b : art.geo().bones()) if (b.name().length() == 5 && b.name().startsWith("tail") || b.name().equals("club") || b.name().equals("knob"))
            pose.merge(b.name(), new Vec3(-0.9 * Math.max(0, work) * b.rotation().x() + over * (b.name().equals("tail0") ? OVER_BASE : b.name().startsWith("tail") ? OVER_EACH - b.rotation().x() : 0), b.name().equals("tail0") ? 0 : -Math.toDegrees(curl) / 6, 0), Vec3::add);
    }

    /** How much bigger a part is drawn for what fills it. */
    static double swell(String partId, FightPose f) {
        if (!partId.startsWith(TroopParts.PREFIX)) return 1;
        String n = partId.substring(TroopParts.PREFIX.length());
        double by = n.startsWith("sac") ? 0.28 : n.startsWith("gland") || n.startsWith("stack") ? 0.18 : n.startsWith("hump") ? 0.08 : 0;
        return 1 + by * f.get(FightPose.Ch.FLARE);
    }
}
