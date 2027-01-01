package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.adventure.SitePlan;
import dev.primordia.core.voyage.adventure.Way;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.voyage.Adventures;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.Jobs;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import dev.primordia.neoforge.worldgen.SiteBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Adventures, played end to end on a made planet: an escort by a party of two for an empire, one in a ship, and a beast. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class AdventureGameTests {
    private AdventureGameTests() {}

    /** Planets close on other threads, which can take a slow machine thousands of its quick ticks. */
    private static final int PATIENCE = 60000;

    private static PlanetLevel planet(GameTestHelper helper, String star) {
        var level = RuntimePlanets.make(helper.getLevel().getServer(), RuntimePlanetGameTests.look("Glow woods", star, 5, PlanetRecipe.Life.NONE));
        helper.assertTrue(level instanceof PlanetLevel, "The planet is made");
        return (PlanetLevel) level;
    }

    /** The adventure of a player with no town, on their planet. */
    private static Adventures.View run(ServerPlayer p, PlanetLevel level) {
        return Adventures.forTestsRun(p.server, p.getUUID(), level.recipe().id().dimension()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("No adventure is on"));
    }

    private static void hold(PlanetLevel level, BlockPos at, int reach, boolean on) {
        for (int x = at.getX() - reach >> 4; x <= at.getX() + reach >> 4; x++) for (int z = at.getZ() - reach >> 4; z <= at.getZ() + reach >> 4; z++) level.setChunkForced(x, z, on);
    }

    private static boolean ready(PlanetLevel level, BlockPos at) {
        if (!SiteBuilder.loaded(level, at.getX(), at.getZ(), 32)) return false;
        for (int x = at.getX() - 16 >> 4; x <= at.getX() + 16 >> 4; x++) for (int z = at.getZ() - 16 >> 4; z <= at.getZ() + 16 >> 4; z++)
            if (!level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(x, z))) return false;
        return true;
    }

    private static ServerPlayer lands(GameTestHelper helper, PlanetLevel level) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.CREATIVE);
        p.teleportTo(level, 0.5, 200, 0.5, 0, 0);
        return p;
    }

    private static void to(ServerPlayer p, PlanetLevel level, BlockPos at) {
        p.teleportTo(level, at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 0, 0);
    }

    private static void finish(GameTestHelper helper, PlanetLevel level, BlockPos... held) {
        for (BlockPos b : held) hold(level, b, 32, false);
        Adventures.forTestsForget(level.getServer(), level.recipe().id().dimension());
        RuntimePlanets.drop(level.getServer(), level.recipe().id());
    }

    private static void closed(GameTestHelper helper, PlanetLevel level) {
        helper.assertTrue(!RuntimePlanets.isOpen(level.recipe().id()) && !RuntimePlanets.isFiling(level.recipe().id()), "Waiting for the planet to close");
    }

    private static Map<BlockPos, BlockState> ground(PlanetLevel level, BlockPos site) {
        Map<BlockPos, BlockState> out = new HashMap<>();
        for (BlockPos b : BlockPos.betweenClosed(site.offset(-16, -6, -16), site.offset(16, 24, 16))) out.put(b.immutable(), level.getBlockState(b));
        return out;
    }

    /** Taken from an empire, by a town: both its players share it, both are paid, the job can be handed in, and the ground is as it was. */
    @GameTest(template = "floor", batch = "adventure_escort", timeoutTicks = PATIENCE, skyAccess = true)
    public static void twoPlayersWalkAPilgrimHome(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetLevel level = planet(helper, "adventure-escort");
        String planet = level.recipe().id().dimension();
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer a = y.p, b = TestPlayers.mock(helper);
        dev.primordia.neoforge.team.Teams.offer(a, b);
        dev.primordia.neoforge.team.Teams.offer(b, a);
        UUID town = y.town.id();
        String giver = "primordia:lumen";
        Jobs.forTestsPut(server, town, giver, new EmpireJob(EmpireJob.Kind.ADVENTURE, "primordia:lost_pilgrim|" + planet, 1, 24, 6));
        for (ServerPlayer p : List.of(a, b)) {
            p.setGameMode(GameType.CREATIVE);
            p.teleportTo(level, 0.5, 200, 0.5, 0, 0);
        }
        Adventures.forTestsSecond(server);
        var start = Adventures.forTestsRun(server, town, planet).orElseThrow();
        helper.assertTrue(start.goal() == 0 && !start.raised() && start.site().distManhattan(new BlockPos(0, start.site().getY(), 0)) > 60, "Landing there starts it, at a site away from the landing");
        BlockPos site = start.site(), end = start.end();
        hold(level, site, 32, true);
        hold(level, end, 32, true);
        for (ServerPlayer p : List.of(a, b)) p.teleportTo(level, 0.5, 200, 600.5, 0, 0); // out of its reach, or the game's own second puts the ruin up before the ground is looked at
        List<Map<BlockPos, BlockState>> was = new ArrayList<>();
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ready(level, site) && ready(level, end), "Waiting for the site's chunks")).thenExecute(() -> {
            was.add(ground(level, site));
            to(a, level, site);
            to(b, level, site);
            Adventures.forTestsSecond(server);
            var v = Adventures.forTestsRun(server, town, planet).orElseThrow();
            helper.assertTrue(v.raised() && v.goal() == 1 && !ground(level, site).equals(was.getFirst()), "Its stones stand, and being there is the first goal");
            Adventures.forTestsSecond(server);
            v = Adventures.forTestsRun(server, town, planet).orElseThrow();
            CreatureEntity friend = (CreatureEntity) level.getEntity(v.one());
            helper.assertTrue(friend != null, "The pilgrim is there");
            float health = friend.getHealth();
            friend.hurt(a.damageSources().playerAttack(a), 5);
            helper.assertTrue(friend.getHealth() == health, "A player can't hurt them");
            to(a, level, end);
            to(b, level, end);
            friend.teleportTo(end.getX() + 1.5, a.getY(), end.getZ() + 0.5);
            Adventures.forTestsSecond(server);
            helper.assertTrue(Adventures.forTestsRun(server, town, planet).isEmpty() && level.getEntity(friend.getUUID()) == null, "At the end of the way it is over, and they are gone");
            helper.assertTrue(Adventures.forTestsFinished(a, "primordia:lost_pilgrim") == 1 && Adventures.forTestsFinished(b, "primordia:lost_pilgrim") == 1, "It counts for both");
            helper.assertTrue(Jobs.forTestsProgress(a, town, giver).getFirst() == 1 && Jobs.forTestsProgress(b, town, giver).getFirst() == 1, "And either can hand the job in");
            to(a, level, site.offset(0, 60, 0));
            Adventures.forTestsSecond(server);
            helper.assertTrue(Adventures.forTestsGround(server, planet), "The ruin stands while somebody is by it");
            a.teleportTo(level, 0.5, 200, 0.5, 0, 0);
            b.teleportTo(level, 0.5, 200, 0.5, 0, 0);
            Adventures.forTestsSecond(server);
            helper.assertTrue(!Adventures.forTestsGround(server, planet) && ground(level, site).equals(was.getFirst()), "Then it is taken away, and the ground is as it was");
            y.cleanUp();
            finish(helper, level, site, end);
        }).thenWaitUntil(() -> closed(helper, level)).thenSucceed();
    }

    /** In a ship that came down: in by its door, the log from the helm, a blow that cracks it, and out to the light. Another party can't go in. */
    @GameTest(template = "floor", batch = "adventure_ship", timeoutTicks = PATIENCE)
    public static void theLogIsBroughtOutOfAShip(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetLevel level = planet(helper, "adventure-ship");
        ServerPlayer p = lands(helper, level), other = lands(helper, level);
        helper.assertTrue(Adventures.forTestsStart(p, p.getUUID(), "primordia:quiet_ship", ""), "There is room for it");
        helper.assertTrue(Adventures.forTestsStart(other, other.getUUID(), "primordia:quiet_ship", ""), "And for another party's");
        BlockPos site = run(p, level).site(), end = run(p, level).end();
        helper.assertTrue(Math.sqrt(site.distSqr(run(other, level).site())) > 190, "Each has a site of its own");
        hold(level, site, 32, true);
        hold(level, end, 32, true);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ready(level, site) && ready(level, end), "Waiting for the site's chunks")).thenExecute(() -> {
            to(p, level, site.offset(5, 0, 0));
            to(other, level, site.offset(5, 0, 0));
            Adventures.forTestsSecond(server);
            UUID wreck = run(p, level).wreck();
            helper.assertTrue(wreck != null && level.getEntity(wreck) != null && run(p, level).goal() == 0, "The ship lies there, and standing by it isn't being in it");
            helper.assertTrue(!Adventures.forTestsBoard(other, wreck), "Another party isn't let in");
            int hulk = level.getEntity(wreck).getId();
            for (boolean claim : new boolean[]{true, false}) helper.assertTrue(!dev.primordia.neoforge.voyage.Hulks.decide(p, hulk, claim) && level.getEntity(wreck) != null, "It is no hulk to claim or strip, even for its party");
            helper.assertTrue(Adventures.forTestsBoard(p, wreck) && Interiors.is(p.level()), "Its own party goes in on foot");
            Adventures.forTestsSecond(server);
            helper.assertTrue(run(p, level).goal() == 1, "Being inside is the first goal");
            var helm = Adventures.forTestsHelm(server, wreck).orElseThrow();
            p.teleportTo(helm.x, helm.y, helm.z);
            Adventures.forTestsSecond(server);
            helper.assertTrue(p.getUUID().equals(run(p, level).carrier()), "The log is taken up at the helm");
            helper.assertTrue(!run(p, level).foes().isEmpty(), "And something comes for it");
            p.setGameMode(GameType.SURVIVAL);
            p.hasChangedDimension(); // as its client would say: until then nothing hurts it
            for (int i = 0; i < 61; i++) p.tick();
            p.invulnerableTime = 0;
            p.hurt(p.damageSources().cactus(), 1);
            Adventures.forTestsSecond(server);
            helper.assertTrue(run(p, level).left() == 3, "A blow to its carrier cracks it");
            p.setGameMode(GameType.CREATIVE);
            Adventures.forTestsLeave(p);
            helper.assertTrue(p.level() == level, "Out by the door is back on the ground");
            Adventures.forTestsSecond(server);
            helper.assertTrue(p.getUUID().equals(run(p, level).carrier()), "Still with the log");
            to(p, level, end);
            Adventures.forTestsSecond(server);
            helper.assertTrue(Adventures.forTestsRun(server, p.getUUID(), level.recipe().id().dimension()).isEmpty() && Adventures.forTestsFinished(p, "primordia:quiet_ship") == 1, "At the light it is done");
            helper.assertTrue(level.getEntity(wreck) == null && Adventures.forTestsFinished(other, "primordia:quiet_ship") == 0, "The ship is gone, and nobody else is paid");
            finish(helper, level, site, end);
        }).thenWaitUntil(() -> closed(helper, level)).thenSucceed();
    }

    /** With colonies all round where ships land, a site is well clear of every one, or there is no room for it. */
    private static void offColonies(GameTestHelper helper, PlanetLevel level, ServerPlayer p) {
        MinecraftServer server = level.getServer();
        String planet = level.recipe().id().dimension();
        List<UUID> towns = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            UUID town = UUID.randomUUID();
            towns.add(town);
            double angle = i * Math.PI / 3;
            dev.primordia.neoforge.voyage.Voyage.Data.get(server).putOutpost(dev.primordia.core.voyage.Outpost.found(town, planet, planet, (int) (Math.cos(angle) * 130), 64, (int) (Math.sin(angle) * 130), 0));
        }
        if (Adventures.forTestsStart(p, p.getUUID(), "primordia:red_mother", "")) {
            BlockPos at = run(p, level).site();
            for (int i = 0; i < 6; i++)
                helper.assertTrue(Math.hypot(at.getX() - Math.cos(i * Math.PI / 3) * 130, at.getZ() - Math.sin(i * Math.PI / 3) * 130) >= 94, "It is clear of a colony's ground");
        }
        for (UUID town : towns) dev.primordia.neoforge.voyage.Outposts.forTestsForget(server, town);
        Adventures.forget(server, planet);
        helper.assertTrue(Adventures.forTestsRun(server, p.getUUID(), planet).isEmpty(), "A planet that is gone takes its adventures with it");
    }

    /** Whether something of the planet's own may stand on or hang from this block: it comes loose, and rightly drops, when the block goes. */
    private static boolean holdsPlant(PlanetLevel level, BlockPos at) {
        for (var d : net.minecraft.core.Direction.values()) {
            BlockPos beside = at.relative(d);
            BlockState s = level.getBlockState(beside);
            if (!s.isAir() && !s.isCollisionShapeFullBlock(level, beside) && !Adventures.forTestsOfRuin(level, beside)) return true;
        }
        return false;
    }

    /** A ruin's own blocks give nothing when they are broken; the planet's still do. */
    private static void minesNothing(GameTestHelper helper, PlanetLevel level, BlockPos site) {
        BlockPos ruin = null;
        for (BlockPos at : BlockPos.betweenClosed(site.offset(-12, 0, -12), site.offset(12, 8, 12)))
            if (Adventures.forTestsOfRuin(level, at) && !level.getBlockState(at).isAir() && !holdsPlant(level, at)) {
                ruin = at.immutable();
                break;
            }
        helper.assertTrue(ruin != null, "The ruin stands");
        var box = new net.minecraft.world.phys.AABB(site).inflate(20);
        int before = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box).size();
        BlockState was = level.getBlockState(ruin);
        level.destroyBlock(ruin, true);
        var dropped = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box);
        helper.assertTrue(level.getBlockState(ruin).isAir() && dropped.size() == before, "A ruin's block drops nothing: " + was + " at " + ruin + " left " + level.getBlockState(ruin)
                + " and " + dropped.stream().map(i -> i.getItem() + " at " + i.position()).toList() + ", from " + before);
        level.setBlock(ruin, net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState(), 3);
        level.destroyBlock(ruin, true);
        helper.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box).size() == before + 1, "What a player put there does");
    }

    /** A stone kept from what comes for it, then a beast with a name: its fall ends it. A captain's first time gives gear. */
    @GameTest(template = "floor", batch = "adventure_beast", timeoutTicks = PATIENCE)
    public static void redMotherIsCalledAndBeaten(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetLevel level = planet(helper, "adventure-beast");
        ServerPlayer p = lands(helper, level);
        offColonies(helper, level, p);
        helper.assertTrue(Adventures.forTestsStart(p, p.getUUID(), "primordia:red_mother", ""), "There is room for it");
        BlockPos site = run(p, level).site();
        hold(level, site, 32, true);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ready(level, site), "Waiting for the site's chunks")).thenExecute(() -> {
            to(p, level, site);
            Adventures.forTestsSecond(server);
            Adventures.forTestsSecond(server);
            minesNothing(helper, level, site);
            helper.assertTrue(run(p, level).goal() == 1 && run(p, level).foes().size() >= 2, "The first wave comes as the defence starts");
            CreatureEntity won = (CreatureEntity) run(p, level).foes().stream().map(level::getEntity).filter(java.util.Objects::nonNull).findFirst().orElseThrow();
            won.tame(p);
            for (int i = 0; i < 45 && run(p, level).goal() == 1; i++) {
                for (UUID f : run(p, level).foes()) if (level.getEntity(f) != null && level.getEntity(f) != won) level.getEntity(f).discard();
                Adventures.forTestsSecond(server);
            }
            helper.assertTrue(run(p, level).goal() == 2, "Held for 40 seconds, the next goal starts");
            helper.assertTrue(won.isAlive() && level.getEntity(won.getUUID()) == won, "One won over stays with who won it");
            won.discard();
            Adventures.forTestsSecond(server);
            CreatureEntity beast = (CreatureEntity) level.getEntity(run(p, level).one());
            helper.assertTrue(beast != null && beast.isAlpha() && beast.getCustomName().getString().equals("Red Mother"), "She has a name");
            beast.kill();
            Adventures.forTestsSecond(server);
            helper.assertTrue(Adventures.forTestsFinished(p, "primordia:red_mother") == 1, "Her fall ends it");
            helper.assertTrue(p.getInventory().items.stream().anyMatch(s -> dev.primordia.neoforge.voyage.CaptainGear.piece(s).filter(x -> x.kind() == dev.primordia.core.voyage.GearRules.Kind.JUMP_PACK && x.tier() == 1).isPresent()),
                    "The first time gives a jump pack");
            finish(helper, level, site);
        }).thenWaitUntil(() -> closed(helper, level)).thenSucceed();
    }

    /**
     * Three ways in: a strong body pushes the heavy door, the sluice of the flooded way is worked from inside, and the front's guard is
     * won over. Then the heart is handed to a pack member and brought out. When it is over the ground is as it was, water and all.
     */
    @GameTest(template = "floor", batch = "adventure_ways", timeoutTicks = PATIENCE)
    public static void threeWaysIntoARuin(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetLevel level = planet(helper, "adventure-ways");
        String planet = level.recipe().id().dimension();
        ServerPlayer p = lands(helper, level);
        helper.assertTrue(Adventures.forTestsStart(p, p.getUUID(), "primordia:glass_heart", ""), "There is room for it");
        SitePlan plan = new SitePlan(List.of(new SitePlan.Piece(Way.GUARDED, 0), new SitePlan.Piece(Way.DOOR, 0), new SitePlan.Piece(Way.FLOODED, 1)), 1);
        Adventures.forTestsPlan(server, p.getUUID(), planet, plan);
        BlockPos site = run(p, level).site(), end = run(p, level).end();
        hold(level, site, 32, true);
        hold(level, end, 32, true);
        p.teleportTo(level, 0.5, 200, 600.5, 0, 0);
        List<Map<BlockPos, BlockState>> was = new ArrayList<>();
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ready(level, site) && ready(level, end), "Waiting for the site's chunks")).thenExecute(() -> {
            was.add(wide(level, site));
            int[] door = plan.in(1, 14, 0), out = plan.mouth(1), by = plan.in(2, 5, 0);
            BlockPos shut = site.offset(plan.in(1, 12, 0)[0], 0, plan.in(1, 12, 0)[1]), pool = site.offset(plan.in(2, 9, 0)[0], -2, plan.in(2, 9, 0)[1]);
            p.teleportTo(level, site.getX() + out[0] + 0.5, site.getY(), site.getZ() + out[1] + 0.5, 0, 0);
            Adventures.forTestsSecond(server);
            helper.assertTrue(run(p, level).raised() && run(p, level).goal() == 0, "It stands, and being at its door isn't being in it");
            helper.assertTrue(!level.getBlockState(shut).isAir() && !level.getFluidState(pool).isEmpty(), "The door is shut and the other way is under water");
            CreatureEntity guard = (CreatureEntity) level.getEntity(Adventures.forTestsGuard(server, p.getUUID(), planet).orElseThrow());
            helper.assertTrue(guard != null, "Somebody keeps the front");
            p.teleportTo(level, site.getX() + door[0] + 0.5, site.getY(), site.getZ() + door[1] + 0.5, 0, 0);
            p.setShiftKeyDown(true);
            int pushed = 0;
            while (Adventures.forTestsOpen(server, p.getUUID(), planet) == 0 && pushed < 60) {
                Adventures.forTestsSecond(server);
                pushed++;
            }
            helper.assertTrue(pushed > 1 && pushed < 60 && level.getBlockState(shut).isAir(), "Pushed for " + pushed + " seconds, the door is open");
            helper.assertTrue(Adventures.learned(p, "door") == 1, "And that way is learnt");
            p.teleportTo(level, site.getX() + by[0] + 0.5, site.getY(), site.getZ() + by[1] + 0.5, 0, 0);
            Adventures.forTestsSecond(server);
            helper.assertTrue(run(p, level).goal() == 1, "Inside is the first goal");
            for (int i = 0; i < 3; i++) Adventures.forTestsSecond(server);
            p.setShiftKeyDown(false);
            helper.assertTrue(Adventures.forTestsOpen(server, p.getUUID(), planet) == 0b110, "The flooded way is opened from inside");
            guard.tame(p);
            Adventures.forTestsSecond(server);
            helper.assertTrue(Adventures.forTestsOpen(server, p.getUUID(), planet) == 0b111 && Adventures.learned(p, "green") == 1, "A guard won over lets everybody by");
            p.teleportTo(level, site.getX() + 0.5, site.getY(), site.getZ() + 0.5, 0, 0);
            Adventures.forTestsSecond(server);
            helper.assertTrue(p.getUUID().equals(run(p, level).carrier()) && !run(p, level).foes().isEmpty(), "The heart is taken up, and something comes");
            helper.assertTrue(Adventures.forTestsHand(p, guard) && guard.getUUID().equals(run(p, level).carrier()), "It is handed to a friend");
            to(p, level, end);
            guard.teleportTo(end.getX() + 1.5, p.getY(), end.getZ() + 0.5);
            Adventures.forTestsSecond(server);
            helper.assertTrue(Adventures.forTestsFinished(p, "primordia:glass_heart") == 1 && Adventures.learned(p, "blue") == 1, "At the light it is done, from hand to hand");
            guard.discard();
            p.teleportTo(level, 0.5, 200, 600.5, 0, 0);
            Adventures.forTestsSecond(server);
            helper.assertTrue(!Adventures.forTestsGround(server, planet), "The ruin is taken away");
            Map<BlockPos, BlockState> now = wide(level, site);
            for (var e : was.getFirst().entrySet()) helper.assertTrue(now.get(e.getKey()).equals(e.getValue()), "The ground is as it was at " + e.getKey() + ": " + e.getValue() + ", now " + now.get(e.getKey()));
            finish(helper, level, site, end);
        }).thenWaitUntil(() -> closed(helper, level)).thenSucceed();
    }

    /** What is kept is lifted, and hidden from a wave: the wave finds nothing to gnaw at, and the goal is met by wit. */
    @GameTest(template = "floor", batch = "adventure_hide", timeoutTicks = PATIENCE)
    public static void theLampIsHidden(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetLevel level = planet(helper, "adventure-hide");
        String planet = level.recipe().id().dimension();
        ServerPlayer p = lands(helper, level);
        helper.assertTrue(Adventures.forTestsStart(p, p.getUUID(), "primordia:cold_lamp", ""), "There is room for it");
        BlockPos site = run(p, level).site();
        hold(level, site, 32, true);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ready(level, site), "Waiting for the site's chunks")).thenExecute(() -> {
            SitePlan plan = Adventures.forTestsPlan(server, p.getUUID(), planet).orElseThrow();
            p.teleportTo(level, site.getX() + 0.5, site.getY(), site.getZ() + 0.5, 0, 0);
            Adventures.forTestsSecond(server); // it goes up round them
            p.teleportTo(level, site.getX() + 0.5, site.getY(), site.getZ() + 0.5, 0, 0);
            if (run(p, level).goal() == 0) Adventures.forTestsSecond(server);
            p.setShiftKeyDown(true);
            for (int i = 0; i < 3 && run(p, level).carrier() == null; i++) Adventures.forTestsSecond(server);
            p.setShiftKeyDown(false);
            helper.assertTrue(p.getUUID().equals(run(p, level).carrier()), "Keeping low at it takes it up");
            int[] hollow = plan.hollow(0);
            p.teleportTo(level, site.getX() + hollow[0] + 0.5, site.getY(), site.getZ() + hollow[1] + 0.5, 0, 0);
            Adventures.forTestsSecond(server);
            helper.assertTrue(run(p, level).carrier() == null, "In the hollow it is out of hand");
            int left = run(p, level).left();
            CreatureEntity foe = run(p, level).foes().stream().map(level::getEntity).filter(CreatureEntity.class::isInstance).map(CreatureEntity.class::cast).findFirst().orElseThrow();
            foe.teleportTo(site.getX() + 0.5, site.getY(), site.getZ() + 0.5);
            Adventures.forTestsSecond(server);
            helper.assertTrue(run(p, level).left() == left, "What comes to its stand finds nothing to gnaw at");
            double reach = 32;
            for (int i = 0; i < 3; i++) Adventures.roared(p, reach);
            for (int i = 0; i < 7; i++) Adventures.forTestsSecond(server);
            helper.assertTrue(level.getEntity(foe.getUUID()) == null, "And roared at, it runs and is gone");
            finish(helper, level, site);
        }).thenWaitUntil(() -> closed(helper, level)).thenSucceed();
    }

    private static Map<BlockPos, BlockState> wide(PlanetLevel level, BlockPos site) {
        Map<BlockPos, BlockState> out = new HashMap<>();
        for (BlockPos b : BlockPos.betweenClosed(site.offset(-22, -13, -22), site.offset(22, 24, 22))) out.put(b.immutable(), level.getBlockState(b));
        return out;
    }
}
