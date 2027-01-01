package dev.primordia.neoforge.test;

import dev.primordia.core.progress.StudyLadder;
import dev.primordia.core.remains.BodyPieces;
import dev.primordia.core.remains.RemainsRules.Zone;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.remains.BodyStudy;
import dev.primordia.neoforge.remains.RemainsEntity;
import dev.primordia.neoforge.remains.RetiredKeepsakes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;
import java.util.UUID;

/** Creature loot, step 1: a hunted wild creature lies as Remains and gives the part you look at. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class RemainsGameTests {
    private RemainsGameTests() {}

    @GameTest(template = "floor", batch = "remains", timeoutTicks = 100)
    public static void huntedCreatureLeavesRemainsToTakeFrom(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        CreatureEntity wild = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 2, 3));
        wild.setGenome(Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()));
        wild.setNoAi(true);
        wild.hurt(p.damageSources().playerAttack(p), 10_000);
        helper.assertTrue(wild.isDeadOrDying(), "The wild creature died");
        AABB area = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(8);
        helper.succeedWhen(() -> {
            var found = helper.getLevel().getEntitiesOfClass(RemainsEntity.class, area);
            helper.assertTrue(found.size() == 1, "One body lies where the creature fell, found " + found.size());
            RemainsEntity r = found.get(0);
            if (r.takesLeft() > 0) {
                helper.assertTrue(r.genome().isPresent(), "The Remains keep the creature's design");
                int takes = r.takesLeft();
                helper.assertTrue(takes >= 1 && takes <= 2, "An ordinary creature gives 1 take, 2 on a clean kill: " + takes);
                // It fell over sideways, so it lies beside where it stood, and its own place is under it.
                helper.assertTrue(r.feet().horizontalDistance() > 0.2, "It is in the middle of where it lies: " + r.feet());
                double yaw = Math.toRadians(r.getYRot());
                Vec3 nose = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw)).scale(r.genome().get().spineLength() * r.bodyScale() * 0.45);
                helper.assertTrue(lookDown(p, r, r.position()) == Zone.MIDDLE, "Its middle is where it is seen");
                helper.assertTrue(lookDown(p, r, r.position().subtract(nose)) == Zone.REAR, "And its rear");
                helper.assertTrue(lookDown(p, r, r.position().add(nose)) == Zone.HEAD, "And its head");
                helper.assertTrue(lookDown(p, r, r.position().add(r.feet().scale(3))) == null, "There is nothing beyond where it stood");
                r.getParts()[0].interactAt(p, nose.add(0, 0.2, 0), InteractionHand.MAIN_HAND);
                helper.assertTrue(r.takesLeft() == takes - 1, "A take uses one up");
            }
            var items = helper.getLevel().getEntitiesOfClass(ItemEntity.class, area);
            helper.assertTrue(items.stream().anyMatch(i -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i.getItem().getItem()).getNamespace().equals("minecraft")),
                    "The take gave vanilla items");
        });
    }

    /** What a look straight down at a place touches of a body, or null. */
    private static Zone lookDown(ServerPlayer p, RemainsEntity r, Vec3 at) {
        Vec3 from = at.add(0, 3, 0), to = at.add(0, -0.5, 0);
        var hit = ProjectileUtil.getEntityHitResult(p, from, to, new AABB(from, to).inflate(1), e -> e.isPickable() && e.is(r), 100);
        return hit == null ? null : r.zoneAt(hit.getLocation());
    }

    /** Step 2: every part of a species you learn fills its body outline and pays "Know its body", with no item for it. */
    /** An apex takes its time to die and hurts nobody by it. The world may stop halfway: it is still dying when it is back, and leaves one body. */
    @GameTest(template = "floor", batch = "remains", timeoutTicks = 260)
    public static void apexDiesInItsOwnTimeEvenIfTheWorldStops(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        var at = helper.absoluteVec(new Vec3(3, 2, 3));
        p.moveTo(at.x + 1.5, at.y, at.z);
        CreatureEntity boss = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 2, 2));
        boss.setGenome(dev.primordia.neoforge.progress.ApexDesigns.load(helper.getLevel(), dev.primordia.neoforge.progress.ApexDesigns.SWAMP));
        boss.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
        boss.setNoAi(true);
        float health = p.getHealth();
        int whole = dev.primordia.core.anim.DeathMotion.ticks(boss.apexBody(), true);
        helper.assertTrue("mire".equals(boss.apexBody()) && whole > 60, "The Miremother has a death of her own: " + boss.apexBody() + " " + whole);
        AABB area = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(8);
        boss.hurt(p.damageSources().playerAttack(p), 100_000);
        helper.assertTrue(boss.isDeadOrDying(), "It died");
        CreatureEntity[] back = new CreatureEntity[1];
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(!boss.isRemoved() && helper.getLevel().getEntitiesOfClass(RemainsEntity.class, area).isEmpty(), "Still dying after 30 ticks");
            CompoundTag tag = new CompoundTag();
            helper.assertTrue(boss.save(tag), "It is saved while it dies");
            boss.discard();
            back[0] = (CreatureEntity) net.minecraft.world.entity.EntityType.create(tag, helper.getLevel()).orElseThrow();
            helper.getLevel().addFreshEntity(back[0]);
        });
        helper.runAfterDelay(60, () -> helper.assertTrue(back[0].isDeadOrDying() && !back[0].isRemoved() && back[0].deathTime > 40, "It goes on dying where it was: " + back[0].deathTime));
        helper.runAfterDelay(whole + 10, () -> {
            var found = helper.getLevel().getEntitiesOfClass(RemainsEntity.class, area);
            helper.assertTrue(back[0].isRemoved() && found.size() == 1 && found.get(0).apex(), "One body lies there, an apex's: " + found.size());
            helper.assertTrue(p.getHealth() == health, "It hurt nobody as it went");
            found.get(0).discard();
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "remains")
    public static void piecesFillTheBodyOutline(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        var body = Presets.ALL.get("starter").apply(UUID.randomUUID());
        String species = body.id().toString();
        var outline = BodyPieces.outline(body);
        helper.assertTrue(outline.size() >= 2, "The starter has a few parts");
        p.getInventory().clearContent();
        for (int i = 0; i < outline.size(); i++) {
            helper.assertTrue(BodyStudy.learn(p, body, outline.get(i), BodyPieces.Stamp.TAKEN), "A new piece");
            var rec = Journals.get(p).species().get(species);
            helper.assertTrue(rec != null && rec.pieces().size() == i + 1, "Each piece lights a part of the outline");
            helper.assertTrue(rec.studied(StudyLadder.Rung.KNOW_BODY) == (i == outline.size() - 1), "Know its body only once every part is known");
        }
        helper.assertTrue(!BodyStudy.learn(p, body, outline.get(0), BodyPieces.Stamp.GIVEN), "A piece you know is not new again");
        helper.assertTrue(p.getInventory().isEmpty(), "Learning a piece puts nothing in your bags");
        BodyStudy.given(p, body, outline.get(0));
        for (ItemStack s : p.getInventory().items)
            helper.assertTrue(s.isEmpty() || BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals("minecraft"), "A friend's gift is vanilla items only: " + s);
        helper.succeed();
    }

    /** Keepsakes, Trophy Racks and tool tips are gone. What an old save holds of them loads, and a tipped sword is still a sword. */
    @GameTest(template = "floor", batch = "remains")
    public static void oldKeepsakesLoadSafely(GameTestHelper helper) {
        CompoundTag piece = new CompoundTag();
        piece.putString("part", "primordia:mouth_fangs");
        piece.putString("species", "sp");
        ItemStack bone = old(helper, "primordia:keepsake", 3, "primordia:keepsake", piece);
        helper.assertTrue(bone.is(Items.BONE) && bone.getCount() == 3, "Old Keepsakes load as bones: " + bone);
        RetiredKeepsakes.clean(bone);
        helper.assertTrue(ItemStack.isSameItemSameComponents(bone, new ItemStack(Items.BONE)), "And stack with other bones");

        CompoundTag tip = new CompoundTag();
        tip.putString("part", "primordia:mouth_fangs");
        tip.putString("family", "fang");
        ItemStack sword = old(helper, "minecraft:iron_sword", 1, "primordia:keepsake_tip", tip);
        helper.assertTrue(sword.is(Items.IRON_SWORD), "A tipped sword is not lost: " + sword);
        RetiredKeepsakes.clean(sword);
        helper.assertTrue(ItemStack.isSameItemSameComponents(sword, new ItemStack(Items.IRON_SWORD)), "It is a plain sword again");

        helper.assertTrue(old(helper, "primordia:trophy_rack", 1, null, null).is(Items.STICK), "A rack item loads as a stick");
        CompoundTag rack = new CompoundTag(), facing = new CompoundTag();
        facing.putString("facing", "north");
        rack.putString("Name", "primordia:trophy_rack");
        rack.put("Properties", facing);
        var state = BlockState.CODEC.parse(NbtOps.INSTANCE, rack).result();
        helper.assertTrue(state.isPresent() && state.get().isAir(), "A placed rack loads as air: " + state);
        helper.succeed();
    }

    /** A stack as an old save wrote it. */
    private static ItemStack old(GameTestHelper helper, String id, int count, String component, CompoundTag value) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);
        tag.putInt("count", count);
        if (component != null) {
            CompoundTag components = new CompoundTag();
            components.put(component, value);
            tag.put("components", components);
        }
        return ItemStack.parseOptional(helper.getLevel().registryAccess(), tag);
    }
}
