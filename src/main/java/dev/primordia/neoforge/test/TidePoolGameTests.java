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
}
