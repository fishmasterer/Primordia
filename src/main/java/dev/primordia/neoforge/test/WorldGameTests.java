package dev.primordia.neoforge.test;

import dev.primordia.api.event.ClaimEvent;
import dev.primordia.api.event.WorldClockEvent;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.claim.ClaimMap;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.claim.Relation;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.ClaimData;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.ClockData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.team.Teams;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/** 0.12.0 world services: land claims, the world clock and the add-on events. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class WorldGameTests {
    private WorldGameTests() {}

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        return p;
    }

    /** A player's building order skips blocks on land that player may not build on, and builds on their own. */
    @GameTest(template = "floor", batch = "world")
    public static void buildersRespectClaims(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerPlayer owner = player(helper), stranger = player(helper);
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        ChunkRef here = Claims.chunk(Level.OVERWORLD, at);
        Claims.map(server).forceUnclaim(here);
        Claims.claim(server, here, Claimant.player(owner.getUUID()), 0, owner.getUUID());
        var strangers = new dev.primordia.core.work.WorkOrder(UUID.randomUUID(), dev.primordia.core.ownership.Owner.player(stranger.getUUID()), "",
                "minecraft:overworld", at.getX(), at.getY(), at.getZ(), 0, true);
        var owners = new dev.primordia.core.work.WorkOrder(UUID.randomUUID(), dev.primordia.core.ownership.Owner.player(owner.getUUID()), "",
                "minecraft:overworld", at.getX(), at.getY(), at.getZ(), 0, true);
        helper.assertFalse(dev.primordia.neoforge.work.Building.claimAllows(helper.getLevel(), strangers, at, false), "A stranger's builder may not build here");
        helper.assertFalse(dev.primordia.neoforge.work.Building.claimAllows(helper.getLevel(), strangers, at, true), "Nor clear blocks");
        helper.assertTrue(dev.primordia.neoforge.work.Building.claimAllows(helper.getLevel(), owners, at, false), "The owner's builder may");
        Claims.map(server).forceUnclaim(here);
        helper.assertTrue(dev.primordia.neoforge.work.Building.claimAllows(helper.getLevel(), strangers, at, false), "Unclaimed land is open");
        helper.succeed();
    }

    /** Outsiders can't break blocks on someone's land; the owner and (for a team claim) members can. */
    @GameTest(template = "floor", batch = "world")
    public static void claimedLandIsProtected(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerPlayer owner = player(helper), stranger = player(helper);
        BlockPos stone = helper.absolutePos(new BlockPos(2, 1, 2));
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.STONE);
        ChunkRef here = Claims.chunk(Level.OVERWORLD, stone);
        Claims.map(server).forceUnclaim(here);
        helper.assertTrue(Claims.claim(server, here, Claimant.player(owner.getUUID()), 0, owner.getUUID()) == ClaimMap.Result.CLAIMED, "Claimed");
        helper.assertTrue(Claims.ownerAt(server, Level.OVERWORLD, stone).orElseThrow().equals(Claimant.player(owner.getUUID())), "Owner recorded");
        helper.assertFalse(Claims.may(stranger, Level.OVERWORLD, stone, ClaimAction.BREAK), "A stranger may not break");
        helper.assertTrue(Claims.may(owner, Level.OVERWORLD, stone, ClaimAction.BREAK), "The owner may");
        // The real break path is refused too.
        helper.assertFalse(stranger.gameMode.destroyBlock(stone), "Stranger's break is cancelled");
        helper.assertBlockPresent(Blocks.STONE, new BlockPos(2, 1, 2));
        helper.assertTrue(owner.gameMode.destroyBlock(stone), "Owner's break goes through");

        // A team's land: members may build, everyone else is an outsider.
        UUID team = UUID.randomUUID(), mate = UUID.randomUUID();
        Teams.roster(server).restore(team, List.of(owner.getUUID(), mate));
        Claims.map(server).forceUnclaim(here);
        Claims.claim(server, here, Claimant.team(team), 0, owner.getUUID());
        helper.assertTrue(Claims.relation(server, owner.getUUID(), Claimant.team(team)) == Relation.MEMBER, "Team member");
        helper.assertTrue(Claims.may(owner, Level.OVERWORLD, stone, ClaimAction.PLACE), "Members may place");
        helper.assertFalse(Claims.may(stranger, Level.OVERWORLD, stone, ClaimAction.PLACE), "Outsiders may not");
        Claims.releaseAll(server, Claimant.team(team));
        Teams.roster(server).leave(owner.getUUID());
        Teams.roster(server).leave(mate);
        helper.assertTrue(Claims.ownerAt(server, Level.OVERWORLD, stone).isEmpty(), "Released");
        helper.succeed();
    }

    /**
     * A teammate builds in a teammate's civilization (playtest 22 Dec): on the leader's own land and their city's,
     * they may break, place and use items; strangers still may not, and the teammate can't unclaim the land.
     */
    @GameTest(template = "floor", batch = "world")
    public static void teammatesBuildInTheirTeamsCities(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerPlayer leader = player(helper), mate = player(helper), stranger = player(helper);
        BlockPos stone = helper.absolutePos(new BlockPos(2, 1, 2));
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.STONE);
        ChunkRef here = Claims.chunk(Level.OVERWORLD, stone);
        UUID team = UUID.randomUUID();
        Teams.roster(server).restore(team, List.of(leader.getUUID(), mate.getUUID()));
        var city = new dev.primordia.core.ownership.Settlement(UUID.randomUUID(), "Teamtown", UUID.randomUUID(),
                java.util.Optional.of(leader.getUUID()), "minecraft:overworld", stone.getX(), stone.getY(), stone.getZ());
        dev.primordia.neoforge.ownership.OwnershipData.get(server).putSettlement(city);
        Claimant[] lands = {Claimant.player(leader.getUUID()), new Claimant(Claimant.SETTLEMENT, city.id())};
        // A rival tribe that another test left near here would keep its camp's ground to itself: gone for this one tick.
        var rivals = dev.primordia.neoforge.tribe.RivalSavedData.get(server);
        var camps = rivals.all().stream().filter(dev.primordia.core.tribe.RivalTribe::placed).toList();
        camps.forEach(r -> rivals.remove(r.id()));
        try {
            for (Claimant land : lands) {
                Claims.map(server).forceUnclaim(here);
                Claims.claim(server, here, land, 0, leader.getUUID());
                String k = land.kind();
                helper.assertTrue(Claims.relation(server, mate.getUUID(), land) == Relation.ALLY, "A teammate stays an ally (" + k + ")");
                for (ClaimAction a : List.of(ClaimAction.BREAK, ClaimAction.PLACE, ClaimAction.USE, ClaimAction.OPEN_CONTAINERS)) {
                    helper.assertTrue(Claims.may(mate, Level.OVERWORLD, stone, a), "A teammate may " + a + " (" + k + ")");
                    helper.assertFalse(Claims.may(stranger, Level.OVERWORLD, stone, a), "A stranger may not " + a + " (" + k + ")");
                }
            }
            // The real break path goes through for the teammate.
            helper.assertFalse(stranger.gameMode.destroyBlock(stone), "Stranger's break is cancelled");
            helper.assertTrue(mate.gameMode.destroyBlock(stone), "Teammate's break goes through");
            // Leaving the team ends it.
            Teams.roster(server).leave(mate.getUUID());
            helper.assertFalse(Claims.may(mate, Level.OVERWORLD, stone, ClaimAction.PLACE), "An ex-teammate may not build");
        } finally {
            camps.forEach(rivals::put);
            Claims.map(server).forceUnclaim(here);
            Teams.roster(server).leave(leader.getUUID());
            Teams.roster(server).leave(mate.getUUID());
        }
        helper.succeed();
    }

    /** The relations ledger feeds claims: war shuts even open land, an alliance makes an ally. */
    @GameTest(template = "floor", batch = "world")
    public static void warAndAlliancesReachClaims(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        UUID owner = UUID.randomUUID(), enemy = UUID.randomUUID(), friend = UUID.randomUUID();
        Claimant land = Claimant.player(owner);
        ChunkRef c = new ChunkRef("minecraft:overworld", 900_011, -900_011);
        Claims.map(server).forceUnclaim(c);
        Claims.claim(server, c, land, 0, null);
        Claims.setPolicy(server, land, dev.primordia.core.claim.ClaimPolicy.DEFAULT.with(Relation.OUTSIDER, ClaimAction.USE, true));
        var ownerSide = dev.primordia.core.faction.Side.player(owner);
        dev.primordia.neoforge.faction.Relations.setStance(server, dev.primordia.core.faction.Side.player(enemy), ownerSide, dev.primordia.core.faction.Stance.WAR);
        dev.primordia.neoforge.faction.Relations.change(server, dev.primordia.core.faction.Side.player(friend), ownerSide, 100);
        var allied = dev.primordia.neoforge.faction.Relations.setStance(server, dev.primordia.core.faction.Side.player(friend), ownerSide, dev.primordia.core.faction.Stance.ALLIED);
        helper.assertTrue(Claims.may(server, UUID.randomUUID(), c, ClaimAction.USE), "Open to outsiders");
        helper.assertTrue(Claims.relation(server, enemy, land) == Relation.HOSTILE, "War makes them hostile");
        helper.assertFalse(Claims.may(server, enemy, c, ClaimAction.USE), "Enemies are shut out");
        helper.assertTrue(Claims.relation(server, friend, land) == Relation.ALLY, "Alliance makes an ally: " + allied);
        helper.assertTrue(Claims.may(server, friend, c, ClaimAction.USE) && !Claims.may(server, friend, c, ClaimAction.OPEN_CONTAINERS)
                && !Claims.may(server, friend, c, ClaimAction.BREAK), "Allies use doors, not chests");
        Claims.setPolicy(server, land, Claims.map(server).policy(land).alliesOpenContainers(true));
        helper.assertTrue(Claims.may(server, friend, c, ClaimAction.OPEN_CONTAINERS) && !Claims.may(server, friend, c, ClaimAction.BREAK),
                "Unless the owner opens them");
        Claims.releaseAll(server, land);
        helper.succeed();
    }

    /** Explosions don't break claimed blocks, unless the owner set them off; wild land still blows up. */
    @GameTest(template = "floor", batch = "world_explosion")
    public static void explosionsSpareClaimedLand(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        BlockPos abs = helper.absolutePos(rel);
        ChunkRef here = Claims.chunk(Level.OVERWORLD, abs);
        ServerPlayer owner = player(helper);
        Claims.map(server).forceUnclaim(here);
        Claims.claim(server, here, Claimant.player(owner.getUUID()), 0, owner.getUUID());

        helper.setBlock(rel, Blocks.STONE);
        level.explode(null, abs.getX() + 0.5, abs.getY() + 1.5, abs.getZ() + 0.5, 3f, Level.ExplosionInteraction.TNT);
        helper.assertBlockPresent(Blocks.STONE, rel);

        helper.setBlock(rel, Blocks.STONE);
        var tnt = new net.minecraft.world.entity.item.PrimedTnt(level, abs.getX() + 0.5, abs.getY() + 1, abs.getZ() + 0.5, owner);
        level.explode(tnt, abs.getX() + 0.5, abs.getY() + 1.5, abs.getZ() + 0.5, 3f, Level.ExplosionInteraction.TNT);
        helper.assertBlockNotPresent(Blocks.STONE, rel);

        Claims.unclaim(server, here, Claimant.player(owner.getUUID()));
        helper.setBlock(rel, Blocks.STONE);
        level.explode(null, abs.getX() + 0.5, abs.getY() + 1.5, abs.getZ() + 0.5, 3f, Level.ExplosionInteraction.TNT);
        helper.assertBlockNotPresent(Blocks.STONE, rel);
        helper.succeed();
    }

    /** The claim map answers for chunks nobody has loaded. */
    @GameTest(template = "floor", batch = "world")
    public static void claimsAnswerForUnloadedChunks(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerPlayer stranger = player(helper);
        BlockPos far = new BlockPos(29_000_000 - 64, 64, -29_000_000 + 64);
        helper.assertFalse(helper.getLevel().hasChunkAt(far), "The chunk isn't loaded");
        Claimant owner = Claimant.player(UUID.randomUUID()); // an offline player
        ChunkRef c = Claims.chunk(Level.OVERWORLD, far);
        Claims.map(server).forceUnclaim(c);
        Claims.claim(server, c, owner, 0, null);
        helper.assertTrue(Claims.ownerAt(server, Level.OVERWORLD, far).orElseThrow().equals(owner), "Owner known while unloaded");
        helper.assertFalse(Claims.may(stranger, Level.OVERWORLD, far, ClaimAction.OPEN_CONTAINERS), "And protected");
        helper.assertTrue(Claims.may(stranger, Level.NETHER, far, ClaimAction.OPEN_CONTAINERS), "Other dimensions are separate");
        helper.assertFalse(helper.getLevel().hasChunkAt(far), "Still not loaded");
        Claims.unclaim(server, c, owner);
        helper.succeed();
    }

    /** Claims and policies survive saving, with the version stamped. */
    @GameTest(template = "floor", batch = "world")
    public static void claimsSaveAndLoad(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ClaimData d = new ClaimData();
        Claimant a = Claimant.player(UUID.randomUUID());
        Claimant s = new Claimant(Claimant.SETTLEMENT, UUID.randomUUID());
        d.map().claim(new ChunkRef("minecraft:overworld", -5, 7), a, 0);
        d.map().claim(new ChunkRef("minecraft:overworld", 1_000_000, -1_000_000), a, 0);
        d.map().claim(new ChunkRef("minecraft:the_nether", 0, 0), s, 0);
        d.map().setPolicy(s, d.map().policy(s).with(Relation.OUTSIDER, ClaimAction.USE, true));
        CompoundTag saved = d.save(new CompoundTag(), server.registryAccess());
        helper.assertTrue(saved.getInt(Versioned.TAG) == dev.primordia.neoforge.save.SaveFormats.CLAIMS.current(), "Version stamped");
        ClaimData back = ClaimData.FACTORY.deserializer().apply(saved, server.registryAccess());
        helper.assertTrue(back.map().total() == 3 && back.map().count(a) == 2, "All chunks back");
        helper.assertTrue(back.map().ownerAt(new ChunkRef("minecraft:overworld", 1_000_000, -1_000_000)).orElseThrow().equals(a), "Far chunk back");
        helper.assertTrue(back.map().policy(s).outsiders().equals(Set.of(ClaimAction.USE)), "Policy back");
        helper.succeed();
    }

    private static final UUID REFUSED = UUID.fromString("00000000-0000-0000-0000-00000000dead");
    private static final UUID KEYHOLDER = UUID.fromString("00000000-0000-0000-0000-0000000000ee");
    private static boolean claimListeners;

    /** Add-ons can refuse a claim and overrule a check. */
    @GameTest(template = "floor", batch = "world")
    public static void claimEventsLetAddOnsDecide(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        if (!claimListeners) {
            claimListeners = true;
            NeoForge.EVENT_BUS.addListener((ClaimEvent.Claim e) -> { if (e.getOwner().id().equals(REFUSED)) e.setCanceled(true); });
            NeoForge.EVENT_BUS.addListener((ClaimEvent.Check e) -> { if (e.getPlayer().equals(KEYHOLDER)) e.setAllowed(true); });
        }
        ChunkRef c = new ChunkRef("minecraft:overworld", 900_001, 900_001);
        Claims.map(server).forceUnclaim(c);
        helper.assertTrue(Claims.claim(server, c, Claimant.player(REFUSED), 0, null) == ClaimMap.Result.TAKEN
                && !Claims.map(server).isClaimed(c), "A cancelled claim isn't made");
        Claims.claim(server, c, Claimant.player(UUID.randomUUID()), 0, null);
        helper.assertFalse(Claims.may(server, UUID.randomUUID(), c, ClaimAction.BREAK), "Strangers are refused");
        helper.assertTrue(Claims.may(server, KEYHOLDER, c, ClaimAction.BREAK), "A listener can let someone in");
        Claims.map(server).forceUnclaim(c);
        helper.succeed();
    }

    private static final ResourceLocation TEST_JOB = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "test_job");
    private static final ResourceLocation WATCHED_JOB = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "test_watched_job");
    private static final AtomicInteger handled = new AtomicInteger(), handledWatched = new AtomicInteger();
    private static boolean clockListeners;

    /** Saved jobs run their kind's handler when due, survive saving, and can be taken over by a listener. */
    @GameTest(template = "floor", batch = "world")
    public static void clockJobsRunAndSurviveSaving(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        if (!clockListeners) {
            clockListeners = true;
            WorldClock.handle(TEST_JOB, (s, job) -> handled.addAndGet(job.payload().getInt("n")));
            WorldClock.handle(WATCHED_JOB, (s, job) -> handledWatched.incrementAndGet());
            NeoForge.EVENT_BUS.addListener((WorldClockEvent.JobDue e) -> { if (e.getKind().equals(WATCHED_JOB)) e.setHandled(); });
        }
        handled.set(0);
        handledWatched.set(0);
        CompoundTag data = new CompoundTag();
        data.putInt("n", 3);
        WorldClock.schedule(server, TEST_JOB, "later", 1_000_000, data);
        WorldClock.schedule(server, TEST_JOB, "now", 0, data);
        WorldClock.schedule(server, WATCHED_JOB, "now", 0, new CompoundTag());
        helper.assertTrue(WorldClock.remaining(server, TEST_JOB, "later") > 999_000, "Countdown readable");

        CompoundTag saved = ClockData.get(server).save(new CompoundTag(), server.registryAccess());
        ClockData back = ClockData.FACTORY.deserializer().apply(saved, server.registryAccess());
        CompoundTag again = back.save(new CompoundTag(), server.registryAccess());
        helper.assertTrue(again.getList("Jobs", 10).size() >= 3 && again.equals(saved), "Jobs round-trip");

        WorldClock.runDueJobsForTest(server);
        helper.assertTrue(handled.get() == 3, "Due job ran once with its data: " + handled.get());
        helper.assertTrue(handledWatched.get() == 0, "A listener that handles a job stops its handler");
        helper.assertTrue(WorldClock.find(server, TEST_JOB, "now").isEmpty() && WorldClock.find(server, TEST_JOB, "later").isPresent(), "Only due jobs ran");
        helper.assertTrue(WorldClock.cancel(server, TEST_JOB, "later") && WorldClock.remaining(server, TEST_JOB, "later") == -1, "Cancelled");
        helper.succeed();
    }

    /** One cooldown store, against the world tick. */
    @GameTest(template = "floor", batch = "world")
    public static void sharedCooldowns(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        UUID who = UUID.randomUUID();
        helper.assertTrue(WorldClock.tryCooldown(server, "test_cooldown", who, 200), "Ready at first");
        helper.assertFalse(WorldClock.tryCooldown(server, "test_cooldown", who, 200), "Then waiting");
        helper.assertTrue(WorldClock.cooldownLeft(server, "test_cooldown", who) > 190, "Time left");
        WorldClock.cooldowns().clearWho(who);
        helper.assertTrue(WorldClock.cooldownLeft(server, "test_cooldown", who) == 0, "Cleared");
        helper.succeed();
    }
}
