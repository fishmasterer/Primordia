package dev.primordia.neoforge.test;

import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.job.Jobs;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** In-game checks for the Nest as a working home (Nest system design, 22 Dec 2026). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class NestWorkGameTests {
    private NestWorkGameTests() {}

    /** Every Nest role's job file loads and says what the shipped catalogue says, and any body can be rated by it. */
    @GameTest(template = "floor", batch = "nestwork")
    public static void rolesLoadAndRateABody(GameTestHelper helper) {
        for (String role : NestRoles.ALL) {
            helper.assertTrue(Jobs.REGISTRY.all().containsKey(Primordia.MODID + ":" + role), "Job file for " + role);
            helper.assertTrue(Jobs.get(role).orElseThrow().equals(JobCatalogue.BUILTIN.get(role)), role + "'s file matches the shipped job");
        }
        var rated = Jobs.rate(Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()));
        helper.assertTrue(rated.keySet().stream().toList().equals(NestRoles.ALL), "Rated in every role");
        helper.assertTrue(rated.values().stream().allMatch(r -> r.pips() >= 0 && r.pips() <= NestRoles.MAX_PIPS), "Pips 0 to 3");
        helper.succeed();
    }
}
