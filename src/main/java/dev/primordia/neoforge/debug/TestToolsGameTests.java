package dev.primordia.neoforge.debug;

import dev.primordia.core.debug.TestGuides;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.apexmove.ApexPowers;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.TestMenuPayload;
import dev.primordia.neoforge.progress.Crowns;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.test.TestPlayers;
import dev.primordia.neoforge.test.TribeGameTests;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.voyage.SpaceTests;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;

/** The op Test menu and its commands ({@link TestTools}). Batches of their own: they found tribes and move the clock. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TestToolsGameTests {
    private TestToolsGameTests() {}

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(4.5, 1, 4.5)));
        return p;
    }

    private static void ok(GameTestHelper helper, String said) {
        helper.assertFalse(said.startsWith(SpaceTests.NO), "Refused: " + said);
    }

    /** Every button is a real command for an op, and the same command is unknown to everyone else. */
    @GameTest(template = "floor", batch = "test_tools")
    public static void everyMenuButtonIsACommandForOpsOnly(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        var commands = helper.getLevel().getServer().getCommands().getDispatcher();
        int buttons = 0;
        List<TestMenuPayload.Tab> pages = new java.util.ArrayList<>(TestMenu.tabs(p));
        pages.add(new TestMenuPayload.Tab("Along the bottom", List.of(new TestMenuPayload.Section("Always", TestMenu.always(p)))));
        TestMenu.payload(p, false).guides().forEach(g -> pages.add(new TestMenuPayload.Tab("Tests", List.of(new TestMenuPayload.Section(g.title(), g.buttons())))));
        for (TestMenuPayload.Tab tab : pages) for (TestMenuPayload.Section s : tab.sections()) for (TestMenuPayload.Button b : s.buttons()) {
            buttons++;
            if (b.kind() == TestMenuPayload.Kind.TYPE) continue; // the player finishes these
            var op = commands.parse(b.command(), p.createCommandSourceStack().withPermission(2));
            helper.assertTrue(!op.getReader().canRead() && op.getContext().getCommand() != null, tab.title() + ", " + b.label() + " is no command: /" + b.command());
            var other = commands.parse(b.command(), p.createCommandSourceStack().withPermission(0));
            helper.assertTrue(other.getReader().canRead() || other.getContext().getCommand() == null, "Anyone can run /" + b.command());
        }
        helper.assertTrue(buttons > 80, "The menu is filled: " + buttons);
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), helper.getLevel().registryAccess());
        var sent = TestMenu.payload(p, false);
        TestMenuPayload.STREAM_CODEC.encode(buf, sent);
        helper.assertTrue(TestMenuPayload.STREAM_CODEC.decode(buf).equals(sent), "The menu arrives whole");
        helper.succeed();
    }

    /** The crown and each apex's moves come and go by themselves, and an apex never gives both of its moves. */
    @GameTest(template = "floor", batch = "test_tools")
    public static void crownAndApexMovesWithoutAFight(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        TestPlayers.ready(p);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        for (ApexMove m : ApexMove.values()) {
            ok(helper, ApexTests.moves(p, m.id()));
            helper.assertTrue(ApexPowers.earned(p).contains(m) && ApexPowers.ready(p) == m, m + " is theirs and ready");
            helper.assertFalse(ApexPowers.earned(p).contains(ApexMove.of(m.land, !m.helpful)), m + " is instead of the other of its apex");
        }
        helper.assertTrue(ApexPowers.earned(p).size() == 13 && !ApexPowers.unlocked(p), "One of each apex, and they wait for a tribe or the crown");
        ApexTests.moves(p, "sting");
        helper.assertFalse(ApexPowers.earned(p).contains(ApexMove.STING), "Again takes it away");
        ok(helper, ApexTests.king(p, "friend"));
        helper.assertTrue(Crowns.isKing(p) && ApexPowers.unlocked(p), "A king, whose moves work");
        helper.assertTrue(ApexPowers.earned(p).contains(ApexMove.CLAMP) && ApexPowers.earned(p).contains(ApexMove.BONE_HANDS), "The open land is befriended, the others are as they were");
        helper.assertTrue(Crowns.page(p).done() == 12 && ApexTests.wears(p, "friend") && Crowns.page(p).roll().stream().anyMatch(k -> k.route().equals("KINDRED")), "The Journal says so");
        ok(helper, ApexTests.moves(p, "friend"));
        helper.assertTrue(ApexPowers.earned(p).size() == 13 && ApexPowers.earned(p).stream().allMatch(m -> m.helpful), "All befriended");
        ok(helper, ApexTests.moves(p, "beaten"));
        helper.assertTrue(ApexPowers.earned(p).size() == 13 && ApexPowers.earned(p).stream().noneMatch(m -> m.helpful), "All defeated");
        ok(helper, ApexTests.king(p, "off"));
        helper.assertTrue(!Crowns.isKing(p) && ApexPowers.earned(p).size() == 13, "No king, and the moves stay");
        ok(helper, ApexTests.moves(p, "none"));
        helper.assertTrue(ApexPowers.earned(p).isEmpty() && Crowns.page(p).isEmpty(), "As if they had met no apex");
        helper.assertTrue(ApexTests.moves(p, "nobody").startsWith(SpaceTests.NO) && ApexTests.king(p, "nobody").startsWith(SpaceTests.NO), "Unknown words are refused");
        helper.succeed();
    }

    /** God mode stops damage but not /kill, and turning it off ends it. */
    @GameTest(template = "floor", batch = "test_tools")
    public static void godModeStopsDamage(GameTestHelper helper) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = player(helper);
        var commands = helper.getLevel().getServer().getCommands().getDispatcher();
        var op = p.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        var hit = helper.getLevel().damageSources().generic();
        helper.assertFalse(p.isInvulnerableTo(hit), "Hurt as usual");
        commands.execute("primordia test god", op);
        helper.assertTrue(p.isInvulnerableTo(hit), "Nothing hurts");
        helper.assertFalse(p.isInvulnerableTo(helper.getLevel().damageSources().genericKill()), "/kill still works");
        commands.execute("primordia test god", op);
        helper.assertFalse(p.isInvulnerableTo(hit), "Off again");
        helper.succeed();
    }

    /** Every boss on the menu can be called, the overlay reads it, and clear takes it away. */
    @GameTest(template = "floor", batch = "test_tools_boss", timeoutTicks = 200)
    public static void bossesComeAndClear(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        for (String b : TestTools.bosses().keySet()) {
            ok(helper, TestTools.boss(p, b));
            List<CreatureEntity> here = tagged(helper, p);
            helper.assertTrue(here.size() == 1, b + ": " + here.size() + " here");
            helper.assertTrue(TestOverlay.lines(p, Set.of(TestOverlay.BOSS)).stream().anyMatch(l -> l.contains("hp ")), b + " is on the overlay");
            here.get(0).hurt(p.damageSources().playerAttack(p), 5);
            helper.assertTrue(TestOverlay.lines(p, Set.of(TestOverlay.BOSS)).stream().anyMatch(l -> l.contains("threat: ")), b + "'s threat is on the overlay");
            TestTools.clear(p);
            helper.assertTrue(tagged(helper, p).isEmpty(), b + " is gone");
        }
        helper.assertTrue(TestTools.boss(p, "nobody").startsWith(SpaceTests.NO), "An unknown boss is refused");
        helper.succeed();
    }

    private static List<CreatureEntity> tagged(GameTestHelper helper, ServerPlayer p) {
        return helper.getLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(48), c -> c.isAlive() && c.getTags().contains(TestTools.TAG));
    }

    /** A ready Nest is at its level, stocked and lived in, and reset takes it and the body away. */
    @GameTest(template = "floor", batch = "test_tools_nest", timeoutTicks = 200)
    public static void readyNestThenReset(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        TribeGameTests.ownNestsAround(helper, p); // so nobody else's Nest is too near
        TribeGameTests.freeLand(helper);
        TestTools.reset(p);
        ok(helper, TestTools.stage(p, "nest", false));
        var nest = TestOverlay.nearest(p).orElseThrow();
        helper.assertTrue(nest.nestLevel() == 3 && nest.food() > 100, "Level " + nest.nestLevel() + ", food " + nest.food());
        helper.assertTrue(nest.residentCount() > 0, "Creatures live in it");
        helper.assertTrue(TestOverlay.lines(p, Set.copyOf(TestOverlay.SECTIONS)).stream().anyMatch(l -> l.startsWith("Level 3")), "The overlay reads it");
        ok(helper, TestTools.raid(p, "nest"));
        TestTools.reset(p);
        helper.assertTrue(TestOverlay.nearest(p).isEmpty() && !Forms.isEvolved(p), "A new player again");
        helper.assertTrue(dev.primordia.neoforge.nest.Raids.raidOn(p.getUUID()) == null, "The raid is off");
        helper.succeed();
    }

    /** Space, then a reset, then an earlier stage: a test can be started over from the furthest point. */
    @GameTest(template = "floor", batch = "test_tools_stages", timeoutTicks = 400)
    public static void spaceThenResetThenTribe(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        TribeGameTests.ownNestsAround(helper, p);
        TribeGameTests.freeLand(helper);
        ok(helper, TestTools.stage(p, "space", true));
        helper.assertTrue(Towns.ledBy(p).isPresent(), "Leads a town");
        ok(helper, SpaceTests.rank(p, 5));
        ok(helper, SpaceTests.badge(p, "all", 1));
        TestTools.reset(p);
        helper.assertTrue(Towns.ledBy(p).isEmpty() && Tribes.ledBy(p).isEmpty() && !Forms.isEvolved(p), "Nothing left");
        ok(helper, TestTools.stage(p, Stage.TRIBE, false));
        helper.assertTrue(Stages.current(p).equals(Stage.TRIBE), "In the Tribe stage: " + Stages.current(p));
        TestTools.reset(p);
        helper.succeed();
    }

    /** Raids need nothing set up before: whoever has no Nest, tribe or town gets one. A broken step is in the notes until it works. */
    @GameTest(template = "floor", batch = "test_tools_raids", timeoutTicks = 400)
    public static void raidsBringWhatTheyNeed(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        TribeGameTests.ownNestsAround(helper, p);
        TribeGameTests.freeLand(helper);
        TestTools.reset(p);
        ok(helper, TestTools.raid(p, "nest"));
        helper.assertTrue(TestOverlay.nearest(p).isPresent(), "A Nest to raid");
        TestTools.clear(p);
        ok(helper, TestTools.raid(p, "tribe"));
        helper.assertTrue(Tribes.ledBy(p).isPresent(), "A tribe to raid");
        TestTools.reset(p);
        TestGuides.Guide g = TestGuides.ALL.getFirst();
        ok(helper, TestTools.mark(p, g.id(), 2, true));
        helper.assertTrue(TestTools.broken(p).size() == 1 && TestTools.broken(p).getFirst().startsWith(g.title() + " 2."), "Noted: " + TestTools.broken(p));
        ok(helper, TestTools.mark(p, g.id(), 2, false));
        helper.assertTrue(TestTools.broken(p).isEmpty(), "Works now");
        helper.assertTrue(TestTools.mark(p, g.id(), 9, true).startsWith(SpaceTests.NO), "It has no ninth step");
        helper.succeed();
    }

    /** Every system in the Test menu's list sets up, one after the other as a tester would press them, and its steps go on screen. */
    @GameTest(template = "floor", batch = "test_tools_try", timeoutTicks = 200_000) // the setups move the clock on by days
    public static void everySystemSetsUp(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        // Far from the arenas: a Great City and its neighbours would run into what other tests built and claimed.
        BlockPos far = helper.absolutePos(BlockPos.ZERO).offset(0, 0, 6000);
        ChunkPos mid = new ChunkPos(far);
        ChunkPos.rangeClosed(mid, 12).forEach(c -> helper.getLevel().setChunkForced(c.x, c.z, true));
        p.moveTo(far.getX() + 0.5, far.getY() + 1, far.getZ() + 0.5);
        var run = helper.startSequence().thenIdle(1);
        java.util.concurrent.atomic.AtomicBoolean town = new java.util.concurrent.atomic.AtomicBoolean();
        for (TestGuides.Guide g : TestGuides.ALL) run.thenExecute(() -> {
            // As a new player where the menu offers nothing else, and otherwise each goes on from the one before.
            String said = TestTools.tryOut(p, g.id(), g == TestGuides.ALL.getFirst() || EarlyTests.needsFresh(p, g.id()));
            if (Set.of("planet", "colony").contains(g.id()) && dev.primordia.neoforge.voyage.Jumps.level(p.server, "primordia:hush") == null) {
                // The test server opens no planets. All but the trip there is done; -Pshots=try goes the whole way.
                helper.assertTrue(said.equals(SpaceTests.NO + "Hush isn't open"), g.id() + " gets as far as the trip: " + said);
                return;
            }
            if (g.id().startsWith(SpaceTests.WORLD)) { // nor the story's; GiftedWorldGameTests has what each world does
                if (g.id().equals("world_dunes")) helper.assertTrue(said.startsWith("You are on ") && said.contains("beside your colony"), "The nearest dune sea is a planet of a star: " + said);
                else helper.assertTrue(said.equals(SpaceTests.NO + "a planet of this kind" + SpaceTests.SHUT), g.id() + " gets as far as the trip: " + said);
                return;
            }
            if (g.id().equals("low_finds")) {
                // The test server's land is flat and four blocks thick. LowFindGameTests has the finds themselves, in rock of their own.
                helper.assertTrue(said.equals(SpaceTests.NO + EarlyTests.THIN), g.id() + " says why it can't: " + said);
                return;
            }
            if (g.id().equals("sea_home")) { // SeaTribeGameTests has it
                helper.assertTrue(said.equals(SpaceTests.NO + dev.primordia.neoforge.tribe.SeaCamp.NO_SEA), g.id() + " says why it can't: " + said);
                return;
            }
            if (g.id().equals("low_tribes")) { // nor has it a sea: LowTribeGameTests has the camps
                helper.assertTrue(said.equals(SpaceTests.NO + EarlyTests.NO_ROOM), g.id() + " says why it can't: " + said);
                return;
            }
            if (g.id().equals("low_cities")) { // four blocks of rock take no cavern: LowCityGameTests builds both cities
                helper.assertTrue(said.equals(SpaceTests.NO + dev.primordia.neoforge.civ.CivTests.NO_CAVERN), g.id() + " says why it can't: " + said);
                return;
            }
            ok(helper, g.id() + ": " + said, said);
            helper.assertTrue(TestOverlay.lines(p, Set.of(TestOverlay.GUIDE)).get(0).equals("@guide " + g.id()), g.id() + "'s step is on screen");
            // The founding step is the player's: the setups after it find a tribe and go on from there. Those before need no town.
            helper.assertTrue(Towns.ledBy(p).isPresent() == town.get(), g.id() + (town.get() ? " leaves the player with a town" : " needs no town"));
            if (g.id().equals("founding")) town.set(true);
            if (g.id().equals("planner")) helper.assertTrue(dev.primordia.neoforge.civ.TownWallLayer.layFor(p.server, Towns.ledBy(p).orElseThrow(), 1) == 0, "The town's wall is finished");
            if (g.id().equals("planner")) helper.assertTrue(dev.primordia.neoforge.civ.TownDressLayer.layFor(p.server, Towns.ledBy(p).orElseThrow(), 1) == 0
                    && dev.primordia.neoforge.civ.TownDressLayer.hallStands(p.server, Towns.ledBy(p).orElseThrow()), "Its Hall stands, and its square and lamps");
        }).thenIdle(20);
        run.thenExecute(() -> {
            helper.assertTrue(Towns.ledBy(p).orElseThrow().great(), "It grew into a Great City: " + dev.primordia.core.civ.CitySize.GREAT_CITY.blockers(Towns.sizeState(p.server, Towns.ledBy(p).orElseThrow())));
            ok(helper, dev.primordia.neoforge.civ.CivTests.go(p, "sister"));
            TestTools.reset(p);
            ChunkPos.rangeClosed(mid, 12).forEach(c -> helper.getLevel().setChunkForced(c.x, c.z, false));
        }).thenSucceed();
    }

    private static void ok(GameTestHelper helper, String what, String said) {
        helper.assertFalse(said.startsWith(SpaceTests.NO), "Refused, " + what);
    }
}
