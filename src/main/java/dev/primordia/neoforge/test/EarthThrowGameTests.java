package dev.primordia.neoforge.test;

import dev.primordia.core.companion.EarthThrow;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.EarthClod;
import dev.primordia.neoforge.form.PlayerShots;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The clawed arm's earth throw (vanilla bridges audit, idea 10). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public class EarthThrowGameTests {

    /** From solid ground it lobs a clod, no faster than its pace, and three throws overheat it. */
    @GameTest(template = "floor", batch = "vanilla_bridges")
    public static void clawsThrowEarthFromTheGround(GameTestHelper helper) {
        var p = TestPlayers.mock(helper);
        PlayerShots.resetForTest(p);
        long now = helper.getLevel().getGameTime();
        p.setOnGround(false);
        helper.assertFalse(PlayerShots.throwEarth(p, now), "No ground underfoot, no throw");
        p.setOnGround(true);
        helper.assertTrue(PlayerShots.throwEarth(p, now), "From the ground it throws");
        helper.assertFalse(PlayerShots.throwEarth(p, now + 1), "Not again until its pace allows");
        int every = EarthThrow.RULE.every();
        helper.assertTrue(PlayerShots.throwEarth(p, now + every) && PlayerShots.throwEarth(p, now + 2L * every), "Three throws");
        helper.assertTrue(PlayerShots.strain(p).overheated(), "and it is overheated");
        var clods = helper.getLevel().getEntitiesOfClass(EarthClod.class, p.getBoundingBox().inflate(8));
        helper.assertTrue(clods.size() == 3, "Three clods in the air: " + clods.size());
        PlayerShots.resetForTest(p);
        helper.succeed();
    }
}
