package dev.primordia.neoforge.test;

import com.mojang.serialization.JsonOps;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.dwell.Elements;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.dwell.ElementsData;
import dev.primordia.neoforge.dwell.PlayerElements;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.PlayerForm;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;

/** What water, dry land, the dark and the sun do to a player's body (docs/elements.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ElementsGameTests {
    private ElementsGameTests() {}

    static ServerPlayer wearing(GameTestHelper helper, String... parts) {
        ServerPlayer p = TestPlayers.survival(helper);
        TestPlayers.ready(p);
        Genome g = Presets.ALL.get("starter").apply(p.getUUID());
        for (String part : parts) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:" + part).orElseThrow());
        Forms.set(p, Optional.of(g));
        return p;
    }

    private static void deepPool(GameTestHelper helper) {
        for (int y = 2; y <= 6; y++) for (int x = 0; x <= 3; x++) for (int z = 0; z <= 3; z++)
            helper.setBlock(new BlockPos(x, y, z), x == 0 || x == 3 || z == 0 || z == 3 ? Blocks.GLASS : Blocks.WATER);
    }

    /** Holds a player under water for so many ticks, one after the other, and says on which it was first hurt, or -1. */
    private static int hurtAfter(GameTestHelper helper, ServerPlayer p, int ticks) {
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 1.5)));
        p.setAirSupply(p.getMaxAirSupply());
        p.setHealth(p.getMaxHealth());
        p.baseTick();
        p.baseTick();
        helper.assertTrue(p.isEyeInFluid(FluidTags.WATER), "Its head is under water");
        p.setAirSupply(p.getMaxAirSupply());
        for (int t = 1; t <= ticks; t++) {
            p.tickCount++;
            p.invulnerableTime = 0;
            p.baseTick();
            if (p.getHealth() < p.getMaxHealth()) return t;
        }
        return -1;
    }

    /** A land body holds its breath for half a minute, one with a fin for two, and one with gills stays for good, and still lives on land. */
    @GameTest(template = "floor")
    public static void onlyGillsStayUnder(GameTestHelper helper) {
        deepPool(helper);
        int plain = hurtAfter(helper, wearing(helper), 700);
        helper.assertTrue(plain >= 600 && plain <= 630, "A land body drowns after 30 seconds, not " + plain + " ticks");
        int finned = hurtAfter(helper, wearing(helper, "fin_side"), 2600);
        helper.assertTrue(finned >= 2390 && finned <= 2430, "One with fins after two minutes, not " + finned + " ticks");
        ServerPlayer gilled = wearing(helper, "gill_slits");
        helper.assertTrue(hurtAfter(helper, gilled, 3000) == -1 && gilled.getAirSupply() == gilled.getMaxAirSupply(), "One with gills never, with all its breath");
        helper.assertTrue(PlayerElements.body(gilled).reach().equals(java.util.List.of(Dwelling.LAND, Dwelling.WATER)), "And it is at home on land too");
        PlayerElements.secondForTest(gilled);
        helper.assertTrue(PlayerElements.dry(gilled) == 0, "It doesn't dry out");
        helper.succeed();
    }

    /** With the elements off, a fin is what it was: whoever has one never drowns. */
    @GameTest(template = "floor", batch = "elementsOff", timeoutTicks = 100)
    public static void offAFinNeverDrowns(GameTestHelper helper) {
        deepPool(helper);
        PrimordiaConfig.ELEMENTS.set(false);
        ServerPlayer p = wearing(helper, "fin_side");
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 1.5)));
        helper.onEachTick(p::doTick); // nothing else ticks a mock player
        helper.runAfterDelay(20, () -> {
            boolean breathes = p.hasEffect(net.minecraft.world.effect.MobEffects.WATER_BREATHING);
            boolean sees = PlayerElements.sense(p) == Elements.Sense.CLEAR;
            PrimordiaConfig.ELEMENTS.set(true);
            helper.assertTrue(breathes && sees, "It breathes under water, and the light does nothing");
            helper.succeed();
        });
    }

    /** A Kelp Wrap keeps a body with only gills as wet as it was, for as long as it is worn. */
    @GameTest(template = "floor")
    public static void aKelpWrapKeepsOneWet(GameTestHelper helper) {
        ServerPlayer p = wearing(helper, "gill_slits");
        PlayerElements.bear(p, Dwelling.WATER);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 1.5)));
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.dwell.LowGear.KELP_WRAP.get()));
        for (int s = 0; s < 10; s++) PlayerElements.secondForTest(p);
        double before = PlayerElements.dry(p);
        helper.assertTrue(before > 0.2, "It dries out without one: " + before);
        dev.primordia.neoforge.dwell.LowGear.KELP_WRAP.get().use(helper.getLevel(), p, net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.assertTrue(p.hasEffect(dev.primordia.neoforge.dwell.LowGear.WRAPPED) && p.getMainHandItem().isEmpty(), "It is put on");
        for (int s = 0; s < 60; s++) PlayerElements.secondForTest(p);
        helper.assertTrue(PlayerElements.dry(p) == before, "And it dries no further: " + PlayerElements.dry(p));
        p.removeEffect(dev.primordia.neoforge.dwell.LowGear.WRAPPED);
        PlayerElements.secondForTest(p);
        helper.assertTrue(PlayerElements.dry(p) > before, "Until it has worn off");
        helper.succeed();
    }

    /** Born to the water with no lungs, it dries out ashore in 30 seconds and is hurt; its feet in water put it right, and a lung sac ends it. */
    @GameTest(template = "floor")
    public static void aWaterBodyDriesOutAshore(GameTestHelper helper) {
        ServerPlayer p = wearing(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(5.5, 2, 5.5)));
        PlayerElements.bear(p, Dwelling.WATER);
        p.setHealth(p.getMaxHealth());
        for (int s = 0; s < 29; s++) PlayerElements.secondForTest(p);
        helper.assertTrue(PlayerElements.dry(p) > 0.9 && p.getHealth() == p.getMaxHealth(), "Nearly dry, and not hurt yet: " + PlayerElements.dry(p));
        PlayerElements.secondForTest(p);
        helper.assertTrue(PlayerElements.dry(p) == 1 && p.getHealth() < p.getMaxHealth(), "Dry, and it hurts");
        var saved = ElementsData.CODEC.encodeStart(JsonOps.INSTANCE, p.getData(Primordia.ELEMENTS)).getOrThrow();
        helper.assertTrue(ElementsData.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow().dry() == 1, "How dry it is is saved");
        Forms.set(p, Optional.of(GenomeEdits.addPart(Forms.genome(p).orElseThrow(), PartDataLoader.INSTANCE.get("primordia:lung_sac").orElseThrow())));
        helper.assertTrue(Forms.get(p).born() == Dwelling.WATER, "A new body is born where the old one was");
        PlayerElements.secondForTest(p);
        helper.assertTrue(PlayerElements.dry(p) == 0, "With lungs it is well");
        helper.succeed();
    }

    /** A player from before gills whose body swims has Gill slits for nothing, once; one who can't swim gets none. */
    @GameTest(template = "floor")
    public static void oldFinsGetFreeGills(GameTestHelper helper) {
        ServerPlayer p = wearing(helper, "fin_side"), walker = wearing(helper);
        for (ServerPlayer who : java.util.List.of(p, walker)) {
            who.setData(Primordia.ELEMENTS, ElementsData.FRESH); // as if saved by an older version
            PlayerElements.greetForTest(who);
        }
        helper.assertTrue(Evolution.get(p).unlockedParts().contains(PlayerElements.GILL_SLITS), "The swimmer has them");
        helper.assertFalse(Evolution.get(walker).unlockedParts().contains(PlayerElements.GILL_SLITS), "The walker doesn't");
        // Fins added since are no reason to be given any.
        Forms.set(walker, Forms.genome(p));
        PlayerElements.greetForTest(walker);
        helper.assertFalse(Evolution.get(walker).unlockedParts().contains(PlayerElements.GILL_SLITS), "Nor for fins it grew later");
        helper.succeed();
    }

    /** A body saved before there was a choice is born to land, and one born to the water stays so. */
    @GameTest(template = "floor", batch = "save")
    public static void whereABodyWasBornIsSaved(GameTestHelper helper) {
        PlayerForm form = new PlayerForm(Optional.of(Presets.ALL.get("starter").apply(java.util.UUID.randomUUID())));
        var old = PlayerForm.CODEC.encodeStart(JsonOps.INSTANCE, form).getOrThrow().getAsJsonObject();
        helper.assertTrue(!old.has("born") && old.get(dev.primordia.neoforge.save.Versioned.FIELD).getAsInt() == 2, "Land isn't written: " + old.keySet());
        old.addProperty(dev.primordia.neoforge.save.Versioned.FIELD, 1);
        helper.assertTrue(PlayerForm.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow().equals(form), "An older save loads as it was, born to land");
        var fish = form.bornTo(Dwelling.WATER);
        var back = PlayerForm.CODEC.parse(JsonOps.INSTANCE, PlayerForm.CODEC.encodeStart(JsonOps.INSTANCE, fish).getOrThrow()).getOrThrow();
        helper.assertTrue(back.equals(fish) && back.withStage("tribe").withBody(form.genome()).born() == Dwelling.WATER, "Born to the water, it stays so");
        helper.succeed();
    }

    /** In a shut room a land body is in the dark, and a night hunter's first bite from it is an ambush; a glowing friend lifts it. */
    @GameTest(template = "floor", timeoutTicks = 200)
    public static void theDarkHidesAHunter(GameTestHelper helper) {
        for (int x = 0; x <= 6; x++) for (int z = 0; z <= 6; z++) for (int y = 2; y <= 6; y++)
            if (x == 0 || x == 6 || z == 0 || z == 6 || y == 6) helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        ServerPlayer p = wearing(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 2, 2.5)));
        Genome plain = Presets.ALL.get("starter").apply(java.util.UUID.randomUUID());
        CreatureEntity hunter = creature(helper, GenomeEdits.addPart(plain, PartDataLoader.INSTANCE.get("primordia:eyes_slit").orElseThrow()));
        CreatureEntity blind = creature(helper, plain);
        helper.onEachTick(p::doTick); // nothing else ticks a mock player
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(PlayerElements.sense(p) == Elements.Sense.DARK, "It is dark in there: " + PlayerElements.sense(p)))
                .thenExecute(() -> {
                    helper.assertFalse(PlayerElements.surprises(blind, p), "One as blind as they are is no surprise");
                    helper.assertTrue(PlayerElements.surprises(hunter, p), "One that sees in the dark is");
                    helper.assertFalse(PlayerElements.surprises(hunter, p), "But only once");
                    blind.setGenome(GenomeEdits.addPart(plain, PartDataLoader.INSTANCE.get("primordia:lure_light").orElseThrow()));
                })
                .thenWaitUntil(() -> helper.assertTrue(PlayerElements.sense(p) == Elements.Sense.CLEAR, "A lure light beside them lifts it"))
                .thenSucceed();
    }

    /** In water as dark as a cave, one with a fin sees and one without doesn't; out of the water the dark is the same to both. */
    @GameTest(template = "floor", timeoutTicks = 200)
    public static void whatSwimsSeesInDarkWater(GameTestHelper helper) {
        for (int x = 0; x <= 6; x++) for (int z = 0; z <= 6; z++) for (int y = 2; y <= 6; y++)
            helper.setBlock(new BlockPos(x, y, z), x == 0 || x == 6 || z == 0 || z == 6 || y == 6 ? Blocks.STONE : x == 3 ? Blocks.STONE : x < 3 ? Blocks.WATER : Blocks.AIR);
        ServerPlayer plain = wearing(helper), finned = wearing(helper, "fin_side"), ashore = wearing(helper, "fin_side");
        plain.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 1.5)));
        finned.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 4.5)));
        ashore.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(4.5, 2, 2.5)));
        helper.onEachTick(() -> { // nothing else ticks a mock player
            plain.doTick();
            finned.doTick();
            ashore.doTick();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(finned.isEyeInFluid(FluidTags.WATER) && plain.isEyeInFluid(FluidTags.WATER), "Both have their heads under");
            helper.assertTrue(PlayerElements.sense(plain) == Elements.Sense.DARK, "It is dark to a body that doesn't swim: " + PlayerElements.sense(plain));
            helper.assertTrue(PlayerElements.sense(ashore) == Elements.Sense.DARK, "And to a swimmer on dry ground: " + PlayerElements.sense(ashore));
            helper.assertTrue(PlayerElements.sense(finned) == Elements.Sense.CLEAR, "But not to a swimmer in the water: " + PlayerElements.sense(finned));
        });
    }

    /** Two deep, with a stone shore along one side: water at x 1 to 3, land from x 4 on, whose top is at y 4. */
    private static void shore(GameTestHelper helper) {
        for (int x = 0; x <= 7; x++) for (int z = 0; z <= 5; z++) for (int y = 2; y <= 6; y++) { // the test's roof is too low to climb out under
            boolean wall = x == 0 || z == 0 || z == 5;
            helper.setBlock(new BlockPos(x, y, z), y > 4 ? Blocks.AIR : y == 4 ? (wall && x < 4 ? Blocks.GLASS : Blocks.AIR) : x >= 4 ? Blocks.STONE : wall ? Blocks.GLASS : Blocks.WATER);
        }
    }

    private static CreatureEntity at(GameTestHelper helper, double x, double y, double z) {
        CreatureEntity c = Primordia.CREATURE.get().create(helper.getLevel());
        c.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(x, y, z)));
        c.setGenome(Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()));
        helper.getLevel().addFreshEntity(c);
        return c;
    }

    /** Puts a creature in the water of {@link #shore}, and lets it notice. */
    private static void dunk(GameTestHelper helper, CreatureEntity c) {
        c.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 2, 3.5)));
        c.setOnGround(false);
        c.baseTick();
    }

    /** A land companion follows its owner into the water until its clock runs out, then waits ashore; told to follow, it comes regardless. */
    @GameTest(template = "floor", timeoutTicks = 500)
    public static void aLandCompanionWaitsAshore(GameTestHelper helper) {
        shore(helper);
        ServerPlayer owner = wearing(helper, "gill_slits");
        owner.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 2.5)));
        CreatureEntity pet = at(helper, 5.5, 4, 2.5);
        pet.tame(owner);
        pet.setOrder(dev.primordia.core.companion.Order.FOLLOW);
        helper.onEachTick(owner::doTick);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(pet.onGround() && !pet.isInWater(), "It stands ashore"))
                .thenExecuteAfter(25, () -> { // once it has marked the spot
                    dunk(helper, pet);
                    pet.elements().secondForTest();
                    helper.assertTrue(!pet.elements().waits() && pet.elements().clock() > 0, "It goes in after them, and its clock runs");
                    pet.elements().clock(0.99);
                    pet.elements().secondForTest();
                })
                .thenWaitUntil(() -> helper.assertTrue(pet.elements().waits(), "Its time is up, so it waits: " + pet.elements().clock()))
                .thenWaitUntil(() -> helper.assertTrue(pet.onGround() && !pet.isInWater() && pet.elements().clock() == 0, "Ashore, and rested")) // standing: in the middle of its hop out it may yet fall back
                .thenExecuteFor(60, () -> helper.assertTrue(pet.elements().waits() && !pet.isInWater(), "It stays there"))
                .thenExecute(() -> {
                    pet.setOrder(dev.primordia.core.companion.Order.FOLLOW);
                    dunk(helper, pet);
                    pet.elements().clock(0.99);
                    for (int i = 0; i < 5; i++) pet.elements().secondForTest();
                    helper.assertTrue(pet.elements().clock() == 1 && !pet.elements().waits(), "Told to follow, it comes regardless");
                })
                .thenSucceed();
    }

    /** With its owner off across the sea a land companion doesn't turn back, and one that waited ashore comes after them. */
    @GameTest(template = "floor", timeoutTicks = 300, batch = "sea_crossing")
    public static void aLandCompanionCrossesTheSea(GameTestHelper helper) {
        shore(helper);
        ServerPlayer owner = wearing(helper, "gill_slits");
        owner.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 2.5)));
        CreatureEntity pet = at(helper, 5.5, 4, 2.5);
        pet.tame(owner);
        pet.setOrder(dev.primordia.core.companion.Order.FOLLOW);
        BlockPos sea = new BlockPos(-32, 3, 2);
        for (int y = 0; y < 5; y++) helper.setBlock(sea.above(y), y == 0 ? Blocks.WATER : Blocks.AIR);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(pet.onGround() && !pet.isInWater(), "It stands ashore"))
                .thenExecuteAfter(25, () -> {
                    owner.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(sea.getX() + 0.5, 3, 2.5)));
                    owner.baseTick();
                    helper.assertTrue(owner.isInWater(), "Setup: the owner swims");
                    dunk(helper, pet);
                    pet.elements().clock(1);
                    pet.elements().secondForTest();
                    helper.assertFalse(pet.elements().waits(), "It turned back on a crossing");
                    owner.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 2.5)));
                    owner.setOnGround(false);
                    for (int i = 0; i < 3; i++) owner.baseTick(); // it sees that its eyes are under a tick late
                    dunk(helper, pet);
                    pet.elements().clock(1);
                    pet.elements().secondForTest();
                    helper.assertTrue(pet.elements().waits(), "By the shore it waits, as before");
                    owner.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(sea.getX() + 0.5, 3, 2.5)));
                    owner.baseTick();
                    pet.elements().secondForTest();
                    helper.assertFalse(pet.elements().waits(), "It should come after them");
                    helper.setBlock(sea, Blocks.STONE);
                })
                .thenSucceed();
    }

    /** Left to float at the top of deep water by itself, a land companion's time runs without a break, and then it goes ashore and waits. */
    @GameTest(template = "floor", timeoutTicks = 600)
    public static void aFloatingCompanionTiresToo(GameTestHelper helper) {
        shore(helper);
        ServerPlayer owner = wearing(helper, "gill_slits");
        owner.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 2.5)));
        CreatureEntity pet = at(helper, 5.5, 4, 2.5);
        pet.tame(owner);
        pet.setOrder(dev.primordia.core.companion.Order.FOLLOW);
        helper.onEachTick(owner::doTick);
        double[] last = {0};
        boolean[] up = {false}; // its time ran out
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(pet.onGround() && !pet.isInWater(), "It stands ashore"))
                .thenExecuteAfter(25, () -> {
                    dunk(helper, pet);
                    pet.elements().clock(last[0] = 0.8);
                })
                // Each time it climbs out it is put back, for as long as it takes: left on the bank it would rest, and never tire.
                .thenExecuteFor(250, () -> {
                    if (up[0] |= pet.elements().waits()) return;
                    if (pet.onGround() && !pet.isInWater()) { // it climbed out by itself, where it may rest: in again
                        dunk(helper, pet);
                        pet.elements().clock(last[0]);
                    }
                    helper.assertTrue(pet.elements().clock() >= last[0], "Afloat, it gets no time back: " + pet.elements().clock() + " after " + last[0] + ", at " + helper.relativeVec(pet.position()) + (pet.onGround() ? " on the ground" : ""));
                    last[0] = pet.elements().clock();
                })
                .thenWaitUntil(() -> helper.assertTrue(up[0], "Its time is up, so it waits: " + pet.elements().clock()))
                .thenWaitUntil(() -> helper.assertTrue(!pet.isInWater() && pet.onGround(), "Ashore"))
                .thenSucceed();
    }

    /** One that last stood on the very rim, leaning out over the water, still knows the bank to go back to. */
    @GameTest(template = "floor", timeoutTicks = 300)
    public static void aCompanionFromTheRimGetsAshore(GameTestHelper helper) {
        shore(helper);
        ServerPlayer owner = wearing(helper, "gill_slits");
        owner.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 2.5)));
        CreatureEntity pet = at(helper, 3.8, 4, 3.5);
        pet.tame(owner);
        pet.setOrder(dev.primordia.core.companion.Order.FOLLOW);
        helper.onEachTick(owner::doTick);
        pet.move(net.minecraft.world.entity.MoverType.SELF, new net.minecraft.world.phys.Vec3(0, -0.1, 0));
        helper.assertTrue(pet.onGround() && pet.level().getFluidState(pet.blockPosition().below()).is(net.minecraft.tags.FluidTags.WATER), "It stands on the rim, over the water");
        pet.elements().secondForTest();
        dunk(helper, pet);
        pet.elements().clock(0.999);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(pet.elements().waits(), "Its time is up, so it waits: " + pet.elements().clock()))
                .thenWaitUntil(() -> helper.assertTrue(!pet.isInWater() && pet.onGround(), "Ashore, not at " + helper.relativeVec(pet.position())))
                .thenSucceed();
    }

    /** One of the water with no lungs dries out ashore: a wild one is hurt to the end, a companion is spared at a quarter of its health, one at a Nest is well. */
    @GameTest(template = "floor", batch = "save")
    public static void aStrandedSwimmerDriesOut(GameTestHelper helper) {
        CreatureEntity c = at(helper, 3.5, 2, 3.5);
        c.setNoAi(true);
        c.setDwelling(Dwelling.WATER);
        for (int i = 0; i < 29; i++) c.elements().secondForTest();
        helper.assertTrue(c.elements().clock() > 0.9 && c.getHealth() == c.getMaxHealth(), "Nearly dry, and not hurt yet");
        var tag = new net.minecraft.nbt.CompoundTag();
        c.saveWithoutId(tag);
        CreatureEntity back = Primordia.CREATURE.get().create(helper.getLevel());
        back.load(tag);
        helper.assertTrue(back.elements().clock() == c.elements().clock() && back.livesInWater(), "Saved and loaded, it is as dry as it was");
        tag.getCompound(dev.primordia.neoforge.entity.CreatureRecord.KEY).remove("elements");
        back.load(tag);
        helper.assertTrue(back.elements().clock() == 0 && back.livesInWater(), "Saved before, it is well, and still of the water");
        c.elements().secondForTest();
        helper.assertTrue(c.getHealth() < c.getMaxHealth(), "Dry, and it hurts");
        ServerPlayer owner = wearing(helper);
        c.tame(owner);
        for (int i = 0; i < 200; i++) {
            c.invulnerableTime = 0;
            c.elements().secondForTest();
        }
        helper.assertTrue(c.isAlive() && !c.isDowned() && c.getHealth() >= c.getMaxHealth() / 4 && c.getHealth() < c.getMaxHealth() / 2, "Spent, not lost: " + c.getHealth() + " of " + c.getMaxHealth());
        c.setGenome(GenomeEdits.addPart(c.genome().orElseThrow(), PartDataLoader.INSTANCE.get("primordia:lung_sac").orElseThrow()));
        c.elements().secondForTest();
        helper.assertTrue(c.elements().clock() == 0, "With lungs it is well");
        helper.succeed();
    }

    /** An egg is born to its mother's element. */
    @GameTest(template = "floor", batch = "breeding")
    public static void anEggTakesItsMothersElement(GameTestHelper helper) {
        CreatureEntity fish = at(helper, 2.5, 2, 2.5), walker = at(helper, 4.5, 2, 4.5);
        walker.setGenome(fish.genome().orElseThrow());
        fish.setDwelling(Dwelling.WATER);
        for (boolean wet : new boolean[]{true, false}) {
            var laid = wet ? dev.primordia.neoforge.breeding.Breeding.layEggs(helper.getLevel(), fish, walker)
                    : dev.primordia.neoforge.breeding.Breeding.layEggs(helper.getLevel(), walker, fish);
            var data = laid.get(0).get(Primordia.EGG_DATA.get());
            var saved = dev.primordia.neoforge.breeding.EggData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
            helper.assertTrue(saved.getAsJsonObject().has("born") == wet, "Only a mother not of the land is written");
            BlockPos at = new BlockPos(6, 2, wet ? 2 : 5);
            helper.setBlock(at, Primordia.CREATURE_EGG.get());
            var egg = (dev.primordia.neoforge.breeding.EggBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(at));
            egg.start(dev.primordia.neoforge.breeding.EggData.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow(), null);
            CreatureEntity young = egg.hatch(helper.getLevel(), helper.absolutePos(at));
            helper.assertTrue(young.livesInWater() == wet, wet ? "A water mother's egg hatches a swimmer" : "A land mother's doesn't");
        }
        helper.succeed();
    }

    /** A wild land hunter lets go of whoever swims off; a school lets go of whoever walks off. */
    @GameTest(template = "floor", timeoutTicks = 200)
    public static void huntersKeepToTheirElement(GameTestHelper helper) {
        shore(helper);
        ServerPlayer swimmer = wearing(helper), walker = wearing(helper);
        swimmer.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 1.5)));
        walker.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(7.5, 4, 4.5)));
        CreatureEntity hunter = at(helper, 7.5, 4, 1.5), fish = at(helper, 1.5, 2, 4.5);
        long now = helper.getLevel().getGameTime();
        hunter.setWildMark(new dev.primordia.neoforge.wild.spawn.WildMark(9301, "test_hunters", dev.primordia.core.wild.spawn.Niche.Context.LAND, now));
        fish.setWildMark(new dev.primordia.neoforge.wild.spawn.WildMark(9302, "test_school", dev.primordia.core.wild.spawn.Niche.Context.WATER, now));
        hunter.setNoAi(true);
        fish.setNoAi(true);
        swimmer.doTick();
        helper.assertTrue(hunter.elements().hunts(walker) && !hunter.elements().hunts(swimmer), "The land hunter goes after the walker only");
        helper.assertTrue(fish.elements().hunts(swimmer) && !fish.elements().hunts(walker), "The school after the swimmer only");
        hunter.setTarget(swimmer);
        fish.setTarget(walker);
        helper.runAfterDelay(20, () -> helper.assertTrue(hunter.getTarget() == swimmer, "It doesn't give up at once"));
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(hunter.getTarget() == null && fish.getTarget() == null, "Both have let go");
            helper.succeed();
        });
    }

    /** Creatures drown by the same rules: fins make the breath last, and only gills or the water they were born to end it. */
    @GameTest(template = "floor")
    public static void creaturesHoldTheirBreathToo(GameTestHelper helper) {
        deepPool(helper);
        CreatureEntity c = at(helper, 1.5, 2, 1.5);
        c.setNoAi(true);
        var g = c.genome().orElseThrow();
        c.setGenome(GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:fin_side").orElseThrow()));
        c.baseTick();
        c.setAirSupply(c.getMaxAirSupply());
        for (int i = 0; i < 80; i++) {
            c.tickCount++;
            c.baseTick();
        }
        helper.assertTrue(c.getMaxAirSupply() - c.getAirSupply() == 10, "With fins, a breath in eight ticks: " + c.getAirSupply());
        c.setDwelling(Dwelling.WATER);
        for (int i = 0; i < 80; i++) {
            c.tickCount++;
            c.baseTick();
        }
        helper.assertTrue(c.getAirSupply() >= c.getMaxAirSupply() - 10, "Born to the water, it loses no more");
        c.setDwelling(Dwelling.LAND);
        c.tame(wearing(helper));
        c.setAirSupply(0);
        c.setHealth(c.getMaxHealth());
        for (int i = 0; i < 1200; i++) {
            c.tickCount++;
            c.invulnerableTime = 0;
            c.baseTick();
        }
        helper.assertTrue(c.isAlive() && !c.isDowned() && c.getHealth() >= c.getMaxHealth() / 4 && c.getHealth() < c.getMaxHealth() / 2, "A companion left under is spent, not drowned: " + c.getHealth() + " of " + c.getMaxHealth());
        helper.succeed();
    }

    private static CreatureEntity creature(GameTestHelper helper, Genome g) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 2, 4));
        c.setGenome(g);
        c.setNoAi(true);
        return c;
    }
}
