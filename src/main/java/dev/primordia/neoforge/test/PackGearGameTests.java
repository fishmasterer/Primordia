package dev.primordia.neoforge.test;

import dev.primordia.core.breeding.BreedingRules;
import dev.primordia.core.companion.Saddlebags;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.remains.Moulting;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.nest.Fainting;
import dev.primordia.neoforge.nest.Moults;
import dev.primordia.neoforge.nest.NestYard;
import dev.primordia.neoforge.nest.PackSkills;
import dev.primordia.neoforge.nest.Resident;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Palworld audit, ideas 3 to 5: moulting with a brush, saddlebags on a strong Hauler, and courtship foods. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PackGearGameTests {
    private PackGearGameTests() {}

    private static ServerPlayer owner(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.moveTo(helper.absoluteVec(new Vec3(3, 1, 3)));
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL); // so chests, carrots and brush wear are spent
        return p;
    }

    private static CreatureEntity mine(GameTestHelper helper, ServerPlayer p) {
        for (var e : helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(16))) e.discard();
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 4));
        c.setGenome(NestWorkGameTests.worker(p.getUUID()));
        c.tame(p);
        c.setNoAi(true);
        return c;
    }

    /** Seasoned at Hauler, so the sample body has the pips for bags. */
    private static CreatureEntity strongHauler(GameTestHelper helper, ServerPlayer p) {
        CreatureEntity c = mine(helper, p);
        c.work.setDays(Map.of(JobCatalogue.HAULER, dev.primordia.core.nest.NestService.DAYS));
        helper.assertTrue(c.haulerPips() >= Saddlebags.PIPS, "The sample body can wear bags: " + c.haulerPips() + " Hauler pips");
        return c;
    }

    private static int lying(GameTestHelper helper, CreatureEntity c, Item item) {
        int n = 0;
        for (ItemEntity e : helper.getLevel().getEntitiesOfClass(ItemEntity.class, c.getBoundingBox().inflate(4), e -> e.getItem().is(item))) n += e.getItem().getCount();
        return n;
    }

    private static int lyingAll(GameTestHelper helper, CreatureEntity c) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, c.getBoundingBox().inflate(4)).stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    /** A brush gives one item a day at the armadillo's wear, and nothing more until the next day. */
    @GameTest(template = "floor", batch = "packgear_brush")
    public static void brushGivesOneItemADay(GameTestHelper helper) {
        ServerPlayer p = owner(helper);
        CreatureEntity c = mine(helper, p);
        int dna = dev.primordia.neoforge.data.Evolution.get(p).dna();
        ItemStack brush = new ItemStack(Items.BRUSH);
        p.setItemInHand(InteractionHand.MAIN_HAND, brush);
        c.mobInteract(p, InteractionHand.MAIN_HAND);
        helper.assertTrue(lyingAll(helper, c) == 1, "One item shed: " + lyingAll(helper, c));
        helper.assertTrue(p.getMainHandItem().getDamageValue() == Moulting.BRUSH_WEAR, "The brush wears as on an armadillo: " + p.getMainHandItem().getDamageValue());
        long today = Moults.today(helper.getLevel());
        helper.assertTrue(c.moultedOn() == today, "Remembers the day");
        c.mobInteract(p, InteractionHand.MAIN_HAND);
        helper.assertTrue(lyingAll(helper, c) == 1, "Nothing more today: " + lyingAll(helper, c));
        c.setMoultedOn(today - 1);
        c.mobInteract(p, InteractionHand.MAIN_HAND);
        helper.assertTrue(lyingAll(helper, c) == 2, "Again the next day: " + lyingAll(helper, c));
        helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(p).dna() == dna, "No DNA from moulting");

        // Somebody else's creature isn't theirs to brush.
        ServerPlayer other = owner(helper);
        c.setMoultedOn(today - 1);
        other.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BRUSH));
        c.mobInteract(other, InteractionHand.MAIN_HAND);
        helper.assertTrue(lyingAll(helper, c) == 2, "Not by another player");
        c.discard();
        helper.succeed();
    }

    /** A Thriving Nest's residents moult one item each into the store at dawn; one brushed today, or a Nest that isn't Thriving, gives none. */
    @GameTest(template = "floor", batch = "packgear_dawn")
    public static void thrivingResidentsMoultAtDawn(GameTestHelper helper) {
        ServerPlayer p = owner(helper);
        CreatureEntity brushed = mine(helper, p);
        long day = Moults.today(helper.getLevel());
        brushed.setMoultedOn(day);
        var body = Optional.of(NestWorkGameTests.worker(p.getUUID()));
        List<Resident> living = List.of(new Resident(java.util.UUID.randomUUID(), "A", body), new Resident(java.util.UUID.randomUUID(), "B", body),
                new Resident(brushed.getUUID(), "C", body), new Resident(java.util.UUID.randomUUID(), "D", Optional.empty()));
        NestYard yard = new NestYard();
        int[] got = {0};
        Moults.dawn(helper.getLevel(), yard, living, day, false, (id, n) -> got[0] += n);
        helper.assertTrue(got[0] == 0, "Not Thriving: nothing");
        Moults.dawn(helper.getLevel(), yard, living, day, true, (id, n) -> got[0] += n);
        helper.assertTrue(got[0] == 2, "One each from the two with a body not brushed today: " + got[0]);
        brushed.discard();
        helper.succeed();
    }

    /** A chest on a strong Hauler: its finds go in the bags, shears take them off, and only three of a pack wear them. */
    @GameTest(template = "floor", batch = "packgear_bags")
    public static void saddlebagsHoldHaulerFinds(GameTestHelper helper) {
        ServerPlayer p = owner(helper);
        CreatureEntity c = strongHauler(helper, p);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CHEST, 5));
        c.mobInteract(p, InteractionHand.MAIN_HAND);
        helper.assertTrue(c.wearsBags() && c.bagSlots() == Saddlebags.slots(c.haulerPips()), "Wears bags: " + c.bagSlots() + " slots");
        helper.assertTrue(p.getMainHandItem().getCount() == 4, "The chest is used up");
        helper.assertFalse(c.bags.canPlaceItem(c.bagSlots(), new ItemStack(Items.STICK)), "Slots past the bags are shut");

        PackSkills.giveForTest(c, JobCatalogue.HAULER, false);
        var level = helper.getLevel();
        ItemEntity drop = new ItemEntity(level, p.getX() + 2, p.getY(), p.getZ(), new ItemStack(Items.STICK, 5));
        drop.setNoPickUpDelay();
        level.addFreshEntity(drop);
        for (int i = 0; i < 40; i++) drop.tick();
        p.moveTo(p.getX() + 1, p.getY(), p.getZ()); // on the move
        PackSkills.tick(p);
        helper.assertTrue(c.bags.countItem(Items.STICK) == 5 && c.work.carriedCount() == 0 && !drop.isAlive(), "In the bags: " + c.bags.countItem(Items.STICK));
        for (int i = 0; i < 3; i++) PackSkills.tick(p);
        helper.assertTrue(c.bags.countItem(Items.STICK) == 5, "The bags keep it at a stop");

        // Saved and loaded, it keeps the bags, what is in them and its last moult.
        c.setMoultedOn(42);
        CompoundTag tag = new CompoundTag();
        c.saveWithoutId(tag);
        CreatureEntity copy = Primordia.CREATURE.get().create(level);
        copy.load(tag);
        helper.assertTrue(copy.wearsBags() && copy.bags.countItem(Items.STICK) == 5 && copy.moultedOn() == 42, "Saved with its bags");

        // Two more may wear them, a fourth may not.
        CreatureEntity b = strongHauler(helper, p), d = strongHauler(helper, p), e = strongHauler(helper, p);
        b.setWearsBags(true);
        d.setWearsBags(true);
        e.mobInteract(p, InteractionHand.MAIN_HAND);
        helper.assertFalse(e.wearsBags(), "Three at most");
        b.discard();
        d.discard();
        e.discard();

        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
        c.mobInteract(p, InteractionHand.MAIN_HAND);
        helper.assertTrue(!c.wearsBags() && lying(helper, c, Items.STICK) == 5 && lying(helper, c, Items.CHEST) == 1, "Shears take them off: the chest and what was in it drop");
        c.discard();
        helper.succeed();
    }

    /** The bags drop where it faints, and nothing in them goes into Storage. */
    @GameTest(template = "floor", batch = "packgear_faint")
    public static void bagsDropOnFaintingAndBeforeStorage(GameTestHelper helper) {
        ServerPlayer p = owner(helper);
        CreatureEntity c = strongHauler(helper, p);
        c.setWearsBags(true);
        c.putInBags(new ItemStack(Items.FLINT, 7));
        Vec3 at = c.position();
        Fainting.faint(c);
        int flint = 0, chests = 0;
        for (ItemEntity e : helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(at, at).inflate(4))) {
            if (e.getItem().is(Items.FLINT)) flint += e.getItem().getCount();
            if (e.getItem().is(Items.CHEST)) chests += e.getItem().getCount();
        }
        helper.assertTrue(flint == 7 && chests == 1, "Dropped where it fainted: " + flint + " flint, " + chests + " chest");

        CreatureEntity s = strongHauler(helper, p);
        s.setWearsBags(true);
        s.putInBags(new ItemStack(Items.BONE, 3));
        Vec3 sAt = s.position();
        CreatureStorage.store(p, s, true);
        int bones = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(sAt, sAt).inflate(4), e -> e.getItem().is(Items.BONE))
                .stream().mapToInt(e -> e.getItem().getCount()).sum();
        helper.assertTrue(bones == 3, "Left outside Storage, not lost: " + bones);
        helper.succeed();
    }

    /** A golden carrot courts any diet for a likelier mutation; the species' favourite for likelier twins. */
    @GameTest(template = "floor", batch = "packgear_court")
    public static void courtshipFoodsMark(GameTestHelper helper) {
        ServerPlayer p = owner(helper);
        CreatureEntity a = mine(helper, p), b = mine(helper, p);
        p.setShiftKeyDown(true);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLDEN_CARROT, 2));
        a.mobInteract(p, InteractionHand.MAIN_HAND);
        b.mobInteract(p, InteractionHand.MAIN_HAND);
        helper.assertTrue(a.isInLove() && a.courtedWith == BreedingRules.Courtship.GOLDEN && b.courtedWith == BreedingRules.Courtship.GOLDEN, "Courted with gold");
        helper.assertTrue(p.getMainHandItem().isEmpty(), "Both carrots eaten");
        var eggs = dev.primordia.neoforge.breeding.Breeding.layEggs(helper.getLevel(), a, b);
        helper.assertFalse(eggs.isEmpty(), "Eggs laid");
        helper.assertTrue(a.courtedWith == BreedingRules.Courtship.PLAIN && a.getAge() == BreedingRules.PARENT_COOLDOWN_TICKS, "The treat is spent, and the rest is the same");

        CreatureEntity c = mine(helper, p);
        String favourite = dev.primordia.neoforge.social.ImpressEncounter.taste(c).food();
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(favourite));
        helper.assertTrue(dev.primordia.neoforge.breeding.Breeding.court(c, p, new ItemStack(item)) && c.courtedWith == BreedingRules.Courtship.FAVOURITE, "Its favourite: " + favourite);
        CreatureEntity d = mine(helper, p);
        helper.assertTrue(dev.primordia.neoforge.breeding.Breeding.court(d, p, new ItemStack(Items.BREAD)) && d.courtedWith == (dev.primordia.neoforge.social.ImpressEncounter.taste(d).food().equals("minecraft:bread") // each has its own taste
                ? BreedingRules.Courtship.FAVOURITE : BreedingRules.Courtship.PLAIN), "Any other food works as before");
        p.setShiftKeyDown(false);
        for (CreatureEntity x : List.of(a, b, c, d)) x.discard();
        helper.succeed();
    }
}
