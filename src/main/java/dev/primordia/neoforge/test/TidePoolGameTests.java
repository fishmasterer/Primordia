package dev.primordia.neoforge.test;

import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageRules.Feature;
import dev.primordia.core.tidepool.NewGeneration;
import dev.primordia.core.tidepool.SwimParts;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.form.ActiveAbilities;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tidepool.DriftFood;
import dev.primordia.neoforge.tidepool.DriftMorsel;
import dev.primordia.neoforge.tidepool.MicroSwimmer;
import dev.primordia.neoforge.tidepool.TidePool;
import dev.primordia.core.tidepool.MicroSwimmers;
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

    /** Takes the water from everything in reach of the search for another pool, so one left by an earlier test isn't found. For a batch that runs alone. */
    private static void drain(GameTestHelper helper) {
        int far = TidePoolRules.SEA_START_RANGE * 2 + 2;
        for (BlockPos b : BlockPos.betweenClosed(-far, 1, -far, far + 5, 4, far + 5))
            if (!helper.getBlockState(b).getFluidState().isEmpty()) helper.getLevel().setBlock(helper.absolutePos(b), Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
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

    // Its own batch: the pool search reaches past this test's arena, into the water other tide-pool tests build.
    @GameTest(template = "floor", batch = "tide_pool_dry")
    public static void noSeaStartWithoutWater(GameTestHelper helper) {
        // High above the arena: the pool search reaches 12 blocks, which takes in neighbouring tests' pools at floor
        // level, but only half that up and down.
        BlockPos nest = new BlockPos(3, 1 + TidePoolRules.SEA_START_RANGE, 3);
        helper.setBlock(nest, Primordia.NEST.get());
        ServerPlayer p = player(helper);
        helper.assertFalse(TidePool.startInSea(p, helper.absolutePos(nest)), "No pool, no sea start");
        helper.assertFalse(Forms.isEvolved(p), "Still unhatched");
        helper.assertTrue(TidePool.findPool(helper.getLevel(), helper.absolutePos(nest)).isEmpty(), "No pool found");
        helper.succeed();
    }

    /** Onboarding step 2: with no water by the Nest, the Sea card says how far away the nearest pool is, and which way. */
    @GameTest(template = "floor", batch = "tide_pool_hint")
    public static void seaCardPointsToWater(GameTestHelper helper) {
        pool(helper);
        BlockPos nest = new BlockPos(25, 1 + TidePoolRules.SEA_START_RANGE, 3);
        String reason = TidePool.seaBlocked(helper.getLevel(), helper.absolutePos(nest));
        BlockPos mid = helper.absolutePos(new BlockPos(3, 2, 3));
        helper.assertTrue(reason.startsWith("hatch.sea.water_at|"), "Points to water: " + reason + "; surface at the pool "
                + helper.getLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, mid.getX(), mid.getZ())
                + ", pool top " + mid.getY() + ", found " + TidePool.nearestWater(helper.getLevel(), helper.absolutePos(nest), 64));
        String[] parts = reason.split("\\|");
        helper.assertTrue(parts.length == 3 && Integer.parseInt(parts[1]) <= 26, "Distance to the pool: " + reason);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void spawnlingsSkipLandSystems(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        for (Feature f : new Feature[]{Feature.NEST_RAIDS, Feature.MIGRATION, Feature.ACTIVE_ABILITIES, Feature.SOCIAL, Feature.PACK, Feature.LAND_EDITOR})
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

    /** A tribe member (any group-owned creature) counts as its chief: it can't hurt or target a Spawnling. */
    @GameTest(template = "floor", batch = "tide_pool", timeoutTicks = 200)
    public static void tribeMembersLeaveSpawnlingsAlone(GameTestHelper helper) {
        pool(helper);
        ServerPlayer small = spawnling(helper);
        dev.primordia.neoforge.entity.CreatureEntity guard = helper.spawn(Primordia.CREATURE.get(), new BlockPos(6, 1, 6));
        guard.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()));
        guard.setNoAi(true);
        dev.primordia.neoforge.ownership.Ownership.assign(guard, dev.primordia.core.ownership.Owner.settlement(java.util.UUID.randomUUID()));
        helper.runAfterDelay(80, () -> {
            helper.assertFalse(guard.canAttack(small), "A tribe member never targets a Spawnling");
            float before = small.getHealth();
            small.hurt(guard.damageSources().mobAttack(guard), 4);
            helper.assertTrue(small.getHealth() == before, "A tribe member can't hurt a Spawnling");
            float guardBefore = guard.getHealth();
            guard.hurt(small.damageSources().playerAttack(small), 2);
            helper.assertTrue(guard.getHealth() == guardBefore, "A Spawnling can't hurt a tribe member");
            helper.succeed();
        });
    }

    // Own batches: the lost-pool search reaches into neighbouring tests' pools.
    @GameTest(template = "floor", batch = "tide_pool_gone_a")
    public static void respawnInThePoolOrOnLandIfItIsGone(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        p.moveTo(helper.absoluteVec(new Vec3(6.5, 1, 6.5)));
        TidePool.afterRespawn(p);
        helper.assertTrue(p.isInWater() || helper.getLevel().getFluidState(p.blockPosition()).is(net.minecraft.tags.FluidTags.WATER),
                "Back in the pool at " + p.blockPosition());
        for (int x = 0; x < 7; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 7; z++)
            if (!new BlockPos(x, y, z).equals(NEST)) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        drain(helper);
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
        int expected = dna + meals * TidePoolRules.MEAT_DNA + TidePoolRules.stepDna(1) + TidePoolRules.size(TidePoolRules.growthFor(1)) * TidePoolRules.SIZE_DNA;
        helper.assertTrue(Evolution.get(p).dna() == expected, "DNA " + Evolution.get(p).dna() + " vs " + expected);
        helper.succeed();
    }

    // Its own batch: since 0.16.5 the cap scales per Spawnling nearby, so other tide pool tests' Spawnlings next door
    // raised it to 20 now and then.
    @GameTest(template = "floor", batch = "tide_pool_kelp")
    public static void kelpShedsPlantBits(GameTestHelper helper) {
        pool(helper);
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.KELP_PLANT);
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.KELP);
        helper.setBlock(new BlockPos(4, 1, 4), Blocks.SEAGRASS);
        ServerPlayer p = spawnling(helper);
        // Shedding samples random blocks, so try enough times to be sure (it was flaky at 20).
        for (int i = 0; i < 400; i++) DriftFood.shed(p);
        // As far as shedding itself counts: further out lie bits from the test next door.
        int n = helper.getLevel().getEntitiesOfClass(DriftMorsel.class, p.getBoundingBox().inflate(10)).size();
        helper.assertTrue(n > 0 && n <= 10, "Plant bits drift nearby, capped: " + n);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void hurtFishDropMeat(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        var cod = helper.spawn(net.minecraft.world.entity.EntityType.COD, new BlockPos(3, 1, 3));
        cod.hurt(helper.getLevel().damageSources().magic(), 1);
        long hurtMeat = helper.getLevel().getEntitiesOfClass(DriftMorsel.class, cod.getBoundingBox().inflate(3), DriftMorsel::isMeat).size();
        helper.assertTrue(hurtMeat == 0, "Hurting a cod sheds no meat (no hit-and-release farming): " + hurtMeat);
        cod.hurt(helper.getLevel().damageSources().magic(), 100);
        long meat = helper.getLevel().getEntitiesOfClass(DriftMorsel.class, cod.getBoundingBox().inflate(3), DriftMorsel::isMeat).size();
        helper.assertTrue(meat >= 1, "A killed cod leaves meat near a Spawnling: " + meat);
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

    // ---- micro-swimmers and giants (part 4) -------------------------------------------------------------------

    private static MicroSwimmer micro(GameTestHelper helper, MicroSwimmers.Kind kind) {
        MicroSwimmer m = MicroSwimmer.create(helper.getLevel(), helper.absoluteVec(new Vec3(3.5, 1.5, 3.5)), kind);
        helper.getLevel().addFreshEntity(m);
        return m;
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void microSwimmersAreTinyAndOnlyLiveNearSpawnlings(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        MicroSwimmer g = micro(helper, MicroSwimmers.Kind.GRAZER), h = micro(helper, MicroSwimmers.Kind.HUNTER);
        g.checkDespawn();
        helper.assertTrue(g.isAlive(), "Stays near a Spawnling");
        helper.assertTrue(g.getBbHeight() < 0.3f && h.getBbHeight() < 0.5f && h.getBbHeight() > g.getBbHeight(),
                "Tiny, hunters bigger: " + g.getBbHeight() + " / " + h.getBbHeight());
        helper.assertFalse(g.shouldBeSaved(), "Never saved");
        helper.assertTrue(g.mobInteract(p, net.minecraft.world.InteractionHand.MAIN_HAND) == net.minecraft.world.InteractionResult.PASS, "Can't be befriended");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void landCreaturesIgnoreSpawnlingsAndMicroSwimmers(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        MicroSwimmer m = micro(helper, MicroSwimmers.Kind.GRAZER);
        var c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(5, 3, 5));
        c.setTarget(p);
        helper.assertTrue(c.getTarget() == null, "A land creature won't target a Spawnling");
        c.setTarget(m);
        helper.assertTrue(c.getTarget() == null, "A land creature won't target a micro-swimmer");
        MicroSwimmer hunter = micro(helper, MicroSwimmers.Kind.HUNTER);
        hunter.setTarget(p);
        helper.assertTrue(hunter.getTarget() == p, "A hunter may target a small Spawnling");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void microSwimmersPayOnlySpawnlings(GameTestHelper helper) {
        pool(helper);
        ServerPlayer small = spawnling(helper);
        ServerPlayer big = player(helper);
        NestBlock.hatch(big);
        int bigDna = Evolution.get(big).dna(), smallDna = Evolution.get(small).dna();
        MicroSwimmer a = micro(helper, MicroSwimmers.Kind.GRAZER);
        a.hurt(big.damageSources().playerAttack(big), 100);
        helper.assertTrue(!a.isAlive() && Evolution.get(big).dna() == bigDna, "A land player gets nothing for a micro-swimmer");
        MicroSwimmer b = micro(helper, MicroSwimmers.Kind.GRAZER);
        b.setHealth(0.5f); // a Spawnling's bite is its own size, so finish a worn-down one (some designs carry a point of armour)
        b.hurt(small.damageSources().playerAttack(small), 100);
        helper.assertTrue(!b.isAlive(), "The Spawnling's bite killed it");
        helper.assertTrue(Evolution.get(small).dna() == smallDna + MicroSwimmers.Kind.GRAZER.dna, "The Spawnling earns hunt DNA: "
                + (Evolution.get(small).dna() - smallDna));
        long meat = helper.getLevel().getEntitiesOfClass(DriftMorsel.class, b.getBoundingBox().inflate(3), DriftMorsel::isMeat).size();
        helper.assertTrue(meat >= 3, "It left meat: " + meat);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool", timeoutTicks = 200)
    public static void pufferfishStingHardAtSpawnlingSize(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        var puffer = helper.spawn(net.minecraft.world.entity.EntityType.PUFFERFISH, new BlockPos(4, 1, 4));
        // The puffer is only the sting's source. Left to its AI it puffs up and stings the Spawnling during the wait,
        // which left too little health for the measured sting (3 of 4 on CI), so it stays still.
        puffer.setNoAi(true);
        helper.runAfterDelay(80, () -> {
            p.invulnerableTime = 0;
            p.setHealth(p.getMaxHealth());
            float before = p.getHealth();
            p.hurt(p.damageSources().mobAttack(puffer), 2);
            float expected = Math.min(4, p.getMaxHealth() * 0.4f);
            helper.assertTrue(Math.abs(before - p.getHealth() - expected) < 0.01,
                    "A sting hurts double, capped at 40% of health: " + (before - p.getHealth()));
            helper.succeed();
        });
    }

    /** 0.15.5: a drowned neither targets nor hurts a Spawnling in the water; a beached Spawnling can be hurt. */
    @GameTest(template = "floor", batch = "tide_pool", timeoutTicks = 200)
    public static void hostilesLeaveSwimmingSpawnlingsAlone(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        var drowned = helper.spawn(net.minecraft.world.entity.EntityType.DROWNED, new BlockPos(4, 1, 4));
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(TidePool.inWater(p), "Spawnling is in the water");
            drowned.setTarget(p);
            helper.assertTrue(drowned.getTarget() != p, "A drowned won't target a swimming Spawnling");
            float before = p.getHealth();
            p.hurt(p.damageSources().mobAttack(drowned), 2);
            helper.assertTrue(p.getHealth() == before, "A drowned can't hurt a swimming Spawnling");
            p.teleportTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 1, 0.5)).x, helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 1, 0.5)).y,
                    helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 1, 0.5)).z);
            helper.runAfterDelay(2, () -> {
                helper.assertTrue(!TidePool.inWater(p), "Spawnling is beached");
                float dry = p.getHealth();
                p.invulnerableTime = 0;
                p.hurt(p.damageSources().mobAttack(drowned), 2);
                helper.assertTrue(p.getHealth() < dry, "A beached Spawnling can be hurt");
                helper.succeed();
            });
        });
    }

    /** In a batch of its own so no other test's Spawnling is near. */
    @GameTest(template = "floor", batch = "tide_pool_alone")
    public static void microSwimmersLeaveWithoutSpawnlings(GameTestHelper helper) {
        pool(helper);
        MicroSwimmer lonely = micro(helper, MicroSwimmers.Kind.GRAZER);
        lonely.checkDespawn();
        helper.assertFalse(lonely.isAlive(), "No Spawnling near: gone");
        helper.succeed();
    }

    // ---- Swim Editor and crawling ashore (part 5) ---------------------------------------------------------------

    private static dev.primordia.core.genome.Genome withPart(dev.primordia.core.genome.Genome g, String part, double seg, double angle, boolean mirror) {
        var parts = new java.util.ArrayList<>(g.parts());
        parts.add(new dev.primordia.core.genome.PartPlacement(part, seg, angle, dev.primordia.core.anim.Vec3.ZERO, 1.0, mirror));
        return g.withParts(parts);
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void swimEditorTakesOnlyGrownSwimParts(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        helper.assertFalse(TidePool.openSwimEditorByKey(p), "B alone doesn't open the Swim Editor: a mate comes first");
        helper.assertTrue(TidePool.openSwimEditor(p), "Swim Editor opens in water");
        var body = Forms.genome(p).orElseThrow();
        var fins = withPart(body, "primordia:fin_side", 0.6, 90, true);
        helper.assertFalse(dev.primordia.neoforge.network.SaveGenomePayload.applySelfEdit(p, fins).ok(), "Side fins wait for step 1");
        while (TidePool.data(p).step() < 1) DriftFood.eat(p, false);
        helper.assertFalse(dev.primordia.neoforge.network.SaveGenomePayload.applySelfEdit(p, fins).ok(), "Saving a new body needs a mate");
        dev.primordia.neoforge.tidepool.Mates.markMet(p);
        var r = dev.primordia.neoforge.network.SaveGenomePayload.applySelfEdit(p, fins);
        helper.assertTrue(r.ok(), "Side fins at step 1: " + r.message());
        helper.assertTrue(Stages.isSpawnling(p) && Forms.genome(p).orElseThrow().parts().stream().anyMatch(x -> x.partId().equals("primordia:fin_side")),
                "Still a Spawnling, now with side fins");
        Evolution.set(p, Evolution.get(p).unlock("primordia:leg_stout"));
        var legs = withPart(Forms.genome(p).orElseThrow(), "primordia:leg_stout", 0.5, 90, true);
        helper.assertFalse(dev.primordia.neoforge.network.SaveGenomePayload.applySelfEdit(p, legs).ok(), "No land legs in the sea");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void dryingOutWashesYouBackWithoutDying(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        p.moveTo(helper.absoluteVec(new Vec3(6.5, 3, 6.5)));
        helper.assertTrue(TidePool.beached(p), "On land a Spawnling is beached: " + p.blockPosition() + " " + helper.getLevel().getFluidState(p.blockPosition()) + " creative=" + p.isCreative() + " spawnling=" + Stages.isSpawnling(p) + " eye=" + p.getEyePosition());
        helper.assertFalse(TidePool.data(p).moisture() < dev.primordia.core.tidepool.TidePoolRules.MOISTURE_MAX, "Starts full");
        float hp = p.getHealth();
        TidePool.set(p, TidePool.data(p).withMoisture(0));
        TidePool.washBack(p);
        helper.assertTrue(helper.getLevel().getFluidState(p.blockPosition()).is(net.minecraft.tags.FluidTags.WATER), "Washed back into the pool at " + p.blockPosition());
        helper.assertTrue(TidePool.data(p).moisture() == dev.primordia.core.tidepool.TidePoolRules.MOISTURE_MAX, "Moisture refilled");
        helper.assertTrue(p.isAlive() && p.getHealth() == hp && Stages.isSpawnling(p), "No damage, no death, still a Spawnling");
        helper.assertFalse(TidePool.beached(p), "In water it isn't beached");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void aBlockedPoolSpotFindsTheWaterAgain(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        BlockPos saved = TidePool.data(p).pool().orElseThrow().pos();
        helper.getLevel().setBlockAndUpdate(saved, Blocks.STONE.defaultBlockState());
        p.moveTo(helper.absoluteVec(new Vec3(6.5, 1, 6.5)));
        TidePool.afterRespawn(p);
        helper.assertTrue(Stages.isSpawnling(p), "Still a Spawnling with all its growth");
        helper.assertTrue(helper.getLevel().getFluidState(p.blockPosition()).is(net.minecraft.tags.FluidTags.WATER), "Back in the water at " + p.blockPosition());
        helper.assertFalse(TidePool.data(p).pool().orElseThrow().pos().equals(saved), "The pool moved to water nearby");
        helper.succeed();
    }

    /** New players can't be hurt for their first 3 seconds, so the check waits that out. */
    @GameTest(template = "floor", batch = "tide_pool", timeoutTicks = 200)
    public static void aBeachedSpawnlingIsFairGame(GameTestHelper helper) {
        pool(helper);
        ServerPlayer small = spawnling(helper);
        ServerPlayer owner = player(helper);
        NestBlock.hatch(owner);
        CreatureEntity pet = helper.spawn(Primordia.CREATURE.get(), new BlockPos(6, 3, 0));
        pet.tame(owner);
        pet.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(owner.getUUID()));
        helper.runAfterDelay(80, () -> {
            float before = small.getHealth();
            small.hurt(small.damageSources().mobAttack(pet), 2);
            helper.assertTrue(small.getHealth() == before, "In the water a pet can't hurt a Spawnling");
            small.moveTo(helper.absoluteVec(new Vec3(6.5, 3, 6.5)));
            small.hurt(small.damageSources().mobAttack(pet), 2);
            helper.assertTrue(small.getHealth() < before, "Beached, a pet can hurt a Spawnling");
            helper.succeed();
        });
    }

    /** New players can't be hurt for their first 3 seconds, so the check waits that out. */
    @GameTest(template = "floor", batch = "tide_pool", timeoutTicks = 200)
    public static void monstersLeaveSpawnlingsInWaterAlone(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        var drowned = helper.spawn(net.minecraft.world.entity.EntityType.DROWNED, new BlockPos(3, 1, 3));
        drowned.setTarget(p);
        helper.assertTrue(drowned.getTarget() == null, "A drowned won't target a Spawnling in water");
        helper.runAfterDelay(80, () -> {
            float before = p.getHealth();
            p.hurt(p.damageSources().mobAttack(drowned), 3);
            helper.assertTrue(p.getHealth() == before, "A drowned can't hurt it in water");
            p.moveTo(helper.absoluteVec(new Vec3(6.5, 3, 6.5)));
            p.hurt(p.damageSources().mobAttack(drowned), 3);
            helper.assertTrue(p.getHealth() < before, "Beached, it can");
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void twoTeamedSpawnlingsPlayTogether(GameTestHelper helper) {
        pool(helper);
        ServerPlayer a = spawnling(helper);
        ServerPlayer b = player(helper);
        dev.primordia.neoforge.team.Teams.offer(a, b);
        dev.primordia.neoforge.team.Teams.offer(b, a);
        try {
            helper.assertTrue(dev.primordia.neoforge.team.Teams.allied(a, b), "Teamed");
            helper.assertTrue(TidePool.startInSea(b, helper.absolutePos(NEST)), "The friend hatches too");
            helper.assertTrue(TidePool.data(a).pool().equals(TidePool.data(b).pool()), "Teammates share a pool");
            b.moveTo(a.position());
            helper.assertTrue(TidePool.spawnlingsNear(a, 8) == 2, "Both count towards the food and life caps");
            Forms.knockDownForTest(b);
            helper.assertTrue(Forms.isDowned(b), "Knocked down");
            TidePool.reviveByTouch(a, 20);
            helper.assertTrue(Forms.isDowned(b), "Not yet: it takes two seconds of touch");
            TidePool.reviveByTouch(a, 20);
            helper.assertFalse(Forms.isDowned(b), "Revived by touch, no food needed");
        } finally {
            dev.primordia.neoforge.team.Teams.leave(a);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void aMateIsNeverAcrossLand(GameTestHelper helper) {
        pool(helper);
        // A wall of sand across the pool at x = 3: the far side is water, but not swimmable from here.
        for (int y = 1; y <= 2; y++) for (int z = 1; z <= 5; z++) helper.setBlock(new BlockPos(3, y, z), Blocks.SAND);
        var level = helper.getLevel();
        helper.assertFalse(dev.primordia.neoforge.tidepool.Mates.swimmable(level, helper.absoluteVec(new Vec3(1.5, 1.5, 2.5)), helper.absoluteVec(new Vec3(4.5, 1.5, 2.5))),
                "Not across a sandbar");
        helper.assertTrue(dev.primordia.neoforge.tidepool.Mates.swimmable(level, helper.absoluteVec(new Vec3(1.5, 1.5, 1.5)), helper.absoluteVec(new Vec3(2.5, 1.5, 5.5))),
                "Open water is swimmable");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void aWaitingMateSwimsToYou(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        p.moveTo(helper.absoluteVec(new Vec3(1.5, 1.5, 1.5)));
        var mate = dev.primordia.neoforge.tidepool.MicroSwimmer.createMate(helper.getLevel(), helper.absoluteVec(new Vec3(5.5, 1.5, 5.5)), Forms.genome(p).orElseThrow(), p);
        helper.getLevel().addFreshEntity(mate);
        dev.primordia.neoforge.tidepool.Mates.waitFor(p, mate);
        double start = mate.distanceTo(p);
        mate.tickCount = dev.primordia.core.tidepool.TidePoolRules.MATE_PATIENCE; // as if it had waited
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(mate.distanceTo(p) < start - 0.5, "Swam closer: " + start + " -> " + mate.distanceTo(p)
                    + " owner=" + (helper.getLevel().getPlayerByUUID(p.getUUID()) != null) + " water=" + mate.isInWater() + " ticks=" + mate.tickCount);
            dev.primordia.neoforge.tidepool.Mates.forget(p);
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void callingAMateLetsYouEvolveOnce(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        Evolution.set(p, Evolution.get(p).withDna(0));
        helper.assertFalse(dev.primordia.neoforge.tidepool.Mates.call(p), "No mate without enough DNA");
        Evolution.set(p, Evolution.get(p).withDna(dev.primordia.core.tidepool.TidePoolRules.MATE_CALL_DNA + 40));
        helper.assertTrue(dev.primordia.neoforge.tidepool.Mates.call(p), "Enough DNA calls a mate");
        helper.assertFalse(dev.primordia.neoforge.tidepool.Mates.call(p), "One mate at a time");
        // This player's own mate: the other Tide Pool tests run alongside, and their mates can be within 16 blocks.
        var mate = p.serverLevel().getEntitiesOfClass(dev.primordia.neoforge.tidepool.MicroSwimmer.class, p.getBoundingBox().inflate(16),
                m -> m.isMateOf(p)).stream().findFirst();
        helper.assertTrue(mate.isPresent(), "The mate appears nearby");
        helper.assertFalse(mate.get().hurt(p.damageSources().playerAttack(p), 100), "The mate can't be hurt");
        helper.runAfterDelay(15, () -> {
            // Swim to the mate now: it bobs and drifts during the wait, and a mock player isn't ticked.
            p.teleportTo(mate.get().getX(), mate.get().getY(), mate.get().getZ());
            dev.primordia.neoforge.tidepool.Mates.checkMeet(p); // mock players aren't ticked
            helper.assertTrue(dev.primordia.neoforge.tidepool.Mates.met(p), "Swimming to the mate meets it");
            helper.assertTrue(p.getPersistentData().getBoolean("primordia_mate_met"), "A met mate is saved with the player");
            helper.assertFalse(mate.get().isAlive(), "The mate is gone once met");
            var body = Forms.genome(p).orElseThrow();
            var bigger = body.withParts(body.parts().stream().map(x -> x.partId().equals("primordia:fin_tail")
                    ? new dev.primordia.core.genome.PartPlacement(x.partId(), x.seg(), x.angleDeg(), x.offset(), 1.4, x.mirror()) : x).toList());
            var r = dev.primordia.neoforge.network.SaveGenomePayload.applySelfEdit(p, bigger);
            helper.assertTrue(r.ok(), "One save after meeting: " + r.message());
            helper.assertFalse(dev.primordia.neoforge.tidepool.Mates.met(p), "The mate is used up by the save");
            helper.assertFalse(p.getPersistentData().getBoolean("primordia_mate_met"), "...and cleared from the save");
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void crawlingAshoreMakesAFounderCreature(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        var species = Forms.get(p).speciesId().orElseThrow();
        helper.assertFalse(TidePool.crawlAshore(p), "Not before full size");
        while (TidePool.data(p).step() < TidePoolRules.STEPS) DriftFood.eat(p, true);
        int dna = Evolution.get(p).dna();
        helper.assertTrue(TidePool.crawlAshore(p), "Crawls ashore at full size");
        helper.assertFalse(Stages.isSpawnling(p), "No longer a Spawnling");
        helper.assertTrue(Forms.get(p).stage().equals(Stage.CREATURE), "In the creature stage: " + Forms.get(p).stage());
        helper.assertTrue(Stages.progress(p).finished(Stage.TIDE_POOL), "Tide Pool recorded as finished");
        helper.assertTrue(dev.primordia.neoforge.stage.Transitions.has(p, dev.primordia.neoforge.stage.Transitions.ASHORE), "Crawling ashore gives its advancement");
        helper.assertTrue(dev.primordia.neoforge.stage.Lineage.rows(p).size() == 1 && dev.primordia.neoforge.stage.Lineage.active(p).isPresent(),
                "Crawling ashore leaves a Lineage row whose mark is live on land: " + dev.primordia.neoforge.stage.Lineage.rows(p));
        helper.assertTrue(Evolution.get(p).dna() == dna + TidePoolRules.CRAWL_OUT_DNA, "Crawl-out DNA");
        var land = Forms.genome(p).orElseThrow();
        helper.assertTrue(Forms.diet(p) == dev.primordia.core.progress.Diet.CARNIVORE, "A meat eater lands a carnivore: " + Forms.diet(p));
        helper.assertTrue(land.parts().stream().anyMatch(x -> x.partId().equals("primordia:leg_stout")), "Grew legs");
        helper.assertTrue(Forms.get(p).founderGenome().orElseThrow().equals(land), "The land body is the founder");
        var record = dev.primordia.neoforge.species.SpeciesRegistry.get(helper.getLevel().getServer()).find(species).orElseThrow();
        helper.assertTrue(record.founderBody().equals(land) && record.stage().equals(Stage.CREATURE), "Species record follows");
        helper.assertTrue(Evolution.get(p).unlockedParts().contains("primordia:leg_stout"), "Its new parts are unlocked");
        helper.assertTrue(Stages.allows(p, Feature.LAND_EDITOR) && Stages.allows(p, Feature.PACK), "Land systems open up");
        helper.assertTrue(p.getAttributeValue(Attributes.SCALE) >= TidePoolRules.scale(5) - 1e-6, "At least full Spawnling size");
        helper.assertTrue(p.getArmorValue() >= 0 && p.getMaxHealth() > TidePool.health(5) - 1, "Land stats apply");
        var hud = dev.primordia.neoforge.hud.HudSync.build(p);
        helper.assertTrue(!hud.goals().isEmpty() && hud.packLimit() > 0, "The land HUD has goals and a pack: " + hud.goals());
        helper.succeed();
    }

    /** A Spawnling can't bite land creatures (no risk-free part farming), and full grown, food pays no DNA. */
    @GameTest(template = "floor", batch = "tide_pool")
    public static void spawnlingsCantFarmLandOrFullSize(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = spawnling(helper);
        var land = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 4));
        land.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID()));
        land.setNoAi(true);
        float hp = land.getHealth();
        land.hurt(helper.getLevel().damageSources().playerAttack(p), 2);
        helper.assertTrue(land.getHealth() == hp, "A Spawnling's bite does nothing to a land creature");
        var d = TidePool.data(p);
        TidePool.set(p, d.withGrowth(dev.primordia.core.tidepool.TidePoolRules.fullGrowth()));
        int before = dev.primordia.neoforge.data.Evolution.get(p).lifetimeDna();
        DriftFood.eat(p, false);
        DriftFood.eat(p, true);
        helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(p).lifetimeDna() == before, "Full grown, Drift Food pays no DNA");
        helper.succeed();
    }

    // ---- a new generation ---------------------------------------------------------------------------------------

    /** A land player who hatched at the test Nest and owns it. */
    private static ServerPlayer landOwner(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        NestBlock.hatchOnLand(p, helper.absolutePos(NEST));
        nest(helper).claim(p);
        return p;
    }

    private static dev.primordia.neoforge.entity.NestBlockEntity nest(GameTestHelper helper) {
        return (dev.primordia.neoforge.entity.NestBlockEntity) helper.getBlockEntity(NEST);
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void newGenerationNeedsACreatureAtItsOwnPool(GameTestHelper helper) {
        pool(helper);
        ServerPlayer owner = landOwner(helper);
        helper.assertTrue(TidePool.newGenerationBlocked(owner, nest(helper)).isEmpty(), "A creature at its own pool may: " + TidePool.newGenerationBlocked(owner, nest(helper)));
        ServerPlayer guest = player(helper);
        NestBlock.hatch(guest);
        helper.assertTrue(TidePool.newGenerationBlocked(guest, nest(helper)).equals(NewGeneration.NOT_OWNER), "Not from someone else's Nest");
        helper.assertFalse(TidePool.startNewGeneration(guest, nest(helper)), "Guest can't start one");
        helper.assertFalse(Stages.isSpawnling(guest), "Guest stays on land");
        ServerPlayer human = player(helper);
        helper.assertTrue(TidePool.newGenerationBlocked(human, nest(helper)).equals(NewGeneration.STAGE), "Not before hatching");
        helper.succeed();
    }

    /**
     * The Starseed (Voyage's reward): only the one who rekindled the Kiln can use it, it needs no Nest, and the
     * generation it hatches crawls ashore back into the stage it left, not the creature stage.
     */
    @GameTest(template = "floor", batch = "tide_pool")
    public static void starseedHatchesAKindlerByWaterAndReturnsThemToTheirStage(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = landOwner(helper);
        var parent = Forms.genome(p).orElseThrow();
        helper.assertTrue(TidePool.starseedBlocked(p).equals(NewGeneration.NOT_KINDLER), "A borrowed Starseed does nothing: " + TidePool.starseedBlocked(p));
        helper.assertFalse(TidePool.startStarseed(p), "So it doesn't start");
        // They finish every stage and rekindle the Kiln.
        for (String s : java.util.List.of(Stage.CREATURE, Stage.TRIBE, Stage.CIVILIZATION)) Stages.markCompleted(p, s);
        p.setData(Primordia.FORM, Forms.get(p).withStage(Stage.VOYAGE));
        dev.primordia.neoforge.stage.Lineage.voyageDone(p, true);
        Stages.markCompleted(p, Stage.VOYAGE);
        helper.assertTrue(TidePool.starseedBlocked(p).isEmpty(), "The Kindler may, by water: " + TidePool.starseedBlocked(p));
        helper.assertTrue(TidePool.startStarseed(p), "Starts a new generation with no Nest asked");
        helper.assertTrue(Stages.isSpawnling(p) && Forms.genome(p).orElseThrow().generation() == parent.generation() + 1, "A Spawnling, one generation on");
        helper.assertTrue(TidePool.starseedBlocked(p).equals(NewGeneration.STARSEED_BODY), "Not twice at once");
        var diet = dev.primordia.core.progress.Diet.of(parent, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
        for (int i = 0; TidePool.data(p).step() < TidePoolRules.STEPS; i++)
            DriftFood.eat(p, diet == dev.primordia.core.progress.Diet.CARNIVORE || (diet != dev.primordia.core.progress.Diet.HERBIVORE && i % 2 == 0));
        helper.assertTrue(TidePool.crawlAshore(p), "Crawls ashore at full size");
        helper.assertTrue(!Stages.isSpawnling(p) && Forms.get(p).stage().equals(Stage.VOYAGE), "Back in Voyage, not the creature stage: " + Forms.get(p).stage());
        helper.assertTrue(Forms.genome(p).orElseThrow().id().equals(parent.id()), "In the parent's body");
        helper.assertTrue(dev.primordia.neoforge.stage.Lineage.rows(p).stream().anyMatch(r -> r.mark() == dev.primordia.core.lineage.LineageRules.Mark.KINDLER), "Lineage carried");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void newGenerationHatchesInThePoolAndGrowsBackIntoItsBody(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = landOwner(helper);
        var parent = Forms.genome(p).orElseThrow();
        var species = Forms.get(p).speciesId().orElseThrow();
        var founder = Forms.get(p).founderGenome().orElseThrow();
        Evolution.set(p, Evolution.get(p).addDna(50));
        int level = Evolution.get(p).level();
        CreatureEntity pet = helper.spawn(Primordia.CREATURE.get(), new BlockPos(6, 1, 6));
        pet.tame(p);
        pet.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()));

        helper.assertTrue(TidePool.startNewGeneration(p, nest(helper)), "Starts a new generation");
        helper.assertTrue(Stages.isSpawnling(p), "A Spawnling again");
        var hatchling = Forms.genome(p).orElseThrow();
        helper.assertTrue(hatchling.id().equals(parent.id()) && Forms.get(p).speciesId().orElseThrow().equals(species), "Same species");
        helper.assertTrue(hatchling.generation() == parent.generation() + 1, "One generation on: " + hatchling.generation());
        helper.assertTrue(TidePool.data(p).parent().orElseThrow().equals(parent), "The parent body is kept");
        helper.assertTrue(p.getAttributeValue(Attributes.SCALE) < TidePoolRules.scale(1), "Hatchling size");
        helper.assertTrue(helper.getLevel().getFluidState(p.blockPosition()).is(net.minecraft.tags.FluidTags.WATER), "In the pool at " + p.blockPosition());
        helper.assertTrue(!pet.isAlive() && dev.primordia.neoforge.nest.CreatureStorage.get(p.server).size(p.getUUID()) == 1, "The pack goes to storage");
        var record = dev.primordia.neoforge.species.SpeciesRegistry.get(helper.getLevel().getServer()).find(species).orElseThrow();
        helper.assertTrue(record.stage().equals(Stage.CREATURE) && record.body().equals(parent), "The species stays a land creature");
        helper.assertFalse(Stages.allows(p, Feature.PACK) || Stages.allows(p, Feature.LAND_EDITOR), "Land systems wait");

        // Grow up on the same food the parent's mouth eats, so the body comes back unchanged.
        var diet = dev.primordia.core.progress.Diet.of(parent, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
        for (int i = 0; TidePool.data(p).step() < TidePoolRules.STEPS; i++)
            DriftFood.eat(p, diet == dev.primordia.core.progress.Diet.CARNIVORE || (diet != dev.primordia.core.progress.Diet.HERBIVORE && i % 2 == 0));
        int dna = Evolution.get(p).dna();
        helper.assertTrue(TidePool.crawlAshore(p), "Crawls ashore at full size");
        helper.assertFalse(Stages.isSpawnling(p), "No longer a Spawnling");
        helper.assertTrue(Forms.get(p).stage().equals(Stage.CREATURE), "Back in the creature stage: " + Forms.get(p).stage());
        var land = Forms.genome(p).orElseThrow();
        helper.assertTrue(land.id().equals(parent.id()) && land.segments().equals(parent.segments()) && land.paint().equals(parent.paint()), "The parent's body");
        helper.assertTrue(land.generation() == parent.generation() + 1, "One generation on");
        helper.assertTrue(Forms.get(p).founderGenome().orElseThrow().equals(founder), "The founder is unchanged");
        record = dev.primordia.neoforge.species.SpeciesRegistry.get(helper.getLevel().getServer()).find(species).orElseThrow();
        helper.assertTrue(record.founderBody().equals(founder) && record.body().equals(land), "Species record: same founder, new body");
        helper.assertTrue(Evolution.get(p).dna() == dna + TidePoolRules.CRAWL_OUT_DNA, "Crawl-out DNA");
        helper.assertTrue(Evolution.get(p).level() >= level, "Level kept");
        helper.assertTrue(TidePool.data(p).parent().isEmpty(), "Spawnling data cleared");
        helper.assertTrue(Stages.allows(p, Feature.PACK) && Stages.allows(p, Feature.LAND_EDITOR), "Land systems again");
        helper.assertTrue(p.getAttributeValue(Attributes.SCALE) >= TidePoolRules.scale(5) - 1e-6, "Land size");
        helper.succeed();
    }

    /**
     * A player who came through the Tide Pool has it in their finished stages. Logging in mid new generation used to
     * run the stage catch-up, which saw "in the finished Tide Pool" and made them a creature in the hatchling's body.
     */
    @GameTest(template = "floor", batch = "tide_pool")
    public static void newGenerationSurvivesALogin(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = landOwner(helper);
        var d = Evolution.get(p);
        var done = new java.util.HashSet<>(d.stages().completed());
        done.add(Stage.TIDE_POOL);
        Evolution.set(p, d.withStages(d.stages().withCompleted(done)));
        helper.assertTrue(TidePool.startNewGeneration(p, nest(helper)), "Starts a new generation");
        var hatchling = Forms.genome(p).orElseThrow();
        Stages.loggedIn(p);
        helper.assertTrue(Stages.isSpawnling(p) && Forms.get(p).stage().equals(Stage.TIDE_POOL), "Still a Spawnling after logging in: " + Forms.get(p).stage());
        helper.assertTrue(Forms.genome(p).orElseThrow().equals(hatchling) && TidePool.data(p).newGeneration(), "Same hatchling, parent kept");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool")
    public static void newGenerationByAccidentIsUndone(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = landOwner(helper);
        var before = Forms.get(p);
        helper.assertFalse(TidePool.undoNewGeneration(p), "Nothing to undo on land");
        helper.assertTrue(TidePool.startNewGeneration(p, nest(helper)), "Starts a new generation");
        helper.assertTrue(TidePool.undoNewGeneration(p), "It is undone");
        helper.assertTrue(Forms.get(p).equals(before), "Everything of the body and its stage is as it was: " + Forms.get(p));
        helper.assertFalse(TidePool.data(p).newGeneration(), "No parent is kept");
        helper.assertTrue(p.getHealth() == p.getMaxHealth() && p.blockPosition().closerThan(helper.absolutePos(NEST), 3), "Well, and by the Nest: " + p.blockPosition());
        helper.assertTrue(TidePool.newGenerationBlocked(p, nest(helper)).isEmpty(), "And may start one again");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tide_pool_gone_b")
    public static void newGenerationWithoutAPoolReturnsToItsBody(GameTestHelper helper) {
        pool(helper);
        ServerPlayer p = landOwner(helper);
        var parent = Forms.genome(p).orElseThrow();
        helper.assertTrue(TidePool.startNewGeneration(p, nest(helper)), "Starts a new generation");
        drain(helper);
        TidePool.afterRespawn(p);
        helper.assertFalse(Stages.isSpawnling(p), "Pool gone: no longer a Spawnling");
        helper.assertTrue(Forms.genome(p).orElseThrow().equals(parent), "Back in the parent's body, not a new starter");
        helper.assertTrue(Forms.get(p).stage().equals(Stage.CREATURE), "In the creature stage");
        helper.succeed();
    }
}
