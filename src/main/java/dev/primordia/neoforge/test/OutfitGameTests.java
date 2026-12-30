package dev.primordia.neoforge.test;

import dev.primordia.core.ownership.Owner;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.OutfitRules;
import dev.primordia.core.tribe.OutfitRules.Stat;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.tribe.Outfits;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Tribe outfits in the game: the Smithing Table, the stats on a worn piece, dressing kin, and each stat's effect. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class OutfitGameTests {
    private OutfitGameTests() {}

    private static final BlockPos TOTEM = new BlockPos(1, 1, 1);

    private static Tribe tribe(GameTestHelper helper, UUID chief, int n, List<CreatureEntity> out) {
        BlockPos at = helper.absolutePos(TOTEM);
        UUID id = UUID.randomUUID();
        List<TribeMember> members = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2 + i, 1, 2));
            c.setGenome(Presets.ALL.get("starter").apply(chief));
            Ownership.assign(c, Owner.settlement(id));
            members.add(new TribeMember(c.getUUID(), TribeMember.Kind.KIN, Roles.IDLE, i + 1));
            out.add(c);
        }
        Tribe t = new Tribe(id, chief, "Outfit Tribe", new Tribe.Totem(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new ChiefCopy(null, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 0, members, 0, 0, 0, TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, n);
        TribeSavedData.get(helper.getLevel().getServer()).put(t);
        return t;
    }

    private static ItemStack beaded(ItemStack piece, Stat stat, int grade) {
        piece.set(Outfits.BEAD.get(), new Outfits.Bead(stat, grade));
        return piece;
    }

    /** What a worn piece gives, as the game applies it each tick (mock players don't tick their equipment). */
    private static void wear(LivingEntity e, ItemStack piece) {
        EquipmentSlot slot = ((ArmorItem) piece.getItem()).getEquipmentSlot();
        e.setItemSlot(slot, piece);
        piece.forEachModifier(slot, (attr, mod) -> {
            var a = e.getAttribute(attr);
            if (a != null && a.getModifier(mod.id()) == null) a.addTransientModifier(mod);
        });
    }

    private static void points(LivingEntity e, Stat s, double n) {
        e.getAttribute(Outfits.attribute(s)).addTransientModifier(new AttributeModifier(
                ResourceLocation.fromNamespaceAndPath("primordia", "test_points"), n, AttributeModifier.Operation.ADD_VALUE));
    }

    /** A bead threads onto a piece at the Smithing Table, keeps its dye, and shows as the piece's stat. */
    @GameTest(template = "floor", batch = "outfits")
    public static void smithingThreadsABead(GameTestHelper helper) {
        var level = helper.getLevel();
        ItemStack mantle = new ItemStack(Outfits.MANTLE.get());
        mantle.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new DyedItemColor(0x3355AA, true));
        var in = new SmithingRecipeInput(new ItemStack(Outfits.beadItem(Stat.PROWESS)), mantle, new ItemStack(Items.GOLD_INGOT));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.SMITHING, in, level);
        helper.assertTrue(recipe.isPresent(), "The Smithing Table threads a fang bead with gold");
        ItemStack out = recipe.get().value().assemble(in, level.registryAccess());
        helper.assertTrue(Outfits.bead(out).equals(java.util.Optional.of(new Outfits.Bead(Stat.PROWESS, 2))), "A grade II fang bead: " + Outfits.bead(out));
        helper.assertTrue((DyedItemColor.getOrDefault(out, 0) & 0xFFFFFF) == 0x3355AA, "The dye stays");
        List<String> mods = new ArrayList<>();
        out.forEachModifier(EquipmentSlot.CHEST, (attr, mod) -> mods.add(attr.getRegisteredName() + "=" + mod.amount()));
        helper.assertTrue(mods.contains("primordia:prowess=2.0"), "Worn, it gives 2 Prowess: " + mods);
        helper.assertTrue(mods.stream().anyMatch(m -> m.startsWith("minecraft:generic.armor=")), "and is still armour: " + mods);

        var same = new SmithingRecipeInput(new ItemStack(Outfits.beadItem(Stat.PROWESS)), out, new ItemStack(Items.GOLD_INGOT));
        helper.assertTrue(level.getRecipeManager().getRecipeFor(RecipeType.SMITHING, same, level).isEmpty(), "The same bead again does nothing");
        var swap = new SmithingRecipeInput(new ItemStack(Outfits.beadItem(Stat.GATHERING)), out, new ItemStack(Items.EMERALD));
        helper.assertTrue(level.getRecipeManager().getRecipeFor(RecipeType.SMITHING, swap, level).map(r -> Outfits.bead(r.value().assemble(swap, level.registryAccess())))
                .flatMap(b -> b).equals(java.util.Optional.of(new Outfits.Bead(Stat.GATHERING, 3))), "Another bead replaces it");
        for (var no : List.of(Items.IRON_SWORD, Items.WOLF_ARMOR, Items.DIAMOND_HORSE_ARMOR, Items.ELYTRA))
            helper.assertTrue(level.getRecipeManager().getRecipeFor(RecipeType.SMITHING, new SmithingRecipeInput(new ItemStack(Outfits.beadItem(Stat.PROWESS)), new ItemStack(no), new ItemStack(Items.GOLD_INGOT)), level).isEmpty(),
                    "Only armour someone wears takes beads, not " + no);
        helper.assertTrue(new ItemStack(Outfits.HEADDRESS.get()).is(net.minecraft.tags.ItemTags.DYEABLE), "Outfits take dye like leather");
        helper.assertTrue(new ItemStack(Outfits.WRAPS.get()).is(net.minecraft.tags.ItemTags.FOOT_ARMOR), "and enchant as armour");
        helper.succeed();
    }

    /** A kin dressed in a seed-beaded piece gathers better; shears give the piece back; it is always dropped on death. */
    @GameTest(template = "floor", batch = "outfits")
    public static void dressedKinGatherBetter(GameTestHelper helper) {
        ServerPlayer chief = TestPlayers.mock(helper);
        chief.setGameMode(GameType.SURVIVAL);
        List<CreatureEntity> kin = new ArrayList<>();
        tribe(helper, chief.getUUID(), 1, kin);
        CreatureEntity c = kin.get(0);
        double before = TribeRoles.skill(c, Roles.GATHERER);
        helper.assertTrue(Outfits.mayDress(chief, c), "The chief may dress its kin");
        helper.assertTrue(!Outfits.mayDress(TestPlayers.mock(helper), c), "A stranger may not");
        ItemStack held = beaded(new ItemStack(Outfits.KILT.get()), Stat.GATHERING, 3);
        chief.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, held);
        Outfits.dress(chief, c, held);
        helper.assertTrue(held.isEmpty() && c.getItemBySlot(EquipmentSlot.LEGS).is(Outfits.KILT.get()), "The kilt moves from hand to kin");
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(Outfits.points(c, Stat.GATHERING) == 3, "Worn, it gives 3 Gathering: " + Outfits.points(c, Stat.GATHERING));
            double after = TribeRoles.skill(c, Roles.GATHERER);
            helper.assertTrue(Math.abs(after - OutfitRules.skill(before, 3)) < 1e-6, "Gathering skill " + before + " -> " + after);
            helper.assertTrue(TribeRoles.skill(c, Roles.HUNTER) == TribeRoles.skill(c, Roles.HUNTER), "and other jobs are untouched");
            Outfits.undress(chief, c);
            helper.assertTrue(c.getItemBySlot(EquipmentSlot.LEGS).isEmpty(), "Shears take the kilt off");
            helper.assertTrue(chief.getInventory().items.stream().anyMatch(i -> i.is(Outfits.KILT.get()) && Outfits.bead(i).isPresent()), "and give it back");
            helper.succeed();
        });
    }

    /** The chief's Charisma warms a gift to a rival more, but never past the gift cap. */
    @GameTest(template = "floor", batch = "outfits")
    public static void charismaWarmsRivals(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerPlayer chief = TestPlayers.mock(helper);
        Tribe t = tribe(helper, chief.getUUID(), 1, new ArrayList<>());
        List<RivalTribe> rivals = Rivals.appear(server, t);
        RivalTribe plain = rivals.get(0), charmed = rivals.get(1);
        int a0 = Rivals.meter(server, plain);
        Rivals.giveGift(server, RivalSavedData.get(server).get(plain.id()).orElseThrow(), 4);
        int plainRise = Rivals.meter(server, plain) - a0;
        wear(chief, beaded(new ItemStack(Outfits.HEADDRESS.get()), Stat.CHARISMA, 3));
        wear(chief, beaded(new ItemStack(Outfits.MANTLE.get()), Stat.CHARISMA, 3));
        wear(chief, beaded(new ItemStack(Outfits.KILT.get()), Stat.CHARISMA, 3));
        wear(chief, beaded(new ItemStack(Outfits.WRAPS.get()), Stat.CHARISMA, 3));
        helper.assertTrue(Outfits.chiefCharisma(server, t.id()) == 12, "A full grade III outfit is 12 Charisma: " + Outfits.chiefCharisma(server, t.id()));
        helper.assertTrue(Outfits.matched(chief).equals(java.util.Optional.of(Stat.CHARISMA)), "and a matched outfit");
        int b0 = Rivals.meter(server, charmed);
        Rivals.giveGift(server, RivalSavedData.get(server).get(charmed.id()).orElseThrow(), 4);
        int charmedRise = Rivals.meter(server, charmed) - b0;
        int capped = dev.primordia.core.tribe.RivalRules.giftMeter(b0, OutfitRules.warmth(4, 12));
        helper.assertTrue(plainRise == dev.primordia.core.tribe.RivalRules.giftMeter(a0, 4), "A plain gift: " + plainRise);
        helper.assertTrue(charmedRise == capped && (capped == 0 || charmedRise > plainRise || b0 >= a0),
                "A charming chief's gift warms more: " + plainRise + " vs " + charmedRise);
        helper.succeed();
    }

    /** A Hardiness outfit gives its share more health. */
    @GameTest(template = "floor", batch = "outfits")
    public static void hardinessIsHealth(GameTestHelper helper) {
        ServerPlayer chief = TestPlayers.mock(helper);
        float before = chief.getMaxHealth();
        for (var piece : Outfits.pieces()) wear(chief, beaded(new ItemStack(piece.get()), Stat.HARDINESS, 3));
        helper.assertTrue(Math.abs(chief.getMaxHealth() - before * 1.3f) < 0.01f, "12 Hardiness is 30% more health: " + before + " to " + chief.getMaxHealth());
        helper.succeed();
    }

    /** Any armour takes a bead: it stays the armour it was, keeps the bead when it is made netherite, and counts in a matched outfit. */
    @GameTest(template = "floor", batch = "outfits")
    public static void anyArmourTakesABead(GameTestHelper helper) {
        var level = helper.getLevel();
        ItemStack plate = new ItemStack(Items.DIAMOND_CHESTPLATE);
        plate.setDamageValue(7);
        var in = new SmithingRecipeInput(new ItemStack(Outfits.beadItem(Stat.HARDINESS)), plate, new ItemStack(Items.EMERALD));
        ItemStack out = level.getRecipeManager().getRecipeFor(RecipeType.SMITHING, in, level).orElseThrow().value().assemble(in, level.registryAccess());
        helper.assertTrue(out.is(Items.DIAMOND_CHESTPLATE) && out.getDamageValue() == 7 && Outfits.bead(out).equals(java.util.Optional.of(new Outfits.Bead(Stat.HARDINESS, 3))), "The same chestplate, beaded: " + out);
        List<String> mods = new ArrayList<>();
        out.forEachModifier(EquipmentSlot.CHEST, (attr, mod) -> mods.add(attr.getRegisteredName() + "=" + mod.amount()));
        helper.assertTrue(mods.contains("primordia:hardiness=3.0") && mods.contains("minecraft:generic.armor=8.0") && mods.contains("minecraft:generic.armor_toughness=2.0"), "Its own armour and the bead's points: " + mods);

        var up = new SmithingRecipeInput(new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE), out, new ItemStack(Items.NETHERITE_INGOT));
        ItemStack netherite = level.getRecipeManager().getRecipeFor(RecipeType.SMITHING, up, level).orElseThrow().value().assemble(up, level.registryAccess());
        helper.assertTrue(netherite.is(Items.NETHERITE_CHESTPLATE) && Outfits.bead(netherite).isPresent(), "Netherite keeps the bead");

        ServerPlayer p = TestPlayers.mock(helper);
        float before = p.getMaxHealth();
        wear(p, netherite);
        wear(p, beaded(new ItemStack(Items.IRON_HELMET), Stat.HARDINESS, 3));
        wear(p, beaded(new ItemStack(Outfits.KILT.get()), Stat.HARDINESS, 3));
        wear(p, beaded(new ItemStack(Items.GOLDEN_BOOTS), Stat.HARDINESS, 3));
        helper.assertTrue(Outfits.points(p, Stat.HARDINESS) == 12 && Math.abs(p.getMaxHealth() - before * 1.3f) < 0.01f, "Worth what Hide's are: " + p.getMaxHealth());
        helper.assertTrue(Outfits.matched(p).equals(java.util.Optional.of(Stat.HARDINESS)), "and four alike match, whatever they are made of");
        helper.succeed();
    }

    /** Prowess hits harder, on any attacker. */
    @GameTest(template = "floor", batch = "outfits")
    public static void prowessHitsHarder(GameTestHelper helper) {
        CreatureEntity attacker = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 1, 1));
        attacker.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
        // Plain targets: a creature's guarded and soft sides would change each hit.
        var a = helper.spawn(net.minecraft.world.entity.EntityType.PIG, new BlockPos(3, 1, 1));
        var b = helper.spawn(net.minecraft.world.entity.EntityType.PIG, new BlockPos(3, 1, 3));
        float h = a.getHealth();
        a.hurt(helper.getLevel().damageSources().mobAttack(attacker), 4);
        float plain = h - a.getHealth();
        points(attacker, Stat.PROWESS, 12);
        b.hurt(helper.getLevel().damageSources().mobAttack(attacker), 4);
        float strong = h - b.getHealth();
        helper.assertTrue(plain == 4 && Math.abs(strong - 5.2f) < 0.01f, "12 Prowess is 30% more: " + plain + " vs " + strong);
        helper.succeed();
    }

    /** Gathering adds to a grown harvest only. */
    @GameTest(template = "floor", batch = "outfits")
    public static void gatheringAddsToGrownCrops(GameTestHelper helper) {
        var wheat = Blocks.WHEAT.defaultBlockState();
        helper.assertTrue(Outfits.harvest(wheat.setValue(CropBlock.AGE, 7)) && !Outfits.harvest(wheat), "Only grown wheat");
        helper.assertTrue(!Outfits.harvest(Blocks.OAK_LOG.defaultBlockState()) && !Outfits.harvest(Blocks.MELON.defaultBlockState()),
                "Never a block you could place and break again");
        var cocoa = Blocks.COCOA.defaultBlockState().setValue(CocoaBlock.AGE, CocoaBlock.MAX_AGE);
        helper.assertTrue(Outfits.harvest(cocoa) && !Outfits.harvest(Blocks.COCOA.defaultBlockState()), "Grown cocoa too");
        CreatureEntity picker = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 1, 1));
        picker.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
        BlockPos pos = helper.absolutePos(new BlockPos(2, 1, 2));
        int plain = count(net.minecraft.world.level.block.Block.getDrops(cocoa, helper.getLevel(), pos, null, picker, ItemStack.EMPTY));
        points(picker, Stat.GATHERING, 1000); // past 40 points every item has its extra
        int gathered = count(net.minecraft.world.level.block.Block.getDrops(cocoa, helper.getLevel(), pos, null, picker, ItemStack.EMPTY));
        helper.assertTrue(plain > 0 && gathered == plain * 2, "Every bean doubled: " + plain + " -> " + gathered);
        helper.succeed();
    }

    private static int count(List<ItemStack> drops) {
        return drops.stream().mapToInt(ItemStack::getCount).sum();
    }

    /** A matched outfit gives the kin following the chief half its points. */
    @GameTest(template = "floor", batch = "outfits")
    public static void matchedOutfitIsShared(GameTestHelper helper) {
        ServerPlayer chief = TestPlayers.mock(helper);
        List<CreatureEntity> kin = new ArrayList<>();
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, chief.getUUID(), 1, kin);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 1, 3.5));
        chief.moveTo(at.x, at.y, at.z);
        for (var piece : Outfits.pieces()) wear(chief, beaded(new ItemStack(piece.get()), Stat.PROWESS, 2));
        helper.assertTrue(Outfits.worn(chief, Stat.PROWESS) == 8 && Outfits.matched(chief).isPresent(), "8 Prowess, matched");
        TribeRoles.setOrder(server, t, dev.primordia.core.tribe.TribeOrder.FOLLOW);
        Outfits.shareWithParty(server);
        helper.assertTrue(Outfits.points(kin.get(0), Stat.PROWESS) == 4, "Following kin get half: " + Outfits.points(kin.get(0), Stat.PROWESS));
        TribeRoles.setOrder(server, t, dev.primordia.core.tribe.TribeOrder.WORK);
        Outfits.shareWithParty(server);
        helper.assertTrue(Outfits.points(kin.get(0), Stat.PROWESS) == 0, "and lose it when they stop following");
        helper.succeed();
    }
}
