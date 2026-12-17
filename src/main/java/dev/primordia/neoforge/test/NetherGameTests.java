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
        var p = helper.makeMockServerPlayerInLevel();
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
}
