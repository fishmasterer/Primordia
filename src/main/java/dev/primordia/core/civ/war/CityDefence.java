package dev.primordia.core.civ.war;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.rival.RivalCityLayout.Wall;
import dev.primordia.core.civ.rival.RivalTrait;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What stands between a town or city and whoever comes to take it: its Defenders, one number for both ({@link #sum}). Force goes by it,
 * the card shows it and rivals choose by it. It is worked out from what stands and never saved. Pure; the numbers are
 * {@link Weights}, all ours.
 *
 * @param soldiers those at home who can fight, guards who are no soldiers with them
 * @param citizens the rest, a few of whom take up arms
 * @param towers   finished Watchtowers
 * @param engines  Guard Posts with an engine on them. What a rival city has on its walls comes with the wall and isn't counted again
 * @param iron     iron golems, and snow golems after them
 * @param heroes   soldiers that the heroes who guard it count for
 * @param machines war vehicles at home with a crew aboard: they stand before the wall, so it adds nothing to them ({@link MachineRules#atHome})
 */
public record CityDefence(int soldiers, int citizens, int towers, int engines, int iron, int snow, int heroes, Wall wall, int machines) {
    public static CityDefence of(int soldiers, int citizens, int towers, int engines, int iron, int snow, Wall wall) {
        return of(soldiers, citizens, towers, engines, iron, snow, wall, 0);
    }

    public static CityDefence of(int soldiers, int citizens, int towers, int engines, int iron, int snow, Wall wall, int machines) {
        return new CityDefence(Math.max(0, soldiers), Math.max(0, citizens), Math.max(0, towers), Math.max(0, engines), Math.max(0, iron), Math.max(0, snow), 0, wall, Math.max(0, machines));
    }

    /** The same with heroes who guard it and count for so many soldiers ({@link dev.primordia.core.civ.hero.HeroErrand#KEEP}). */
    public CityDefence with(int heroes) { return new CityDefence(soldiers, citizens, towers, engines, iron, snow, Math.max(0, heroes), wall, machines); }

    /** Its Defenders. */
    public int sum() {
        Weights w = now();
        double all = soldiers + heroes + citizens * w.citizen + towers * w.tower + engines * w.engine + Math.min(iron, w.ironMost) * w.iron + Math.min(snow, w.snowMost) * w.snow;
        return (int) Math.round(all * switch (wall) {
            case NONE -> 1;
            case PALISADE -> w.palisade;
            case STONE -> w.stone;
        } + MachineRules.atHome(machines));
    }

    static Weights now() { return CivTuning.now().bars().defenders(); }

    /** The garrison a city that nobody holds keeps by itself, before its walls: by its level, and by its ways. */
    public static int garrison(int level, RivalTrait trait) {
        Weights w = now();
        return Math.max(1, (int) Math.round(w.garrison.get(Math.clamp(level, 1, w.garrison.size()) - 1) * w.traits.getOrDefault(trait, 1.0)));
    }

    /** How many of so many leave a garrison that is larger than its city keeps by itself, at one dawn. */
    public static int leave(int over) { return over <= 0 ? 0 : (int) Math.ceil(over * now().leave); }

    /**
     * @param citizen   what one of each counts for, a soldier being 1
     * @param ironMost  the most iron golems that count, and snow golems after them: they can be farmed
     * @param palisade  what a wall makes of all that
     * @param garrison  what a city of each level keeps by itself
     * @param traits    and how many times that by its trait
     * @param leave     the share of those above it who leave at a dawn
     * @param open      Force is open to an army so many times the Defenders, and half open from {@code half}
     * @param mood      Influence is open to so many lit pips of Mood, and half open to {@code halfMood}
     * @param standing  Trade is open from this Standing, and half open from {@code halfStanding}
     */
    public record Weights(double citizen, double tower, double engine, double iron, double snow, int ironMost, int snowMost, double palisade, double stone, List<Integer> garrison, Map<RivalTrait, Double> traits, double leave,
                          double open, double half, int mood, int halfMood, int standing, int halfStanding) {
        public static final Weights USUAL = new Weights(0.05, 4, 8, 4, 1, 3, 3, 1.33, 1.67, List.of(5, 8, 13, 14, 21),
                Map.of(RivalTrait.MARTIAL, 1.6, RivalTrait.DEVOUT, 0.5, RivalTrait.MERCHANT, 1.0, RivalTrait.BUILDER, 1.7, RivalTrait.HERMIT, 0.8), 0.25, 2, 1.5, 2, 3, 20, 0);

        public Weights {
            garrison = List.copyOf(garrison);
            traits = Map.copyOf(traits);
            if (citizen < 0 || tower < 0 || engine < 0 || iron < 0 || snow < 0 || ironMost < 0 || snowMost < 0) throw new IllegalArgumentException("nothing that defends can count below 0");
            if (palisade < 1 || stone < palisade) throw new IllegalArgumentException("a wall helps, and stone no less than a palisade");
            if (garrison.isEmpty() || garrison.stream().anyMatch(n -> n < 1)) throw new IllegalArgumentException("every city keeps somebody");
            if (leave <= 0 || leave > 1) throw new IllegalArgumentException("leave is above 0 and at most 1");
            if (half <= 0 || open < half || halfMood < mood || halfStanding > standing) throw new IllegalArgumentException("a way that is open is no harder than one half open");
        }

        /** Reads the {@code defenders} of a file, what it leaves out from {@code u}. */
        public static Weights read(JsonObject d, Weights u) {
            List<Integer> garrison = u.garrison;
            if (d.has("garrison")) {
                garrison = new ArrayList<>();
                JsonArray a = d.getAsJsonArray("garrison");
                for (int i = 0; i < a.size(); i++) garrison.add(a.get(i).getAsInt());
            }
            Map<RivalTrait, Double> traits = new java.util.EnumMap<>(u.traits);
            if (d.has("traits")) for (RivalTrait t : RivalTrait.values()) {
                String key = t.name().toLowerCase(java.util.Locale.ROOT);
                if (d.getAsJsonObject("traits").has(key)) traits.put(t, d.getAsJsonObject("traits").get(key).getAsDouble());
            }
            return new Weights(of(d, "citizen", u.citizen), of(d, "tower", u.tower), of(d, "engine", u.engine), of(d, "iron_golem", u.iron), of(d, "snow_golem", u.snow), (int) of(d, "iron_golems_most", u.ironMost), (int) of(d, "snow_golems_most", u.snowMost),
                    of(d, "palisade", u.palisade), of(d, "stone", u.stone), garrison, traits, of(d, "leave", u.leave),
                    of(d, "force_open", u.open), of(d, "force_half", u.half), (int) of(d, "mood_open", u.mood), (int) of(d, "mood_half", u.halfMood),
                    (int) of(d, "standing_open", u.standing), (int) of(d, "standing_half", u.halfStanding));
        }

        private static double of(JsonObject d, String key, double usual) { return d.has(key) ? d.get(key).getAsDouble() : usual; }
    }
}
