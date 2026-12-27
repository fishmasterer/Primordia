package dev.primordia.neoforge.test;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeGoals;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** 0.16.4: the three rival routes all finish, and the guardrails from the review (Totem, Nest, downed logout, follow). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class GuardrailGameTests {
    private GuardrailGameTests() {}

    /** Settings files from before a setting was added are filled in, not fatal: a value that isn't there is asked about as null. */
    @GameTest(template = "floor")
    public static void oldSettingsFilesStillLoad(GameTestHelper helper) {
        for (var spec : List.of(dev.primordia.neoforge.PrimordiaClientConfig.SPEC, dev.primordia.neoforge.PrimordiaConfig.SPEC)) {
            var empty = com.electronwill.nightconfig.core.CommentedConfig.inMemory();
            spec.correct(empty);
            helper.assertTrue(spec.isCorrect(empty), "An empty file gets every setting");
        }
        helper.succeed();
    }

    /** A tribe with a Larder, one Trader and {@code food} in store. */
    private static Tribe tradingTribe(GameTestHelper helper, int food) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        Tribe t = Tribe.found(UUID.randomUUID(), UUID.randomUUID(), "Trade Tribe",
                new Tribe.Totem(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new ChiefCopy(null, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 0, 0, 0);
        List<TribeMember> list = List.of(new TribeMember(UUID.randomUUID(), TribeMember.Kind.KIN, Roles.TRADER, 0));
        t = new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), food, list, 1, 1, 1, t.freeHatched(),
                t.nextFreeHatch(), 0, t.foundedDay(), 1);
        TribeSavedData.get(helper.getLevel().getServer()).put(t);
        return t;
    }

    /** Test tribes and their rivals go at the end, so their land doesn't block founding in later tests. */
    private static void cleanUp(GameTestHelper helper, Tribe t) {
        SaveCorpusWriter.snapshot(helper.getLevel().getServer()); // no-op unless writing the save corpus
        var server = helper.getLevel().getServer();
        Rivals.forget(server, t.id());
        TribeSavedData.get(server).remove(t.id());
    }

    /** The rival's relation set friendly, as gifts would make it: Traders don't visit hostile rivals. */
    private static void befriend(GameTestHelper helper, RivalTribe r) {
        dev.primordia.neoforge.faction.Relations.change(helper.getLevel().getServer(), dev.primordia.core.faction.Side.tribe(r.tribe()),
                dev.primordia.core.faction.Side.tribe(r.id()), 100);
    }

    @GameTest(template = "floor", batch = "guardrails")
    public static void traderCarriesOneDeliveryEveryFiveMinutes(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tradingTribe(helper, 50);
        RivalTribe r = Rivals.appear(server, t).get(0);
        dev.primordia.neoforge.faction.Relations.change(server, dev.primordia.core.faction.Side.tribe(r.tribe()),
                dev.primordia.core.faction.Side.tribe(r.id()), 20 - Rivals.meter(server, r)); // friendly, and not yet as warm as Traders alone make it
        Rivals.traderRuns(server, t);
        RivalTribe after = RivalSavedData.get(server).get(r.id()).orElseThrow();
        helper.assertTrue(after.trade().deliveries() == 1, "one delivery, had " + after.trade().deliveries());
        int food = TribeSavedData.get(server).get(t.id()).orElseThrow().food();
        helper.assertTrue(food == 50 - RivalRules.DELIVERY_FOOD, "the run cost food, store " + food);
        // Every rival settles at founding, so a second run may go to another rival; never to this one within 5 minutes.
        int othersBefore = otherDeliveries(server, t, r);
        Rivals.traderRuns(server, TribeSavedData.get(server).get(t.id()).orElseThrow());
        helper.assertTrue(RivalSavedData.get(server).get(r.id()).orElseThrow().trade().deliveries() == 1, "only one every 5 minutes");
        int others = otherDeliveries(server, t, r) - othersBefore;
        helper.assertTrue(TribeSavedData.get(server).get(t.id()).orElseThrow().food() == food - others * RivalRules.DELIVERY_FOOD,
                "no second charge for this rival");
        cleanUp(helper, t);
        helper.succeed();
    }

    private static int otherDeliveries(net.minecraft.server.MinecraftServer server, Tribe t, RivalTribe r) {
        int n = 0;
        for (RivalTribe o : RivalSavedData.get(server).of(t.id())) if (!o.id().equals(r.id())) n += o.trade().deliveries();
        return n;
    }

    @GameTest(template = "floor", batch = "guardrails")
    public static void noTraderNoFoodNoRun(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tradingTribe(helper, RivalRules.DELIVERY_FOOD - 1);
        RivalTribe r = Rivals.appear(server, t).get(0);
        dev.primordia.neoforge.faction.Relations.change(server, dev.primordia.core.faction.Side.tribe(r.tribe()),
                dev.primordia.core.faction.Side.tribe(r.id()), 20 - Rivals.meter(server, r));
        Rivals.traderRuns(server, t);
        helper.assertTrue(RivalSavedData.get(server).get(r.id()).orElseThrow().trade().deliveries() == 0, "an empty store sends nobody");
        cleanUp(helper, t);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "guardrails")
    public static void traderDeliveryEveryFiveMinutesButHandLoadsAtOnce(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        helper.assertTrue(Rivals.isAsk(RivalRules.Ask.MEAT, new ItemStack(Items.BEEF)), "beef is meat");
        helper.assertTrue(Rivals.isAsk(RivalRules.Ask.WOOD, new ItemStack(Items.OAK_LOG)), "a log is wood");
        helper.assertFalse(Rivals.isAsk(RivalRules.Ask.MEAT, new ItemStack(Items.WHEAT)), "wheat isn't meat");
        Tribe t = tradingTribe(helper, 0);
        RivalTribe r = Rivals.appear(server, t).get(0);
        helper.assertTrue(Rivals.deliver(server, r.id()), "the first delivery counts");
        helper.assertFalse(Rivals.deliver(server, r.id()), "a second one within 5 minutes doesn't");
        helper.assertTrue(Rivals.deliver(server, r.id(), true), "the chief's own load counts at once");
        cleanUp(helper, t);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "guardrails")
    public static void aHandLoadTakesSixteenFromTheInventory(GameTestHelper helper) {
        net.minecraft.server.level.ServerPlayer p = TestPlayers.mock(helper);
        ItemStack held = new ItemStack(Items.OAK_LOG, 10);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, held);
        p.getInventory().add(new ItemStack(Items.BIRCH_PLANKS, 10));
        helper.assertTrue(Rivals.askCount(p, RivalRules.Ask.WOOD) == 20, "counts wood across the inventory, had " + Rivals.askCount(p, RivalRules.Ask.WOOD));
        Rivals.takeAsk(p, RivalRules.Ask.WOOD, held, RivalRules.handLoad(RivalRules.Ask.WOOD));
        helper.assertTrue(held.isEmpty() && Rivals.askCount(p, RivalRules.Ask.WOOD) == 4, "held stack first, then the rest: 4 left");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "guardrails")
    public static void oldTradeDeliveriesLoadAsPoints(GameTestHelper helper) {
        net.minecraft.nbt.CompoundTag trade = new net.minecraft.nbt.CompoundTag();
        trade.putInt("Deliveries", 3);
        trade.putBoolean("Started", true);
        net.minecraft.nbt.CompoundTag rival = new net.minecraft.nbt.CompoundTag();
        rival.put("Trade", trade);
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        list.add(rival);
        net.minecraft.nbt.CompoundTag file = new net.minecraft.nbt.CompoundTag();
        file.put("Rivals", list);
        net.minecraft.nbt.CompoundTag once = dev.primordia.neoforge.save.SaveFormats.rivalTradePoints(file.copy());
        RivalTribe.Trade t = dev.primordia.neoforge.tribe.RivalSavedData.readTrade(
                once.getList("Rivals", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0).getCompound("Trade"));
        helper.assertTrue(t.deliveries() == 6 && t.deal() == 0 && t.dealDay() == -1 && t.started(), "three deliveries are six points: " + t);
        net.minecraft.nbt.CompoundTag twice = dev.primordia.neoforge.save.SaveFormats.rivalTradePoints(once.copy());
        helper.assertTrue(twice.equals(once), "the step leaves an upgraded file alone");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "guardrails")
    public static void aPactWarmsAndNinetyWins(GameTestHelper helper) {
        RivalTribe r = RivalTribe.appear(UUID.randomUUID(), UUID.randomUUID(), 0, "R", 1, UUID.randomUUID(), Diet.OMNIVORE, 0,
                new Tribe.Totem("minecraft:overworld", 0, 0, 0), 6);
        for (int i = 0; !r.pactReady() && i < RivalRules.PACT_POINTS; i++) r = r.deliver(0, 0, true).rival();
        helper.assertTrue(r.pactReady() && !r.won(), "A few deals, and its chief talks of a pact");
        RivalTribe.Outcome o = r.sealPact();
        helper.assertTrue(!o.won() && o.meterDelta() == dev.primordia.core.tribe.RivalWants.PACT && !o.rival().pactReady(), "the pact warms it, once");
        var joined = o.rival().join(dev.primordia.core.tribe.RivalWants.JOIN);
        helper.assertTrue(joined.rival().wonBy().orElse(null) == RivalTribe.Route.TRADE && joined.dna() == RivalRules.WIN_DNA, "at 90 it joins, by trade");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "guardrails")
    public static void anyRemovalOfTheRivalTotemCounts(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tradingTribe(helper, 0);
        BlockPos camp = new BlockPos(3, 1, 3), abs = helper.absolutePos(camp);
        RivalTribe r = Rivals.appear(server, t).get(0);
        r = new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(),
                new Tribe.Totem(t.totem().dim(), abs.getX(), abs.getY(), abs.getZ()), r.members(), r.size(), r.food(),
                true, 0, 0, null, null, null, null);
        RivalSavedData.get(server).put(r);
        helper.setBlock(camp, Primordia.RIVAL_TOTEM.get());
        helper.assertTrue(Primordia.RIVAL_TOTEM.get().getExplosionResistance() >= 1200, "blast-proof");
        helper.setBlock(camp, Blocks.AIR); // as /setblock or another mod would
        helper.assertFalse(RivalSavedData.get(server).get(r.id()).orElseThrow().totemStanding(), "the record sees it fall");
        cleanUp(helper, t);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "guardrails")
    public static void campsAvoidBuilds(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos p = helper.absolutePos(new BlockPos(2, 1, 2));
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.OAK_PLANKS);
        helper.assertTrue(Rivals.built(level, p), "planks are a build");
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.CHEST);
        helper.assertTrue(Rivals.built(level, p), "a chest is a build");
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.GRASS_BLOCK);
        helper.assertFalse(Rivals.built(level, p), "grass is ground");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "guardrails")
    public static void brokenNestDropsItselfAndItsFood(GameTestHelper helper) {
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, Primordia.NEST.get());
        var nest = (NestBlockEntity) helper.getBlockEntity(rel);
        nest.addFood(12);
        helper.getLevel().destroyBlock(helper.absolutePos(rel), true);
        var drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(rel)).inflate(2));
        int bread = drops.stream().filter(e -> e.getItem().is(Items.BREAD)).mapToInt(e -> e.getItem().getCount()).sum();
        boolean nestItem = drops.stream().anyMatch(e -> e.getItem().is(Primordia.NEST_ITEM.get()));
        helper.assertTrue(bread == 3, "12 food spills as 3 bread, saw " + bread);
        helper.assertTrue(nestItem, "the Nest drops itself");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "guardrails")
    public static void loggingOutWhileDownedIsADeath(GameTestHelper helper) {
        var p = TestPlayers.mock(helper);
        Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID())));
        Forms.knockDownForTest(p);
        Forms.loggedOutForTest(p);
        helper.assertFalse(Forms.isDowned(p), "no longer downed");
        Forms.loggedInForTest(p);
        helper.assertTrue(p.isDeadOrDying(), "comes back dead");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "guardrails")
    public static void pickingAMemberTogglesFollowing(GameTestHelper helper) {
        var p = TestPlayers.mock(helper);
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 1, 2));
        helper.assertTrue(TribeGoals.toggleFollow(p, c) && TribeGoals.follows(c), "picked: follows");
        helper.assertFalse(TribeGoals.toggleFollow(p, c) || TribeGoals.follows(c), "picked again: back to work");
        helper.succeed();
    }

    /** A body with more hearts than a plain player's 20, worn by {@code p}. */
    private static void toughBody(GameTestHelper helper, net.minecraft.server.level.ServerPlayer p) {
        var g = dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(p.getUUID());
        var parts = new java.util.ArrayList<>(g.parts());
        for (String id : List.of("mammoth_pelt", "lithic_shell", "abyssal_hide", "scoria_crust", "mammoth_pelt", "abyssal_hide", "mammoth_pelt"))
            parts.add(new dev.primordia.core.genome.PartPlacement("primordia:" + id, 0.5, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false));
        Forms.set(p, java.util.Optional.of(g.withParts(parts)));
        helper.assertTrue(p.getMaxHealth() > 22, "The test body needs more than 22 health, has " + p.getMaxHealth());
    }

    @GameTest(template = "floor", batch = "guardrails")
    public static void healthOver20SurvivesRelogging(GameTestHelper helper) {
        var p = TestPlayers.mock(helper);
        toughBody(helper, p);
        float full = p.getMaxHealth();
        p.setHealth(full - 1);
        var saved = p.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        var back = new net.minecraft.server.level.ServerPlayer(p.server, helper.getLevel(), p.getGameProfile(),
                net.minecraft.server.level.ClientInformation.createDefault());
        back.load(saved);
        helper.assertTrue(back.getHealth() == full - 1, "Logs back in with " + (full - 1) + " health, had " + back.getHealth());
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "guardrails")
    public static void respawningFillsTheBodysHealth(GameTestHelper helper) {
        var p = TestPlayers.mock(helper);
        toughBody(helper, p);
        float full = p.getMaxHealth();
        var list = p.server.getPlayerList();
        p.setHealth(full - 1);
        var fromEnd = list.respawn(p, true, net.minecraft.world.entity.Entity.RemovalReason.CHANGED_DIMENSION);
        helper.assertTrue(fromEnd.getHealth() == full - 1, "Back from the End with the same health, had " + fromEnd.getHealth());
        fromEnd.setHealth(0);
        var again = list.respawn(fromEnd, false, net.minecraft.world.entity.Entity.RemovalReason.KILLED);
        float health = again.getHealth(), max = again.getMaxHealth();
        list.remove(again);
        helper.assertTrue(max == full && health == full, "Respawns with every heart, had " + health + " of " + max);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "guardrails")
    public static void onlyTheKeeperNamesAndLeads(GameTestHelper helper) {
        var owner = TestPlayers.mock(helper);
        var stranger = TestPlayers.mock(helper);
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        CreatureEntity wild = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 1, 2));
        wild.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID()));
        CreatureEntity kept = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        kept.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID()));
        kept.tame(owner);
        for (CreatureEntity c : List.of(wild, kept)) {
            String was = c.getName().getString();
            ItemStack tag = nameTag();
            stranger.setItemInHand(hand, tag);
            stranger.interactOn(c, hand);
            helper.assertTrue(c.getName().getString().equals(was) && tag.getCount() == 1, "A stranger can't name it");
            ItemStack lead = new ItemStack(Items.LEAD);
            stranger.setItemInHand(hand, lead);
            stranger.interactOn(c, hand);
            helper.assertTrue(!c.isLeashed() && lead.getCount() == 1, "A stranger can't lead it");
        }
        owner.setItemInHand(hand, nameTag());
        owner.interactOn(kept, hand);
        helper.assertTrue(kept.givenName().equals("Pebble"), "Its keeper names it, was " + kept.givenName());
        owner.setItemInHand(hand, new ItemStack(Items.LEAD));
        owner.interactOn(kept, hand);
        helper.assertTrue(kept.getLeashHolder() == owner, "Its keeper leads it");
        owner.setItemInHand(hand, new ItemStack(Items.LEAD));
        owner.interactOn(kept, hand);
        helper.assertFalse(kept.isLeashed(), "Its keeper lets go");
        wild.discard();
        kept.discard();
        helper.succeed();
    }

    private static ItemStack nameTag() {
        ItemStack tag = new ItemStack(Items.NAME_TAG);
        tag.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Pebble"));
        return tag;
    }
}
