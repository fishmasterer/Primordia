package dev.primordia.neoforge.test;

import dev.primordia.neoforge.network.VoyageMomentPayload;
import dev.primordia.core.moment.RaidBeats;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.TestPlanets;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Threats;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.war.ColonyPosts;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.voyage.Climates;
import dev.primordia.neoforge.voyage.ColonyDesk;
import dev.primordia.neoforge.voyage.ColonyThreats;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.GloamRaids;
import dev.primordia.neoforge.voyage.Outposts;
import dev.primordia.neoforge.voyage.PostHints;
import dev.primordia.neoforge.voyage.SpaceGoals;
import dev.primordia.neoforge.voyage.Voids;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Soldiers of a garrison posted to a colony (docs/colonies.md, "Soldiers"). Each test has a town and a planet of its own. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PostGameTests {
    private PostGameTests() {}

    private static final Troop SECOND = Troop.all().stream().filter(t -> Squad.Rank.at(t.tier()) == Squad.Rank.GUARD && t.role().group() == Troop.Group.LINE).findFirst().orElseThrow();

    /** A town with a garrison, and its colony on a moon whose planet has one row of life. */
    private record Scene(GarrisonGameTests.Place at, PlanetRecipe moon, ServerLevel level, Outpost colony) {
        MinecraftServer server() {
            return at.p().server;
        }

        ColonyPosts.Post post() {
            return ColonyPosts.of(server(), colony);
        }

        int home() {
            return at.garrison().roster().size();
        }

        int spice() {
            return Empires.stored(server(), colony.town(), colony.key());
        }

        /** A dawn at the colony alone. */
        void dawn() {
            Outposts.forTestsDawn(server(), Outposts.at(server(), colony.dim(), new BlockPos(colony.x(), colony.y(), colony.z())).orElseThrow(), 1);
        }

        boolean act(String act, Squad s, int n) {
            return ColonyDesk.act(at.p(), new BlockPos(colony.x(), colony.y(), colony.z()), act, s.id() + ":" + n);
        }

        void end(GameTestHelper helper) {
            BlockPos back = helper.absolutePos(new BlockPos(1, 2, 1));
            at.p().teleportTo(helper.getLevel(), back.getX(), back.getY(), back.getZ(), 0, 0);
            Outposts.forTestsForget(server(), colony.town());
            Climates.forTestsForget(server(), moon.id().dimension());
            RuntimePlanets.drop(server(), moon.id());
        }
    }

    private static Scene scene(GameTestHelper helper, String name, long seed) {
        GarrisonGameTests.Place at = GarrisonGameTests.place(helper, name, 0, 4);
        MinecraftServer server = at.p().server;
        PlanetRecipe moon = TestPlanets.moon(new PlanetId("gametest-" + name.toLowerCase(java.util.Locale.ROOT), 0), seed);
        ServerLevel level = RuntimePlanets.make(server, moon);
        String id = moon.id().dimension();
        Outpost o = Outpost.found(at.town().id(), id, id, 0, 100, 0, 1);
        Voyage.Data.get(server).putOutpost(o);
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) level.setChunkForced(x, z, true);
        BlockPos.betweenClosed(-8, 99, -8, 8, 99, 8).forEach(b -> level.setBlockAndUpdate(b, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()));
        BlockPos.betweenClosed(-8, 100, -8, 8, 106, 8).forEach(b -> level.setBlockAndUpdate(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));
        level.setBlockAndUpdate(new BlockPos(0, 100, 0), Outposts.OUTPOST.get().defaultBlockState());
        at.p().teleportTo(level, 2.5, 100, 0.5, 0, 0);
        return new Scene(at, moon, level, o);
    }

    /** Sent soldiers leave the garrison at once, are there at the next dawn, count once wherever they are, and come home the same way. */
    @GameTest(template = "floor", batch = "colony_posts", timeoutTicks = 400)
    public static void soldiersGoToAColonyAndBack(GameTestHelper helper) {
        Scene s = scene(helper, "Farpost", 71);
        try {
            Squad men = s.at.serve(20, GarrisonGameTests.FOOT);
            int own = Garrisons.ownTroops(s.server(), s.colony.town());
            helper.assertTrue(own == 20, "Twenty of the town's own: " + own);
            helper.assertTrue(s.act("post", men, 5) && s.home() == 15 && s.post().coming().size() == 5 && s.post().here().isEmpty(), "Five set out");
            helper.assertTrue(Garrisons.ownTroops(s.server(), s.colony.town()) == own, "and still count as the town's");
            helper.assertTrue(s.act("recall", men, 2) || s.act("recall", s.post().coming().stacks().getFirst(), 2), "Two are called back before they leave");
            helper.assertTrue(s.home() == 17 && s.post().coming().size() == 3, "and are home at once: " + s.home());
            s.dawn();
            helper.assertTrue(s.post().here().size() == 3 && s.post().coming().isEmpty(), "Three are there at dawn");
            Squad home = s.at.stack(0);
            helper.assertTrue(s.act("post", home, 17) && s.post().coming().size() == 9 && s.home() == 8, "No more than twelve, those on the way among them");
            helper.assertFalse(s.act("post", s.at.stack(0), 1), "The colony is full");
            helper.assertTrue(ColonyPosts.forTestsReload(s.server(), s.colony).equals(s.post()), "It is all saved");
            s.dawn();
            helper.assertTrue(s.act("recall", s.post().here().stacks().getFirst(), 4) && s.post().leaving().size() == 4 && s.home() == 8, "Four leave for home");
            s.dawn();
            helper.assertTrue(s.home() == 12 && s.post().here().size() == 8 && s.post().leaving().isEmpty(), "and are there at dawn: " + s.home());
            helper.assertTrue(Garrisons.ownTroops(s.server(), s.colony.town()) == own, "Nobody was lost or counted twice");
            var tab = ColonyDesk.screen(s.at.p(), s.colony).getCompound("Soldiers");
            helper.assertTrue(tab.getBoolean("May") && tab.getList("Here", 10).size() == 1 && tab.getList("Garrison", 10).size() == 1 && tab.getInt("Eats") == 24, "The screen shows them: " + tab);
            helper.assertTrue(tab.getList("Here", 10).getCompound(0).contains("Body"), "and what they look like");
            helper.assertTrue(ColonyDesk.screen(s.at.p(), s.colony).getInt("Defence") == ColonyThreats.forTestsTurrets(s.server(), s.colony), "with the Defence a raid would meet");
            BlockPos desk = new BlockPos(0, 100, 0);
            var bag = s.at.p().getInventory();
            bag.clearContent();
            bag.setItem(3, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ROTTEN_FLESH, 5));
            bag.setItem(4, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE, 5));
            helper.assertFalse(ColonyDesk.act(s.at.p(), desk, "food", ""), "Nothing in the bag is plain food");
            int had = s.post().food();
            bag.setItem(5, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 2));
            helper.assertTrue(ColonyDesk.act(s.at.p(), desk, "food", "") && s.post().food() > had && bag.getItem(5).isEmpty() && bag.getItem(3).getCount() == 5, "Bread is handed in, and nothing else");

            ServerPlayer stranger = TestPlayers.mock(helper);
            stranger.teleportTo(s.level, 2.5, 100, 0.5, 0, 0);
            helper.assertFalse(ColonyDesk.act(stranger, new BlockPos(0, 100, 0), "recall", s.post().here().stacks().getFirst().id() + ":1"), "Nobody else's to order");

            helper.assertTrue(s.act("post", s.at.stack(0), 2), "Two more set out");
            s.level.setBlockAndUpdate(new BlockPos(0, 100, 0), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            helper.assertTrue(s.home() == 20 && s.post().empty(), "The colony is gone: all of them are home, " + s.home());
        } finally {
            s.end(helper);
        }
        helper.succeed();
    }

    /** They eat what the colony has: its food, then its spice, and never the town's; with neither they go hungry; and nothing at all while the town is away. */
    @GameTest(template = "floor", batch = "colony_posts", timeoutTicks = 400)
    public static void aColonyFeedsItsSoldiers(GameTestHelper helper) {
        Scene s = scene(helper, "Larderby", 72);
        MinecraftServer server = s.server();
        ServerPlayer p = s.at.p();
        try {
            s.at.serve(4, GarrisonGameTests.FOOT);
            int grows = ColonyDesk.screen(p, s.colony).getCompound("Soldiers").getInt("Grows"), rows = grows / 6;
            ColonyPosts.forTestsPut(server, s.colony, s.at.garrison().roster(), 0);
            Garrisons.forTestsPut(server, s.colony.town(), Roster.NONE);
            Empires.forTestsStored(server, s.colony, 50);
            int town = dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(s.colony.town()).orElseThrow().food();

            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD, 12));
            var hit = new net.minecraft.world.phys.BlockHitResult(new net.minecraft.world.phys.Vec3(0.5, 100.5, 0.5), net.minecraft.core.Direction.UP, new BlockPos(0, 100, 0), false);
            p.gameMode.useItemOn(p, s.level, p.getMainHandItem(), net.minecraft.world.InteractionHand.MAIN_HAND, hit);
            helper.assertTrue(s.post().food() == 60 && p.getMainHandItem().getCount() == 2, "Ten loaves fill the store of 64: " + s.post().food() + ", " + p.getMainHandItem().getCount());
            int had = s.spice();
            s.dawn();
            helper.assertTrue(s.post().food() == Math.min(64, 60 + grows - 12) && s.spice() >= had, "Four eat 12: " + s.post().food());

            ColonyPosts.forTestsPut(server, s.colony, s.post().here(), 0);
            Empires.forTestsStored(server, s.colony, 50);
            s.dawn();
            int cost = (Math.max(0, 12 - grows) + 5) / 6;
            helper.assertTrue(s.post().hungry() == 0 && s.spice() == 50 - cost, "Spice buys the rest, " + cost + " for " + rows + " rows: " + s.spice());
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(s.colony.town()).orElseThrow().food() == town, "The town pays nothing");

            if (grows < 12) {
                Roster fed = s.post().here();
                for (int i = 1; i <= 3; i++) {
                    ColonyPosts.forTestsPut(server, s.colony, i == 1 ? fed : s.post().here(), 0);
                    Empires.forTestsStored(server, s.colony, 0);
                    s.dawn();
                    helper.assertTrue(s.post().hungry() == 1 && s.post().here().size() == 4, "No food and no spice: hungry, and nobody leaves");
                }
            }
            // The whole town away: nobody eats, nobody is hungry.
            Outpost lone = Outpost.found(UUID.randomUUID(), s.colony.planet(), s.colony.dim(), 300, 100, 0, 1);
            Voyage.Data.get(server).putOutpost(lone);
            ColonyPosts.forTestsPut(server, lone, s.post().here(), 0);
            Empires.forTestsStored(server, lone, 9);
            for (int i = 0; i < 5; i++) Outposts.forTestsDawn(server, Voyage.Data.get(server).outposts(lone.town()).get(lone.key()), 1);
            var away = ColonyPosts.of(server, lone);
            helper.assertTrue(away.hungry() == 0 && away.here().size() == 4 && Empires.stored(server, lone.town(), lone.key()) >= 9, "Five dawns with nobody on: " + away);
            Climates.forTestsStrike(server, lone, Threats.Kind.RAID);
            helper.assertTrue(ColonyPosts.of(server, lone).here().fit(0) == 4, "and no raid hurts them");
            Outposts.forTestsForget(server, lone.town());
            helper.assertTrue(ColonyPosts.of(server, lone).empty(), "A colony of no town keeps nobody");
        } finally {
            s.end(helper);
        }
        helper.succeed();
    }

    /** Where nobody comes, four of the second tier hold as well as a Watchtower and eight save every spice; some are hurt. */
    @GameTest(template = "floor", batch = "colony_posts", timeoutTicks = 400)
    public static void postedSoldiersSettleARaid(GameTestHelper helper) {
        Scene s = scene(helper, "Holdfast", 73);
        MinecraftServer server = s.server();
        try {
            s.at.serve(8, SECOND);
            Roster eight = s.at.garrison().roster();
            int none = ColonyThreats.forTestsTurrets(server, s.colony);
            ColonyPosts.forTestsPut(server, s.colony, eight.take(eight.stacks().getFirst().id(), 4, 0).left(), 0);
            helper.assertTrue(ColonyThreats.forTestsTurrets(server, s.colony) == none + 1, "Four are one Watchtower more");
            ColonyPosts.forTestsPut(server, s.colony, eight, 0);
            helper.assertTrue(ColonyThreats.forTestsTurrets(server, s.colony) == none + 2, "Eight are two");
            // The player is at home without a ship: online, but nobody can come.
            BlockPos back = helper.absolutePos(new BlockPos(1, 2, 1));
            s.at.p().teleportTo(helper.getLevel(), back.getX(), back.getY(), back.getZ(), 0, 0);
            Empires.forTestsStored(server, s.colony, 60);
            GarrisonGameTests.fate(0, () -> Climates.forTestsStrike(server, s.colony, Threats.Kind.RAID));
            helper.assertTrue(!ColonyThreats.forTestsWaiting(s.colony) && s.spice() >= 60, "The raid took nothing: " + s.spice());
            helper.assertTrue(s.post().here().size() == 8, "Nobody died, by this test's luck: " + s.post().here().size());
        } finally {
            s.end(helper);
        }
        helper.succeed();
    }

    /** The Gloam are held by three with soldiers among them, take half from less, and a raid beaten in person counts, once a day. */
    @GameTest(template = "floor", batch = "colony_posts", timeoutTicks = 1200)
    public static void aGloamRaidIsHeldOrBeaten(GameTestHelper helper) {
        Scene s = scene(helper, "Duskholm", 79);
        MinecraftServer server = s.server();
        ServerPlayer p = s.at.p();
        UUID town = s.colony.town();
        var difficulty = server.getWorldData().getDifficulty();
        server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
        s.at.serve(12, SECOND);
        Roster twelve = s.at.garrison().roster();
        Garrisons.forTestsPut(server, town, Roster.NONE);
        Runnable end = () -> {
            server.setDifficulty(difficulty, true);
            GloamRaids.forget(server, town);
            SpaceGoals.forTestsForget(server, town);
            s.end(helper);
        };
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(s.level.isPositionEntityTicking(new BlockPos(0, 100, 0)), "The colony is loaded")).thenExecute(() -> {
            try {
                BlockPos back = helper.absolutePos(new BlockPos(1, 2, 1));
                p.teleportTo(helper.getLevel(), back.getX(), back.getY(), back.getZ(), 0, 0);
                ColonyPosts.forTestsPut(server, s.colony, twelve, 60);
                Empires.forTestsStored(server, s.colony, 60);
                GarrisonGameTests.fate(0, () -> Climates.forTestsStrike(server, s.colony, Threats.Kind.GLOAM));
                helper.assertTrue(!ColonyThreats.forTestsWaiting(s.colony) && s.spice() >= 60, "Twelve hold the colony, and nobody is called: " + s.spice());
                helper.assertTrue(GloamRaids.forTestsLog(server, town).wins() == 0, "Held is not beaten");
                ColonyPosts.forTestsPut(server, s.colony, Roster.NONE, 0);
                Empires.forTestsStored(server, s.colony, 60);
                Climates.forTestsSet(server, s.colony.planet(), 50, 50, 1);
                Outposts.add(server, s.colony, new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.DEPOT, dev.primordia.core.civ.CityPlan.plots(dev.primordia.core.voyage.ColonyRules.RINGS).get(0), UUID.randomUUID(), true));
                java.util.function.Supplier<dev.primordia.core.voyage.DepotRules.State> depot = () -> dev.primordia.neoforge.voyage.Depots.state(server, Voyage.Data.get(server).outposts(town).get(s.colony.key()));
                helper.assertTrue(depot.get() == dev.primordia.core.voyage.DepotRules.State.OPEN, "A Depot stands there: " + depot.get());
                Climates.forTestsStrike(server, s.colony, Threats.Kind.GLOAM);
                helper.assertTrue(s.spice() < 60, "With nobody it takes some: " + s.spice());
                helper.assertTrue(depot.get() == dev.primordia.core.voyage.DepotRules.State.SHUT, "And shuts the Depot: " + depot.get());

                GloamRaids.forTestsCall(server, s.colony, 5);
                helper.assertTrue(Journals.get(p).extras().isUnread("page:" + GloamRaids.PAGE) && PostHints.goal(p).isPresent() && GloamRaids.forTestsLog(server, town).day() == 5, "The first one called brings the page and a line");
                // The dawn it was called for: it comes to a town at war that is far enough along, and to no other.
                Empires.forTestsStored(server, s.colony, 60);
                // The day after the last raid, which is always calm: later an ordinary raid could be rolled for the colony.
                ColonyThreats.forTestsDawn(server, s.colony, Voyage.Data.get(server).outposts(town).get(s.colony.key()).threat() + 1);
                helper.assertTrue(GloamRaids.forTestsLog(server, town).colony().isEmpty(), "A town at its first goals is left alone, and the call is dropped");
                SpaceGoals.forTestsBeat(server, town, dev.primordia.core.voyage.Beats.Beat.EMPIRE);
                GloamRaids.forTestsCall(server, s.colony, 21);
                ColonyThreats.forTestsDawn(server, s.colony, 20);
                helper.assertTrue(!GloamRaids.forTestsLog(server, town).colony().isEmpty() && s.spice() == 60, "The day before nothing else comes");
                ColonyThreats.forTestsDawn(server, s.colony, 21);
                helper.assertTrue(GloamRaids.forTestsLog(server, town).colony().isEmpty() && s.spice() < 60, "On its day it comes: " + s.spice());
                p.teleportTo(s.level, 2.5, 100, 0.5, 0, 0);
                for (int raid = 0; raid < 2; raid++) {
                    int told = raids(p).size();
                    Climates.forTestsStrike(server, s.colony, Threats.Kind.GLOAM);
                    ColonyThreats.forTestsSecond(server);
                    var party = ColonyThreats.forTestsParty(s.colony);
                    helper.assertTrue(party.stream().anyMatch(c -> ((Voids.CorsairEntity) c).kind() == dev.primordia.core.voyage.fight.ShipKind.INTERCEPTOR), "An interceptor comes with them: " + party);
                    for (int i = 0; i < 40 && ColonyThreats.forTestsWaiting(s.colony); i++) {
                        ColonyThreats.forTestsParty(s.colony).forEach(c -> { if (c.isAlive()) c.kill(); });
                        ColonyThreats.forTestsSecond(server);
                    }
                    var seen = raids(p).subList(told, raids(p).size());
                    helper.assertTrue(seen.get(0).level() == RaidBeats.Phase.COMES.ordinal() && seen.get(seen.size() - 1).level() == RaidBeats.Phase.WON.ordinal()
                            && seen.stream().filter(m -> m.level() == RaidBeats.Phase.COMES.ordinal()).count() == 1 && !seen.get(seen.size() - 1).extra().getString("Theirs").isEmpty() && seen.stream().noneMatch(VoyageMomentPayload::takesView),
                            "Whoever is there sees the dark come once, and the thief fall: " + seen);
                    helper.assertTrue(!ColonyThreats.forTestsWaiting(s.colony) && GloamRaids.forTestsLog(server, town).wins() == 1, "Beaten, and one counts a day: " + GloamRaids.forTestsLog(server, town));
                }
                helper.assertTrue(GloamRaids.forTestsRising(server, town, 3) == 3, "One win thins nothing");
            } catch (RuntimeException | Error e) {
                end.run();
                throw e;
            }
        }).thenExecute(end).thenSucceed();
    }

    private static List<VoyageMomentPayload> raids(ServerPlayer p) {
        return dev.primordia.neoforge.voyage.VoyageMoments.forTestsSent(p).stream().filter(m -> m.what() == dev.primordia.core.moment.VoyageBeats.Kind.RAID).toList();
    }

    /** With somebody there they stand by the Outpost block, shoot at the raid, and those who fall are hurt after it. */
    @GameTest(template = "floor", batch = "colony_posts", timeoutTicks = 1200)
    public static void postedSoldiersFightBesideYou(GameTestHelper helper) {
        Scene s = scene(helper, "Standfast", 74);
        MinecraftServer server = s.server();
        var difficulty = server.getWorldData().getDifficulty();
        server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
        s.at.serve(6, SECOND);
        ColonyPosts.forTestsPut(server, s.colony, s.at.garrison().roster(), 60);
        Garrisons.forTestsPut(server, s.colony.town(), Roster.NONE);
        Runnable end = () -> {
            server.setDifficulty(difficulty, true);
            s.end(helper);
        };
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(s.level.isPositionEntityTicking(new BlockPos(0, 100, 0)), "The colony is loaded")).thenExecute(() -> {
            try {
                ColonyThreats.forTestsSecond(server);
                List<CreatureEntity> men = ColonyPosts.standing(s.colony);
                helper.assertTrue(men.size() == 6 && men.stream().allMatch(c -> c.position().distanceTo(new net.minecraft.world.phys.Vec3(0.5, 100, 0.5)) < 10), "Six stand by the block: " + men.size());
                Climates.forTestsStrike(server, s.colony, Threats.Kind.RAID);
                ColonyThreats.forTestsSecond(server);
                List<? extends LivingEntity> raid = ColonyThreats.forTestsParty(s.colony);
                helper.assertTrue(!raid.isEmpty(), "The raid came");
                Voids.CorsairEntity first = (Voids.CorsairEntity) raid.getFirst();
                first.moveTo(4, 108, 4);
                float whole = first.getHealth() + first.shieldPool(), left = whole;
                for (int i = 0; i < 2 && left == whole; i++) {
                    ColonyThreats.forTestsSecond(server);
                    left = first.getHealth() + first.shieldPool();
                }
                helper.assertTrue(left < whole, "They shoot at it, hull and shield: " + left + " of " + whole);
                helper.assertFalse(s.act("recall", s.post().here().stacks().getFirst(), 1), "Nobody leaves in the middle of it");

                ColonyPosts.standing(s.colony).stream().limit(2).toList().forEach(c -> c.hurt(s.level.damageSources().genericKill(), 10_000));
                ColonyThreats.forTestsSecond(server);
                helper.assertTrue(ColonyPosts.standing(s.colony).size() == 4, "Two fell and nobody takes their place: " + ColonyPosts.standing(s.colony).size());
                GarrisonGameTests.fate(0, () -> {
                    for (int i = 0; i < 40 && ColonyThreats.forTestsWaiting(s.colony); i++) {
                        ColonyThreats.forTestsParty(s.colony).forEach(c -> { if (c.isAlive()) c.kill(); });
                        ColonyThreats.forTestsSecond(server);
                    }
                });
                helper.assertFalse(ColonyThreats.forTestsWaiting(s.colony), "The raid is over");
                Roster after = s.post().here();
                helper.assertTrue(after.size() == 6 && after.fit(s.at.day()) <= 4, "The two are hurt, by this test's luck: " + after.fit(s.at.day()) + " of " + after.size());
                ColonyThreats.forTestsSecond(server);
                helper.assertTrue(ColonyPosts.standing(s.colony).size() == after.fit(s.at.day()), "The hurt don't stand there");
            } catch (RuntimeException | Error e) {
                end.run();
                throw e;
            }
        }).thenExecute(end).thenSucceed();
    }

    /** It is brought in once, when there is something to guard and somebody to send, and the tracker's line goes when they are sent. */
    @GameTest(template = "floor", batch = "colony_posts", timeoutTicks = 400)
    public static void soldiersAreIntroducedOnce(GameTestHelper helper) {
        Scene s = scene(helper, "Newsham", 75);
        ServerPlayer p = s.at.p();
        try {
            s.dawn();
            helper.assertTrue(!Journals.get(p).hasLearned("page:" + PostHints.PAGE) && PostHints.goal(p).isEmpty(), "Nobody to send yet");
            Squad men = s.at.serve(3, GarrisonGameTests.FOOT);
            Voyage.Data.get(s.server()).putOutpost(s.colony.struck(1));
            s.dawn();
            helper.assertTrue(Journals.get(p).hasLearned("page:" + PostHints.PAGE) && Journals.get(p).extras().isUnread("page:" + PostHints.PAGE) && PostHints.goal(p).isPresent(), "The page is new and the tracker has a line");
            helper.assertTrue(s.act("post", men, 1) && PostHints.goal(p).isEmpty(), "One is sent, and the line goes");
        } finally {
            s.end(helper);
        }
        helper.succeed();
    }

    /** A colony's Works builds a saved design by the next dawn; it hauls, stays the town's, and never leaves its planet. */
    @GameTest(template = "floor", batch = "colony_posts", timeoutTicks = 1200)
    public static void aColonyBuildsAVehicleThatHauls(GameTestHelper helper) {
        Scene s = scene(helper, "Haulmoor", 76);
        MinecraftServer server = s.server();
        ServerPlayer p = s.at.p();
        BlockPos block = new BlockPos(0, 100, 0);
        var fleet = dev.primordia.neoforge.civ.vehicle.VehicleSavedData.get(server);
        try {
            var design = dev.primordia.core.civ.vehicle.VehicleDesign.starter(dev.primordia.neoforge.civ.vehicle.Vehicles.speciesLooks(p)).withName("Dust hauler");
            var saved = fleet.keep(p.getUUID(), dev.primordia.neoforge.civ.vehicle.VehicleSavedData.entry(design, "", p.getUUID(), 1)).orElseThrow();
            helper.assertFalse(ColonyDesk.act(p, block, "build", saved.id().toString()), "No Works, no vehicle");
            var plot = dev.primordia.core.civ.CityPlan.plots(dev.primordia.core.voyage.ColonyRules.RINGS).getFirst();
            Voyage.Data.get(server).putOutpost(s.colony.add(new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.WORKSHOP, plot, UUID.randomUUID(), true)));
            s.at.fund(100_000);
            helper.assertFalse(ColonyDesk.act(p, block, "build", saved.id().toString()), "Nothing to build it from");
            s.level.setBlockAndUpdate(new BlockPos(3, 100, 3), net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState());
            var barrel = (net.minecraft.world.Container) s.level.getBlockEntity(new BlockPos(3, 100, 3));
            int slot = 0;
            for (var e : dev.primordia.core.civ.vehicle.VehicleRules.cost(design).entrySet())
                for (int left = e.getValue(); left > 0; left -= 64) barrel.setItem(slot++, new ItemStack(dev.primordia.neoforge.civ.vehicle.Vehicles.representative(e.getKey()), Math.min(64, left)));
            helper.assertTrue(ColonyDesk.act(p, block, "build", saved.id().toString()), "The Works begins it");
            helper.assertTrue(barrel.isEmpty() && dev.primordia.neoforge.money.Money.fund(server, s.colony.town()) < 100_000, "paid from the barrel and the fund");
            helper.assertFalse(ColonyDesk.act(p, block, "build", saved.id().toString()), "One at a time");
            helper.assertTrue(dev.primordia.neoforge.civ.vehicle.ColonyVehicles.forTestsSaved(server), "Saved while it is built");
            helper.assertTrue(PostHints.goal(p).isEmpty(), "Nothing asks for what is under way");
            s.dawn();
            helper.assertTrue(Journals.get(p).hasLearned("page:" + PostHints.VEHICLES), "It is brought in once there is a Works");
        } catch (RuntimeException | Error e) {
            s.end(helper);
            throw e;
        }
        helper.startSequence().thenWaitUntil(() -> {
            Outposts.forTestsTick(server);
            helper.assertTrue(fleet.fleet(s.colony.town()).size() == 1, "It stands at the colony");
        }).thenExecute(() -> {
            try {
                UUID id = fleet.fleet(s.colony.town()).keySet().iterator().next();
                var v = (dev.primordia.neoforge.civ.vehicle.VehicleEntity) s.level.getEntity(id);
                helper.assertTrue(v != null && s.colony.town().equals(v.town()) && v.holdSlots() > 0, "The town's, with a hold");
                var tab = ColonyDesk.screen(p, s.colony).getCompound("Vehicles");
                int brings = tab.getList("Here", 10).getCompound(0).getInt("Brings");
                helper.assertTrue(dev.primordia.core.civ.vehicle.VehicleDesign.decode(tab.getList("Here", 10).getCompound(0).getString("Design")).isPresent(), "and what it looks like");
                helper.assertTrue(brings > 0 && tab.getInt("Spice") == (tab.getInt("Vents") > 0 ? Math.min(brings, Outposts.forTestsSpice(server, s.colony) / 2) : 0), "The tab says what it brings: " + tab);
                Empires.forTestsStored(server, s.colony, 0);
                int dug = s.spice();
                s.dawn();
                helper.assertTrue(s.spice() - dug == tab.getInt("Spice"), "Spice in the store: " + s.spice());
                int star = dev.primordia.neoforge.voyage.StarWars.star(server, s.colony.planet());
                long day = dev.primordia.neoforge.clock.WorldClock.day(server);
                dev.primordia.neoforge.voyage.StarWars.forTestsWon(server, s.colony.town(), star, day);
                int half = ColonyDesk.screen(p, s.colony).getCompound("Vehicles").getInt("Spice");
                dev.primordia.neoforge.voyage.StarWars.forTestsWon(server, s.colony.town(), star, day - 100);
                helper.assertTrue(half == dev.primordia.core.voyage.fight.StarWar.half(tab.getInt("Spice")) && ColonyDesk.screen(p, s.colony).getCompound("Vehicles").getInt("Spice") == tab.getInt("Spice"), "Half of it at a star just won, for a while: " + half);
                helper.assertTrue(ColonyDesk.act(p, block, "haul", id.toString()) && ColonyDesk.screen(p, s.colony).getCompound("Vehicles").getInt("Spice") == 0, "Sent for minerals instead");
                helper.assertTrue(dev.primordia.neoforge.civ.vehicle.ColonyVehicles.forTestsSaved(server), "Saved");
                v.discard();
                fleet.removeVehicle(s.colony.town(), id);
                helper.assertTrue(ColonyDesk.screen(p, s.colony).getCompound("Vehicles").getList("Here", 10).isEmpty(), "Gone, it hauls nothing");
            } finally {
                s.end(helper);
            }
        }).thenSucceed();
    }

    /** Flat ground round the colony, a finished Works, and a vehicle ready to be stood before it. */
    private static void yard(Scene s, dev.primordia.core.civ.vehicle.VehicleDesign design) {
        BlockPos.betweenClosed(-40, 99, -40, 40, 99, 40).forEach(b -> s.level.setBlock(b, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2));
        BlockPos.betweenClosed(-40, 100, -40, 40, 108, 40).forEach(b -> {
            if (!s.level.getBlockState(b).isAir() && !(b.getX() == 0 && b.getZ() == 0)) s.level.setBlock(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        });
        var plot = dev.primordia.core.civ.CityPlan.plots(dev.primordia.core.voyage.ColonyRules.RINGS).getFirst();
        Voyage.Data.get(s.server()).putOutpost(s.colony.add(new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.WORKSHOP, plot, UUID.randomUUID(), true)));
        dev.primordia.neoforge.civ.vehicle.ColonyVehicles.forTestsReady(s.server(), s.colony, design);
    }

    private static dev.primordia.neoforge.civ.vehicle.VehicleEntity vehicle(Scene s) {
        return dev.primordia.neoforge.civ.vehicle.VehicleSavedData.get(s.server()).fleet(s.colony.town()).keySet().stream()
                .map(id -> s.level.getEntity(id) instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity v ? v : null).filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    /** With somebody near, a colonist drives a hauler out and back; with nobody near it is parked before the Works. */
    @GameTest(template = "floor", batch = "colony_posts", timeoutTicks = 2400)
    public static void aHaulerIsSeenDriving(GameTestHelper helper) {
        Scene s = scene(helper, "Wheelwick", 77);
        MinecraftServer server = s.server();
        yard(s, dev.primordia.core.civ.vehicle.VehicleDesign.starter(dev.primordia.neoforge.civ.vehicle.Vehicles.speciesLooks(s.at.p())));
        double[] far = new double[3];
        helper.onEachTick(() -> {
            if (helper.getTick() % 20 == 0 && far[2] == 0) Outposts.forTestsTick(server);
        });
        helper.startSequence().thenWaitUntil(() -> {
            var v = vehicle(s);
            helper.assertTrue(v != null && dev.primordia.neoforge.civ.vehicle.ColonyVehicles.forTestsOut(v, false), "A colonist is at the helm");
            helper.assertTrue(v.getFirstPassenger() instanceof CreatureEntity c && Voyage.Data.get(server).outposts(s.colony.town()).get(s.colony.key()).colonists().contains(c.getUUID()), "One of the colony's");
            far[0] = Math.max(far[0], Math.hypot(v.getX(), v.getZ()));
            helper.assertTrue(far[0] > 24, "It drives out: " + far[0]);
        }).thenWaitUntil(() -> {
            var v = vehicle(s);
            helper.assertTrue(Math.hypot(v.getX(), v.getZ()) < far[0] - 8, "It comes back: " + v.position());
        }).thenExecute(() -> {
            BlockPos back = helper.absolutePos(new BlockPos(1, 2, 1));
            s.at.p().teleportTo(helper.getLevel(), back.getX(), back.getY(), back.getZ(), 0, 0);
            Outposts.forTestsTick(server);
            var v = vehicle(s);
            try {
                helper.assertTrue(v.getPassengers().isEmpty() && Math.hypot(v.getX(), v.getZ()) < 40, "Nobody near: parked with nobody aboard at " + v.position());
            } finally {
                far[2] = 1;
                s.end(helper);
            }
        }).thenSucceed();
    }

    /** A war vehicle counts as a Turret, and drives out with a colonist at the helm when a raid comes. */
    @GameTest(template = "floor", batch = "colony_posts", timeoutTicks = 2400)
    public static void aWarVehicleMeetsARaid(GameTestHelper helper) {
        Scene s = scene(helper, "Boltham", 78);
        MinecraftServer server = s.server();
        var difficulty = server.getWorldData().getDifficulty();
        server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
        int none = ColonyThreats.forTestsTurrets(server, s.colony);
        var looks = dev.primordia.neoforge.civ.vehicle.Vehicles.speciesLooks(s.at.p());
        yard(s, dev.primordia.core.civ.vehicle.VehicleDesign.of("Thrower", dev.primordia.core.civ.vehicle.VehiclePart.CART,
                List.of(dev.primordia.core.civ.vehicle.VehiclePart.WHEELS, dev.primordia.core.civ.vehicle.VehiclePart.BOLT_THROWER), looks));
        helper.startSequence().thenWaitUntil(() -> {
            Outposts.forTestsTick(server);
            helper.assertTrue(vehicle(s) != null && !Voyage.Data.get(server).outposts(s.colony.town()).get(s.colony.key()).colonists().isEmpty(), "It stands there, and somebody to drive it");
        }).thenExecute(() -> {
            helper.assertTrue(ColonyThreats.forTestsTurrets(server, s.colony) == none + 1, "It is one Turret more");
            Climates.forTestsStrike(server, s.colony, Threats.Kind.RAID);
            ColonyThreats.forTestsSecond(server);
            helper.assertTrue(!ColonyThreats.forTestsParty(s.colony).isEmpty(), "The raid came");
        }).thenWaitUntil(() -> {
            var v = vehicle(s);
            // Kept overhead and whole, so that only the seat is waited for.
            for (LivingEntity c : ColonyThreats.forTestsParty(s.colony)) if (c.isAlive()) c.moveTo(20, 110, 20);
            if (helper.getTick() % 20 == 0) ColonyThreats.forTestsSecond(server);
            helper.assertTrue(dev.primordia.neoforge.civ.vehicle.ColonyVehicles.forTestsOut(v, true), "A colonist drives it at a raider");
        }).thenExecute(() -> {
            try {
                Voids.CorsairEntity first = (Voids.CorsairEntity) ColonyThreats.forTestsParty(s.colony).stream().filter(LivingEntity::isAlive).findFirst().orElseThrow();
                float whole = first.getHealth() + first.shieldPool(), left = whole;
                for (int i = 0; i < 2 && left == whole; i++) {
                    first.moveTo(vehicle(s).getX() + 4, 106, vehicle(s).getZ());
                    ColonyThreats.forTestsSecond(server);
                    left = first.getHealth() + first.shieldPool();
                }
                helper.assertTrue(left < whole, "It shoots: " + left + " of " + whole);
            } finally {
                server.setDifficulty(difficulty, true);
                s.end(helper);
            }
        }).thenSucceed();
    }
}
