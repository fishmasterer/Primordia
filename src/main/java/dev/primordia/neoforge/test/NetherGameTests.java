package dev.primordia.neoforge.test;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.wild.NetherRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The Creature stage in the Nether (Nether integration, step 1). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class NetherGameTests {
    private NetherGameTests() {}

    @GameTest(template = "floor", batch = "nether")
    public static void nativesAreHeatproofAndKeepIt(GameTestHelper helper) {
        CreatureEntity plain = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 2, 1));
        plain.setGenome(Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()));
        helper.assertFalse(plain.fireImmune(), "an Overworld creature burns");
        CreatureEntity nat = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 2, 3));
        nat.setGenome(Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()));
        float before = nat.getMaxHealth();
        nat.setHeatproof(true);
        helper.assertTrue(nat.fireImmune(), "a Nether native is fire immune");
        helper.assertTrue(nat.getMaxHealth() > before, "a native starts at the alpha floor: " + before + " -> " + nat.getMaxHealth());
        CompoundTag saved = new CompoundTag();
        nat.saveWithoutId(saved);
        CreatureEntity copy = helper.spawn(Primordia.CREATURE.get(), new BlockPos(5, 2, 5));
        copy.load(saved);
        helper.assertTrue(copy.fireImmune(), "heat-proofing is saved");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "nether")
    public static void cinderHideHalvesBurning(GameTestHelper helper) {
        var p = TestPlayers.mock(helper);
        Genome g = Presets.ALL.get("starter").apply(p.getUUID());
        g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:cinder_hide").orElseThrow());
        Forms.set(p, java.util.Optional.of(g));
        helper.assertTrue(Forms.has(p, Abilities.HEATPROOF), "Cinder Hide gives a player Heatproof");
        // The same hook covers every body; a creature has no join invulnerability, so it shows the number.
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 2, 2));
        c.setGenome(g);
        c.setHealth(c.getMaxHealth());
        float start = c.getHealth();
        c.hurt(c.damageSources().onFire(), 4f);
        float lost = start - c.getHealth();
        helper.assertTrue(Math.abs(lost - 4f * NetherRules.HEATPROOF_DAMAGE) < 0.01f, "burning took " + lost + " of 4");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "nether")
    public static void netherPlantsAreFoodAndPartsLoad(GameTestHelper helper) {
        for (var item : new net.minecraft.world.item.Item[]{Items.CRIMSON_FUNGUS, Items.WARPED_FUNGUS, Items.CRIMSON_ROOTS,
                Items.WARPED_ROOTS, Items.NETHER_WART}) {
            var food = new ItemStack(item).get(DataComponents.FOOD);
            helper.assertTrue(food != null && food.nutrition() == NetherRules.PLANT_NUTRITION, item + " is a small plant meal");
        }
        for (String id : new String[]{"cinder_hide", "fungal_maw", "warp_gland", "hollow_bones", "magma_treads"}) {
            var def = PartDataLoader.INSTANCE.get("primordia:" + id);
            helper.assertTrue(def.isPresent() && def.get().unlock().type() == dev.primordia.core.progress.UnlockRule.Type.FOSSIL,
                    id + " is a Nether fossil part");
        }
        helper.assertTrue(dev.primordia.core.companion.ActiveAbility.DASH.availableWith(java.util.Set.of(Abilities.BLINK)),
                "a Warp Gland gives Dash on its own");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "nether")
    public static void netherApexIsOptionalAndGivesSoulHowl(GameTestHelper helper) {
        var p = TestPlayers.mock(helper);
        Forms.set(p, java.util.Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        CreatureEntity apex = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 2, 2));
        apex.setGenome(dev.primordia.neoforge.progress.ApexDesigns.load(helper.getLevel(), dev.primordia.neoforge.progress.ApexDesigns.SOUL_SAND));
        apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
        helper.assertTrue(dev.primordia.neoforge.nether.NetherApex.is(apex), "the soul sand apex is the Nether apex");
        dev.primordia.neoforge.progress.Goals.apexDealt(p, apex, "defeated");
        var goals = dev.primordia.neoforge.data.Evolution.get(p).goals();
        helper.assertTrue(goals.nether().dealt(), "the Nether apex is recorded");
        helper.assertFalse(goals.apexDealt(), "it never counts as the stage's apex");
        helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(p).unlockedParts().stream().anyMatch(id ->
                dev.primordia.core.part.PartTiers.baseOf(id).equals(dev.primordia.core.part.PartTiers.baseOf(dev.primordia.neoforge.nether.NetherApex.SOUL_HOWL))),
                "it gives Soul Howl, straight into the part list");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "nether")
    public static void netherLairSavesAndLoads(GameTestHelper helper) {
        var lair = dev.primordia.neoforge.stage.CreatureProgress.Goals.NONE.nether().at(120, -40).withDealt();
        var g = dev.primordia.neoforge.stage.CreatureProgress.Goals.NONE.withNether(lair);
        var tag = dev.primordia.neoforge.stage.CreatureProgress.Goals.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, g).getOrThrow();
        var back = dev.primordia.neoforge.stage.CreatureProgress.Goals.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, tag).getOrThrow();
        helper.assertTrue(back.nether().equals(lair), "the Nether lair round-trips: " + back.nether());
        var old = dev.primordia.neoforge.stage.CreatureProgress.Goals.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, new CompoundTag()).getOrThrow();
        helper.assertTrue(old.nether().equals(dev.primordia.neoforge.stage.CreatureProgress.Goals.NetherLair.NONE), "old saves have no Nether lair");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "nether")
    public static void netherPartEffectsFollowTheirTier(GameTestHelper helper) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 2, 2));
        Genome g = Presets.ALL.get("starter").apply(java.util.UUID.randomUUID());
        c.setGenome(GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:cinder_hide_3").orElseThrow()));
        helper.assertTrue(dev.primordia.neoforge.nether.NetherParts.tier(c, Abilities.HEATPROOF) == 3, "a tier III hide is tier 3");
        c.setGenome(GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:cinder_hide").orElseThrow()));
        helper.assertTrue(dev.primordia.neoforge.nether.NetherParts.tier(c, Abilities.HEATPROOF) == 1, "a tier I hide is tier 1");
        c.setGenome(g);
        helper.assertTrue(dev.primordia.neoforge.nether.NetherParts.tier(c, Abilities.HEATPROOF) == 0, "no hide, no tier");
        helper.succeed();
    }

    /**
     * Step 3: a tribe's first Nether rival settles below its Totem by the 8 to 1 rule without taking an Overworld
     * rival's place; once won by trade it barters, calms its species, and a second Nether rival settles.
     */
    @GameTest(template = "floor", batch = "nether")
    public static void netherRivalsSettleBelowTheTotem(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var p = TestPlayers.mock(helper);
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        var t = dev.primordia.core.tribe.Tribe.found(java.util.UUID.randomUUID(), p.getUUID(), "Deep Tribe",
                new dev.primordia.core.tribe.Tribe.Totem(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new dev.primordia.core.tribe.ChiefCopy(null, dev.primordia.core.progress.Diet.OMNIVORE, java.util.Set.of(),
                        dev.primordia.core.progress.StageGoals.Style.KINDRED), 0, 0, 0);
        t = new dev.primordia.core.tribe.Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), 0,
                java.util.List.of(new dev.primordia.core.tribe.TribeMember(java.util.UUID.randomUUID(), dev.primordia.core.tribe.TribeMember.Kind.KIN,
                        dev.primordia.core.sim.Roles.TRADER, 0)), 1, 1, 1, t.freeHatched(), t.nextFreeHatch(), 0, t.foundedDay(), 1);
        var tribes = dev.primordia.neoforge.tribe.TribeSavedData.get(server);
        tribes.put(t);
        var data = dev.primordia.neoforge.tribe.RivalSavedData.get(server);
        try {
            var first = dev.primordia.neoforge.tribe.NetherCamps.ensure(server, t);
            helper.assertTrue(first.size() == 1 && first.get(0).nether(), "one Nether rival at first, had " + first.size());
            var r = first.get(0);
            double d = Math.hypot(r.camp().x() - Math.floorDiv(at.getX(), 8), r.camp().z() - Math.floorDiv(at.getZ(), 8));
            helper.assertTrue(d <= dev.primordia.core.tribe.NetherCampRules.MAX_DISTANCE + 1, "near the spot under the Totem, " + d);
            int over = (int) dev.primordia.neoforge.tribe.Rivals.appear(server, t).stream().filter(x -> !x.nether()).count();
            helper.assertTrue(over >= 1 && over == dev.primordia.core.tribe.RivalRules.due(dev.primordia.neoforge.tribe.Rivals.config(), t.population()),
                    "the Overworld rivals still come, had " + over);
            helper.assertTrue(dev.primordia.neoforge.tribe.NetherCamps.ensure(server, t).size() == 1, "no second until the first is won");
            // Win it by trade.
            for (int i = 1; !r.pactReady() && i < 50; i++) r = r.deliver(i, (long) i * dev.primordia.core.tribe.RivalRules.DELIVERY_GAP_TICKS, true).rival();
            r = r.sealPact().rival().join(dev.primordia.core.tribe.RivalWants.JOIN).rival();
            helper.assertTrue(r.won(), "a pact, and 90, win it");
            data.put(r);
            helper.assertTrue(dev.primordia.neoforge.faction.Relations.band(p, r.species().toString()).ordinal()
                    >= dev.primordia.core.social.Reputation.Band.FRIENDLY.ordinal(), "its species is calm to the tribe");
            ItemStack hay = new ItemStack(Items.HAY_BLOCK, 3);
            helper.assertTrue(dev.primordia.neoforge.tribe.NetherCamps.barter(p, r, hay), "it barters");
            helper.assertTrue(hay.getCount() == 2, "one hay bale paid, " + hay.getCount() + " left");
            boolean gotGood = false;
            for (var g : dev.primordia.core.tribe.NetherCampRules.GOODS)
                gotGood |= p.getInventory().countItem(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                        net.minecraft.resources.ResourceLocation.parse(g.item()))) > 0;
            helper.assertTrue(gotGood, "a Nether good in return");
            helper.assertTrue(dev.primordia.neoforge.tribe.NetherCamps.ensure(server, t).size() == 2, "a second once the first is won");
            helper.assertTrue(dev.primordia.neoforge.tribe.Rivals.isAsk(dev.primordia.core.tribe.RivalRules.Ask.WATER,
                    new ItemStack(Items.WATER_BUCKET)), "a water bucket is water");
        } finally {
            dev.primordia.neoforge.tribe.Rivals.forget(server, t.id());
            tribes.remove(t.id());
        }
        helper.succeed();
    }
}
