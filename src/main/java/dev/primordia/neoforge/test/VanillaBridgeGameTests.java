package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.PlanetMinerals.Mineral;
import dev.primordia.core.vanilla.WayLines;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.breeding.EggBlockEntity;
import dev.primordia.neoforge.breeding.EggData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.vanilla.SeamPickItem;
import dev.primordia.neoforge.vanilla.VanillaDispensers;
import dev.primordia.neoforge.nest.NestLedger;
import dev.primordia.neoforge.phone.PhoneCompass;
import dev.primordia.neoforge.vanilla.WaySigns;
import dev.primordia.neoforge.voyage.Minerals;
import dev.primordia.neoforge.voyage.PlanetCompass;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Dispensers, Way Signs and the Seam Pick (vanilla bridges audit, ideas 4, 5 and 6). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public class VanillaBridgeGameTests {

    /** A dispenser feeds a hurt tame creature as a hand would, and never a wild one or a well one. */
    @GameTest(template = "floor", batch = "vanilla_bridges")
    public static void dispensersFeedHurtPets(GameTestHelper helper) {
        var level = helper.getLevel();
        var p = TestPlayers.mock(helper);
        CreatureEntity pet = VanillaLifeGameTests.grazer(helper, 7101, new BlockPos(2, 2, 2));
        CreatureEntity wild = VanillaLifeGameTests.grazer(helper, 7102, new BlockPos(5, 2, 5));
        pet.setNoAi(true);
        wild.setNoAi(true);
        pet.tame(p);
        ItemStack apples = new ItemStack(Items.APPLE, 4);
        BlockPos petAt = helper.absolutePos(new BlockPos(2, 2, 2)), wildAt = helper.absolutePos(new BlockPos(5, 2, 5));
        helper.assertFalse(VanillaDispensers.feed(level, petAt, apples), "A pet at full health isn't fed");
        pet.setHealth(pet.getMaxHealth() / 2);
        float before = pet.getHealth();
        helper.assertTrue(VanillaDispensers.feed(level, petAt, apples) && pet.getHealth() > before, "A hurt pet eats and heals");
        wild.setHealth(wild.getMaxHealth() / 2);
        helper.assertFalse(VanillaDispensers.feed(level, wildAt, apples), "A wild creature is never fed by a dispenser");
        helper.succeed();
    }

    /** A dispensed egg needs someone near who may build there; it hatches to them, as if they had set it down. */
    @GameTest(template = "floor", batch = "vanilla_bridges")
    public static void dispensersSetEggsDown(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(3, 2, 3));
        ItemStack egg = EggBlockEntity.stackFor(new EggData(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()), "", List.of()));
        helper.assertFalse(VanillaDispensers.placeEgg(level, at, egg.copy()), "With nobody near, no egg is set down");
        var p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        p.moveTo(at.getX() + 3, at.getY(), at.getZ());
        ItemStack held = egg.copy();
        helper.assertTrue(VanillaDispensers.placeEgg(level, at, held) && held.isEmpty(), "The egg is set down");
        helper.assertTrue(level.getBlockEntity(at) instanceof EggBlockEntity e && p.getUUID().equals(e.keeper()), "It hatches to the player near");
        helper.succeed();
    }

    /** A compass on a sign writes your Nest's distance and direction on it. */
    @GameTest(template = "floor", batch = "vanilla_bridges")
    public static void compassWritesAWaySign(GameTestHelper helper) {
        var level = helper.getLevel();
        var p = TestPlayers.mock(helper);
        BlockPos signAt = helper.absolutePos(new BlockPos(3, 2, 3));
        level.setBlockAndUpdate(signAt, Blocks.OAK_SIGN.defaultBlockState());
        p.setData(Primordia.HOME, List.of(GlobalPos.of(level.dimension(), signAt.east(120))));
        var places = WaySigns.places(p);
        helper.assertTrue(places.size() == 1 && places.get(0).own(), "Only the Nest is known: " + places);
        helper.assertTrue(level.getBlockEntity(signAt) instanceof SignBlockEntity, "A sign stands there");
        SignBlockEntity sign = (SignBlockEntity) level.getBlockEntity(signAt);
        WaySigns.write(sign, true, WayLines.pick(places, signAt.getX(), signAt.getZ()), signAt);
        String line = sign.getFrontText().getMessage(0, false).getString();
        helper.assertTrue(line.endsWith("120 E"), "The sign reads the Nest's way: " + line);
        helper.succeed();
    }

    /** On a phone the compass strip is there off the planets too, with the way to the Nest; for anybody else it isn't. */
    @GameTest(template = "floor", batch = "vanilla_bridges")
    public static void phoneCompassKnowsTheWayHome(GameTestHelper helper) {
        var level = helper.getLevel();
        var p = TestPlayers.mock(helper);
        BlockPos nest = helper.absolutePos(new BlockPos(3, 2, 3));
        p.teleportTo(level, nest.getX() + 60.5, nest.getY(), nest.getZ() + 0.5, 0, 0);
        p.setData(Primordia.HOME, List.of(GlobalPos.of(level.dimension(), nest)));
        var at = GlobalPos.of(level.dimension(), nest);
        NestLedger.enter(p.server, at, new NestLedger.Entry(p.getUUID(), 0, 1, "nest", List.of(), 3, ""));
        helper.assertFalse(PlanetCompass.forTestsMarks(p).on(), "No strip at home without a phone");
        PhoneCompass.here(p, true);
        var marks = PlanetCompass.forTestsMarks(p);
        helper.assertTrue(marks.on() && marks.entries().stream().filter(e -> e.x() == nest.getX() && e.z() == nest.getZ()).count() == 1, "One mark at the Nest: " + marks);
        PhoneCompass.here(p, false);
        helper.assertFalse(PlanetCompass.forTestsMarks(p).on(), "The phone is gone and so is the strip");
        NestLedger.forget(level, nest);
        helper.succeed();
    }

    /** The Seam Pick hears a seam within its reach, and nothing beyond it. */
    @GameTest(template = "floor", batch = "vanilla_bridges")
    public static void seamPickHearsSeams(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos from = helper.absolutePos(new BlockPos(1, 1, 1));
        helper.assertTrue(SeamPickItem.nearestSeam(level, from, SeamPickItem.REACH) == null, "No seam in the arena yet");
        BlockPos seam = helper.absolutePos(new BlockPos(6, 1, 6));
        level.setBlockAndUpdate(seam, Minerals.set(Mineral.MOONPEARL).seam().get().defaultBlockState());
        try {
            helper.assertTrue(seam.equals(SeamPickItem.nearestSeam(level, from, SeamPickItem.REACH)), "The seam is heard");
            helper.assertTrue(SeamPickItem.nearestSeam(level, from, 4) == null, "Not beyond its reach");
        } finally {
            level.setBlockAndUpdate(seam, Blocks.STONE.defaultBlockState());
        }
        helper.succeed();
    }
}
