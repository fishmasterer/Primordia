package dev.primordia.neoforge.tribe;

import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.SmokeRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeWork;
import net.minecraft.server.MinecraftServer;

/**
 * The Smoke Rack (rules: {@link SmokeRules}, brief T extra): meat and fish that hunters and fishers bring to a full
 * store are smoked and kept, while the firepit is stoked, and the rack tops up a dusk meal that comes up short, each
 * smoked point going twice as far. Raids and thieves take from the store only.
 */
public final class SmokeRack {
    private SmokeRack() {}

    /** Whether this tribe has a finished Smoke Rack. */
    public static boolean has(MinecraftServer server, Tribe t) {
        return TribeRoles.work(server, t).built(HutKind.SMOKE_RACK) > 0;
    }

    /** Whether a member in this job brings meat or fish, the food the rack smokes. */
    public static boolean smokes(String role) {
        return Roles.HUNTER.equals(role) || JobCatalogue.FISHER.equals(role);
    }

    /**
     * A hunter or fisher's load did not all fit in the store: the rest goes on the rack if the tribe has one and the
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

    /** Dusk: if the store can't cover the meal, smoked food from the rack makes up what it can. Returns the tribe to feed. */
    static Tribe beforeMeal(MinecraftServer server, Tribe t) {
        TribeWorkData data = TribeWorkData.get(server);
        TribeWork w = data.of(t);
        int need = dev.primordia.core.tribe.TribeRules.upkeep(t.population() - dev.primordia.neoforge.civ.Households.fed(server, t));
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

    /** The Huts tab's line on the rack: "Smoke Rack: 14 of 60 smoked". Empty without a rack. */
    public static String line(MinecraftServer server, Tribe t) {
        if (!has(server, t)) return "";
        int n = TribeRoles.work(server, t).gear().smoked();
        return "Smoke Rack: " + n + " of " + SmokeRules.CAP + " smoked" + (Firepit.lit(server, t) ? "" : " (firepit not stoked)");
    }
}
