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

    private static ServerPlayer wearing(GameTestHelper helper, String... parts) {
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

    private static CreatureEntity creature(GameTestHelper helper, Genome g) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 2, 4));
        c.setGenome(g);
        c.setNoAi(true);
        return c;
    }
}
