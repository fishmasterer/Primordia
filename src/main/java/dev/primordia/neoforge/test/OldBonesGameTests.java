package dev.primordia.neoforge.test;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.core.death.Fate;
import dev.primordia.neoforge.death.Deaths;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.GoalScent;
import dev.primordia.neoforge.remains.BoneFetch;
import dev.primordia.neoforge.remains.BonesEntity;
import dev.primordia.neoforge.remains.OldBones;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

/** A player's old bones keep what they carried, for them alone, and never lose or double any of it. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class OldBonesGameTests {
    private OldBonesGameTests() {}

    private static ServerPlayer carrier(GameTestHelper helper, Vec3 at) {
        ServerPlayer p = TestPlayers.survival(helper);
        TestPlayers.ready(p);
        var body = Presets.ALL.get("starter").apply(p.getUUID());
        var parts = new java.util.ArrayList<>(body.parts());
        parts.add(new dev.primordia.core.genome.PartPlacement("primordia:arm_grasper", 0.72, 100, dev.primordia.core.anim.Vec3.ZERO, 1, true)); // two arms, or it would have no off hand
        Forms.set(p, Optional.of(body.withParts(parts)));
        Vec3 to = helper.absoluteVec(at);
        p.moveTo(to.x, to.y, to.z, 30, 0);
        p.getInventory().clearContent();
        p.getInventory().setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        p.getInventory().setItem(20, new ItemStack(Items.IRON_INGOT, 33));
        p.getInventory().setItem(22, new ItemStack(Items.IRON_INGOT, 33));
        p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        p.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TORCH, 7));
        return p;
    }

    private static void kill(ServerPlayer p) { p.hurt(p.damageSources().genericKill(), Float.MAX_VALUE); }

    private static ServerPlayer again(ServerPlayer p) {
        ServerPlayer n = p.server.getPlayerList().respawn(p, false, Entity.RemovalReason.KILLED);
        TestPlayers.ready(n);
        return n;
    }

    private static int count(ServerPlayer p, net.minecraft.world.item.Item item) { return p.getInventory().countItem(item); }

    private static List<ItemEntity> dropped(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(12));
    }

    private static BonesEntity bones(GameTestHelper helper, ServerPlayer p, int which) {
        return helper.getLevel().getEntity(OldBones.of(p).get(which).id()) instanceof BonesEntity b ? b : null;
    }

    private static void dig(BonesEntity b, ServerPlayer p) { b.interactAt(p, Vec3.ZERO, InteractionHand.MAIN_HAND); }

    /** What the last scene tells is what happened (docs/death-scene.md), and a new life starts from nothing. */
    @GameTest(template = "floor", batch = "old_bones")
    public static void theLastSceneTellsTheLife(GameTestHelper helper) {
        ServerPlayer p = carrier(helper, new Vec3(2.5, 2, 2.5));
        var far = net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.WALK_ONE_CM);
        int before = Deaths.ended(p, "fall", null).walked();
        p.awardStat(far, 12_300);
        Deaths.Life life = Deaths.ended(p, "fall", null);
        helper.assertTrue(life.fate() == Fate.FALL && life.killer() == -1 && life.walked() == before + 123, "How they fell, and how far they came: " + life);
        helper.assertTrue(life.things() == Deaths.Things.BONES && life.count() == 1 + 33 + 33 + 1 + 7, "What the bones keep: " + life);
        var foe = net.minecraft.world.entity.EntityType.ZOMBIE.create(helper.getLevel());
        helper.assertTrue(Deaths.ended(p, "mob", foe).fate() == Fate.SLAIN && Deaths.ended(p, "player", p).killer() == -1, "Whoever did it, and never oneself");
        kill(p);
        ServerPlayer n = again(p);
        life = Deaths.ended(n, "fall", null);
        helper.assertTrue(life.walked() == 0 && life.things() == Deaths.Things.NONE, "The next life starts from nothing: " + life);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "old_bones", timeoutTicks = 200)
    public static void bonesKeepEverythingForTheirOwnerAlone(GameTestHelper helper) {
        ServerPlayer[] p = {carrier(helper, new Vec3(2.5, 2, 2.5))};
        p[0].giveExperienceLevels(5);
        kill(p[0]);
        helper.assertTrue(p[0].isDeadOrDying(), "They died");
        helper.assertTrue(OldBones.of(p[0]).size() == 1 && OldBones.of(p[0]).getFirst().xp() > 0, "One set of bones, with the experience: " + OldBones.of(p[0]));
        helper.assertTrue(dropped(helper).isEmpty() && p[0].getInventory().isEmpty(), "Nothing lies about and the bag is empty");
        p[0] = again(p[0]);
        helper.assertTrue(p[0].getInventory().isEmpty() && OldBones.of(p[0]).size() == 1, "They hatch without their things, which are still theirs");
        Vec3 at = OldBones.of(p[0]).getFirst().place();
        p[0].moveTo(at.x + 1, at.y, at.z);
        ServerPlayer other = TestPlayers.survival(helper);
        other.moveTo(at.x - 1, at.y, at.z);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(bones(helper, p[0], 0) != null, "The skeleton shows"))
                .thenExecuteFor(60, () -> dig(bones(helper, p[0], 0), other))
                .thenExecute(() -> {
                    helper.assertTrue(bones(helper, p[0], 0).dug() == 0 && count(other, Items.IRON_INGOT) == 0, "Nobody else gets anywhere");
                    p[0].getInventory().setItem(20, new ItemStack(Items.APPLE)); // a slot that is taken by now
                    helper.assertTrue(GoalScent.target(p[0]).pos().equals(OldBones.of(p[0]).getFirst().at().pos()), "A sniff leads to them");
                })
                .thenExecuteFor(20, () -> { if (!OldBones.of(p[0]).isEmpty() && bones(helper, p[0], 0) != null) dig(bones(helper, p[0], 0), p[0]); })
                .thenExecute(() -> helper.assertTrue(OldBones.of(p[0]).size() == 1, "It takes more than a second"))
                .thenWaitUntil(() -> {
                    if (!OldBones.of(p[0]).isEmpty() && bones(helper, p[0], 0) != null) dig(bones(helper, p[0], 0), p[0]);
                    helper.assertTrue(OldBones.of(p[0]).isEmpty(), "Dug up");
                })
                .thenExecute(() -> {
                    var inv = p[0].getInventory();
                    helper.assertTrue(inv.getItem(0).is(Items.DIAMOND_PICKAXE) && inv.getItem(22).is(Items.IRON_INGOT) && inv.getItem(20).is(Items.APPLE)
                            && p[0].getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE) && p[0].getOffhandItem().getCount() == 7, "Each thing is where it was: " + inv.items);
                    helper.assertTrue(count(p[0], Items.IRON_INGOT) == 66 && p[0].totalExperience > 0, "and nothing is lost or doubled: " + count(p[0], Items.IRON_INGOT));
                })
                .thenIdle(25)
                .thenExecute(() -> helper.assertTrue(helper.getLevel().getEntitiesOfClass(BonesEntity.class, new AABB(BlockPos.containing(at)).inflate(4)).isEmpty() && dropped(helper).isEmpty(), "No bones are left"))
                .thenSucceed();
    }

    /** Two deaths leave two skeletons. A lost entity comes back, and one that is left over from an older save goes. */
    @GameTest(template = "floor", batch = "old_bones", timeoutTicks = 200)
    public static void bonesOutliveTheirEntityAndASecondDeath(GameTestHelper helper) {
        ServerPlayer[] p = {carrier(helper, new Vec3(1.5, 2, 1.5))};
        kill(p[0]);
        p[0] = again(p[0]);
        Vec3 to = helper.absoluteVec(new Vec3(5.5, 2, 5.5));
        p[0].moveTo(to.x, to.y, to.z);
        p[0].getInventory().clearContent();
        p[0].getInventory().setItem(3, new ItemStack(Items.BREAD, 4));
        kill(p[0]);
        p[0] = again(p[0]);
        p[0].moveTo(to.x, to.y, to.z);
        helper.assertTrue(OldBones.of(p[0]).size() == 2, "Both lie there: " + OldBones.of(p[0]).size());
        // Through a save and back.
        var ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        var saved = OldBones.CODEC.encodeStart(ops, OldBones.of(p[0])).getOrThrow();
        var loaded = OldBones.CODEC.parse(ops, saved).getOrThrow();
        helper.assertTrue(loaded.size() == 2 && loaded.getFirst().kept().size() == 5 && loaded.getFirst().kept().stream().mapToInt(k -> k.stack().getCount()).sum() == 1 + 66 + 1 + 7
                && loaded.getFirst().kept().stream().anyMatch(k -> k.slot() == 22) && loaded.getLast().at().equals(OldBones.of(p[0]).getLast().at()), "Saved whole: " + loaded);
        CompoundTag[] stale = new CompoundTag[1];
        java.util.UUID[] gone = {OldBones.of(p[0]).getLast().id()};
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(bones(helper, p[0], 0) != null && bones(helper, p[0], 1) != null, "Both skeletons show"))
                .thenExecute(() -> {
                    stale[0] = new CompoundTag();
                    bones(helper, p[0], 1).save(stale[0]);
                    bones(helper, p[0], 0).discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(bones(helper, p[0], 0) != null, "One that was removed is back"))
                .thenExecute(() -> {
                    bones(helper, p[0], 1).discard();
                    helper.assertTrue(OldBones.giveBack(p[0], gone[0]) && !OldBones.giveBack(p[0], gone[0]), "They give their things once");
                    helper.assertTrue(count(p[0], Items.BREAD) == 4, "The bread is back");
                })
                .thenIdle(2)
                .thenExecute(() -> net.minecraft.world.entity.EntityType.create(stale[0], helper.getLevel()).ifPresent(helper.getLevel()::addFreshEntity))
                .thenWaitUntil(() -> helper.assertTrue(helper.getLevel().getEntity(gone[0]) == null, "Bones from before that hold nothing and go"))
                .thenExecute(() -> helper.assertTrue(count(p[0], Items.BREAD) == 4 && OldBones.of(p[0]).size() == 1, "and gave nothing"))
                .thenSucceed();
    }

    /** In lava, or out of the world, they lie on the last good ground; with the bag kept there are none. */
    @GameTest(template = "floor", batch = "old_bones", timeoutTicks = 200)
    public static void bonesLieOnGoodGround(GameTestHelper helper) {
        ServerPlayer[] p = {carrier(helper, new Vec3(1.5, 2, 1.5))};
        BlockPos lava = new BlockPos(5, 2, 5);
        helper.setBlock(lava, Blocks.LAVA);
        Vec3 ground = p[0].position();
        p[0].setOnGround(true);
        var rules = helper.getLevel().getGameRules();
        helper.startSequence().thenIdle(15).thenExecute(() -> {
            Vec3 in = helper.absoluteVec(new Vec3(5.5, 2.2, 5.5));
            p[0].moveTo(in.x, in.y, in.z);
            kill(p[0]);
            Vec3 at = OldBones.of(p[0]).getFirst().place();
            helper.assertTrue(!helper.getLevel().getFluidState(BlockPos.containing(at)).is(net.minecraft.tags.FluidTags.LAVA) && at.distanceTo(in) < 12, "Out of the lava: " + at + ", they stood at " + ground);
            p[0] = again(p[0]);
            p[0].getInventory().clearContent();
            p[0].getInventory().setItem(1, new ItemStack(Items.BREAD));
            p[0].moveTo(in.x, helper.getLevel().getMinBuildHeight() - 30, in.z);
            kill(p[0]);
            helper.assertTrue(OldBones.of(p[0]).size() == 2 && OldBones.of(p[0]).getLast().y() >= helper.getLevel().getMinBuildHeight(), "Not in the void: " + OldBones.of(p[0]).getLast().y());
            p[0] = again(p[0]);
            p[0].getInventory().clearContent();
            p[0].getInventory().setItem(1, new ItemStack(Items.BREAD));
            boolean was = rules.getBoolean(GameRules.RULE_KEEPINVENTORY);
            rules.getRule(GameRules.RULE_KEEPINVENTORY).set(true, helper.getLevel().getServer());
            kill(p[0]);
            p[0] = again(p[0]);
            rules.getRule(GameRules.RULE_KEEPINVENTORY).set(was, helper.getLevel().getServer());
            helper.assertTrue(count(p[0], Items.BREAD) == 1 && OldBones.of(p[0]).size() == 2, "With the bag kept, nothing is left behind");
        }).thenSucceed();
    }

    /** Sent from the order wheel with no whistle, the player's own companion brings everything, once; broken off, it all stays in the bones. */
    @GameTest(template = "floor", batch = "old_bones", timeoutTicks = 300)
    public static void aCompanionFetchesFromTheBones(GameTestHelper helper) {
        ServerPlayer[] p = {carrier(helper, new Vec3(2.5, 2, 2.5))};
        kill(p[0]);
        p[0] = again(p[0]);
        Vec3 at = helper.absoluteVec(new Vec3(5.5, 2, 5.5));
        p[0].moveTo(at.x, at.y, at.z);
        p[0].setOnGround(true);
        p[0].getInventory().clearContent();
        ServerPlayer other = TestPlayers.survival(helper);
        other.moveTo(at.x, at.y, at.z);
        CreatureEntity theirs = companion(helper, other);
        helper.assertTrue(!fetch(p[0]) && !theirs.away(), "Another player's companion doesn't go");
        CreatureEntity mine = companion(helper, p[0]);
        helper.assertTrue(!fetch(other) && !BoneFetch.out(other), "Another player has nothing to send for");
        helper.assertTrue(fetch(p[0]), "It goes, with no whistle in hand");
        for (int i = 0; i < 5; i++) BoneFetch.pass(p[0]);
        helper.assertTrue(mine.away() && !theirs.away() && !mine.travelsWithOwner() && OldBones.of(p[0]).size() == 1 && p[0].getInventory().isEmpty(), "It is gone, and the things are still in the bones");
        BoneFetch.stop(p[0]);
        helper.assertTrue(!mine.away() && mine.holdAt() == null && mine.travelsWithOwner() && !BoneFetch.out(p[0]) && OldBones.of(p[0]).size() == 1 && p[0].getInventory().isEmpty(), "Broken off, nothing is lost");
        helper.assertTrue(fetch(p[0]), "It can be sent again");
        for (int i = 0; i < 40 && BoneFetch.out(p[0]); i++) BoneFetch.pass(p[0]);
        helper.assertTrue(!mine.away() && mine.isAlive() && mine.distanceTo(p[0]) < 8 && mine.holdAt() == null, "It is back beside them: " + mine.distanceTo(p[0]));
        helper.assertTrue(OldBones.of(p[0]).isEmpty() && count(p[0], Items.IRON_INGOT) == 66 && p[0].getInventory().getItem(0).is(Items.DIAMOND_PICKAXE)
                && count(other, Items.IRON_INGOT) == 0, "with everything, once: " + p[0].getInventory().items);
        helper.assertTrue(!fetch(p[0]), "Then there is nothing to fetch");
        // Dug up by hand while it is out: it comes back with nothing.
        kill(p[0]);
        p[0] = again(p[0]);
        p[0].moveTo(at.x, at.y, at.z);
        mine.rejoin(p[0]);
        helper.assertTrue(fetch(p[0]), "Off once more");
        for (int i = 0; i < 4; i++) BoneFetch.pass(p[0]);
        helper.assertTrue(OldBones.giveBack(p[0], OldBones.of(p[0]).getFirst().id()), "They dig it up themselves");
        int had = count(p[0], Items.IRON_INGOT);
        BoneFetch.pass(p[0]);
        helper.assertTrue(!BoneFetch.out(p[0]) && !mine.away() && count(p[0], Items.IRON_INGOT) == had && had == 66, "Nothing is doubled: " + had);
        helper.succeed();
    }

    /** The scent pouch they hatched with again stays the only one. Without one, the old pouch comes back. */
    @GameTest(template = "floor", batch = "old_bones", timeoutTicks = 100)
    public static void bonesBringNoSecondScentPouch(GameTestHelper helper) {
        ServerPlayer p = carrier(helper, new Vec3(2.5, 2, 2.5));
        for (boolean has : new boolean[] {true, false}) {
            p.getInventory().clearContent();
            p.getInventory().setItem(4, GoalScent.create());
            p.getInventory().setItem(5, new ItemStack(Items.BREAD, 3));
            kill(p);
            p = again(p);
            p.getInventory().clearContent();
            if (has) p.getInventory().setItem(8, GoalScent.create());
            helper.assertTrue(OldBones.giveBack(p, OldBones.of(p).getFirst().id()), "They have their things");
            helper.assertTrue(count(p, Primordia.GOAL_SCENT.get()) == 1 && count(p, Items.BREAD) == 3, "One pouch and the rest: " + p.getInventory().items);
        }
        helper.succeed();
    }

    private static CreatureEntity companion(GameTestHelper helper, ServerPlayer owner) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 2, 4));
        c.setGenome(Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()));
        c.tame(owner);
        return c;
    }

    /** As the client asks for it. Whether one is off now. */
    private static boolean fetch(ServerPlayer p) {
        dev.primordia.neoforge.network.WhistleOrderPayload.give(p, dev.primordia.core.companion.OrderWheel.Entry.FETCH);
        return BoneFetch.out(p);
    }
}
