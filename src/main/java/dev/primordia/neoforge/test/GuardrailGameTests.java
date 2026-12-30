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

    /** Trade stopped being a way to win: what an old save was owed is marked once, and trading starts afresh. */
    @GameTest(template = "floor", batch = "guardrails")
    public static void oldTradeRoutesAreSettled(GameTestHelper helper) {
        helper.assertTrue(upgraded(3, false) == RivalTribe.Settle.REQUEST, "A tribe that asked for loads says it has stopped");
        helper.assertTrue(upgraded(4, false) == RivalTribe.Settle.PACT, "A pact waiting on its price is honoured");
        helper.assertTrue(upgraded(12, true) == RivalTribe.Settle.REQUEST, "One already sealed isn't honoured twice");
        helper.assertTrue(upgraded(0, false) == RivalTribe.Settle.NOTHING, "One never traded with is owed nothing");
        helper.succeed();
    }

    /** What the upgrade makes of a rival with this many points on the old trade route. */
    private static RivalTribe.Settle upgraded(int points, boolean pact) {
        var trade = new net.minecraft.nbt.CompoundTag();
        trade.putInt("Deliveries", points);
        trade.putBoolean("Started", points > 0);
        var rival = new net.minecraft.nbt.CompoundTag();
        rival.put("Trade", trade);
        var meeting = new net.minecraft.nbt.CompoundTag();
        meeting.putBoolean("Pact", pact);
        rival.put("Meeting", meeting);
        var list = new net.minecraft.nbt.ListTag();
        list.add(rival);
        var file = new net.minecraft.nbt.CompoundTag();
        file.put("Rivals", list);
        var once = dev.primordia.neoforge.save.SaveFormats.rivalMarket(file);
        if (!dev.primordia.neoforge.save.SaveFormats.rivalMarket(once.copy()).equals(once)) throw new net.minecraft.gametest.framework.GameTestAssertException("The step leaves an upgraded file alone");
        return RivalSavedData.readTrade(once.getList("Rivals", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0).getCompound("Trade")).settle();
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
