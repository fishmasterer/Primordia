package dev.primordia.neoforge.test;

import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageRules.Feature;
import dev.primordia.core.tidepool.SwimParts;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.form.ActiveAbilities;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tidepool.DriftFood;
import dev.primordia.neoforge.tidepool.DriftMorsel;
import dev.primordia.neoforge.tidepool.TidePool;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The Tide Pool in a real world: sea starts, the Spawnling body, stage gating, damage across stages, respawning. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TidePoolGameTests {
    private TidePoolGameTests() {}

    private static final BlockPos NEST = new BlockPos(0, 1, 0);

    /** A 5x5x2 pool in the template with a Nest at its corner. */
    private static void pool(GameTestHelper helper) {
        for (int x = 0; x < 7; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 7; z++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = 1; x <= 5; x++) for (int y = 1; y <= 2; y++) for (int z = 1; z <= 5; z++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        helper.setBlock(NEST, Primordia.NEST.get());
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(0.5, 2, 0.5)));
        return p;
    }

    private static ServerPlayer spawnling(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        helper.assertTrue(TidePool.startInSea(p, helper.absolutePos(NEST)), "Sea start by a pool");
        return p;
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void seaStartMakesASpawnlingInThePool(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        helper.assertTrue(Stages.isSpawnling(p) && Forms.get(p).stage().equals(Stage.TIDE_POOL), "In the tide pool stage: " + Forms.get(p).stage());
        helper.assertTrue(helper.getLevel().getFluidState(p.blockPosition()).is(net.minecraft.tags.FluidTags.WATER), "Hatched in the water at " + p.blockPosition());
        double scale = p.getAttributeValue(Attributes.SCALE);
        helper.assertTrue(Math.abs(scale - TidePoolRules.scale(0)) < 1e-6, "Hatchling scale: " + scale);
        helper.assertTrue(p.getBbHeight() < 0.25f && p.getBbWidth() < 0.25f, "Tiny hitbox: " + p.getBbWidth() + " x " + p.getBbHeight());
        helper.assertTrue(p.getMaxHealth() == (float) TidePool.health(0), "Hatchling health: " + p.getMaxHealth());
        helper.assertTrue(Evolution.get(p).unlockedParts().containsAll(SwimParts.unlockedAt(0)), "Step-0 swim parts unlocked");
        helper.assertTrue(TidePool.data(p).pool().isPresent(), "Pool remembered");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void noSeaStartWithoutWater(GameTestHelper helper) {
        for (int x = 0; x < 7; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 7; z++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        helper.setBlock(NEST, Primordia.NEST.get());
        ServerPlayer p = player(helper);
        helper.assertFalse(TidePool.startInSea(p, helper.absolutePos(NEST)), "No pool, no sea start");
        helper.assertFalse(Forms.isEvolved(p), "Still unhatched");
        helper.assertTrue(TidePool.findPool(helper.getLevel(), helper.absolutePos(NEST)).isEmpty(), "No pool found");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void spawnlingsSkipLandSystems(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        for (Feature f : new Feature[]{Feature.RAIDS, Feature.MIGRATION, Feature.ACTIVE_ABILITIES, Feature.SOCIAL, Feature.PACK, Feature.LAND_EDITOR})
            helper.assertFalse(Stages.allows(p, f), "Spawnling has no " + f);
        helper.assertFalse(ActiveAbilities.use(p, 0), "No ability keys");
        helper.assertFalse(Primordia.openSelfEditor(p), "No land editor");
        int before = Evolution.get(p).dna();
        Progression.giveDna(p, 20, "hunt");
        helper.assertTrue(Evolution.get(p).dna() == before, "No land DNA");
        Progression.giveDna(p, 5, TidePool.DNA_DRIFT);
        helper.assertTrue(Evolution.get(p).dna() == before + 5, "Tide Pool DNA counts");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void gearDoesNothingForASpawnling(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(p.getArmorValue() == 0, "Armour does nothing: " + p.getArmorValue());
            helper.succeed();
        });
    }

    /** New players can't be hurt for their first 3 seconds, so the checks wait that out. */
    @GameTest(template = "floor", batch = "tide_pool", timeoutTicks = 200)
    public static void spawnlingsAndLandPlayersCannotHurtEachOther(GameTestHelper helper) {
        pool(helper);
        ServerPlayer small = spawnling(helper);
        ServerPlayer big = player(helper);
        NestBlock.hatch(big);
        helper.runAfterDelay(80, () -> {
            float before = small.getHealth();
            small.hurt(big.damageSources().playerAttack(big), 4);
            helper.assertTrue(small.getHealth() == before, "A creature can't hurt a Spawnling");
            float bigBefore = big.getHealth();
            big.hurt(small.damageSources().playerAttack(small), 4);
            helper.assertTrue(big.getHealth() == bigBefore, "A Spawnling can't hurt a creature");
            boolean hurt = small.hurt(small.damageSources().magic(), 2);
            helper.assertTrue(hurt && small.getHealth() < before, "The world can still hurt a Spawnling: " + small.getHealth() + "/" + before);
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void respawnInThePoolOrOnLandIfItIsGone(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        p.moveTo(helper.absoluteVec(new Vec3(6.5, 1, 6.5)));
        TidePool.afterRespawn(p);
        helper.assertTrue(p.isInWater() || helper.getLevel().getFluidState(p.blockPosition()).is(net.minecraft.tags.FluidTags.WATER),
                "Back in the pool at " + p.blockPosition());
        for (int x = 0; x < 7; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 7; z++)
            if (!new BlockPos(x, y, z).equals(NEST)) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        TidePool.afterRespawn(p);
        helper.assertFalse(Stages.isSpawnling(p), "Pool gone: no longer a Spawnling");
        helper.assertTrue(Forms.isEvolved(p) && Forms.get(p).stage().equals(Stage.CREATURE), "Hatched on land instead");
        helper.assertTrue(p.getAttributeValue(Attributes.SCALE) > TidePoolRules.scale(5), "Land size again");
        helper.succeed();
    }

    // ---- Drift Food (part 3) -----------------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "tide_pool", timeoutTicks = 100)
    public static void swimmingIntoDriftFoodEatsIt(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        DriftMorsel m = DriftFood.spawn(helper.getLevel(), p.position().add(0, 0.05, 0), false);
        helper.runAfterDelay(2, () -> {
            DriftFood.eatNearby(p); // what the Spawnling's tick does (mock players aren't ticked)
            helper.assertFalse(m.isAlive(), "The bit was eaten");
            helper.assertTrue(TidePool.data(p).growth() == TidePoolRules.PLANT_GROWTH, "Grew by a plant bit: " + TidePool.data(p).growth());
            helper.assertTrue(TidePool.data(p).food().plant() == 1, "Logged a plant meal");
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void growthStepsMakeYouBiggerAndUnlockParts(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        int dna = Evolution.get(p).dna();
        double scale = p.getAttributeValue(Attributes.SCALE);
        while (TidePool.data(p).step() < 1) DriftFood.eat(p, true);
        helper.assertTrue(p.getAttributeValue(Attributes.SCALE) > scale, "Bigger after step 1");
        helper.assertTrue(p.getMaxHealth() == (float) TidePool.health(1), "More health after step 1");
        helper.assertTrue(Evolution.get(p).unlockedParts().containsAll(SwimParts.newAt(1)), "Step-1 swim parts unlocked");
        int meals = TidePool.data(p).food().meat();
        int expected = dna + meals * TidePoolRules.MEAT_DNA + TidePoolRules.stepDna(1);
        helper.assertTrue(Evolution.get(p).dna() == expected, "DNA " + Evolution.get(p).dna() + " vs " + expected);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void kelpShedsPlantBits(GameTestHelper helper) {
        pool(helper);
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.KELP_PLANT);
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.KELP);
        helper.setBlock(new BlockPos(4, 1, 4), Blocks.SEAGRASS);
        ServerPlayer p = spawnling(helper);
        for (int i = 0; i < 20; i++) DriftFood.shed(p);
        int n = helper.getLevel().getEntitiesOfClass(DriftMorsel.class, p.getBoundingBox().inflate(12)).size();
        helper.assertTrue(n > 0 && n <= 10, "Plant bits drift nearby, capped: " + n);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void hurtFishDropMeat(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        var cod = helper.spawn(net.minecraft.world.entity.EntityType.COD, new BlockPos(3, 1, 3));
        cod.hurt(helper.getLevel().damageSources().magic(), 1);
        long meat = helper.getLevel().getEntitiesOfClass(DriftMorsel.class, cod.getBoundingBox().inflate(3), DriftMorsel::isMeat).size();
        helper.assertTrue(meat >= 1, "A hurt cod sheds meat near a Spawnling: " + meat);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void aPlantMouthWontEatMeat(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        var g = Forms.genome(p).orElseThrow();
        var parts = new java.util.ArrayList<>(g.parts());
        parts.replaceAll(pl -> pl.partId().equals("primordia:mouth_basic")
                ? new dev.primordia.core.genome.PartPlacement("primordia:mouth_filter", pl.seg(), pl.angleDeg(), pl.offset(), pl.scale(), pl.mirror()) : pl);
        p.setData(Primordia.FORM, Forms.get(p).withBody(java.util.Optional.of(g.withParts(parts))));
        helper.assertFalse(DriftFood.eat(p, true), "Filter mouth refuses meat");
        helper.assertTrue(DriftFood.eat(p, false), "Filter mouth eats plants");
        helper.succeed();
    }
}
