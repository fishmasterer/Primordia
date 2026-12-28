package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.progress.BodyGrowth;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.core.progress.CivFirsts;
import dev.primordia.neoforge.progress.BodyGrowthEvents;
import dev.primordia.neoforge.progress.CivFirstEvents;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.voyage.PlanetLife;
import dev.primordia.neoforge.voyage.Planets;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Your body keeps evolving after the Creature stage (Fable's gameplay review, step 1). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class BodyGrowthGameTests {
    private BodyGrowthGameTests() {}

    @SuppressWarnings("removal")
    static ServerPlayer grownUp(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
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

    /**
     * Landing on new kinds of planet raises the cap in Space, to 155 and evolution level 8. A passenger who hasn't
     * finished Civilization gains nothing, and gets it all once they have, as does a player from an older save.
     */
    @GameTest(template = "floor")
    public static void newKindsOfPlanetGrowTheBody(GameTestHelper helper) {
        ServerPlayer p = grownUp(helper);
        for (int i = 0; i < 3; i++) BodyGrowthEvents.rivalWon(p, UUID.randomUUID());
        EvolutionData d = Evolution.get(p);
        for (int l = 1; l <= 5; l++) d = d.grow(BodyGrowth.townLevelKey(l));
        Evolution.set(p, d);
        helper.assertTrue(d.complexityCap() == 140 && d.shownLevel() == 7 && d.level() == 5 && d.creatureCap() == 110,
                "Before Space: cap 140, shown level 7, and a Creature's own level 5 and 110: " + d.complexityCap() + ", " + d.shownLevel());

        // Landings from an older world: two story planets of one kind each, the End, and the Kiln.
        for (String id : List.of("primordia:hush", "primordia:selke", "primordia:the_end", "primordia:kiln")) PlanetLife.forTestsLanded(p, id);
        BodyGrowthEvents.catchUp(p);
        helper.assertTrue(Evolution.get(p).complexityCap() == 140, "A passenger gains nothing before their own Civilization is finished");
        Stages.markCompleted(p, Stage.CIVILIZATION);
        helper.assertTrue(PlanetLife.tools(p), "Civilization is finished");
        BodyGrowthEvents.catchUp(p);
        BodyGrowthEvents.catchUp(p);
        helper.assertTrue(Evolution.get(p).complexityCap() == 146, "Then both kinds count, once each, and the End and the Kiln don't: " + Evolution.get(p).complexityCap());

        for (String id : List.of("primordia:scald", "primordia:brumal", "primordia:fallow")) {
            PlanetLife.forTestsLanded(p, id);
            BodyGrowthEvents.on(p, Planets.get(id).orElseThrow());
        }
        helper.assertTrue(Evolution.get(p).complexityCap() == 155 && Evolution.get(p).shownLevel() == 8, "Five kinds: 155 and level 8: " + Evolution.get(p).complexityCap());
        PlanetLife.forTestsLanded(p, "primordia:loft");
        BodyGrowthEvents.catchUp(p);
        helper.assertTrue(Evolution.get(p).complexityCap() == 155 && Evolution.get(p).level() == 5 && Evolution.get(p).creatureCap() == 110,
                "A sixth adds nothing, and the Creature's own numbers never moved");

        // Saved and loaded, it is all still there.
        var ops = net.minecraft.nbt.NbtOps.INSTANCE;
        EvolutionData back = EvolutionData.CODEC.parse(ops, EvolutionData.CODEC.encodeStart(ops, Evolution.get(p)).getOrThrow()).getOrThrow();
        helper.assertTrue(back.complexityCap() == 155 && back.shownLevel() == 8, "Saved and loaded");
        helper.succeed();
    }

    /** Civilization's firsts pay DNA once each, and nothing to a friend of an earlier stage who is along. */
    @GameTest(template = "floor")
    public static void civilizationsFirstsPayDnaOnce(GameTestHelper helper) {
        ServerPlayer p = grownUp(helper);
        int before = Evolution.get(p).dna();
        CivFirstEvents.lord(p);
        helper.assertTrue(Evolution.get(p).dna() == before && Evolution.get(p).growth().stream().noneMatch(k -> k.startsWith("first:")), "Before Civilization it pays nothing, and is no first yet");
        Stages.markCompleted(p, Stage.TRIBE);
        Stages.markCompleted(p, Stage.CIVILIZATION);
        for (int i = 0; i < 2; i++) {
            CivFirstEvents.lord(p);
            for (var land : dev.primordia.core.field.FieldLand.values()) CivFirstEvents.battle(p, land);
        }
        int want = CivFirsts.LORD_DNA + CivFirsts.LAND_DNA * dev.primordia.core.field.FieldLand.values().length;
        helper.assertTrue(Evolution.get(p).dna() == before + want, "Each pays once: " + (Evolution.get(p).dna() - before) + " of " + want);
        helper.succeed();
    }
}
