package dev.primordia.core.civ.vehicle;

import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
import dev.primordia.core.voyage.ship.Snap;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The guide in the vehicle editor for a town's first vehicle: three ready frames to pick from, then the three parts each needs, one at a
 * time. What there is to do next is read off the design alone, so a part the player fits by themselves counts just as well, and one taken
 * off is asked for again. Its words are in the lang file, {@code vehicle.first.*}.
 */
public final class FirstVehicle {
    private FirstVehicle() {}

    public enum Step {
        /** Pick one of the three frames. */
        FRAME,
        /** What moves it. */
        MOVE,
        /** Where the driver sits. */
        SEAT,
        /** The part that gives it its kind. */
        JOB,
        /** The price, and the button. */
        BUILD;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** A ready frame: a body with nothing on it, and the part that gives it its kind. Each comes out light enough for a crew to pull. */
    public enum Frame {
        STAGE("Stage wagon", "low_timber 1-3 0 2-3", "v_stage", FrameStats.Purpose.MISSIONARY),
        TRADE("Trade cart", "flat_bed 1-3 0 2; low_timber 1-3 0 3", "v_crate", FrameStats.Purpose.TRADER),
        WAR("War cart", "low_timber 1-3 0 2-3", "v_ram", FrameStats.Purpose.MILITARY);

        public final String title, job;
        public final FrameStats.Purpose purpose;
        private final List<Placed> body;

        Frame(String title, String body, String job, FrameStats.Purpose purpose) {
            this.title = title;
            this.body = VehicleStarter.read(body);
            this.job = job;
            this.purpose = purpose;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public ShipLayout layout(VehicleLooks looks) {
            return new ShipLayout(title, body, List.of(), looks.paint(), looks.accent());
        }

        /** It with all its parts on, as the guide puts them: for its picture. */
        public ShipLayout whole(VehicleLooks looks) {
            ShipLayout l = layout(looks);
            for (Step s : List.of(Step.MOVE, Step.SEAT, Step.JOB)) l = fitted(l, s, true);
            return l;
        }

        /** This design with the part of a step put where the editor offers it. */
        public ShipLayout fitted(ShipLayout l, Step s, boolean mirror) {
            ShipLayout out = l;
            for (Placed p : Snap.best(l, part(s)).map(best -> Snap.placed(l, best, mirror)).orElse(List.of())) out = out.place(p);
            return out;
        }

        /** The part the guide offers at a step, or null where it offers none. */
        public String part(Step s) {
            return switch (s) {
                case MOVE -> "v_wheel";
                case SEAT -> "v_bench";
                case JOB -> job;
                default -> null;
            };
        }
    }

    /** What to do next to this design. */
    public static Step next(ShipLayout l) {
        if (l.modules().isEmpty()) return Step.FRAME;
        boolean moves = l.modules().stream().anyMatch(p -> VehicleParts.spec(p).map(s -> s.group() == VehiclePartSpec.Group.WHEELS || s.moves()).orElse(false));
        if (!moves) return Step.MOVE;
        if (VehicleParts.helm(l).isEmpty()) return Step.SEAT;
        return FrameStats.of(l).purpose() == FrameStats.Purpose.NONE ? Step.JOB : Step.BUILD;
    }

    /** How much more iron it takes than there is, to smelt first. */
    public static int smelt(Map<String, Integer> cost, int have) {
        return Math.max(0, cost.getOrDefault("minecraft:iron_ingot", 0) - have);
    }
}
