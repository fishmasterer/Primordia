package dev.primordia.core.voyage.headquarters;

import java.util.EnumMap;
import java.util.Map;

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

    /** @param version raise it when a model's blocks change, by one: headquarters that stand are laid again */
    private record Entry(Model model, int version) {}

    private static final Map<HqKind, Entry> MODELS = new EnumMap<>(HqKind.class);
    /** What the stand-ins count as: every real model's version is higher. */
    private static final int STAND_IN = 1;

    // A model takes its kind's place with a line here: MODELS.put(HqKind.TRADER, new Entry(TraderStation::plan, 2));
    static {
        MODELS.put(HqKind.TRADER, new Entry(dev.primordia.core.voyage.headquarters.station.PortStation::plan, 2));
        MODELS.put(HqKind.SCHOLAR, new Entry(dev.primordia.core.voyage.headquarters.station.LensStation::plan, 2));
        MODELS.put(HqKind.BUILDER, new Entry(dev.primordia.core.voyage.headquarters.station.WorksStation::plan, 2));
        MODELS.put(HqKind.ENVOY, new Entry(dev.primordia.core.voyage.headquarters.station.RoundStation::plan, 2));
        for (HqKind k : HqKind.values()) MODELS.putIfAbsent(k, new Entry(k.form == HqKind.Form.STATION ? HqStandIn::station : HqStandIn::city, STAND_IN));
    }

    public static HqPlan plan(HqKind kind, Dress dress) {
        return MODELS.get(kind).model().plan(dress);
    }

    /** What a headquarters that stands is compared with: laid from another version, it is laid again. */
    public static int version(HqKind kind) {
        return MODELS.get(kind).version();
    }
}
