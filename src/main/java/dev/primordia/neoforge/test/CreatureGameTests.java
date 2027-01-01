package dev.primordia.neoforge.test;

import dev.primordia.core.skill.Skill;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.GenomeValidator;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.network.SaveGenomePayload;
import dev.primordia.core.genome.GenomeEdits;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.neoforge.progress.GeneticSampleItem;
import dev.primordia.neoforge.progress.Progression;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.Set;
import java.util.UUID;

/**
 * In-game checks run on a headless server: ./gradlew runGameTestServer. They cover what the pure-Java core
 * tests can't: real registries, the datapack part loader, attributes, entity save/load and ticking.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class CreatureGameTests {
    private CreatureGameTests() {}

    @GameTest(template = "floor")
    public static void partsLoadFromDatapack(GameTestHelper helper) {
        Set<String> expected = Set.of("primordia:leg_stout", "primordia:leg_fast", "primordia:mouth_basic",
                "primordia:mouth_crusher", "primordia:eyes_basic", "primordia:spikes_back",
                "primordia:wing_membrane", "primordia:fin_tail", "primordia:mouth_grazer");
        helper.assertTrue(PartDataLoader.INSTANCE.all().keySet().containsAll(expected),
                "Parts loaded: " + PartDataLoader.INSTANCE.all().keySet());
        helper.succeed();
    }

    /** Sculpted parts and an extra, bent vertebra survive the save/network codec; old files load unsculpted. */
    @GameTest(template = "floor")
    public static void sculptingRoundTrips(GameTestHelper helper) {
        var codec = dev.primordia.neoforge.data.GenomeCodecs.GENOME;
        var ops = com.mojang.serialization.JsonOps.INSTANCE;
        Genome g = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(java.util.UUID.randomUUID());
        g = dev.primordia.core.genome.GenomeEdits.bendVertebra(dev.primordia.core.genome.GenomeEdits.addVertebra(g, 0.3), 1, 60);
        var ps = new java.util.ArrayList<>(g.parts());
        ps.set(0, ps.get(0).withShape(new dev.primordia.core.genome.PartShape(1.3, 0.8, -0.5, 10, 20, 30)));
        g = g.withParts(ps);
        var json = codec.encodeStart(ops, g).getOrThrow();
        Genome back = codec.parse(ops, json).getOrThrow();
        helper.assertTrue(back.equals(g), "Sculpted genome changed in a round trip: " + json);
        var plain = json.deepCopy().getAsJsonObject();
        for (var part : plain.getAsJsonArray("parts")) part.getAsJsonObject().remove("shape");
        Genome old = codec.parse(ops, plain).getOrThrow();
        helper.assertTrue(old.parts().stream().allMatch(p -> p.shape().isDefault()), "A file without shapes should load unsculpted");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void presetsAreValidWithRealParts(GameTestHelper helper) {
        var all = new GenomeValidator.PlayerContext(PartDataLoader.INSTANCE.all().keySet(), 100_000);
        for (var e : Presets.ALL.entrySet()) {
            Genome g = e.getValue().apply(UUID.randomUUID());
            List<GenomeValidator.Violation> v = GenomeValidator.validate(null, g, PartDataLoader.INSTANCE, all);
            helper.assertTrue(v.isEmpty(), "Preset " + e.getKey() + " invalid: " + v);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", timeoutTicks = 200)
    public static void presetsSpawnTickAndKeepStats(GameTestHelper helper) {
        var spawned = new java.util.HashSet<CreatureEntity>();
        for (var e : Presets.ALL.entrySet()) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
            spawned.add(c);
            Genome g = e.getValue().apply(UUID.randomUUID());
            c.setGenome(g);
            CreatureProfile p = StatCalculator.profile(g, PartDataLoader.INSTANCE);
            double expected = p.stats().health() * dev.primordia.core.companion.CombatRules.WILD_HEALTH_MULTIPLIER; // your own keep it too
            helper.assertTrue(Math.abs(c.getMaxHealth() - expected) < 1e-3,
                    e.getKey() + ": max health " + c.getMaxHealth() + " != " + expected);
            helper.assertTrue(c.genome().isPresent(), e.getKey() + ": genome missing after set");
        }
        // Let them tick for a second: AI, physics and the genome sync all run.
        helper.runAfterDelay(20, () -> {
            // Search a wide box: wandering creatures may step outside the 7x7 test floor.
            var area = new net.minecraft.world.phys.AABB(helper.absolutePos(new BlockPos(3, 1, 3))).inflate(12);
            // Only count this test's own: a neighbouring test's creature can wander into the box.
            List<CreatureEntity> alive = helper.getLevel().getEntitiesOfClass(CreatureEntity.class, area, spawned::contains);
            StringBuilder where = new StringBuilder();
            for (CreatureEntity c : alive) where.append(c.genome().map(Genome::name).orElse("?"))
                    .append(" at ").append(helper.relativePos(c.blockPosition())).append("; ");
            helper.assertTrue(alive.size() == Presets.ALL.size(),
                    "Expected " + Presets.ALL.size() + " alive, found " + alive.size() + ": " + where);
            for (CreatureEntity c : alive) helper.assertTrue(c.isAlive() && c.getHealth() > 0, "Creature died: " + c);
            helper.succeed();
        });
    }

    @GameTest(template = "floor")
    public static void genomeSurvivesSaveAndLoad(GameTestHelper helper) {
        CreatureEntity original = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        Genome g = Presets.ALL.get("hexapod").apply(UUID.randomUUID());
        original.setGenome(g);
        CompoundTag saved = new CompoundTag();
        original.saveWithoutId(saved);

        CreatureEntity copy = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 1, 1));
        copy.load(saved);
        Genome loaded = copy.genome().orElse(null);
        helper.assertTrue(loaded != null, "No genome after load");
        helper.assertTrue(loaded.parts().equals(g.parts()), "Parts changed on load");
        helper.assertTrue(loaded.paint().equals(g.paint()), "Paint changed on load");
        helper.assertTrue(loaded.name().equals(g.name()), "Name changed on load");
        helper.assertTrue(Math.abs(copy.getMaxHealth() - original.getMaxHealth()) < 1e-3, "Stats differ after load");
        helper.succeed();
    }

    /** A herd syncs by reference: one content key per design, shared by every member; a variant gets its own. */
    @GameTest(template = "floor")
    public static void herdSharesOneGenomeKey(GameTestHelper helper) {
        Genome g = Presets.ALL.get("hexapod").apply(UUID.randomUUID());
        java.util.List<CreatureEntity> herd = new java.util.ArrayList<>();
        for (int i = 0; i < 24; i++) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1 + i % 5, 1, 1 + i / 5));
            c.setGenome(g);
            herd.add(c);
        }
        long key = herd.get(0).genomeKey();
        helper.assertTrue(key != 0, "Creature with a genome has no key");
        helper.assertTrue(herd.stream().allMatch(c -> c.genomeKey() == key), "Same design, different keys");
        int tagBytes = herd.get(0).genomeTag().sizeInBytes();
        helper.assertTrue(tagBytes > 64, "Genome tag suspiciously small: " + tagBytes);

        CreatureEntity variant = herd.get(1);
        variant.setGenome(g.withParts(g.parts().subList(0, g.parts().size() - 1)));
        helper.assertTrue(variant.genomeKey() != key && variant.genomeKey() != 0, "A changed body must get a new key");

        CompoundTag saved = new CompoundTag();
        herd.get(0).saveWithoutId(saved);
        CreatureEntity copy = helper.spawn(Primordia.CREATURE.get(), new BlockPos(5, 1, 5));
        copy.load(saved);
        helper.assertTrue(copy.genomeKey() == key, "Key changed after save and load");
        helper.succeed();
    }

    // ---- editor saves (M2) -------------------------------------------------------------------------------

    private static CreatureEntity starterFor(GameTestHelper helper, ServerPlayer owner) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        c.tame(owner);
        c.setGenome(Presets.ALL.get("starter").apply(owner.getUUID()));
        return c;
    }

    /**
     * The test world is solid stone above the template's floor (only the floor layer is placed), so anything
     * standing at y=1 is inside stone: low-eyed bodies suffocate and lose line of sight. Clear the arena first.
     */
    static void clearArena(GameTestHelper helper) {
        for (int x = 0; x < 7; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 7; z++)
            if (!helper.getBlockState(new BlockPos(x, y, z)).isAir()) helper.setBlock(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.AIR);
    }

    static ServerPlayer playerNear(GameTestHelper helper) {
        clearArena(helper);
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL); // mock players start in creative, which never uses up items
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3, 1, 4)));
        return p;
    }

    /** Rearing up to look: the eyes are higher and it walks slowly, a roof keeps them out of the block over them, and a blow brings it down. */
    @GameTest(template = "floor")
    public static void rearingUpRaisesTheEyes(GameTestHelper helper) {
        ServerPlayer player = playerNear(helper);
        dev.primordia.neoforge.form.Forms.set(player, java.util.Optional.of(Presets.ALL.get("starter").apply(player.getUUID())));
        player.setOnGround(true);
        float low = player.getEyeHeight();
        double pace = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        dev.primordia.neoforge.form.Lookouts.hold(player, true);
        helper.assertTrue(dev.primordia.neoforge.form.Lookouts.isUp(player), "It is up");
        float high = player.getEyeHeight();
        helper.assertTrue(high > low + 0.25, "Eyes at " + high + " from " + low);
        helper.assertTrue(player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) < pace * 0.5, "It walks slowly");
        helper.assertTrue(Math.abs(player.getBbHeight() - dev.primordia.neoforge.form.Forms.fit(dev.primordia.neoforge.form.Forms.genome(player).get()).height()) < 0.01
                || player.getBbHeight() <= 1.8f, "Its hitbox is as it was");
        dev.primordia.neoforge.form.Lookouts.hold(player, false);
        helper.assertTrue(Math.abs(player.getEyeHeight() - low) < 1e-4 && Math.abs(player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) - pace) < 1e-9, "Down again, and as fast as before");
        // Under a roof just over its head the eyes stay out of it.
        BlockPos roof = BlockPos.containing(player.getX(), player.getY() + low + 0.45, player.getZ());
        player.level().setBlockAndUpdate(roof, net.minecraft.world.level.block.Blocks.GLASS.defaultBlockState());
        dev.primordia.neoforge.form.Lookouts.hold(player, true);
        helper.assertTrue(player.getY() + player.getEyeHeight() < roof.getY() - 0.1, "Eyes under the roof: " + (player.getY() + player.getEyeHeight()) + " under " + roof.getY());
        dev.primordia.neoforge.form.Lookouts.hold(player, false);
        player.level().setBlockAndUpdate(roof, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        dev.primordia.neoforge.form.Lookouts.hold(player, true);
        helper.assertTrue(dev.primordia.neoforge.form.Lookouts.isUp(player), "Up again with the roof gone");
        player.hurtTime = 5;
        player.doTick(); // nothing else ticks a mock player
        helper.assertTrue(!dev.primordia.neoforge.form.Lookouts.isUp(player), "A blow brings it down");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void bodyFitsHitboxAndEyes(GameTestHelper helper) {
        ServerPlayer player = playerNear(helper);
        Genome body = Presets.ALL.get("starter").apply(player.getUUID());
        dev.primordia.neoforge.form.Forms.set(player, java.util.Optional.of(body));
        var fit = dev.primordia.neoforge.form.Forms.fit(body);
        var box = player.getBoundingBox();
        helper.assertTrue(Math.abs(box.getXsize() - fit.width()) < 0.01, "Hitbox width " + box.getXsize() + " should be " + fit.width());
        double high = Math.min(fit.height(), dev.primordia.core.anim.BodyFit.HITBOX_HEIGHT);
        helper.assertTrue(Math.abs(box.getYsize() - high) < 0.01, "Hitbox height " + box.getYsize() + " should be " + high);
        helper.assertTrue(player.getEyeHeight() <= fit.height() && player.getEyeHeight() > 0.2, "Eye height " + player.getEyeHeight());
        dev.primordia.neoforge.form.Forms.set(player, java.util.Optional.empty());
        helper.assertTrue(Math.abs(player.getBoundingBox().getXsize() - 0.6) < 0.01, "Back to a human hitbox");
        helper.assertTrue(player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT).getValue() == 0.6, "Step height reset");
        helper.succeed();
    }

    /** The biggest body there is walks through an open door upright, and climbs a one-block ladder shaft out through an open trapdoor. */
    @GameTest(template = "floor", timeoutTicks = 200)
    public static void biggestBodyFitsDoorsAndLadders(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        Genome huge = GenomeEdits.reshape(Presets.ALL.get("starter").apply(p.getUUID()), 2.6, 0.6).withParts(java.util.List.of(
                new dev.primordia.core.genome.PartPlacement("primordia:leg_fast", 0.5, 90, dev.primordia.core.anim.Vec3.ZERO, 3, true)));
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(huge));
        helper.assertTrue(dev.primordia.neoforge.form.Forms.fit(huge).height() == 2.5, "As big as they come: " + dev.primordia.neoforge.form.Forms.fit(huge).height());
        helper.assertTrue(Math.abs(dev.primordia.neoforge.form.Movement.drawnHeight(p) - 2.5) < 0.01, "Still drawn, and counted, as big");
        p.setNoGravity(true); // only the moves below move it
        var B = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var facing = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
        // A wall across z 3 with an open door in it, two high under stone.
        for (int x = 0; x < 7; x++) for (int y = 1; y < 4; y++) helper.setBlock(new BlockPos(x, y, 3), B);
        var door = net.minecraft.world.level.block.Blocks.OAK_DOOR.defaultBlockState().setValue(facing, net.minecraft.core.Direction.SOUTH)
                .setValue(net.minecraft.world.level.block.DoorBlock.OPEN, true);
        helper.setBlock(new BlockPos(3, 1, 3), door);
        helper.setBlock(new BlockPos(3, 2, 3), door.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 5.5)));
        for (int i = 0; i < 40; i++) {
            p.move(net.minecraft.world.entity.MoverType.SELF, new net.minecraft.world.phys.Vec3(0, 0, -0.1));
            pose(p);
            helper.assertTrue(p.getPose() == net.minecraft.world.entity.Pose.STANDING, "Upright all the way, not " + p.getPose() + " at " + helper.relativeVec(p.position()));
        }
        helper.assertTrue(helper.relativeVec(p.position()).z < 1.7, "Through the door, at " + helper.relativeVec(p.position()));
        // A shaft one block wide with a ladder up it and an open trapdoor at the top, over the ladder.
        clearArena(helper);
        for (int y = 1; y < 4; y++) for (int x = 2; x <= 4; x++) for (int z = 2; z <= 4; z++) if (x != 3 || z != 3) helper.setBlock(new BlockPos(x, y, z), B);
        for (int y = 1; y < 3; y++) helper.setBlock(new BlockPos(3, y, 3), net.minecraft.world.level.block.Blocks.LADDER.defaultBlockState().setValue(facing, net.minecraft.core.Direction.SOUTH));
        helper.setBlock(new BlockPos(3, 3, 3), net.minecraft.world.level.block.Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(facing, net.minecraft.core.Direction.SOUTH)
                .setValue(net.minecraft.world.level.block.TrapDoorBlock.OPEN, true));
        for (int y = 4; y < 7; y++) helper.setBlock(new BlockPos(3, y, 3), net.minecraft.world.level.block.Blocks.AIR);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 3.6)));
        for (int i = 0; i < 32; i++) {
            helper.assertTrue(p.level().noCollision(p), "Room in the shaft at " + helper.relativeVec(p.position()));
            helper.assertTrue(p.onClimbable(), "On the ladder at " + helper.relativeVec(p.position()));
            pose(p);
            helper.assertTrue(p.getPose() == net.minecraft.world.entity.Pose.STANDING, "Upright on the ladder, not " + p.getPose());
            if (helper.relativeVec(p.position()).y > 3.8) break;
            p.move(net.minecraft.world.entity.MoverType.SELF, new net.minecraft.world.phys.Vec3(0, 0.1, 0));
        }
        helper.assertTrue(helper.relativeVec(p.position()).y > 3.8, "Up and out, at " + helper.relativeVec(p.position()));
        helper.succeed();
    }

    /** One tick of the player, which picks its pose. */
    private static void pose(ServerPlayer p) { p.doTick(); }

    @GameTest(template = "floor")
    public static void validEditChargesDnaAndEvolves(GameTestHelper helper) {
        ServerPlayer player = playerNear(helper);
        Evolution.set(player, new EvolutionData(200, PartDataLoader.INSTANCE.all().keySet()));
        CreatureEntity c = starterFor(helper, player);
        Genome before = c.genome().orElseThrow();
        float healthBefore = c.getMaxHealth();

        Genome proposed = GenomeEdits.addPart(before, PartDataLoader.INSTANCE.get("primordia:leg_stout").orElseThrow());
        SaveGenomePayload.Result r = SaveGenomePayload.applyEdit(player, c, proposed);
        helper.assertTrue(r.ok(), "Edit rejected: " + r.message());
        helper.assertTrue(r.cost() == 40, "Expected 40 DNA for two stout legs, got " + r.cost());
        helper.assertTrue(Evolution.get(player).dna() == 160, "DNA should be 160, is " + Evolution.get(player).dna());
        Genome after = c.genome().orElseThrow();
        helper.assertTrue(after.parts().size() == before.parts().size() + 1, "Part not added");
        helper.assertTrue(after.generation() == before.generation() + 1, "Generation not advanced");
        helper.assertTrue(after.id().equals(before.id()), "Creature id must not change");
        helper.assertTrue(c.getMaxHealth() > healthBefore, "More legs should add health");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void lockedPartIsRejected(GameTestHelper helper) {
        ServerPlayer player = playerNear(helper);
        Evolution.set(player, EvolutionData.STARTER.withDna(1000));
        CreatureEntity c = starterFor(helper, player);
        Genome before = c.genome().orElseThrow();
        Genome proposed = GenomeEdits.addPart(before, PartDataLoader.INSTANCE.get("primordia:spikes_back").orElseThrow());
        SaveGenomePayload.Result r = SaveGenomePayload.applyEdit(player, c, proposed);
        helper.assertFalse(r.ok(), "Locked part was accepted");
        helper.assertTrue(Evolution.get(player).dna() == 1000, "DNA must not change on rejection");
        helper.assertTrue(c.genome().orElseThrow().equals(before), "Genome must not change on rejection");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void notEnoughDnaIsRejected(GameTestHelper helper) {
        ServerPlayer player = playerNear(helper);
        Evolution.set(player, new EvolutionData(10, PartDataLoader.INSTANCE.all().keySet()));
        CreatureEntity c = starterFor(helper, player);
        Genome proposed = GenomeEdits.addPart(c.genome().orElseThrow(),
                PartDataLoader.INSTANCE.get("primordia:wing_membrane").orElseThrow());
        SaveGenomePayload.Result r = SaveGenomePayload.applyEdit(player, c, proposed);
        helper.assertFalse(r.ok(), "Unaffordable edit was accepted");
        helper.assertTrue(Evolution.get(player).dna() == 10, "DNA must not change");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void othersCreaturesCannotBeEdited(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        ServerPlayer stranger = playerNear(helper);
        Evolution.set(stranger, new EvolutionData(1000, PartDataLoader.INSTANCE.all().keySet()));
        CreatureEntity c = starterFor(helper, owner);
        Genome before = c.genome().orElseThrow();
        SaveGenomePayload.Result r = SaveGenomePayload.applyEdit(stranger, c, GenomeEdits.withName(before, "Stolen"));
        helper.assertFalse(r.ok(), "A stranger edited someone else's creature");
        helper.assertTrue(c.genome().orElseThrow().name().equals(before.name()), "Name must not change");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void aPostcardTakesAPaper(GameTestHelper helper) {
        var p = TestPlayers.survival(helper);
        byte[] picture = new byte[dev.primordia.core.editor.Postcard.PIXELS];
        for (int i = 0; i < picture.length; i++) picture[i] = (byte) (4 + i % 200);
        var paper = net.minecraft.world.item.Items.PAPER;
        helper.assertFalse(dev.primordia.neoforge.goods.Postcards.make(p, picture, "Pip"), "Not without a paper");
        p.getInventory().add(new ItemStack(paper, 3));
        helper.assertFalse(dev.primordia.neoforge.goods.Postcards.make(p, new byte[picture.length], "Pip"), "Nor of colours there are none of");
        helper.assertTrue(dev.primordia.neoforge.goods.Postcards.make(p, picture, "Pip"), "With one it is made");
        helper.assertTrue(p.getInventory().countItem(paper) == 2 && p.getInventory().countItem(net.minecraft.world.item.Items.FILLED_MAP) == 1, "For one paper");
        ItemStack card = p.getInventory().items.stream().filter(s -> s.is(net.minecraft.world.item.Items.FILLED_MAP)).findFirst().orElseThrow();
        var data = net.minecraft.world.item.MapItem.getSavedData(card, helper.getLevel());
        helper.assertTrue(data != null && data.locked && java.util.Arrays.equals(data.colors, picture), "It holds the picture, and no walking about draws on it");
        helper.assertTrue(card.getHoverName().getString().contains("Pip"), "And whose it is: " + card.getHoverName().getString());
        helper.assertFalse(dev.primordia.neoforge.goods.Postcards.make(p, picture, "Pip"), "One a minute");
        helper.assertTrue(p.getInventory().countItem(paper) == 2, "Which takes no paper");
        helper.assertTrue(dev.primordia.neoforge.goods.Postcards.palette().length == dev.primordia.neoforge.goods.Postcards.COLOURS
                && java.util.Arrays.stream(dev.primordia.neoforge.goods.Postcards.palette()).skip(4).allMatch(c -> c >= 0), "Every number from the fifth is a colour");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void editorOpensOnlyNearOwnCreature(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        ServerPlayer stranger = playerNear(helper);
        starterFor(helper, owner);
        helper.assertTrue(Primordia.openEditorForNearest(owner), "Owner should be able to open the editor");
        helper.assertFalse(Primordia.openEditorForNearest(stranger), "Stranger has no creature to edit");
        helper.succeed();
    }

    // ---- progression (M3) --------------------------------------------------------------------------------

    @GameTest(template = "floor")
    public static void partsParseDietAndUnlock(GameTestHelper helper) {
        var crusher = PartDataLoader.INSTANCE.get("primordia:mouth_crusher").orElseThrow();
        var grazer = PartDataLoader.INSTANCE.get("primordia:mouth_grazer").orElseThrow();
        var spikes = PartDataLoader.INSTANCE.get("primordia:spikes_back").orElseThrow();
        helper.assertTrue(crusher.diet() == Diet.CARNIVORE, "Crusher diet: " + crusher.diet());
        helper.assertTrue(grazer.diet() == Diet.HERBIVORE, "Grazer diet: " + grazer.diet());
        helper.assertTrue(crusher.unlock().type() == UnlockRule.Type.FOSSIL
                && crusher.unlock().where().equals("minecraft:is_badlands"), "Crusher unlock: " + crusher.unlock());
        helper.assertTrue(spikes.unlock().type() == UnlockRule.Type.LOOT
                && spikes.unlock().where().equals("minecraft:chests/desert_pyramid"), "Spikes unlock: " + spikes.unlock());
        var fresh = EvolutionData.forNewPlayer();
        helper.assertTrue(fresh.unlockedParts().equals(Set.of("primordia:leg_stout", "primordia:mouth_basic", "primordia:eyes_basic",
                "primordia:ears_round", "primordia:ears_long", "primordia:ears_pointed")),
                "New player parts: " + fresh.unlockedParts());
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void feedingFollowsDietAndPaysLess(GameTestHelper helper) {
        ServerPlayer player = playerNear(helper);
        dev.primordia.neoforge.form.Forms.set(player, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(player.getUUID()))); // DNA needs a hatched creature (0.15.2)
        Evolution.set(player, EvolutionData.STARTER.withDna(0));
        CreatureEntity c = starterFor(helper, player); // basic mouth: omnivore
        helper.assertTrue(c.diet() == Diet.OMNIVORE, "Starter should be an omnivore, is " + c.diet());

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COOKED_BEEF, 2));
        c.mobInteract(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(Evolution.get(player).dna() == DnaRewards.food(8, 0), "First steak should pay " + DnaRewards.food(8, 0) + ", DNA is " + Evolution.get(player).dna());
        c.mobInteract(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(Evolution.get(player).dna() == DnaRewards.food(8, 0) + DnaRewards.food(8, 1), "Second steak should pay " + DnaRewards.food(8, 1) + ", DNA is " + Evolution.get(player).dna());
        helper.assertTrue(player.getMainHandItem().isEmpty(), "Both steaks should be eaten");

        // Swap the mouth for a plant mouth: now meat is refused and costs nothing.
        Genome g = c.genome().orElseThrow();
        int mouth = -1;
        for (int i = 0; i < g.parts().size(); i++) if (g.parts().get(i).partId().equals("primordia:mouth_basic")) mouth = i;
        g = GenomeEdits.removePart(g, mouth);
        c.setGenome(GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:mouth_grazer").orElseThrow()));
        helper.assertTrue(c.diet() == Diet.HERBIVORE, "Grazer creature should be a herbivore");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COOKED_BEEF));
        c.mobInteract(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(player.getMainHandItem().getCount() == 1, "A herbivore must not eat steak");
        helper.assertTrue(c.isFood(new ItemStack(Items.APPLE)) && !c.isFood(new ItemStack(Items.COOKED_COD)),
                "Herbivore food check is wrong");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void strangersCannotFeedForDna(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        ServerPlayer stranger = playerNear(helper);
        Evolution.set(stranger, EvolutionData.STARTER.withDna(0));
        CreatureEntity c = starterFor(helper, owner);
        stranger.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
        c.mobInteract(stranger, InteractionHand.MAIN_HAND);
        helper.assertTrue(Evolution.get(stranger).dna() == 0 && stranger.getMainHandItem().getCount() == 1,
                "Only the owner can feed");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void creatureKillPaysOwner(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        dev.primordia.neoforge.form.Forms.set(owner, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(owner.getUUID()))); // DNA needs a hatched creature (0.15.2)
        Evolution.set(owner, EvolutionData.STARTER.withDna(0));
        CreatureEntity c = starterFor(helper, owner);
        Zombie z = helper.spawn(EntityType.ZOMBIE, new BlockPos(1, 1, 1));
        z.hurt(helper.getLevel().damageSources().mobAttack(c), 1000);
        // Hunting pays more at night, and what ran before this decides the hour.
        int expected = dev.primordia.core.progress.Instincts.atNight(DnaRewards.kill(20, true, true), dev.primordia.neoforge.progress.DailyInstincts.night(owner));
        helper.assertTrue(Evolution.get(owner).dna() == expected,
                "Zombie kill should pay " + expected + ", DNA is " + Evolution.get(owner).dna());
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void fossilAlwaysGivesSomething(GameTestHelper helper) {
        ServerPlayer player = playerNear(helper);
        dev.primordia.neoforge.form.Forms.set(player, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(player.getUUID()))); // DNA needs a hatched creature (0.15.2)
        for (int i = 0; i < 20; i++) {
            EvolutionData before = EvolutionData.STARTER.withDna(0);
            Evolution.set(player, before);
            Progression.openFossil(player, helper.getLevel(), helper.absolutePos(new BlockPos(2, 1, 2)));
            EvolutionData after = Evolution.get(player);
            // Opening a fossil also counts toward a daily instinct, which may pay its own DNA on top, so only the
            // lower bound of the fossil's DNA is checked.
            boolean dna = after.dna() >= DnaRewards.FOSSIL_MIN;
            boolean part = after.unlockedParts().size() == before.unlockedParts().size() + 1;
            helper.assertTrue(dna || part, "Fossil should give DNA or a part: " + after);
        }
        helper.succeed();
    }

    /** Playtest 0.25.8: dropped samples filled the inventory. A creature takes one in as it walks over it. */
    @GameTest(template = "floor")
    public static void geneticSampleIsTakenInOnPickup(GameTestHelper helper) {
        ServerPlayer player = playerNear(helper);
        dev.primordia.neoforge.form.Forms.set(player, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(player.getUUID())));
        Evolution.set(player, EvolutionData.STARTER.withDna(0));
        var drop = new net.minecraft.world.entity.item.ItemEntity(helper.getLevel(), player.getX(), player.getY(), player.getZ(), GeneticSampleItem.of("primordia:spikes_back"));
        helper.getLevel().addFreshEntity(drop);
        GeneticSampleItem.forTestsPickup(player, drop);
        helper.assertTrue(drop.isRemoved(), "The sample is gone from the ground");
        helper.assertTrue(Evolution.get(player).unlockedParts().contains("primordia:spikes_back"), "Its part is unlocked");
        helper.assertTrue(!player.getInventory().contains(new net.minecraft.world.item.ItemStack(Primordia.GENETIC_SAMPLE.get())), "Nothing went into the inventory");
        helper.succeed();
    }

    private static boolean holdsSample(ServerPlayer p) {
        return p.getInventory().hasAnyMatching(s -> s.is(Primordia.GENETIC_SAMPLE.get()));
    }

    /** Sky, Dec 2026: finds go straight to the part list. Old samples in the inventory or a chest turn into finds. */
    @GameTest(template = "floor")
    public static void oldSamplesTurnIntoFinds(GameTestHelper helper) {
        ServerPlayer player = playerNear(helper);
        // Not hatched yet: a find is kept as an item for later.
        Evolution.set(player, EvolutionData.STARTER.withDna(0));
        dev.primordia.neoforge.form.Forms.set(player, java.util.Optional.empty());
        dev.primordia.neoforge.progress.Samples.give(player, "primordia:spikes_back", null);
        helper.assertTrue(holdsSample(player), "A human keeps the sample as an item");
        dev.primordia.neoforge.progress.Samples.forTestsSweep(player);
        helper.assertTrue(holdsSample(player), "and it stays until they hatch");
        // Hatched: the held sample becomes a find, and new finds skip the item.
        dev.primordia.neoforge.form.Forms.set(player, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(player.getUUID())));
        Evolution.set(player, EvolutionData.STARTER.withDna(0));
        dev.primordia.neoforge.progress.Samples.forTestsSweep(player);
        helper.assertTrue(Evolution.get(player).unlockedParts().contains("primordia:spikes_back"), "The held sample is now a find");
        helper.assertTrue(!holdsSample(player), "and the item is gone");
        dev.primordia.neoforge.progress.Samples.give(player, "primordia:spikes_back", null);
        helper.assertTrue(Evolution.get(player).unlockedParts().contains("primordia:spikes_back_2"), "A new find refines it at once");
        helper.assertTrue(!holdsSample(player), "with no item");
        // A sample in a chest becomes a find for the creature that opens it.
        var chest = new net.minecraft.world.SimpleContainer(27);
        chest.setItem(4, GeneticSampleItem.of("primordia:spikes_back"));
        var menu = net.minecraft.world.inventory.ChestMenu.threeRows(1, player.getInventory(), chest);
        dev.primordia.neoforge.progress.Samples.forTestsSweep(player, menu);
        helper.assertTrue(chest.getItem(4).isEmpty(), "The chest's sample is gone");
        helper.assertTrue(Evolution.get(player).unlockedParts().contains("primordia:spikes_back_3"), "and refined the part again");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void geneticSampleUnlocksThenPaysDna(GameTestHelper helper) {
        ServerPlayer player = playerNear(helper);
        dev.primordia.neoforge.form.Forms.set(player, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(player.getUUID()))); // DNA needs a hatched creature (0.15.2)
        Evolution.set(player, EvolutionData.STARTER.withDna(0));
        player.setItemInHand(InteractionHand.MAIN_HAND, GeneticSampleItem.of("primordia:spikes_back"));
        player.getMainHandItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        helper.assertTrue(Evolution.get(player).unlockedParts().contains("primordia:spikes_back"), "Sample didn't unlock");
        helper.assertTrue(player.getMainHandItem().isEmpty(), "Sample should be used up");
        // A repeat sample refines the part one tier at a time (PartTiers), and only a full line pays DNA.
        for (int tier = 2; tier <= dev.primordia.core.part.PartTiers.FOUND_MAX; tier++) {
            player.setItemInHand(InteractionHand.MAIN_HAND, GeneticSampleItem.of("primordia:spikes_back"));
            player.getMainHandItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
            helper.assertTrue(Evolution.get(player).unlockedParts().contains("primordia:spikes_back_" + tier), "Repeat sample refines to tier " + tier);
            helper.assertTrue(Evolution.get(player).dna() == 0, "A refine pays no DNA");
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, GeneticSampleItem.of("primordia:spikes_back"));
        player.getMainHandItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        helper.assertTrue(Evolution.get(player).dna() == DnaRewards.DUPLICATE_SAMPLE, "Duplicate should pay DNA");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void fossilBlockAndWorldgenAreRegistered(GameTestHelper helper) {
        var reg = helper.getLevel().registryAccess();
        var placed = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.PLACED_FEATURE,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "fossil"));
        helper.assertTrue(reg.registryOrThrow(net.minecraft.core.registries.Registries.PLACED_FEATURE).containsKey(placed),
                "Fossil placed feature missing");
        helper.assertTrue(Primordia.FOSSIL.get().defaultBlockState().is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE),
                "Fossil should be mined with a pickaxe");
        helper.assertTrue(helper.getLevel().getRecipeManager().byKey(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "nest")).isPresent(),
                "Nest crafting recipe missing");
        helper.succeed();
    }

    // ---- M4: downed, befriending, orders, abilities, wild spawns -----------------------------------------

    /** Clear of blocks, standing on something: what a companion teleport must always land in. */
    private static boolean standsClear(CreatureEntity c) {
        return c.level().noCollision(c, c.getBoundingBox()) && !c.isInWall()
                && !c.level().noCollision(c, c.getBoundingBox().move(0, -0.2, 0));
    }

    /** 0.17 playtest: allies teleporting to their owner landed half in walls and suffocated. */
    @GameTest(template = "floor")
    public static void followTeleportNeverLandsInAWall(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        CreatureEntity c = starterFor(helper, owner);
        c.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.3, 1, 0.3)));
        // A cramped room: stone everywhere around the owner except a one-block-wide gap along one wall.
        for (int x = 0; x < 7; x++) for (int y = 1; y < 3; y++) for (int z = 0; z < 7; z++) {
            boolean open = (x == 3 && z == 4) || x == 6;
            if (!open) helper.setBlock(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.STONE);
        }
        net.minecraft.world.phys.Vec3 before = c.position();
        c.tryToTeleportToOwner();
        helper.assertTrue(c.position().equals(before) || standsClear(c),
                "A teleport must never land inside a wall, landed at " + helper.relativeVec(c.position()));
        // Plenty of room: it lands near its owner, clear of every block.
        clearArena(helper);
        helper.runAfterDelay(11, () -> {
            c.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.3, 1, 0.3)));
            c.tryToTeleportToOwner();
            helper.assertTrue(c.distanceTo(owner) < 5 && c.distanceTo(owner) >= 1.5, "It should land beside its owner, " + c.distanceTo(owner) + " away");
            helper.assertTrue(standsClear(c), "It should land clear of blocks at " + helper.relativeVec(c.position()));
            helper.succeed();
        });
    }

    /**
     * Playtest, Dec 2026: creatures based at the camp kept teleporting to their old owner, even on a job or under
     * Defend. A companion that joins a tribe keeps its owner, and the pet follow used to run whenever its tribe goals
     * paused. A member never follows or teleports to its owner by itself; a pet still does.
     */
    @GameTest(template = "floor", batch = "companions")
    public static void tribeMembersDontTeleportToTheirOldOwner(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        CreatureEntity c = starterFor(helper, owner);
        owner.moveTo(owner.getX() + 20, owner.getY(), owner.getZ());
        helper.assertTrue(c.followsOwner() && c.shouldTryTeleportToOwner(), "A pet 20 blocks from its owner should catch up");
        c.setGroupOwner(dev.primordia.core.ownership.Owner.settlement(UUID.randomUUID()));
        helper.assertTrue(owner.getUUID().equals(c.getOwnerUUID()), "Joining keeps the old owner, as Ownership.assign does");
        helper.assertFalse(c.followsOwner() || c.shouldTryTeleportToOwner(), "A tribe's member should stay at its camp");
        net.minecraft.world.phys.Vec3 at = c.position();
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(c.position().distanceTo(at) < 4, "The member moved " + c.position().distanceTo(at) + " blocks towards its old owner");
            helper.succeed();
        });
    }

    /** A companion caught inside a block steps out to open ground instead of suffocating. */
    @GameTest(template = "floor")
    public static void companionStepsOutOfAWall(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        CreatureEntity c = starterFor(helper, owner);
        helper.setBlock(new BlockPos(3, 1, 3), net.minecraft.world.level.block.Blocks.STONE);
        helper.setBlock(new BlockPos(3, 2, 3), net.minecraft.world.level.block.Blocks.STONE);
        c.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 3.5)));
        float hp = c.getHealth();
        c.hurt(helper.getLevel().damageSources().inWall(), 1);
        helper.assertTrue(c.getHealth() == hp, "It should step out rather than take wall damage");
        helper.assertTrue(standsClear(c), "It should be standing clear at " + helper.relativeVec(c.position()));
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void companionsRejoinOwnerAfterDeath(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        CreatureEntity follower = starterFor(helper, owner);
        CreatureEntity sitter = starterFor(helper, owner);
        sitter.setOrder(dev.primordia.core.companion.Order.STAY);
        follower.hurt(helper.getLevel().damageSources().generic(), 1000);
        helper.assertTrue(follower.isDowned(), "Setup: the follower should be downed");
        // The owner died here, then respawned some way off.
        owner.setLastDeathLocation(java.util.Optional.of(net.minecraft.core.GlobalPos.of(helper.getLevel().dimension(), follower.blockPosition())));
        net.minecraft.world.phys.Vec3 sitterAt = sitter.position();
        owner.teleportTo(owner.getX() + 40, owner.getY(), owner.getZ());
        int n = CreatureEntity.bringCompanions(owner, false);
        helper.assertTrue(n == 1, "Only the following companion should come along, got " + n);
        helper.assertFalse(follower.isDowned(), "A downed companion should get up when its owner respawns");
        // The owner "respawned" inside the test world's stone, so the companion lands at the nearest open spot.
        helper.assertTrue(follower.isAlive() && follower.distanceTo(owner) < 5, "The companion should be with its owner, " + follower.distanceTo(owner) + " away");
        helper.assertTrue(standsClear(follower), "The companion should land clear of blocks");
        helper.assertTrue(sitter.position().distanceTo(sitterAt) < 0.01, "A companion told to stay should stay");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void companionIsDownedThenRevivedByOwner(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        CreatureEntity c = starterFor(helper, owner);
        c.hurt(helper.getLevel().damageSources().generic(), 1000);
        helper.assertTrue(c.isAlive() && c.isDowned(), "A tamed creature should be downed, not dead");
        helper.assertFalse(c.hurt(helper.getLevel().damageSources().generic(), 5), "Downed creatures ignore damage");
        ServerPlayer stranger = playerNear(helper);
        stranger.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
        c.mobInteract(stranger, InteractionHand.MAIN_HAND);
        helper.assertTrue(c.isDowned(), "A stranger must not revive someone else's creature");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
        c.mobInteract(owner, InteractionHand.MAIN_HAND);
        helper.assertFalse(c.isDowned(), "Feeding should revive");
        helper.assertTrue(Math.abs(c.getHealth() - c.getMaxHealth() * 0.5) < 0.01, "Revived at half health, got " + c.getHealth());
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void downedAlliesAreMarkedForOwnerAndTeammatesOnly(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        ServerPlayer mate = playerNear(helper);
        ServerPlayer stranger = playerNear(helper);
        CreatureEntity c = starterFor(helper, owner);
        helper.assertTrue(dev.primordia.neoforge.hud.DownedAllies.build(owner).markers().isEmpty(), "Nothing marked while no one is down");
        c.hurt(helper.getLevel().damageSources().generic(), 1000);
        helper.assertTrue(c.isDowned(), "Setup: the companion should be downed");
        formTeam(owner, mate);
        try {
            var marks = dev.primordia.neoforge.hud.DownedAllies.build(owner).markers();
            helper.assertTrue(marks.size() == 1 && marks.get(0).entityId() == c.getId() && !marks.get(0).player(), "The owner sees their downed companion: " + marks);
            helper.assertTrue(marks.get(0).seconds() > 0 && Math.abs(marks.get(0).x() - c.getX()) <= 0.25, "The marker carries the timer and where it lies: " + marks.get(0));
            helper.assertTrue(dev.primordia.neoforge.hud.DownedAllies.build(mate).markers().size() == 1, "A teammate sees it too");
            helper.assertTrue(dev.primordia.neoforge.hud.DownedAllies.build(stranger).markers().isEmpty(), "A stranger doesn't");
        } finally {
            dev.primordia.neoforge.team.Teams.leave(owner);
        }
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
        c.mobInteract(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(dev.primordia.neoforge.hud.DownedAllies.build(owner).markers().isEmpty(), "The marker goes once it is back up");
        helper.succeed();
    }

    @GameTest(template = "floor", timeoutTicks = 200)
    public static void downedCompanionWaitsWithOwnerAndGetsUpAloneWhenSafe(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        CreatureEntity c = starterFor(helper, owner);
        c.hurt(helper.getLevel().damageSources().generic(), 1000);
        helper.assertTrue(c.isDowned(), "Setup: the companion should be downed");
        int start = c.downedTicksForTest();
        helper.assertTrue(start >= 60 * 20 || dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.DOWNED_SECONDS) != 60,
                "The default revive window is 60 seconds, got " + start / 20);
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(c.downedTicksForTest() == start, "The clock waits while its owner stands close");
            owner.teleportTo(owner.getX() + 40, owner.getY(), owner.getZ()); // walk away: nothing holds the clock now
            // Tests run side by side, so a neighbour's hostile mob or player can wander within range. Run the clock out
            // only while the area is clear (a threat at zero would rightly kill it), and keep it topped up otherwise.
            helper.succeedWhen(() -> {
                helper.assertTrue(c.isAlive(), "With nothing hunting it, it gets up on its own when the clock runs out");
                if (c.isDowned()) {
                    boolean clear = !dev.primordia.neoforge.form.Forms.threatened(c) && !dev.primordia.neoforge.form.Forms.allyHolding(c);
                    c.setDownedTicksForTest(clear ? 1 : 60);
                    helper.fail("Waiting for the clock to run out with the area clear");
                }
                helper.assertTrue(Math.abs(c.getHealth() - c.getMaxHealth() * 0.25) < 0.01, "Weaker than a revive: " + c.getHealth());
            });
        });
    }

    /** Forms a Primordia team the way players do: each offers the other a place. */
    private static void formTeam(ServerPlayer a, ServerPlayer b) {
        dev.primordia.neoforge.team.Teams.offer(a, b);
        dev.primordia.neoforge.team.Teams.offer(b, a);
    }

    @GameTest(template = "floor")
    public static void teammateCanRevive(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        ServerPlayer mate = playerNear(helper);
        formTeam(owner, mate);
        CreatureEntity c = starterFor(helper, owner);
        c.hurt(helper.getLevel().damageSources().generic(), 1000);
        try {
            mate.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COOKED_BEEF));
            c.mobInteract(mate, InteractionHand.MAIN_HAND);
            helper.assertFalse(c.isDowned(), "A teammate should be able to revive");
        } finally {
            dev.primordia.neoforge.team.Teams.leave(owner);
        }
        helper.succeed();
    }

    // ---- 0.9.0 teams without commands ---------------------------------------------------------------------

    /** A body without two arms has no off hand: what is put there goes into the inventory, or to the ground when that is full. */
    @GameTest(template = "floor")
    public static void onlyTwoArmsGiveAnOffHand(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        p.getInventory().clearContent();
        var bare = Presets.ALL.get("starter").apply(p.getUUID());
        java.util.function.Function<Boolean, dev.primordia.core.genome.Genome> armed = pair -> {
            var parts = new java.util.ArrayList<>(bare.parts());
            parts.add(new dev.primordia.core.genome.PartPlacement("primordia:arm_grasper", 0.72, 100, dev.primordia.core.anim.Vec3.ZERO, 1, pair));
            return bare.withParts(parts);
        };
        ItemStack shield = new ItemStack(Items.SHIELD);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.empty());
        p.setItemInHand(InteractionHand.OFF_HAND, shield.copy());
        dev.primordia.neoforge.form.OffHand.empty(p);
        helper.assertTrue(p.getOffhandItem().is(Items.SHIELD), "A player in their own body keeps it");
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(armed.apply(true)));
        dev.primordia.neoforge.form.OffHand.empty(p);
        helper.assertTrue(p.getOffhandItem().is(Items.SHIELD), "So does a creature with two arms");
        for (var body : java.util.List.of(armed.apply(false), bare)) {
            p.getInventory().clearContent();
            dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(body));
            p.setItemInHand(InteractionHand.OFF_HAND, shield.copy());
            dev.primordia.neoforge.form.OffHand.empty(p);
            helper.assertTrue(p.getOffhandItem().isEmpty() && p.getInventory().countItem(Items.SHIELD) == 1, "One arm or none: it goes into the inventory");
        }
        for (int i = 0; i < 36; i++) p.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
        p.setItemInHand(InteractionHand.OFF_HAND, shield.copy());
        dev.primordia.neoforge.form.OffHand.empty(p);
        helper.assertTrue(p.getOffhandItem().isEmpty() && helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p.getBoundingBox().inflate(4),
                e -> e.getItem().is(Items.SHIELD)).size() == 1, "With no room there, it drops");
        p.getInventory().clearContent();
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void handshakeFormsAndLeavingEndsATeam(GameTestHelper helper) {
        ServerPlayer a = playerNear(helper);
        ServerPlayer b = playerNear(helper);
        helper.assertFalse(a.getUUID().equals(b.getUUID()), "Mock players need their own ids");
        helper.assertFalse(dev.primordia.neoforge.team.Teams.isHandshake(a, b, InteractionHand.MAIN_HAND), "Standing, a click is not a handshake");
        a.setShiftKeyDown(true);
        b.setShiftKeyDown(true);
        a.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY); // new players may be handed starter items
        b.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.assertTrue(dev.primordia.neoforge.team.Teams.isHandshake(a, b, InteractionHand.MAIN_HAND),
                "Sneaking with an empty hand is a handshake: sneaking=" + a.isShiftKeyDown() + " hand=" + a.getMainHandItem());
        helper.assertFalse(dev.primordia.neoforge.team.Teams.isHandshake(a, b, InteractionHand.OFF_HAND), "Only the main hand counts");
        a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BONE));
        helper.assertFalse(dev.primordia.neoforge.team.Teams.isHandshake(a, b, InteractionHand.MAIN_HAND), "Not with something in hand");
        a.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        dev.primordia.neoforge.team.Teams.handshake(a, b);
        helper.assertFalse(dev.primordia.neoforge.team.Teams.allied(a, b), "An invite alone is not a team");
        dev.primordia.neoforge.team.Teams.handshake(b, a);
        try {
            helper.assertTrue(dev.primordia.neoforge.team.Teams.allied(a, b) && dev.primordia.neoforge.team.Teams.allied(b, a), "Answering forms the team");
            var info = dev.primordia.neoforge.team.Teams.info(a);
            helper.assertTrue(info.inTeam() && info.members().size() == 2 && info.members().get(0).self(), "Team screen lists both, you first: " + info);
            helper.assertTrue(info.maxSize() == 8, "Default team cap is 8");
            int n = 0;
            for (Skill s : List.of(Skill.HEALING, Skill.TAIL, Skill.LEADING, Skill.CARVING)) dev.primordia.neoforge.skill.Skills.set(b.server, b.getUUID(), s, 40 + 10 * n++);
            var mate = dev.primordia.neoforge.team.Teams.info(a).members().get(1);
            helper.assertTrue(mate.best().stream().map(l -> l.skill().id() + l.level()).toList().equals(List.of("carving70", "leading60", "tail50")) && mate.grown() == dev.primordia.neoforge.skill.Skills.of(b.server, b.getUUID()).growth().level(),
                    "A teammate sees the three best skills and no more: " + mate);
            var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            dev.primordia.neoforge.network.TeamInfoPayload.Member.STREAM_CODEC.encode(buf, mate);
            helper.assertTrue(dev.primordia.neoforge.network.TeamInfoPayload.Member.STREAM_CODEC.decode(buf).equals(mate) && !buf.isReadable(), "and is told so");
            // Creatures side with their owner's team.
            CreatureEntity c = starterFor(helper, a);
            helper.assertTrue(c.isAlliedTo(b), "A teammate's creature is an ally");
            helper.assertTrue(dev.primordia.neoforge.team.Teams.data(helper.getLevel().getServer()).isDirty(), "The team is saved with the world");
        } finally {
            dev.primordia.neoforge.team.Teams.leave(a);
        }
        helper.assertFalse(dev.primordia.neoforge.team.Teams.allied(a, b), "Leaving ends a team of two");
        helper.assertFalse(dev.primordia.neoforge.team.Teams.info(b).inTeam(), "The one left behind has no team");
        helper.succeed();
    }

    /** Kinship Charms in old saves load as gold nuggets now the item is gone. */
    @GameTest(template = "floor")
    public static void oldKinshipCharmsLoadAsGoldNuggets(GameTestHelper helper) {
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        tag.putString("id", "primordia:kinship_charm");
        tag.putInt("count", 1);
        ItemStack old = ItemStack.parseOptional(helper.getLevel().registryAccess(), tag);
        helper.assertTrue(old.is(Items.GOLD_NUGGET) && old.getCount() == 1, "An old charm loads as a gold nugget: " + old);
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void teammatesShareTheNest(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        ServerPlayer mate = playerNear(helper);
        ServerPlayer stranger = playerNear(helper);
        var nest = new dev.primordia.neoforge.entity.NestBlockEntity(BlockPos.ZERO, Primordia.NEST.get().defaultBlockState());
        nest.claim(owner);
        helper.assertFalse(nest.mayUse(mate), "Before teaming, someone else's Nest is closed");
        formTeam(owner, mate);
        try {
            helper.assertTrue(nest.mayUse(mate), "A teammate may use the Nest");
            helper.assertFalse(nest.mayUse(stranger), "A stranger may not");
        } finally {
            dev.primordia.neoforge.team.Teams.leave(owner);
        }
        helper.assertFalse(nest.mayUse(mate), "After leaving, the Nest is closed again");
        helper.succeed();
    }

    @GameTest(template = "floor", timeoutTicks = 100)
    public static void packDefendsATeammate(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        ServerPlayer mate = playerNear(helper);
        formTeam(owner, mate);
        CreatureEntity c = starterFor(helper, owner);
        Zombie z = helper.spawn(EntityType.ZOMBIE, new BlockPos(5, 1, 5));
        mate.setLastHurtByMob(z);
        helper.succeedWhen(() -> {
            helper.assertTrue(c.getTarget() == z, "The pack should go after whoever hurt a teammate, target=" + c.getTarget());
            dev.primordia.neoforge.team.Teams.leave(owner);
        });
    }

    // Vanilla scoreboard teams are shared by every mock player (they all have one name), so these run alone.
    @GameTest(template = "floor", batch = "team_scoreboard")
    public static void scoreboardModeMirrorsVanillaTeams(GameTestHelper helper) {
        ServerPlayer a = playerNear(helper);
        ServerPlayer b = playerNear(helper);
        var board = helper.getLevel().getScoreboard();
        var team = board.getPlayerTeam("primordia_test") != null ? board.getPlayerTeam("primordia_test") : board.addPlayerTeam("primordia_test");
        dev.primordia.neoforge.team.Teams.setScoreboardModeForTest(true);
        try {
            helper.assertFalse(dev.primordia.neoforge.team.Teams.allied(a, b), "No scoreboard team yet");
            board.addPlayerToTeam(a.getScoreboardName(), team);
            helper.assertTrue(dev.primordia.neoforge.team.Teams.allied(a, b), "Scoreboard teammates are allies in this mode");
            formTeam(a, b);
            helper.assertTrue(dev.primordia.neoforge.team.Teams.roster(helper.getLevel().getServer()).teamOf(a.getUUID()).isEmpty(),
                    "Offers don't form Primordia teams in scoreboard mode");
            dev.primordia.neoforge.team.Teams.setScoreboardModeForTest(false);
            helper.assertFalse(dev.primordia.neoforge.team.Teams.allied(a, b), "By default the scoreboard is ignored");
        } finally {
            dev.primordia.neoforge.team.Teams.setScoreboardModeForTest(null);
            board.removePlayerTeam(team);
        }
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void killCommandStillKills(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        CreatureEntity c = starterFor(helper, owner);
        c.hurt(helper.getLevel().damageSources().genericKill(), Float.MAX_VALUE);
        helper.assertTrue(!c.isAlive(), "/kill-style damage must not be stopped by the downed state");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void wildCreatureGetsDesignAndCanBeBefriended(GameTestHelper helper) {
        CreatureEntity wild = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        wild.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(wild.blockPosition()),
                net.minecraft.world.entity.MobSpawnType.NATURAL, null);
        helper.assertTrue(wild.genome().isPresent() && !wild.isTame(), "Wild creature should get a design");
        ServerPlayer player = playerNear(helper);
        dev.primordia.neoforge.form.Forms.set(player, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(player.getUUID()))); // creature credit needs a hatched player (0.16.3)
        Evolution.set(player, new EvolutionData(0, Set.of()));
        boolean meat = wild.diet().eatsMeat();
        // A mouthless design (random, now and then) can't be fed at all, which made this flaky: roll again until one can.
        for (int i = 0; i < 20 && wild.diet() == dev.primordia.core.progress.Diet.NONE; i++) {
            wild.discard();
            wild = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
            wild.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(wild.blockPosition()),
                    net.minecraft.world.entity.MobSpawnType.NATURAL, null);
        }
        // Offering food again while it's still eating does nothing and keeps the food.
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(meat ? Items.COOKED_BEEF : Items.APPLE, 2));
        wild.mobInteract(player, InteractionHand.MAIN_HAND);
        if (!wild.isTame()) {
            wild.mobInteract(player, InteractionHand.MAIN_HAND);
            helper.assertTrue(player.getMainHandItem().getCount() == 1, "Spamming food while it eats shouldn't use it up");
        }
        // The chance rises with each failed meal and is certain by the 13th, even for a snack it doesn't love.
        for (int i = 0; i < 14 && !wild.isTame(); i++) {
            wild.finishMeal();
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(meat ? Items.COOKED_BEEF : Items.APPLE));
            wild.mobInteract(player, InteractionHand.MAIN_HAND);
        }
        helper.assertTrue(wild.isOwnedBy(player), "Patient feeding should befriend within 14 meals");
        for (var part : wild.genome().get().parts())
            helper.assertTrue(Evolution.get(player).unlockedParts().contains(part.partId()), "Befriending should teach " + part.partId());
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void whistleCyclesOrders(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        CreatureEntity c = starterFor(helper, owner);
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Primordia.BONE_WHISTLE.get()));
        owner.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 3.5)));
        helper.setBlock(new BlockPos(3, 5, 3), net.minecraft.world.level.block.Blocks.AIR); // the test arena's barrier ceiling
        owner.setXRot(-90); // at the sky: pointing at the ground or a creature now holds or attacks (plan A1)
        owner.getMainHandItem().use(helper.getLevel(), owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(c.order() == dev.primordia.core.companion.Order.STAY && c.isOrderedToSit(), "Whistle should order stay: "
                + c.order() + " hold " + c.holdAt() + " target " + c.getTarget());
        owner.getCooldowns().removeCooldown(Primordia.BONE_WHISTLE.get());
        Primordia.BONE_WHISTLE.get().interactLivingEntity(owner.getMainHandItem(), owner, c, InteractionHand.MAIN_HAND);
        helper.assertTrue(c.order() == dev.primordia.core.companion.Order.HUNT && !c.isOrderedToSit(), "Then hunt");
        CompoundTag saved = new CompoundTag();
        c.saveWithoutId(saved);
        helper.assertTrue(dev.primordia.neoforge.entity.CreatureRecord.summary(saved).order().equals("hunt"), "Order should be saved");
        helper.succeed();
    }

    /** A body with the springiest legs jumps a couple of blocks at most, isn't hurt landing that, and is still hurt by a real fall. */
    @GameTest(template = "floor")
    public static void springyLegsLandTheirOwnJump(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        CreatureEntity c = starterFor(helper, owner);
        Genome g = c.genome().orElseThrow();
        for (int i = 0; i < 4; i++) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:leg_jumper").orElseThrow());
        c.setGenome(g);
        double parts = dev.primordia.core.part.StatCalculator.profile(g, PartDataLoader.INSTANCE).stats().jump();
        double jump = c.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.JUMP_STRENGTH);
        double most = dev.primordia.core.companion.CompanionRules.MAX_CREATURE_JUMP;
        helper.assertTrue(parts > most, "The parts should add up to more than the limit, not " + parts);
        helper.assertTrue(Math.abs(jump - most) < 1e-6, "Its jump should be held to " + most + ", not " + jump);
        c.setHealth(c.getMaxHealth());
        var fall = helper.getLevel().damageSources().fall();
        double up = dev.primordia.core.companion.CompanionRules.jumpHeight(jump, c.getGravity());
        helper.assertFalse(c.causeFallDamage((float) up + 1, 1, fall), "Landing its own jump a block lower shouldn't hurt");
        helper.assertTrue(c.getHealth() == c.getMaxHealth(), "It should be unhurt");
        helper.assertTrue(c.causeFallDamage(12, 1, fall), "A long fall still hurts");
        helper.succeed();
    }

    /** What a fall costs a player, as the game counts it once the mod has had its say. A new player can't be hurt yet, so it is asked and not tried. */
    private static double fallHurtsBy(ServerPlayer p, double blocks) {
        var fall = new net.neoforged.neoforge.event.entity.living.LivingFallEvent(p, (float) blocks, 1);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(fall);
        return (fall.getDistance() - p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.SAFE_FALL_DISTANCE)) * fall.getDamageMultiplier();
    }

    /** Your own body, small and large, with none to six of the springiest legs: landing its own jump a block lower is free, a real fall isn't. */
    @GameTest(template = "floor")
    public static void youLandYourOwnJump(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        Genome base = dev.primordia.neoforge.form.Forms.genome(p).orElseThrow();
        var jumper = PartDataLoader.INSTANCE.get("primordia:leg_jumper").orElseThrow();
        var jumpStrength = net.minecraft.world.entity.ai.attributes.Attributes.JUMP_STRENGTH;
        double highest = 0;
        for (double size : new double[]{0.5, 1, 2}) {
            Genome g = base.withParts(base.parts().stream().map(pl -> GenomeEdits.withScale(pl, pl.scale() * size)).toList());
            for (int legs = 0; legs <= 6; legs++) {
                if (legs > 0) g = GenomeEdits.addPart(g, jumper);
                dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(g));
                double jump = p.getAttributeValue(jumpStrength), up = dev.primordia.core.companion.CompanionRules.jumpHeight(jump, p.getGravity());
                highest = Math.max(highest, jump);
                String at = " (size " + size + ", " + legs + " more legs, jump " + jump + ")";
                helper.assertTrue(fallHurtsBy(p, up + 1) <= 0, "Landing its own jump a block lower shouldn't hurt" + at);
                helper.assertTrue(fallHurtsBy(p, up + 8) > 0, "A long fall still hurts" + at);
            }
        }
        helper.assertTrue(highest > 0.9, "The most legs should reach the highest jump, not " + highest);
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void abilitiesComeFromParts(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        CreatureEntity c = starterFor(helper, owner);
        helper.assertFalse(c.has(dev.primordia.core.companion.Abilities.GLIDE), "Starter can't glide");
        Genome g = GenomeEdits.addPart(c.genome().orElseThrow(), PartDataLoader.INSTANCE.get("primordia:wing_membrane").orElseThrow());
        g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:fin_tail").orElseThrow());
        c.setGenome(g);
        helper.assertTrue(c.has(dev.primordia.core.companion.Abilities.GLIDE) && c.has(dev.primordia.core.companion.Abilities.SWIM),
                "Wing and fin should give glide and swim");
        helper.assertFalse(c.causeFallDamage(20, 1, helper.getLevel().damageSources().fall()), "Gliders take no fall damage");
        var water = net.neoforged.neoforge.common.NeoForgeMod.WATER_TYPE.value();
        helper.assertTrue(c.canDrownInFluidType(water), "Fins alone don't keep it from drowning (docs/elements.md)");
        c.setGenome(GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:gill_slits").orElseThrow()));
        helper.assertFalse(c.canDrownInFluidType(water), "Gills do");
        helper.succeed();
    }

    /** Wild creatures come from Primordia's own spawner now: none in vanilla's lists, and cows and sheep are untouched. */
    @GameTest(template = "floor")
    public static void wildCreaturesLeftVanillaSpawning(GameTestHelper helper) {
        helper.assertTrue(Primordia.CREATURE.get().getCategory() == net.minecraft.world.entity.MobCategory.MISC,
                "Creatures must not share the passive-animal cap");
        var biomes = helper.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        for (var key : List.of(net.minecraft.world.level.biome.Biomes.PLAINS, net.minecraft.world.level.biome.Biomes.FOREST,
                net.minecraft.world.level.biome.Biomes.NETHER_WASTES)) {
            var settings = biomes.getHolderOrThrow(key).value().getMobSettings();
            for (var cat : net.minecraft.world.entity.MobCategory.values())
                helper.assertFalse(settings.getMobs(cat).unwrap().stream().anyMatch(d -> d.type == Primordia.CREATURE.get()),
                        "Vanilla still spawns creatures in " + key.location());
        }
        var plains = biomes.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS).value().getMobSettings()
                .getMobs(net.minecraft.world.entity.MobCategory.CREATURE).unwrap();
        helper.assertTrue(plains.stream().anyMatch(d -> d.type == net.minecraft.world.entity.EntityType.COW)
                && plains.stream().anyMatch(d -> d.type == net.minecraft.world.entity.EntityType.SHEEP), "Cows and sheep still spawn in plains");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void badlandsWildlifeCarriesNativeParts(GameTestHelper helper) {
        // Not every design uses a native part, but across many seeds the crusher mouth must show up.
        var level = helper.getLevel();
        boolean seen = false;
        for (long seed = 0; seed < 200 && !seen; seed++) {
            Genome g = dev.primordia.core.wild.WildDesigns.generate(new java.util.Random(seed),
                    List.of(PartDataLoader.INSTANCE.get("primordia:leg_stout").orElseThrow(),
                            PartDataLoader.INSTANCE.get("primordia:mouth_basic").orElseThrow()),
                    List.of(PartDataLoader.INSTANCE.get("primordia:mouth_crusher").orElseThrow()), PartDataLoader.INSTANCE);
            seen = g.parts().stream().anyMatch(p -> p.partId().equals("primordia:mouth_crusher"));
        }
        helper.assertTrue(seen && level != null, "Crusher mouth never appeared in badlands-style designs");
        helper.succeed();
    }

    // ---- playing as your creature ------------------------------------------------------------------------

    @GameTest(template = "floor")
    public static void hatchingTurnsYouIntoYourCreature(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        helper.assertFalse(dev.primordia.neoforge.form.Forms.isEvolved(p), "New players start as normal players");
        double vanillaHealth = p.getMaxHealth();
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        helper.assertTrue(dev.primordia.neoforge.form.Forms.isEvolved(p), "Hatching should give you a creature body");
        var profile = StatCalculator.profile(dev.primordia.neoforge.form.Forms.genome(p).orElseThrow(), PartDataLoader.INSTANCE);
        double expected = Math.max(8, Math.min(60, profile.stats().health()));
        helper.assertTrue(Math.abs(p.getMaxHealth() - expected) < 0.01, "Max health " + p.getMaxHealth() + " should be " + expected);
        double scale = p.getScale();
        helper.assertTrue(scale * 1.8 >= 0.5 - 1e-6 && scale * 1.8 <= 2.5 + 1e-6, "Body height out of limits: " + scale * 1.8);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.empty());
        helper.assertTrue(Math.abs(p.getMaxHealth() - vanillaHealth) < 0.01 && Math.abs(p.getScale() - 1) < 1e-6,
                "Devolving should restore vanilla stats");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void selfEditNeedsNestAndMouth(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        Evolution.set(p, new EvolutionData(500, PartDataLoader.INSTANCE.all().keySet()));
        Genome before = dev.primordia.neoforge.form.Forms.genome(p).orElseThrow();
        Genome withLeg = GenomeEdits.addPart(before, PartDataLoader.INSTANCE.get("primordia:leg_fast").orElseThrow());
        var far = SaveGenomePayload.applySelfEdit(p, withLeg);
        helper.assertFalse(far.ok(), "Editing away from a Nest must fail");
        helper.setBlock(new BlockPos(3, 1, 2), Primordia.NEST.get());
        var ok = SaveGenomePayload.applySelfEdit(p, withLeg);
        helper.assertTrue(ok.ok(), "Edit at the Nest should work: " + ok.message());
        int dna = Evolution.get(p).dna(); // an "Evolve" Daily Instinct may pay a little back
        helper.assertTrue(dna == 500 - ok.cost() || dna == 500 - ok.cost() + dev.primordia.core.progress.Instincts.INSTINCT_DNA, "DNA should be charged: " + dna);
        helper.assertTrue(dev.primordia.neoforge.form.Forms.abilities(p).contains("primordia:sprint"), "Fast legs should give sprint");
        Genome now = dev.primordia.neoforge.form.Forms.genome(p).orElseThrow();
        int mouth = -1;
        for (int i = 0; i < now.parts().size(); i++) if (now.parts().get(i).partId().startsWith("primordia:mouth")) mouth = i;
        var noMouth = SaveGenomePayload.applySelfEdit(p, GenomeEdits.removePart(now, mouth));
        helper.assertFalse(noMouth.ok(), "A body without a mouth must be refused");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void wrongFoodBarelyFeeds(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        Genome g = dev.primordia.neoforge.form.Forms.genome(p).orElseThrow();
        int mouth = -1;
        for (int i = 0; i < g.parts().size(); i++) if (g.parts().get(i).partId().equals("primordia:mouth_basic")) mouth = i;
        g = GenomeEdits.addPart(GenomeEdits.removePart(g, mouth), PartDataLoader.INSTANCE.get("primordia:mouth_grazer").orElseThrow());
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(g));
        Evolution.set(p, EvolutionData.STARTER.withDna(0));
        p.getFoodData().setFoodLevel(2);
        ItemStack steak = new ItemStack(Items.COOKED_BEEF);
        steak.finishUsingItem(helper.getLevel(), p);
        net.neoforged.neoforge.event.EventHooks.onItemUseFinish(p, new ItemStack(Items.COOKED_BEEF), 0, ItemStack.EMPTY);
        helper.assertTrue(p.getFoodData().getFoodLevel() == 2 + 8 - 6, "Herbivore eating steak should get 2 hunger, food is " + p.getFoodData().getFoodLevel());
        helper.assertTrue(Evolution.get(p).dna() == 0, "Wrong food earns no DNA");
        helper.assertTrue(p.hasEffect(net.minecraft.world.effect.MobEffects.CONFUSION), "Wrong food causes nausea");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void abilityKeysRespectPartsAndCooldown(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        helper.assertFalse(dev.primordia.neoforge.form.ActiveAbilities.use(p, 0), "Starter has no biting mouth, so no lunge");
        Genome g = GenomeEdits.addPart(dev.primordia.neoforge.form.Forms.genome(p).orElseThrow(),
                PartDataLoader.INSTANCE.get("primordia:spikes_back").orElseThrow());
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(g));
        helper.assertTrue(dev.primordia.neoforge.form.ActiveAbilities.use(p, 1), "Spikes should allow roar");
        helper.assertFalse(dev.primordia.neoforge.form.ActiveAbilities.use(p, 1), "Roar should be on cooldown");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void legsSetStepHeightAndClawsDig(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        Genome g = dev.primordia.neoforge.form.Forms.genome(p).orElseThrow();
        double expected = dev.primordia.core.companion.CompanionRules.stepHeight(dev.primordia.neoforge.form.Forms.worldLegReach(g));
        helper.assertTrue(Math.abs(p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT) - expected) < 1e-6,
                "Step height should come from the legs");
        // Make the legs long: every leg becomes a big strider leg.
        var strider = PartDataLoader.INSTANCE.get("primordia:leg_strider").orElseThrow();
        var parts = new java.util.ArrayList<>(g.parts());
        for (int i = 0; i < parts.size(); i++) {
            var pl = parts.get(i);
            if (PartDataLoader.INSTANCE.get(pl.partId()).map(d -> d.slot().is(dev.primordia.core.part.PartSlot.LEG)).orElse(false)) {
                parts.set(i, GenomeEdits.withScale(new dev.primordia.core.genome.PartPlacement("primordia:leg_strider", pl.seg(), pl.angleDeg(), pl.offset(), pl.scale(), pl.mirror()), 1.6));
            }
        }
        Genome tall = g.withParts(parts);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(tall));
        double tallStep = dev.primordia.core.companion.CompanionRules.stepHeight(dev.primordia.neoforge.form.Forms.worldLegReach(tall));
        helper.assertTrue(Math.abs(p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT) - tallStep) < 1e-6,
                "Step height should follow new legs");

        var dirt = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
        var pos = helper.absolutePos(new net.minecraft.core.BlockPos(1, 1, 1));
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
        float plain = p.getDigSpeed(dirt, pos);
        Genome clawed = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:arm_claw").orElseThrow());
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(clawed));
        float withClaws = p.getDigSpeed(dirt, pos);
        helper.assertTrue(withClaws > plain * 2.5f, "Claws should dig dirt much faster (" + plain + " -> " + withClaws + ")");
        helper.succeed();
    }

    @GameTest(template = "floor", timeoutTicks = 200)
    public static void downedPlayerIsRevivedByTeammate(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        ServerPlayer mate = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        formTeam(p, mate);
        // New players can't be hurt for their first 3 seconds, so wait that out.
        helper.runAfterDelay(70, () -> {
            try {
                p.hurt(helper.getLevel().damageSources().generic(), 1000);
                helper.assertTrue(p.isAlive() && dev.primordia.neoforge.form.Forms.isDowned(p), "With a teammate near, you should be downed, not dead");
                helper.assertFalse(p.hurt(helper.getLevel().damageSources().generic(), 5), "Downed players can't be hurt");
                mate.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
                var ev = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract(mate, InteractionHand.MAIN_HAND, p);
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(ev);
                helper.assertFalse(dev.primordia.neoforge.form.Forms.isDowned(p), "Teammate's food should revive");
                helper.succeed();
            } finally {
                dev.primordia.neoforge.team.Teams.leave(p);
            }
        });
    }

    /** 0.25.6: downed hands do nothing. What becomes of a team that is all down is in {@link DownedGameTests}. */
    @GameTest(template = "floor", timeoutTicks = 200)
    public static void downedHandsDoNothing(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        ServerPlayer mate = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        dev.primordia.neoforge.entity.NestBlock.hatch(mate);
        formTeam(p, mate);
        helper.runAfterDelay(70, () -> {
            try {
                p.hurt(helper.getLevel().damageSources().generic(), 1000);
                helper.assertTrue(dev.primordia.neoforge.form.Forms.isDowned(p), "Setup: the first player should be downed");
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
                var use = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem(p, InteractionHand.MAIN_HAND);
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(use);
                helper.assertTrue(use.isCanceled(), "A downed player can't use items");
                var swing = new net.neoforged.neoforge.event.entity.player.AttackEntityEvent(p, mate);
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(swing);
                helper.assertTrue(swing.isCanceled(), "A downed player can't attack");
                helper.succeed();
            } finally {
                dev.primordia.neoforge.team.Teams.leave(p);
            }
        });
    }

    /** 0.25.6: a giant takes no food, and one already in a pack (older saves) uses its parts' health, not a giant's. */
    @GameTest(template = "floor")
    public static void tamedGiantUsesPartHealth(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        CreatureEntity giant = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 1, 2));
        giant.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(giant.blockPosition()),
                net.minecraft.world.entity.MobSpawnType.NATURAL, null);
        giant.setRank(dev.primordia.core.progress.StageGoals.Rank.GIANT);
        helper.assertTrue(giant.getMaxHealth() >= dev.primordia.core.progress.GiantRules.HEALTH, "Setup: a wild giant has a giant's health");
        giant.tame(p);
        helper.assertTrue(giant.getMaxHealth() < dev.primordia.core.progress.GiantRules.HEALTH / 2,
                "A giant in a pack should not keep a giant's health (" + giant.getMaxHealth() + ")");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void packIsLimitedToThree(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        for (int i = 0; i < 3; i++) starterFor(helper, p);
        CreatureEntity wild = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 1, 2));
        wild.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(wild.blockPosition()),
                net.minecraft.world.entity.MobSpawnType.NATURAL, null);
        for (int i = 0; i < 10; i++) {
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(wild.diet().eatsMeat() ? Items.COOKED_BEEF : Items.APPLE));
            wild.mobInteract(p, InteractionHand.MAIN_HAND);
        }
        helper.assertFalse(wild.isTame(), "A fourth pack member must be refused");
        helper.succeed();
    }

    // ---- M5 ------------------------------------------------------------------------------------------------

    @GameTest(template = "floor")
    public static void thirtyPlusPartsAllObtainable(GameTestHelper helper) {
        var all = PartDataLoader.INSTANCE.all();
        helper.assertTrue(all.size() >= 30, "Expected 30+ parts, got " + all.size());
        var biomes = helper.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        for (var def : all.values()) {
            var r = def.unlock();
            if (def.id().contains(":kit_home_")) continue; // a home body is free in the editor's Body row (HomeBodies), never found
            helper.assertTrue(r.type() != UnlockRule.Type.NONE || !r.where().isEmpty(), def.id() + " can't be found anywhere"); // an apex part names its apex's biome
            if (r.type() == UnlockRule.Type.FOSSIL && !r.where().equals(UnlockRule.AT_DAWN) && !r.where().equals(UnlockRule.DEEP_DOWN)) {
                var tag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BIOME,
                        net.minecraft.resources.ResourceLocation.parse(r.where()));
                helper.assertTrue(biomes.getTag(tag).map(t -> t.size() > 0).orElse(false), def.id() + ": biome tag " + r.where() + " is empty");
            }
            if (def.slot().is(dev.primordia.core.part.PartSlot.MOUTH))
                helper.assertTrue(def.diet() != Diet.NONE, def.id() + " is a mouth without a diet");
        }
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void everyPartFitsOnABody(GameTestHelper helper) {
        var all = new GenomeValidator.PlayerContext(PartDataLoader.INSTANCE.all().keySet(), 100_000);
        Genome base = Presets.ALL.get("starter").apply(UUID.randomUUID());
        for (var def : PartDataLoader.INSTANCE.all().values()) {
            Genome g = GenomeEdits.addPart(base, def);
            var v = GenomeValidator.validate(base, g, PartDataLoader.INSTANCE, all);
            helper.assertTrue(v.isEmpty(), "Adding " + def.id() + " to the starter fails: " + v);
            var boxes = dev.primordia.core.anim.BodyMesher.build(g, PartDataLoader.INSTANCE,
                    new dev.primordia.core.anim.CreatureRig(g, PartDataLoader.INSTANCE),
                    new dev.primordia.core.anim.CreatureRig(g, PartDataLoader.INSTANCE).pose(0, dev.primordia.core.anim.CreatureRig.FLAT));
            helper.assertTrue(boxes.size() > 0, def.id() + " makes no geometry");
        }
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void speciesCardRecordsAndLoads(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Primordia.SPECIES_CARD.get(), 2));
        p.getMainHandItem().use(helper.getLevel(), p, InteractionHand.MAIN_HAND);
        ItemStack written = null;
        for (ItemStack s : p.getInventory().items) if (s.has(Primordia.CARD_GENOME.get())) written = s;
        helper.assertTrue(written != null, "Recording should give a written card");
        helper.assertTrue(written.get(Primordia.CARD_GENOME.get()).equals(dev.primordia.neoforge.form.Forms.genome(p).orElseThrow()),
                "The card should hold the player's body");
        helper.assertTrue(p.getMainHandItem().getCount() == 1, "One blank card should be used");
        // Round trip through save data.
        var tag = written.save(helper.getLevel().registryAccess());
        ItemStack loaded = ItemStack.parseOptional(helper.getLevel().registryAccess(), (CompoundTag) tag);
        helper.assertTrue(loaded.get(Primordia.CARD_GENOME.get()) != null, "Card design lost on save");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void evolvingKeepsSpecies(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        var form = dev.primordia.neoforge.form.Forms.get(p);
        helper.assertTrue(form.stage().equals("creature") && form.speciesId().isPresent() && form.founderGenome().isPresent(),
                "Hatching should set stage, species and founder: " + form);
        Genome g = GenomeEdits.addPart(form.genome().orElseThrow(), PartDataLoader.INSTANCE.get("primordia:leg_fast").orElseThrow());
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(g));
        var after = dev.primordia.neoforge.form.Forms.get(p);
        helper.assertTrue(after.speciesId().equals(form.speciesId()) && after.founderGenome().equals(form.founderGenome()),
                "Evolving must keep species and founder");
        CompoundTag nbt = new CompoundTag();
        var enc = dev.primordia.neoforge.form.PlayerForm.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, after).getOrThrow();
        var dec = dev.primordia.neoforge.form.PlayerForm.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, enc).getOrThrow();
        helper.assertTrue(dec.equals(after) && nbt.isEmpty(), "Player form must survive saving");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void packCreaturesDontAttackPlayersByDefault(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        ServerPlayer other = playerNear(helper);
        CreatureEntity c = starterFor(helper, owner);
        helper.assertFalse(c.canAttack(other), "Creature PvP is off by default");
        helper.succeed();
    }

    // ---- combat feel ----------------------------------------------------------------------------------------

    /** Hatch a player and give them extra parts by id. */
    private static ServerPlayer fighter(GameTestHelper helper, String... parts) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        Genome g = dev.primordia.neoforge.form.Forms.genome(p).orElseThrow();
        for (String id : parts) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get(id).orElseThrow());
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(g));
        dev.primordia.neoforge.form.ActiveAbilities.resetForTest(p);
        p.setYRot(0); // facing +z
        p.setXRot(0);
        return p;
    }

    @GameTest(template = "floor")
    public static void bodySizeSetsReachAndKnockback(GameTestHelper helper) {
        ServerPlayer p = fighter(helper);
        Genome g = dev.primordia.neoforge.form.Forms.genome(p).orElseThrow();
        double scale = dev.primordia.neoforge.form.Forms.scaleFor(g);
        var A = net.minecraft.world.entity.ai.attributes.Attributes.class;
        helper.assertTrue(Math.abs(p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE)
                - (3 + dev.primordia.core.companion.CombatRules.reachBonus(scale))) < 1e-6 && A != null, "Reach should follow body size");
        helper.assertTrue(Math.abs(p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE)
                - dev.primordia.core.companion.CombatRules.knockbackResistance(scale)) < 1e-6, "Knockback resistance should follow body size");
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.empty());
        helper.assertTrue(p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE) == 3.0,
                "Back to a normal player, reach is vanilla again");
        helper.assertTrue(Math.abs(p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT) - 0.6) < 1e-6,
                "Back to a normal player, step height is vanilla again");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void lungeBitesAZombieAndPushesIt(GameTestHelper helper) {
        ServerPlayer p = fighter(helper, "primordia:mouth_fangs");
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 4.5)));
        Zombie z = helper.spawn(EntityType.ZOMBIE, new net.minecraft.world.phys.Vec3(3.5, 1, 5.1));
        z.setNoAi(true);
        float before = z.getHealth();
        helper.assertTrue(dev.primordia.neoforge.form.ActiveAbilities.use(p, 0), "Fangs should allow lunge");
        helper.assertTrue(z.getHealth() < before, "A zombie right in front should be bitten at once");
        double expected = p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)
                * dev.primordia.core.companion.CombatRules.LUNGE_DAMAGE;
        helper.assertTrue(before - z.getHealth() > expected * 0.8, "Lunge should hit for about 1.75x attack (minus zombie armour)");
        helper.assertTrue(z.getDeltaMovement().z > 0, "The zombie should be knocked away from the player");
        helper.assertFalse(dev.primordia.neoforge.form.ActiveAbilities.isLunging(p), "A landed lunge ends");
        helper.assertTrue(dev.primordia.neoforge.form.ActiveAbilities.cooldownLeft(p, dev.primordia.core.companion.ActiveAbility.LUNGE)
                == dev.primordia.core.companion.ActiveAbility.LUNGE.cooldownTicks, "A hit costs the full cooldown");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void missedLungeCostsHalfTheCooldown(GameTestHelper helper) {
        ServerPlayer p = fighter(helper, "primordia:mouth_fangs");
        long now = helper.getLevel().getGameTime();
        helper.assertTrue(dev.primordia.neoforge.form.ActiveAbilities.use(p, 0), "Lunge fires");
        helper.assertTrue(dev.primordia.neoforge.form.ActiveAbilities.isLunging(p), "Nothing in reach: the lunge stays live");
        dev.primordia.neoforge.form.ActiveAbilities.tickLungeForTest(p, now + dev.primordia.core.companion.CombatRules.LUNGE_WINDOW_TICKS);
        helper.assertFalse(dev.primordia.neoforge.form.ActiveAbilities.isLunging(p), "The lunge ends after its window");
        int left = dev.primordia.neoforge.form.ActiveAbilities.cooldownLeft(p, dev.primordia.core.companion.ActiveAbility.LUNGE);
        helper.assertTrue(left < dev.primordia.core.companion.ActiveAbility.LUNGE.cooldownTicks * 0.75, "A miss refunds part of the cooldown, left " + left);
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void roarScaresMonstersButNotYourPack(GameTestHelper helper) {
        ServerPlayer p = fighter(helper, "primordia:spikes_back");
        Zombie z = helper.spawn(EntityType.ZOMBIE, new BlockPos(3, 1, 6));
        CreatureEntity pet = starterFor(helper, p);
        var creeper = helper.spawn(EntityType.CREEPER, new BlockPos(1, 1, 4));
        creeper.setSwellDir(1);
        helper.assertTrue(dev.primordia.neoforge.form.ActiveAbilities.use(p, 1), "Spikes allow roar");
        helper.assertTrue(z.hasEffect(net.minecraft.world.effect.MobEffects.WEAKNESS)
                && z.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN), "Roar weakens and slows monsters");
        helper.assertTrue(z.getDeltaMovement().z > 0, "Roar pushes monsters away");
        helper.assertTrue(creeper.getSwellDir() < 0, "Roar startles a creeper out of exploding");
        helper.assertFalse(pet.hasEffect(net.minecraft.world.effect.MobEffects.WEAKNESS), "Your own pack is never roared at");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void dashBurstsForwardAndDodges(GameTestHelper helper) {
        ServerPlayer p = fighter(helper, "primordia:leg_fast");
        p.setOnGround(true);
        helper.assertTrue(dev.primordia.neoforge.form.ActiveAbilities.use(p, 2), "Fast legs allow dash");
        helper.assertTrue(p.getDeltaMovement().z > 0.5, "Dash throws you forward, got " + p.getDeltaMovement());
        helper.assertTrue(dev.primordia.neoforge.form.Evade.isDodging(p), "Dash starts a dodge");
        Zombie z = helper.spawn(EntityType.ZOMBIE, new BlockPos(3, 1, 3));
        float hp = p.getHealth();
        p.hurt(p.damageSources().mobAttack(z), 4);
        helper.assertTrue(p.getHealth() == hp, "Hits during the dodge are ignored");
        helper.assertTrue(dev.primordia.neoforge.form.ActiveAbilities.use(p, 2), "Dash doesn't recharge");
        dev.primordia.neoforge.form.Evade.drainForTest(p, 5);
        helper.assertFalse(dev.primordia.neoforge.form.ActiveAbilities.use(p, 2), "Dash with no stamina left");
        helper.succeed();
    }

    // ---- stealth (padded feet) -----------------------------------------------------------------------------

    @GameTest(template = "floor")
    public static void stealthHidesAndShakesOffHunters(GameTestHelper helper) {
        ServerPlayer p = fighter(helper, "primordia:leg_padded");
        dev.primordia.neoforge.form.Stealth.resetForTest(p);
        helper.assertTrue(dev.primordia.neoforge.form.Forms.has(p, dev.primordia.core.companion.Abilities.STEALTH), "Padded feet grant stealth");
        Zombie near = helper.spawn(EntityType.ZOMBIE, new BlockPos(3, 1, 5));
        // Stay inside the arena so nothing wanders into a neighbouring test: a short sight range stands in for distance.
        Zombie far = helper.spawn(EntityType.ZOMBIE, new BlockPos(0, 1, 0));
        far.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE).setBaseValue(4);
        near.setTarget(p);
        far.setTarget(p);
        double before = p.getVisibilityPercent(far);
        dev.primordia.neoforge.form.Stealth.hideForTest(p);
        helper.assertTrue(dev.primordia.neoforge.form.Stealth.isHidden(p), "Crouching long enough hides you");
        double after = p.getVisibilityPercent(far);
        helper.assertTrue(after <= before * dev.primordia.core.companion.StealthRules.visibility(1, dev.primordia.core.companion.CombatRules.MAX_SCALE, 15, true) + 1e-6,
                "Hidden, mobs see you from much closer: " + before + " -> " + after);
        helper.assertTrue(far.getTarget() == null, "A far hunter loses track of a hidden player");
        helper.assertTrue(near.getTarget() == p, "A hunter right next to you still has you");
        near.discard();
        far.discard();
        dev.primordia.neoforge.form.Stealth.resetForTest(p);
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void stealthAmbushHitsHarderOnce(GameTestHelper helper) {
        ServerPlayer p = fighter(helper, "primordia:leg_padded");
        dev.primordia.neoforge.form.Stealth.resetForTest(p);
        var first = helper.spawn(EntityType.PIG, new BlockPos(3, 1, 5));
        var second = helper.spawn(EntityType.PIG, new BlockPos(4, 1, 5));
        dev.primordia.neoforge.form.Stealth.hideForTest(p);
        float hp1 = first.getHealth(), hp2 = second.getHealth();
        first.hurt(p.damageSources().playerAttack(p), 2);
        helper.assertFalse(dev.primordia.neoforge.form.Stealth.isHidden(p), "Striking reveals you");
        second.hurt(p.damageSources().playerAttack(p), 2);
        float ambush = hp1 - first.getHealth(), plain = hp2 - second.getHealth();
        double blow = 2 * (1 + dev.primordia.core.skill.SkillRules.PRACTISED); // as every blow of a body's own
        helper.assertTrue(Math.abs(ambush - blow * dev.primordia.core.companion.StealthRules.AMBUSH_MULTIPLIER) < 1e-3,
                "The first strike from hiding is an ambush, dealt " + ambush);
        helper.assertTrue(Math.abs(plain - blow) < 1e-3, "Only the first strike is an ambush, dealt " + plain);
        first.discard();
        second.discard();
        dev.primordia.neoforge.form.Stealth.resetForTest(p);
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void stealthNeedsPaddedFeetAndBreaksOnAbilities(GameTestHelper helper) {
        ServerPlayer plain = fighter(helper, "primordia:spikes_back");
        dev.primordia.neoforge.form.Stealth.resetForTest(plain);
        helper.assertFalse(dev.primordia.neoforge.form.Forms.has(plain, dev.primordia.core.companion.Abilities.STEALTH), "No padded feet, no stealth");
        ServerPlayer p = fighter(helper, "primordia:leg_padded", "primordia:spikes_back");
        dev.primordia.neoforge.form.Stealth.resetForTest(p);
        dev.primordia.neoforge.form.Stealth.hideForTest(p);
        helper.assertTrue(dev.primordia.neoforge.form.ActiveAbilities.use(p, 1), "Roar fires");
        helper.assertFalse(dev.primordia.neoforge.form.Stealth.isHidden(p), "Using an ability key reveals you");
        dev.primordia.neoforge.form.Stealth.resetForTest(p);
        helper.succeed();
    }

    // ---- Spit (ranged) --------------------------------------------------------------------------------------

    private static void aim(ServerPlayer p, net.minecraft.world.phys.Vec3 at) {
        p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at);
    }

    @GameTest(template = "floor")
    public static void spitNeedsAGlandAndHeatsIt(GameTestHelper helper) {
        ServerPlayer plain = fighter(helper);
        helper.assertFalse(dev.primordia.neoforge.form.ActiveAbilities.use(plain, 3), "No spit without a spitter mouth");
        ServerPlayer p = fighter(helper, "primordia:mouth_spitter");
        helper.assertTrue(dev.primordia.neoforge.form.ActiveAbilities.use(p, 3), "A spitter mouth allows spit");
        helper.assertFalse(dev.primordia.neoforge.form.ActiveAbilities.use(p, 3), "But not twice in one moment");
        helper.assertTrue(dev.primordia.neoforge.form.PlayerShots.strain(p).heat() > 0, "Spitting heats the gland");
        helper.assertTrue(dev.primordia.neoforge.form.PlayerShots.busy(p) && !dev.primordia.neoforge.form.ActiveAbilities.use(p, 0), "Just fired, it can't lunge");
        helper.assertFalse(helper.getLevel().getEntitiesOfClass(dev.primordia.neoforge.form.SpitGlob.class,
                p.getBoundingBox().inflate(4)).isEmpty(), "A glob is in the air");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void spitHitsAPigAtRangeAndSlowsIt(GameTestHelper helper) {
        ServerPlayer p = fighter(helper, "primordia:mouth_spitter");
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 0.5)));
        var pig = helper.spawn(EntityType.PIG, new net.minecraft.world.phys.Vec3(3.5, 1, 6.5));
        pig.setNoAi(true);
        float before = pig.getHealth();
        aim(p, pig.position().add(0, pig.getBbHeight() * 0.5, 0));
        helper.assertTrue(dev.primordia.neoforge.form.ActiveAbilities.use(p, 3), "Spit fires");
        helper.succeedWhen(() -> {
            helper.assertTrue(pig.getHealth() < before, "The pig six blocks off is hit");
            helper.assertTrue(before - pig.getHealth() >= dev.primordia.core.companion.FireRule.of(dev.primordia.core.companion.Shot.SPIT).hit(dev.primordia.core.companion.Shot.SPIT, 1) - 1e-3,
                    "Spit hits for at least its minimum");
            helper.assertTrue(pig.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN)
                    && pig.hasEffect(net.minecraft.world.effect.MobEffects.POISON), "Spit poisons and slows what it hits");
        });
    }

    @GameTest(template = "floor")
    public static void spitFliesPastYourOwnPack(GameTestHelper helper) {
        ServerPlayer p = fighter(helper, "primordia:mouth_spitter");
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 0.5)));
        CreatureEntity pet = starterFor(helper, p);
        pet.setNoAi(true);
        pet.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 3.5)));
        float before = pet.getHealth();
        aim(p, pet.position().add(0, pet.getBbHeight() * 0.5, 0));
        helper.assertTrue(dev.primordia.neoforge.form.ActiveAbilities.use(p, 3), "Spit fires");
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(pet.getHealth() == before, "Your own pack is never spat on");
            helper.succeed();
        });
    }

    @GameTest(template = "floor")
    public static void spitLightsATargetBlock(GameTestHelper helper) {
        ServerPlayer p = fighter(helper, "primordia:mouth_spitter");
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 0.5)));
        BlockPos target = new BlockPos(3, 2, 6);
        helper.setBlock(target, net.minecraft.world.level.block.Blocks.TARGET);
        aim(p, helper.absoluteVec(net.minecraft.world.phys.Vec3.atCenterOf(target)));
        helper.assertTrue(dev.primordia.neoforge.form.ActiveAbilities.use(p, 3), "Spit fires");
        helper.succeedWhen(() -> helper.assertTrue(helper.getBlockState(target)
                .getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWER) > 0, "A spat-on target block gives a signal"));
    }

    // ---- 0.12.0 no-frustration: readable wind-ups --------------------------------------------------------
    // Mock players count as creative and can't be hurt, so a still pig stands in for the target.

    private static CreatureEntity carnivoreNear(GameTestHelper helper) {
        clearArena(helper);
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 5));
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID()));
        return c;
    }

    private static net.minecraft.world.entity.animal.Pig dummyAt(GameTestHelper helper, int z) {
        var pig = helper.spawn(net.minecraft.world.entity.EntityType.PIG, new BlockPos(3, 1, z));
        pig.setNoAi(true);
        return pig;
    }

    @GameTest(template = "floor", batch = "windup", timeoutTicks = 200)
    public static void wildStrikesAreWoundUp(GameTestHelper helper) {
        CreatureEntity c = carnivoreNear(helper);
        var target = dummyAt(helper, 4);
        c.setTarget(target);
        float full = target.getHealth();
        int[] firstWindup = {-1};
        helper.onEachTick(() -> {
            if (c.isWindingUp() && firstWindup[0] < 0) firstWindup[0] = (int) helper.getTick();
            if (firstWindup[0] < 0) helper.assertTrue(target.getHealth() == full, "Hit with no wind-up first");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(firstWindup[0] >= 0, "Never wound up");
            helper.assertTrue(target.getHealth() < full, "Wound-up strike never landed");
            helper.assertTrue(helper.getTick() - firstWindup[0] >= dev.primordia.core.companion.CombatRules.WINDUP_TICKS,
                    "Struck before the wind-up finished");
        });
    }

    @GameTest(template = "floor", batch = "windup", timeoutTicks = 200)
    public static void steppingBackDodgesAWindup(GameTestHelper helper) {
        CreatureEntity c = carnivoreNear(helper);
        var target = dummyAt(helper, 4);
        c.setTarget(target);
        float full = target.getHealth();
        int[] dodgedAt = {-1};
        net.minecraft.world.phys.Vec3 hold = helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 5.5));
        helper.onEachTick(() -> {
            if (c.isWindingUp() && dodgedAt[0] < 0) {
                // Step well back the moment the tell shows; the creature is held still so it can't follow in time.
                target.teleportTo(target.getX(), target.getY(), target.getZ() - 3.5);
                dodgedAt[0] = (int) helper.getTick();
            }
            if (dodgedAt[0] >= 0) { c.teleportTo(hold.x, hold.y, hold.z); c.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO); }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(dodgedAt[0] >= 0, "Never wound up");
            helper.assertTrue(helper.getTick() >= dodgedAt[0] + dev.primordia.core.companion.CombatRules.WINDUP_TICKS + 2, "Waiting for the strike");
            helper.assertTrue(target.getHealth() == full, "The strike landed although the target stepped back");
        });
    }

    @GameTest(template = "floor", batch = "windup", timeoutTicks = 100)
    public static void tamedCreaturesStrikeAtOnce(GameTestHelper helper) {
        CreatureEntity c = carnivoreNear(helper);
        ServerPlayer owner = playerNear(helper);
        c.tame(owner);
        var target = dummyAt(helper, 4);
        c.setTarget(target);
        float full = target.getHealth();
        helper.succeedWhen(() -> {
            helper.assertTrue(!c.isWindingUp(), "A pack member wound up");
            helper.assertTrue(target.getHealth() < full, "No strike yet");
        });
    }

    // ---- deeper combat, step 1: tell, strike, recovery -------------------------------------------------

    @GameTest(template = "floor", batch = "windup", timeoutTicks = 200)
    public static void lateSidestepDodgesASnap(GameTestHelper helper) {
        CreatureEntity c = carnivoreNear(helper);
        var target = dummyAt(helper, 4);
        c.setTarget(target);
        float full = target.getHealth();
        int[] toldAt = {-1};
        boolean[] spent = new boolean[1];
        net.minecraft.world.phys.Vec3 hold = helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 5.5));
        helper.onEachTick(() -> {
            long now = helper.getTick();
            if (c.isWindingUp() && toldAt[0] < 0) toldAt[0] = (int) now;
            if (toldAt[0] >= 0) { c.teleportTo(hold.x, hold.y, hold.z); c.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO); }
            // A step to the side once its aim has locked: still within reach, but out of the bite's cone.
            if (toldAt[0] >= 0 && now == toldAt[0] + dev.primordia.core.companion.CombatRules.WINDUP_TICKS - 3) {
                target.teleportTo(target.getX() + 1.6, target.getY(), target.getZ());
                helper.assertTrue(c.inStrikeReach(target, dev.primordia.core.companion.CombatRules.WINDUP_REACH_GRACE),
                        "The sidestep should stay in reach, so only the cone makes it miss");
            }
            if (c.combatPhase() == dev.primordia.core.companion.MoveRules.Phase.RECOVERY) spent[0] = true;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(toldAt[0] >= 0, "Never wound up");
            helper.assertTrue(helper.getTick() >= toldAt[0] + dev.primordia.core.companion.CombatRules.WINDUP_TICKS + 4, "Waiting for the strike");
            helper.assertTrue(target.getHealth() == full, "The snap turned to follow a sidestep after its aim locked");
            helper.assertTrue(spent[0], "No recovery after the strike");
        });
    }

    @GameTest(template = "floor", batch = "windup", timeoutTicks = 200)
    public static void spentCreatureTakesExtraDamage(GameTestHelper helper) {
        CreatureEntity c = carnivoreNear(helper);
        var pig = dummyAt(helper, 4);
        var source = helper.getLevel().damageSources().mobAttack(pig);
        float[] idle = {-1}, open = {-1};
        helper.onEachTick(() -> {
            long now = helper.getTick();
            if (idle[0] < 0) {
                // Face the pig, so the plain hit lands on the front (the rear is soft).
                float face = (float) dev.primordia.core.companion.MoveRules.yawToward(pig.getX() - c.getX(), pig.getZ() - c.getZ());
                c.setYRot(face);
                c.setYBodyRot(face);
                float before = c.getHealth();
                c.hurt(source, 4);
                idle[0] = before - c.getHealth();
                c.setTarget(pig);
            } else if (open[0] < 0 && now > 25 && c.isOpen()) {
                float before = c.getHealth();
                c.hurt(source, 4);
                open[0] = before - c.getHealth();
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(idle[0] > 0, "The plain hit did nothing");
            helper.assertTrue(open[0] >= 0, "Never caught it spent");
            helper.assertTrue(open[0] >= idle[0] * 1.35, "A hit in the opening did " + open[0] + " against " + idle[0]);
        });
    }

    @GameTest(template = "floor", batch = "apexcharge", timeoutTicks = 400)
    public static void apexChargeIsToldAndAWallStunsIt(GameTestHelper helper) {
        clearArena(helper);
        CreatureEntity apex = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 0));
        apex.setGenome(dev.primordia.neoforge.progress.ApexDesigns.badlands(helper.getLevel()));
        apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
        apex.setNoAi(true); // no chasing into melee range while the charge recharges
        apex.setYRot(0);
        apex.setYBodyRot(0);
        var pig = dummyAt(helper, 6);
        apex.setTarget(pig);
        float full = pig.getHealth();
        int[] toldAt = {-1};
        boolean[] stunned = new boolean[1];
        helper.onEachTick(() -> {
            long now = helper.getTick();
            if (toldAt[0] < 0) apex.spendMoves(dev.primordia.core.companion.MoveRules.Kind.FURROW, dev.primordia.core.companion.MoveRules.Kind.DUST_KICK); // only the charge is left to it
            if (apex.isWindingUp() && toldAt[0] < 0) {
                toldAt[0] = (int) now;
                helper.assertTrue(apex.combatKind() == dev.primordia.core.companion.MoveRules.Kind.CHARGE, "The apex's tell isn't its charge but " + apex.combatKind());
                apex.setNoAi(false); // a mob without AI can't move at all; from here on the charge owns its body
            }
            // After the aim locks the pig steps well aside and a wall goes up where it stood.
            if (toldAt[0] >= 0 && now == toldAt[0] + dev.primordia.core.companion.MoveRules.Weight.SIGNATURE.tell(dev.primordia.core.companion.MoveRules.Tempo.BOSS) - 2) {
                // Somewhere to stand outside the arena: floor under it, air around it.
                helper.setBlock(new BlockPos(-5, 0, 6), net.minecraft.world.level.block.Blocks.STONE);
                for (int y = 1; y <= 2; y++) helper.setBlock(new BlockPos(-5, y, 6), net.minecraft.world.level.block.Blocks.AIR);
                var aside = helper.absoluteVec(new net.minecraft.world.phys.Vec3(-4.5, 1, 6.5)); // test space: the arena may be rotated
                pig.teleportTo(aside.x, aside.y, aside.z);
                for (int x = -2; x <= 8; x++) for (int y = 1; y <= 5; y++) helper.setBlock(new BlockPos(x, y, 6), net.minecraft.world.level.block.Blocks.STONE);
            }
            if (toldAt[0] >= 0 && now < toldAt[0] + 8) helper.assertTrue(pig.getHealth() == full, "Charged with no tell");
            if (apex.combatPhase() == dev.primordia.core.companion.MoveRules.Phase.STUNNED) {
                stunned[0] = true;
                helper.assertTrue(apex.isOpen(), "A stunned apex isn't open");
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(toldAt[0] >= 0, "Never wound up a charge");
            helper.assertTrue(stunned[0], "Ran into the wall without being stunned");
            helper.assertTrue(pig.getHealth() == full, "The charge hit the pig that stepped aside");
        });
    }

    // ---- 0.12.0 one hook per part ---------------------------------------------------------------------

    private static CreatureEntity withPart(GameTestHelper helper, String part, double seg, double angle, boolean mirror) {
        CreatureEntity c = carnivoreNear(helper);
        var g = c.genome().orElseThrow();
        var parts = new java.util.ArrayList<>(g.parts());
        parts.add(new dev.primordia.core.genome.PartPlacement(part, seg, angle, dev.primordia.core.anim.Vec3.ZERO, 1.0, mirror));
        c.setGenome(g.withParts(parts));
        c.setNoAi(true);
        c.setYRot(0);
        c.setYBodyRot(0);
        return c;
    }

    private static net.minecraft.world.entity.monster.Zombie zombieAt(GameTestHelper helper, double x, double z) {
        var zb = helper.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(0, 1, 0));
        zb.setNoAi(true);
        // Zombies burn in daylight even with no AI, and the test world's time of day differs from run to run: the burn
        // hurt the zombie (and its hurt cooldown ate the move under test) only when a test ran by day.
        zb.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, -1, 0, false, false));
        net.minecraft.world.phys.Vec3 at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(x, 1, z));
        zb.moveTo(at.x, at.y, at.z, 0, 0);
        return zb;
    }

    @GameTest(template = "floor", batch = "hooks")
    public static void quillsPrickMeleeAttackers(GameTestHelper helper) {
        CreatureEntity c = withPart(helper, "primordia:detail_quills", 0.5, 0, false);
        var zb = zombieAt(helper, 3.5, 4.3);
        float before = zb.getHealth();
        c.hurt(helper.getLevel().damageSources().mobAttack(zb), 1);
        helper.assertTrue(zb.getHealth() < before - 1, "Quills didn't prick: " + zb.getHealth()); // armour softens it a little
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "hooks")
    public static void tailClubSwipesOnlyBehind(GameTestHelper helper) {
        // A pack member's tail club still answers at once (it fights mobs, never players); wild ones slam after a tell.
        CreatureEntity c = withPart(helper, "primordia:detail_tail_club", 0.0, 0, false);
        c.tame(TestPlayers.mock(helper));
        net.minecraft.world.phys.Vec3 cp = c.position();
        var front = zombieAt(helper, cp.x - helper.absolutePos(BlockPos.ZERO).getX(), cp.z - helper.absolutePos(BlockPos.ZERO).getZ() + 1.5);
        float fBefore = front.getHealth();
        c.hurt(helper.getLevel().damageSources().mobAttack(front), 1);
        helper.assertTrue(front.getHealth() == fBefore, "Swiped an attacker in front");
        var back = zombieAt(helper, cp.x - helper.absolutePos(BlockPos.ZERO).getX(), cp.z - helper.absolutePos(BlockPos.ZERO).getZ() - 1.5);
        float bBefore = back.getHealth();
        c.invulnerableTime = 0;
        c.hurt(helper.getLevel().damageSources().mobAttack(back), 1);
        helper.assertTrue(back.getHealth() < bBefore, "No swipe from behind");
        helper.assertTrue(back.getDeltaMovement().z < 0, "Swipe didn't knock it away: " + back.getDeltaMovement());
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "hooks", timeoutTicks = 60)
    public static void aFullStaggerBarKnocksAnAlphaDown(GameTestHelper helper) {
        CreatureEntity alpha = withPart(helper, "primordia:body_plates", 0.5, 0, false);
        alpha.setRank(dev.primordia.core.progress.StageGoals.Rank.ALPHA);
        helper.assertTrue(alpha.staggers(), "An alpha has no stagger bar");
        net.minecraft.world.phys.Vec3 cp = alpha.position();
        var back = zombieAt(helper, cp.x - helper.absolutePos(BlockPos.ZERO).getX(), cp.z - helper.absolutePos(BlockPos.ZERO).getZ() - 1.5);
        int hits = 0;
        while (alpha.combatPhase() != dev.primordia.core.companion.MoveRules.Phase.STUNNED && hits < 40 && alpha.isAlive()) {
            alpha.invulnerableTime = 0;
            alpha.hurt(helper.getLevel().damageSources().mobAttack(back), 1);
            hits++;
        }
        helper.assertTrue(alpha.combatPhase() == dev.primordia.core.companion.MoveRules.Phase.STUNNED, "Never staggered after " + hits + " hits");
        helper.assertTrue(alpha.isOpen() && alpha.staggerFill() == 0, "Staggered but not open, or the bar didn't reset");
        helper.assertTrue(hits >= 3, "Staggered too easily (" + hits + " hits)");
        CreatureEntity plain = carnivoreNear(helper);
        plain.hurt(helper.getLevel().damageSources().mobAttack(back), 4);
        helper.assertTrue(!plain.staggers() && plain.staggerFill() == 0, "An ordinary creature has a stagger bar");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "hooks", timeoutTicks = 60)
    public static void platesGuardTheFrontAndTheRearIsSoft(GameTestHelper helper) {
        CreatureEntity c = withPart(helper, "primordia:body_plates", 0.5, 0, false);
        net.minecraft.world.phys.Vec3 cp = c.position();
        double rx = cp.x - helper.absolutePos(BlockPos.ZERO).getX(), rz = cp.z - helper.absolutePos(BlockPos.ZERO).getZ();
        var front = zombieAt(helper, rx, rz + 1.5);
        var back = zombieAt(helper, rx, rz - 1.5);
        float face = (float) dev.primordia.core.companion.MoveRules.yawToward(front.getX() - c.getX(), front.getZ() - c.getZ());
        c.setYRot(face);
        c.setYBodyRot(face);
        helper.assertTrue(c.fight().sides().front(), "Plates don't guard the front");
        float h0 = c.getHealth();
        c.hurt(helper.getLevel().damageSources().mobAttack(front), 6);
        float fromFront = h0 - c.getHealth();
        c.invulnerableTime = 0;
        float h1 = c.getHealth();
        c.hurt(helper.getLevel().damageSources().mobAttack(back), 6);
        float fromBack = h1 - c.getHealth();
        helper.assertTrue(fromFront > 0 && fromBack > fromFront * 1.5f, "Front took " + fromFront + ", rear " + fromBack);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "moves", timeoutTicks = 200)
    public static void tuskedCreatureGoresAfterATell(GameTestHelper helper) {
        // A body whose only part move is the tusks' (the hexapod's stout legs and crusher would stomp and crunch first).
        clearArena(helper);
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 0));
        var g = dev.primordia.neoforge.entity.Presets.ALL.get("biped").apply(java.util.UUID.randomUUID());
        var parts = new java.util.ArrayList<>(g.parts());
        parts.removeIf(pl -> pl.partId().startsWith("primordia:mouth_"));
        parts.add(new dev.primordia.core.genome.PartPlacement("primordia:mouth_tusks", 1.0, 0, dev.primordia.core.anim.Vec3.ZERO, 1.0, false));
        c.setGenome(g.withParts(parts));
        var pig = dummyAt(helper, 2);
        c.setTarget(pig);
        float full = pig.getHealth();
        boolean[] told = new boolean[1];
        helper.onEachTick(() -> {
            if (c.isWindingUp() && c.combatKind() == dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP) told[0] = true;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(c.fight().has(dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP), "Tusks gave no gore sweep");
            helper.assertTrue(told[0], "No gore sweep tell yet");
            helper.assertTrue(pig.getHealth() < full, "The sweep never landed");
        });
    }

    @GameTest(template = "floor", batch = "hooks", timeoutTicks = 100)
    public static void wildTailClubSlamsAfterATell(GameTestHelper helper) {
        CreatureEntity c = withPart(helper, "primordia:detail_tail_club", 0.0, 0, false);
        net.minecraft.world.phys.Vec3 cp = c.position();
        var back = zombieAt(helper, cp.x - helper.absolutePos(BlockPos.ZERO).getX(), cp.z - helper.absolutePos(BlockPos.ZERO).getZ() - 1.5);
        c.setTarget(back);
        float before = back.getHealth();
        c.hurt(helper.getLevel().damageSources().mobAttack(back), 1);
        helper.assertTrue(back.getHealth() == before, "A wild tail club swiped with no tell");
        helper.assertTrue(c.isWindingUp() && c.combatKind() == dev.primordia.core.companion.MoveRules.Kind.TAIL_SLAM, "No tail slam tell");
        long told = helper.getTick();
        helper.succeedWhen(() -> {
            helper.assertTrue(back.getHealth() < before, "The slam never landed");
            helper.assertTrue(helper.getTick() - told >= dev.primordia.core.companion.MoveRules.Weight.HEAVY.tell(dev.primordia.core.companion.MoveRules.Tempo.WILD) - 1, "Slammed before the tell ended");
            helper.assertTrue(c.rearExposed(), "Its rear isn't soft after the slam");
        });
    }

    @GameTest(template = "floor", batch = "hooks", timeoutTicks = 120)
    public static void jumperLegsPounce(GameTestHelper helper) {
        CreatureEntity c = withPart(helper, "primordia:leg_jumper", 0.5, 90, true);
        c.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 0.5)));
        var target = dummyAt(helper, 6);
        c.setNoAi(false);
        c.setTarget(target);
        boolean[] crouched = new boolean[1];
        helper.onEachTick(() -> { if (c.isWindingUp()) crouched[0] = true; });
        helper.succeedWhen(() -> {
            helper.assertTrue(crouched[0], "No crouch before the pounce");
            helper.assertTrue(c.getDeltaMovement().y > 0.2 && c.getDeltaMovement().horizontalDistance() > 0.2, "Not leaping");
        });
    }

    // ---- allies in the fight (combat-allies-reputation plan, release 1) ---------------------------------

    @GameTest(template = "floor", batch = "allies", timeoutTicks = 40)
    public static void pointingTheWhistleSendsThePack(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 1, 1));
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID()));
        c.tame(owner);
        c.setOrder(dev.primordia.core.companion.Order.STAY);
        var pig = dummyAt(helper, 6);
        helper.assertTrue(dev.primordia.neoforge.entity.PackCommands.attack(owner, pig) == 1, "The pack didn't take the attack order");
        helper.assertTrue(c.getTarget() == pig && c.order() == dev.primordia.core.companion.Order.FOLLOW, "Not after the pointed target");
        BlockPos spot = helper.absolutePos(new BlockPos(5, 0, 1));
        dev.primordia.neoforge.entity.PackCommands.hold(owner, spot);
        helper.assertTrue(c.holdAt() != null && c.getTarget() == null, "Not holding the pointed ground");
        helper.assertTrue(dev.primordia.neoforge.entity.PackCommands.recall(owner) && c.holdAt() == null, "Whistling at the sky didn't call it back");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "allies")
    public static void pointingTheWhistleNeverTurnsThePackOnPlayers(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        ServerPlayer other = TestPlayers.mock(helper);
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 1, 1));
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID()));
        c.tame(owner);
        helper.assertTrue(dev.primordia.neoforge.entity.PackCommands.attack(owner, other) == 0 && c.getTarget() == null,
                "The pack went for a player with creature PvP off");
        helper.succeed();
    }

    /** A pack creature with {@code part} at (3.5, 1, 3.5) facing north, hunting {@code target}. */
    private static CreatureEntity allyWith(GameTestHelper helper, String part, net.minecraft.world.entity.LivingEntity target) {
        ServerPlayer owner = TestPlayers.mock(helper);
        owner.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 1, 6.5))); // in the arena, or the ally teleports off to it
        CreatureEntity a = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        a.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID()));
        var g = a.genome().orElseThrow();
        var parts = new java.util.ArrayList<>(g.parts());
        parts.add(new dev.primordia.core.genome.PartPlacement(part, 1.0, 30, dev.primordia.core.anim.Vec3.ZERO, 1.0, true));
        a.setGenome(g.withParts(parts));
        a.tame(owner);
        var ap = helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 3.5));
        a.moveTo(ap.x, ap.y, ap.z, 180, 0);
        a.setTarget(target);
        return a;
    }

    @GameTest(template = "floor", batch = "allies", timeoutTicks = 200)
    public static void pincerAllyPinsAndThePinnedCantTurn(GameTestHelper helper) {
        clearArena(helper);
        CreatureEntity wild = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 1));
        wild.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("crawler").apply(java.util.UUID.randomUUID()));
        wild.setNoAi(true);
        // A slug: the ally's bites would kill it before the pin wears off (an invulnerable one can't be attacked at all).
        wild.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(500);
        wild.setHealth(500);
        var wp = helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 1.8));
        wild.moveTo(wp.x, wp.y, wp.z, 0, 0);
        CreatureEntity a = allyWith(helper, "primordia:arm_pincer", wild);
        helper.assertTrue(a.signature() == dev.primordia.core.companion.SignatureMoves.Signature.PIN, "Pincers don't give Pin: " + a.signature());
        float[] yaw = {Float.NaN};
        helper.onEachTick(() -> {
            if (!wild.isPinned()) return;
            if (Float.isNaN(yaw[0])) { yaw[0] = wild.getYRot(); wild.setNoAi(false); } // free its AI once held
            else helper.assertTrue(Math.abs(wild.getYRot() - yaw[0]) < 0.01f, "A pinned creature turned");
            wild.setTarget(a);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(!Float.isNaN(yaw[0]), "Never pinned");
            helper.assertTrue(!wild.isPinned(), "Still pinned (ally " + a.combatKind() + "/" + a.combatPhase() + ")");
        });
    }

    @GameTest(template = "floor", batch = "allies", timeoutTicks = 100)
    public static void shellAllyStandsGuardAndDrawsTheTarget(GameTestHelper helper) {
        clearArena(helper);
        CreatureEntity wild = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 0));
        wild.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("crawler").apply(java.util.UUID.randomUUID()));
        var pig = dummyAt(helper, 6);
        wild.setTarget(pig);
        CreatureEntity a = allyWith(helper, "primordia:body_shell", wild);
        helper.assertTrue(a.signature() == dev.primordia.core.companion.SignatureMoves.Signature.STAND_GUARD, "A shell doesn't give Stand guard: " + a.signature());
        helper.succeedWhen(() -> helper.assertTrue(wild.getTarget() == a, "The guard didn't draw its target: ally "
                + a.combatKind() + "/" + a.combatPhase() + " ready " + a.signatureReady() + " d " + String.format("%.1f", a.distanceTo(wild))
                + " target " + (a.getTarget() == wild) + "; wild after " + wild.getTarget()));
    }

    @GameTest(template = "floor", batch = "allies", timeoutTicks = 160)
    public static void neverMoreThanTwoTellsOnOnePlayer(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 3.5)));
        List<CreatureEntity> crowd = new java.util.ArrayList<>();
        int[][] at = {{1, 1}, {5, 1}, {1, 5}, {5, 5}};
        for (int[] xz : at) {
            CreatureEntity w = helper.spawn(Primordia.CREATURE.get(), new BlockPos(xz[0], 1, xz[1]));
            w.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID()));
            w.setTarget(p);
            crowd.add(w);
        }
        int[] tells = {0};
        helper.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            long on = crowd.stream().filter(w -> w.attackingTarget() == p).count();
            helper.assertTrue(on <= dev.primordia.core.companion.SignatureMoves.ATTACK_SLOTS, on + " creatures winding up on one player");
            tells[0] = (int) Math.max(tells[0], on);
            crowd.forEach(w -> { if (w.getTarget() != p) w.setTarget(p); });
        });
        helper.runAtTickTime(150, () -> {
            helper.assertTrue(tells[0] >= 1, "Nobody attacked at all");
            helper.succeed();
        });
    }

    // ---- bond and standing (combat-allies-reputation plan, release 2) -----------------------------------

    @GameTest(template = "floor", batch = "bondstanding", timeoutTicks = 380)
    public static void loyalAllyStandsOverASoloPlayerOnceADay(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID())));
        dev.primordia.neoforge.entity.BondFights.resetStandOver(p);
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 1, 1));
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID()));
        c.tame(p);
        c.bond.add(dev.primordia.core.companion.Bond.Tier.LOYAL.from);
        helper.assertTrue(dev.primordia.neoforge.entity.BondFights.standOver(p).isPresent(), "No Loyal ally to stand over its owner: tier "
                + c.bond.tier() + " d " + c.distanceTo(p) + " members " + dev.primordia.neoforge.entity.PackCommands.members(p).size());
        dev.primordia.neoforge.entity.BondFights.resetStandOver(p);
        long[] downedAt = {-1};
        helper.runAtTickTime(70, () -> { // a fresh player can't be hurt for its first 3 s
            boolean hurt = p.hurt(helper.getLevel().damageSources().generic(), 1000);
            helper.assertTrue(p.isAlive() && dev.primordia.neoforge.form.Forms.isDowned(p), "A Loyal ally didn't stand over its solo owner: hurt "
                    + hurt + " alive " + p.isAlive() + " hp " + p.getHealth());
            downedAt[0] = helper.getTick();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(downedAt[0] >= 0 && !dev.primordia.neoforge.form.Forms.isDowned(p) && p.isAlive(), "Not back up yet");
            helper.assertTrue(helper.getTick() - downedAt[0] >= dev.primordia.core.companion.BondPerks.STAND_OVER_REVIVE_TICKS - 1, "Got up too early");
            helper.assertTrue(dev.primordia.neoforge.entity.BondFights.standOver(p).isEmpty(), "It could stand over you twice in one day");
        });
    }

    @GameTest(template = "floor", batch = "bondstanding")
    public static void aWaryAllyDoesNotStandOver(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.BondFights.resetStandOver(p);
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 1, 1));
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID()));
        c.tame(p);
        c.bond.add(dev.primordia.core.companion.Bond.Tier.TRUSTED.from);
        helper.assertTrue(dev.primordia.neoforge.entity.BondFights.standOver(p).isEmpty(), "Only Loyal allies stand over you");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "bondstanding")
    public static void callBringsTwoAlliedCreaturesOnceADay(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        var g = dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID());
        List<CreatureEntity> herd = new java.util.ArrayList<>();
        for (int i = 0; i < 3; i++) {
            CreatureEntity w = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1 + 2 * i, 1, 1));
            w.setGenome(g);
            herd.add(w);
        }
        String sp = dev.primordia.neoforge.social.Social.species(herd.get(0));
        dev.primordia.neoforge.faction.Relations.changeStanding(p, sp, 80);
        dev.primordia.neoforge.social.Social.callForHelp(p);
        helper.assertTrue(herd.stream().filter(CreatureEntity::isHelping).count() == 2, "Allied species should send two: "
                + herd.stream().filter(CreatureEntity::isHelping).count());
        herd.forEach(w -> w.helpFight(p, -1)); // let them go, then call again the same day
        dev.primordia.neoforge.social.Social.callForHelp(p);
        helper.succeedWhen(() -> helper.assertTrue(herd.stream().noneMatch(CreatureEntity::isHelping), "They came twice in one day"));
    }

    @GameTest(template = "floor", batch = "bondstanding")
    public static void defendingAHerdRaisesStandingTwiceADay(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        CreatureEntity w = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 1, 1));
        w.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("crawler").apply(java.util.UUID.randomUUID()));
        w.setNoAi(true);
        String sp = dev.primordia.neoforge.social.Social.species(w);
        int before = dev.primordia.neoforge.faction.Relations.standing(p, sp);
        for (int i = 0; i < 3; i++) {
            var zb = zombieAt(helper, 5.5, 5.5);
            zb.setTarget(w);
            zb.hurt(helper.getLevel().damageSources().playerAttack(p), 1000);
        }
        int after = dev.primordia.neoforge.faction.Relations.standing(p, sp);
        helper.assertTrue(after - before == 2 * dev.primordia.core.social.Reputation.DEFEND, "Defending should pay twice a day: " + before + " -> " + after);
        helper.succeed();
    }

    // ---- your heavy move (combat-allies-reputation plan, release 3) -------------------------------------

    /** An evolved player with {@code part} added to the starter body, at (3.5, 1, 3.5) facing south (+z). */
    private static ServerPlayer heavyPlayer(GameTestHelper helper, String part, double seg) {
        ServerPlayer p = playerNear(helper);
        var g = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID());
        var parts = new java.util.ArrayList<>(g.parts());
        parts.add(new dev.primordia.core.genome.PartPlacement(part, seg, 0, dev.primordia.core.anim.Vec3.ZERO, 1.0, false));
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(g.withParts(parts)));
        dev.primordia.neoforge.form.PlayerHeavy.resetForTest(p);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 3.5));
        p.moveTo(at.x, at.y, at.z, 0, 0);
        return p;
    }

    private static net.minecraft.world.entity.animal.Pig pigAt(GameTestHelper helper, double x, double z) {
        var pig = helper.spawn(net.minecraft.world.entity.EntityType.PIG, new BlockPos(0, 1, 0));
        pig.setNoAi(true);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(x, 1, z));
        pig.moveTo(at.x, at.y, at.z, 0, 0);
        return pig;
    }

    @GameTest(template = "floor", batch = "heavy")
    public static void heavyGoreSweepHitsInFrontNotBehind(GameTestHelper helper) {
        ServerPlayer p = heavyPlayer(helper, "primordia:mouth_tusks", 1.0);
        helper.assertTrue(dev.primordia.neoforge.form.PlayerHeavy.moveFor(p) == dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP,
                "Tusks don't give the gore sweep: " + dev.primordia.neoforge.form.PlayerHeavy.moveFor(p));
        var front = pigAt(helper, 3.5, 5.0);
        var back = pigAt(helper, 3.5, 2.0);
        float f = front.getHealth(), b = back.getHealth();
        long now = helper.getLevel().getGameTime();
        helper.assertTrue(dev.primordia.neoforge.form.PlayerHeavy.use(p), "Heavy didn't start");
        dev.primordia.neoforge.form.PlayerHeavy.tick(p, now + 1);
        helper.assertTrue(front.getHealth() == f, "Struck before the wind-up ended");
        p.setYRot(180); // turning after the press doesn't move the strike: the aim is locked
        dev.primordia.neoforge.form.PlayerHeavy.tick(p, now + dev.primordia.core.companion.HeavyMoves.WINDUP_TICKS);
        helper.assertTrue(front.getHealth() < f, "The gore sweep missed what was in front");
        helper.assertTrue(back.getHealth() == b, "The gore sweep hit behind");
        helper.assertFalse(dev.primordia.neoforge.form.PlayerHeavy.use(p), "Heavy is ready again at once");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "heavy")
    public static void heavyTailSlamHitsBehind(GameTestHelper helper) {
        ServerPlayer p = heavyPlayer(helper, "primordia:detail_tail_club", 0.0);
        var back = zombieAt(helper, 3.5, 2.2);
        helper.assertTrue(dev.primordia.neoforge.form.PlayerHeavy.moveFor(p) == dev.primordia.core.companion.MoveRules.Kind.TAIL_SLAM,
                "A tail club with a foe behind should slam: " + dev.primordia.neoforge.form.PlayerHeavy.moveFor(p));
        float b = back.getHealth();
        long now = helper.getLevel().getGameTime();
        helper.assertTrue(dev.primordia.neoforge.form.PlayerHeavy.use(p), "Heavy didn't start");
        dev.primordia.neoforge.form.PlayerHeavy.tick(p, now + dev.primordia.core.companion.HeavyMoves.WINDUP_TICKS);
        helper.assertTrue(back.getHealth() < b, "The tail slam missed what was behind");
        helper.succeed();
    }

    /** A move's damage to a fresh pig in front, in times the player's attack, after one strike. */
    private static double struckOnce(GameTestHelper helper, ServerPlayer p, net.minecraft.world.entity.animal.Pig pig) {
        pig.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(200);
        pig.setHealth(200);
        pig.invulnerableTime = 0;
        dev.primordia.neoforge.form.PlayerHeavy.resetForTest(p);
        long now = helper.getLevel().getGameTime();
        helper.assertTrue(dev.primordia.neoforge.form.PlayerHeavy.use(p), "Heavy didn't start");
        dev.primordia.neoforge.form.PlayerHeavy.tick(p, now + dev.primordia.core.companion.HeavyMoves.WINDUP_TICKS);
        return share(p, pig);
    }

    private static double share(ServerPlayer p, net.minecraft.world.entity.animal.Pig pig) {
        return (200 - pig.getHealth()) / p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
    }

    /** One claw swipes once and a pair twice, ten ticks apart (docs/move-power.md). */
    @GameTest(template = "floor", batch = "heavy")
    public static void oneClawSwipesOnceAndAPairTwice(GameTestHelper helper) {
        ServerPlayer p = heavyPlayer(helper, "primordia:arm_claw", 0.7);
        var pig = pigAt(helper, 3.5, 5.0);
        double one = struckOnce(helper, p, pig), swipe = 0.55 * (1 + dev.primordia.core.skill.SkillRules.PRACTISED); // as every blow of a body's own
        helper.assertTrue(Math.abs(one - swipe) < 0.01, "One claw did " + one);
        int gap = dev.primordia.core.companion.MoveRules.SWIPE_GAP_TICKS, windup = dev.primordia.core.companion.HeavyMoves.WINDUP_TICKS;
        long first = helper.getLevel().getGameTime();
        helper.runAfterDelay(gap, () -> {
            dev.primordia.neoforge.form.PlayerHeavy.tick(p, first + windup + gap);
            helper.assertTrue(share(p, pig) == one, "One claw swiped again: " + share(p, pig));
            var g = dev.primordia.neoforge.form.Forms.genome(p).orElseThrow();
            dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(g.withParts(g.parts().stream().map(x -> !x.partId().equals("primordia:arm_claw") ? x
                    : new dev.primordia.core.genome.PartPlacement(x.partId(), x.seg(), 90, x.offset(), x.scale(), true)).toList())));
            double start = struckOnce(helper, p, pig);
            long again = helper.getLevel().getGameTime();
            helper.assertTrue(Math.abs(start - swipe) < 0.01, "The first of two did " + start);
            dev.primordia.neoforge.form.PlayerHeavy.tick(p, again + windup + gap - 1);
            helper.assertTrue(share(p, pig) == start, "The second came too soon");
            helper.runAfterDelay(gap, () -> {
                dev.primordia.neoforge.form.PlayerHeavy.tick(p, again + windup + gap);
                helper.assertTrue(Math.abs(share(p, pig) - 2 * swipe) < 0.02, "Both did " + share(p, pig));
                dev.primordia.neoforge.form.PlayerHeavy.tick(p, again + windup + 2 * gap);
                helper.assertTrue(Math.abs(share(p, pig) - 2 * swipe) < 0.02, "A pair swiped three times");
                helper.succeed();
            });
        });
    }

    /** A tier III part hits a fifth harder and recharges in 128 ticks. */
    @GameTest(template = "floor", batch = "heavy")
    public static void aBetterPartMakesABetterHeavy(GameTestHelper helper) {
        var pig = pigAt(helper, 3.5, 5.0);
        ServerPlayer p = heavyPlayer(helper, "primordia:mouth_tusks", 1.0);
        double plain = struckOnce(helper, p, pig);
        int rest = dev.primordia.neoforge.form.PlayerHeavy.cooldownLeft(p);
        helper.assertTrue(rest == 160, "Tier I recharges in " + rest);
        var g = dev.primordia.neoforge.form.Forms.genome(p).orElseThrow();
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(g.withParts(g.parts().stream().map(x -> !x.partId().equals("primordia:mouth_tusks") ? x
                : new dev.primordia.core.genome.PartPlacement("primordia:mouth_tusks_3", x.seg(), x.angleDeg(), x.offset(), x.scale(), x.mirror())).toList())));
        double better = struckOnce(helper, p, pig);
        rest = dev.primordia.neoforge.form.PlayerHeavy.cooldownLeft(p);
        helper.assertTrue(rest == 128, "Tier III recharges in " + rest);
        helper.assertTrue(Math.abs(better / plain - 1.2) < 0.01, "Tier III hit " + better / plain + " times as hard");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "heavy")
    public static void aPlainBodyHasNoHeavy(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("crawler").apply(p.getUUID())));
        dev.primordia.neoforge.form.PlayerHeavy.resetForTest(p);
        helper.assertTrue(dev.primordia.neoforge.form.PlayerHeavy.moveFor(p) == null && !dev.primordia.neoforge.form.PlayerHeavy.use(p),
                "A body with no heavy part made a heavy move");
        helper.succeed();
    }

    // ---- calling lost companions back (Cobblemon audit) -------------------------------------------------

    /** A companion that lost its owner goes into their Nest storage (Dec 2026: "go back to the nest if they get lost"). */
    @GameTest(template = "floor", batch = "recall")
    public static void lostCompanionGoesHomeToTheNest(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID()));
        c.tame(p);
        helper.assertTrue(dev.primordia.neoforge.entity.LostCompanions.mayBeLost(c, p), "A following companion beside its owner can be lost");
        var storage = dev.primordia.neoforge.nest.CreatureStorage.get(p.server);
        int before = storage.size(p.getUUID());
        p.setData(Primordia.HOME, java.util.List.of(net.minecraft.core.GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(new BlockPos(1, 1, 1)))));
        helper.assertTrue(dev.primordia.neoforge.entity.LostCompanions.goHome(c, p), "The lost companion found nowhere to go");
        helper.assertTrue(c.isRemoved() && storage.size(p.getUUID()) == before + 1, "It should have gone into Nest storage");
        storage.take(p.getUUID(), c.getUUID());
        p.setData(Primordia.HOME, java.util.List.of());
        helper.succeed();
    }

    /** With no Nest to go to, a lost companion finds its owner instead. */
    @GameTest(template = "floor", batch = "recall")
    public static void lostCompanionWithNoNestFindsItsOwner(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        p.setData(Primordia.HOME, java.util.List.of());
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID()));
        c.tame(p);
        c.setNoAi(true);
        c.teleportTo(p.getX() + 6, p.getY(), p.getZ() + 6);
        helper.assertTrue(dev.primordia.neoforge.entity.LostCompanions.goHome(c, p), "It found no way back");
        helper.assertTrue(!c.isRemoved() && c.distanceTo(p) < 4, "It should be beside its owner: " + c.distanceTo(p));
        c.discard();
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "recall", timeoutTicks = 400)
    public static void whistleCallsAFarCompanionBack(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.clock.WorldClock.cooldowns().clearKind("companion_recall");
        CreatureEntity far = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        far.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID()));
        far.tame(p);
        CreatureEntity stays = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        stays.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID()));
        stays.tame(p);
        stays.setOrder(dev.primordia.core.companion.Order.STAY);
        double away = dev.primordia.neoforge.progress.BoneWhistleItem.RANGE + 16;
        // Both spots must be loaded, entity-ticking chunks, or the moved companions drop out of the loaded-entity
        // search. Chunks load on worker threads, so how many ticks that takes depends on the machine (it was a fixed
        // 5-tick wait, which a slow CI runner sometimes missed): wait until both are entity-ticking, then move the
        // companions and whistle. AI is off so neither companion walks or follows on its own meanwhile.
        net.minecraft.server.level.ServerLevel level = helper.getLevel();
        var held = new java.util.ArrayList<net.minecraft.world.level.ChunkPos>();
        var spots = new java.util.ArrayList<BlockPos>();
        for (double x : new double[] {p.getX() + away, p.getX() - away}) {
            BlockPos at = BlockPos.containing(x, p.getY(), p.getZ());
            spots.add(at);
            var c = new net.minecraft.world.level.ChunkPos(at);
            if (level.setChunkForced(c.x, c.z, true)) held.add(c);
        }
        far.setNoAi(true);
        stays.setNoAi(true);
        helper.startSequence()
                .thenWaitUntil(() -> {
                    for (BlockPos at : spots) helper.assertTrue(level.isPositionEntityTicking(at), "Waiting for the far chunks to load");
                })
                .thenExecute(() -> {
                    far.teleportTo(p.getX() + away, p.getY(), p.getZ());
                    stays.teleportTo(p.getX() - away, p.getY(), p.getZ());
                })
                .thenExecuteAfter(1, () -> {
                    int n = dev.primordia.neoforge.entity.CompanionRecall.recall(p);
                    for (var c : held) level.setChunkForced(c.x, c.z, false);
                    helper.assertTrue(n == 1, "Only the travelling companion should be called: " + n);
                    helper.assertTrue(far.distanceTo(p) < 6, "The far companion didn't come back: " + far.distanceTo(p));
                    helper.assertTrue(Math.hypot(stays.getX() - p.getX(), stays.getZ() - p.getZ()) > away - 3, "A staying companion was moved");
                    helper.assertTrue(dev.primordia.neoforge.entity.CompanionRecall.recall(p) < 0, "The long whistle should rest between uses");
                    far.discard();
                    stays.discard();
                })
                .thenSucceed();
    }

    @GameTest(template = "floor", batch = "recall")
    public static void savedCompanionsTravelOnlyWhenFollowing(GameTestHelper helper) {
        var follow = new net.minecraft.nbt.CompoundTag();
        follow.putString("Order", "follow");
        var hunt = new net.minecraft.nbt.CompoundTag();
        hunt.putString("Order", "hunt");
        var stay = new net.minecraft.nbt.CompoundTag();
        stay.putString("Order", "stay");
        var working = new net.minecraft.nbt.CompoundTag();
        working.putString("Order", "follow");
        working.putString("Job", "builder");
        helper.assertTrue(dev.primordia.neoforge.entity.CompanionRecall.travels(follow) && dev.primordia.neoforge.entity.CompanionRecall.travels(hunt),
                "Following and hunting companions are called back");
        helper.assertTrue(!dev.primordia.neoforge.entity.CompanionRecall.travels(stay) && !dev.primordia.neoforge.entity.CompanionRecall.travels(working),
                "Staying and working companions keep their place");
        helper.succeed();
    }

    // ---- creatures use their parts' moves (CreatureTactics) --------------------------------------------

    /** A wild creature with {@code part}, standing at (3.5, y, 0.5), AI on, hunting a pig at z. */
    private static CreatureEntity hunterWith(GameTestHelper helper, String part, double seg, double angle, boolean mirror, int pigZ) {
        CreatureEntity c = withPart(helper, part, seg, angle, mirror);
        c.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 0.5)));
        c.setNoAi(false);
        c.setTarget(dummyAt(helper, pigZ));
        return c;
    }

    @GameTest(template = "floor", batch = "moves", timeoutTicks = 120)
    public static void wildSpitterSpitsAfterATell(GameTestHelper helper) {
        CreatureEntity c = hunterWith(helper, "primordia:mouth_spitter", 1.0, 0, false, 6);
        boolean[] tell = new boolean[1];
        helper.onEachTick(() -> {
            if (c.isWindingUp()) tell[0] = true;
            if (!helper.getLevel().getEntitiesOfClass(dev.primordia.neoforge.form.SpitGlob.class, c.getBoundingBox().inflate(16)).isEmpty())
                helper.assertTrue(tell[0], "Spat with no wind-up first");
        });
        helper.succeedWhen(() -> helper.assertTrue(
                !helper.getLevel().getEntitiesOfClass(dev.primordia.neoforge.form.SpitGlob.class, c.getBoundingBox().inflate(16)).isEmpty(), "No spit yet"));
    }

    @GameTest(template = "floor", batch = "moves", timeoutTicks = 120)
    public static void hurtCreatureRoars(GameTestHelper helper) {
        CreatureEntity c = hunterWith(helper, "primordia:spikes_back", 0.5, 0, false, 4);
        c.setHealth(c.getMaxHealth() * 0.3f);
        var pig = (net.minecraft.world.entity.LivingEntity) c.getTarget();
        helper.succeedWhen(() -> helper.assertTrue(pig.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN), "No roar yet"));
    }

    @GameTest(template = "floor", batch = "moves", timeoutTicks = 80)
    public static void badlyHurtSprinterBolts(GameTestHelper helper) {
        CreatureEntity c = hunterWith(helper, "primordia:leg_fast", 0.5, 90, true, 3);
        c.setHealth(c.getMaxHealth() * 0.2f);
        boolean[] dodged = new boolean[1];
        helper.onEachTick(() -> { if (c.isDodging()) dodged[0] = true; });
        helper.succeedWhen(() -> {
            helper.assertTrue(dodged[0], "No dash");
            helper.assertTrue(c.getTarget() == null, "Still fighting after bolting");
        });
    }

    @GameTest(template = "floor", batch = "moves", timeoutTicks = 60)
    public static void stealthyHunterFadesWhileStalking(GameTestHelper helper) {
        CreatureEntity c = hunterWith(helper, "primordia:leg_padded", 0.5, 90, true, 12);
        // Stalking a pig: it creeps in crouched and stays in view, so a watching player sees the stalk (onboarding
        // step 4). Against a player it still vanishes.
        helper.succeedWhen(() -> helper.assertTrue(c.isShiftKeyDown() && !c.hasEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY),
                "Not stalking in view"));
    }

    @GameTest(template = "floor", batch = "moves", timeoutTicks = 100)
    public static void stalkerStaysSeenOnceRevealed(GameTestHelper helper) {
        CreatureEntity c = hunterWith(helper, "primordia:leg_padded", 0.5, 90, true, 12);
        // No goals, so its target can't be dropped or swapped; its moves (stealth included) still tick.
        c.setNoAi(true);
        var prey = (net.minecraft.world.entity.LivingEntity) c.getTarget();
        // Hit from afar: it shows itself, and stays shown when the hurt wears off (it used to fade again after 2 s,
        // so a hurt alpha backing off or fleeing vanished mid-fight).
        helper.runAtTickTime(10, () -> {
            helper.assertTrue(c.isShiftKeyDown(), "Not stalking before the hit");
            c.hurt(helper.getLevel().damageSources().mobAttack(prey), 1);
        });
        helper.runAtTickTime(80, () -> {
            helper.assertTrue(c.getTarget() == prey, "Lost its target");
            helper.assertTrue(!c.isShiftKeyDown(), "Faded again mid-fight");
            helper.succeed();
        });
    }

    // Its own batch (other move tests' blocks next door could hide the drop) and its target kept set (a target goal
    // stopping can clear it): both made it flaky in 0.16.7 runs.
    @GameTest(template = "floor", batch = "moves_glide", timeoutTicks = 200)
    public static void wingedHunterGlidesOffALedge(GameTestHelper helper) {
        clearArena(helper);
        // A 3 by 3, three-high ledge in one corner (a take-off needs a 3-block drop ahead) with the hunter on its
        // inner corner, right at the edge, so the ledge's own top doesn't hide the prey. The prey stands in the far
        // corner, inside the arena: out at z=12 the sight line crossed the test's barrier wall, so the hunter never
        // saw it. The test's barrier roof also hid the drop while take-off read the heightmap. AI stays off so the
        // melee goal can't walk it off the ledge first; tactics still run in the ability tick.
        for (int x = 0; x <= 2; x++) for (int z = 0; z <= 2; z++) for (int y = 1; y <= 3; y++)
            helper.setBlock(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.STONE);
        CreatureEntity c = withPart(helper, "primordia:wing_membrane", 0.6, 90, true);
        c.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 4, 2.5)));
        c.setOnGround(true); // with AI off it never moves, so nothing else would mark it standing on the ledge
        var prey = pigAt(helper, 6.5, 6.5);
        c.setTarget(prey);
        boolean[] glided = new boolean[1];
        helper.onEachTick(() -> {
            if (c.isGliding()) glided[0] = true;
            if (c.getTarget() == null) c.setTarget(prey); // a target goal stopping can clear it; this test is about the glide
        });
        helper.succeedWhen(() -> helper.assertTrue(glided[0], "Never took off (sees " + c.getSensing().hasLineOfSight(prey)
                + ", d " + String.format("%.1f", c.distanceTo(prey)) + ", drop " + String.format("%.1f", c.getY() - prey.getY()) + ")"));
    }

    // ---- 0.8.0 social path ---------------------------------------------------------------------------------

    private static CreatureEntity wildNear(GameTestHelper helper) {
        clearArena(helper);
        CreatureEntity wild = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 5));
        wild.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(wild.blockPosition()),
                net.minecraft.world.entity.MobSpawnType.NATURAL, null);
        wild.setNoAi(true);
        return wild;
    }

    private static ServerPlayer socialPlayer(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        dev.primordia.neoforge.social.Social.setStance(p, true);
        return p;
    }

    /** Onboarding step 2: an empty-handed right-click on a calm wild creature turns on stance and opens the Impress. */
    @GameTest(template = "floor", batch = "social0")
    public static void rightClickGreets(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        CreatureEntity wild = wildNear(helper);
        helper.assertFalse(dev.primordia.neoforge.social.Social.inStance(p), "Starts in combat stance");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        var result = wild.mobInteract(p, net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.assertTrue(result.consumesAction(), "The click is used: " + result);
        helper.assertTrue(dev.primordia.neoforge.social.Social.inStance(p), "Greeting turns on social stance");
        helper.assertTrue(wild.impress().isWith(p) && wild.impress().wish().isPresent(), "Greeting opens the Impress");
        helper.assertTrue(wild.getLastHurtByMob() == null, "Greeting does no harm");
        helper.succeed();
    }

    /** A creature already set on you is not greeted, and stance stays as it was. */
    @GameTest(template = "floor", batch = "social0")
    public static void angryCreatureIsNotGreeted(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        CreatureEntity wild = wildNear(helper);
        wild.setTarget(p);
        wild.mobInteract(p, net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.assertFalse(wild.impress().active(), "No encounter with an angry creature");
        helper.assertFalse(dev.primordia.neoforge.social.Social.inStance(p), "Stance unchanged");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "social0", timeoutTicks = 1200)
    public static void impressingWithRightDisplaysBefriends(GameTestHelper helper) {
        ServerPlayer p = socialPlayer(helper);
        CreatureEntity wild = wildNear(helper);
        int dnaBefore = Evolution.get(p).dna();
        var taste = dev.primordia.neoforge.social.ImpressEncounter.taste(wild);
        helper.onEachTick(() -> {
            var enc = wild.impress();
            if (!enc.active() || enc.wish().isEmpty()) return;
            var wish = enc.wish().get();
            if (wish.isFood()) {
                ItemStack food = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(taste.food())));
                enc.giveFood(wild, p, food);
            } else {
                enc.answer(wild, p, wish.display().get(), taste.power());
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(wild.isOwnedBy(p), "Not befriended yet: active=" + wild.impress().active() + " rapport=" + wild.impress().rapport()
                    + " stance=" + dev.primordia.neoforge.social.Social.inStance(p) + " evolved=" + dev.primordia.neoforge.form.Forms.isEvolved(p)
                    + " dist=" + p.distanceTo(wild) + " alive=" + wild.isAlive() + " tame=" + wild.isTame() + " owner=" + wild.getOwnerUUID());
            int expected = 3 * dev.primordia.core.progress.DnaRewards.kill(wild.getMaxHealth(), false, true);
            int gained = Evolution.get(p).dna() - dnaBefore;
            helper.assertTrue(gained >= expected, "Expected at least " + expected + " DNA, got " + gained);
            helper.assertTrue(dev.primordia.neoforge.faction.Relations.standing(p, wild.genome().get().id().toString()) == dev.primordia.core.social.Reputation.BEFRIEND,
                    "Befriending should raise reputation");
        });
    }

    /** It looks you over first, then shows a mood; the right answer brings it closer, a wrong one sends it back and makes it shy, and keeping low settles it. */
    @GameTest(template = "floor", batch = "social0", timeoutTicks = 900)
    public static void aWildCreatureShowsMoodsAndComesCloser(GameTestHelper helper) {
        ServerPlayer p = socialPlayer(helper);
        CreatureEntity wild = wildNear(helper);
        java.util.Set<dev.primordia.core.anim.BodyTalk> seen = java.util.EnumSet.noneOf(dev.primordia.core.anim.BodyTalk.class);
        boolean[] wronged = {false}, settled = {false};
        int[] before = {0};
        helper.onEachTick(() -> {
            var enc = wild.impress();
            if (!enc.active()) return;
            seen.add(wild.talk());
            helper.assertTrue(wild.talk() == enc.mood(), "The body shows the mood: " + wild.talk() + ", " + enc.mood());
            if (enc.mood() == dev.primordia.core.anim.BodyTalk.WATCH) {
                helper.assertTrue(wild.wishIcon().isEmpty(), "It asks for nothing yet");
                enc.answer(wild, p, dev.primordia.core.social.Display.values()[(enc.wish().get().display().orElse(dev.primordia.core.social.Display.CALL).ordinal() + 1) % 4], 3);
                helper.assertTrue(enc.misses() == 0, "Nothing is wrong before it has asked");
            } else if (enc.mood() == dev.primordia.core.anim.BodyTalk.HUNGRY) {
                enc.giveFood(wild, p, new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(dev.primordia.neoforge.social.ImpressEncounter.taste(wild).food()))));
            } else if (!wronged[0] && enc.mood().answer().isPresent()) {
                int slips = enc.misses(); // one for each mood it showed and nobody answered
                enc.answer(wild, p, dev.primordia.core.social.Display.values()[(enc.mood().answer().get().ordinal() + 1) % 4], 3);
                helper.assertTrue(enc.misses() == slips + 1, "A wrong answer is a miss");
                wronged[0] = true;
            } else if (wronged[0] && enc.mood() == dev.primordia.core.anim.BodyTalk.SHY && !settled[0]) {
                if (!p.isShiftKeyDown()) {
                    helper.assertTrue(enc.wish().isEmpty(), "A shy one wishes for nothing but quiet");
                    before[0] = enc.misses();
                    p.setShiftKeyDown(true);
                }
            } else if (p.isShiftKeyDown()) {
                helper.assertTrue(enc.misses() < before[0], "Quiet makes up for a slip");
                settled[0] = true;
                p.setShiftKeyDown(false);
            } else if (settled[0] && enc.mood().answer().isPresent()) {
                int was = enc.rapport();
                var mood = enc.mood();
                enc.answer(wild, p, mood.answer().get(), 1);
                helper.assertTrue(!enc.active() || enc.rapport() > was && wild.talk() == dev.primordia.core.anim.BodyTalk.NONE, "The right answer helps, and it stops asking");
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(wild.isOwnedBy(p), "Not won yet: " + wild.impress().mood() + ", rapport " + wild.impress().rapport() + ", misses " + wild.impress().misses() + ", seen " + seen);
            helper.assertTrue(seen.contains(dev.primordia.core.anim.BodyTalk.WATCH) && seen.contains(dev.primordia.core.anim.BodyTalk.SHY), "It watched and was shy: " + seen);
            helper.assertTrue(wild.talk() == dev.primordia.core.anim.BodyTalk.TOUCH, "It touches heads with you: " + wild.talk());
            helper.assertTrue(!wild.givenName().isEmpty(), "It has a name of its own");
            helper.assertTrue(dev.primordia.neoforge.network.NameFriendPayload.name(p, wild, "Pip") && wild.givenName().equals("Pip"), "Which you may change now");
            ServerPlayer other = TestPlayers.mock(helper);
            helper.assertFalse(dev.primordia.neoforge.network.NameFriendPayload.name(other, wild, "Mine"), "And nobody else");
        });
    }

    /** An alpha stops halfway for as long as you carry nothing its kind eats, then eats the plainest you have, and takes twice the answers in all. Food by hand wins nothing. */
    @GameTest(template = "floor", batch = "social0", timeoutTicks = 2400)
    public static void anAlphaMustBeFed(GameTestHelper helper) {
        ServerPlayer p = socialPlayer(helper);
        CreatureEntity wild = wildNear(helper);
        wild.setRank(dev.primordia.core.progress.StageGoals.Rank.ALPHA);
        var diet = wild.diet();
        ItemStack plain = new ItemStack(diet.eatsMeat() ? net.minecraft.world.item.Items.ROTTEN_FLESH : net.minecraft.world.item.Items.MELON_SLICE, 3);
        ItemStack fine = new ItemStack(diet.eatsMeat() ? net.minecraft.world.item.Items.COOKED_BEEF : net.minecraft.world.item.Items.GOLDEN_CARROT, 3);
        helper.assertTrue(wild.isFood(plain) && wild.isFood(fine), "It eats both");
        int goal = dev.primordia.core.social.SocialRules.goal(true);
        int[] hungry = {0}, answers = {0};
        dev.primordia.core.anim.BodyTalk[] last = {null};
        helper.onEachTick(() -> {
            var enc = wild.impress();
            if (!enc.active()) return;
            if (enc.asksToEat()) {
                helper.assertTrue(enc.rapport() == goal / 2 && wild.wishIcon().isEmpty(), "Hungry halfway, and it doesn't say for what: " + enc.rapport());
                if (hungry[0]++ == 200) { // longer than any mood lasts
                    helper.assertTrue(enc.misses() == 0, "Which is no slip of yours");
                    enc.answer(wild, p, dev.primordia.core.social.Display.CALL, 3);
                    helper.assertTrue(enc.misses() == 0, "Nor is a call meanwhile");
                    p.getInventory().setItem(20, fine);
                    p.getInventory().setItem(30, plain);
                }
            } else if (enc.mood() == dev.primordia.core.anim.BodyTalk.SHY) {
                p.setShiftKeyDown(true);
            } else {
                p.setShiftKeyDown(false);
                if (enc.mood() != last[0] && enc.mood().answer().isPresent()) {
                    enc.answer(wild, p, enc.mood().answer().get(), 1);
                    answers[0]++;
                }
            }
            last[0] = enc.mood();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(wild.isOwnedBy(p), "Not won yet: " + wild.impress().mood() + ", rapport " + wild.impress().rapport() + ", answers " + answers[0] + ", hungry for " + hungry[0]);
            helper.assertTrue(hungry[0] > 200 && plain.getCount() == 2 && fine.getCount() == 3, "It ate one, the plainest: " + plain + " " + fine);
        });
    }

    /** By hand an alpha takes nothing outside of that, and never says what it eats. */
    @GameTest(template = "floor", batch = "social0")
    public static void anAlphaIsNotWonWithFoodAlone(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        CreatureEntity wild = wildNear(helper);
        wild.setRank(dev.primordia.core.progress.StageGoals.Rank.ALPHA);
        ItemStack loved = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(dev.primordia.neoforge.social.ImpressEncounter.taste(wild).food())), 64);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, loved);
        for (int i = 0; i < 30; i++) wild.mobInteract(p, net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.assertTrue(!wild.isTame() && loved.getCount() == 64, "It took " + (64 - loved.getCount()));
        helper.succeed();
    }

    /** Three of a herd round you: one takes an interest, the one you look at, and stays the one. The others keep behind it. */
    @GameTest(template = "floor", batch = "social4", timeoutTicks = 400)
    public static void oneAtATimeAndTheOthersHangBack(GameTestHelper helper) {
        PackFightGameTests.quietField(helper, 14); // level all round: off the plot's edge they drop into whatever an earlier test left there, and can't step back
        ServerPlayer p = socialPlayer(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1, 1, 1))); // a corner, so that there is room to step back in
        var body = Presets.ALL.get("starter").apply(java.util.UUID.randomUUID());
        java.util.List<CreatureEntity> all = new java.util.ArrayList<>();
        for (BlockPos at : new BlockPos[]{new BlockPos(3, 1, 3), new BlockPos(4, 1, 0), new BlockPos(0, 1, 4)}) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), at);
            c.setGenome(body);
            c.setNoAi(true);
            all.add(c);
        }
        CreatureEntity looked = all.get(0);
        p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, looked.getBoundingBox().getCenter());
        int[] ticks = {0};
        helper.onEachTick(() -> {
            long with = all.stream().filter(c -> c.impress().active()).count();
            if (ticks[0] < 0 || with == 0 && ticks[0] == 0) return;
            helper.assertTrue(with == 1 && looked.impress().active(), "Only the one you look at, " + with + " after " + ticks[0]);
            if (ticks[0]++ == 0) all.subList(1, 3).forEach(c -> c.setNoAi(false));
            looked.impress().forTestsMood(looked, dev.primordia.core.anim.BodyTalk.SHY); // it asks for nothing, so nothing ends it
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(ticks[0] > 80, "For a while: " + ticks[0]);
            for (CreatureEntity o : all.subList(1, 3)) helper.assertTrue(o.distanceTo(p) > looked.distanceTo(p) + 1, "Behind it: " + o.distanceTo(p) + " and " + looked.distanceTo(p));
            for (CreatureEntity o : all.subList(1, 3)) helper.assertTrue(o.talk() == dev.primordia.core.anim.BodyTalk.ASIDE || !o.getNavigation().isDone(), "Lying down, or on its way: " + o.talk());
            helper.assertTrue(all.subList(1, 3).stream().anyMatch(o -> o.talk() == dev.primordia.core.anim.BodyTalk.ASIDE), "One lies down");
            helper.assertTrue(dev.primordia.neoforge.social.Social.wooed(p).orElse(null) == looked, "The one");
            ticks[0] = -1;
            CreatureEntity other = all.get(1);
            helper.assertTrue(dev.primordia.neoforge.social.Social.greet(p, other) && other.impress().isWith(p) && !looked.impress().active(), "Greeting another turns to that one");
        });
    }

    /** Once it trusts you it comes to touch heads, and then steps back so that you see it, still facing you. */
    @GameTest(template = "floor", batch = "social1", timeoutTicks = 500)
    public static void aNewFriendTouchesHeadsAndStepsBack(GameTestHelper helper) {
        ServerPlayer p = socialPlayer(helper);
        CreatureEntity wild = wildNear(helper);
        wild.setGenome(Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()));
        wild.setNoAi(false);
        double[] nearest = {99}, after = {0};
        long[] won = {0};
        helper.onEachTick(() -> {
            var enc = wild.impress();
            if (enc.active()) {
                enc.forTestsMood(wild, dev.primordia.core.anim.BodyTalk.PLAYFUL);
                enc.answer(wild, p, dev.primordia.core.social.Display.DANCE, 6);
            }
            if (!wild.isTame()) return;
            if (won[0]++ == 0) p.moveTo(wild.position().add(0, 0, -2 - (wild.getBbWidth() + p.getBbWidth()) / 2));
            double gap = wild.distanceTo(p) - (wild.getBbWidth() + p.getBbWidth()) / 2;
            if (won[0] < dev.primordia.core.anim.BodyTalk.TOUCH_TICKS) nearest[0] = Math.min(nearest[0], gap);
            if (won[0] == dev.primordia.core.anim.BodyTalk.TOUCH_TICKS + 32) after[0] = gap;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(after[0] > 0, "Not there yet: " + won[0]);
            helper.assertTrue(nearest[0] < 0.6, "It touches heads: " + nearest[0]);
            helper.assertTrue(after[0] > 1.4, "And is far enough off to be seen when the naming opens: " + after[0]);
        });
    }

    /** With its own legs: it keeps its distance at first, comes nearer once it likes you, and draws back from a wrong answer. */
    @GameTest(template = "floor", batch = "social1", timeoutTicks = 500)
    public static void aWildCreatureStepsCloserAndBacksOff(GameTestHelper helper) {
        ServerPlayer p = socialPlayer(helper);
        CreatureEntity wild = wildNear(helper);
        wild.setNoAi(false);
        double[] at = new double[3];
        int[] step = {0};
        helper.onEachTick(() -> {
            var enc = wild.impress();
            if (!enc.active()) return;
            if (step[0] == 0) {
                p.moveTo(wild.position().add(0, 0, -5 - (wild.getBbWidth() + p.getBbWidth()) / 2));
                at[0] = wild.distanceTo(p);
                enc.forTestsMood(wild, dev.primordia.core.anim.BodyTalk.PLAYFUL);
                enc.answer(wild, p, dev.primordia.core.social.Display.DANCE, 1);
                step[0] = 1;
            } else if (step[0]++ == 60) {
                at[1] = wild.distanceTo(p);
                enc.forTestsMood(wild, dev.primordia.core.anim.BodyTalk.PLAYFUL);
                enc.answer(wild, p, dev.primordia.core.social.Display.GLOW, 1);
            } else if (step[0] == 100) at[2] = wild.distanceTo(p);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(at[2] > 0, "Not there yet: step " + step[0]);
            helper.assertTrue(at[1] < at[0] - 0.5, "A step closer: " + at[0] + " to " + at[1]);
            helper.assertTrue(at[2] > at[1] + 0.4, "And back: " + at[1] + " to " + at[2]);
        });
    }

    /** The wish it shows is the one the screen names and lights a key for. */
    @GameTest(template = "floor", batch = "social0")
    public static void aWishReadsBackFromItsIcon(GameTestHelper helper) {
        for (var d : dev.primordia.core.social.Display.values())
            helper.assertTrue(dev.primordia.neoforge.social.ImpressEncounter.displayOf(dev.primordia.neoforge.social.ImpressEncounter.icon(
                    new dev.primordia.core.social.Taste.Wish(java.util.Optional.of(d)), null)).orElse(null) == d, "The icon stands for " + d);
        helper.succeed();
    }

    /** 0.15.3: crouching calmly near a creature wins it over with no displays at all. */
    @GameTest(template = "floor", batch = "social0", timeoutTicks = 1200)
    public static void crouchingCalmlyBefriends(GameTestHelper helper) {
        ServerPlayer p = socialPlayer(helper);
        CreatureEntity wild = wildNear(helper);
        helper.onEachTick(() -> p.setShiftKeyDown(true));
        helper.succeedWhen(() -> helper.assertTrue(wild.isOwnedBy(p),
                "Not won over by calm yet: active=" + wild.impress().active() + " rapport=" + wild.impress().rapport()));
    }

    /** 0.15.3: its favourite food counts at any point in the encounter, twice at most. */
    @GameTest(template = "floor", batch = "social0", timeoutTicks = 400)
    public static void favouriteFoodCountsAnyTime(GameTestHelper helper) {
        ServerPlayer p = socialPlayer(helper);
        CreatureEntity wild = wildNear(helper);
        var taste = dev.primordia.neoforge.social.ImpressEncounter.taste(wild);
        helper.succeedWhen(() -> {
            var enc = wild.impress();
            helper.assertTrue(enc.active() && enc.wish().isPresent(), "No encounter yet");
            int before = enc.rapport();
            ItemStack food = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(taste.food())), 3);
            helper.assertTrue(enc.giveFood(wild, p, food), "First gift taken");
            boolean second = wild.isOwnedBy(p) || enc.giveFood(wild, p, food);
            helper.assertTrue(second, "Second gift taken");
            helper.assertTrue(wild.isOwnedBy(p) || !enc.giveFood(wild, p, food), "A third gift is refused");
            helper.assertTrue(wild.isOwnedBy(p) || enc.rapport() >= before + 2 * dev.primordia.core.social.SocialRules.FOOD_ANSWER, "Food raised rapport");
        });
    }

    @GameTest(template = "floor", batch = "social0", timeoutTicks = 1200)
    public static void teammateDisplaysCountAndCreatureJoinsTheStarter(GameTestHelper helper) {
        ServerPlayer p = socialPlayer(helper);
        CreatureEntity wild = wildNear(helper);
        ServerPlayer mate = TestPlayers.mock(helper); // not in stance, so the encounter starts with p
        mate.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(4, 1, 4)));
        dev.primordia.neoforge.entity.NestBlock.hatch(mate);
        ServerPlayer stranger = TestPlayers.mock(helper);
        formTeam(p, mate);
        var taste = dev.primordia.neoforge.social.ImpressEncounter.taste(wild);
        helper.onEachTick(() -> {
            var enc = wild.impress();
            if (!enc.active() || enc.wish().isEmpty()) return;
            helper.assertTrue(enc.isWith(p), "The encounter should be with the player in stance");
            helper.assertFalse(enc.includes(stranger), "A stranger can't join in");
            var wish = enc.wish().get();
            if (wish.isFood()) {
                ItemStack food = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(taste.food())));
                enc.giveFood(wild, mate, food);
            } else {
                enc.answer(wild, mate, wish.display().get(), taste.power());
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(wild.isOwnedBy(p), "Only the teammate answered, but the creature should join the starter. rapport=" + wild.impress().rapport());
            dev.primordia.neoforge.team.Teams.leave(p);
        });
    }

    /** As Spore's charm adds up from one side: two teammates copying the same wish both add to it, a stranger can't. */
    @GameTest(template = "floor", batch = "social0", timeoutTicks = 1200)
    public static void teammatesCopyingTheSameWishAddUp(GameTestHelper helper) {
        ServerPlayer p = socialPlayer(helper);
        CreatureEntity wild = wildNear(helper);
        ServerPlayer mate = TestPlayers.mock(helper);
        mate.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(4, 1, 4)));
        dev.primordia.neoforge.entity.NestBlock.hatch(mate);
        formTeam(p, mate);
        var taste = dev.primordia.neoforge.social.ImpressEncounter.taste(wild);
        boolean[] done = {false};
        helper.onEachTick(() -> {
            var enc = wild.impress();
            if (done[0] || !enc.active() || enc.wish().isEmpty() || enc.wish().get().isFood()) return;
            var want = enc.wish().get().display().get();
            int before = enc.rapport();
            enc.answer(wild, p, want, taste.power());
            if (!enc.active()) { done[0] = true; return; } // won at once: nothing left to add to
            int one = enc.rapport();
            enc.answer(wild, p, want, taste.power());
            helper.assertTrue(enc.rapport() == one, "One player answers a wish once");
            enc.answer(wild, mate, want, taste.power());
            helper.assertTrue(wild.isOwnedBy(p) || enc.rapport() > one, "The teammate's copy adds to it: " + before + ", " + one + ", " + enc.rapport());
            done[0] = true;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(done[0], "A wish was copied by both");
            dev.primordia.neoforge.team.Teams.leave(p);
        });
    }

    @GameTest(template = "floor", batch = "social1", timeoutTicks = 1200)
    public static void wrongDisplaysEndTheEncounter(GameTestHelper helper) {
        ServerPlayer p = socialPlayer(helper);
        CreatureEntity wild = wildNear(helper);
        boolean[] started = {false};
        int[] endedAt = {-1};
        helper.onEachTick(() -> {
            var enc = wild.impress();
            if (enc.active()) started[0] = true;
            if (started[0] && !enc.active() && endedAt[0] < 0) endedAt[0] = (int) helper.getTick();
            if (!enc.active() || enc.wish().isEmpty() || enc.wish().get().isFood()) return;
            var want = enc.wish().get().display().get();
            var wrong = dev.primordia.core.social.Display.values()[(want.ordinal() + 1) % 4];
            enc.answer(wild, p, wrong, 3);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(endedAt[0] > 0, "Encounter hasn't ended");
            helper.assertTrue(helper.getTick() > endedAt[0] + 40, "Waiting to see it doesn't restart");
            helper.assertFalse(wild.impress().active(), "A bored creature shouldn't restart the same day");
            helper.assertFalse(wild.isTame(), "Wrong displays must not befriend");
        });
    }

    @GameTest(template = "floor", batch = "social2")
    public static void killingLowersSpeciesReputation(GameTestHelper helper) {
        ServerPlayer p = socialPlayer(helper);
        CreatureEntity wild = wildNear(helper);
        String species = wild.genome().get().id().toString();
        wild.hurt(helper.getLevel().damageSources().playerAttack(p), 10000);
        helper.assertFalse(wild.isAlive(), "Should be dead");
        helper.assertTrue(dev.primordia.neoforge.faction.Relations.standing(p, species) == dev.primordia.core.social.Reputation.KILL,
                "Reputation should be " + dev.primordia.core.social.Reputation.KILL + ", is " + dev.primordia.neoforge.faction.Relations.standing(p, species));
        helper.assertTrue(Evolution.get(p).predatorActs() == 1, "A kill counts as a predator act");
        // Same species, same biome: a second creature of that species shares the id.
        CreatureEntity again = wildNear(helper);
        helper.assertTrue(dev.primordia.neoforge.social.Social.species(again).isEmpty() == false, "Species id");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "social3")
    public static void lifetimeDnaRaisesLevelAndPack(GameTestHelper helper) {
        ServerPlayer p = socialPlayer(helper);
        Evolution.set(p, new EvolutionData(0, Set.of()));
        helper.assertTrue(Evolution.get(p).level() == 1 && CreatureEntity.packLimit(p) == 2, "Level 1 has 2 pack slots");
        dev.primordia.neoforge.progress.Progression.giveDna(p, 500, "test");
        helper.assertTrue(Evolution.get(p).level() == 2 && CreatureEntity.packLimit(p) == 3, "500 lifetime DNA is level 2 with 3 slots");
        Evolution.set(p, Evolution.get(p).addDna(-500));
        helper.assertTrue(Evolution.get(p).level() == 2, "Spending DNA never lowers the level");
        helper.succeed();
    }

    // ---- 0.9.0 Nest ----------------------------------------------------------------------------------------

    private static dev.primordia.neoforge.entity.NestBlockEntity ownNest(GameTestHelper helper, ServerPlayer p) {
        BlockPos rel = new BlockPos(1, 1, 1);
        helper.setBlock(rel, Primordia.NEST.get());
        var nest = (dev.primordia.neoforge.entity.NestBlockEntity) helper.getBlockEntity(rel);
        nest.claim(p);
        dev.primordia.neoforge.entity.Nests.setHome(p, nest);
        return nest;
    }

    @GameTest(template = "floor", batch = "nest", timeoutTicks = 220)
    public static void nestStoresFoodAndFeedsItsOwner(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        var nest = ownNest(helper, p);
        helper.assertTrue(nest.isOwner(p) && nest.mayUse(p), "Claiming a Nest makes you its owner");
        helper.assertTrue(nest.addFood(30) == 30 && nest.food() == 30, "Food goes into the store");
        helper.assertTrue(nest.addFood(500) == dev.primordia.neoforge.entity.NestBlockEntity.FOOD_CAPACITY - 30, "The store has a limit");
        p.getFoodData().setFoodLevel(10);
        int before = nest.food();
        helper.succeedWhen(() -> {
            helper.assertTrue(p.getFoodData().getFoodLevel() == 20, "The Nest feeds its hungry owner nearby");
            helper.assertTrue(nest.food() == before - 10, "Feeding uses the store");
        });
    }

    @GameTest(template = "floor", batch = "nest")
    public static void fullPackSendsNewFriendsToTheNest(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        Evolution.set(p, new EvolutionData(0, Set.of()));
        CreatureEntity wild = wildNear(helper); // before the Nest: wildNear clears the arena
        var nest = ownNest(helper, p);
        int limit = CreatureEntity.packLimit(p);
        java.util.List<CreatureEntity> pack = new java.util.ArrayList<>();
        for (int i = 0; i < limit; i++) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(5, 1, 1 + i));
            c.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
            c.tame(p);
            pack.add(c);
        }
        wild.befriendBy(p);
        helper.assertTrue(wild.isRemoved(), "With a full pack, the new friend goes to storage");
        var storage = dev.primordia.neoforge.nest.CreatureStorage.get(p.server);
        helper.assertTrue(storage.size(p.getUUID()) == 1 && storage.newest(p.getUUID()).equals(wild.getUUID()), "It is stored, keeping its identity");
        pack.get(0).discard();
        CreatureEntity out = dev.primordia.neoforge.nest.CreatureStorage.release(p, wild.getUUID(), helper.getLevel(), nest.getBlockPos());
        helper.assertTrue(out != null && out.isOwnedBy(p) && out.getUUID().equals(wild.getUUID()) && storage.size(p.getUUID()) == 0,
                "Taking it out puts the same creature back in your pack");
        helper.succeed();
    }

    // ---- 0.8.1 balance against vanilla gear ----------------------------------------------------------------

    /** Real wild designs from the real part files: a player with fangs, and an iron sword in hand, needs 3 to 6 hits, at two a second. */
    @GameTest(template = "floor")
    public static void wildCreaturesTakeThreeToSixSwordHits(GameTestHelper helper) {
        var all = new java.util.ArrayList<>(PartDataLoader.INSTANCE.all().values());
        all.removeIf(d -> dev.primordia.core.part.PartTiers.tierOf(d.id()) > 1); // wild spawns wear tier I parts (WildSpawns)
        all.sort(java.util.Comparator.comparing(dev.primordia.core.part.PartDefinition::id));
        var common = all.stream().filter(d -> d.unlock().type() == dev.primordia.core.progress.UnlockRule.Type.STARTER).toList();
        double sword = 1 + dev.primordia.core.companion.CombatRules.playerBodyAttack(4) + dev.primordia.core.companion.CombatRules.held(5, false);
        for (var era : dev.primordia.core.wild.WildPool.values()) { // the species of older worlds, and those of new ones
            // A Minecraft mob's own part is worn by no wild creature (WildSpawns.nativeParts), nor is a part younger than the world's species.
            var found = era.of(all.stream().filter(d -> d.unlock().type() != dev.primordia.core.progress.UnlockRule.Type.STARTER
                    && d.unlock().type() != dev.primordia.core.progress.UnlockRule.Type.MOB).toList());
            int[] hits = new int[10000]; // of 1000, the 90% mark was 9 or 10 by the luck of the draw
            java.util.Random rng = new java.util.Random(7);
            for (int i = 0; i < hits.length; i++) {
                var natives = new java.util.ArrayList<dev.primordia.core.part.PartDefinition>();
                for (var d : found) if (rng.nextDouble() < 0.25) natives.add(d);
                var g = dev.primordia.core.wild.WildDesigns.generate(new java.util.Random(rng.nextLong()), -1, dev.primordia.core.wild.Climate.TEMPERATE, null, era,
                        common, natives, PartDataLoader.INSTANCE);
                var s = dev.primordia.core.part.StatCalculator.profile(g, PartDataLoader.INSTANCE).stats();
                hits[i] = dev.primordia.core.companion.CombatRules.hitsToKill(sword, s.health() * dev.primordia.core.companion.CombatRules.WILD_HEALTH_MULTIPLIER, s.defence());
            }
            java.util.Arrays.sort(hits);
            int low = hits[hits.length / 10], mid = hits[hits.length / 2], high = hits[hits.length * 9 / 10];
            // 9.2% to 10.2% of either take more than 9, so the 90% mark itself is 9 or 10 by the seed.
            double tough = java.util.Arrays.stream(hits).filter(h -> h > 9).count() / (double) hits.length;
            System.out.println("Iron sword hits to kill a wild creature (" + era + "): 10% " + low + ", median " + mid + ", 90% " + high);
            helper.assertTrue(mid >= 3 && mid <= 6 && low >= 2 && tough <= 0.11,
                    era + ", sword hits (10%/median/90%): " + low + "/" + mid + "/" + high + ", over 9: " + tough);
        }
        helper.succeed();
    }

    /** A world keeps the parts its species were drawn from: one saved by 0.48.0 or before the older list, one begun now the new. */
    @GameTest(template = "floor")
    public static void worldsKeepThePartsOfTheirSpecies(GameTestHelper helper) {
        var first = dev.primordia.core.wild.WildPool.FIRST;
        helper.assertTrue(dev.primordia.neoforge.progress.WildLooks.pool(0) == first && dev.primordia.neoforge.progress.WildLooks.pool(1) == first, "Worlds of 0.48.0 and before keep their species");
        helper.assertTrue(dev.primordia.neoforge.progress.WildLooks.pool(dev.primordia.neoforge.progress.WildLooks.NEWEST) == dev.primordia.core.wild.WildPool.THIRD, "New worlds have the new body plans");
        helper.assertTrue(dev.primordia.neoforge.progress.WildLooks.pool(2) == dev.primordia.core.wild.WildPool.SECOND, "Worlds of 0.49.0 keep their species");
        helper.succeed();
    }

    // ---- 0.10.0 creature-stage goal ------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "goal")
    public static void thirdOfAHerdLeadsItAsAlpha(GameTestHelper helper) {
        clearArena(helper);
        CreatureEntity first = null, third = null;
        net.minecraft.world.entity.SpawnGroupData herd = null;
        for (int i = 0; i < 3; i++) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1 + 2 * i, 1, 3));
            c.setNoAi(true);
            herd = c.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(c.blockPosition()),
                    net.minecraft.world.entity.MobSpawnType.NATURAL, herd);
            if (i == 0) first = c;
            if (i == 2) third = c;
        }
        helper.assertTrue(!first.isAlpha() && third.isAlpha(), "The third member of a herd is its alpha");
        helper.assertTrue(first.genome().get().id().equals(third.genome().get().id()), "A herd is one species");
        helper.assertTrue(Math.abs(third.getScale() - 1.25) < 1e-3, "Alphas are 1.25 times the size");
        helper.assertTrue(third.getName().getString().startsWith("Alpha "), "Alphas are named for it");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "goal")
    public static void alphaSampleFirstTimePerSpecies(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()))); // creature credit needs a hatched player (0.16.3)
        CreatureEntity alpha = wildNear(helper);
        var parts = new java.util.ArrayList<>(PartDataLoader.INSTANCE.all().values().stream()
                .filter(d -> d.unlock().type() == dev.primordia.core.progress.UnlockRule.Type.FOSSIL).toList());
        alpha.makeAlpha(parts.subList(0, 1));
        helper.assertTrue(alpha.isAlpha() && alpha.alphaPart().equals(parts.get(0).id()), "The alpha carries an extra biome part");
        dev.primordia.neoforge.progress.Goals.alphaDealt(p, alpha);
        var drops = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, alpha.getBoundingBox().inflate(3));
        helper.assertTrue(Evolution.get(p).unlockedParts().contains(parts.get(0).id()), "The first alpha of a species always gives its part");
        helper.assertTrue(drops.isEmpty(), "Straight into the part list, with nothing dropped (" + drops.size() + ")");
        helper.assertTrue(Evolution.get(p).goals().alphaSpecies().contains(dev.primordia.neoforge.social.Social.species(alpha)), "The species is remembered");
        helper.succeed();
    }

    /** A companion picks one part for each tier of its bond, never two for one, keeps count through the box, and has young without them. */
    @GameTest(template = "floor", batch = "goal")
    public static void aBondGivesPartsToPick(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        CreatureEntity c = wildNear(helper);
        var born = c.genome().orElseThrow();
        c.tame(p);
        p.moveTo(c.position());
        helper.assertTrue(dev.primordia.neoforge.entity.BondGrowth.offer(c).isEmpty(), "Nothing while it is wary");
        c.bond.add(50); // Trusted: two picks at once, as for a friend from before
        c.applyBond();
        for (int i = 1; i <= 2; i++) {
            var offer = dev.primordia.neoforge.entity.BondGrowth.offer(c);
            helper.assertTrue(offer.size() == 3, "Three to choose from: " + offer);
            helper.assertTrue(!dev.primordia.neoforge.entity.BondGrowth.pick(p, c.getUUID(), "primordia:wings_leather"), "Only one of those");
            helper.assertTrue(dev.primordia.neoforge.entity.BondGrowth.pick(p, c.getUUID(), offer.get(0)), "Picked");
            helper.assertTrue(c.genome().orElseThrow().parts().size() == born.parts().size() + i && c.genome().orElseThrow().parts().getLast().partId().equals(offer.get(0)), "It has grown it");
        }
        helper.assertTrue(dev.primordia.neoforge.entity.BondGrowth.offer(c).isEmpty(), "One for each tier, and no more");
        helper.assertTrue(dev.primordia.neoforge.entity.BondGrowth.born(c).orElseThrow().equals(born), "Its young are born without them");
        java.util.UUID id = c.getUUID();
        dev.primordia.neoforge.nest.CreatureStorage.store(p, c, true);
        CreatureEntity back = dev.primordia.neoforge.nest.CreatureStorage.release(p, id, helper.getLevel(), helper.absolutePos(new BlockPos(3, 1, 3)));
        helper.assertTrue(back != null && dev.primordia.neoforge.entity.BondGrowth.offer(back).isEmpty() && back.genome().orElseThrow().parts().size() == born.parts().size() + 2, "Counted through the box");
        back.discard();
        helper.succeed();
    }

    /** An alpha wears a dark coat over its species' paint and a larger part of its own; as a friend it keeps its size, its coat and its rank, through the box too. */
    @GameTest(template = "floor", batch = "goal")
    public static void anAlphaStaysOneAsAFriend(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        CreatureEntity alpha = wildNear(helper);
        var plain = alpha.genome().orElseThrow();
        var part = PartDataLoader.INSTANCE.get("primordia:spikes_back").orElseThrow();
        alpha.makeAlpha(java.util.List.of(part));
        var body = alpha.genome().orElseThrow();
        helper.assertTrue(body.paint().equals(dev.primordia.core.genome.AlphaCoat.of(plain.paint())) && body.parts().getLast().scale() > 1.4, "A dark coat and a large part: " + body.paint());
        helper.assertTrue(alpha.speciesBody().orElseThrow().equals(plain), "Its species looks as before");
        alpha.tame(p);
        alpha.setGenome(body);
        helper.assertTrue(alpha.getScale() == 1.25f && alpha.isAlpha(), "As large as it was: " + alpha.getScale());
        java.util.UUID id = alpha.getUUID();
        helper.assertTrue(dev.primordia.neoforge.nest.CreatureStorage.store(p, alpha, true), "Stored");
        CreatureEntity back = dev.primordia.neoforge.nest.CreatureStorage.release(p, id, helper.getLevel(), helper.absolutePos(new BlockPos(3, 1, 3)));
        helper.assertTrue(back != null && back.isAlpha() && back.getScale() == 1.25f && back.genome().orElseThrow().equals(body) && back.speciesBody().orElseThrow().equals(plain), "And after the box");
        back.discard();
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "goal")
    public static void apexHasFightStatsAndPaysOnce(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        CreatureEntity apex = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 5));
        apex.setNoAi(true);
        apex.setGenome(dev.primordia.neoforge.progress.ApexDesigns.badlands(helper.getLevel()));
        apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
        helper.assertTrue(apex.isApex() && apex.getMaxHealth() == (float) dev.primordia.core.progress.StageGoals.APEX_HEALTH, "Apex health " + apex.getMaxHealth());
        helper.assertTrue(apex.getArmorValue() == (int) dev.primordia.core.progress.StageGoals.APEX_ARMOUR, "Apex armour " + apex.getArmorValue());
        helper.assertTrue(apex.getName().getString().equals("Apex Redcrag Ravager"), "Apex name: " + apex.getName().getString());
        helper.assertFalse(dev.primordia.neoforge.progress.Goals.mayCalm(p, apex), "A stranger to its biome can't calm it");
        int before = Evolution.get(p).dna();
        dev.primordia.neoforge.progress.Goals.apexDealt(p, apex, "defeated");
        int once = Evolution.get(p).dna() - before;
        dev.primordia.neoforge.progress.Goals.apexDealt(p, apex, "defeated");
        helper.assertTrue(once >= dev.primordia.core.progress.StageGoals.APEX_DNA && Evolution.get(p).dna() - before == once, "The apex pays once per player");
        helper.assertTrue(Evolution.get(p).goals().apexDealt(), "The apex counts toward the stage goal");
        helper.succeed();
    }

    /** With the stage's apex dealt with, each other land's is an optional hunt that pays once, and less. */
    @GameTest(template = "floor", batch = "goal")
    public static void otherLandsApexesAreHuntsThatPayOnce(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        java.util.function.Function<dev.primordia.neoforge.progress.ApexDesigns.Lair, Integer> pays = land -> {
            CreatureEntity apex = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 5));
            apex.setNoAi(true);
            apex.setGenome(dev.primordia.neoforge.progress.ApexDesigns.load(helper.getLevel(), land.design));
            apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
            int before = Evolution.get(p).dna();
            dev.primordia.neoforge.progress.Goals.apexDealt(p, apex, "defeated");
            apex.discard();
            return Evolution.get(p).dna() - before;
        };
        var jungle = dev.primordia.neoforge.progress.ApexDesigns.Lair.JUNGLE;
        var desert = dev.primordia.neoforge.progress.ApexDesigns.Lair.DESERT;
        int first = pays.apply(jungle), second = pays.apply(desert), again = pays.apply(desert), old = pays.apply(jungle);
        int hunt = dev.primordia.core.progress.StageGoals.HUNT_DNA;
        helper.assertTrue(first >= dev.primordia.core.progress.StageGoals.APEX_DNA && second >= hunt && second < first && again == 0 && old == 0, "Paid " + first + ", " + second + ", " + again + ", " + old);
        var g = Evolution.get(p).goals();
        helper.assertTrue(g.hunts().dealt().equals(java.util.Set.of("JUNGLE", "DESERT")) && !g.lairWaits(), "Remembered: " + g.hunts());
        var onIt = g.withLair(5, 6).withHunts(g.hunts().to("SNOWY"));
        helper.assertTrue(onIt.lairWaits() && !onIt.withHunts(onIt.hunts().withDealt("SNOWY")).lairWaits(), "The next lair waits until its apex is dealt with");
        var codec = dev.primordia.neoforge.stage.CreatureProgress.Goals.CODEC;
        var ops = net.minecraft.nbt.NbtOps.INSTANCE;
        var tag = codec.encodeStart(ops, onIt).getOrThrow();
        helper.assertTrue(codec.parse(ops, tag).getOrThrow().equals(onIt), "Saved and loaded");
        ((net.minecraft.nbt.CompoundTag) tag).remove("hunts");
        helper.assertTrue(!codec.parse(ops, tag).getOrThrow().lairWaits(), "A save from before the hunts has its lair behind it");
        helper.succeed();
    }

    /** All twelve lands make a king, by the way most were dealt with, once, and only while still a Creature. */
    @GameTest(template = "floor", batch = "goal")
    public static void everyLandsApexMakesAKing(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper), chief = playerNear(helper);
        var lands = dev.primordia.neoforge.progress.ApexDesigns.Lair.values();
        for (ServerPlayer who : java.util.List.of(p, chief)) {
            dev.primordia.neoforge.entity.NestBlock.hatch(who);
            helper.assertTrue(dev.primordia.neoforge.progress.Crowns.page(who).isEmpty(), "No crown page before the first apex");
        }
        chief.setData(Primordia.FORM, dev.primordia.neoforge.form.Forms.get(chief).withStage(dev.primordia.core.stage.Stage.TRIBE));
        int kings = dev.primordia.neoforge.progress.KingsData.get(p.server).roll().size(); // the test world keeps those of earlier runs
        for (int i = 0; i < lands.length; i++) {
            helper.assertTrue(Evolution.get(p).goals().hunts().crown().isEmpty(), "Not king after " + i);
            CreatureEntity apex = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 5));
            apex.setNoAi(true);
            apex.setGenome(dev.primordia.neoforge.progress.ApexDesigns.load(helper.getLevel(), lands[i].design));
            apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
            String how = i < 2 ? dev.primordia.neoforge.progress.Goals.DEFEATED : dev.primordia.neoforge.progress.Goals.CALMED;
            for (ServerPlayer who : java.util.List.of(p, chief)) dev.primordia.neoforge.progress.Goals.apexDealt(who, apex, how);
            dev.primordia.neoforge.progress.Goals.apexDealt(p, apex, dev.primordia.neoforge.progress.Goals.DEFEATED); // a friend's land stays a friend's
            apex.discard();
        }
        var h = Evolution.get(p).goals().hunts();
        helper.assertTrue(h.crown().equals("KINDRED") && h.befriended().size() == 10 && h.defeated().size() == 2, "King by friendship: " + h);
        helper.assertTrue(Evolution.get(chief).goals().hunts().dealt().size() == 12 && Evolution.get(chief).goals().hunts().crown().isEmpty(), "Closed to a chief");
        var page = dev.primordia.neoforge.progress.Crowns.page(p);
        helper.assertTrue(page.done() == 12 && page.route().equals("KINDRED"), "The page: " + page);
        helper.assertTrue(!dev.primordia.neoforge.progress.Crowns.page(chief).open(), "A chief's page is closed");
        helper.assertTrue(page.roll().size() == kings + 1 && page.roll().get(kings).name().equals(p.getGameProfile().getName()) && page.roll().get(kings).route().equals("KINDRED"), "On the world's roll once: " + page.roll());
        helper.assertTrue(p.getDisplayName().getString().equals(p.getGameProfile().getName() + " the King") && !dev.primordia.neoforge.progress.Crowns.isKing(chief), "Named a king: " + p.getDisplayName().getString());
        helper.assertTrue(!page.atStake() && !dev.primordia.neoforge.progress.Crowns.atStake(p), "A king has no crown to lose");
        dev.primordia.neoforge.progress.Crowns.crest(p);
        dev.primordia.neoforge.progress.Crowns.crest(chief);
        helper.assertTrue(page.crest() && !dev.primordia.neoforge.progress.Crowns.page(p).crest() && !dev.primordia.neoforge.progress.Crowns.page(chief).route().equals("KINDRED"), "A king wears the crest, and can take it off");
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        var sent = new dev.primordia.neoforge.network.SyncCrownPayload(page);
        dev.primordia.neoforge.network.SyncCrownPayload.STREAM_CODEC.encode(buf, sent);
        helper.assertTrue(dev.primordia.neoforge.network.SyncCrownPayload.STREAM_CODEC.decode(buf).equals(sent), "The page survives the wire");
        var ops = net.minecraft.nbt.NbtOps.INSTANCE;
        var codec = dev.primordia.neoforge.stage.CreatureProgress.Goals.Hunts.CODEC;
        var tag = (net.minecraft.nbt.CompoundTag) codec.encodeStart(ops, h).getOrThrow();
        helper.assertTrue(codec.parse(ops, tag).getOrThrow().equals(h), "Saved and loaded");
        for (String k : java.util.List.of("befriended", "defeated", "crown")) tag.remove(k);
        var old = codec.parse(ops, tag).getOrThrow();
        helper.assertTrue(old.dealt().size() == 12 && old.befriended().isEmpty() && old.crown().isEmpty(), "A save from before keeps its lands: " + old);
        helper.succeed();
    }

    /** In every land with an apex there are species that live there to be won over, the sea and the caves too. */
    @GameTest(template = "floor", batch = "goal")
    public static void everyApexHasKinThatLiveThere(GameTestHelper helper) {
        var level = helper.getLevel();
        for (var e : level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME).holders().toList()) {
            var land = dev.primordia.neoforge.progress.ApexDesigns.Lair.of(e);
            if (land == null || !e.is(net.minecraft.tags.BiomeTags.IS_OVERWORLD)) continue;
            var kin = dev.primordia.neoforge.progress.ApexKin.of(level, e, land).stream().map(g -> g.id().toString()).distinct().toList();
            String id = dev.primordia.neoforge.wild.spawn.SpawnProbe.biomeId(e);
            var live = new java.util.HashSet<String>();
            for (var n : dev.primordia.neoforge.wild.spawn.NicheSpecies.resolve(level, e).niches())
                live.add((n.slot() >= 0 ? dev.primordia.neoforge.progress.WildSpawns.designFor(level, id, e, n.slot())
                        : dev.primordia.neoforge.progress.WildSpawns.designForNiche(level, id, e, n)).id().toString());
            helper.assertTrue(kin.size() >= 2 && live.containsAll(kin), id + " (" + land + ") has " + kin.size() + " species, all living there: " + live.containsAll(kin));
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "goal")
    public static void calmingTheApexPaysThePeacefulPath(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        CreatureEntity apex = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 5));
        apex.setGenome(dev.primordia.neoforge.progress.ApexDesigns.badlands(helper.getLevel()));
        apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
        String species = dev.primordia.neoforge.social.Social.species(apex);
        int standing = dev.primordia.neoforge.faction.Relations.standing(p, species);
        int acts = Evolution.get(p).socialActs();
        apex.befriendBy(p);
        helper.assertTrue(Evolution.get(p).goals().apexDealt() && Evolution.get(p).goals().apexCalmed(), "Calming counts and is remembered");
        helper.assertTrue(dev.primordia.neoforge.faction.Relations.standing(p, species) == standing + dev.primordia.core.progress.StageGoals.APEX_CALM_STANDING,
                "The apex's line trusts you more: " + dev.primordia.neoforge.faction.Relations.standing(p, species));
        helper.assertTrue(Evolution.get(p).socialActs() == acts + dev.primordia.core.progress.StageGoals.APEX_CALM_ACTS, "Calming leans Kindred");
        helper.assertTrue(apex.guards(p) && !apex.isTame(), "The apex guards you but stays wild");
        helper.assertFalse(apex.attacksOnSight(p), "A calmed apex never turns on you");
        // Calmed once is calmed: greeting it again opens nothing, so the calmed toast never repeats.
        apex.markImpressedBy(p.getUUID());
        helper.assertTrue(apex.impress().greet(apex, p) == dev.primordia.neoforge.social.ImpressEncounter.Opening.REFUSED, "A calmed apex isn't won over again");
        // A second calm (another apex) gives no more standing.
        int after = dev.primordia.neoforge.faction.Relations.standing(p, species);
        dev.primordia.neoforge.progress.Goals.apexCalmed(p, apex);
        helper.assertTrue(dev.primordia.neoforge.faction.Relations.standing(p, species) == after, "The peaceful extras are once per player");
        // It goes for whatever hurts you.
        // (Game tests run on Peaceful, where mobs can't hurt players, so the hit is set directly.)
        var attacker = helper.spawn(net.minecraft.world.entity.EntityType.PIG, new BlockPos(1, 1, 3));
        p.setLastHurtByMob(attacker);
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(apex.getTarget() == attacker, "The calmed apex defends you: target " + apex.getTarget());
            // Saved and loaded, it still knows you.
            var tag = new net.minecraft.nbt.CompoundTag();
            apex.addAdditionalSaveData(tag);
            CreatureEntity copy = helper.spawn(Primordia.CREATURE.get(), new BlockPos(5, 1, 5));
            copy.readAdditionalSaveData(tag);
            helper.assertTrue(copy.guards(p), "Guarding survives a save");
            helper.succeed();
        });
    }

    /** A wild boss of this rank, standing still, at a third of its health. */
    private static CreatureEntity hurtBoss(GameTestHelper helper, dev.primordia.core.progress.StageGoals.Rank rank, BlockPos at) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), at);
        c.setNoAi(true);
        c.setGenome(dev.primordia.neoforge.progress.ApexDesigns.badlands(helper.getLevel()));
        c.setRank(rank);
        c.setHealth(c.getMaxHealth() / 3);
        return c;
    }

    /** Dying to an apex, giant or alpha and respawning doesn't keep the damage you did: it recovers to full. */
    @GameTest(template = "floor", batch = "goal", timeoutTicks = 400)
    public static void bossesRecoverWhenTheirFighterDies(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        var bosses = java.util.List.of(
                hurtBoss(helper, dev.primordia.core.progress.StageGoals.Rank.APEX, new BlockPos(1, 1, 5)),
                hurtBoss(helper, dev.primordia.core.progress.StageGoals.Rank.GIANT, new BlockPos(3, 1, 5)),
                hurtBoss(helper, dev.primordia.core.progress.StageGoals.Rank.ALPHA, new BlockPos(5, 1, 5)));
        for (var c : bosses) helper.assertTrue(c.hurt(helper.getLevel().damageSources().playerAttack(p), 4), "The hit lands");
        helper.runAfterDelay(40, () -> {
            for (var c : bosses) helper.assertTrue(!c.recovery().recovering() && c.getHealth() < c.getMaxHealth() / 2, "No recovery mid-fight: " + c.getName().getString());
            p.setHealth(0);
            helper.runAfterDelay(20, () -> {
                for (var c : bosses) helper.assertTrue(c.recovery().recovering(), "It recovers once its fighter dies: " + c.getName().getString());
            });
            helper.runAfterDelay(200, () -> {
                for (var c : bosses) {
                    helper.assertTrue(c.getHealth() == c.getMaxHealth(), c.getName().getString() + " is back to full: " + c.getHealth());
                    c.discard();
                }
                helper.succeed();
            });
        });
    }

    /** A pack creature nobody gets up in a boss fight faints like anywhere else; it doesn't get up again by itself. */
    @GameTest(template = "floor", batch = "goal", timeoutTicks = 200)
    public static void downedPackCreatureFaintsInABossFight(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        CreatureEntity pet = starterFor(helper, p);
        CreatureEntity apex = hurtBoss(helper, dev.primordia.core.progress.StageGoals.Rank.APEX, new BlockPos(3, 1, 6));
        helper.assertTrue(apex.hurt(helper.getLevel().damageSources().playerAttack(p), 4), "The hit lands");
        pet.hurt(helper.getLevel().damageSources().mobAttack(apex), 1000);
        if (!pet.isDowned()) pet.hurt(helper.getLevel().damageSources().generic(), 1000); // Peaceful, or it held on
        helper.assertTrue(pet.isDowned(), "Setup: the pack creature should be downed");
        p.teleportTo(p.getX() + 9, p.getY(), p.getZ()); // nobody stands by it, so its clock runs
        apex.setTarget(p); // still hunting its owner
        pet.setDownedTicksForTest(20);
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(pet.isRemoved(), "It has gone home");
            helper.assertTrue(dev.primordia.neoforge.nest.Fainting.recovers(p.server, p.getUUID(), pet.getUUID()), "And recovers");
            apex.discard();
            helper.succeed();
        });
    }

    /** With a second player still in the fight, one death gives the boss nothing; once it goes quiet, it recovers. */
    @GameTest(template = "floor", batch = "goal", timeoutTicks = 600)
    public static void bossKeepsItsWoundsWhileATeammateFights(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        ServerPlayer mate = TestPlayers.mock(helper);
        mate.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        mate.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(5, 1, 4)));
        CreatureEntity apex = hurtBoss(helper, dev.primordia.core.progress.StageGoals.Rank.APEX, new BlockPos(3, 1, 5));
        apex.hurt(helper.getLevel().damageSources().playerAttack(p), 4);
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(apex.hurt(helper.getLevel().damageSources().playerAttack(mate), 4), "The teammate's hit lands");
            p.setHealth(0);
        });
        helper.runAfterDelay(100, () -> helper.assertTrue(!apex.recovery().recovering() && apex.getHealth() < apex.getMaxHealth() / 2,
                "A teammate still fighting holds the recovery"));
        helper.runAfterDelay(360, () -> {
            helper.assertTrue(apex.recovery().recovering(), "15 quiet seconds end the fight");
            apex.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "goal")
    public static void everyApexDesignLoads(GameTestHelper helper) {
        for (var lair : dev.primordia.neoforge.progress.ApexDesigns.Lair.values()) {
            var g = dev.primordia.neoforge.progress.ApexDesigns.load(helper.getLevel(), lair.design);
            helper.assertTrue(g.parts().size() >= 8, lair + " apex has its parts: " + g.parts().size());
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "goal")
    public static void roamingGiantIsHugeHostileAndPays(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        dev.primordia.neoforge.progress.Goals.reset();
        CreatureEntity giant = dev.primordia.neoforge.progress.Giants.spawnAt(helper.getLevel(), helper.absolutePos(new BlockPos(3, 1, 7)));
        helper.assertTrue(giant != null && giant.isGiant(), "A giant appears");
        giant.setNoAi(true);
        helper.assertTrue(giant.getMaxHealth() == (float) dev.primordia.core.progress.GiantRules.HEALTH, "Giant health " + giant.getMaxHealth());
        helper.assertTrue(Math.abs(giant.getScale() - dev.primordia.core.progress.GiantRules.SCALE) < 1e-3, "Giant size " + giant.getScale());
        helper.assertTrue(giant.getName().getString().startsWith("Giant "), "Giant name: " + giant.getName().getString());
        helper.assertTrue(giant.isPersistenceRequired() && giant.getPersistentData().contains(dev.primordia.neoforge.progress.Giants.BORN), "It keeps its days");
        helper.assertFalse(giant.dominatedBy(p), "A giant never backs down");
        helper.assertTrue(dev.primordia.neoforge.progress.Giants.count(helper.getLevel()) >= 1, "It counts toward the world cap");
        int before = Evolution.get(p).dna();
        var had = java.util.Set.copyOf(Evolution.get(p).unlockedParts());
        dev.primordia.neoforge.progress.Giants.felled(p, giant);
        helper.assertTrue(Evolution.get(p).dna() - before >= dev.primordia.core.progress.GiantRules.DNA, "Felling it pays DNA");
        var drops = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, giant.getBoundingBox().inflate(4));
        helper.assertTrue(drops.stream().anyMatch(i -> i.getItem().is(net.minecraft.world.item.Items.BONE)), "It leaves bones");
        helper.assertTrue(!had.containsAll(Evolution.get(p).unlockedParts()), "It gives a part, straight into the part list");
        helper.assertTrue(drops.stream().noneMatch(i -> i.getItem().is(Primordia.GENETIC_SAMPLE.get())), "and drops no sample item");
        giant.discard();
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "goal")
    public static void topLevelFixesPlayStyleAndItsAbility(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        Evolution.set(p, new EvolutionData(0, Set.of()).addActs(0, 10));
        dev.primordia.neoforge.progress.Goals.reset();
        helper.assertFalse(dev.primordia.neoforge.progress.Goals.useStyleAbility(p), "No ability before the top level");
        dev.primordia.neoforge.progress.Progression.giveDna(p, dev.primordia.core.progress.DnaRewards.LEVEL_DNA[dev.primordia.core.progress.DnaRewards.MAX_LEVEL - 1], "test");
        helper.assertTrue(Evolution.get(p).goals().parsedStyle() == dev.primordia.core.progress.StageGoals.Style.HUNTER, "Ten kills and no befriends: Hunter");
        CreatureEntity wild = wildNear(helper);
        helper.assertTrue(dev.primordia.neoforge.progress.Goals.useStyleAbility(p), "Dread Roar works");
        helper.assertTrue(wild.hasEffect(net.minecraft.world.effect.MobEffects.WEAKNESS), "Dread Roar weakens wild creatures");
        helper.assertFalse(dev.primordia.neoforge.progress.Goals.useStyleAbility(p), "Then it cools down");
        wild.calm(100);
        helper.assertTrue(wild.isCalm(), "Lullaby Call's calm holds");
        helper.succeed();
    }

    /** 0.17: growth steps between levels 4 and 5 bring the ability early, it follows the lean, and add hearts. */
    @GameTest(template = "floor", batch = "goal")
    public static void growthStepsBringStyleAndHearts(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        Evolution.set(p, new EvolutionData(0, Set.of()).addActs(0, 10));
        dev.primordia.neoforge.progress.Goals.reset();
        dev.primordia.neoforge.progress.Progression.giveDna(p, dev.primordia.core.progress.DnaRewards.LEVEL_DNA[3], "test");
        double baseHealth = p.getMaxHealth();
        helper.assertTrue(Evolution.get(p).goals().style().isEmpty(), "No style at level 4");
        dev.primordia.neoforge.progress.Progression.giveDna(p, dev.primordia.core.progress.DnaRewards.GROWTH_STEP_DNA[0] - dev.primordia.core.progress.DnaRewards.LEVEL_DNA[3], "test");
        helper.assertTrue(p.getMaxHealth() >= baseHealth + 2 || baseHealth >= 60, "Step 1 adds a heart (" + baseHealth + " to " + p.getMaxHealth() + ")");
        dev.primordia.neoforge.progress.Progression.giveDna(p, 500, "test");
        helper.assertTrue(Evolution.get(p).level() == dev.primordia.core.progress.DnaRewards.MAX_LEVEL - 1, "Still level 4");
        helper.assertTrue(Evolution.get(p).goals().parsedStyle() == dev.primordia.core.progress.StageGoals.Style.HUNTER, "Step 2 brings the Hunter style");
        Evolution.set(p, Evolution.get(p).addActs(60, 0));
        dev.primordia.neoforge.progress.Goals.followLean(p);
        helper.assertTrue(Evolution.get(p).goals().parsedStyle() == dev.primordia.core.progress.StageGoals.Style.KINDRED, "The style follows a new lean");
        helper.succeed();
    }

    /** The HUD state lists the pack with health, order and downed timer, and the pack limit. */
    @GameTest(template = "floor")
    public static void hudStateListsPack(GameTestHelper helper) {
        ServerPlayer player = playerNear(helper);
        CreatureEntity c = starterFor(helper, player);
        c.setOrder(dev.primordia.core.companion.Order.STAY);
        var hud = dev.primordia.neoforge.hud.HudSync.build(player);
        helper.assertTrue(hud.pack().size() == 1, "Pack should have 1 member, has " + hud.pack().size());
        var m = hud.pack().get(0);
        helper.assertTrue(m.entityId() == c.getId() && m.near(), "Member should be the starter, nearby");
        helper.assertTrue(m.order() == dev.primordia.core.companion.Order.STAY.ordinal(), "Order should be stay");
        helper.assertTrue(!m.downed() && m.downedSeconds() == 0, "Not downed");
        helper.assertTrue(hud.packLimit() == CreatureEntity.packLimit(player), "Pack limit");
        helper.assertTrue(hud.impressId() == -1, "No Impress encounter");
        c.hurt(helper.getLevel().damageSources().generic(), 1000);
        var down = dev.primordia.neoforge.hud.HudSync.build(player).pack().get(0);
        helper.assertTrue(down.downed() && down.downedSeconds() > 0, "Downed with a timer, got " + down);
        helper.succeed();
    }

    // ---- bond (0.13.0) -------------------------------------------------------------------------------------

    @GameTest(template = "floor")
    public static void groomingBuildsBondOnACooldown(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        CreatureEntity c = starterFor(helper, owner);
        double hp = c.getMaxHealth();
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        c.mobInteract(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(c.bond.value() == dev.primordia.core.companion.Bond.GROOM_GAIN, "Grooming should add bond, is " + c.bond.value());
        c.mobInteract(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(c.bond.value() == dev.primordia.core.companion.Bond.GROOM_GAIN, "Grooming again at once should add nothing");
        ServerPlayer stranger = playerNear(helper);
        stranger.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        c.bond.add(50);
        int before = c.bond.value();
        c.mobInteract(stranger, InteractionHand.MAIN_HAND);
        helper.assertTrue(c.bond.value() == before, "Strangers can't groom");
        c.applyBond();
        helper.assertTrue(Math.abs(c.getMaxHealth() - hp) < 0.01, "The bond itself adds no health, the parts it grows do: " + hp + " -> " + c.getMaxHealth());
        helper.assertTrue(!dev.primordia.neoforge.entity.BondGrowth.offer(c).isEmpty(), "A closer bond offers a part");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void favouriteFoodAndPouchSurviveSaving(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        CreatureEntity c = starterFor(helper, owner);
        dev.primordia.neoforge.entity.Bonds.tick(c, 20);
        String fav = c.bond.favourite();
        helper.assertFalse(fav.isEmpty(), "A companion should pick a favourite food");
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(fav));
        int before = c.bond.value();
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        c.mobInteract(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(c.bond.value() - before == dev.primordia.core.companion.Bond.FAVOURITE_GAIN,
                "Favourite food should add " + dev.primordia.core.companion.Bond.FAVOURITE_GAIN + ", added " + (c.bond.value() - before));
        c.pouch.setItem(0, new ItemStack(Items.FLINT, 5));
        var tag = new net.minecraft.nbt.CompoundTag();
        c.saveWithoutId(tag);
        CreatureEntity copy = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 4));
        copy.load(tag);
        helper.assertTrue(copy.bond.value() == c.bond.value() && copy.bond.favourite().equals(fav), "Bond should save");
        helper.assertTrue(copy.pouch.getItem(0).is(Items.FLINT) && copy.pouch.getItem(0).getCount() == 5, "Pouch should save");
        helper.succeed();
    }

    @GameTest(template = "floor")
    public static void devotedCompanionHoldsOnOrGoesDown(GameTestHelper helper) {
        ServerPlayer owner = playerNear(helper);
        int held = 0;
        for (int i = 0; i < 40; i++) {
            CreatureEntity c = starterFor(helper, owner);
            c.bond.add(dev.primordia.core.companion.Bond.MAX);
            c.hurt(c.damageSources().generic(), 1000);
            helper.assertTrue(c.isAlive(), "A companion never dies outright");
            if (!c.isDowned()) {
                helper.assertTrue(c.getHealth() == 1, "Holding on leaves it at 1 HP, has " + c.getHealth());
                held++;
            }
            c.discard();
        }
        // 25% of 40: expect about 10; 0 or 40 would mean the chance isn't wired.
        helper.assertTrue(held > 0 && held < 40, "Devoted should sometimes hold on, held " + held + "/40");
        helper.succeed();
    }

    // ---- 0.16.5: stuck in a hole ------------------------------------------------------------------------------

    /** A stone ring two blocks high around a 3x3 floor at x 1..3, z 2..4: a pit the pathfinder can't climb out of. */
    private static void pit(GameTestHelper helper) {
        clearArena(helper);
        for (int x = 0; x <= 4; x++) for (int z = 1; z <= 5; z++) for (int y = 1; y <= 2; y++)
            if (x == 0 || x == 4 || z == 1 || z == 5) helper.setBlock(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.STONE);
    }

    @GameTest(template = "floor", timeoutTicks = 300)
    public static void ownedCreatureClimbsOutOfAPit(GameTestHelper helper) {
        pit(helper);
        ServerPlayer owner = TestPlayers.mock(helper);
        owner.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(6.5, 1, 3.5)));
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 1, 3));
        c.tame(owner);
        c.setGenome(Presets.ALL.get("starter").apply(owner.getUUID()));
        BlockPos target = helper.absolutePos(new BlockPos(6, 1, 3));
        // Stands in for a tribe job walking it somewhere outside the pit.
        helper.onEachTick(() -> {
            if (c.tickCount % 10 == 0) c.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
        });
        helper.succeedWhen(() -> {
            // Out over any wall counts: a climb-out doesn't always go toward the target, and a creature that got out
            // on the far side (relative x below 0) was wrongly failed as still inside.
            BlockPos at = helper.relativePos(c.blockPosition());
            boolean inside = at.getX() >= 0 && at.getX() <= 4 && at.getZ() >= 1 && at.getZ() <= 5 && at.getY() <= 2;
            helper.assertTrue(!inside, "Still in the pit at " + at);
        });
    }

    @GameTest(template = "floor", timeoutTicks = 200)
    public static void creatureOnOpenGroundIsNotMovedWhenItCannotReachSomething(GameTestHelper helper) {
        clearArena(helper);
        // The target is sealed in stone: no path, but the creature is free to walk about, so it stays put.
        ServerPlayer owner = TestPlayers.mock(helper);
        owner.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1, 1.5)));
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        c.tame(owner);
        c.setGenome(Presets.ALL.get("starter").apply(owner.getUUID()));
        c.setOrderedToSit(false);
        BlockPos target = helper.absolutePos(new BlockPos(3, -3, 3));
        int[] jumps = {0};
        String[] first = {""};
        net.minecraft.world.phys.Vec3[] last = {c.position()};
        String[] mover = {" (not by a teleport: no moveTo call)"};
        c.jumpWatch = t -> { if (mover[0].startsWith(" (not")) mover[0] = " moved by " + TestTraces.ours(t); };
        helper.onEachTick(() -> {
            if (c.tickCount % 10 == 0) c.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
            if (c.position().distanceTo(last[0]) > 1.5 && jumps[0]++ == 0) {
                // This failed once in CI (PR 332) and never in a dozen local runs: say what the jump looked like, so
                // the next failure names its cause (an owner teleport, a wall push-out, the stuck ladder...).
                first[0] = String.format(" (first at tick %d: %s -> %s, owner %.1f blocks away, owner at %s, path %s)",
                        c.tickCount, helper.relativeVec(last[0]), helper.relativeVec(c.position()), c.distanceTo(owner),
                        helper.relativeVec(owner.position()), c.getNavigation().getPath() == null ? "none" : c.getNavigation().getPath().getTarget());
            }
            last[0] = c.position();
        });
        helper.runAfterDelay(150, () -> {
            helper.assertTrue(jumps[0] == 0, "Never jumped elsewhere on open ground" + first[0] + (jumps[0] == 0 ? "" : mover[0]));
            helper.succeed();
        });
    }

    // ---- companions worth bringing (Nest step 10b) ----------------------------------------------------------------

    /** Yours keeps the health it had in the wild and grows with your level; a tribe's own has its part stats. */
    @GameTest(template = "floor", batch = "companions")
    public static void companionsKeepTheirHealthAndGrowWithYou(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        c.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        float wild = c.getMaxHealth();
        double might = c.might();
        c.tame(p);
        c.growWithOwner();
        helper.assertTrue(Math.abs(c.getMaxHealth() - wild) < 1e-3, "Befriended, it keeps its health: " + wild + " -> " + c.getMaxHealth());
        c.setHealth(c.getMaxHealth() / 2);
        Evolution.set(p, Evolution.get(p).addDna(9_000));
        int level = Evolution.get(p).level();
        c.growWithOwner();
        double grown = 1 + dev.primordia.core.companion.Might.ownerBonus(level);
        helper.assertTrue(level == 5 && Math.abs(c.getMaxHealth() - wild * grown) < 0.01, "Level " + level + ": " + c.getMaxHealth());
        helper.assertTrue(Math.abs(c.getHealth() - c.getMaxHealth() / 2) < 0.01, "It keeps the share of health it had: " + c.getHealth());
        helper.assertTrue(Math.abs(c.might() / might - grown) < 0.01, "Might grows by as much: " + might + " -> " + c.might());
        var row = dev.primordia.neoforge.entity.Mights.stored(p, c.genome(), null);
        helper.assertTrue(Math.abs(row - c.might()) < 0.5, "Stored, it reads the same: " + row + " and " + c.might());
        c.setGroupOwner(dev.primordia.core.ownership.Owner.settlement(UUID.randomUUID()));
        helper.assertTrue(Math.abs(c.getMaxHealth() - wild / dev.primordia.core.companion.CombatRules.WILD_HEALTH_MULTIPLIER) < 0.01, "A tribe's member: " + c.getMaxHealth());
        c.setGroupOwner(null);
        helper.assertTrue(Math.abs(c.getMaxHealth() - wild * grown) < 0.01, "Back in the pack: " + c.getMaxHealth());
        helper.succeed();
    }

    /** A boss's wide move does half to a companion it isn't aimed at, and all of it to one it is. The Look card tells the odds. */
    @GameTest(template = "floor", batch = "companions")
    public static void bossesSweepCompanionsLessHard(GameTestHelper helper) {
        ServerPlayer p = playerNear(helper);
        CreatureEntity boss = withPart(helper, "primordia:detail_tail_club", 0.0, 0, false);
        boss.setRank(dev.primordia.core.progress.StageGoals.Rank.ALPHA);
        CreatureEntity pet = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 1));
        pet.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        pet.tame(p);
        pet.setNoAi(true);
        var by = helper.getLevel().damageSources().mobAttack(boss);
        float[] took = new float[3];
        boss.setTarget(p);
        // A plain hit; then in a tail slam at someone else; then in one at it.
        java.util.function.IntConsumer strike = i -> {
            pet.setHealth(pet.getMaxHealth());
            pet.invulnerableTime = 0;
            pet.hurt(by, 4);
            took[i] = pet.getMaxHealth() - pet.getHealth();
        };
        strike.accept(0);
        boss.setTarget(pet);
        pet.moveTo(boss.getX(), boss.getY(), boss.getZ() - 1.5);
        boss.hurt(helper.getLevel().damageSources().mobAttack(pet), 1);
        helper.succeedWhen(() -> {
            helper.assertTrue(boss.isWindingUp() && dev.primordia.core.companion.MoveRules.wide(boss.combatKind()), "Setup: it winds up a slam: " + boss.combatKind());
            boss.setTarget(p);
            strike.accept(1);
            boss.setTarget(pet);
            strike.accept(2);
            helper.assertTrue(took[0] > 0 && Math.abs(took[1] - took[0] / 2) < 0.3 && Math.abs(took[2] - took[0]) < 0.01, "Took " + java.util.Arrays.toString(took));
            String odds = dev.primordia.neoforge.entity.Mights.odds(p, boss);
            helper.assertTrue(odds.endsWith("|" + pet.getName().getString()) && java.util.Set.of("outmatched", "even", "strong").contains(odds.split("\\|")[0]), "Odds: " + odds);
            helper.assertTrue(dev.primordia.neoforge.entity.Mights.odds(p, pet).isEmpty(), "Only a boss has odds");
            boss.discard();
        });
    }

    /** A companion never turns on a creature its owner is winning over, and steps out of the way of their work. */
    @GameTest(template = "floor", batch = "companions", timeoutTicks = 200)
    public static void companionsStayOutOfTheWay(GameTestHelper helper) {
        clearArena(helper);
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        CreatureEntity wild = wildNear(helper);
        CreatureEntity pet = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        pet.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        pet.tame(p);
        helper.assertTrue(pet.canAttack(wild), "Setup: it could attack it");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        wild.mobInteract(p, net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.assertTrue(wild.impress().isWith(p) && !pet.canAttack(wild), "Not one its owner is impressing");
        // Two blocks in front of an owner who is at work.
        p.setYRot(0);
        pet.moveTo(p.getX(), p.getY(), p.getZ() + 2);
        double before = p.getX();
        pet.push(p);
        helper.assertTrue(pet.getDeltaMovement().horizontalDistance() < 0.01 && p.getX() == before, "They don't push each other");
        helper.succeedWhen(() -> helper.assertFalse(dev.primordia.core.companion.CompanionRules.inTheWay(p.getYRot(), pet.getX() - p.getX(), pet.getZ() - p.getZ()),
                "It is still in the way: " + pet.position().subtract(p.position())));
    }

    /** An owner who only stands there has the view cleared by the whole pack, but not while they hold out food. */
    @GameTest(template = "floor", batch = "companions", timeoutTicks = 400)
    public static void aPackGivesAStandingOwnerRoom(GameTestHelper helper) {
        clearArena(helper);
        ServerPlayer p = playerNear(helper);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 3.5)));
        p.setYRot(0);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE));
        List<CreatureEntity> pack = new java.util.ArrayList<>();
        for (int i = 0; i < 3; i++) {
            CreatureEntity pet = helper.spawn(Primordia.CREATURE.get(), new net.minecraft.world.phys.Vec3(2.3 + 1.2 * i, 1, 5.5));
            pet.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
            pet.tame(p);
            pack.add(pet);
        }
        java.util.function.Predicate<CreatureEntity> inWay = c -> dev.primordia.core.companion.CompanionRules.inTheWay(p.getYRot(), c.getX() - p.getX(), c.getZ() - p.getZ());
        helper.assertTrue(pack.stream().allMatch(inWay) && pack.stream().allMatch(c -> c.offersFood(p)), "Setup: all three before an owner with food");
        helper.runAfterDelay(120, () -> p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY));
        helper.onEachTick(() -> {
            if (!p.getMainHandItem().isEmpty()) helper.assertTrue(pack.stream().noneMatch(c -> WildSpawnGameTests.running(c).contains("GiveRoomGoal")), "None makes way while there is food in hand");
        });
        int[] clear = {0};
        helper.onEachTick(() -> clear[0] = p.getMainHandItem().isEmpty() && pack.stream().noneMatch(inWay) ? clear[0] + 1 : 0);
        helper.succeedWhen(() -> helper.assertTrue(clear[0] >= 60, "The view stays clear: " + pack.stream().map(c -> c.position().subtract(p.position())).toList()));
    }

    // ---- ranged parts (Nest step 10c) -----------------------------------------------------------------------------

    private static final Class<dev.primordia.neoforge.form.SpitGlob> SHOT = dev.primordia.neoforge.form.SpitGlob.class;

    /** Up close all three quills land, and there is no wind-up for a hit to spoil. */
    @GameTest(template = "floor", batch = "shots", timeoutTicks = 100)
    public static void quillsLandTogetherAtOnce(GameTestHelper helper) {
        clearArena(helper);
        ServerPlayer p = fighter(helper, "primordia:quill_back");
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 1.5)));
        var golem = helper.spawn(EntityType.IRON_GOLEM, new net.minecraft.world.phys.Vec3(3.5, 1, 4.5));
        golem.setNoAi(true);
        aim(p, golem.position().add(0, 1.2, 0));
        helper.assertTrue(dev.primordia.neoforge.form.ActiveAbilities.use(p, 3), "Quills fire at once");
        dev.primordia.neoforge.form.PlayerShots.hurtForTest(p, 1); // too late to spoil anything
        double each = (1 + dev.primordia.core.skill.SkillRules.PRACTISED) * dev.primordia.core.companion.FireRule.of(dev.primordia.core.companion.Shot.QUILLS).hit(dev.primordia.core.companion.Shot.QUILLS, p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE));
        helper.succeedWhen(() -> helper.assertTrue(Math.abs(golem.getMaxHealth() - golem.getHealth() - 3 * each) < 0.05,
                "All three land: " + (golem.getMaxHealth() - golem.getHealth()) + " of " + 3 * each));
    }

    /** Acid comes down on its target and its pool goes on burning it, but never the shooter's own creature beside it. */
    @GameTest(template = "floor", batch = "shots", timeoutTicks = 160)
    public static void acidLeavesAPoolThatSparesYourOwn(GameTestHelper helper) {
        clearArena(helper);
        ServerPlayer p = fighter(helper, "primordia:acid_sac");
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 0.5)));
        for (int x = 1; x < 6; x++) for (int z = 0; z < 7; z++) for (int y = 4; y < 11; y++) helper.setBlock(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.AIR);
        var golem = helper.spawn(EntityType.IRON_GOLEM, new net.minecraft.world.phys.Vec3(3.5, 0, 5.5));
        golem.setNoAi(true);
        CreatureEntity pet = starterFor(helper, p);
        pet.setNoAi(true);
        pet.moveTo(golem.getX() + 1.2, golem.getY(), golem.getZ());
        aim(p, golem.position().add(0, 1.2, 0));
        helper.assertTrue(dev.primordia.neoforge.form.ActiveAbilities.use(p, 3), "Acid flies at once");
        double attack = p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        var acid = dev.primordia.core.companion.FireRule.of(dev.primordia.core.companion.Shot.ACID);
        double full = acid.hit(dev.primordia.core.companion.Shot.ACID, attack) + acid.pool(attack) * dev.primordia.core.companion.Shot.POOL_TICKS / dev.primordia.core.companion.Shot.POOL_EVERY;
        helper.runAfterDelay(110, () -> {
            double took = golem.getMaxHealth() - golem.getHealth();
            helper.assertTrue(Math.abs(took - full) < 0.6, "The lob and the whole pool: " + took + " of " + full);
            helper.assertTrue(pet.getHealth() == pet.getMaxHealth(), "Your own creature stands in it unhurt");
            helper.succeed();
        });
    }

    private static CreatureEntity shooterFor(GameTestHelper helper, ServerPlayer p, String part, double x, double z) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        c.setGenome(GenomeEdits.addPart(Presets.ALL.get("starter").apply(p.getUUID()), PartDataLoader.INSTANCE.get(part).orElseThrow()));
        c.tame(p);
        c.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(x, 1, z)));
        return c;
    }

    /** Two companions with ranged parts: both tell their shots, never both at once, and neither walks up to bite. */
    @GameTest(template = "floor", batch = "shots", timeoutTicks = 400)
    public static void packShootersTakeTurns(GameTestHelper helper) {
        clearArena(helper);
        ServerPlayer p = playerNear(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 1, 0.5)));
        CreatureEntity[] two = {shooterFor(helper, p, "primordia:quill_back", 1.5, 0.5), shooterFor(helper, p, "primordia:mouth_spitter", 5.5, 0.5)};
        var golem = helper.spawn(EntityType.IRON_GOLEM, new net.minecraft.world.phys.Vec3(3.5, 1, 6));
        golem.setNoAi(true);
        golem.setTarget(two[0]); // it fights back
        golem.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(1000);
        golem.setHealth(1000);
        int[] shots = new int[2];
        boolean[] was = new boolean[2];
        helper.onEachTick(() -> {
            boolean[] now = {two[0].isWindingUp(), two[1].isWindingUp()};
            helper.assertFalse(now[0] && now[1], "Both wind up a shot at once");
            for (int i = 0; i < 2; i++) {
                if (now[i]) helper.assertTrue(dev.primordia.core.companion.Shot.isShot(two[i].combatKind()), "Not a shot: " + two[i].combatKind());
                if (now[i] && !was[i]) shots[i]++;
                was[i] = now[i];
                two[i].setTarget(golem);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(shots[0] >= 2 && shots[1] >= 2 && golem.getHealth() < 1000, "Shots so far: " + shots[0] + " and " + shots[1] + ", golem " + golem.getHealth());
            for (CreatureEntity c : two) helper.assertTrue(c.distanceTo(golem) > 2.5, "It keeps its distance: " + c.distanceTo(golem));
        });
    }

    /** The same body shooting from its place and biting: the shots come to well under what the bite does. */
    @GameTest(template = "floor", batch = "shotshare", timeoutTicks = 700)
    public static void shotsAreTheWeakerHalf(GameTestHelper helper) {
        clearArena(helper);
        ServerPlayer p = playerNear(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 1, 0.5)));
        var golem = helper.spawn(EntityType.IRON_GOLEM, new net.minecraft.world.phys.Vec3(3.5, 0, 6)); // on the ground: a block up it hung at the edge of the bite's reach
        golem.setNoAi(true);
        golem.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(1000);
        golem.setHealth(1000);
        CreatureEntity[] c = {shooterFor(helper, p, "primordia:quill_back", 3.5, 1)};
        float[] took = new float[2];
        helper.onEachTick(() -> {
            golem.setTarget(c[0]);
            c[0].setTarget(golem);
        });
        helper.runAfterDelay(320, () -> {
            took[0] = 1000 - golem.getHealth();
            c[0].discard();
            golem.setHealth(1000);
            c[0] = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 1));
            c[0].setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
            c[0].tame(p);
        });
        helper.runAfterDelay(640, () -> {
            took[1] = 1000 - golem.getHealth();
            com.mojang.logging.LogUtils.getLogger().info("Quills {} against the bite's {} in 16 s", took[0], took[1]);
            helper.assertTrue(took[0] > took[1] * 0.2 && took[0] < took[1] * 0.75, "Quills " + took[0] + ", bite " + took[1]);
            helper.succeed();
        });
    }
}
