package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownDiplomacy;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.TestPlanets;
import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.Climate;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Sculpt;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.TerraRules.Stage;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Diplomacy;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.voyage.ClimateTools;
import dev.primordia.neoforge.voyage.Climates;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Outposts;
import dev.primordia.neoforge.voyage.Sculpting;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.TerraChunks;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.wild.HerdNestBlockEntity;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.DesertPyramidPiece;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Changing a planet from the ship. Each test has a planet of its own and drops it. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PlanetToolGameTests {
    private PlanetToolGameTests() {}

    private static final BlockPos OVER = new BlockPos(488, 140, 488);
    private static final ShipPart[] FOUR = {ShipPart.CLOUD_SEEDER, ShipPart.VAPORISER, ShipPart.EMBER_STRIKE, ShipPart.FROST_COMET};

    /** A pilot over a planet made for one test. */
    private static final class Over {
        final MinecraftServer server;
        final PlanetRecipe recipe;
        final String id;
        final ServerLevel level;
        final ShipToolsGameTests.Rig rig;

        Over(GameTestHelper helper, String star, long seed, ShipPart... belt) {
            this(helper, TestPlanets.moon(new PlanetId("gametest-" + star + helper.getLevel().getGameTime(), 0), seed), belt);
        }

        Over(GameTestHelper helper, PlanetRecipe made, ShipPart... belt) {
            server = helper.getLevel().getServer();
            recipe = made;
            id = recipe.id().dimension();
            level = RuntimePlanets.make(server, recipe);
            rig = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(belt));
            rig.flyTo(level, OVER);
        }

        Climate climate() {
            return Climates.climate(server, id);
        }

        void cleanUp() {
            rig.cleanUp();
            Climates.forTestsForget(server, id);
            RuntimePlanets.drop(server, recipe.id());
        }
    }

    @GameTest(template = "floor", batch = "planet_tools_climate", timeoutTicks = 600, skyAccess = true)
    public static void eachClimateToolMovesItsGaugeOnceADayAndHurtsNothing(GameTestHelper helper) {
        Over o = new Over(helper, "push", 51, FOUR);
        var r = o.rig;
        Runnable part = () -> {
            Climates.forTestsSet(o.server, o.id, 30, 30, 0);
            BlockState[] ground = ColonyGameTests.blocks(o.level, new net.minecraft.world.level.ChunkPos(OVER));
            int full = r.energy(), one = BeltRules.tool(ShipPart.CLOUD_SEEDER).energy();
            r.press(r.p, ShipPart.CLOUD_SEEDER, false);
            helper.assertTrue(o.climate().air() == 34 && o.climate().heat() == 30 && r.energy() == full - one, "The seeder: " + o.climate() + ", " + r.energy());
            helper.assertTrue(ClimateTools.forTestsShows(o.level) == 1, "It rains");
            r.press(r.p, ShipPart.CLOUD_SEEDER, false);
            r.press(r.p, ShipPart.VAPORISER, false);
            helper.assertTrue(o.climate().air() == 34 && r.energy() == full - one, "Air is done for today, and asking costs nothing");
            r.press(r.p, ShipPart.EMBER_STRIKE, false);
            helper.assertTrue(o.climate().heat() == 34 && r.energy() == full - 2 * one, "Heat has a day of its own");
            helper.assertTrue(Voyage.forTestsReload(o.server) != null, "It saves");
            ClimateTools.forTestsNextDay(o.server, o.id);
            r.energy(full);
            r.press(r.p, ShipPart.VAPORISER, false);
            r.press(r.p, ShipPart.FROST_COMET, false);
            helper.assertTrue(o.climate().air() == 30 && o.climate().heat() == 30, "And back down: " + o.climate());
            helper.assertTrue(ClimateTools.forTestsShows(o.level) == 4, "All four are seen");
            helper.runAfterDelay(400, () -> {
                BlockState[] after = ColonyGameTests.blocks(o.level, new net.minecraft.world.level.ChunkPos(OVER));
                int changed = ColonyGameTests.differences(ground, after), left = ClimateTools.forTestsShows(o.level);
                boolean whole = r.p.isAlive() && r.ship.isAlive() && r.ship.getHealth() == r.ship.getMaxHealth();
                o.cleanUp();
                helper.assertTrue(changed == 0, changed + " blocks changed");
                helper.assertTrue(left == 1, "Only the rain goes on: " + left);
                helper.assertTrue(whole, "Nobody is hurt");
                helper.succeed();
            });
        };
        try {
            part.run();
        } catch (RuntimeException e) {
            o.cleanUp();
            throw e;
        }
    }

    @GameTest(template = "floor", batch = "planet_tools_neighbours", timeoutTicks = 100, skyAccess = true)
    public static void aPushSparesANeighboursWorkButInAWar(GameTestHelper helper) {
        Over o = new Over(helper, "neighbours", 52, FOUR);
        var r = o.rig;
        var server = o.server;
        var towns = TownSavedData.get(server);
        ServerPlayer q = TestPlayers.mock(helper);
        Town a = r.town, b = new Town(UUID.randomUUID(), q.getUUID(), "Farhold", new Town.Hall(a.hall().dim(), a.hall().x() + 400, a.hall().y(), a.hall().z()), TownStyle.MARTIAL, 1, 0);
        // One nobody is online for.
        Town c = new Town(UUID.randomUUID(), UUID.randomUUID(), "Stillwater", new Town.Hall(a.hall().dim(), a.hall().x() + 800, a.hall().y(), a.hall().z()), TownStyle.MARTIAL, 1, 0);
        towns.put(b);
        towns.put(c);
        String warden = EmpireRealms.realms(server).entrySet().stream().filter(e -> e.getValue().empire().trait().equals("warden")).findFirst().orElseThrow().getKey();
        try {
            TownWars.forTestsSwitch = true;
            Climates.forTestsSet(server, o.id, 40, 40, 3);
            helper.assertTrue(Climates.stage(server, o.id) == Stage.LIVING, "A Living planet");
            Voyage.Data.get(server).putOutpost(Outpost.found(b.id(), o.id, o.id, 0, 100, 0, 0));
            r.press(r.p, ShipPart.VAPORISER, false);
            r.press(r.p, ShipPart.FROST_COMET, false);
            helper.assertTrue(o.climate().air() == 40 && o.climate().heat() == 40, "Not against their work: " + o.climate());
            r.press(r.p, ShipPart.EMBER_STRIKE, false);
            helper.assertTrue(o.climate().heat() == 44, "Helping is welcome");

            Diplomacy.meet(server, a.id(), b.id());
            Diplomacy.setMode(r.p, TownDiplomacy.Mode.OPEN);
            Diplomacy.setMode(q, TownDiplomacy.Mode.OPEN);
            for (int i = 0; i < TownDiplomacy.MODE_DELAY_DAYS; i++) { towns.tickOnlineDay(a.id()); towns.tickOnlineDay(b.id()); }
            Diplomacy.forTestsRivalSince(server, a.id(), b.id(), WorldClock.day(server) - 1);
            helper.assertTrue(TownWars.declareTribute(r.p, b.id()), "War");
            Outpost still = Outpost.found(c.id(), o.id, o.id, 300, 100, 0, 1);
            Voyage.Data.get(server).putOutpost(still);
            r.press(r.p, ShipPart.VAPORISER, false);
            helper.assertTrue(o.climate().air() == 40, "A third team there is still spared");
            Outposts.forTestsForget(server, c.id());
            Relations.meet(server, Side.town(a.id()), Empire.side(warden));
            int before = Relations.get(server, Side.town(a.id()), Empire.side(warden)).meter();
            r.press(r.p, ShipPart.VAPORISER, false);
            helper.assertTrue(o.climate().air() == 36 && Climates.stage(server, o.id) == Stage.SETTLED, "In a war it goes through: " + o.climate());
            int by = Relations.get(server, Side.town(a.id()), Empire.side(warden)).meter() - before;
            helper.assertTrue(by == -15, "And the Wardens hear of it: " + by);
        } finally {
            TownWars.forTestsSwitch = null;
            TownWars.forTestsForget(server, a.id());
            for (Town t : List.of(a, b, c)) {
                Outposts.forTestsForget(server, t.id());
                Diplomacy.Data.get(server).forget(t.id());
                Relations.forget(server, Side.town(t.id()));
            }
            towns.remove(b.id());
            towns.remove(c.id());
            o.cleanUp();
        }
        helper.succeed();
    }

    // ---- sculpting ------------------------------------------------------------------------------------------------

    private static final ShipPart[] GROUND = {ShipPart.SHAPER, ShipPart.RIVER_LINE};
    private static final int X = OVER.getX(), Z = OVER.getZ();

    /** Bare rock to work on, as high as {@code height} says at each column, under open sky. */
    private static void land(ServerLevel level, int fromX, int toX, int half, java.util.function.IntUnaryOperator height) {
        // The land round about as well: what isn't loaded counts as somebody's.
        for (int cx = fromX - 16 >> 4; cx <= toX + 16 >> 4; cx++) for (int cz = Z - half - 16 >> 4; cz <= Z + half + 16 >> 4; cz++) level.getChunk(cx, cz);
        for (int x = fromX; x <= toX; x++) for (int z = Z - half; z <= Z + half; z++)
            for (int y = 70, h = height.applyAsInt(x); y < 136; y++)
                level.setBlock(new BlockPos(x, y, z), (y < h ? Blocks.ANDESITE : y == h ? Blocks.SMOOTH_BASALT : Blocks.AIR).defaultBlockState(), 18);
    }

    private static void hold(Over o, Sculpt.Mode mode, int ticks) {
        var r = o.rig;
        ShipTools.forTestsReady(r.ship);
        ShipTools.press(r.p, r.ship.design().belt().indexOf(ShipPart.SHAPER), false, mode);
        Sculpting.forTestsTicks(r.ship, ticks);
        ShipTools.release(r.p);
    }

    private static int[] heights(ServerLevel level) {
        return Sculpt.disc(5).stream().mapToInt(c -> Sculpting.ground(level, X + c[0], Z + c[1])).toArray();
    }

    /** The Shaper moves the planet's own blocks within its budget, and neither the planet's level nor a prune undoes it. */
    @GameTest(template = "floor", batch = "planet_tools_shaper", timeoutTicks = 1200, skyAccess = true)
    public static void theShaperMovesGroundThatStaysMoved(GameTestHelper helper) {
        Over o = new Over(helper, "shaper", 53, GROUND);
        var r = o.rig;
        PlanetId pid = o.recipe.id();
        ChunkPos at = new ChunkPos(OVER);
        BlockState[] shaped;
        try {
            land(o.level, X - 12, X + 12, 12, x -> 100);
            int full = r.energy();
            hold(o, Sculpt.Mode.RAISE, 1);
            int first = java.util.Arrays.stream(heights(o.level)).map(y -> y - 100).sum();
            // The press works at once, for as long as the tick has time, and then one whole tick.
            helper.assertTrue(first >= Sculpt.COLUMNS_A_TICK && first <= 2 * Sculpt.COLUMNS_A_TICK, "A tick moves ten columns: " + first);
            helper.assertTrue(full - r.energy() >= 1 && full - r.energy() <= 2, "Which cost a hundredth each: " + (full - r.energy()));
            hold(o, Sculpt.Mode.RAISE, 60);
            int top = Sculpting.ground(o.level, X, Z), rim = Sculpting.ground(o.level, X + 3, Z), past = Sculpting.ground(o.level, X + 4, Z);
            helper.assertTrue(top > rim && rim > 100 && past == 100, "A hill: " + top + ", " + rim + ", " + past);
            helper.assertTrue(o.level.getBlockState(new BlockPos(X, top, Z)).is(Blocks.SMOOTH_BASALT) && o.level.getBlockState(new BlockPos(X, top - 1, Z)).is(Blocks.ANDESITE)
                    && o.level.getBlockState(new BlockPos(X, 100, Z)).is(Blocks.ANDESITE), "Its own ground on top, the planet's rock below");
            hold(o, Sculpt.Mode.LOWER, 25);
            helper.assertTrue(Sculpting.ground(o.level, X, Z) < top && o.level.getBlockState(new BlockPos(X, Sculpting.ground(o.level, X, Z), Z)).is(Blocks.SMOOTH_BASALT), "And down again");
            hold(o, Sculpt.Mode.SMOOTH, 10);
            hold(o, Sculpt.Mode.LEVEL, 60);
            int flat = Sculpting.ground(o.level, X, Z);
            for (int[] c : Sculpt.disc(3)) helper.assertTrue(Sculpting.ground(o.level, X + c[0], Z + c[1]) == flat, "Level at " + c[0] + ", " + c[1]);
            r.energy(0);
            int[] was = heights(o.level);
            hold(o, Sculpt.Mode.RAISE, 5);
            helper.assertTrue(java.util.Arrays.equals(was, heights(o.level)), "Nothing moves on an empty tank");
            r.energy(full);
            hold(o, Sculpt.Mode.RAISE, 9);

            BlockState[] before = ColonyGameTests.blocks(o.level, at);
            Climates.forTestsLevel(o.server, o.id, 3);
            TerraChunks.forTestsTurn(o.level, at);
            shaped = ColonyGameTests.blocks(o.level, at);
            helper.assertTrue(ColonyGameTests.differences(before, shaped) > 100, "The land round it turned");
            for (int[] c : Sculpt.disc(3)) {
                int x = X + c[0], z = Z + c[1], y = Sculpting.ground(o.level, x, z);
                if (new ChunkPos(new BlockPos(x, 0, z)).equals(at)) helper.assertTrue(o.level.getBlockState(new BlockPos(x, y, z)).is(Blocks.SMOOTH_BASALT), "What was shaped stays at " + x + ", " + z);
            }
            r.cleanUp();
        } catch (RuntimeException e) {
            o.cleanUp();
            throw e;
        }
        helper.assertTrue(RuntimePlanets.prune(o.server, pid) == RuntimePlanets.Answer.STARTED, "The prune starts");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!RuntimePlanets.isOpen(pid) && !RuntimePlanets.isFiling(pid), "Waiting for the planet to close")).thenExecute(() -> {
            ServerLevel again = RuntimePlanets.open(o.server, pid);
            int off = ColonyGameTests.differences(shaped, ColonyGameTests.blocks(again, at));
            boolean may = Sculpting.forTestsShaped(again, X, Z);
            Climates.forTestsForget(o.server, o.id);
            RuntimePlanets.drop(o.server, pid);
            helper.assertTrue(off == 0, "A prune keeps it: " + off + " blocks differ");
            helper.assertTrue(may, "And it is still ground a ship may shape");
        }).thenSucceed();
    }

    private static void refused(GameTestHelper helper, ServerLevel level, ServerPlayer p, int x, int z, Sculpt.Refusal why, String what) {
        var got = Sculpting.forTestsRefusal(level, p, x, z);
        helper.assertTrue(got.equals(java.util.Optional.ofNullable(why)), what + ": " + got);
    }

    /** What somebody built, claimed or settled, and what the world was made with, no ship may shape. */
    @GameTest(template = "floor", batch = "planet_tools_refusals", timeoutTicks = 100, skyAccess = true)
    public static void theShaperLeavesWhatIsntItsToMove(GameTestHelper helper) {
        Over o = new Over(helper, "refusals", 54, GROUND);
        var r = o.rig;
        ServerLevel level = o.level;
        var server = o.server;
        Town other = new Town(UUID.randomUUID(), UUID.randomUUID(), "Farhold", new Town.Hall(r.town.hall().dim(), r.town.hall().x() + 400, 64, 0), TownStyle.MARTIAL, 1, 0);
        String dim = o.id;
        try {
            TownSavedData.get(server).put(other);
            land(level, X - 12, X + 12, 12, x -> 100);
            refused(helper, level, r.p, X, Z, null, "Bare ground may be shaped");
            Sculpting.forTestsOn = false;
            refused(helper, level, r.p, X, Z, Sculpt.Refusal.OFF, "The server's option");
            Sculpting.forTestsOn = null;

            level.setBlockAndUpdate(new BlockPos(X, 101, Z), Blocks.OAK_PLANKS.defaultBlockState());
            refused(helper, level, r.p, X, Z, Sculpt.Refusal.BUILT, "A placed block");
            level.setBlockAndUpdate(new BlockPos(X, 101, Z), Blocks.TORCH.defaultBlockState());
            refused(helper, level, r.p, X, Z, Sculpt.Refusal.BUILT, "A torch");
            level.setBlockAndUpdate(new BlockPos(X, 101, Z), Blocks.AIR.defaultBlockState());
            BlockPos dirt = new BlockPos(X + 1, 101, Z);
            level.setBlockAndUpdate(dirt, Blocks.DIRT.defaultBlockState());
            NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(level.dimension(), level, dirt), Blocks.SMOOTH_BASALT.defaultBlockState(), r.p));
            refused(helper, level, r.p, X + 1, Z, Sculpt.Refusal.BUILT, "Even dirt, if someone placed it");
            level.setBlockAndUpdate(new BlockPos(X + 2, 90, Z), Blocks.CHEST.defaultBlockState());
            refused(helper, level, r.p, X + 2, Z, Sculpt.Refusal.BUILT, "A chest buried under it");
            level.setBlockAndUpdate(new BlockPos(X + 3, 100, Z), Blocks.BEDROCK.defaultBlockState());
            refused(helper, level, r.p, X + 3, Z, Sculpt.Refusal.BUILT, "Bedrock");
            var stand = EntityType.ARMOR_STAND.create(level);
            stand.moveTo(X - 2.5, 101, Z + 0.5);
            level.addFreshEntity(stand);
            refused(helper, level, r.p, X - 3, Z, Sculpt.Refusal.OCCUPIED, "Someone standing there");
            stand.discard();

            // Another team's colony, 48 blocks round it. A crew member's own is only its buildings.
            Voyage.Data.get(server).putOutpost(Outpost.found(other.id(), o.id, dim, X + 48, 100, Z, 0));
            refused(helper, level, r.p, X, Z, Sculpt.Refusal.COLONY, "Another team's colony");
            refused(helper, level, r.p, X - 1, Z, null, "A block further");
            Outposts.forTestsForget(server, other.id());
            Voyage.Data.get(server).putOutpost(Outpost.found(r.town.id(), o.id, dim, X + 8, 100, Z, 0));
            refused(helper, level, r.p, X, Z, null, "Your own colony's land");
            refused(helper, level, r.p, X + 7, Z, Sculpt.Refusal.BUILT, "But not beside its Outpost block");
            Outposts.forTestsForget(server, r.town.id());

            // What the world was made with.
            BlockPos mark = new BlockPos(X - 6, 101, Z);
            Sculpting.forTestsStands(server, o.id, false, new Voyage.Site(dim, mark));
            refused(helper, level, r.p, X, Z, Sculpt.Refusal.STRUCTURE, "A Waymark");
            Sculpting.forTestsStands(server, o.id, false, null);
            Sculpting.forTestsStands(server, o.id, true, new Voyage.Site(dim, mark));
            refused(helper, level, r.p, X, Z, Sculpt.Refusal.STRUCTURE, "A Trade Post");
            Sculpting.forTestsStands(server, o.id, true, null);
            level.setBlockAndUpdate(mark, Primordia.NEST.get().defaultBlockState());
            refused(helper, level, r.p, X, Z, Sculpt.Refusal.STRUCTURE, "A nest");
            level.setBlockAndUpdate(mark, Blocks.AIR.defaultBlockState());
            refused(helper, level, r.p, X, Z, null, "And free again");
            Structure pyramid = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.DESERT_PYRAMID);
            var chunk = level.getChunk(X >> 4, Z >> 4);
            var piece = new DesertPyramidPiece(level.getRandom(), X, Z);
            piece.move(0, 100 - piece.getBoundingBox().minY(), 0);
            chunk.setStartForStructure(pyramid, new StructureStart(pyramid, chunk.getPos(), 0, new PiecesContainer(List.of(piece))));
            chunk.addReferenceForStructure(pyramid, chunk.getPos().toLong());
            refused(helper, level, r.p, X, Z, Sculpt.Refusal.STRUCTURE, "Something the game built");
            chunk.setAllStarts(java.util.Map.of());
            chunk.setAllReferences(java.util.Map.of());

            // Claims, there and at home.
            ChunkRef there = new ChunkRef(dim, X >> 4, Z >> 4);
            Claimant theirs = new Claimant(Claimant.SETTLEMENT, UUID.randomUUID());
            Claims.claim(server, there, theirs, 0, null);
            refused(helper, level, r.p, X, Z, Sculpt.Refusal.CLAIMED, "Another team's claim");
            Claims.releaseAll(server, theirs);
            BlockPos home = helper.absolutePos(new BlockPos(2, 1, 2));
            // A nest an earlier test left in the next arena keeps its ground too.
            for (int cx = home.getX() - 32 >> 4; cx <= home.getX() + 32 >> 4; cx++) for (int cz = home.getZ() - 32 >> 4; cz <= home.getZ() + 32 >> 4; cz++)
                for (var b : List.copyOf(r.level.getChunk(cx, cz).getBlockEntities().values()))
                    if (b instanceof NestBlockEntity || b instanceof HerdNestBlockEntity) r.level.setBlockAndUpdate(b.getBlockPos(), Blocks.AIR.defaultBlockState());
            for (int d = 0; d < 4; d++) r.level.setBlockAndUpdate(home.above(d), Blocks.DIRT.defaultBlockState());
            refused(helper, r.level, r.p, home.getX(), home.getZ(), null, "Your own claim at home");
            Claims.releaseAll(server, new Claimant(Claimant.SETTLEMENT, r.tribe.id()));
            refused(helper, r.level, r.p, home.getX(), home.getZ(), Sculpt.Refusal.HOME, "Nobody's land at home");

            // And it is the same for the tool itself: a wall across the disc stands when all round it has gone up.
            for (int z = Z - 5; z <= Z + 5; z++) level.setBlockAndUpdate(new BlockPos(X - 1, 101, z), Blocks.OAK_PLANKS.defaultBlockState());
            hold(o, Sculpt.Mode.RAISE, 30);
            for (int z = Z - 5; z <= Z + 5; z++) helper.assertTrue(level.getBlockState(new BlockPos(X - 1, 101, z)).is(Blocks.OAK_PLANKS), "The wall stands");
            helper.assertTrue(level.getBlockState(new BlockPos(X + 2, 90, Z)).is(Blocks.CHEST) && Sculpting.ground(level, X, Z) > 102, "The ground beside it moved");
        } finally {
            Sculpting.forTestsOn = null;
            Outposts.forTestsForget(server, other.id());
            Outposts.forTestsForget(server, r.town.id());
            Sculpting.forTestsStands(server, o.id, true, null);
            Sculpting.forTestsStands(server, o.id, false, null);
            Claims.releaseAll(server, new Claimant(Claimant.SETTLEMENT, r.tribe.id()));
            TownSavedData.get(server).remove(other.id());
            o.cleanUp();
        }
        helper.succeed();
    }

    private static void line(Over o, int fromX, int toX) {
        var r = o.rig;
        r.ship.setPos(fromX + 0.5, OVER.getY(), Z + 0.5);
        r.press(r.p, ShipPart.RIVER_LINE, false);
        r.ship.setPos(toX + 0.5, OVER.getY(), Z + 0.5);
        r.press(r.p, ShipPart.RIVER_LINE, false);
    }

    /** A river from a spring steps down with the land; one from the sea stands at the sea's height; dug land below the sea floods. */
    @GameTest(template = "floor", batch = "planet_tools_river", timeoutTicks = 100, skyAccess = true)
    public static void aRiverFillsFromASpringOrTheSea(GameTestHelper helper) {
        Over o = new Over(helper, "river", 55, GROUND);
        try {
            land(o.level, X - 20, X + 20, 6, x -> 100 - Math.floorDiv(x - X, 10));
            line(o, X - 15, X + 15);
            helper.assertTrue(Sculpting.forTestsDigging(o.rig.ship), "Digging");
            Sculpting.forTestsTicks(o.rig.ship, 40);
            helper.assertTrue(!Sculpting.forTestsDigging(o.rig.ship), "Dug");
            for (int x = X - 15; x <= X + 15; x++) {
                int y = 102;
                while (y > 95 && !o.level.getFluidState(new BlockPos(x, y, Z)).isSource()) y--;
                helper.assertTrue(y > 95 && Sculpting.ground(o.level, x, Z) == y - Sculpt.RIVER_DEPTH, "Two blocks of still water at " + (x - X));
                helper.assertTrue(o.level.getBlockState(new BlockPos(x, Sculpting.ground(o.level, x, Z), Z)).is(Blocks.SMOOTH_BASALT), "On its own ground");
            }
            o.level.setBlockAndUpdate(new BlockPos(X + 5, 100, Z + 4), Blocks.OAK_PLANKS.defaultBlockState());
            o.rig.ship.setPos(X + 5.5, OVER.getY(), Z + 5.5);
            o.rig.press(o.rig.p, ShipPart.RIVER_LINE, false);
            o.rig.ship.setPos(X + 5.5, OVER.getY(), Z + 0.5);
            o.rig.press(o.rig.p, ShipPart.RIVER_LINE, false);
            helper.assertTrue(!Sculpting.forTestsDigging(o.rig.ship) && o.level.getBlockState(new BlockPos(X + 5, 100, Z + 4)).is(Blocks.OAK_PLANKS), "Never through what someone built");
        } finally {
            o.cleanUp();
        }
        PlanetRecipe m = TestPlanets.moon(new PlanetId("gametest-wet" + helper.getLevel().getGameTime(), 0), 56);
        Over wet = new Over(helper, new PlanetRecipe(m.id(), m.name(), m.seed(), m.archetype(), m.gravity(), m.hazards(), 98, "minecraft:water", m.palette(), m.skyColor(), m.fogColor(), m.ground(), m.script()), GROUND);
        try {
            land(wet.level, X - 20, X + 20, 6, x -> x < X - 8 ? 90 : 101);
            for (int x = X - 20; x < X - 8; x++) for (int z = Z - 6; z <= Z + 6; z++) for (int y = 91; y <= 97; y++) wet.level.setBlock(new BlockPos(x, y, z), Blocks.WATER.defaultBlockState(), 18);
            line(wet, X - 14, X + 12);
            helper.assertTrue(Sculpting.forTestsDigging(wet.rig.ship), "Digging from the sea: " + Sculpting.forTestsRefusal(wet.level, wet.rig.p, X - 14, Z) + ", " + Sculpting.forTestsRefusal(wet.level, wet.rig.p, X, Z));
            Sculpting.forTestsTicks(wet.rig.ship, 40);
            for (int x = X - 7; x <= X + 12; x++) helper.assertTrue(wet.level.getFluidState(new BlockPos(x, 97, Z)).isSource() && wet.level.getBlockState(new BlockPos(x, 98, Z)).isAir()
                    && Sculpting.ground(wet.level, x, Z) == 95, "At the sea's height at " + (x - X) + ": " + wet.level.getBlockState(new BlockPos(x, 97, Z)) + ", " + wet.level.getBlockState(new BlockPos(x, 98, Z)) + ", " + Sculpting.ground(wet.level, x, Z));
            // Eight blocks from another team's land the sea stays out, and no river is dug.
            land(wet.level, X - 20, X + 20, 12, x -> 98);
            Claimant theirs = new Claimant(Claimant.SETTLEMENT, UUID.randomUUID());
            Claims.claim(wet.server, new ChunkRef(wet.id, (X >> 4) + 1, Z >> 4), theirs, 0, null);
            wet.rig.ship.setPos(X + 0.5, OVER.getY(), Z + 0.5);
            hold(wet, Sculpt.Mode.LOWER, 40);
            for (int[] c : Sculpt.disc(5)) {
                int x = X + c[0], z = Z + c[1];
                helper.assertTrue(Sculpting.ground(wet.level, x, z) >= 97 && wet.level.getFluidState(new BlockPos(x, 98, z)).isEmpty() && wet.level.getFluidState(new BlockPos(x, 97, z)).isEmpty(),
                        "Dry beside a claim at " + c[0] + ", " + c[1]);
            }
            helper.assertTrue(Sculpting.ground(wet.level, X, Z) == 97, "But the dry ground moved");
            Claims.releaseAll(wet.server, theirs);
            BlockPos hut = new BlockPos(X + 5, 98, Z + 9);
            NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(wet.level.dimension(), wet.level, hut), Blocks.SMOOTH_BASALT.defaultBlockState(), wet.rig.p));
            line(wet, X - 15, X + 15);
            helper.assertTrue(!Sculpting.forTestsDigging(wet.rig.ship) && Sculpting.ground(wet.level, X - 10, Z) == 98, "No river eight blocks from what somebody touched");
            TerraChunks.forTestsForget(wet.level, new ChunkPos(hut));
            var dropped = new net.minecraft.world.entity.item.ItemEntity(wet.level, X + 0.5, 99, Z + 0.5, new net.minecraft.world.item.ItemStack(Blocks.STONE));
            wet.level.addFreshEntity(dropped);
            helper.assertTrue(!Sculpting.forTestsRefusal(wet.level, wet.rig.p, X, Z).equals(java.util.Optional.of(Sculpt.Refusal.OCCUPIED)), "A dropped item is in nobody's way");
            dropped.discard();
            land(wet.level, X - 6, X + 6, 6, x -> 98);
            wet.rig.ship.setPos(X + 0.5, OVER.getY(), Z + 0.5);
            hold(wet, Sculpt.Mode.LOWER, 30);
            int y = Sculpting.ground(wet.level, X, Z);
            helper.assertTrue(y < 97 && wet.level.getFluidState(new BlockPos(X, 97, Z)).isSource() && wet.level.getFluidState(new BlockPos(X, y + 1, Z)).isSource(), "The sea comes into ground below it");
            hold(wet, Sculpt.Mode.RAISE, 60);
            helper.assertTrue(Sculpting.ground(wet.level, X, Z) > 98 && wet.level.getFluidState(new BlockPos(X, 97, Z)).isEmpty(), "And goes as it rises");
        } finally {
            wet.cleanUp();
        }
        helper.succeed();
    }
}
