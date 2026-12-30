package dev.primordia.neoforge.tribe;

import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.SmokeRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeWork;
import net.minecraft.server.MinecraftServer;

/**
 * The Larder's smoking (rules: {@link SmokeRules}, brief T extra; a hut of its own, the Smoke Rack, until 30 Dec 2026): meat and fish that hunters and fishers bring to a full
 * store are smoked and kept, while the firepit is stoked, and the smoked food tops up a dusk meal that comes up short, each
 * smoked point going twice as far. Raids and thieves take from the store only.
 */
public final class SmokeRack {
    private SmokeRack() {}

    /** Whether this tribe smokes food: with a Larder on land, or a Smoke Rack from before the Larder did it. */
    public static boolean has(MinecraftServer server, Tribe t) {
        TribeWork w = TribeRoles.work(server, t);
        if (w.built(HutKind.SMOKE_RACK) > 0) return true;
        net.minecraft.server.level.ServerLevel level = w.built(HutKind.LARDER) == 0 ? null : Tribes.levelOf(server, t);
        return level != null && !SeaCamp.at(level, t);
    }

    /** Whether a member in this job brings meat or fish, the food the rack smokes. */
    public static boolean smokes(String role) {
        return Roles.HUNTER.equals(role) || JobCatalogue.FISHER.equals(role);
    }

    /**
     * A hunter or fisher's load did not all fit in the store: the rest is smoked if the tribe can and the
     * firepit is stoked. Returns the food kept.
     */
    public static int keep(MinecraftServer server, Tribe t, int over) {
        if (over <= 0 || !has(server, t) || !Firepit.lit(server, t)) return 0;
        TribeWorkData data = TribeWorkData.get(server);
        TribeWork w = data.of(t);
        SmokeRules.Smoked s = SmokeRules.smoke(w.gear().smoked(), over);
        int kept = s.stock() - w.gear().smoked();
        if (kept > 0) data.put(w.withGear(w.gear().withSmoked(s.stock())));
        return kept;
    }

    /** Dusk: if the store can't cover the meal, smoked food makes up what it can. Returns the tribe to feed. */
    static Tribe beforeMeal(MinecraftServer server, Tribe t) {
        TribeWorkData data = TribeWorkData.get(server);
        TribeWork w = data.of(t);
        int need = dev.primordia.core.tribe.TribeRules.upkeep(t.population() - dev.primordia.neoforge.civ.Townsfolk.fed(server, t));
        SmokeRules.Cover c = SmokeRules.cover(t.food(), need, w.gear().smoked());
        if (c.eaten() <= 0) return t;
        data.put(w.withGear(w.gear().withSmoked(w.gear().smoked() - c.eaten())));
        // Over the cap is fine: it is eaten in the same breath.
        return t.storeFood(c.meal(), Integer.MAX_VALUE).tribe();
    }

    /** For tests: the dusk top-up. */
    public static Tribe forTestsBeforeMeal(MinecraftServer server, Tribe t) {
        return beforeMeal(server, t);
    }

    /** The Huts tab's line on it: "Smoked food: 14 of 60". Empty for a tribe that doesn't smoke. */
    public static String line(MinecraftServer server, Tribe t) {
        if (!has(server, t)) return "";
        int n = TribeRoles.work(server, t).gear().smoked();
        return "Smoked food: " + n + " of " + SmokeRules.CAP + (Firepit.lit(server, t) ? "" : " (firepit not stoked)");
    }
}
