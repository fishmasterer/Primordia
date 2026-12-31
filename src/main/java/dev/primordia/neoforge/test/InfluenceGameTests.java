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
        // Near enough to be pulled: where the ring lands varies, and past 700 blocks a day's pull rounds to nothing.
        RivalCity c = nearest(server, town).at(town.hall().x() + 300, 79, town.hall().z());
        meet(p, c);
        var data = RivalCityData.get(server);
        var renown = Influence.renown(server, town);
        helper.assertTrue(renown.landmarks() == 1 && renown.total() > 0, "The Temple is a landmark: " + renown.lines());

        int before = data.existing(c.id(), town.id()).orElseThrow().footing();
        Influence.day(server, town);
        var s = data.existing(c.id(), town.id()).orElseThrow();
        helper.assertTrue(s.footing() > before, "The landmark pulls the nearest city: " + before + " to " + s.footing()
                + ", " + (int) c.distanceTo(town.hall().x(), town.hall().z()) + " blocks off" + (Influence.outshone(server, town, c, renown.total()) ? ", outshone there" : ""));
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

    /** A nearest city at the far edge of its ring still feels the landmark, even with a more renowned rival beside it: a world of big cities has all its distances a quarter wider. */
    @GameTest(template = "floor", batch = "influence_far_landmark", timeoutTicks = 200)
    public static void aLandmarkReachesTheNearestCityWhereverItStands(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Town town = town(helper, p, dev.primordia.core.civ.TownStyle.MERCANTILE);
        var server = p.server;
        RivalCity c = nearest(server, town);
        meet(p, c);
        var data = RivalCityData.get(server);
        c = data.get(c.id()).orElseThrow();
        var ring = data.rings().bands().get(0);
        data.put(c.at(town.hall().x() + ring.to() - 1, c.y(), town.hall().z()));
        RivalCity edge = data.get(c.id()).orElseThrow();
        boolean outshone = Influence.outshone(server, town, edge, Influence.renown(server, town).total());
        int before = data.existing(c.id(), town.id()).orElseThrow().footing();
        Influence.day(server, town);
        int pulled = data.existing(c.id(), town.id()).orElseThrow().footing() - before;
        data.put(c);
        int full = dev.primordia.core.civ.influence.InfluenceRules.landmarkPull(1, dev.primordia.core.civ.rival.RivalCityRules.BANDS.get(0).to() - 1, false);
        helper.assertTrue(full >= 2 && pulled == (outshone ? full / 2 : full), "At the edge of the first ring it pulls " + pulled + " of " + full + (outshone ? ", outshone there" : ""));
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
        data.put(TownGameTests.withTrait(data.get(c.id()).orElseThrow(), dev.primordia.core.civ.rival.RivalTrait.MERCHANT)); // one that thinks well enough of the town for its trade to count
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
