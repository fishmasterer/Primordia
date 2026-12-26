package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.influence.InfluenceRules;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.civ.influence.Festivals;
import dev.primordia.neoforge.civ.influence.Influence;
import dev.primordia.neoforge.civ.influence.InfluenceData;
import dev.primordia.neoforge.civ.influence.Visitors;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import net.minecraft.server.MinecraftServer;
import dev.primordia.core.civ.TownFounding;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownHallBlock;
import dev.primordia.neoforge.civ.TownHallBlockEntity;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.ownership.OwnershipData;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The Influence route in the world: landmarks pull, visitors carry loyalty home, and a Song wins a Grand Festival. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class InfluenceGameTests {
    private InfluenceGameTests() {}

    private static final BlockPos TOTEM = new BlockPos(4, 1, 4), HALL = new BlockPos(2, 1, 2);

    /** A chief in the tribe stage with a tribe of {@code members} on its 5x5 land. The tribe stage is not finished yet. */
    private static Tribe chief(GameTestHelper helper, ServerPlayer p) {
        for (int x = 0; x < 7; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 7; z++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(3, 1, 3)));
        NestBlock.hatch(p);
        EvolutionData d = Evolution.get(p).addDna(DnaRewards.nextLevelDna(DnaRewards.MAX_LEVEL - 1));
        Evolution.set(p, d.withGoals(d.goals().withApexDealt()));
        Stages.checkCreatureGoal(p);
        Stages.enter(p, Stage.TRIBE);

        var server = p.server;
        var dim = helper.getLevel().dimension();
        BlockPos totem = helper.absolutePos(TOTEM);
        // Other tests' claims can land near as the test grid shifts; free the town-sized land first.
        for (int dx = -64; dx <= 64; dx += 16) for (int dz = -64; dz <= 64; dz += 16) {
            BlockPos b = totem.offset(dx, 0, dz);
            Claims.ownerAt(server, dim, b).ifPresent(o -> Claims.unclaim(server, Claims.chunk(dim, b), o));
        }
        String dimId = dim.location().toString();
        Tribe t = Tribe.found(UUID.randomUUID(), p.getUUID(), "Oak Tribe", new Tribe.Totem(dimId, totem.getX(), totem.getY(), totem.getZ()),
                new ChiefCopy(null, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 0, 0, 0);
        t = new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), t.food(), t.members(), t.dens(), t.larders(),
                TribeRules.HUTS_TO_GROW_CLAIM, t.freeHatched(), t.nextFreeHatch(), t.starvingDays(), t.foundedDay(), t.joinCounter());
        TribeSavedData.get(server).put(t);
        OwnershipData.get(server).putSettlement(new dev.primordia.core.ownership.Settlement(t.id(), t.name(), t.id(), Optional.of(p.getUUID()),
                dimId, totem.getX(), totem.getY(), totem.getZ()));
        Claimant land = new Claimant(Claimant.SETTLEMENT, t.id());
        for (ChunkRef c : TribeRules.claimChunks(dimId, totem.getX(), totem.getZ(), t.claimRadius())) Claims.claim(server, c, land, 0, p.getUUID());
        return t;
    }

    private static TownHallBlockEntity hall(GameTestHelper helper, ServerPlayer p) {
        helper.setBlock(HALL, Primordia.TOWN_HALL.get().defaultBlockState());
        TownHallBlockEntity h = (TownHallBlockEntity) helper.getBlockEntity(HALL);
        h.setPlacer(p.getUUID());
        return h;
    }

    private static void cleanUp(GameTestHelper helper, Tribe t) {
        SaveCorpusWriter.snapshot(helper.getLevel().getServer()); // no-op unless writing the save corpus
        var server = helper.getLevel().getServer();
        Claims.releaseAll(server, new Claimant(Claimant.SETTLEMENT, t.id()));
        TribeSavedData.get(server).remove(t.id());
        TownSavedData.get(server).remove(t.id());
        var rivals = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        // Test towns' rings go too, so no test city is ever laid over the test grid.
        for (UUID city : rivals.atlas(t.id())) dev.primordia.neoforge.civ.rival.RivalCityWorld.forget(server, city);
        rivals.forgetTown(t.id());
    }

    /** A founded town with a ring, its nearest city met, and a finished Temple and Granary on the first plots. */
    private static Town town(GameTestHelper helper, ServerPlayer p, dev.primordia.core.civ.TownStyle style) {
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        town = new Town(town.id(), town.leader(), town.name(), town.hall(), style, town.citizensAtFounding(), town.foundedDay(), town.level());
        TownSavedData.get(p.server).put(town);
        RivalCities.ensureRing(p.server, town);
        var plots = dev.primordia.core.civ.CityPlan.plots(2);
        TownSavedData.get(p.server).addBuilding(town.id(), new TownBuilding.Placed(TownBuilding.TEMPLE, plots.get(0), UUID.randomUUID(), true));
        TownSavedData.get(p.server).addBuilding(town.id(), new TownBuilding.Placed(TownBuilding.GRANARY, plots.get(1), UUID.randomUUID(), true));
        return town;
    }

    private static RivalCity nearest(MinecraftServer server, Town town) {
        var data = RivalCityData.get(server);
        RivalCity best = null;
        for (UUID id : data.atlas(town.id())) {
            var c = data.get(id).orElseThrow();
            if (best == null || c.distanceTo(town.hall().x(), town.hall().z()) < best.distanceTo(town.hall().x(), town.hall().z())) best = c;
        }
        return best;
    }

    private static void meet(ServerPlayer p, RivalCity c) {
        Vec3 home = p.position();
        p.moveTo(c.x() + 0.5, 80, c.z() + 0.5);
        var data = RivalCityData.get(p.server);
        data.put(c.at(c.x(), 79, c.z())); // it stands: nobody is met on bare ground
        RivalCities.meet(p);
        data.put(data.get(c.id()).orElseThrow().at(c.x(), c.y(), c.z()));
        p.moveTo(home);
    }

    @GameTest(template = "floor", batch = "influence_visitors", timeoutTicks = 200)
    public static void landmarksPullAndVisitorsCarryLoyaltyHome(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Town town = town(helper, p, dev.primordia.core.civ.TownStyle.MERCANTILE);
        var server = p.server;
        RivalCity c = nearest(server, town);
        meet(p, c);
        var data = RivalCityData.get(server);
        var renown = Influence.renown(server, town);
        helper.assertTrue(renown.landmarks() == 1 && renown.total() > 0, "The Temple is a landmark: " + renown.lines());

        int before = data.existing(c.id(), town.id()).orElseThrow().footing();
        Influence.day(server, town);
        var s = data.existing(c.id(), town.id()).orElseThrow();
        helper.assertTrue(s.footing() > before, "The landmark pulls the nearest city: " + before + " to " + s.footing());
        helper.assertTrue(s.events().stream().anyMatch(e -> e.what().equals(LoyaltySource.MONUMENT.words)), "Logged as the landmark's pull");
        helper.assertTrue(Visitors.queued(town.id()) > 0, "Cities in range send visitors");

        // A visitor arrives; a player can't hurt it; it eats, sees the Temple and is greeted.
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) helper.getLevel().getChunk((hall.getX() >> 4) + dx, (hall.getZ() >> 4) + dz);
        var v = Visitors.arrive(helper.getLevel(), town, c, helper.getLevel().getGameTime());
        helper.assertTrue(v != null && Visitors.isVisitor(v), "A visitor of the city's species arrives: species "
                + dev.primordia.neoforge.species.SpeciesRegistry.get(server).find(c.species()).isPresent() + ", city at " + c.x() + "," + c.z() + " hall " + hall);
        float hp = v.getHealth();
        v.hurt(helper.getLevel().damageSources().playerAttack(p), 2);
        var walk = Visitors.walk(v).orElseThrow();
        helper.assertTrue(v.getHealth() == hp && !walk.hurt, "Visitors are protected from players");
        walk.ate = true;
        walk.saw = true;
        walk.greeted = true;
        int mid = data.existing(c.id(), town.id()).orElseThrow().footing();
        Visitors.leave(server, town, v, walk);
        var after = data.existing(c.id(), town.id()).orElseThrow();
        helper.assertTrue(after.footing() > mid && after.progress(Influence.ROUTE, Influence.IMPRESSED) == 1,
                "An impressed visitor carries loyalty home: " + mid + " to " + after.footing());
        helper.assertTrue(v.isRemoved(), "And goes home");

        // A second one is hurt by something else: no loyalty.
        var v2 = Visitors.arrive(helper.getLevel(), town, c, helper.getLevel().getGameTime());
        v2.hurt(helper.getLevel().damageSources().generic(), 1);
        var w2 = Visitors.walk(v2).orElseThrow();
        w2.ate = true;
        w2.saw = true;
        helper.assertTrue(w2.hurt, "Other harm spoils a visit");
        Visitors.leave(server, town, v2, w2);
        helper.assertTrue(data.existing(c.id(), town.id()).orElseThrow().footing() == after.footing(), "A hurt visitor brings nothing");

        cleanUp(helper, tribe);
        InfluenceData.get(server).forget(town.id());
        helper.succeed();
    }

    /** The "Other towns" menu: a met city is a card with buttons, and Invite works from it without a chat line. */
    @GameTest(template = "floor", batch = "influence_festival", timeoutTicks = 200)
    public static void theTownsMenuInvitesACityToTheNextFestival(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        chief(helper, p);
        Town town = town(helper, p, dev.primordia.core.civ.TownStyle.HEARTHBOUND);
        var server = p.server;
        RivalCity c = nearest(server, town);
        meet(p, c);
        String id = c.id().toString();
        var menu = dev.primordia.neoforge.civ.TownsMenu.view(p, id).orElseThrow();
        var card = menu.entries().stream().filter(e -> e.id().equals(id)).findFirst().orElseThrow();
        helper.assertTrue(card.city() && card.name().equals(c.name()) && menu.focus().equals(id), "The met city has a card, selected");
        var invite = card.actions().stream().filter(a -> a.id().equals(dev.primordia.neoforge.civ.TownsMenu.INVITE)).findFirst().orElseThrow();
        helper.assertTrue(invite.enabled() && card.actions().stream().noneMatch(a -> a.label().startsWith("Open trade route")),
                "Invite can be pressed, and routes are left to the market keeper");

        // The payload survives the wire.
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.network.OpenTownsPayload.STREAM_CODEC.encode(buf, menu);
        helper.assertTrue(dev.primordia.neoforge.network.OpenTownsPayload.STREAM_CODEC.decode(buf).equals(menu), "The menu round-trips");

        helper.assertTrue(dev.primordia.neoforge.civ.TownsMenu.act(p, id, dev.primordia.neoforge.civ.TownsMenu.INVITE), "Invited from the menu");
        helper.assertTrue(Influence.guests(server, town.id()).contains(c.id()), "It is a guest of honour");
        card = dev.primordia.neoforge.civ.TownsMenu.view(p, id).orElseThrow().entries().stream().filter(e -> e.id().equals(id)).findFirst().orElseThrow();
        helper.assertTrue(card.state().equals("Guest of honour")
                && card.actions().stream().anyMatch(a -> a.id().equals(dev.primordia.neoforge.civ.TownsMenu.UNINVITE)), "The card says so and offers to withdraw");
        helper.assertTrue(dev.primordia.neoforge.civ.TownsMenu.act(p, id, dev.primordia.neoforge.civ.TownsMenu.UNINVITE)
                && Influence.guests(server, town.id()).isEmpty(), "Withdrawn from the menu");
        helper.assertFalse(dev.primordia.neoforge.civ.TownsMenu.act(p, java.util.UUID.randomUUID().toString(), dev.primordia.neoforge.civ.TownsMenu.INVITE),
                "A city never met can't be invited");
        InfluenceData.get(server).forget(town.id());
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "influence_festival", timeoutTicks = 200)
    public static void aSongWithTheEnvoyAsOnlyGuestWinsAGrandFestival(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Town town = town(helper, p, dev.primordia.core.civ.TownStyle.HEARTHBOUND);
        var server = p.server;
        RivalCity c = nearest(server, town);
        meet(p, c);
        var data = RivalCityData.get(server);

        // The stage: a lectern at the Temple's centre, the host beside it.
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        var plot = TownSavedData.get(server).buildings(town.id()).get(0).plot();
        BlockPos stage = dev.primordia.neoforge.civ.TownBuildings.origin(hall, plot, town.hall().y());
        helper.getLevel().setBlockAndUpdate(stage, Blocks.LECTERN.defaultBlockState());
        helper.getLevel().setBlockAndUpdate(stage.below(), Blocks.STONE.defaultBlockState());
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (dx != 0 || dz != 0) {
            helper.getLevel().setBlockAndUpdate(stage.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            helper.getLevel().setBlockAndUpdate(stage.offset(dx, 0, dz), Blocks.AIR.defaultBlockState());
        }
        p.moveTo(stage.getX() + 1.5, stage.getY(), stage.getZ() + 0.5);
        helper.assertTrue(Festivals.stages(server, town).contains(stage), "The lectern is the stage");

        // The envoy: loyalty 80, guest of honour twice before, its only guest now.
        RivalCities.setBar(server, c.id(), town.id(), dev.primordia.core.civ.rival.Bar.SWAY, 80, "test");
        RivalCities.putProgress(server, c.id(), town.id(), Influence.ROUTE, Influence.HONOURED, 2);
        Influence.day(server, town);
        helper.assertTrue(RivalCities.progress(server, c.id(), town.id(), Influence.ROUTE, Influence.ENVOY) > 0, "It sends an envoy");
        InfluenceData.get(server).put(town.id(), InfluenceData.get(server).plan(town.id()).withGuests(java.util.List.of(c.id())));

        var s = Festivals.start(p, InfluenceRules.Kind.SONG, true).orElseThrow();
        helper.assertTrue(s.free && s.grand != null && s.grand.equals(c.id()) && s.asks.size() == InfluenceRules.ASKS,
                "A free Hearthbound Song, and it is the Grand Festival");
        helper.assertTrue(Festivals.start(p, InfluenceRules.Kind.FEAST, true).isEmpty(), "One festival at a time");
        for (int i = 0; i < 2000 && Festivals.running(town.id()).isPresent(); i++) {
            Festivals.advance(server, s, 5);
            s.currentAsk().ifPresent(d -> Festivals.answer(helper.getLevel(), s, d, 4));
        }
        helper.assertTrue(Festivals.running(town.id()).isEmpty() && s.hits == InfluenceRules.ASKS && s.stars() == 3,
                "Every ask answered: three stars (" + s.hits + ")");
        var after = data.existing(c.id(), town.id()).orElseThrow();
        helper.assertTrue(after.holds() && after.held().orElseThrow().kind() == HeldKind.KINDRED, "It joins as Kindred that night");
        helper.assertTrue(after.progress(Influence.ROUTE, Influence.HONOURED) == 3, "Honoured a third time");
        boolean banner = false;
        for (BlockPos b : BlockPos.betweenClosed(stage.offset(-2, 0, -2), stage.offset(2, 0, 2)))
            if (helper.getLevel().getBlockState(b).getBlock() instanceof net.minecraft.world.level.block.BannerBlock) banner = true;
        helper.assertTrue(banner, "Its banner hangs on your stage");
        helper.assertTrue(Influence.renown(server, town).kindred() > 0, "A Kindred city adds its Renown to yours");
        helper.assertTrue(Festivals.start(p, InfluenceRules.Kind.FEAST, true).isEmpty(), "The town rests two days between festivals");
        helper.assertTrue(InfluenceData.get(server).plan(town.id()).freeUsed(), "The free festival is spent");

        cleanUp(helper, tribe);
        InfluenceData.get(server).forget(town.id());
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "influence_games", timeoutTicks = 300)
    public static void theGamesAreThreeBoutsWhereNobodyIsHurt(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Town town = town(helper, p, dev.primordia.core.civ.TownStyle.HEARTHBOUND);
        var server = p.server;
        var level = helper.getLevel();
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        var plot = TownSavedData.get(server).buildings(town.id()).get(0).plot();
        BlockPos stage = dev.primordia.neoforge.civ.TownBuildings.origin(hall, plot, town.hall().y());
        level.setBlockAndUpdate(stage, Blocks.LECTERN.defaultBlockState());
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
            level.setBlockAndUpdate(stage.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            if (dx != 0 || dz != 0) for (int dy = 0; dy <= 2; dy++) level.setBlockAndUpdate(stage.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
        }
        p.moveTo(stage.getX() + 1.5, stage.getY(), stage.getZ() + 0.5);

        helper.assertTrue(Festivals.start(p, InfluenceRules.Kind.GAMES, true).isEmpty(), "No city met: nobody sends champions");
        RivalCity c = nearest(server, town);
        meet(p, c);
        var data = RivalCityData.get(server);
        int before = data.existing(c.id(), town.id()).orElseThrow().footing();
        var s = Festivals.start(p, InfluenceRules.Kind.GAMES, true).orElseThrow();
        helper.assertTrue(c.id().equals(s.rival), "The nearest met city sends the champions");

        java.util.function.Supplier<dev.primordia.neoforge.entity.CreatureEntity> next = () -> {
            for (int i = 0; i < 200 && s.champs.isEmpty() && Festivals.running(town.id()).isPresent(); i++) Festivals.advance(server, s, 5);
            return s.champs.isEmpty() ? null : (dev.primordia.neoforge.entity.CreatureEntity) level.getEntity(s.champs.get(0));
        };

        // Bout 1: only the host can hurt it, and it yields before it falls.
        var first = next.get();
        helper.assertTrue(first != null && first.getCustomName().getString().startsWith(c.name()), "Bout 1: a champion in the city's name");
        float full = first.getHealth();
        first.hurt(level.damageSources().generic(), 100);
        helper.assertTrue(first.isAlive() && first.getHealth() == full && s.bout == 0, "Nobody else can hurt the champion");
        first.hurt(level.damageSources().playerAttack(p), 1000);
        helper.assertTrue(first.isRemoved() && s.wins == 1 && s.bout == 1, "A blow past the yield line wins the bout, and nobody dies");

        // Bout 2 waits out the mock player's spawn shield (60 ticks), with the pause held so no bout starts meanwhile.
        s.pause = 1000;
        helper.runAfterDelay(100, () -> {
        s.pause = 0;
        // Bout 2: the host yields instead of falling.
        var second = next.get();
        helper.assertTrue(second != null && second.getMaxHealth() > full, "Bout 2: the veteran is tougher");
        // (The blow is put to the rule directly: a mock player's own hurt() is shielded at the test server.)
        helper.assertTrue(dev.primordia.neoforge.civ.influence.Games.fighterHit(p, second, 1000), "A blow past the yield line is cancelled");
        helper.assertTrue(p.isAlive() && p.getHealth() > 0 && s.wins == 1 && s.bout == 2 && second.isRemoved(), "The host yields the bout, unharmed (hp " + p.getHealth() + ", bout " + s.bout + ")");

        // Bout 3: a minute on, it goes on points.
        var third = next.get();
        helper.assertTrue(third != null && p.getHealth() == p.getMaxHealth(), "Bout 3, and the host is rested");
        third.setNoAi(true);
        third.hurt(level.damageSources().playerAttack(p), 2);
        for (int i = 0; i < 400 && Festivals.running(town.id()).isPresent(); i++) Festivals.advance(server, s, 5);
        helper.assertTrue(Festivals.running(town.id()).isEmpty() && s.wins == 2 && s.stars() == 2, "Ahead on points wins: two stars (" + s.wins + ")");
        helper.assertTrue(third.isRemoved(), "The champion leaves with the Games");
        helper.assertTrue(data.existing(c.id(), town.id()).orElseThrow().footing() > before, "The city watching gains loyalty");

        cleanUp(helper, tribe);
        InfluenceData.get(server).forget(town.id());
        helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "influence_fair", timeoutTicks = 200)
    public static void aFairsBuyersTakeGoodsFromTheStallsAndPay(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Town town = town(helper, p, dev.primordia.core.civ.TownStyle.HEARTHBOUND);
        var server = p.server;
        var level = helper.getLevel();
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        var plot = TownSavedData.get(server).buildings(town.id()).get(0).plot();
        BlockPos stage = dev.primordia.neoforge.civ.TownBuildings.origin(hall, plot, town.hall().y());
        level.setBlockAndUpdate(stage, Blocks.LECTERN.defaultBlockState());
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
            level.setBlockAndUpdate(stage.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            if (dx != 0 || dz != 0) for (int dy = 0; dy <= 2; dy++) level.setBlockAndUpdate(stage.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
        }
        BlockPos stall = stage.offset(2, 0, 2);
        level.setBlockAndUpdate(stall, Blocks.CHEST.defaultBlockState());
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(stall);
        p.moveTo(stage.getX() + 1.5, stage.getY(), stage.getZ() + 0.5);

        helper.assertTrue(Festivals.start(p, InfluenceRules.Kind.FAIR, true).isEmpty(), "No city met: nobody sends buyers");
        RivalCity c = nearest(server, town);
        meet(p, c);
        var data = RivalCityData.get(server);
        int before = data.existing(c.id(), town.id()).orElseThrow().footing();
        var s = Festivals.start(p, InfluenceRules.Kind.FAIR, true).orElseThrow();
        helper.assertTrue(c.id().equals(s.rival) && s.lots.size() == InfluenceRules.FAIR_BUYERS, "Six buyers from the nearest met city");

        // The first buyer's order waits in the stall; the second finds nothing at first, then it is fetched in time.
        var first = s.lots.get(0);
        var second = s.lots.get(1);
        java.util.function.Function<InfluenceRules.Lot, net.minecraft.world.item.ItemStack> stack = l ->
                new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                        net.minecraft.resources.ResourceLocation.parse(l.item())), l.count());
        chest.setItem(0, stack.apply(first));
        int had = dev.primordia.neoforge.money.Money.fund(server, town.id());
        while (s.t < InfluenceRules.LEAD_TICKS + 5) Festivals.advance(server, s, 5);
        int left = 0;
        for (int i = 0; i < chest.getContainerSize(); i++) if (chest.getItem(i).is(stack.apply(first).getItem())) left += chest.getItem(i).getCount();
        helper.assertTrue(s.sold == 1 && left == 0, "The first buyer takes their order (" + first + ")");
        int paid = dev.primordia.neoforge.money.Money.fund(server, town.id()) - had;
        helper.assertTrue(paid == dev.primordia.neoforge.civ.SellBack.difficulty(server).pays(first.pay()) && chest.isEmpty(), "and pays the town's fund, with nothing left in the stall (" + paid + ")");
        helper.assertTrue(s.buyer != null && level.getEntity(s.buyer) != null, "The buyer stands at the stalls");
        while (s.t < InfluenceRules.LEAD_TICKS + InfluenceRules.BUYER_TICKS + 50) Festivals.advance(server, s, 5);
        helper.assertTrue(s.sold == 1, "The second buyer waits: the stalls lack " + second.item());
        chest.setItem(20, stack.apply(second));
        Festivals.advance(server, s, 5);
        helper.assertTrue(s.sold == 2, "Fetched while they wait: sold");

        var buyer = s.buyer;
        for (int i = 0; i < 2000 && Festivals.running(town.id()).isPresent(); i++) Festivals.advance(server, s, 5);
        helper.assertTrue(Festivals.running(town.id()).isEmpty() && s.stars() == InfluenceRules.fairStars(2, 6), "Two of six served");
        helper.assertTrue(buyer == null || level.getEntity(buyer) == null, "The buyers go home");
        helper.assertTrue(data.existing(c.id(), town.id()).orElseThrow().footing() > before, "The watching city gains loyalty");

        cleanUp(helper, tribe);
        InfluenceData.get(server).forget(town.id());
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "influence_team_games", timeoutTicks = 200)
    public static void teammatesAtTheStageFightTwoAgainstTwo(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Town town = town(helper, p, dev.primordia.core.civ.TownStyle.HEARTHBOUND);
        var server = p.server;
        var level = helper.getLevel();
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        var plot = TownSavedData.get(server).buildings(town.id()).get(0).plot();
        BlockPos stage = dev.primordia.neoforge.civ.TownBuildings.origin(hall, plot, town.hall().y());
        level.setBlockAndUpdate(stage, Blocks.LECTERN.defaultBlockState());
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
            level.setBlockAndUpdate(stage.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            if (dx != 0 || dz != 0) for (int dy = 0; dy <= 2; dy++) level.setBlockAndUpdate(stage.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
        }
        p.moveTo(stage.getX() + 1.5, stage.getY(), stage.getZ() + 0.5);
        ServerPlayer b = TestPlayers.mock(helper);
        dev.primordia.neoforge.team.Teams.offer(p, b);
        dev.primordia.neoforge.team.Teams.offer(b, p);
        b.moveTo(stage.getX() - 1.5, stage.getY(), stage.getZ() + 0.5);
        RivalCity c = nearest(server, town);
        meet(p, c);
        try {
            var s = Festivals.start(p, InfluenceRules.Kind.GAMES, true).orElseThrow();
            java.util.function.Supplier<java.util.List<dev.primordia.neoforge.entity.CreatureEntity>> next = () -> {
                for (int i = 0; i < 200 && s.champs.isEmpty() && Festivals.running(town.id()).isPresent(); i++) Festivals.advance(server, s, 5);
                java.util.List<dev.primordia.neoforge.entity.CreatureEntity> out = new java.util.ArrayList<>();
                for (var id : s.champs) out.add((dev.primordia.neoforge.entity.CreatureEntity) level.getEntity(id));
                return out;
            };

            // Bout 1: both members enter, two champions come; each fighter brings one to yield.
            var two = next.get();
            helper.assertTrue(two.size() == 2 && s.fighters.size() == 2 && s.fighters.contains(b.getUUID()), "Two against two");
            two.get(0).hurt(level.damageSources().playerAttack(b), 1000);
            helper.assertTrue(two.get(0).isRemoved() && s.bout == 0, "One champion yields to the teammate; the bout goes on");
            two.get(1).hurt(level.damageSources().playerAttack(p), 1000);
            helper.assertTrue(s.wins == 1 && s.bout == 1, "The last champion yields: the bout is won");

            // Bout 2: a fight the crowd liked, but lost: a good loss.
            var pair = next.get();
            for (int i = 0; i < InfluenceRules.STYLE_HITS; i++) {
                pair.get(0).invulnerableTime = 0;
                pair.get(0).hurt(level.damageSources().playerAttack(p), 0.5f);
            }
            helper.assertTrue(dev.primordia.neoforge.civ.influence.Games.fighterHit(p, pair.get(0), 1000), "The host yields");
            helper.assertTrue(s.bout == 1, "Their teammate still fights");
            helper.assertTrue(dev.primordia.neoforge.civ.influence.Games.fighterHit(b, pair.get(1), 1000), "The teammate yields");
            helper.assertTrue(s.bout == 2 && s.wins == 1 && s.goodLosses == 1, "A good loss (" + s.blows + " blows, " + s.goodLosses + ")");
            helper.assertTrue(s.stars() == 1, "A win and a good loss: one star so far");
        } finally {
            Festivals.forTestsEnd(server, town.id());
            dev.primordia.neoforge.team.Teams.leave(b);
            cleanUp(helper, tribe);
            InfluenceData.get(server).forget(town.id());
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "influence_rival_games", timeoutTicks = 200)
    public static void aGuestTownFightsTheHostsForTheStake(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Town town = town(helper, p, dev.primordia.core.civ.TownStyle.HEARTHBOUND);
        var server = p.server;
        var level = helper.getLevel();
        var towns = TownSavedData.get(server);
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        var plot = towns.buildings(town.id()).get(0).plot();
        BlockPos stage = dev.primordia.neoforge.civ.TownBuildings.origin(hall, plot, town.hall().y());
        level.setBlockAndUpdate(stage, Blocks.LECTERN.defaultBlockState());
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
            level.setBlockAndUpdate(stage.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            if (dx != 0 || dz != 0) for (int dy = 0; dy <= 2; dy++) level.setBlockAndUpdate(stage.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
        }
        p.moveTo(stage.getX() + 1.5, stage.getY(), stage.getZ() + 0.5);
        ServerPlayer q = TestPlayers.mock(helper);
        q.moveTo(stage.getX() - 1.5, stage.getY(), stage.getZ() + 0.5);
        Town guest = new Town(java.util.UUID.randomUUID(), q.getUUID(), "Rivalton",
                new Town.Hall(town.hall().dim(), town.hall().x() + 900, town.hall().y(), town.hall().z()), dev.primordia.core.civ.TownStyle.MARTIAL, 1, 0);
        towns.put(guest);
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), 1000, "debug");
        dev.primordia.neoforge.money.Money.earnFund(server, guest.id(), 1000, "debug");
        long hostBefore = dev.primordia.neoforge.money.Money.fund(server, town.id()), guestBefore = dev.primordia.neoforge.money.Money.fund(server, guest.id());
        RivalCity c = nearest(server, town);
        meet(p, c);
        try {
            helper.assertFalse(dev.primordia.neoforge.civ.influence.RivalGames.invite(p, guest.id(), 10), "Unmet towns can't be invited");
            dev.primordia.neoforge.civ.Diplomacy.meet(server, town.id(), guest.id());
            helper.assertTrue(dev.primordia.neoforge.civ.influence.RivalGames.invite(p, guest.id(), 10), "Invited with a stake of 10");
            helper.assertTrue(dev.primordia.neoforge.civ.influence.RivalGames.accept(q, town.id()), "The guests' leader accepts");

            var s = Festivals.start(p, InfluenceRules.Kind.GAMES, true).orElseThrow();
            helper.assertTrue(guest.id().equals(s.guestTown) && s.stake == 10, "Rival Games with the stake in");
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, town.id()) == hostBefore - 10 && dev.primordia.neoforge.money.Money.fund(server, guest.id()) == guestBefore - 10,
                    "Each town put in 10");
            Runnable next = () -> { for (int i = 0; i < 200 && s.rivals.isEmpty() && Festivals.running(town.id()).isPresent(); i++) Festivals.advance(server, s, 5); };

            next.run();
            helper.assertTrue(s.fighters.contains(p.getUUID()) && s.rivals.contains(q.getUUID()) && s.champs.isEmpty(), "Host against guest, no champions");
            helper.assertFalse(dev.primordia.neoforge.civ.influence.RivalGames.blow(p, p, 1000), "No blows on your own side");
            helper.assertTrue(dev.primordia.neoforge.civ.influence.RivalGames.blow(p, q, 5) && q.getHealth() == q.getMaxHealth(),
                    "A blow counts and nobody is hurt");
            helper.assertTrue(dev.primordia.neoforge.civ.influence.RivalGames.blow(p, q, 1000) && s.wins == 1 && s.bout == 1, "The guest yields: bout to the host");
            next.run();
            // Bout 2, the race: the guest runs the posts north, east, south, west and north again.
            helper.assertTrue(InfluenceRules.event(s.bout) == InfluenceRules.Event.RACE, "The second bout is the race");
            helper.assertFalse(dev.primordia.neoforge.civ.influence.RivalGames.blow(q, p, 1000), "No blows in the race");
            for (int i = 0; i < InfluenceRules.raceFinish(); i++) {
                int[] o = InfluenceRules.racePost(i);
                q.moveTo(stage.getX() + 0.5 + o[0], stage.getY(), stage.getZ() + 0.5 + o[1]);
                Festivals.advance(server, s, 5);
            }
            helper.assertTrue(s.guestWins == 1 && s.bout == 2, "Bout 2 to the guests, first home (" + s.score + ")");
            q.moveTo(stage.getX() - 1.5, stage.getY(), stage.getZ() + 0.5);
            next.run();
            // Bout 3, the display round: the host answers every call, the guest none.
            helper.assertTrue(InfluenceRules.event(s.bout) == InfluenceRules.Event.DISPLAY && s.displayAsks.size() == InfluenceRules.DISPLAY_ASKS,
                    "The third bout is the display round");
            for (int i = 0; i < InfluenceRules.DISPLAY_ASKS && s.bout == 2; i++) {
                var wrong = s.displayAsks.get(i) == dev.primordia.core.social.Display.CALL ? dev.primordia.core.social.Display.GLOW : dev.primordia.core.social.Display.CALL;
                helper.assertTrue(dev.primordia.neoforge.civ.influence.RivalGames.display(q, wrong, 4), "The guest's display is the round's");
                helper.assertTrue(dev.primordia.neoforge.civ.influence.RivalGames.display(p, s.displayAsks.get(i), 4), "The host answers the call");
                dev.primordia.neoforge.civ.influence.RivalGames.display(p, s.displayAsks.get(i), 4); // a second answer to the same call counts nothing
                for (int k = 0; k < InfluenceRules.DISPLAY_ASK_TICKS / 5; k++) Festivals.advance(server, s, 5);
            }
            helper.assertTrue(s.wins == 2 && s.bout == 3, "Bout 3 to the host on the crowd's calls (" + s.wins + ", " + s.bout + ")");
            for (int i = 0; i < 400 && Festivals.running(town.id()).isPresent(); i++) Festivals.advance(server, s, 5);
            helper.assertTrue(Festivals.running(town.id()).isEmpty(), "The Games are over");
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, town.id()) == hostBefore + 10 && dev.primordia.neoforge.money.Money.fund(server, guest.id()) == guestBefore - 10,
                    "The host takes the pot (" + dev.primordia.neoforge.money.Money.fund(server, town.id()) + ")");
        } finally {
            Festivals.forTestsEnd(server, town.id());
            dev.primordia.neoforge.civ.influence.RivalGames.forTestsClear();
            dev.primordia.neoforge.civ.Diplomacy.Data.get(server).forget(town.id());
            dev.primordia.neoforge.civ.Diplomacy.Data.get(server).forget(guest.id());
            dev.primordia.neoforge.faction.Relations.forget(server, dev.primordia.core.faction.Side.town(guest.id()));
            towns.remove(guest.id());
            cleanUp(helper, tribe);
            InfluenceData.get(server).forget(town.id());
        }
        helper.succeed();
    }

    /** A festival needs its host at the stage, so closing the world breaks it up: nothing won, and the town told at next login. */
    @GameTest(template = "floor", batch = "restart_festival", timeoutTicks = 200)
    public static void aFestivalBreaksUpWhenTheWorldCloses(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Town town = town(helper, p, dev.primordia.core.civ.TownStyle.HEARTHBOUND);
        var server = p.server;
        RivalCity c = nearest(server, town);
        meet(p, c);
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        var plot = TownSavedData.get(server).buildings(town.id()).get(0).plot();
        BlockPos stage = dev.primordia.neoforge.civ.TownBuildings.origin(hall, plot, town.hall().y());
        helper.getLevel().setBlockAndUpdate(stage, Blocks.LECTERN.defaultBlockState());
        helper.getLevel().setBlockAndUpdate(stage.below(), Blocks.STONE.defaultBlockState());
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (dx != 0 || dz != 0) {
            helper.getLevel().setBlockAndUpdate(stage.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            helper.getLevel().setBlockAndUpdate(stage.offset(dx, 0, dz), Blocks.AIR.defaultBlockState());
        }
        p.moveTo(stage.getX() + 1.5, stage.getY(), stage.getZ() + 0.5);
        InfluenceData.get(server).put(town.id(), InfluenceData.get(server).plan(town.id()).withGuests(java.util.List.of(c.id())));
        Festivals.start(p, InfluenceRules.Kind.SONG, true).orElseThrow();
        helper.assertTrue(Festivals.running(town.id()).isPresent(), "A festival is under way");
        Festivals.stopping(server);
        helper.assertTrue(Festivals.running(town.id()).isEmpty(), "It broke up");
        helper.assertTrue(!dev.primordia.neoforge.util.Notices.waiting(server, p.getUUID()).isEmpty(), "The town hears of it at next login");
        dev.primordia.neoforge.util.Notices.deliver(p);
        cleanUp(helper, tribe);
        InfluenceData.get(server).forget(town.id());
        helper.succeed();
    }

}
