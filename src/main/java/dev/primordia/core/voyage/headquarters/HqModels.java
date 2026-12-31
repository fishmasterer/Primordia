package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.voyage.headquarters.station.LensStation;
import dev.primordia.core.voyage.headquarters.station.PortStation;
import dev.primordia.core.voyage.headquarters.station.RoundStation;
import dev.primordia.core.voyage.headquarters.station.WorksStation;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

/** The model of each kind of headquarters. A kind without one yet has the plain stand-in of its form ({@link HqStandIn}). */
public final class HqModels {
    private HqModels() {}

    /**
     * What a model is dressed in.
     *
     * @param colour the dye nearest the empire's colour, as in {@code red_wool}: for cloth, signs and lights
     * @param seed   the empire's own number, for whatever may differ between two of a kind
     */
    public record Dress(String colour, long seed) {}

    @FunctionalInterface
    public interface Model {
        /** Makes the plan. The same dress always gives the same plan. It is asked for off the server's thread. */
        HqPlan plan(Dress dress);
    }

    /** A model that can also be drawn attacked, taken or shared. */
    @FunctionalInterface
    public interface Standing {
        /**
         * The same place, with the same spots and boxes, as things stand.
         *
         * @param other   the dye of whoever has won it or shares it; unused while nobody does
         * @param gunsOut which of its four guns are knocked out, by their order among the spots
         */
        HqPlan plan(Dress dress, String other, HqState state, Set<Integer> gunsOut);
    }

    /** @param version raise it when a model's blocks change, by one: headquarters that stand are laid again */
    private record Entry(Model model, int version) {}

    private static final Map<HqKind, Entry> MODELS = new EnumMap<>(HqKind.class);
    private static final Map<HqKind, Standing> STANDING = new EnumMap<>(HqKind.class);
    /** What the stand-ins count as: every real model's version is higher. */
    private static final int STAND_IN = 1;

    // A model takes its kind's place with a line here: MODELS.put(HqKind.TRADER, new Entry(TraderStation::plan, 2));
    static {
        put(HqKind.WARLIKE, KeepPlan::plan, KeepPlan::plan, 2);
        put(HqKind.DEVOUT, SanctuaryPlan::plan, SanctuaryPlan::plan, 2);
        put(HqKind.WARDEN, GrovePlan::plan, GrovePlan::plan, 2);
        put(HqKind.MINSTREL, FestivalPlan::plan, FestivalPlan::plan, 2);
        put(HqKind.TRADER, PortStation::plan, PortStation::plan, 4);
        put(HqKind.SCHOLAR, LensStation::plan, LensStation::plan, 3);
        put(HqKind.BUILDER, WorksStation::plan, WorksStation::plan, 3);
        put(HqKind.ENVOY, RoundStation::plan, RoundStation::plan, 3);
        for (HqKind k : HqKind.values()) MODELS.putIfAbsent(k, new Entry(k.form == HqKind.Form.STATION ? HqStandIn::station : HqStandIn::city, STAND_IN));
    }

    private static void put(HqKind kind, Model model, Standing standing, int version) {
        MODELS.put(kind, new Entry(model, version));
        STANDING.put(kind, standing);
    }

    /** As things stand there. A kind whose model knows no other look keeps its everyday one. */
    public static HqPlan plan(HqKind kind, Dress dress, String other, HqState state, Set<Integer> gunsOut) {
        Standing s = STANDING.get(kind);
        return s == null ? plan(kind, dress) : s.plan(dress, other, state, gunsOut);
    }

    /** Whether a kind's model has a look of its own for how things stand. */
    public static boolean looks(HqKind kind) {
        return STANDING.containsKey(kind);
    }

    public static HqPlan plan(HqKind kind, Dress dress) {
        return MODELS.get(kind).model().plan(dress);
    }

    /** What a headquarters that stands is compared with: laid from another version, it is laid again. */
    public static int version(HqKind kind) {
        return MODELS.get(kind).version();
    }
}
