package dev.primordia.neoforge.test;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.remains.RemainsEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Creature loot, step 1: a hunted wild creature lies as Remains and gives the part you look at. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class RemainsGameTests {
    private RemainsGameTests() {}

    @GameTest(template = "floor", batch = "remains", timeoutTicks = 100)
    public static void huntedCreatureLeavesRemainsToTakeFrom(GameTestHelper helper) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        CreatureEntity wild = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 1, 2));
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
                // Look at the nose end and take.
                double yaw = Math.toRadians(r.getYRot());
                Vec3 nose = new Vec3(-Math.sin(yaw), 0.2, Math.cos(yaw)).scale(r.getBbWidth() * 0.45);
                r.interactAt(p, nose, InteractionHand.MAIN_HAND);
                helper.assertTrue(r.takesLeft() == takes - 1, "A take uses one up");
            }
            var items = helper.getLevel().getEntitiesOfClass(ItemEntity.class, area);
            helper.assertTrue(items.stream().anyMatch(i -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i.getItem().getItem()).getNamespace().equals("minecraft")),
                    "The take gave vanilla items");
        });
    }

    /** Step 2: a Keepsake of every part of a species fills its body outline and pays "Know its body". */
    @GameTest(template = "floor", batch = "remains")
    public static void keepsakesFillTheBodyOutline(GameTestHelper helper) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        var body = Presets.ALL.get("starter").apply(java.util.UUID.randomUUID());
        String species = body.id().toString();
        var outline = dev.primordia.core.remains.Keepsakes.outline(body);
        helper.assertTrue(outline.size() >= 2, "The starter has a few parts");
        for (int i = 0; i < outline.size(); i++) {
            dev.primordia.neoforge.remains.KeepsakeGrants.give(p, body, outline.get(i), dev.primordia.core.remains.Keepsakes.Stamp.GIVEN);
            var rec = dev.primordia.neoforge.data.Journals.get(p).species().get(species);
            helper.assertTrue(rec != null && rec.pieces().size() == i + 1, "Each piece lights a part of the outline");
            boolean known = rec.studied(dev.primordia.core.progress.StudyLadder.Rung.KNOW_BODY);
            helper.assertTrue(known == (i == outline.size() - 1), "Know its body only once every part has a piece");
        }
        int keepsakes = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++)
            if (p.getInventory().getItem(i).getItem() instanceof dev.primordia.neoforge.remains.KeepsakeItem) keepsakes++;
        helper.assertTrue(keepsakes == outline.size(), "Each Keepsake went into the inventory: " + keepsakes);
        // Playtest: Keepsakes filled the inventory. An ordinary repeat is not given again; an alpha's spare is, and stacks.
        helper.assertTrue(dev.primordia.neoforge.remains.KeepsakeGrants.give(p, body, outline.get(0), dev.primordia.core.remains.Keepsakes.Stamp.GIVEN).isEmpty(),
                "An ordinary piece you already hold is not given again");
        var a = dev.primordia.neoforge.remains.KeepsakeGrants.give(p, body, outline.get(0), dev.primordia.core.remains.Keepsakes.Stamp.TAKEN, dev.primordia.core.remains.RemainsRules.Rank.ALPHA);
        var b = dev.primordia.neoforge.remains.KeepsakeGrants.give(p, body, outline.get(0), dev.primordia.core.remains.Keepsakes.Stamp.TAKEN, dev.primordia.core.remains.RemainsRules.Rank.ALPHA);
        helper.assertTrue(!a.isEmpty() && net.minecraft.world.item.ItemStack.isSameItemSameComponents(a, b), "An alpha's spares stack with each other");
        var stack = dev.primordia.neoforge.remains.KeepsakeItem.of(new dev.primordia.neoforge.remains.KeepsakeItem.Data(outline.get(0), species, body.name(), 3, "taken"));
        helper.assertTrue(stack.getHoverName().getString().contains(" of a "), "A Keepsake is named for its creature: " + stack.getHoverName().getString());
        helper.succeed();
    }

    /** Step 3: a Keepsake tips the gear its family fits at a smithing table, and a rack holds three. */
    @GameTest(template = "floor", batch = "remains")
    public static void keepsakesTipGearAndHangOnRacks(GameTestHelper helper) {
        var fang = dev.primordia.neoforge.remains.KeepsakeItem.of(new dev.primordia.neoforge.remains.KeepsakeItem.Data("primordia:mouth_fangs", "sp", "Thornback", 1, "taken"));
        var sword = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD);
        var input = new net.minecraft.world.item.crafting.SmithingRecipeInput(fang, sword, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STRING));
        var recipe = helper.getLevel().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.SMITHING, input, helper.getLevel());
        helper.assertTrue(recipe.isPresent(), "The smithing table takes a Keepsake, a sword and string");
        var out = recipe.get().value().assemble(input, helper.getLevel().registryAccess());
        var tip = dev.primordia.neoforge.remains.KeepsakeTips.tip(out);
        helper.assertTrue(tip != null && tip.is(dev.primordia.core.remains.RemainsRules.Family.FANG), "The sword is tipped with the fang");
        helper.assertTrue(dev.primordia.neoforge.remains.KeepsakeTips.tipped(fang, out).isEmpty(), "A tipped sword can't be tipped again");
        helper.assertTrue(dev.primordia.neoforge.remains.KeepsakeTips.tipped(fang, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE)).isEmpty(),
                "A fang doesn't fit a pickaxe");
        var noString = new net.minecraft.world.item.crafting.SmithingRecipeInput(fang, sword, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND));
        helper.assertTrue(helper.getLevel().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.SMITHING, noString, helper.getLevel())
                .filter(h -> h.value() instanceof dev.primordia.neoforge.remains.KeepsakeTips.Recipe).isEmpty(), "It needs string to tie it on");

        BlockPos at = new BlockPos(1, 1, 1);
        helper.setBlock(at, dev.primordia.neoforge.remains.Remains.TROPHY_RACK.get());
        var rack = (dev.primordia.neoforge.remains.TrophyRackBlockEntity) helper.getBlockEntity(at);
        for (int i = 0; i < 3; i++) helper.assertTrue(rack.hang(fang.copy()), "Room for three");
        helper.assertTrue(!rack.hang(fang.copy()), "No room for a fourth");
        helper.assertTrue(rack.families().size() == 1, "Three fangs are one bonus");
        helper.assertTrue(!rack.takeLast().isEmpty() && rack.hung().size() == 2, "Taking one back frees a hook");
        helper.succeed();
    }

    /** Step 4: a Keepsake is wealth in a Town Chest, more from rarer creatures. */
    @GameTest(template = "floor", batch = "remains")
    public static void keepsakesAreTownWealth(GameTestHelper helper) {
        var plain = dev.primordia.neoforge.remains.KeepsakeItem.of(new dev.primordia.neoforge.remains.KeepsakeItem.Data("primordia:mouth_fangs", "sp", "Thornback", 1, "taken"));
        var alpha = dev.primordia.neoforge.remains.KeepsakeItem.of(new dev.primordia.neoforge.remains.KeepsakeItem.Data("primordia:mouth_fangs", "sp", "Thornback", 1, "taken", "alpha"));
        var value = dev.primordia.neoforge.civ.TownGoodsMap.of(plain);
        helper.assertTrue(value.isPresent() && value.get().good() == dev.primordia.core.sim.Resource.WEALTH, "A Keepsake is a Town Chest good: wealth");
        helper.assertTrue(dev.primordia.neoforge.remains.KeepsakeItem.data(alpha).parsedRank() == dev.primordia.core.remains.RemainsRules.Rank.ALPHA,
                "An alpha's piece remembers its rank");
        helper.succeed();
    }
}
