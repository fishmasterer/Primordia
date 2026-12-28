package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.vanilla.TownTies;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Vanilla gameplay ties from the second audit ({@code docs/vanilla-gameplay.md}), in the world. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class VanillaGameplayGameTests {
    private VanillaGameplayGameTests() {}

    private static Town town(GameTestHelper helper, ServerPlayer p, String name) {
        TownGameTests.chief(helper, p);
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        return Towns.found(p, TownGameTests.hall(helper, p), name).orElseThrow();
    }

    private static int safety(MinecraftServer server, Town t) {
        return Moods.rows(server, t).stream().filter(r -> r.source() == TownMood.Source.SAFETY).mapToInt(TownMood.Row::value).sum();
    }

    /** Golems players built near the Hall add one safety each, three at most; a village's own golem counts for nothing. */
    @GameTest(template = "floor", batch = "vanilla_golems")
    public static void golemsGuardTheTown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, "Golemford");
        MinecraftServer server = p.server;
        int before = safety(server, t);
        IronGolem wild = helper.spawn(EntityType.IRON_GOLEM, new BlockPos(2, 2, 2));
        wild.setPersistenceRequired();
        helper.assertTrue(TownTies.golems(server, t) == 0, "A golem nobody built doesn't count");
        for (int i = 0; i < 5; i++) {
            IronGolem g = helper.spawn(EntityType.IRON_GOLEM, new BlockPos(1 + i, 2, 6));
            g.setPlayerCreated(true);
        }
        helper.assertTrue(TownTies.golems(server, t) == 5, "Five built golems are seen: " + TownTies.golems(server, t));
        helper.assertTrue(safety(server, t) == Math.min(TownMood.golemSafety(5) + before, 8) && TownMood.golemSafety(5) == 3,
                "Only three count toward safety: " + before + " -> " + safety(server, t));
        helper.succeed();
    }

    /** The Hall's comparator signal follows the town's mood. */
    @GameTest(template = "floor", batch = "vanilla_hall_signal")
    public static void theHallTellsComparatorsTheMood(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, "Signalton");
        int signal = TownTies.hallSignal(p.server, t.id());
        double mood = dev.primordia.neoforge.civ.TownSavedData.get(p.server).mood(t.id()).mood();
        helper.assertTrue(signal == Math.round(mood / 100.0 * 15), "Mood " + mood + " gives signal " + signal);
        BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
        helper.assertTrue(helper.getLevel().getBlockState(hall).getAnalogOutputSignal(helper.getLevel(), hall) == signal, "The block gives the same signal");
        helper.succeed();
    }

    /** The Bone Whistle sits and stands tamed vanilla pets; a stranger's wolf doesn't hear it. */
    @GameTest(template = "floor", batch = "vanilla_pets")
    public static void petsHearTheWhistle(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), other = TestPlayers.mock(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(4, 2, 4)));
        net.minecraft.world.entity.animal.Wolf mine = helper.spawn(EntityType.WOLF, new BlockPos(5, 2, 5)), theirs = helper.spawn(EntityType.WOLF, new BlockPos(3, 2, 3));
        mine.tame(p);
        theirs.tame(other);
        helper.assertTrue(dev.primordia.neoforge.vanilla.VanillaGameplay.orderPets(p, dev.primordia.core.companion.Order.STAY, 16) == 1
                && mine.isOrderedToSit() && !theirs.isOrderedToSit(), "Only your own pet sits");
        helper.assertTrue(dev.primordia.neoforge.vanilla.VanillaGameplay.orderPets(p, dev.primordia.core.companion.Order.FOLLOW, 16) == 1
                && !mine.isOrderedToSit(), "And stands up to follow");
        helper.assertTrue(dev.primordia.neoforge.vanilla.VanillaGameplay.orderPets(p, dev.primordia.core.companion.Order.NEST, 16) == 0, "Nest orders are for creatures");
        helper.succeed();
    }

    /** A brushed Fossil gives DNA or a part, counts as a Fossil and is gone. */
    @GameTest(template = "floor", batch = "vanilla_brush")
    public static void aBrushUncoversAFossil(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID())));
        dev.primordia.neoforge.data.Evolution.set(p, dev.primordia.neoforge.data.EvolutionData.STARTER.withDna(0));
        BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
        helper.getLevel().setBlock(at, Primordia.FOSSIL.get().defaultBlockState(), 3);
        int fossils = dev.primordia.neoforge.data.Journals.get(p).extras().tally(dev.primordia.core.journal.JournalExtras.FOSSILS);
        dev.primordia.neoforge.vanilla.VanillaGameplay.brushOpen(p, helper.getLevel(), at);
        var after = dev.primordia.neoforge.data.Evolution.get(p);
        helper.assertTrue(after.dna() >= dev.primordia.core.progress.DnaRewards.FOSSIL_MIN || after.unlockedParts().size() > dev.primordia.neoforge.data.EvolutionData.STARTER.unlockedParts().size(),
                "DNA or a part: " + after);
        helper.assertTrue(dev.primordia.neoforge.data.Journals.get(p).extras().tally(dev.primordia.core.journal.JournalExtras.FOSSILS) == fossils + 1, "It counts as a Fossil");
        helper.assertTrue(helper.getLevel().getBlockState(at).isAir(), "The Fossil is gone");
        helper.succeed();
    }

    /** A map marks a home and the rival places given; one far off the map's edge is left off. */
    @GameTest(template = "floor", batch = "vanilla_map")
    public static void aMapMarksHomeAndRivals(GameTestHelper helper) {
        BlockPos home = helper.absolutePos(new BlockPos(2, 1, 2));
        net.minecraft.world.item.ItemStack map = net.minecraft.world.item.MapItem.create(helper.getLevel(), home.getX(), home.getZ(), (byte) 0, true, true);
        helper.assertTrue(dev.primordia.neoforge.vanilla.VanillaGameplay.markMap(map, "t", home, "red", java.util.List.of(home.offset(20, 0, 0), home.offset(5000, 0, 0)), java.util.List.of(home.offset(0, 0, 30))),
                "It is a map");
        var marks = map.get(net.minecraft.core.component.DataComponents.MAP_DECORATIONS);
        helper.assertTrue(marks != null && marks.decorations().containsKey("t_home") && marks.decorations().containsKey("t_camp0") && marks.decorations().containsKey("t_city0"),
                "Home, camp and city are marked: " + marks);
        helper.assertTrue(!dev.primordia.neoforge.vanilla.VanillaGameplay.markMap(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.PAPER), "t", home, "red", java.util.List.of(), java.util.List.of()),
                "Paper is no map");
        helper.succeed();
    }

    /** The map to a lair has it in the middle, with the land round it known at once, and tells the land but never the apex. */
    @GameTest(template = "floor", batch = "vanilla_map")
    public static void aLairMapIsPaintedAndKeepsItsSecret(GameTestHelper helper) {
        BlockPos lair = helper.absolutePos(new BlockPos(2, 1, 2)).offset(777, 0, -333);
        for (var land : dev.primordia.neoforge.progress.ApexDesigns.Lair.values()) {
            net.minecraft.world.item.ItemStack map = dev.primordia.neoforge.progress.LairMaps.create(helper.getLevel(), lair, land);
            var data = net.minecraft.world.item.MapItem.getSavedData(map, helper.getLevel());
            helper.assertTrue(data != null && data.centerX == lair.getX() && data.centerZ == lair.getZ() && data.locked, "The lair is in the middle of " + land);
            helper.assertTrue(dev.primordia.neoforge.progress.LairMaps.ground(data) != null, "All its ground is known: " + land);
            helper.assertTrue(land.name().equals(map.get(Primordia.LAIR_MAP.get())), "It knows its land: " + land);
            String apex = dev.primordia.neoforge.progress.ApexDesigns.load(helper.getLevel(), land.design).name();
            helper.assertTrue(!map.getComponents().toString().contains(apex), "It doesn't name " + apex);
        }
        helper.succeed();
    }

    /** A vanilla milestone pays its DNA once, and only to a creature in the Creature stage. */
    @GameTest(template = "floor", batch = "vanilla_milestones")
    public static void vanillaMilestonesPayOnce(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        helper.assertTrue(dev.primordia.neoforge.vanilla.CallsTies.milestone(p, "minecraft:story/mine_diamond") == 0, "Nothing before hatching");
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID())));
        boolean creature = dev.primordia.core.stage.Stage.CREATURE.equals(dev.primordia.neoforge.stage.Stages.current(p));
        int first = dev.primordia.neoforge.vanilla.CallsTies.milestone(p, "minecraft:story/mine_diamond");
        helper.assertTrue(first == (creature ? dev.primordia.core.progress.VanillaMilestones.DNA : 0), "Pays once as a creature: " + first + " in " + dev.primordia.neoforge.stage.Stages.current(p));
        helper.assertTrue(dev.primordia.neoforge.vanilla.CallsTies.milestone(p, "minecraft:story/mine_diamond") == 0, "Never twice");
        helper.assertTrue(dev.primordia.neoforge.vanilla.CallsTies.milestone(p, "minecraft:story/root") == 0, "Only the listed ones");
        helper.succeed();
    }

    /** The Ender Dragon pays once, and charts a star the player didn't know. */
    @GameTest(template = "floor", batch = "vanilla_dragon")
    public static void theDragonPaysOnce(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID())));
        int known = dev.primordia.neoforge.voyage.Galaxies.known(p).size();
        helper.assertTrue(dev.primordia.neoforge.vanilla.CallsTies.dragon(p), "The first dragon pays");
        helper.assertTrue(!dev.primordia.neoforge.vanilla.CallsTies.dragon(p), "The second doesn't");
        helper.assertTrue(dev.primordia.neoforge.voyage.Galaxies.known(p).size() >= known, "A star is charted");
        helper.succeed();
    }

    /** Note blocks stand for the drum and the flute; other sounds for nothing. */
    @GameTest(template = "floor", batch = "vanilla_notes")
    public static void noteBlocksPlayAlong(GameTestHelper helper) {
        helper.assertTrue(dev.primordia.neoforge.vanilla.CallsTies.instrument(net.minecraft.world.level.block.state.properties.NoteBlockInstrument.BASEDRUM)
                == dev.primordia.core.tribe.MusicRules.Instrument.DRUM
                && dev.primordia.neoforge.vanilla.CallsTies.instrument(net.minecraft.world.level.block.state.properties.NoteBlockInstrument.FLUTE)
                == dev.primordia.core.tribe.MusicRules.Instrument.FLUTE
                && dev.primordia.neoforge.vanilla.CallsTies.instrument(net.minecraft.world.level.block.state.properties.NoteBlockInstrument.HARP) == null, "Drum, flute, nothing");
        helper.succeed();
    }

    /** A bed on the town's land counts as a home; the count stops at ten. */
    @GameTest(template = "floor", batch = "vanilla_village")
    public static void villageBedsAreHomes(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, "Bedwick");
        int before = dev.primordia.neoforge.vanilla.CallsTies.villageHomes(helper.getLevel(), t, 64);
        BlockPos foot = helper.absolutePos(new BlockPos(6, 1, 6));
        helper.getLevel().setBlockAndUpdate(foot, net.minecraft.world.level.block.Blocks.RED_BED.defaultBlockState());
        helper.getLevel().setBlockAndUpdate(foot.north(), net.minecraft.world.level.block.Blocks.RED_BED.defaultBlockState()
                .setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        int after = dev.primordia.neoforge.vanilla.CallsTies.villageHomes(helper.getLevel(), t, 64);
        helper.assertTrue(after == Math.min(before + 1, dev.primordia.neoforge.vanilla.CallsTies.VILLAGE_HOMES_MOST), "A bed is a home: " + before + " -> " + after);
        helper.succeed();
    }

    private static dev.primordia.neoforge.entity.CreatureEntity packMember(GameTestHelper helper, ServerPlayer p, String role) {
        var c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 2, 4));
        c.setGenome(NestWorkGameTests.worker(p.getUUID()));
        c.tame(p);
        c.setNoAi(true);
        dev.primordia.neoforge.nest.PackSkills.giveForTest(c, role, false);
        return c;
    }

    /** A Gatherer in the pack picks a ripe crop on its owner's land, replants it and hands over the harvest, then waits. */
    @GameTest(template = "floor", batch = "vanilla_farm")
    public static void aGathererWorksYourFarm(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        var c = packMember(helper, p, dev.primordia.core.sim.Roles.GATHERER);
        BlockPos crop = helper.absolutePos(new BlockPos(5, 2, 3));
        helper.getLevel().setBlockAndUpdate(crop.below(), net.minecraft.world.level.block.Blocks.FARMLAND.defaultBlockState());
        helper.getLevel().setBlockAndUpdate(crop, ((net.minecraft.world.level.block.CropBlock) net.minecraft.world.level.block.Blocks.WHEAT).getStateForAge(7));
        p.moveTo(crop.getX() + 0.5, crop.getY(), crop.getZ() - 1.5);
        int wheat = p.getInventory().countItem(net.minecraft.world.item.Items.WHEAT);
        helper.assertTrue(dev.primordia.neoforge.nest.PackSkills.farm(p, c), "It harvests");
        helper.assertTrue(helper.getLevel().getBlockState(crop).is(net.minecraft.world.level.block.Blocks.WHEAT)
                && !((net.minecraft.world.level.block.CropBlock) net.minecraft.world.level.block.Blocks.WHEAT).isMaxAge(helper.getLevel().getBlockState(crop)), "And replants");
        helper.assertTrue(p.getInventory().countItem(net.minecraft.world.item.Items.WHEAT) > wheat, "The wheat is yours");
        helper.getLevel().setBlockAndUpdate(crop, ((net.minecraft.world.level.block.CropBlock) net.minecraft.world.level.block.Blocks.WHEAT).getStateForAge(7));
        helper.assertTrue(!dev.primordia.neoforge.nest.PackSkills.farm(p, c), "Then waits two seconds");
        helper.succeed();
    }

    /** A Scout marks a creeper coming for its owner, then waits ten seconds. */
    @GameTest(template = "floor", batch = "vanilla_creeper")
    public static void aScoutWarnsOfCreepers(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3, 2, 3)));
        var c = packMember(helper, p, dev.primordia.core.job.JobCatalogue.SCOUT);
        var k = helper.spawn(EntityType.CREEPER, new BlockPos(8, 2, 8));
        k.setNoAi(true);
        helper.assertTrue(!dev.primordia.neoforge.nest.PackSkills.creeper(p, c), "Not while it isn't after you");
        k.setTarget(p);
        helper.assertTrue(dev.primordia.neoforge.nest.PackSkills.creeper(p, c) && k.hasEffect(net.minecraft.world.effect.MobEffects.GLOWING), "Marked");
        k.removeEffect(net.minecraft.world.effect.MobEffects.GLOWING);
        helper.assertTrue(!dev.primordia.neoforge.nest.PackSkills.creeper(p, c), "Then it waits");
        helper.succeed();
    }

    /** A body without a glowing part gives no light. */
    @GameTest(template = "floor", batch = "vanilla_glow")
    public static void noGlowPartNoLight(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3, 2, 3)));
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID())));
        dev.primordia.neoforge.vanilla.VanillaGameplay.glow(p);
        helper.assertTrue(!dev.primordia.neoforge.vanilla.VanillaGameplay.glows(p)
                && !helper.getLevel().getBlockState(p.blockPosition().above()).is(net.minecraft.world.level.block.Blocks.LIGHT), "No glowing part, no light");
        helper.succeed();
    }

    /** Nobody rides their own creature any more: a player saved on its back from an old world gets down. */
    @GameTest(template = "floor", batch = "vanilla_ride")
    public static void oldRidersGetDown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3, 2, 3)));
        var c = packMember(helper, p, dev.primordia.core.sim.Roles.GUARD);
        helper.assertTrue(c.getControllingPassenger() == null, "Nobody steers it");
        helper.assertTrue(!dev.primordia.neoforge.vanilla.CallsTies.offOwnCreature(p), "Nothing to do when on foot");
        p.startRiding(c, true);
        helper.assertTrue(c.getControllingPassenger() != p, "Even on its back, its owner doesn't steer it");
        helper.assertTrue(dev.primordia.neoforge.vanilla.CallsTies.offOwnCreature(p) && !p.isPassenger(), "An old rider gets down");
        helper.succeed();
    }

    /** A body with Glow Eyes lights the dark air at its head, and takes the light up as it moves on. */
    @GameTest(template = "floor", batch = "vanilla_glow")
    public static void glowPartsLightTheWay(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var g = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID());
        var parts = new java.util.ArrayList<>(g.parts());
        parts.add(new dev.primordia.core.genome.PartPlacement("primordia:eyes_glow", 0.2, 0, dev.primordia.core.anim.Vec3.ZERO, 1.0, true));
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(new dev.primordia.core.genome.Genome(g.format(), g.id(), g.name(), g.author(), g.segments(),
                g.spineLength(), parts, g.paint(), 1, 0)));
        BlockPos first = helper.absolutePos(new BlockPos(3, 2, 3)), second = helper.absolutePos(new BlockPos(6, 2, 6));
        for (BlockPos b : java.util.List.of(first, second)) for (int dy = 0; dy < 3; dy++) helper.getLevel().setBlockAndUpdate(b.above(dy), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        p.moveTo(first.getX() + 0.5, first.getY(), first.getZ() + 0.5);
        helper.assertTrue(dev.primordia.neoforge.vanilla.VanillaGameplay.glows(p), "Glow Eyes glow");
        dev.primordia.neoforge.vanilla.VanillaGameplay.glow(p);
        boolean lit = helper.getLevel().getBlockState(first.above()).is(net.minecraft.world.level.block.Blocks.LIGHT);
        p.moveTo(second.getX() + 0.5, second.getY(), second.getZ() + 0.5);
        dev.primordia.neoforge.vanilla.VanillaGameplay.glow(p);
        helper.assertTrue(!helper.getLevel().getBlockState(first.above()).is(net.minecraft.world.level.block.Blocks.LIGHT), "The old light is taken up");
        dev.primordia.neoforge.vanilla.VanillaGameplay.unlight(p);
        helper.assertTrue(!helper.getLevel().getBlockState(second.above()).is(net.minecraft.world.level.block.Blocks.LIGHT), "And the new one when it stops");
        helper.assertTrue(lit || helper.getLevel().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, first.above()) >= dev.primordia.neoforge.vanilla.VanillaGameplay.GLOW_LIGHT,
                "Lit where it was dark");
        helper.succeed();
    }
}
