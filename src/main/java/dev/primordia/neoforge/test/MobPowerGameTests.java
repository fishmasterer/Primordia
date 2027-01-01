package dev.primordia.neoforge.test;

import dev.primordia.core.companion.MobPower;
import dev.primordia.core.companion.WeaponRules;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.apexmove.ApexPowers;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.PlayerShots;
import dev.primordia.neoforge.mobpower.Decoy;
import dev.primordia.neoforge.mobpower.MobPowers;
import dev.primordia.neoforge.mobpower.ThrownRod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;
import java.util.UUID;

/** The mobs' powers ({@link MobPowers}): when they may be used, what each does, and whom and what they leave alone. The numbers are those of docs/mob-powers.md. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class MobPowerGameTests {
    private MobPowerGameTests() {}

    /** Far over the ground, so that nothing of another test is near. */
    private static final int UP = 40;

    /** Somebody whose body has these powers, on a floor of stone, looking along +z. */
    private static ServerPlayer with(GameTestHelper helper, MobPower... powers) {
        for (int x = -5; x < 14; x++) for (int z = -4; z < 24; z++) for (int y = -1; y < 8; y++) helper.setBlock(new BlockPos(x, UP + y, z), y < 0 ? Blocks.STONE : Blocks.AIR);
        return player(helper, 4.5, 4.5, powers);
    }

    private static ServerPlayer player(GameTestHelper helper, double x, double z, MobPower... powers) {
        ServerPlayer p = TestPlayers.survival(helper);
        TestPlayers.ready(p);
        NestBlock.hatch(p);
        p.setData(Primordia.FORM, Forms.get(p).withStage(Stage.CREATURE));
        var g = Forms.genome(p).orElseThrow();
        for (MobPower m : powers) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get(m.part).orElseThrow());
        Forms.set(p, Optional.of(g));
        p.setHealth(p.getMaxHealth());
        p.moveTo(helper.absoluteVec(new Vec3(x, UP, z)));
        p.setOnGround(true);
        look(p, 0);
        return p;
    }

    private static void look(ServerPlayer p, float yaw) {
        p.setYRot(yaw);
        p.setYHeadRot(yaw);
        p.setXRot(0);
    }

    private static void aim(ServerPlayer p, Entity e) {
        Vec3 way = e.getBoundingBox().getCenter().subtract(p.getEyePosition());
        look(p, (float) Math.toDegrees(Math.atan2(-way.x, way.z)));
        p.setXRot((float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
    }

    private static CreatureEntity creature(GameTestHelper helper, double x, double z) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, UP, 1));
        c.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
        c.setNoAi(true);
        c.moveTo(helper.absoluteVec(new Vec3(x, UP, z)));
        bare(c);
        return c;
    }

    /** No armour, and health to spare. */
    private static void bare(LivingEntity c) {
        c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
        if (c.getAttribute(Attributes.ARMOR) != null) c.getAttribute(Attributes.ARMOR).setBaseValue(0);
        c.setHealth(c.getMaxHealth());
    }

    private static <T extends Mob> T mob(GameTestHelper helper, EntityType<T> type, double x, double z) {
        T m = helper.spawn(type, new BlockPos(1, UP, 1));
        m.setNoAi(true);
        m.moveTo(helper.absoluteVec(new Vec3(x, UP, z)));
        bare(m);
        return m;
    }

    private static void ticks(ServerPlayer p, int n) { for (int i = 0; i < n; i++) MobPowers.tick(p); }

    private static float lost(LivingEntity e) { return e.getMaxHealth() - e.getHealth(); }

    private static boolean is(double a, double b) { return Math.abs(a - b) < 0.02; }

    private static void done(GameTestHelper helper, ServerPlayer... all) {
        for (ServerPlayer p : all) {
            MobPowers.forTestsReset(p);
            ApexPowers.forTestsReset(p);
        }
        for (Entity e : helper.getLevel().getEntities((Entity) null, all[0].getBoundingBox().inflate(40, 12, 40), e -> !(e instanceof ServerPlayer))) e.discard();
        for (int x = -5; x < 14; x++) for (int z = -4; z < 24; z++) for (int y = -1; y < 8; y++) helper.setBlock(new BlockPos(x, UP + y, z), Blocks.AIR);
        helper.succeed();
    }

    /** Whoever wears the part has its power, one is ready, and all wait together; nobody gets out of that wait. */
    @GameTest(template = "floor", batch = "mob_power_rules")
    public static void onePowerIsReadyAndAllWait(GameTestHelper helper) {
        ServerPlayer p = with(helper, MobPower.WHIRL, MobPower.FUSE);
        helper.assertTrue(MobPowers.has(p).equals(java.util.List.of(MobPower.FUSE, MobPower.WHIRL)) && MobPowers.ready(p) == MobPower.FUSE, "Two, and the first is ready");
        helper.assertFalse(MobPowers.choose(p, MobPower.SWAP), "Not one they don't wear");
        helper.assertTrue(MobPowers.choose(p, MobPower.WHIRL) && MobPowers.press(p), "Another, and it begins");
        helper.assertTrue(!MobPowers.choose(p, MobPower.FUSE) && !ApexPowers.use(p), "Nothing else meanwhile");
        ticks(p, MobPower.WHIRL_TELL + MobPower.WHIRL_LASTS);
        helper.assertTrue(!MobPowers.busy(p) && MobPowers.restLeft(p) == MobPower.WHIRL.rests, "It rests from its end: " + MobPowers.restLeft(p));
        helper.assertTrue(MobPowers.choose(p, MobPower.FUSE) && !MobPowers.press(p), "And so does the other");
        var codec = MobPowers.Kept.CODEC;
        var ops = net.minecraft.nbt.NbtOps.INSTANCE;
        p.setData(Primordia.MOB_POWERS, codec.parse(ops, codec.encodeStart(ops, p.getData(Primordia.MOB_POWERS)).getOrThrow()).getOrThrow());
        helper.assertTrue(MobPowers.ready(p) == MobPower.FUSE && MobPowers.restLeft(p) == MobPower.WHIRL.rests, "A save keeps both");
        MobPowers.forTestsRested(p);
        CreatureEntity c = creature(helper, 4.5, 6.5);
        ApexPowers.hit(p, c, 1);
        helper.assertFalse(MobPowers.choose(p, MobPower.WHIRL), "No change in a fight");
        var g = Forms.genome(p).orElseThrow();
        Forms.set(p, Optional.of(g.withParts(g.parts().stream().filter(x -> !x.partId().equals(MobPower.FUSE.part)).toList())));
        helper.assertTrue(MobPowers.ready(p) == MobPower.WHIRL, "Without the part there is no power");
        done(helper, p);
    }

    /** Eight in the middle and half at the rim, half of that to a great one, and nobody else is touched. */
    @GameTest(template = "floor", batch = "mob_power_fuse")
    public static void fuseBurstsAndBreaksNothing(GameTestHelper helper) {
        ServerPlayer p = with(helper, MobPower.FUSE);
        CreatureEntity middle = creature(helper, 4.5, 4.5), alpha = creature(helper, 4.5, 4.5), behind = creature(helper, 4.5, 1.2), mine = creature(helper, 4.5, 4.5), rim = creature(helper, 0, 4.5);
        rim.setPos(p.getX() - MobPower.fuseRound(1) - rim.getBbWidth() / 2 + 0.01, p.getY(), p.getZ());
        alpha.makeAlpha(java.util.List.of());
        bare(alpha);
        mine.tame(p);
        bare(mine);
        for (int x = 0; x < 10; x++) for (int y = 0; y < 4; y++) helper.setBlock(new BlockPos(x, UP + y, 2), Blocks.STONE);
        behind.setPos(helper.absoluteVec(new Vec3(4.5, UP, 1.2)));
        helper.setBlock(new BlockPos(6, UP, 5), Blocks.GLASS);
        helper.setBlock(new BlockPos(2, UP + 1, 6), Blocks.STONE);
        ItemFrame frame = new ItemFrame(helper.getLevel(), helper.absolutePos(new BlockPos(2, UP + 1, 5)), helper.getTestRotation().rotate(Direction.NORTH));
        helper.getLevel().addFreshEntity(frame);
        ItemEntity item = new ItemEntity(helper.getLevel(), p.getX(), p.getY(), p.getZ() + 1, new ItemStack(Items.BONE));
        helper.getLevel().addFreshEntity(item);
        ServerPlayer friend = player(helper, 5.5, 4.5);
        float health = friend.getHealth();
        helper.assertTrue(MobPowers.press(p), "It is lit");
        ticks(p, 9);
        helper.assertTrue(PlayerShots.busy(p) && p.getAttributeValue(Attributes.MOVEMENT_SPEED) < p.getAttributeBaseValue(Attributes.MOVEMENT_SPEED), "Slow, and no bite");
        MobPowers.release(p);
        helper.assertTrue(lost(middle) == 0 && MobPowers.restLeft(p) == 0 && !MobPowers.busy(p) && !PlayerShots.busy(p), "Too short: nothing, and no wait");
        helper.assertTrue(MobPowers.press(p), "Again");
        ticks(p, MobPower.FUSE_FULL);
        MobPowers.release(p);
        helper.assertTrue(is(lost(middle), 8), "The middle took " + lost(middle));
        helper.assertTrue(is(lost(rim), 4), "The rim took " + lost(rim));
        helper.assertTrue(is(lost(alpha), 4) && alpha.getDeltaMovement().horizontalDistance() < 0.01, "The alpha took " + lost(alpha) + " and stands");
        helper.assertTrue(lost(behind) == 0, "Not through a wall");
        helper.assertTrue(lost(mine) == 0 && friend.getHealth() == health, "Nobody of theirs");
        helper.assertTrue(rim.getDeltaMovement().horizontalDistance() > 1 && rim.getDeltaMovement().y > 0.4, "Thrown: " + rim.getDeltaMovement());
        helper.assertTrue(frame.isAlive() && item.isAlive() && helper.getBlockState(new BlockPos(6, UP, 5)).is(Blocks.GLASS), "Nothing is broken");
        helper.assertTrue(MobPowers.restLeft(p) == MobPower.FUSE.rests && MobPowers.bareLeft(p, MobPower.FUSE) == MobPower.FUSE.rests, "It rests, and the pods are gone that long");
        MobPowers.forTestsReset(p);
        MobPowers.press(p);
        ticks(p, MobPower.FUSE_BURSTS);
        helper.assertTrue(!MobPowers.busy(p) && MobPowers.restLeft(p) > 0, "Held too long, it bursts by itself");
        done(helper, p, friend);
    }

    /** A tier III part keeps its power, hits a fifth harder, waits a fifth less and whirls a fifth longer (docs/move-power.md). */
    @GameTest(template = "floor", batch = "mob_power_tiers")
    public static void aBetterPartMakesABetterPower(GameTestHelper helper) {
        ServerPlayer p = with(helper, MobPower.FUSE, MobPower.WHIRL);
        var g = Forms.genome(p).orElseThrow();
        Forms.set(p, Optional.of(g.withParts(g.parts().stream().map(x -> !x.partId().equals(MobPower.FUSE.part) && !x.partId().equals(MobPower.WHIRL.part) ? x
                : new dev.primordia.core.genome.PartPlacement(x.partId() + "_3", x.seg(), x.angleDeg(), x.offset(), x.scale(), x.mirror(), x.shape())).toList())));
        CreatureEntity c = creature(helper, 4.5, 4.5);
        helper.assertTrue(MobPowers.has(p).size() == 2 && MobPowers.press(p), "It is lit");
        ticks(p, MobPower.FUSE_FULL);
        MobPowers.release(p);
        helper.assertTrue(is(lost(c), 9.6), "The middle took " + lost(c));
        helper.assertTrue(MobPowers.restLeft(p) == 640 && MobPowers.bareLeft(p, MobPower.FUSE) == 640, "It rests " + MobPowers.restLeft(p));
        MobPowers.rested(p, MobPower.WHIRL.name());
        helper.assertTrue(MobPowers.press(p), "It whirls");
        ticks(p, MobPower.WHIRL_TELL + 47);
        helper.assertTrue(MobPowers.busy(p), "Still, after the usual time");
        ticks(p, 1);
        helper.assertTrue(!MobPowers.busy(p) && MobPowers.restLeft(p) == 480, "It rests " + MobPowers.restLeft(p));
        done(helper, p);
    }

    /** Up by six blocks at most, and down again unhurt; from the air it does neither. */
    @GameTest(template = "floor", batch = "mob_power_fuse_jump")
    public static void fuseThrowsYouUpAndForgivesTheFall(GameTestHelper helper) {
        ServerPlayer p = with(helper, MobPower.FUSE);
        p.setDeltaMovement(Vec3.ZERO);
        MobPowers.press(p);
        ticks(p, MobPower.FUSE_FULL);
        MobPowers.release(p);
        double y = p.getY(), v = p.getDeltaMovement().y, high = 0;
        helper.assertTrue(is(v, MobPower.fuseJump(1)), "Up at " + v);
        for (double at = 0, s = v; s > 0; s = (s - 0.08) * 0.98) high = at += s;
        helper.assertTrue(high > 5.5 && high < 6.5, "It goes up " + high);
        p.setOnGround(false);
        p.setPos(p.getX(), y + high, p.getZ());
        ticks(p, 1);
        p.setPos(p.getX(), y, p.getZ());
        var fall = NeoForge.EVENT_BUS.post(new LivingFallEvent(p, (float) high, 1));
        helper.assertTrue(fall.getDistance() == 0, "That fall is free: " + fall.getDistance());
        helper.assertTrue(NeoForge.EVENT_BUS.post(new LivingFallEvent(p, 20, 1)).getDistance() > 10, "The next is not");
        MobPowers.forTestsReset(p);
        p.setOnGround(true);
        MobPowers.press(p);
        ticks(p, MobPower.FUSE_FULL);
        MobPowers.release(p);
        helper.runAfterDelay(12, () -> leavesTheGroundLate(helper, p));
    }

    /** Their own game says that they are up a moment late. */
    private static void leavesTheGroundLate(GameTestHelper helper, ServerPlayer p) {
        double y = p.getY();
        p.setOnGround(true);
        ticks(p, 1);
        p.setOnGround(false);
        p.setPos(p.getX(), y + 6, p.getZ());
        ticks(p, 1);
        p.setPos(p.getX(), y, p.getZ());
        helper.assertTrue(NeoForge.EVENT_BUS.post(new LivingFallEvent(p, 6, 1)).getDistance() == 0, "A slow line costs them nothing");
        MobPowers.forTestsReset(p);
        p.setOnGround(false);
        p.setDeltaMovement(0, -0.3, 0);
        MobPowers.press(p);
        ticks(p, MobPower.FUSE_FULL);
        MobPowers.release(p);
        helper.assertTrue(p.getDeltaMovement().y == -0.3 && MobPowers.restLeft(p) > 0, "In the air it only bursts");
        helper.assertTrue(NeoForge.EVENT_BUS.post(new LivingFallEvent(p, 20, 1)).getDistance() > 10, "and saves nobody");
        done(helper, p);
    }

    /** You stand where it stood and it stands where you did; a Fuse right after hurts it and doesn't throw it. */
    @GameTest(template = "floor", batch = "mob_power_swap")
    public static void swapTradesPlaces(GameTestHelper helper) {
        ServerPlayer p = with(helper, MobPower.SWAP, MobPower.FUSE);
        helper.assertTrue(MobPowers.choose(p, MobPower.SWAP), "Swap is ready");
        ItemEntity item = new ItemEntity(helper.getLevel(), p.getX(), p.getY(), p.getZ() + 1, new ItemStack(Items.BONE), 0, 0, 0);
        helper.getLevel().addFreshEntity(item);
        item.setPos(helper.absoluteVec(new Vec3(4.5, UP, 10.5)));
        aim(p, item);
        Vec3 mine = p.position(), its = item.position();
        helper.assertTrue(MobPowers.press(p), "An item will do");
        ticks(p, MobPower.SWAP_TELL);
        helper.assertTrue(p.position().distanceTo(its) < 0.1 && item.isAlive() && item.position().distanceTo(mine) < 0.1, "And it is where they were");
        item.discard();
        MobPowers.forTestsReset(p);
        helper.assertTrue(MobPowers.choose(p, MobPower.SWAP), "Swap again");
        CreatureEntity c = creature(helper, 4.5, 14.5);
        aim(p, c);
        mine = p.position();
        its = c.position();
        helper.assertTrue(MobPowers.press(p), "It has hold of it");
        ticks(p, MobPower.SWAP_TELL - 1);
        helper.assertTrue(p.position().equals(mine), "Not yet");
        ticks(p, 1);
        helper.assertTrue(p.position().distanceTo(its) < 0.1 && c.position().distanceTo(mine) < 0.1, "They traded places");
        helper.assertTrue(MobPowers.restLeft(p) == MobPower.SWAP.rests && lost(c) == 0 && c.isPinned() && !c.isOpen(), "It rests; the other is dazed, not hurt and not open");
        MobPowers.forTestsReset(p);
        c.setPos(p.position().add(1, 0, 0));
        c.setDeltaMovement(Vec3.ZERO);
        MobPowers.press(p);
        ticks(p, MobPower.FUSE_FULL);
        MobPowers.release(p);
        helper.assertTrue(lost(c) > 5 && c.getDeltaMovement().length() < 0.01, "A burst hurts it and doesn't throw it: " + lost(c) + " " + c.getDeltaMovement());
        done(helper, p);
    }

    /** Nobody is sent into harm, and nothing great, not theirs or not asking for it is moved. */
    @GameTest(template = "floor", batch = "mob_power_swap_no")
    public static void swapRefusesWhatIsUnsafe(GameTestHelper helper) {
        ServerPlayer p = with(helper, MobPower.SWAP);
        ServerPlayer other = player(helper, 4.5, 10.5);
        refused(helper, p, other, "a player");
        other.moveTo(helper.absoluteVec(new Vec3(-2.5, UP, -1.5)));
        CreatureEntity alpha = creature(helper, 4.5, 10.5);
        alpha.makeAlpha(java.util.List.of());
        refused(helper, p, alpha, "an alpha");
        alpha.discard();
        refused(helper, p, mob(helper, EntityType.VILLAGER, 4.5, 10.5), "a villager");
        CreatureEntity c = creature(helper, 4.5, 10.5);
        helper.setBlock(new BlockPos(6, UP, 10), Blocks.LAVA);
        refused(helper, p, c, "one by lava");
        helper.setBlock(new BlockPos(6, UP, 10), Blocks.AIR);
        for (int y = 0; y < 3; y++) helper.setBlock(new BlockPos(4, UP + y, 10), Blocks.STONE);
        c.setPos(helper.absoluteVec(new Vec3(4.5, UP + 3, 10.5)));
        refused(helper, p, c, "one on a pillar");
        for (int y = 0; y < 3; y++) helper.setBlock(new BlockPos(4, UP + y, 10), Blocks.AIR);
        c.setPos(helper.absoluteVec(new Vec3(4.5, UP, 10.5)));
        for (int x = 0; x < 10; x++) for (int y = 0; y < 6; y++) helper.setBlock(new BlockPos(x, UP + y, 8), Blocks.GLASS);
        refused(helper, p, c, "one behind glass");
        for (int x = 0; x < 10; x++) for (int y = 0; y < 6; y++) helper.setBlock(new BlockPos(x, UP + y, 8), Blocks.AIR);
        aim(p, c);
        helper.assertTrue(MobPowers.press(p), "Now nothing is against it");
        ticks(p, 5);
        helper.setBlock(new BlockPos(6, UP, 10), Blocks.LAVA);
        Vec3 at = p.position();
        ticks(p, MobPower.SWAP_TELL);
        helper.assertTrue(p.position().equals(at) && MobPowers.restLeft(p) == MobPower.SWAP_FIZZLE, "It fizzles, for a short wait");
        helper.setBlock(new BlockPos(6, UP, 10), Blocks.AIR);
        done(helper, p, other);
    }

    private static void refused(GameTestHelper helper, ServerPlayer p, Entity e, String who) {
        aim(p, e);
        helper.assertTrue(!MobPowers.press(p) && !MobPowers.busy(p) && MobPowers.restLeft(p) == 0, "Not with " + who);
        if (!(e instanceof ServerPlayer) && !(e instanceof CreatureEntity)) e.discard();
    }

    /** One ring does eight to one foe and no more, and sets nothing alight. */
    @GameTest(template = "floor", batch = "mob_power_ring", timeoutTicks = 200)
    public static void rodRingBurnsAndThrows(GameTestHelper helper) {
        ServerPlayer p = with(helper, MobPower.ROD_RING);
        CreatureEntity near = creature(helper, 4.5, 6.5), alpha = creature(helper, 2.8, 4.5);
        alpha.makeAlpha(java.util.List.of());
        bare(alpha);
        helper.assertTrue(MobPowers.press(p) && !MobPowers.press(p), "Up they go, and none is thrown yet");
        ticks(p, MobPower.RING_TELL + MobPower.BURN_EVERY);
        helper.assertTrue(is(lost(near), 1), "Burnt for " + lost(near));
        helper.assertTrue(is(lost(alpha), 0.5), "A great one for half: " + lost(alpha));
        aim(p, near);
        helper.assertTrue(MobPowers.press(p), "One");
        ticks(p, 4);
        helper.assertFalse(MobPowers.press(p), "Not so quickly");
        ticks(p, MobPower.ROD_APART);
        helper.assertTrue(MobPowers.press(p), "Two");
        helper.runAfterDelay(12, () -> {
            helper.assertTrue(is(lost(near), 5), "Two rods and a burn: " + lost(near));
            ticks(p, MobPower.BURN_EVERY * 2);
            helper.assertTrue(is(lost(near), 7), "And two more burns: " + lost(near));
            MobPowers.press(p);
            ticks(p, MobPower.ROD_APART);
            aim(p, near);
            helper.assertTrue(MobPowers.press(p) && !MobPowers.busy(p) && MobPowers.restLeft(p) == MobPower.ROD_RING.rests, "The fourth ends it at once");
            helper.runAfterDelay(20, () -> {
                helper.assertTrue(is(lost(near), 8), "Eight and no more: " + lost(near));
                helper.assertTrue(near.getRemainingFireTicks() <= 0 && helper.getLevel().getEntitiesOfClass(ThrownRod.class, p.getBoundingBox().inflate(30)).isEmpty(), "No fire, and no rod left");
                for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-5, -1, -5), p.blockPosition().offset(5, 3, 15))) helper.assertFalse(helper.getLevel().getBlockState(b).is(Blocks.FIRE), "No fire block");
                done(helper, p);
            });
        });
    }

    /** What hunted them goes for the fleece; what is great doesn't. The fleece takes its time, and grass helps it. */
    @GameTest(template = "floor", batch = "mob_power_shed")
    public static void shedLeavesADecoy(GameTestHelper helper) {
        ServerPlayer p = with(helper, MobPower.SHED);
        Mob wild = creature(helper, 4.5, 10.5), zombie = mob(helper, EntityType.ZOMBIE, 2.5, 10.5);
        CreatureEntity alpha = creature(helper, 8.5, 10.5);
        alpha.makeAlpha(java.util.List.of());
        for (Mob m : new Mob[]{wild, zombie, alpha}) m.setTarget(p);
        helper.assertTrue(wild.getTarget() == p && alpha.getTarget() == p, "They hunt them");
        helper.assertTrue(MobPowers.press(p), "Off it comes");
        ticks(p, MobPower.SHED_TELL);
        var all = helper.getLevel().getEntitiesOfClass(Decoy.class, p.getBoundingBox().inflate(3));
        helper.assertTrue(all.size() == 1, "One decoy");
        Decoy d = all.get(0);
        helper.assertTrue(d.getHealth() == MobPower.DECOY_HEALTH && d.genome().isPresent() && is(d.getBbHeight(), p.getBbHeight()), "In their shape");
        helper.assertTrue(wild.getTarget() == d && zombie.getTarget() == d && alpha.getTarget() == p, "The two are fooled and the alpha isn't");
        ApexPowers.hit(p, zombie, 1);
        helper.assertTrue(zombie.getTarget() == p, "Whoever they hit knows better");
        ticks(p, MobPower.DECOY_EVERY * 2);
        helper.assertTrue(zombie.getTarget() == p, "and isn't fooled again");
        d.invulnerableTime = 0;
        d.hurt(wild.damageSources().mobAttack(wild), 20);
        ticks(p, 1);
        helper.assertTrue(d.isRemoved() && wild.getTarget() != d && MobPowers.restLeft(p) == MobPower.SHED.rests, "Struck down, it is gone, and the wait begins");
        helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(6)).isEmpty(), "It leaves nothing");
        MobPowers.forTestsLater(p, 1000);
        helper.assertTrue(MobPowers.restLeft(p) == 0 && !MobPowers.press(p), "The wait is over, the fleece isn't back");
        MobPowers.forTestsReset(p);
        MobPowers.press(p);
        ticks(p, MobPower.SHED_TELL + MobPower.DECOY_TICKS);
        helper.assertTrue(!MobPowers.busy(p) && helper.getLevel().getEntitiesOfClass(Decoy.class, p.getBoundingBox().inflate(3)).isEmpty(), "By itself it stands for six seconds");
        MobPowers.forTestsLater(p, 500);
        BlockPos grass = new BlockPos(5, UP - 1, 5);
        helper.setBlock(grass, Blocks.GRASS_BLOCK);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(helper.absolutePos(grass)), Direction.UP, helper.absolutePos(grass), false);
        net.neoforged.neoforge.common.CommonHooks.onRightClickBlock(p, net.minecraft.world.InteractionHand.MAIN_HAND, helper.absolutePos(grass), hit);
        helper.assertTrue(MobPowers.bareLeft(p, MobPower.SHED) == 0 && helper.getBlockState(grass).is(Blocks.GRASS_BLOCK) && MobPowers.restLeft(p) > 0, "Grass brings it back, stays as it is and shortens no wait: " + MobPowers.bareLeft(p, MobPower.SHED) + ", " + MobPowers.restLeft(p));
        MobPowers.forTestsLater(p, 500);
        helper.assertTrue(MobPowers.press(p), "So it works again");
        done(helper, p);
    }

    /** Six health in eighty ticks, and no ordinary foe may pick them until a second after. */
    @GameTest(template = "floor", batch = "mob_power_dead")
    public static void playDeadHealsAndHides(GameTestHelper helper) {
        ServerPlayer p = with(helper, MobPower.PLAY_DEAD);
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
        p.setHealth(20);
        Mob wild = creature(helper, 4.5, 10.5);
        CreatureEntity alpha = creature(helper, 8.5, 10.5);
        alpha.makeAlpha(java.util.List.of());
        wild.setTarget(p);
        alpha.setTarget(p);
        helper.assertTrue(MobPowers.press(p), "Down");
        ticks(p, MobPower.DEAD_TELL + 1);
        helper.assertTrue(wild.getTarget() == null && alpha.getTarget() == p, "One is fooled and the alpha isn't");
        wild.setTarget(p);
        helper.assertTrue(wild.getTarget() == null, "It can't pick them");
        helper.assertTrue(PlayerShots.busy(p) && p.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0 && !dev.primordia.neoforge.form.Evade.allowed(p) && !MobPowers.press(p), "They lie still, and not up so soon");
        ticks(p, MobPower.DEAD_LASTS - 1);
        helper.assertTrue(p.getHealth() == 26 && !MobPowers.busy(p) && MobPowers.restLeft(p) == MobPower.PLAY_DEAD.rests, "Healed " + (p.getHealth() - 20));
        wild.setTarget(p);
        helper.assertTrue(wild.getTarget() == null && p.getAttributeValue(Attributes.MOVEMENT_SPEED) > 0, "For a moment after, still not");
        MobPowers.acted(p);
        wild.setTarget(p);
        helper.assertTrue(wild.getTarget() == p, "Until they do something");
        MobPowers.forTestsReset(p);
        p.setHealth(20);
        MobPowers.press(p);
        ticks(p, MobPower.DEAD_TELL + 30);
        p.invulnerableTime = 0;
        p.hurt(p.damageSources().generic(), 1);
        helper.assertTrue(!MobPowers.busy(p) && p.getHealth() == 21 && MobPowers.restLeft(p) == MobPower.PLAY_DEAD.rests, "A blow ends it: " + p.getHealth());
        wild.setTarget(p);
        helper.assertTrue(wild.getTarget() == p, "with no moment after");
        MobPowers.forTestsReset(p);
        MobPowers.press(p);
        ticks(p, 3);
        p.invulnerableTime = 0;
        p.hurt(p.damageSources().generic(), 1);
        helper.assertTrue(!MobPowers.busy(p) && MobPowers.restLeft(p) == MobPower.DEAD_SPOILT, "Struck as they drop, it is off for a short wait");
        MobPowers.forTestsReset(p);
        MobPowers.press(p);
        ticks(p, MobPower.DEAD_TELL + 5);
        p.setPos(p.getX() + MobPower.DEAD_DRIFT + 0.5, p.getY(), p.getZ());
        ticks(p, 1);
        helper.assertTrue(!MobPowers.busy(p) && MobPowers.restLeft(p) == MobPower.PLAY_DEAD.rests, "Whoever gets about isn't dead");
        MobPowers.forTestsReset(p);
        MobPowers.press(p);
        ticks(p, 3);
        NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(p, p.damageSources().generic()));
        helper.assertTrue(!MobPowers.busy(p) && MobPowers.restLeft(p) > 0, "Death ends it, and the wait begins");
        MobPowers.forTestsReset(p);
        p.setOnGround(false);
        helper.assertFalse(MobPowers.press(p), "Not in the air");
        done(helper, p);
    }

    private static Arrow arrow(GameTestHelper helper, LivingEntity by, ServerPlayer at, double damage) {
        Arrow a = new Arrow(helper.getLevel(), by, new ItemStack(Items.ARROW), null);
        a.setBaseDamage(damage);
        Vec3 from = by.getEyePosition(), way = at.getBoundingBox().getCenter().subtract(from);
        a.setPos(from.add(way.normalize()));
        a.shoot(way.x, way.y + 0.3, way.z, 1.6f, 0);
        helper.getLevel().addFreshEntity(a);
        return a;
    }

    /** A skeleton's arrow goes back to it with its own harm; one that comes too late hits. */
    @GameTest(template = "floor", batch = "mob_power_whirl", timeoutTicks = 200)
    public static void whirlSendsArrowsBack(GameTestHelper helper) {
        ServerPlayer p = with(helper, MobPower.WHIRL);
        var skeleton = mob(helper, EntityType.SKELETON, 4.5, 13.5);
        float health = p.getHealth();
        helper.assertTrue(MobPowers.press(p), "It whirls");
        ticks(p, MobPower.WHIRL_TELL);
        Arrow a = arrow(helper, skeleton, p, 2);
        helper.onEachTick(() -> { if (MobPowers.busy(p)) MobPowers.tick(p); });
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(p.getHealth() == health, "They are unhurt");
            helper.assertTrue(lost(skeleton) > 0 && lost(skeleton) <= 5, "It took its own arrow: " + lost(skeleton) + ", and that is " + (a.isRemoved() ? "gone" : "at " + helper.relativeVec(a.position())));
            helper.assertTrue(a.pickup != net.minecraft.world.entity.projectile.AbstractArrow.Pickup.ALLOWED, "Nobody earns an arrow");
            helper.runAfterDelay(25, () -> {
                helper.assertFalse(MobPowers.busy(p), "The wind has dropped");
                arrow(helper, skeleton, p, 2);
                helper.runAfterDelay(25, () -> {
                    helper.assertTrue(p.getHealth() < health, "Now an arrow hits");
                    done(helper, p);
                });
            });
        });
    }

    /** A boss's shot is only flung aside, and a great fireball breaks no block wherever it goes. */
    @GameTest(template = "floor", batch = "mob_power_whirl_boss", timeoutTicks = 200)
    public static void whirlFlingsABosssShotAside(GameTestHelper helper) {
        ServerPlayer p = with(helper, MobPower.WHIRL);
        WitherBoss wither = mob(helper, EntityType.WITHER, 4.5, 20.5);
        var ghast = mob(helper, EntityType.GHAST, 4.5, 17.5);
        float health = p.getHealth();
        MobPowers.press(p);
        ticks(p, MobPower.WHIRL_TELL);
        helper.onEachTick(() -> { if (MobPowers.busy(p)) MobPowers.tick(p); });
        WitherSkull skull = new WitherSkull(helper.getLevel(), wither, new Vec3(0, 0, 0));
        Vec3 mid = p.getBoundingBox().getCenter(), from = helper.absoluteVec(new Vec3(4.5, UP, 9.5));
        from = new Vec3(from.x, mid.y, from.z);
        skull.setPos(from);
        skull.setDeltaMovement(mid.subtract(from).normalize());
        helper.getLevel().addFreshEntity(skull);
        LargeFireball ball = new LargeFireball(helper.getLevel(), ghast, mid.subtract(from).normalize(), 1);
        ball.setPos(from.add(mid.subtract(from).normalize().scale(-2)));
        ball.setDeltaMovement(mid.subtract(from).normalize());
        helper.getLevel().addFreshEntity(ball);
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(p.getHealth() == health && is(lost(wither), 0), "Neither is hurt: " + lost(wither));
            helper.assertTrue(skull.isRemoved() && ball.isRemoved(), "Both are spent");
            helper.assertTrue(lost(ghast) > 0, "The ghast has its own back");
            for (int x = 0; x < 10; x++) for (int z = 0; z < 20; z++) helper.assertBlockPresent(Blocks.STONE, new BlockPos(x, UP - 1, z));
            done(helper, p);
        });
    }

    /** Another player's arrow is let be where players can't fight, and where they can it goes back for so much and no more. */
    @GameTest(template = "floor", batch = "mob_power_whirl_pvp", timeoutTicks = 200)
    public static void whirlAndOtherPlayers(GameTestHelper helper) {
        ServerPlayer p = with(helper, MobPower.WHIRL), o = player(helper, 4.5, 14.5);
        o.getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
        o.setHealth(o.getMaxHealth());
        boolean pvp = p.server.isPvpAllowed();
        helper.runAfterDelay(45, () -> p.server.setPvpAllowed(pvp)); // also if it fails
        p.server.setPvpAllowed(false);
        MobPowers.press(p);
        ticks(p, MobPower.WHIRL_TELL);
        Arrow a = arrow(helper, o, p, 2);
        a.setPos(p.getBoundingBox().getCenter().add(0, 0, 0).add(o.position().subtract(p.position()).normalize().scale(2)));
        ticks(p, 1);
        helper.assertTrue(a.getOwner() == o && !a.isRemoved(), "Without PvP it is let be");
        a.discard();
        p.server.setPvpAllowed(true);
        var trident = new net.minecraft.world.entity.projectile.ThrownTrident(helper.getLevel(), o, new ItemStack(Items.TRIDENT));
        trident.setPos(p.getBoundingBox().getCenter().add(o.position().subtract(p.position()).normalize().scale(2)));
        trident.setDeltaMovement(p.position().subtract(o.position()).normalize());
        helper.getLevel().addFreshEntity(trident);
        ticks(p, 1);
        helper.assertTrue(trident.getOwner() == o && !trident.isRemoved(), "A trident stays theirs");
        trident.discard();
        arrow(helper, o, p, 6);
        helper.onEachTick(() -> { if (MobPowers.busy(p)) MobPowers.tick(p); });
        helper.runAfterDelay(14, () -> arrow(helper, o, p, 6));
        helper.runAfterDelay(36, () -> {
            p.server.setPvpAllowed(pvp);
            helper.assertTrue(lost(o) > 5 && lost(o) <= WeaponRules.PLAYER_CAP, "Two heavy arrows came back for six: " + lost(o));
            done(helper, p, o);
        });
    }
}
