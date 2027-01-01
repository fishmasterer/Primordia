package dev.primordia.neoforge.test;

import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.apexmove.ApexPowers;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.stage.CreatureProgress.Goals.Hunts;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** The apexes' own moves ({@link ApexPowers}): when they are a player's to use, what each does, and whom they leave alone. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ApexMoveGameTests {
    private ApexMoveGameTests() {}

    /** Far over the ground, so that nothing of another test is near. */
    private static final int UP = 40;

    /** Somebody in the Tribe stage who has dealt with these lands' apexes, on a floor of stone, looking along +z. */
    private static ServerPlayer with(GameTestHelper helper, ApexMove... moves) {
        for (int x = -3; x < 11; x++) for (int z = 0; z < 22; z++) for (int y = -1; y < 6; y++) helper.setBlock(new BlockPos(x, UP + y, z), y < 0 ? Blocks.STONE : Blocks.AIR);
        ServerPlayer p = TestPlayers.survival(helper);
        TestPlayers.ready(p);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        stage(p, Stage.TRIBE);
        Hunts h = Hunts.NONE;
        for (ApexMove m : moves) h = h.withDealt(m.land, m.helpful);
        won(p, h);
        p.moveTo(helper.absoluteVec(new Vec3(4.5, UP, 2.5)));
        p.setOnGround(true);
        look(p, 0, 0);
        return p;
    }

    private static void stage(ServerPlayer p, String stage) { p.setData(Primordia.FORM, Forms.get(p).withStage(stage)); }

    private static void won(ServerPlayer p, Hunts h) {
        var d = Evolution.get(p);
        Evolution.set(p, d.withGoals(d.goals().withApexDealt().withHunts(h)));
    }

    /** Which way they look in the test's own directions. */
    private static void look(ServerPlayer p, float yaw, float pitch) {
        p.setYRot(yaw);
        p.setYHeadRot(yaw);
        p.setXRot(pitch);
    }

    private static CreatureEntity creature(GameTestHelper helper, double x, double z) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, UP, 1));
        c.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
        c.setNoAi(true);
        c.moveTo(helper.absoluteVec(new Vec3(x, UP, z)));
        c.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(60);
        c.setHealth(c.getMaxHealth());
        return c;
    }

    private static void ticks(ServerPlayer p, int n) {
        for (int i = 0; i < n; i++) {
            ApexPowers.tick(p);
            ApexPowers.forTestsCarry(p.server);
        }
    }

    private static double lost(LivingEntity e) { return e.getMaxHealth() - e.getHealth(); }

    private static void done(GameTestHelper helper, ServerPlayer p) {
        ApexPowers.forTestsReset(p);
        helper.getLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(40, 10, 40)).forEach(CreatureEntity::discard);
        helper.getLevel().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(40, 10, 40)).forEach(ItemEntity::discard);
        for (int x = -3; x < 11; x++) for (int z = 0; z < 22; z++) for (int y = -1; y < 6; y++) helper.setBlock(new BlockPos(x, UP + y, z), Blocks.AIR);
        helper.succeed();
    }

    /** Won in the Creature stage and locked; a tribe or the crown unlocks them all, and they share one rest. */
    @GameTest(template = "floor", batch = "apex_move_unlock")
    public static void movesWaitForATribeOrTheCrown(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.FURROW, ApexMove.SHELL);
        stage(p, Stage.CREATURE);
        helper.assertTrue(ApexPowers.earned(p).size() == 2 && !ApexPowers.unlocked(p) && !ApexPowers.use(p), "Theirs, and locked");
        Hunts h = Evolution.get(p).goals().hunts();
        won(p, h.withCrown("HUNTER"));
        helper.assertTrue(ApexPowers.unlocked(p), "The crown unlocks them");
        won(p, h);
        stage(p, Stage.TRIBE);
        helper.assertTrue(ApexPowers.unlocked(p) && ApexPowers.ready(p) == ApexMove.FURROW, "So does a tribe, and the first is ready");
        helper.assertFalse(ApexPowers.choose(p, ApexMove.ROLL), "Not one they never won");
        helper.assertTrue(ApexPowers.choose(p, ApexMove.SHELL) && ApexPowers.ready(p) == ApexMove.SHELL, "Another is ready");
        helper.assertTrue(ApexPowers.use(p) && !ApexPowers.choose(p, ApexMove.FURROW), "No change while one is under way");
        ticks(p, ApexMove.SHELL_LASTS + 1);
        helper.assertTrue(!ApexPowers.forTestsBusy(p) && ApexPowers.restLeft(p) == ApexMove.FIGHTING_WAIT, "Then it rests: " + ApexPowers.restLeft(p));
        helper.assertTrue(ApexPowers.choose(p, ApexMove.FURROW) && !ApexPowers.use(p), "And so does every other");
        won(p, new Hunts(java.util.Set.of("COAST"), ""));
        helper.assertTrue(ApexPowers.ready(p) == null, "An old save's apex, and nobody knows how it ended");
        helper.assertTrue(ApexPowers.untold(p), "So they are asked");
        ApexPowers.tell(p, "COAST", true);
        ApexPowers.tell(p, "COAST", false);
        helper.assertTrue(ApexPowers.ready(p) == ApexMove.ANCHOR && !ApexPowers.untold(p), "Said once, and it stands");
        done(helper, p);
    }

    /** The tongue brings what lies about and what is ripe, and nothing from a chest. */
    @GameTest(template = "floor", batch = "apex_move_tongue")
    public static void longTongueBringsThingsHome(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.LONG_TONGUE);
        helper.assertFalse(ApexPowers.use(p), "Nothing there, and nothing spent");
        helper.assertTrue(ApexPowers.restLeft(p) == 0, "It doesn't rest");
        for (int i = 0; i < 3; i++) {
            Vec3 at = helper.absoluteVec(new Vec3(4.2 + 0.3 * i, UP, 11));
            ItemEntity e = new ItemEntity(helper.getLevel(), at.x, at.y, at.z, new ItemStack(i == 0 ? Items.BONE : i == 1 ? Items.STICK : Items.FLINT, 5), 0, 0, 0);
            e.setNoPickUpDelay();
            helper.getLevel().addFreshEntity(e);
        }
        aim(helper, p, new Vec3(4.5, UP, 11));
        helper.assertTrue(ApexPowers.use(p), "It has them");
        ticks(p, 14);
        helper.assertTrue(p.getInventory().countItem(Items.BONE) == 5 && p.getInventory().countItem(Items.STICK) == 5 && p.getInventory().countItem(Items.FLINT) == 5, "All three stacks came");
        helper.assertTrue(ApexPowers.restLeft(p) == ApexMove.HELPFUL_WAIT, "It rests");
        ApexPowers.forTestsReset(p);
        BlockPos crop = new BlockPos(4, UP, 9);
        helper.setBlock(crop.below(), Blocks.FARMLAND);
        helper.setBlock(crop, ((CropBlock) Blocks.WHEAT).getStateForAge(7));
        aim(helper, p, new Vec3(4.5, UP + 0.4, 9.5));
        helper.assertTrue(ApexPowers.use(p), "Ripe wheat");
        ticks(p, 14);
        helper.assertTrue(p.getInventory().countItem(Items.WHEAT) == 1 && helper.getBlockState(crop).is(Blocks.WHEAT) && !((CropBlock) Blocks.WHEAT).isMaxAge(helper.getBlockState(crop)), "Picked, and sown again");
        done(helper, p);
    }

    private static void aim(GameTestHelper helper, ServerPlayer p, Vec3 at) {
        Vec3 way = helper.absoluteVec(at).subtract(p.getEyePosition());
        look(p, (float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
    }

    /** A tunnel through stone that stops at ore, at a chest and at what an iron pickaxe can't break. */
    @GameTest(template = "floor", batch = "apex_move_ram")
    public static void ramLeavesATunnelAndStopsAtOre(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.RAM);
        for (int x = 0; x < 9; x++) for (int y = 0; y < 4; y++) for (int z = 4; z < 9; z++) helper.setBlock(new BlockPos(x, UP + y, z), Blocks.STONE);
        for (int x = 0; x < 9; x++) for (int y = 0; y < 4; y++) helper.setBlock(new BlockPos(x, UP + y, 9), Blocks.IRON_ORE);
        aim(helper, p, new Vec3(4.5, UP + p.getEyeHeight(), 14));
        helper.assertTrue(ApexPowers.use(p), "Off it goes");
        for (int i = 0; i < 40 && ApexPowers.forTestsBusy(p); i++) { // a mock player isn't moved by its own game
            Vec3 step = p.getDeltaMovement().multiply(1, 0, 1);
            p.setPos(p.position().add(step));
            ApexPowers.tick(p);
        }
        for (int z = 4; z < 8; z++) for (int y = 0; y < 2; y++) helper.assertBlockPresent(Blocks.AIR, new BlockPos(4, UP + y, z));
        helper.assertBlockPresent(Blocks.IRON_ORE, new BlockPos(4, UP, 9));
        helper.assertBlockPresent(Blocks.STONE, new BlockPos(1, UP, 6));
        helper.assertTrue(!ApexPowers.forTestsBusy(p) && ApexPowers.restLeft(p) > 0, "Ore stops it");
        helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(9), e -> e.getItem().is(Items.COBBLESTONE)).size() > 0, "What it broke lies there");
        ApexPowers.forTestsReset(p);
        for (var hard : new net.minecraft.world.level.block.Block[]{Blocks.OBSIDIAN, Blocks.CHEST, Blocks.WATER}) {
            p.moveTo(helper.absoluteVec(new Vec3(4.5, UP, 2.5)));
            for (int x = 3; x < 6; x++) for (int y = 0; y < 3; y++) helper.setBlock(new BlockPos(x, UP + y, 3), hard);
            helper.assertFalse(ApexPowers.use(p), "Not through " + hard);
            for (int x = 3; x < 6; x++) for (int y = 0; y < 3; y++) helper.setBlock(new BlockPos(x, UP + y, 3), Blocks.AIR);
        }
        done(helper, p);
    }

    /** The first ore broken brings its vein, and only its own. */
    @GameTest(template = "floor", batch = "apex_move_slates")
    public static void slatesBringTheWholeVein(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.SLATES);
        BlockPos at = new BlockPos(4, UP, 4);
        for (int i = 0; i < 5; i++) helper.setBlock(at.east(i), i == 3 ? Blocks.DEEPSLATE_IRON_ORE : Blocks.IRON_ORE);
        helper.setBlock(at.above(), Blocks.COAL_ORE);
        helper.assertTrue(ApexPowers.use(p), "It waits for an ore");
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WOODEN_PICKAXE));
        helper.setBlock(at.offset(0, 0, 4), Blocks.IRON_ORE);
        p.gameMode.destroyBlock(helper.absolutePos(at.offset(0, 0, 4)));
        ticks(p, 3);
        helper.assertBlockPresent(Blocks.IRON_ORE, at.east());
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        p.gameMode.destroyBlock(helper.absolutePos(at));
        ticks(p, 5);
        for (int i = 0; i < 5; i++) helper.assertBlockPresent(Blocks.AIR, at.east(i));
        helper.assertBlockPresent(Blocks.COAL_ORE, at.above());
        int raw = helper.getLevel().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(9), e -> e.getItem().is(Items.RAW_IRON)).stream().mapToInt(e -> e.getItem().getCount()).sum();
        helper.assertTrue(raw == 5 && ApexPowers.restLeft(p) == ApexMove.HELPFUL_WAIT, "One for each: " + raw);
        done(helper, p);
    }

    /** Dropped, walked away from, hauled back to: with companions, and not out of a fight. */
    @GameTest(template = "floor", batch = "apex_move_anchor")
    public static void anchorHaulsBack(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.ANCHOR);
        Vec3 home = p.position();
        helper.assertTrue(ApexPowers.use(p) && ApexPowers.restLeft(p) == 0, "Dropped, and it doesn't rest yet");
        p.moveTo(helper.absoluteVec(new Vec3(4.5, UP, 18.5)));
        CreatureEntity foe = creature(helper, 6.5, 18.5);
        p.hurt(p.damageSources().mobAttack(foe), 1);
        helper.assertFalse(ApexPowers.use(p), "Not right after a blow");
        ApexPowers.forTestsReset(p);
        p.moveTo(home);
        helper.assertTrue(ApexPowers.use(p), "Dropped again");
        p.moveTo(helper.absoluteVec(new Vec3(4.5, UP, 18.5)));
        helper.assertTrue(ApexPowers.use(p) && p.position().distanceTo(home) < 0.1, "Hauled back: " + p.position().subtract(home));
        helper.assertTrue(ApexPowers.restLeft(p) == ApexMove.HELPFUL_WAIT, "Now it rests");
        done(helper, p);
    }

    /** The tongue brings a foe up to them, an apex stays where it is, and no second move takes hold at once. */
    @GameTest(template = "floor", batch = "apex_move_lash")
    public static void lashYanksAFoeAndNoApex(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.TONGUE_LASH);
        CreatureEntity foe = creature(helper, 4.5, 13);
        aim(helper, p, new Vec3(4.5, UP + foe.getBbHeight() / 2, 13));
        helper.assertTrue(ApexPowers.use(p), "Caught");
        ticks(p, 14);
        double gap = foe.position().distanceTo(p.position()) - (foe.getBbWidth() + p.getBbWidth()) / 2;
        helper.assertTrue(Math.abs(gap - ApexMove.LASH_FRONT) < 0.4 && lost(foe) > 0, "Two blocks before them: " + gap + ", lost " + lost(foe));
        ApexPowers.forTestsRested(p);
        foe.moveTo(helper.absoluteVec(new Vec3(4.5, UP, 13)));
        helper.assertTrue(ApexPowers.use(p), "Again");
        ticks(p, 14);
        helper.assertTrue(foe.position().distanceTo(p.position()) > 9, "It hurts, and moves nobody twice in ten seconds");
        ApexPowers.forTestsReset(p);
        foe.discard();
        CreatureEntity apex = creature(helper, 4.5, 13);
        apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
        Vec3 stood = apex.position();
        aim(helper, p, new Vec3(4.5, UP + apex.getBbHeight() / 2, 13));
        helper.assertTrue(ApexPowers.use(p), "An apex too");
        ticks(p, 14);
        helper.assertTrue(apex.position().distanceTo(stood) < 0.1, "stays where it is");
        done(helper, p);
    }

    /** A fighting move is worth several of its player's own blows, and no more than before to an apex. */
    @GameTest(template = "floor", batch = "apex_move_blow")
    public static void aMoveHitsAsHardAsItsPlayer(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.FURROW);
        var attack = net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE;
        aim(helper, p, new Vec3(4.5, UP + p.getEyeHeight(), 14));
        CreatureEntity wild = creature(helper, 4.5, 9);
        wild.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(400);
        wild.setHealth(wild.getMaxHealth());
        helper.assertTrue(ApexPowers.use(p), "Ripped");
        ticks(p, 24);
        double weak = lost(wild), plain = p.getAttributeValue(attack);
        ApexPowers.forTestsReset(p);
        wild.setHealth(wild.getMaxHealth());
        wild.moveTo(helper.absoluteVec(new Vec3(4.5, UP, 9)));
        p.getAttribute(attack).addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "test_strong"), plain, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
        helper.assertTrue(ApexPowers.use(p), "Again, twice as strong");
        ticks(p, 24);
        double strong = lost(wild);
        helper.assertTrue(weak >= ApexMove.FURROW_DAMAGE * 0.5 && strong > weak * 1.5, "A stronger player's move hits harder: " + weak + " then " + strong);
        ApexPowers.forTestsReset(p);
        wild.discard();
        CreatureEntity apex = creature(helper, 4.5, 9);
        apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
        apex.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(400);
        apex.setHealth(apex.getMaxHealth());
        helper.assertTrue(ApexPowers.use(p), "At an apex");
        ticks(p, 24);
        helper.assertTrue(lost(apex) > 0 && lost(apex) <= ApexMove.FURROW_DAMAGE * ApexMove.GREAT_TAKES + 0.01, "An apex takes what it always did: " + lost(apex));
        p.getAttribute(attack).removeModifier(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "test_strong"));
        done(helper, p);
    }

    /** The line throws the wild aside, and touches no other player and nobody's companion. */
    @GameTest(template = "floor", batch = "apex_move_furrow")
    public static void furrowThrowsTheWildAside(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.FURROW), other = TestPlayers.survival(helper);
        TestPlayers.ready(other);
        other.moveTo(helper.absoluteVec(new Vec3(4.5, UP, 6)));
        aim(helper, p, new Vec3(4.5, UP + p.getEyeHeight(), 14));
        CreatureEntity wild = creature(helper, 5, 9), pet = creature(helper, 4.5, 8), far = creature(helper, 9.5, 9);
        pet.setTame(true, false);
        pet.setOwnerUUID(other.getUUID());
        Vec3 stood = wild.position();
        float health = other.getHealth();
        helper.assertTrue(ApexPowers.use(p), "Ripped");
        ticks(p, 24);
        helper.assertTrue(lost(wild) > 0 && wild.position().subtract(stood).horizontalDistance() > 3, "Thrown: " + wild.position().subtract(stood) + ", lost " + lost(wild));
        helper.assertTrue(lost(pet) == 0 && lost(far) == 0 && other.getHealth() == health, "A pet, another player and who stands aside are not hit");
        done(helper, p);
    }

    /** One swing picks what is ripe before them and sows it again, and leaves what still grows. */
    @GameTest(template = "floor", batch = "apex_move_mow")
    public static void mowPicksEveryRipeCrop(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.MOW);
        helper.assertTrue(!ApexPowers.use(p) && ApexPowers.restLeft(p) == 0, "Nothing ripe, nothing spent");
        CropBlock wheat = (CropBlock) Blocks.WHEAT;
        for (int x = 1; x < 9; x++) for (int z = 4; z < 9; z++) {
            helper.setBlock(new BlockPos(x, UP - 1, z), Blocks.FARMLAND);
            helper.setBlock(new BlockPos(x, UP, z), wheat.getStateForAge(x == 1 ? 3 : 7));
        }
        helper.assertTrue(ApexPowers.use(p), "Mown");
        ticks(p, ApexMove.MOW_TICKS + 1);
        int ripe = 0, young = 0;
        for (int x = 1; x < 9; x++) for (int z = 4; z < 9; z++) {
            int age = wheat.getAge(helper.getBlockState(new BlockPos(x, UP, z)));
            if (age == 7) ripe++;
            if (x == 1 && age == 3) young++;
        }
        int got = helper.getLevel().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(12), e -> e.getItem().is(Items.WHEAT)).stream().mapToInt(e -> e.getItem().getCount()).sum();
        helper.assertTrue(ripe == 0 && young == 5 && got == 35, "All sown again, the young left: " + ripe + ", " + young + ", wheat " + got);
        helper.assertTrue(ApexPowers.restLeft(p) == ApexMove.HELPFUL_WAIT, "It rests");
        done(helper, p);
    }

    /** A whole tree comes down and is planted again; a wall of logs is no tree. */
    @GameTest(template = "floor", batch = "apex_move_fell")
    public static void fellTakesAWholeTree(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.FELL);
        helper.setBlock(new BlockPos(4, UP, 6), Blocks.OAK_LOG);
        aim(helper, p, new Vec3(4.5, UP + 0.5, 6));
        helper.assertTrue(!ApexPowers.use(p) && ApexPowers.restLeft(p) == 0, "A lone log is no tree");
        helper.setBlock(new BlockPos(4, UP - 1, 6), Blocks.DIRT);
        var leaf = Blocks.OAK_LEAVES.defaultBlockState();
        for (int x = 2; x < 7; x++) for (int z = 4; z < 9; z++) for (int y = 3; y < 5; y++) helper.setBlock(new BlockPos(x, UP + y, z), leaf.setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, Math.max(1, Math.abs(x - 4) + Math.abs(z - 6))));
        for (int y = 0; y < 5; y++) helper.setBlock(new BlockPos(4, UP + y, 6), Blocks.OAK_LOG);
        helper.assertTrue(ApexPowers.use(p), "One blow");
        ticks(p, 8);
        for (int y = 1; y < 5; y++) helper.assertBlockPresent(Blocks.AIR, new BlockPos(4, UP + y, 6));
        helper.assertBlockPresent(Blocks.AIR, new BlockPos(3, UP + 3, 6));
        helper.assertBlockPresent(Blocks.OAK_SAPLING, new BlockPos(4, UP, 6));
        int logs = helper.getLevel().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(12), e -> e.getItem().is(Items.OAK_LOG)).stream().mapToInt(e -> e.getItem().getCount()).sum();
        helper.assertTrue(logs == 5, "Every log lies there: " + logs);
        done(helper, p);
    }

    /** Animals come along, and somebody's pet doesn't. */
    @GameTest(template = "floor", batch = "apex_move_pride")
    public static void prideCallLeadsAnimals(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.PRIDE_CALL);
        helper.assertFalse(ApexPowers.use(p), "Nobody to call");
        var cow = helper.spawn(net.minecraft.world.entity.EntityType.COW, new BlockPos(4, UP, 14));
        cow.setOnGround(true); // no way is looked for in the air
        helper.assertTrue(ApexPowers.use(p), "Called");
        ticks(p, 6);
        helper.assertTrue(cow.getNavigation().getTargetPos() != null && cow.getNavigation().getTargetPos().closerThan(p.blockPosition(), 3), "It comes: " + cow.getNavigation().getTargetPos());
        helper.assertTrue(ApexPowers.forTestsBusy(p), "For a while");
        cow.discard();
        ticks(p, 1);
        helper.assertFalse(ApexPowers.forTestsBusy(p), "Until none is left");
        done(helper, p);
    }

    /** Up it goes and down it comes; an apex stays where it is. */
    @GameTest(template = "floor", batch = "apex_move_toss")
    public static void tossThrowsThemUp(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.TOSS);
        CreatureEntity foe = creature(helper, 4.5, 5.5);
        double y = foe.getY();
        aim(helper, p, foe.getEyePosition().subtract(helper.absoluteVec(Vec3.ZERO)));
        helper.assertTrue(ApexPowers.use(p), "Tossed");
        double high = 0;
        for (int i = 0; i < 20; i++) {
            ticks(p, 1);
            high = Math.max(high, foe.getY() - y);
        }
        helper.assertTrue(lost(foe) > 0 && high > 3, "Up: " + high + ", lost " + lost(foe));
        ApexPowers.forTestsReset(p);
        foe.discard();
        CreatureEntity apex = creature(helper, 4.5, 6.5);
        apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
        aim(helper, p, apex.getEyePosition().subtract(helper.absoluteVec(Vec3.ZERO)));
        Vec3 stood = apex.position();
        helper.assertTrue(ApexPowers.use(p), "An apex too");
        ticks(p, 16);
        helper.assertTrue(lost(apex) > 0 && apex.position().distanceTo(stood) < 0.1, "is hurt and stays");
        done(helper, p);
    }

    /** The cut takes who is in front, the fire who is in its line, and neither who is behind or a block. */
    @GameTest(template = "floor", batch = "apex_move_scythe")
    public static void scytheAndGrassFire(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.SCYTHE);
        CreatureEntity left = creature(helper, 7, 4.5), right = creature(helper, 2, 4.5), back = creature(helper, 4.5, -0.5);
        helper.assertTrue(ApexPowers.use(p), "Cut");
        ticks(p, 6);
        helper.assertTrue(lost(left) > 0 && lost(right) > 0 && lost(back) == 0, "In front: " + lost(left) + ", " + lost(right) + ", " + lost(back));
        ApexPowers.forTestsReset(p);
        for (CreatureEntity c : new CreatureEntity[] {left, right}) c.discard();
        won(p, Hunts.NONE.withDealt("SAVANNA", false));
        CreatureEntity near = creature(helper, 4.5, 6), far = creature(helper, 4.5, 13), aside = creature(helper, 9.5, 9);
        helper.setBlock(new BlockPos(3, UP, 9), Blocks.SHORT_GRASS);
        look(p, 0, 0);
        helper.assertTrue(ApexPowers.use(p), "Lit");
        ticks(p, 18);
        helper.assertTrue(lost(near) > 0 && lost(far) > 0 && near.isOnFire() && lost(aside) == 0 && lost(back) == 0, "In its line: " + lost(near) + ", " + lost(far) + ", " + lost(aside));
        helper.assertBlockPresent(Blocks.SHORT_GRASS, new BlockPos(3, UP, 9));
        done(helper, p);
    }

    /** A full chest goes along and comes down with all that was in it, also after a save; so does an animal. */
    @GameTest(template = "floor", batch = "apex_move_clamp")
    public static void clampCarriesAChest(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.CLAMP);
        helper.setBlock(new BlockPos(4, UP, 5), Blocks.CHEST);
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) helper.getBlockEntity(new BlockPos(4, UP, 5));
        chest.setItem(3, new ItemStack(Items.DIAMOND, 7));
        aim(helper, p, new Vec3(4.5, UP + 0.4, 5.5));
        helper.assertTrue(ApexPowers.use(p), "Up");
        ticks(p, 2);
        helper.assertBlockPresent(Blocks.AIR, new BlockPos(4, UP, 5));
        helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(12)).isEmpty() && p.getPassengers().size() == 1, "Nothing falls out, and it is seen");
        var ops = helper.getLevel().registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        var codec = dev.primordia.neoforge.apexmove.Clamped.CODEC;
        p.setData(Primordia.CLAMPED, codec.parse(ops, codec.encodeStart(ops, p.getData(Primordia.CLAMPED)).getOrThrow()).getOrThrow());
        p.moveTo(helper.absoluteVec(new Vec3(4.5, UP, 9.5)));
        aim(helper, p, new Vec3(4.5, UP, 12.5));
        helper.assertTrue(ApexPowers.use(p) && ApexPowers.restLeft(p) == ApexMove.HELPFUL_WAIT, "Down");
        ticks(p, 1);
        helper.assertTrue(helper.getBlockEntity(new BlockPos(4, UP, 12)) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity c && c.getItem(3).getCount() == 7, "All of it is there");
        helper.assertTrue(p.getPassengers().isEmpty() && p.getData(Primordia.CLAMPED).none(), "and no more with them");
        ApexPowers.forTestsReset(p);
        var pig = helper.spawn(net.minecraft.world.entity.EntityType.PIG, new BlockPos(4, UP, 7));
        look(p, 180, 0);
        aim(helper, p, pig.getBoundingBox().getCenter().subtract(helper.absoluteVec(Vec3.ZERO)));
        helper.assertTrue(ApexPowers.use(p), "A pig");
        ticks(p, 1);
        helper.assertTrue(pig.getY() > p.getY() + 1, "is over their head");
        ApexPowers.use(p);
        helper.assertTrue(pig.getY() < p.getY() + 0.5 && pig.isAlive(), "and down again");
        pig.discard();
        done(helper, p);
    }

    /** Snow goes from their feet to a ledge, a vine comes down from it, and both are gone by themselves. */
    @GameTest(template = "floor", batch = "apex_move_snow")
    public static void snowRampAndVine(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.SNOW_RAMP);
        for (int x = 1; x < 9; x++) for (int y = 0; y < 4; y++) helper.setBlock(new BlockPos(x, UP + y, 14), Blocks.STONE);
        aim(helper, p, new Vec3(4.5, UP + 3.5, 14));
        helper.assertTrue(ApexPowers.use(p), "Snow");
        ticks(p, 30);
        int last = 0;
        for (int z = 3; z < 14; z++) {
            int top = 0;
            for (int y = 0; y < 5; y++) {
                var s = helper.getBlockState(new BlockPos(4, UP + y, z));
                if (s.is(Primordia.MELTING_SNOW.get())) top = 2 * y + (s.getValue(dev.primordia.neoforge.apexmove.MeltingSnowBlock.HALF) ? 1 : 2);
            }
            helper.assertTrue(top - last <= 1 && top >= last, "By half steps: " + last + " to " + top + " at " + z);
            last = top;
        }
        helper.assertTrue(last >= 7, "Up to the ledge: " + last);
        BlockPos piece = null;
        for (int y = 0; y < 5; y++) if (helper.getBlockState(new BlockPos(4, UP + y, 12)).is(Primordia.MELTING_SNOW.get())) piece = new BlockPos(4, UP + y, 12);
        BlockPos at = helper.absolutePos(piece);
        for (int i = 0; i < 2; i++) helper.getLevel().getBlockState(at).tick(helper.getLevel(), at, helper.getLevel().random);
        helper.assertBlockPresent(Blocks.AIR, piece);
        for (int x = -3; x < 11; x++) for (int z = 0; z < 14; z++) for (int y = 0; y < 6; y++) helper.setBlock(new BlockPos(x, UP + y, z), Blocks.AIR);
        ApexPowers.forTestsReset(p);
        won(p, Hunts.NONE.withDealt("JUNGLE", true));
        aim(helper, p, new Vec3(4.5, UP + 2.5, 14));
        helper.assertTrue(ApexPowers.use(p), "A vine");
        ticks(p, 10);
        for (int y = 0; y < 5; y++) helper.assertBlockPresent(Primordia.CLIMBING_VINE.get(), new BlockPos(4, UP + y, 13));
        done(helper, p);
    }

    /** One heavy strike; ice that freezes them; and a leap that ends on them. */
    @GameTest(template = "floor", batch = "apex_move_sting", timeoutTicks = 200)
    public static void stingBoulderAndDrop(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.STING);
        CreatureEntity foe = creature(helper, 4.5, 5.5);
        aim(helper, p, foe.getBoundingBox().getCenter().subtract(helper.absoluteVec(Vec3.ZERO)));
        helper.assertTrue(ApexPowers.use(p), "Stung");
        ticks(p, 10);
        helper.assertTrue(lost(foe) > 5, "Hard: " + lost(foe));
        ApexPowers.forTestsReset(p);
        won(p, Hunts.NONE.withDealt("JUNGLE", false));
        foe.setHealth(foe.getMaxHealth());
        foe.moveTo(helper.absoluteVec(new Vec3(4.5, UP, 14)));
        aim(helper, p, foe.getBoundingBox().getCenter().subtract(helper.absoluteVec(Vec3.ZERO)));
        p.setOnGround(true);
        helper.assertTrue(ApexPowers.use(p), "Leapt");
        double high = 0;
        for (int i = 0; i < ApexMove.DROP_TICKS + 2; i++) {
            ticks(p, 1);
            if (!ApexPowers.forTestsBusy(p)) break;
            p.setPos(p.position().add(p.getDeltaMovement())); // a player's own game does this
            high = Math.max(high, p.getY() - foe.getY());
        }
        helper.assertTrue(high > 3 && lost(foe) > 0 && p.distanceTo(foe) < 3, "Over and down: " + high + ", lost " + lost(foe) + ", " + p.distanceTo(foe));
        ApexPowers.forTestsReset(p);
        won(p, Hunts.NONE.withDealt("SNOWY", false));
        p.moveTo(helper.absoluteVec(new Vec3(4.5, UP, 2.5)));
        foe.setHealth(foe.getMaxHealth());
        aim(helper, p, foe.getBoundingBox().getCenter().subtract(helper.absoluteVec(Vec3.ZERO)));
        helper.assertTrue(ApexPowers.use(p), "Thrown");
        ticks(p, 6);
        helper.succeedWhen(() -> {
            helper.assertTrue(lost(foe) > 0 && foe.getTicksFrozen() > 0, "Frozen: " + lost(foe) + ", " + foe.getTicksFrozen());
            done(helper, p);
        });
    }

    /** The Nether's apex teaches too: a longer reach that ends, or hands that hold a group. */
    @GameTest(template = "floor", batch = "apex_move_nether")
    public static void graspAndBoneHands(GameTestHelper helper) {
        ServerPlayer p = with(helper);
        nether(p, true);
        var reach = net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE;
        double was = p.getAttributeValue(reach);
        helper.assertTrue(ApexPowers.ready(p) == ApexMove.GRASP && ApexPowers.use(p), "Theirs");
        ticks(p, 5);
        helper.assertTrue(p.getAttributeValue(reach) == was + ApexMove.GRASP_REACH, "Further");
        ticks(p, ApexMove.GRASP_LASTS);
        helper.assertTrue(p.getAttributeValue(reach) == was && ApexPowers.restLeft(p) > 0, "And over");
        ApexPowers.forTestsReset(p);
        nether(p, false);
        CreatureEntity a = creature(helper, 4.5, 10), b = creature(helper, 6.5, 11), off = creature(helper, 4.5, 19);
        aim(helper, p, a.getBoundingBox().getCenter().subtract(helper.absoluteVec(Vec3.ZERO)));
        helper.assertTrue(ApexPowers.ready(p) == ApexMove.BONE_HANDS && ApexPowers.use(p), "Hands");
        ticks(p, 7);
        helper.assertTrue(lost(a) > 0 && lost(b) > 0 && lost(off) == 0 && ApexPowers.handled(a) && ApexPowers.handled(b), "Hold those together: " + lost(a) + ", " + lost(b) + ", " + lost(off));
        nether(p, null);
        done(helper, p);
    }

    private static void nether(ServerPlayer p, Boolean calmed) {
        var d = Evolution.get(p);
        var none = dev.primordia.neoforge.stage.CreatureProgress.Goals.NetherLair.NONE;
        Evolution.set(p, d.withGoals(d.goals().withNether(calmed == null ? none : calmed ? none.withDealt().withCalmed() : none.withDealt())));
    }

    /** In the dark they lose their player until the player strikes, and an apex never does. */
    @GameTest(template = "floor", batch = "apex_move_snuff")
    public static void snuffHidesUntilAStrike(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.SNUFF);
        CreatureEntity foe = creature(helper, 4.5, 8), apex = creature(helper, 8, 14);
        apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
        foe.setTarget(p);
        apex.setTarget(p);
        helper.assertTrue(foe.getTarget() == p, "It hunts them");
        helper.assertTrue(ApexPowers.use(p), "Dark");
        ticks(p, 2);
        helper.assertTrue(foe.getTarget() == null && apex.getTarget() == p, "Lost, but not by an apex");
        foe.setTarget(p);
        helper.assertTrue(foe.getTarget() == null, "Nor found again");
        foe.hurt(p.damageSources().playerAttack(p), 2);
        ticks(p, 1);
        foe.setTarget(p);
        helper.assertTrue(foe.getTarget() == p && !ApexPowers.forTestsBusy(p), "Until they strike");
        done(helper, p);
    }

    /** Breath and a lift for them and theirs; a wave that clears the ground round them. */
    @GameTest(template = "floor", batch = "apex_move_bubble")
    public static void bubbleAndWave(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.BUBBLE);
        CreatureEntity wild = creature(helper, 6, 5);
        var lifts = net.minecraft.world.effect.MobEffects.LEVITATION;
        helper.assertTrue(ApexPowers.use(p), "Bubble");
        ticks(p, 2);
        helper.assertTrue(p.hasEffect(lifts) && p.hasEffect(net.minecraft.world.effect.MobEffects.WATER_BREATHING) && !wild.hasEffect(lifts), "For them, and not for the wild");
        ticks(p, ApexMove.BUBBLE_RISES);
        helper.assertTrue(p.hasEffect(net.minecraft.world.effect.MobEffects.SLOW_FALLING), "And softly down");
        p.removeAllEffects();
        ApexPowers.forTestsReset(p);
        won(p, Hunts.NONE.withDealt("REEF", false));
        Vec3 stood = wild.position();
        helper.assertTrue(ApexPowers.use(p), "Wave");
        ticks(p, 16);
        helper.assertTrue(lost(wild) > 0 && wild.position().distanceTo(stood) > 3, "Pushed: " + wild.position().subtract(stood));
        ApexPowers.forTestsReset(p);
        won(p, Hunts.NONE.withDealt("CAVES", true));
        helper.assertTrue(ApexPowers.use(p), "Click");
        ticks(p, ApexMove.CLICK_LASTS + 1);
        helper.assertTrue(!ApexPowers.forTestsBusy(p) && ApexPowers.restLeft(p) == ApexMove.HELPFUL_WAIT, "Heard, and rests");
        done(helper, p);
    }

    /** Rolling hits each once; shut in the shell nothing gets through but some of an apex's blow, and then it bursts. */
    @GameTest(template = "floor", batch = "apex_move_shell")
    public static void rollAndShell(GameTestHelper helper) {
        ServerPlayer p = with(helper, ApexMove.ROLL);
        CreatureEntity foe = creature(helper, 4.5, 3.2);
        helper.assertTrue(ApexPowers.use(p), "Rolls");
        ticks(p, 3);
        double once = lost(foe);
        ticks(p, 5);
        helper.assertTrue(once > 0 && lost(foe) == once && p.getDeltaMovement().horizontalDistance() > 0.25, "Hit once: " + once + ", " + lost(foe));
        ApexPowers.forTestsReset(p);
        won(p, Hunts.NONE.withDealt("COAST", false));
        foe.setHealth(foe.getMaxHealth());
        helper.assertTrue(ApexPowers.use(p), "Shut");
        ticks(p, 5);
        p.setHealth(p.getMaxHealth());
        p.invulnerableTime = 0;
        p.hurt(p.damageSources().mobAttack(foe), 6);
        helper.assertTrue(p.getHealth() == p.getMaxHealth(), "Nothing gets through");
        CreatureEntity apex = creature(helper, 9, 12);
        apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
        p.invulnerableTime = 0;
        p.hurt(p.damageSources().mobAttack(apex), 8);
        double through = lost(p);
        helper.assertTrue(through > 0 && through < 4, "but some of an apex's blow: " + through);
        Vec3 stood = foe.position();
        ticks(p, ApexMove.SHELL_LASTS + 10);
        helper.assertTrue(lost(foe) > 0 && foe.position().distanceTo(stood) > 3, "And out it bursts: " + foe.position().subtract(stood));
        helper.assertTrue(p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) > 0, "They can walk again");
        done(helper, p);
    }
}
