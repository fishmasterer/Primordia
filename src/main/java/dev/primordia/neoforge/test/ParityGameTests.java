package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.TestPlanets;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.voyage.Kindling;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.voyage.Climates;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Kiln;
import dev.primordia.neoforge.voyage.PlanetLife;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Spore parity: the things Spore's Space stage had that ours is gaining (project handoff {@code spore-parity}). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ParityGameTests {
    private ParityGameTests() {}

    private static final BlockPos OVER = new BlockPos(488, 140, 488);

    // ---- C1: what waits at the Kiln ------------------------------------------------------------------------------

    /**
     * From the Gloam's cordon to the forge's voice: the cordon bars the hearth, broken it opens, rekindling makes the
     * forge speak with the town's name, gives every member the Kindling and writes the lighting on the map, and the
     * hearth lets them hear it again.
     */
    @GameTest(template = "floor", batch = "parity_kiln", timeoutTicks = 100)
    public static void pastTheCordonTheForgeSpeaksAndGivesTheKindling(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), "Cinderholt").orElseThrow();
        Stages.completeCurrent(p);
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        String kiln = "primordia:kiln";
        BlockPos at = helper.absolutePos(new BlockPos(3, 2, 1));
        BlockPos anchor = helper.absolutePos(new BlockPos(3, 2, 3));
        try {
            Kiln.forTestsForget(server);
            for (String planet : List.of("primordia:hush", "primordia:selke", "primordia:scald", "primordia:brumal", "primordia:loft"))
                PlanetLife.forTestsGiveMark(p, planet);
            PlanetLife.forTestsWake(p, level, kiln, at);
            var keeper = level.getEntitiesOfClass(CreatureEntity.class, new AABB(at).inflate(12),
                    c -> PlanetLife.apexOf(c).map(e -> e.getKey().equals(kiln)).orElse(false)).get(0);
            PlanetLife.apexDealt(p, keeper, "calmed");
            keeper.discard();

            // The Gloam hold the hearth.
            String gloam = Empires.core().orElseThrow().getKey();
            Empires.relation(server, town.id(), gloam);
            var cordon = Empires.forTestsMuster(p, level, gloam, kiln, true, anchor).orElseThrow();
            var guards = Empires.forTestsMembers(cordon);
            boolean litBefore = PlanetLife.kilnLit(server);
            if (!litBefore) {
                PlanetLife.forTestsUseWaymark(p, level, at);
                helper.assertTrue(Kiln.forTestsHeard(p) == 0 && !PlanetLife.kilnLit(server), "The cordon bars the hearth: the forge is silent");
            }
            List.copyOf(guards).forEach(net.minecraft.world.entity.Entity::discard);
            Empires.forTestsStep(server);

            // Broken, the hearth is lit and the forge speaks.
            PlanetLife.forTestsUseWaymark(p, level, at);
            helper.assertTrue(PlanetLife.kilnLit(server), "The Kiln is rekindled");
            helper.assertTrue(Kiln.forTestsHeard(p) == 1, "The forge speaks once: " + Kiln.forTestsHeard(p));
            var speech = Kiln.forTestsSpeech(p);
            helper.assertTrue(speech.get(0).args().contains("Cinderholt"), "It names the town: " + speech.get(0));
            helper.assertTrue(speech.stream().anyMatch(l -> l.key().equals("gloam.broke")), "It knows the town broke the Gloam: " + speech);
            helper.assertTrue(speech.get(speech.size() - 1).key().equals("gift"), "It ends with the gift");
            helper.assertTrue(Voyage.found(p).contains(Kindling.FIND), "The town may fit the Kindling");
            helper.assertTrue(Kiln.forTestsLeft(p) == Kindling.CHARGES, "With all its charges: " + Kiln.forTestsLeft(p));
            helper.assertTrue(Kiln.forTestsLitBy(server).map(s -> s.startsWith("Cinderholt|")).orElse(false), "The map says who lit it: " + Kiln.forTestsLitBy(server));
            helper.assertTrue(Voyage.forTestsReload(server) != null, "It saves");
            helper.assertTrue(Stages.progress(p).completed().contains(Stage.VOYAGE), "Voyage is finished");

            // Heard again at the hearth, and the gift isn't given twice.
            PlanetLife.forTestsUseWaymark(p, level, at);
            helper.assertTrue(Kiln.forTestsHeard(p) == 2 && Kiln.forTestsLeft(p) == Kindling.CHARGES, "Heard again, nothing more given");
            helper.succeed();
        } finally {
            level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            PlanetLife.forTestsForget(server, p.getUUID(), kiln);
            Empires.forTestsForget(server, town.id(), p.getUUID());
            Kiln.forTestsForget(server);
        }
    }

    /** The Kindling raises a planet below to Living in one use, once a charge, and is cold once all 42 are spent. */
    @GameTest(template = "floor", batch = "parity_kindling", timeoutTicks = 200, skyAccess = true)
    public static void theKindlingRaisesAPlanetToLivingAndRunsOut(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = TestPlanets.moon(new PlanetId("gametest-kindle" + helper.getLevel().getGameTime(), 0), 61);
        PlanetRecipe other = TestPlanets.moon(new PlanetId("gametest-kindle2" + helper.getLevel().getGameTime(), 0), 62);
        String id = recipe.id().dimension();
        ServerLevel level = RuntimePlanets.make(server, recipe);
        ServerLevel second = RuntimePlanets.make(server, other);
        var rig = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.KINDLING));
        try {
            Kiln.forTestsForget(server);
            rig.press(rig.p, ShipPart.KINDLING, false);
            helper.assertTrue(Kiln.forTestsLeft(rig.p) == 0, "Nobody draws on the Kindling before the forge gives it");
            Kiln.forTestsLight(rig.p);
            rig.flyTo(level, OVER);
            Climates.forTestsSet(server, id, 10, 90, 0);
            helper.assertTrue(Climates.stage(server, id) == TerraRules.Stage.BARREN, "Barren to begin with");
            rig.press(rig.p, ShipPart.KINDLING, false);
            helper.assertTrue(Climates.stage(server, id) == TerraRules.Stage.LIVING, "Living at once: " + Climates.stage(server, id) + " " + Climates.climate(server, id));
            Climates.forTestsDawn(server, id, true);
            helper.assertTrue(Climates.stage(server, id) == TerraRules.Stage.LIVING, "It holds at Living over a dawn: " + Climates.stage(server, id));
            helper.assertTrue(Kiln.forTestsWaves(level) == 1, "A wave of green runs out from the ship");
            helper.assertTrue(Kiln.forTestsLeft(rig.p) == Kindling.CHARGES - 1, "One charge spent: " + Kiln.forTestsLeft(rig.p));
            rig.press(rig.p, ShipPart.KINDLING, false);
            helper.assertTrue(Kiln.forTestsLeft(rig.p) == Kindling.CHARGES - 1, "Living already: no charge spent");

            rig.flyTo(second, OVER);
            Kiln.forTestsUse(rig.p, Kindling.CHARGES - 1);
            rig.press(rig.p, ShipPart.KINDLING, false);
            helper.assertTrue(Climates.stage(server, other.id().dimension()) != TerraRules.Stage.LIVING && Kiln.forTestsLeft(rig.p) == 0, "Cold once all are spent");
            helper.succeed();
        } finally {
            rig.cleanUp();
            Kiln.forTestsForget(server);
            Climates.forTestsForget(server, id);
            Climates.forTestsForget(server, other.id().dimension());
            RuntimePlanets.drop(server, recipe.id());
            RuntimePlanets.drop(server, other.id());
        }
    }
}
