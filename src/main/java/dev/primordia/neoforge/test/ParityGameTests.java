package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.TestPlanets;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.voyage.Kindling;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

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
            PlanetLife.forTestsUseWaymark(p, level, at);
            helper.assertTrue(Kiln.forTestsHeard(p) == 0 && !PlanetLife.kilnLit(p), "The cordon bars the hearth: the forge is silent");
            List.copyOf(guards).forEach(net.minecraft.world.entity.Entity::discard);
            Empires.forTestsStep(server);

            // Broken, the hearth is lit and the forge speaks.
            PlanetLife.forTestsUseWaymark(p, level, at);
            helper.assertTrue(PlanetLife.kilnLit(p) && PlanetLife.kilnBurns(server), "The Kiln is rekindled");
            helper.assertTrue(Kiln.forTestsHeard(p) == 1, "The forge speaks once: " + Kiln.forTestsHeard(p));
            var seen = kilnMoments(p);
            helper.assertTrue(seen.size() == 1 && seen.get(0).fact() && seen.get(0).level() == 0 && seen.get(0).planet().equals("Cinderholt") && seen.get(0).at().equals(at)
                    && seen.get(0).extra().getIntArray("Trip").length >= 4 && seen.get(0).extra().getDouble("Radius") > 0, "Its scene, where the fires were cold: " + seen);
            helper.assertTrue(Kiln.forTestsReloaded(server).getList("Lit", net.minecraft.nbt.Tag.TAG_STRING).size() == 1, "What it is of is saved");
            var speech = Kiln.forTestsSpeech(p);
            helper.assertTrue(speech.get(0).args().contains("Cinderholt"), "It names the town: " + speech.get(0));
            helper.assertTrue(speech.stream().anyMatch(l -> l.key().equals("gloam.broke")), "It knows the town broke the Gloam: " + speech);
            helper.assertTrue(speech.get(speech.size() - 1).key().equals("gift"), "It ends with the gift");
            helper.assertTrue(Voyage.found(p).contains(Kindling.FIND), "The town may fit the Kindling");
            helper.assertTrue(Kiln.forTestsLeft(p) == Kindling.CHARGES, "With all its charges: " + Kiln.forTestsLeft(p));
            helper.assertTrue(Kiln.forTestsLitBy(server).map(s -> s.startsWith("Cinderholt|")).orElse(false), "The map says who lit it: " + Kiln.forTestsLitBy(server));
            helper.assertTrue(Voyage.forTestsReload(server) != null, "It saves");
            helper.assertTrue(!Stages.progress(p).completed().contains(Stage.VOYAGE) && dev.primordia.neoforge.voyage.SpaceGoals.beat(server, town.id()) == dev.primordia.core.voyage.Beats.Beat.WAKING,
                    "Voyage isn't finished yet: five worlds to wake");

            // Heard again at the hearth, and the gift isn't given twice.
            PlanetLife.forTestsUseWaymark(p, level, at);
            helper.assertTrue(Kiln.forTestsHeard(p) == 2 && Kiln.forTestsLeft(p) == Kindling.CHARGES, "Heard again, nothing more given");
            helper.assertTrue(kilnMoments(p).size() == 1, "And its scene comes once a town");
            helper.succeed();
        } finally {
            level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            PlanetLife.forTestsForget(server, p.getUUID(), kiln);
            Empires.forTestsForget(server, town.id(), p.getUUID());
            Kiln.forTestsForget(server);
        }
    }

    private static List<dev.primordia.neoforge.network.VoyageMomentPayload> kilnMoments(ServerPlayer p) { return moments(p, dev.primordia.core.moment.VoyageBeats.Kind.KILN); }

    private static List<dev.primordia.neoforge.network.VoyageMomentPayload> moments(ServerPlayer p, dev.primordia.core.moment.VoyageBeats.Kind kind) {
        return dev.primordia.neoforge.voyage.VoyageMoments.forTestsSent(p).stream().filter(m -> m.what() == kind).toList();
    }

    /**
     * Lighting the Kiln is each town's own: the Gloam let the town that lit it pass and nobody else, someone who lit it and
     * then has another town lights it for that one too, past its own cordon and with nothing given twice, and in a world
     * from before, every town there was keeps its free passage and one founded later has none.
     */
    @GameTest(template = "floor", batch = "parity_kiln_towns", timeoutTicks = 100)
    public static void lightingTheKilnIsEachTownsOwn(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town mine = Towns.found(p, TownGameTests.hall(helper, p), "Cinderholt").orElseThrow();
        Stages.completeCurrent(p);
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        TownSavedData towns = TownSavedData.get(server);
        Town theirs = new Town(UUID.randomUUID(), q.getUUID(), "Ashford", mine.hall(), mine.style(), 5, 0);
        Town second = new Town(UUID.randomUUID(), UUID.randomUUID(), "Newhearth", mine.hall(), mine.style(), 5, 0);
        towns.put(theirs);
        String kiln = "primordia:kiln", gloam = Empires.core().orElseThrow().getKey();
        var galaxy = dev.primordia.neoforge.voyage.Galaxies.galaxy(server);
        String star = "#" + galaxy.stars().stream().filter(galaxy::gloam).findFirst().orElseThrow().address();
        BlockPos at = helper.absolutePos(new BlockPos(3, 2, 1)), anchor = helper.absolutePos(new BlockPos(3, 2, 3));
        try {
            Kiln.forTestsForget(server);
            PlanetLife.forTestsWake(p, level, kiln, at);
            var keeper = level.getEntitiesOfClass(CreatureEntity.class, new AABB(at).inflate(12),
                    c -> PlanetLife.apexOf(c).map(e -> e.getKey().equals(kiln)).orElse(false)).get(0);
            PlanetLife.apexDealt(p, keeper, "calmed");
            keeper.discard();
            helper.assertTrue(Empires.postEmpire(server, star, mine.id()).equals(Optional.of(gloam)), "The Gloam hold their stars");
            PlanetLife.forTestsUseWaymark(p, level, at);
            helper.assertTrue(PlanetLife.kilnLit(p) && PlanetLife.kilnBurns(server), "Lit");
            var far = kilnMoments(q);
            helper.assertTrue(kilnMoments(p).size() == 1 && far.size() == 1 && !far.get(0).fact() && !far.get(0).takesView() && far.get(0).extra().isEmpty(), "The first time ever, everyone else has only a star flare in their sky: " + far);
            helper.assertTrue(Empires.postEmpire(server, star, mine.id()).isEmpty(), "Their stars are free to the town that lit it");

            // Another town still has the Gloam to deal with.
            helper.assertTrue(!PlanetLife.kilnLit(q) && Empires.postEmpire(server, star, theirs.id()).equals(Optional.of(gloam)), "And theirs to every other");
            Empires.relation(server, theirs.id(), gloam);
            var cordon = Empires.forTestsMuster(q, level, gloam, kiln, true, anchor).orElseThrow();
            helper.assertTrue(Empires.cordonBars(q, kiln) && !Empires.cordonBars(p, kiln), "The cordon bars the other town, not the one that lit it");
            List.copyOf(Empires.forTestsMembers(cordon)).forEach(net.minecraft.world.entity.Entity::discard);
            Empires.forTestsStep(server);

            // The one who lit it has a new town: it is lit for that one too, past its own cordon.
            towns.remove(mine.id());
            towns.put(second = new Town(second.id(), p.getUUID(), second.name(), second.hall(), second.style(), 5, 0));
            helper.assertTrue(!PlanetLife.kilnLit(p), "A new town has not lit it");
            Empires.relation(server, second.id(), gloam);
            var again = Empires.forTestsMuster(p, level, gloam, kiln, true, anchor).orElseThrow();
            PlanetLife.forTestsUseWaymark(p, level, at);
            helper.assertTrue(!PlanetLife.kilnLit(p), "Not past the cordon");
            List.copyOf(Empires.forTestsMembers(again)).forEach(net.minecraft.world.entity.Entity::discard);
            Empires.forTestsStep(server);
            Kiln.forTestsUse(p, 2);
            PlanetLife.forTestsUseWaymark(p, level, at);
            helper.assertTrue(kilnMoments(p).size() == 2 && kilnMoments(p).get(1).level() == 1 && kilnMoments(p).get(1).takesView() && kilnMoments(p).get(1).planet().equals("Newhearth"), "The new town has its own scene, where the fires burnt before: " + kilnMoments(p));
            helper.assertTrue(kilnMoments(q).size() == 1, "Nobody outside it is told again");
            helper.assertTrue(PlanetLife.kilnLit(p) && !PlanetLife.kilnLit(q), "Lit for the new town, and still not for the other");
            helper.assertTrue(p.getInventory().countItem(Voyage.STARSEED.get()) == 1 && Kiln.forTestsLeft(p) == Kindling.CHARGES - 2, "Nothing is given twice: " + Kiln.forTestsLeft(p));
            helper.assertTrue(Kiln.forTestsLitBy(server).map(s -> s.startsWith("Cinderholt|")).orElse(false), "The map keeps who was first");

            // A world from before: the towns there are keep free passage, and one founded later has none.
            Kiln.forTestsForget(server);
            helper.assertTrue(!PlanetLife.kilnLit(q), "Not lit for it yet");
            Kiln.forTestsOldWorld(server);
            Town late = new Town(UUID.randomUUID(), UUID.randomUUID(), "Lateborn", mine.hall(), mine.style(), 5, 0);
            towns.put(late);
            helper.assertTrue(PlanetLife.kilnLit(q) && PlanetLife.kilnLit(p) && !PlanetLife.kilnLit(server, late.id()), "Every town there was, and no other");
            var saved = Kiln.forTestsSaved(server);
            helper.assertTrue(!saved.getBoolean("EveryTown") && saved.getList("Lit", 8).toString().contains(theirs.id().toString()), "Written down once: " + saved);
            towns.remove(late.id());
            helper.assertTrue(dev.primordia.neoforge.voyage.SpaceGoals.beat(server, theirs.id()) != dev.primordia.core.voyage.Beats.Beat.WAKING, "Free passage alone is no Kindling: the Kiln is still theirs to light");
            PlanetLife.forTestsUseWaymark(p, level, at);
            helper.assertTrue(Kiln.forTestsLeft(p) == Kindling.CHARGES, "Lit before there was a Kindling: the hearth gives it now");
            helper.succeed();
        } finally {
            level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            PlanetLife.forTestsForget(server, p.getUUID(), kiln);
            for (Town t : List.of(mine, theirs, second)) {
                Empires.forTestsForget(server, t.id(), t == theirs ? q.getUUID() : p.getUUID());
                dev.primordia.neoforge.faction.Relations.forget(server, dev.primordia.core.faction.Side.town(t.id()));
                towns.remove(t.id());
            }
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
            helper.assertTrue(Kiln.forTestsWaves(level) == 1, "A white wave runs out from the ship");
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

    /**
     * Five different worlds of the Gloam's space woken by a town end the stage. One that slips still counts and isn't
     * counted twice, one elsewhere never counts, and one raised by other means counts only when the charges left are too few.
     */
    @GameTest(template = "floor", batch = "parity_last_goal", timeoutTicks = 200, skyAccess = true)
    public static void fiveOfTheGloamsWorldsEndTheStage(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        var galaxy = dev.primordia.neoforge.voyage.Galaxies.galaxy(server);
        var near = galaxy.stars().stream().filter(s -> galaxy.gloam(s) && s != galaxy.centre()).limit(5).map(s -> StarPlanets.id(s.address(), 0)).toList();
        String far = galaxy.stars().stream().filter(s -> !galaxy.gloam(s) && s != galaxy.home()).skip(5).findFirst().map(s -> StarPlanets.id(s.address(), 0).dimension()).orElseThrow();
        List<String> ids = near.stream().map(PlanetId::dimension).toList();
        PlanetRecipe recipe = TestPlanets.moon(near.get(0), 63);
        ServerLevel level = RuntimePlanets.make(server, recipe);
        var rig = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.KINDLING));
        java.util.function.BooleanSupplier finished = () -> Stages.progress(rig.p).completed().contains(Stage.VOYAGE);
        try {
            Kiln.forTestsForget(server);
            Kiln.forTestsLight(rig.p);
            helper.assertTrue(Voyage.stageGoal(rig.p).orElseThrow().text().startsWith("Last goal"), "Lit: the last goal is pinned");
            rig.flyTo(level, OVER);
            for (int i = 0; i < 2; i++) { // the second time after it slipped
                Climates.forTestsSet(server, ids.get(0), 10, 90, 0);
                rig.press(rig.p, ShipPart.KINDLING, false);
                helper.assertTrue(Climates.stage(server, ids.get(0)) == TerraRules.Stage.LIVING && Kiln.forTestsWoken(rig.p) == 1, "One world woken, however often: " + Kiln.forTestsWoken(rig.p));
            }
            Climates.forTestsLevel(server, ids.get(1), 3);
            Climates.forTestsLevel(server, far, 3);
            Kiln.forTestsLook(rig.p);
            helper.assertTrue(Kiln.forTestsWoken(rig.p) == 1, "With charges to spare, only the Kindling wakes a world");
            var wakes = dev.primordia.core.moment.VoyageBeats.Kind.WOKEN;
            var seen = moments(rig.p, wakes);
            helper.assertTrue(seen.size() == 1 && seen.get(0).takesView() && !seen.get(0).first() && seen.get(0).level() == 1 && seen.get(0).extra().getCompound("Ball").contains("Look"), "They saw it wake, once and in short: " + seen);

            Kiln.forTestsUse(rig.p, Kiln.forTestsLeft(rig.p) - 3);
            Climates.forTestsLevel(server, ids.get(2), 3);
            Climates.forTestsLevel(server, ids.get(3), 3);
            Kiln.forTestsLook(rig.p);
            var goal = Voyage.stageGoal(rig.p).orElseThrow();
            helper.assertTrue(goal.have() == 4 && goal.need() == 5 && !finished.getAsBoolean(), "Three charges for four worlds: the Living ones there count, and none elsewhere: " + goal);
            helper.assertTrue(Kiln.forTestsReloaded(server).getCompound("Woken").getList(rig.town.id().toString(), 8).size() == 4, "It saves");
            Kiln.forTestsUse(rig.p, 3);
            Climates.forTestsLevel(server, ids.get(4), 3);
            Kiln.forTestsLook(rig.p);
            helper.assertTrue(!finished.getAsBoolean() && Kiln.forTestsWoken(rig.p) == 5, "Nobody finishes a stage they haven't come to: " + Stages.current(rig.p));
            Stages.completeCurrent(rig.p);
            Stages.enter(rig.p, Stage.VOYAGE);
            Kiln.forTestsLook(rig.p);
            helper.assertTrue(finished.getAsBoolean() && Voyage.stageGoal(rig.p).isEmpty(), "The fifth ends the stage, with no charge left");
            seen = moments(rig.p, wakes);
            helper.assertTrue(seen.size() == 2 && seen.get(1).first() && !seen.get(1).takesView() && seen.get(1).planet().equals(rig.town.name()), "Nobody was there for it, so only its card comes: " + seen);

            // The same with the fifth woken by the Kindling itself.
            Kiln.forTestsForget(server);
            Kiln.forTestsLight(rig.p);
            Kiln.forTestsUse(rig.p, Kindling.CHARGES - 1);
            Climates.forTestsSet(server, ids.get(0), 10, 90, 0);
            for (String id : ids.subList(1, 5)) Climates.forTestsLevel(server, id, 3);
            Kiln.forTestsLook(rig.p);
            helper.assertTrue(Kiln.forTestsWoken(rig.p) == 4 && moments(rig.p, wakes).size() == 2, "Four that live already");
            rig.press(rig.p, ShipPart.KINDLING, false);
            seen = moments(rig.p, wakes);
            helper.assertTrue(Kiln.forTestsWoken(rig.p) == 5 && seen.size() == 3 && seen.get(2).takesView() && seen.get(2).first() && seen.get(2).level() == 5
                    && seen.get(2).extra().getList("Row", 10).size() == 4 && !seen.get(2).extra().getString("Ours").isEmpty(), "All of it, with the four others behind: " + seen.size());
            helper.succeed();
        } finally {
            rig.cleanUp();
            Kiln.forTestsForget(server);
            ids.forEach(id -> Climates.forTestsForget(server, id));
            Climates.forTestsForget(server, far);
            RuntimePlanets.drop(server, recipe.id());
        }
    }

    // ---- C2: relics ------------------------------------------------------------------------------------------------

    /**
     * A story planet's Waymark holds a relic: taking it gives the relic once to the team, a teammate finds nothing more
     * there, another team finds its own; a relic is given to an empire as a rare gift or sold, and shown in a Relic Case.
     */
    @GameTest(template = "floor", batch = "parity_relics", timeoutTicks = 100)
    public static void aRelicIsFoundOnceForEachTeamAndGivenSoldOrShown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), mate = TestPlayers.mock(helper), stranger = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), "Shardmoor").orElseThrow();
        Stages.completeCurrent(p);
        MinecraftServer server = helper.getLevel().getServer();
        String hush = "primordia:hush";
        String empireId = Empires.postEmpire(server, hush).orElseThrow();
        try {
            dev.primordia.neoforge.team.Teams.handshake(p, mate);
            dev.primordia.neoforge.team.Teams.handshake(mate, p);
            var spot = dev.primordia.neoforge.voyage.RelicHunt.forTestsOn(server, hush).stream()
                    .filter(x -> x.where() == dev.primordia.core.voyage.Relics.Where.WAYMARK).findFirst().orElseThrow();
            helper.assertTrue(spot.equals(dev.primordia.neoforge.voyage.RelicHunt.forTestsOn(server, hush).stream()
                    .filter(x -> x.where() == dev.primordia.core.voyage.Relics.Where.WAYMARK).findFirst().orElseThrow()), "The same spot each time");
            p.getInventory().clearContent();
            dev.primordia.neoforge.voyage.RelicHunt.forTestsFind(p, hush, spot);
            helper.assertTrue(relics(p) == 1 && dev.primordia.neoforge.voyage.RelicHunt.found(p).containsKey(spot.relic()), "Found, and in the collection");
            dev.primordia.neoforge.voyage.RelicHunt.forTestsFind(p, hush, spot);
            dev.primordia.neoforge.voyage.RelicHunt.forTestsFind(mate, hush, spot);
            helper.assertTrue(relics(p) == 1 && relics(mate) == 0, "Once for the team: nothing more for them or a teammate");
            helper.assertTrue(dev.primordia.neoforge.voyage.RelicHunt.found(mate).containsKey(spot.relic()), "The teammate shares the collection");
            dev.primordia.neoforge.voyage.RelicHunt.forTestsFind(stranger, hush, spot);
            helper.assertTrue(relics(stranger) == 1, "Another team finds its own: nobody races for it");

            // Changing teams never makes a spot fresh: one copy per player, ever.
            var alone = new dev.primordia.core.voyage.Relics.Placed("old_seeds.1", dev.primordia.core.voyage.Relics.Where.SITE, 1, 0, 0);
            stranger.getInventory().clearContent();
            dev.primordia.neoforge.voyage.RelicHunt.forTestsFind(stranger, "primordia:selke", alone);
            helper.assertTrue(relics(stranger) == 1, "Found alone");
            dev.primordia.neoforge.team.Teams.handshake(p, stranger);
            dev.primordia.neoforge.team.Teams.handshake(stranger, p);
            helper.assertTrue(dev.primordia.neoforge.voyage.RelicHunt.found(stranger).containsKey("old_seeds.1") && dev.primordia.neoforge.voyage.RelicHunt.found(stranger).containsKey(spot.relic()),
                    "In a town, they see the town's finds and their own");
            dev.primordia.neoforge.voyage.RelicHunt.forTestsFind(stranger, "primordia:selke", alone);
            helper.assertTrue(relics(stranger) == 1, "Joining a town doesn't make it fresh");
            dev.primordia.neoforge.team.Teams.leave(stranger);
            dev.primordia.neoforge.voyage.RelicHunt.forTestsFind(stranger, "primordia:selke", alone);
            dev.primordia.neoforge.voyage.RelicHunt.forTestsFind(stranger, hush, spot);
            helper.assertTrue(relics(stranger) == 1, "Nor does leaving it");

            // Given and sold.
            Empires.relation(server, town.id(), empireId);
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, dev.primordia.neoforge.voyage.RelicHunt.RelicItem.of("star_maps.2"));
            int before = Empires.relation(server, town.id(), empireId).meter();
            helper.assertTrue(dev.primordia.neoforge.voyage.RelicHunt.forTestsTrade(p, empireId, true), "Given as a rare gift");
            helper.assertTrue(Empires.relation(server, town.id(), empireId).meter() > before && p.getMainHandItem().isEmpty(), "Standing rises, and the relic is theirs");
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, dev.primordia.neoforge.voyage.RelicHunt.RelicItem.of("star_maps.3"));
            int money = dev.primordia.neoforge.money.Money.balance(p);
            helper.assertTrue(dev.primordia.neoforge.voyage.RelicHunt.forTestsTrade(p, empireId, false), "Sold");
            helper.assertTrue(dev.primordia.neoforge.money.Money.balance(p) > money && p.getMainHandItem().isEmpty(), "For credits");
            helper.assertTrue(!dev.primordia.neoforge.voyage.RelicHunt.forTestsTrade(p, empireId, false), "Nothing in hand, nothing sold");

            // Shown in a case.
            BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
            helper.getLevel().setBlockAndUpdate(at, Voyage.RELIC_CASE.get().defaultBlockState());
            ItemStack relic = dev.primordia.neoforge.voyage.RelicHunt.RelicItem.of(spot.relic());
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, relic);
            var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at), net.minecraft.core.Direction.UP, at, false);
            helper.getLevel().getBlockState(at).useItemOn(p.getMainHandItem(), helper.getLevel(), p, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
            var be = (dev.primordia.neoforge.voyage.RelicCaseBlock.Entity) helper.getLevel().getBlockEntity(at);
            helper.assertTrue(be != null && dev.primordia.neoforge.voyage.RelicHunt.RelicItem.id(be.shown()).equals(java.util.Optional.of(spot.relic())), "The case shows it");
            helper.assertTrue(Voyage.forTestsReload(server) != null, "It saves");
            helper.getLevel().setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            helper.succeed();
        } finally {
            dev.primordia.neoforge.team.Teams.leave(mate);
            dev.primordia.neoforge.team.Teams.leave(stranger);
            for (ServerPlayer x : List.of(p, mate, stranger)) {
                x.getInventory().clearContent();
                dev.primordia.neoforge.voyage.RelicHunt.forTestsForget(server, x.getUUID());
            }
            Empires.forTestsForget(server, town.id(), p.getUUID());
        }
    }

    /** Five of a set finish it: it pays its DNA and its reward once, and a Forgeheart line comes with a speech set. */
    @GameTest(template = "floor", batch = "parity_relics", timeoutTicks = 100)
    public static void aFinishedSetPaysOnce(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p); // DNA is a creature's: someone who has hatched
        MinecraftServer server = helper.getLevel().getServer();
        try {
            int dna = dev.primordia.neoforge.data.Evolution.get(p).dna();
            for (int i = 1; i <= 5; i++) {
                var x = new dev.primordia.core.voyage.Relics.Placed("star_maps." + i, dev.primordia.core.voyage.Relics.Where.SITE, i, 0, 0);
                dev.primordia.neoforge.voyage.RelicHunt.forTestsFind(p, "primordia:selke", x);
                if (i < 5) helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(p).dna() == dna, "No pay before the set is whole");
            }
            int after = dev.primordia.neoforge.data.Evolution.get(p).dna();
            helper.assertTrue(after >= dna + dev.primordia.core.voyage.Relics.SET_DNA, "The set pays: " + (after - dna));
            dev.primordia.neoforge.voyage.RelicHunt.forTestsFind(p, "primordia:brumal", new dev.primordia.core.voyage.Relics.Placed("star_maps.1", dev.primordia.core.voyage.Relics.Where.WAYMARK, 0, 0, 0));
            helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(p).dna() == after, "Once only");
            helper.assertTrue(Kiln.forTestsSpeech(p).stream().anyMatch(l -> l.key().equals("relic.star_maps")), "The Forgeheart has a line for it");
            // A licence set: every module of the maker.
            for (int i = 1; i <= 5; i++)
                dev.primordia.neoforge.voyage.RelicHunt.forTestsFind(p, "primordia:loft", new dev.primordia.core.voyage.Relics.Placed("gloam_parts." + i, dev.primordia.core.voyage.Relics.Where.SITE, i, 0, 0));
            var line = dev.primordia.core.voyage.ship.Makers.line("gloam");
            helper.assertTrue(!line.isEmpty() && line.stream().allMatch(m -> dev.primordia.core.voyage.ship.Modules.get(m).map(v -> Voyage.found(p).contains(v.unlock())).orElse(false)),
                    "The Gloam's modules are licensed");
            helper.succeed();
        } finally {
            p.getInventory().clearContent();
            dev.primordia.neoforge.voyage.RelicHunt.forTestsForget(server, p.getUUID());
            Voyage.Data.get(server).forTestsForgetDrives(p.getUUID());
        }
    }

    /** The hidden home is built with its camp, jukebox and sign, and finding the camp gives a badge and a Journal line, once. */
    @GameTest(template = "floor", batch = "parity_home", timeoutTicks = 1200)
    public static void theHiddenHomeHasACampAndABadge(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = dev.primordia.core.galaxy.HiddenHome.planet(TestPlanets.moon(new PlanetId("gametest-home", 0), 11));
        String id = recipe.id().dimension();
        ServerLevel level = RuntimePlanets.make(server, recipe);
        ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        try {
            int cx = dev.primordia.core.galaxy.HiddenHome.CAMP_X, cz = dev.primordia.core.galaxy.HiddenHome.CAMP_Z;
            List<BlockPos> jukebox = new java.util.ArrayList<>(), sign = new java.util.ArrayList<>();
            for (int x = cx - 8; x <= cx + 8; x++) for (int z = cz - 8; z <= cz + 8; z++) for (int y = 50; y < 110; y++) {
                var pos = new BlockPos(x, y, z);
                var state = level.getBlockState(pos);
                if (state.is(Blocks.JUKEBOX)) jukebox.add(pos);
                if (state.is(Blocks.OAK_SIGN)) sign.add(pos);
            }
            helper.assertTrue(jukebox.size() == 1 && sign.size() == 1, "A jukebox and a sign: " + jukebox + " " + sign);
            helper.assertTrue(level.getBlockEntity(sign.get(0)) instanceof net.minecraft.world.level.block.entity.SignBlockEntity s
                    && s.getFrontText().getMessage(0, false).getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t && t.getKey().equals("primordia.ui.home.sign.1"), "The sign says something");
            helper.assertTrue(level.getBlockState(sign.get(0).below()).isSolid(), "It stands on the ground");
            PlanetLife.forTestsForget(server, p.getUUID(), id);
            p.teleportTo(level, 0.5, 120, 0.5, 0, 0);
            PlanetLife.forTestsSecond(p);
            helper.assertTrue(!PlanetLife.firsts(p, id).contains(dev.primordia.core.galaxy.HiddenHome.FIRST), "Not from the pad");
            int dna = dev.primordia.neoforge.data.Evolution.get(p).dna();
            p.teleportTo(level, cx + 0.5, 120, cz + 2.5, 0, 0);
            for (int again = 0; again < 2; again++) PlanetLife.forTestsSecond(p);
            helper.assertTrue(PlanetLife.firsts(p, id).contains(dev.primordia.core.galaxy.HiddenHome.FIRST), "Found at the camp");
            helper.assertTrue(dev.primordia.neoforge.voyage.Deeds.count(p, "hidden_home") == 1, "A badge, once: " + dev.primordia.neoforge.voyage.Deeds.count(p, "hidden_home"));
            helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(p).dna() == dna + dev.primordia.core.voyage.Badges.dna(1), "And nothing but the badge's own DNA");
            helper.assertTrue(PlanetLife.page(p).planets().stream().filter(e -> e.id().equals(id)).flatMap(e -> e.lines().stream()).anyMatch(l -> l.key().equals("home")), "A line in the Journal");
            helper.succeed();
        } finally {
            p.teleportTo(helper.getLevel(), helper.absolutePos(BlockPos.ZERO).getX(), helper.absolutePos(BlockPos.ZERO).getY() + 2, helper.absolutePos(BlockPos.ZERO).getZ(), 0, 0);
            PlanetLife.forTestsForget(server, p.getUUID(), id);
            RuntimePlanets.drop(server, recipe.id());
        }
    }

    private static int relics(ServerPlayer p) {
        return p.getInventory().countItem(Voyage.RELIC.get());
    }
}
