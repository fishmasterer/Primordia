package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.progress.BodyGrowthEvents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** Your body keeps evolving after the Creature stage (Fable's gameplay review, step 1). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class BodyGrowthGameTests {
    private BodyGrowthGameTests() {}

    @SuppressWarnings("removal")
    static ServerPlayer grownUp(GameTestHelper helper) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        Evolution.set(p, Evolution.get(p).addDna(9_000)); // level 5 with every growth step: the Creature stage's 110
        return p;
    }

    /** Each rival tribe won raises the cap by 5 for three rivals, each counted once; each town level by 3, to 140. */
    @GameTest(template = "floor")
    public static void winsAfterCreatureGrowTheBody(GameTestHelper helper) {
        ServerPlayer p = grownUp(helper);
        helper.assertTrue(Evolution.get(p).complexityCap() == 110, "Starts at the Creature stage's top cap: " + Evolution.get(p).complexityCap());
        UUID first = UUID.randomUUID();
        BodyGrowthEvents.rivalWon(p, first);
        BodyGrowthEvents.rivalWon(p, first);
        helper.assertTrue(Evolution.get(p).complexityCap() == 115, "One rival won counts once: " + Evolution.get(p).complexityCap());
        for (int i = 0; i < 3; i++) BodyGrowthEvents.rivalWon(p, UUID.randomUUID());
        helper.assertTrue(Evolution.get(p).complexityCap() == 125, "Three rivals count, a fourth doesn't: " + Evolution.get(p).complexityCap());

        // A town at level 5, led by this player: logging in catches up on every level it reached.
        var level = helper.getLevel();
        var at = helper.absolutePos(new net.minecraft.core.BlockPos(1, 1, 1));
        Town t = new Town(UUID.randomUUID(), p.getUUID(), "Growton", new Town.Hall(level.dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                TownStyle.MERCANTILE, 1, 0, 5);
        TownSavedData.get(level.getServer()).put(t);
        BodyGrowthEvents.catchUp(p);
        helper.assertTrue(Evolution.get(p).complexityCap() == 140, "Town level 5 takes the cap to 140: " + Evolution.get(p).complexityCap());
        TownSavedData.get(level.getServer()).remove(t.id());
        helper.succeed();
    }
}
